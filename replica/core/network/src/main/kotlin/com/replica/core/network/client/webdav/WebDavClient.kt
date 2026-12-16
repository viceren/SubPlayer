package com.replica.core.network.client.webdav

import com.replica.core.network.client.OpenedStream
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
            DirectoryListing(path = path, files = parseMultiStatus(response.body!!.byteStream(), path))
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
        val suffix = if (path.startsWith("/")) path else "/$path"
        return "$scheme://${connection.host}$port$base$suffix"
    }

    private fun parseMultiStatus(input: InputStream, basePath: String): List<RemoteFile> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
        val nodes = doc.getElementsByTagNameNS("*", "response")
        val result = mutableListOf<RemoteFile>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as org.w3c.dom.Element
            val href = element.getElementsByTagNameNS("*", "href").item(0)?.textContent ?: continue
            val decoded = java.net.URLDecoder.decode(href, "UTF-8")
            if (decoded.trimEnd('/') == basePath.trimEnd('/')) continue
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
            .build()

        private val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8" ?>""" +
            """<d:propfind xmlns:d="DAV:">""" +
            """<d:prop><d:getcontentlength/><d:getlastmodified/>""" +
            """<d:resourcetype/><d:displayname/></d:prop></d:propfind>"""
    }
}
