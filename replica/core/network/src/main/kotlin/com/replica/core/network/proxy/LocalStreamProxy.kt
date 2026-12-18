package com.replica.core.network.proxy

import com.replica.core.common.AppLog
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 本地流代理（复刻文档 7.3）。
 *
 * 三条硬约束：
 *  1. 只绑 127.0.0.1，不对局域网开放；
 *  2. 不设任何鉴权，但只服务已注册的下载任务（dataSourceMap）；
 *  3. 支持 Range，服务端不支持时退化为整段流。
 */
class LocalStreamProxy(
    private val bindAddress: String = LOOPBACK,
    private val backlog: Int = 50,
    private val bufferBytes: Int = 64 * 1024,
    private val io: ProxyIo = ProxyIo(),
    private val tag: String = "LocalStreamProxy",
) : Closeable {

    /** 一个已注册的可流式数据源：下载任务或网络文件。 */
    interface ProxyMediaSource : Closeable {
        /** 打开 [start, endInclusive] 区间（含端点）的输入流；endInclusive 为 -1 表示到末尾。 */
        fun open(start: Long = 0, endInclusive: Long = -1): java.io.InputStream
        fun length(): Long
        fun mimeType(): String?
    }

    private val isRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val dataSourceMap = ConcurrentHashMap<Long, ProxyMediaSource>()
    private val activeSocketsMap = ConcurrentHashMap<Long, MutableSet<Socket>>()

    @Volatile
    private var closed = false

    /** 返回监听端口；已在运行时返回当前端口。 */
    @Synchronized
    fun start(): Int {
        isRunning.getAndSet(true)
        serverSocket?.takeIf { !it.isClosed }?.let { return it.localPort }

        val socket = try {
            ServerSocket(0, backlog, InetAddress.getByName(bindAddress))
        } catch (e: IOException) {
            isRunning.set(false)
            throw e
        }
        serverSocket = socket
        acceptThread = Thread({ acceptLoop(socket) }, "LocalStreamProxy-accept").apply {
            isDaemon = true
            start()
        }
        AppLog.d(tag, "listening on $bindAddress:${socket.localPort}")
        return socket.localPort
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        isRunning.set(false)
        runCatching { serverSocket?.close() }
        acceptThread?.interrupt()
        dataSourceMap.values.forEach { runCatching { it.close() } }
        dataSourceMap.clear()
        activeSocketsMap.values.flatten().forEach { runCatching { it.close() } }
        activeSocketsMap.clear()
    }

    fun stop() = close()

    fun isRunning(): Boolean = isRunning.get() && serverSocket?.isClosed == false

    fun registerSource(taskId: Long, source: ProxyMediaSource) {
        dataSourceMap[taskId] = source
    }

    fun unregisterSource(taskId: Long) {
        dataSourceMap.remove(taskId)?.let { runCatching { it.close() } }
        activeSocketsMap.remove(taskId)?.forEach { runCatching { it.close() } }
    }

    fun registeredCount(): Int = dataSourceMap.size

    fun getStreamUrl(taskId: Long): String? {
        if (!dataSourceMap.containsKey(taskId)) return null   // 未注册任务不给出 URL
        val port = serverSocket?.takeIf { !it.isClosed }?.localPort ?: return null
        return "http://$bindAddress:$port/stream?${HttpMessage.TASK_PARAM}=$taskId"
    }

    /**
     * 带文件名的流 URL：ExoPlayer 靠 path 后缀识别容器格式，
     * 例如 `/stream/film.mkv?MARK=1`。文件名只用于后缀匹配，代理仍按 taskId 取源。
     */
    fun getStreamUrl(taskId: Long, fileName: String?): String? {
        val base = getStreamUrl(taskId) ?: return null
        if (fileName.isNullOrBlank()) return base
        val safe = fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._()-]"), "_")
        if (!safe.contains('.')) return base
        return base.replace("/stream?", "/stream/$safe?")
    }

    /** 该端口当前是否可达（供健康检查）。 */
    fun port(): Int = serverSocket?.localPort ?: -1

    /** 实际绑定的地址；未启动或已关闭时返回 null。用于测试与诊断，不暴露套接字本身。 */
    fun bindAddress(): String? = serverSocket?.takeIf { !it.isClosed }?.inetAddress?.hostAddress

    // ---------------------------------------------------------------- internal

    private fun acceptLoop(socket: ServerSocket) {
        while (isRunning.get() && !closed) {
            val client = try {
                socket.accept()
            } catch (e: IOException) {
                if (closed) return else continue
            }
            Thread({ handleClient(client) }, "LocalStreamProxy-client").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = ACCEPT_TIMEOUT_MS
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val requestLine = io.readLine(input)?.let(HttpMessage::parseRequestLine)
            if (requestLine == null) {
                sendError(output, 400, "Bad Request")
                return
            }
            // 只支持 GET/HEAD，其余直接拒绝
            if (requestLine.method != "GET" && requestLine.method != "HEAD") {
                sendError(output, 405, "Method Not Allowed")
                return
            }
            val headers = io.readHeaders(input)
            val taskId = HttpMessage.parseTaskId(requestLine.rawTarget)
            if (taskId == null) {
                sendError(output, 400, "Missing task id")
                return
            }
            val source = dataSourceMap[taskId]
            if (source == null) {
                sendError(output, 404, "Unknown task")
                return
            }
            activeSocketsMap.getOrPut(taskId) { ConcurrentHashMap.newKeySet() }.add(client)
            serveFileStream(output, source, headers["range"], requestLine.method == "HEAD")
        } catch (e: IOException) {
            AppLog.w(tag, "client io error", e)
        } catch (e: Exception) {
            AppLog.e(tag, "client error", e)
        } finally {
            runCatching { client.close() }
        }
    }

    private fun serveFileStream(
        out: OutputStream,
        source: ProxyMediaSource,
        rangeHeader: String?,
        headOnly: Boolean,
    ) {
        val length = source.length()
        val range = HttpMessage.parseRange(rangeHeader, length)
        val start = range?.first ?: 0L
        val endInclusive = range?.last ?: -1L
        // 期望字节数：range 的 endInclusive 超出文件末尾时截断到 length-1。
        // 原条件 `length in 1..(endInclusive + 1)` 写反了，正常 range 会算成整段剩余长度。
        val expected = if (length > 0 && endInclusive >= length) {
            length - start
        } else if (endInclusive >= start) {
            endInclusive - start + 1
        } else {
            length - start
        }

        val header = buildString {
            if (range != null && length > 0) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes $start-$endInclusive/$length\r\n")
                append("Content-Length: ").append(if (expected > 0) expected else 0).append("\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Length: ").append(if (expected > 0) expected else 0).append("\r\n")
            }
            append("Accept-Ranges: bytes\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-cache\r\n")
            source.mimeType()?.let { append("Content-Type: ").append(it).append("\r\n") }
            append("\r\n")
        }
        out.write(header.toByteArray())
        out.flush()
        if (headOnly || expected <= 0) return

        source.open(start, endInclusive).use { input ->
            io.copy(input, out, bufferBytes, expected)
            out.flush()
        }
    }

    private fun sendError(out: OutputStream, code: Int, message: String) {
        val body = "$message\n"
        val response = "HTTP/1.1 $code $message\r\n" +
            "Content-Length: ${body.length}\r\n" +
            "Connection: close\r\n\r\n$body"
        out.write(response.toByteArray())
        out.flush()
    }

    /** 可替换的 IO 面，便于测试。 */
    open class ProxyIo {
        open fun readLine(input: java.io.InputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b == -1) return if (sb.isEmpty()) null else sb.toString().substringBefore('\n').trimEnd('\r')
                if (b == '\n'.code) return sb.toString().trimEnd('\r')
                sb.append(b.toChar())
            }
        }

        open fun readHeaders(input: java.io.InputStream): Map<String, String> {
            val lines = mutableListOf<String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                lines += line
            }
            return HttpMessage.parseHeaders(lines)
        }

        /** 拷贝 [expected] 字节（<=0 表示全部），返回实际拷贝数。 */
        open fun copy(input: java.io.InputStream, out: OutputStream, bufferBytes: Int, expected: Long): Long {
            val buffer = ByteArray(bufferBytes)
            var written = 0L
            while (expected <= 0 || written < expected) {
                val want = if (expected <= 0) bufferBytes else minOf(bufferBytes.toLong(), expected - written).toInt()
                val read = input.read(buffer, 0, want)
                if (read == -1) break
                out.write(buffer, 0, read)
                written += read
            }
            return written
        }
    }

    companion object {
        const val LOOPBACK = "127.0.0.1"
        private const val ACCEPT_TIMEOUT_MS = 15_000
    }
}
