package com.subplayer.app.data

import android.util.Log
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local HTTP proxy serving partially-downloaded files for "download while playing"
 * (NeoPlayer report §13 `LocalStreamProxy`).
 *
 * The player gets `http://127.0.0.1:<port>/stream?id=<taskId>`; byte ranges the
 * downloader has not reached yet either block briefly or answer 416, which keeps
 * seeking ahead of the write head honest instead of returning silence.
 *
 * Pure request parsing lives in [planRangeResponse] / [waitForBytes] (StreamProxy.kt);
 * this file owns the socket loop.
 */
class LocalStreamProxy {

  companion object {
    private const val TAG = "LocalStreamProxy"
    private const val POLL_MS = 40L
    private const val IDLE_TIMEOUT_MS = 600_000L
  }

  private class Source(
    val file: File,
    val expectedTotalBytes: Long,
    val isActive: () -> Boolean,
  )

  private val sources = ConcurrentHashMap<String, Source>()
  private val running = AtomicBoolean(false)
  private var serverSocket: ServerSocket? = null
  private var thread: Thread? = null

  /** True when the proxy loop is accepting connections. */
  val isRunning: Boolean get() = running.get()

  val port: Int get() = serverSocket?.localPort ?: -1

  /** Register a download task and start the loop on first use. */
  fun registerSource(
    taskId: String,
    file: File,
    totalBytes: Long,
    isActive: () -> Boolean,
  ): Int {
    sources[taskId] = Source(file, totalBytes, isActive)
    start()
    return serverSocket?.localPort ?: -1
  }

  fun unregisterSource(taskId: String) {
    sources.remove(taskId)
    if (sources.isEmpty()) stop()
  }

  /** Drop every source and stop the loop. */
  fun unregisterAll() {
    sources.clear()
    stop()
  }

  /** `http://127.0.0.1:<port>/stream?id=<taskId>` for the given task. */
  fun urlFor(taskId: String, port: Int = serverSocket?.localPort ?: -1): String =
    "http://127.0.0.1:$port/stream?id=$taskId"

  private fun start() {
    if (running.get()) return
    synchronized(this) {
      if (running.get()) return
      val socket = ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1"))
      serverSocket = socket
      running.set(true)
      thread = Thread({ acceptLoop(socket) }, "local-stream-proxy").apply {
        isDaemon = true
        start()
      }
      Log.d(TAG, "started on :${socket.localPort}")
    }
  }

  private fun stop() {
    if (!running.getAndSet(false)) return
    synchronized(this) {
      runCatching { serverSocket?.close() }
      serverSocket = null
      thread = null
      Log.d(TAG, "stopped")
    }
  }

  private fun acceptLoop(socket: ServerSocket) {
    while (running.get() && !socket.isClosed) {
      val client = try {
        socket.accept()
      } catch (e: IOException) {
        if (running.get()) Log.w(TAG, "accept failed", e)
        break
      }
      runCatching { Thread({ handle(client) }, "local-stream-proxy-conn").apply { isDaemon = true; start() } }
        .onFailure { runCatching { client.close() } }
    }
  }

  private fun handle(client: Socket) {
    client.use { socket ->
      socket.soTimeout = IDLE_TIMEOUT_MS.toInt()
      val head = readRequestHead(socket) ?: return
      val request = parseHttpRequest(head) ?: return
      Log.d(TAG, "request ${request.path}")

      val source = sources[request.query("id")]
      if (source == null) {
        respond(socket, 404, "", 0L, -1L, null, null)
        return
      }

      val needed = request.rangeHeader()
      var plan = planRangeResponse(needed, source.expectedTotalBytes)
      // Unknown total (e.g. chunked server): fall back to the bytes on disk so far.
      if (source.expectedTotalBytes <= 0) {
        plan = planRangeResponse(needed, servedBytes(source.file))
      }

      // Block until the downloader has the bytes the client wants, up to a timeout.
      if (plan.status == 206) {
        waitForBytes(
          need = plan.endInclusive + 1,
          available = { servedBytes(source.file) },
          isActive = source.isActive,
          sleepMs = POLL_MS,
        )
        // If the download stopped short of what we promised, shrink the window.
        val available = servedBytes(source.file)
        if (available <= plan.start) {
          respond(socket, 416, "", 0L, -1L, null, null)
          return
        }
        plan = plan.copy(
          endInclusive = plan.endInclusive.coerceAtMost(available - 1),
          contentLength = plan.endInclusive - plan.start + 1,
        )
      }

      if (plan.status == 200 && (source.expectedTotalBytes <= 0 || plan.totalBytes <= 0)) {
        // Streaming an unknown-length source: emit until EOF.
        streamUntilEof(socket, source, plan)
        return
      }

      val body = readSlice(source.file, plan.start, plan.contentLength)
      respond(
        socket = socket,
        status = plan.status,
        contentType = guessMimeType(source.file.name),
        contentLength = plan.contentLength,
        totalBytes = plan.totalBytes,
        contentRange = plan.contentRangeHeader,
        body = body,
      )
    }
  }

