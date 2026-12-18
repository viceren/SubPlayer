package com.replica.core.network.client.webdav

import com.replica.core.network.client.OpenedStream
import com.replica.core.common.AppLog
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.NetworkProtocol
import com.replica.core.network.model.defaultPort
import com.replica.core.network.model.RemoteFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/**
 * WebDAV 客户端：OkHttp + PROPFIND 列目录 + Range GET。
 * 自签证书由调用方在 [okHttpClient] 上显式放开；默认不信任 user CA（见复刻文档第 15 节）。
 */
class WebDavClient(
    override val connection: NetworkConnection,
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val secretProvider: suspend (String) -> String = { "" },
) : ProtocolClient {

    override suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(path))
            .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml".toMediaType()))
            .header("Depth", "1")
            .apply { authHeaderOrNull()?.let { header("Authorization", it) } }
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (response.code != 207) throw java.io.IOException("PROPFIND ${response.code} for $path")
            // 用请求 URL 的实际路径过滤服务端返回的“自己”，否则列表会多出一行当前目录
            val requested = request.url.encodedPath
            DirectoryListing(path = path, files = parseMultiStatus(response.body!!.byteStream(), requested))
        }
    }

    override suspend fun stat(path: String): RemoteFile = withContext(Dispatchers.IO) {
        val parent = parentOf(path)
        val name = path.trimEnd('/').substringAfterLast('/')
        list(parent).files.firstOrNull { it.name == name }
            ?: throw java.io.IOException("not found: $path")
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(path))
            .head()
            .apply { authHeaderOrNull()?.let { header("Authorization", it) } }
            .build()
        okHttpClient.newCall(request).execute().use { it.isSuccessful }
    }

    override suspend fun openRead(path: String): OpenedStream = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(path))
            .apply { authHeaderOrNull()?.let { header("Authorization", it) } }
            .build()
        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            response.close()
            throw java.io.IOException("GET ${response.code} for $path")
        }
        val body = response.body!!
        OpenedStream(
            input = object : java.io.FilterInputStream(body.byteStream()) {
                override fun close() {
                    super.close()
                    response.close()
                }
            },
            length = body.contentLength(),
            mimeType = body.contentType()?.toString(),
            supportsRange = response.header("Accept-Ranges")?.contains("bytes") == true,
        )
    }

    /** WebDAV 走标准 Range 头，seek 时不用从头下载。 */
    override suspend fun openReadRange(
        path: String,
        start: Long,
        endInclusive: Long,
    ): OpenedStream = withContext(Dispatchers.IO) {
        // 服务端/代理偶发「连接建立后立刻 EOF」（真机 adb reverse + 简易 WebDAV 服务复现）：
        // 重试一次；仍失败就回退到整段流，保证播放不中断（seek 退化但不黑屏）。
        runCatching { openReadRangeInternal(path, start, endInclusive) }
            .recoverCatching { first ->
                AppLog.w("WebDavClient", "range 请求失败，重试一次：$path", first)
                openReadRangeInternal(path, start, endInclusive)
            }
            .recoverCatching { second ->
                AppLog.w("WebDavClient", "range 重试仍失败，回退整段流：$path", second)
                openReadFallback(path, start)
            }
            .getOrThrow()
    }

    private suspend fun openReadRangeInternal(
        path: String,
        start: Long,
        endInclusive: Long,
    ): OpenedStream {
        val rangeValue = if (endInclusive >= start) {
            "bytes=$start-$endInclusive"
        } else {
            "bytes=$start-"
        }
        val request = Request.Builder()
            .url(buildUrl(path))
            .header("Range", rangeValue)
            .apply { authHeaderOrNull()?.let { header("Authorization", it) } }
            .build()
        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful || response.code != 206) {
            // 服务端不支持 Range：退回整段流，由基类实现负责跳过
            response.close()
            return openReadFallback(path, start)
        }
        val body = response.body!!
        val total = body.contentLength()
        return OpenedStream(
            input = object : java.io.FilterInputStream(body.byteStream()) {
                override fun close() {
                    super.close()
                    response.close()
                }
            },
            length = if (total > 0) total else (endInclusive - start + 1).takeIf { it > 0 } ?: -1L,
            mimeType = body.contentType()?.toString(),
            supportsRange = true,
        )
    }

    /** 整段流 + 跳过前 start 字节（range 不可用时的兜底）。 */
    private suspend fun openReadFallback(path: String, start: Long): OpenedStream {
        val fallback = openRead(path)
        var remaining = start
        val buffer = ByteArray(8 * 1024)
        while (remaining > 0L) {
            val want = minOf(remaining, buffer.size.toLong()).toInt()
            val read = fallback.input.read(buffer, 0, want)
            if (read < 0) break
            remaining -= read.toLong()
        }
        return fallback
    }

    override fun close() {
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private suspend fun authHeaderOrNull(): String? =
        if (connection.anonymous) null
        else Credentials.basic(connection.username, secretProvider(connection.secretRef))

    private fun buildUrl(path: String): String {
        val scheme = if (connection.useTls) "https" else "http"
        val defaultPort = NetworkProtocol.WEBDAV.defaultPort(connection.useTls)
        val port = if (connection.port == defaultPort) "" else ":${connection.port}"
        val base = connection.basePath.trimEnd('/')
        // 调用方既可以传 basePath 之下的相对路径（推荐），也可以传带 basePath 前缀的完整路径。
        // 两种都要能拼出正确 URL，否则会变成 /dav/dav 这类重复前缀（真机踩过）。
        val normalizedPath = path.trimEnd('/')
        val suffix = when {
            normalizedPath.isEmpty() -> "/"
            base.isNotEmpty() && normalizedPath == base -> "/"
            base.isNotEmpty() && normalizedPath.startsWith("$base/") -> normalizedPath
            else -> if (normalizedPath.startsWith("/")) normalizedPath else "/$normalizedPath"
        }
        return "$scheme://${connection.host}$port$base$suffix"
    }

    /**
     * 解析 multistats。[requestedPath] 是本次 PROPFIND 的 URL 路径（带 basePath 前缀），
     * 命中它的条目就是“当前目录自己”，要剔掉，否则列表里会多出一行。
     */
    private fun parseMultiStatus(input: InputStream, requestedPath: String?): List<RemoteFile> {
        // 必须开 namespaceAware：PROPFIND 的 multistatus 用 D: 前缀，
        // 不开的话 getElementsByTagNameNS("*", "response") 匹配不到任何节点（真机目录会全空）
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(input)
        val nodes = doc.getElementsByTagNameNS("*", "response")
        val result = mutableListOf<RemoteFile>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as org.w3c.dom.Element
            val href = element.getElementsByTagNameNS("*", "href").item(0)?.textContent ?: continue
            val decoded = java.net.URLDecoder.decode(href, "UTF-8")
            // 服务端可能返回绝对 URL，也可能只返回路径；比“路径部分”才可靠
            val selfPath = requestedPath?.trimEnd('/')
            val entryPath = decoded.trimEnd('/')
            if (selfPath != null && (entryPath == selfPath || entryPath == "/$selfPath" || entryPath == selfPath.removePrefix("/"))) continue
            val isCollection = element.getElementsByTagNameNS("*", "collection").length > 0
            val size = element.getElementsByTagNameNS("*", "getcontentlength")
                .item(0)?.textContent?.toLongOrNull() ?: -1L
            result += RemoteFile(
                name = decoded.trimEnd('/').substringAfterLast('/'),
                path = decoded,
                isDirectory = isCollection,
                size = size,
            )
        }
        return result
    }

    private fun parentOf(path: String): String {
        val normalized = path.trimEnd('/')
        val idx = normalized.lastIndexOf('/')
        return if (idx <= 0) "/" else normalized.substring(0, idx)
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            // 列目录是一次性 PROPFIND：不复用连接池，避免服务端提前关闭时
            // 复用到已死连接（真机报 "unexpected end of stream"）
            .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .build()

        private val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8" ?>""" +
            """<d:propfind xmlns:d="DAV:">""" +
            """<d:prop><d:getcontentlength/><d:getlastmodified/>""" +
            """<d:resourcetype/><d:displayname/></d:prop></d:propfind>"""
    }
}