  private fun streamUntilEof(socket: Socket, source: Source, plan: com.subplayer.app.data.RangeResponse) {
    val out = socket.getOutputStream()
    val headers = buildString {
      append("HTTP/1.1 200 OK\r\n")
      append("Content-Type: ${guessMimeType(source.file.name)}\r\n")
      append("Connection: close\r\n\r\n")
    }
    out.write(headers.toByteArray())
    var pos = plan.start
    try {
      while (true) {
        val length = (servedBytes(source.file) - pos).coerceIn(0, 512 * 1024)
        if (length <= 0) {
          if (!source.isActive()) break
          Thread.sleep(POLL_MS)
          continue
        }
        val chunk = readSlice(source.file, pos, length)
        out.write(chunk)
        pos += chunk.size
      }
    } catch (e: IOException) {
      Log.d(TAG, "client went away: ${e.message}")
    }
  }

  private fun readSlice(file: File, start: Long, length: Long): ByteArray {
    if (length <= 0) return ByteArray(0)
    val buffer = ByteArray(length.toInt())
    java.io.RandomAccessFile(file, "r").use { raf ->
      raf.seek(start)
      var read = 0
      while (read < buffer.size) {
        val n = raf.read(buffer, read, buffer.size - read)
        if (n < 0) break
        read += n
      }
      return if (read == buffer.size) buffer else buffer.copyOf(read)
    }
  }

  /** Read the request line plus its headers, so Range can be honoured. */
  private fun readRequestHead(socket: Socket): String? {
    val input = socket.getInputStream()
    val sb = StringBuilder()
    var headers = 0
    while (sb.length < 16384 && headers < 64) {
      val c = input.read()
      if (c < 0) break
      if (c == '\n'.code) {
        if (sb.isEmpty() || sb.endsWith("\r")) {
          headers++
        }
        continue
      }
      if (c != '\r'.code) sb.append(c.toChar())
    }
    return sb.toString().trim().ifEmpty { null }
  }

  /** Parsed pieces we need; anything else is answered with 400. */
  private fun parseHttpRequest(requestHead: String): ProxyRequest? {
    val lines = requestHead.lineSequence().filter { it.isNotBlank() }.toList()
    if (lines.isEmpty()) return null
    val parts = lines[0].split(' ')
    if (parts.size < 2) return null
    val target = parts[1]
    val qIndex = target.indexOf('?')
    val path = if (qIndex >= 0) target.substring(0, qIndex) else target
    val query = if (qIndex >= 0) {
      target.substring(qIndex + 1).split('&').associate { pair ->
        val i = pair.indexOf('=')
        if (i >= 0) pair.substring(0, i) to pair.substring(i + 1) else pair to ""
      }
    } else {
      emptyMap()
    }
    val headers = lines.drop(1).associate { line ->
      val i = line.indexOf(':')
      if (i >= 0) line.substring(0, i).trim().lowercase() to line.substring(i + 1).trim() else line to ""
    }
    return ProxyRequest(path, query, lines[0], headers)
  }

  private fun ProxyRequest.rangeHeader(): String? {
    val header = headers.entries.firstOrNull {
      it.key.equals("range", ignoreCase = true)
    }?.value
    return header
  }

  private fun respond(
    socket: Socket,
    status: Int,
    contentType: String,
    contentLength: Long,
    totalBytes: Long,
    contentRange: String?,
    body: ByteArray?,
  ) {
    val reason = when (status) {
      200 -> "OK"
      206 -> "Partial Content"
      404 -> "Not Found"
      416 -> "Requested Range Not Satisfiable"
      400 -> "Bad Request"
      else -> "Error"
    }
    val out = socket.getOutputStream()
    val payload = body ?: ByteArray(0)
    val builder = StringBuilder()
    builder.append("HTTP/1.1 $status $reason\r\n")
    builder.append("Content-Type: $contentType\r\n")
    builder.append("Content-Length: ${payload.size}\r\n")
    if (totalBytes >= 0) builder.append("Accept-Ranges: bytes\r\n")
    if (contentRange != null) builder.append("Content-Range: $contentRange\r\n")
    builder.append("Connection: close\r\n\r\n")
    out.write(builder.toString().toByteArray())
    if (payload.isNotEmpty()) out.write(payload)
    out.flush()
  }

  private data class ProxyRequest(
    val path: String,
    val query: Map<String, String>,
    val raw: String,
    val headers: Map<String, String> = emptyMap(),
  ) {
    fun query(key: String): String? = query[key]
  }
}