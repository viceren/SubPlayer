package com.replica.core.network.client.openlist

import com.replica.core.common.AppLog
import com.replica.core.network.client.OpenedStream
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.client.webdav.WebDavClient
import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.RemoteFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FilterInputStream
import java.io.IOException
import java.time.OffsetDateTime

/**
 * OpenList / Alist 网盘客户端（复刻文档 7.4 方案 B：纯 HTTP 客户端，不内嵌 Go 内核）。
 *
 * 协议：`POST /api/auth/login` 拿 token → `POST /api/fs/list` 列目录、
 * `POST /api/fs/get` 取元信息与 `raw_url`（带 sign）→ 直接 GET raw_url 播放。
 * token 只在内存缓存，过期（业务 code=401）自动重新登录一次；匿名连接不登录。
 */
class OpenListClient(
    override val connection: NetworkConnection,
    private val okHttpClient: OkHttpClient = WebDavClient.defaultClient(),
    private val secretProvider: suspend (String) -> String = { "" },
) : ProtocolClient {

    @Volatile
    private var token: String? = null
    private val loginMutex = Mutex()

    override suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        ensureToken()
        val normalized = normalize(path)
        val root = apiPost(
            "/api/fs/list",
            buildJsonObject {
                put("path", normalized)
                put("password", "")
                put("page", 1)
                put("per_page", 100)
                put("refresh", false)
            }.toString(),
        )
        val data = root["data"]?.jsonObject
        val content = data?.get("content").asArrayOrNull()
        val files = content.orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val isDir = obj["is_dir"]?.jsonPrimitive?.booleanOrNull ?: false
            RemoteFile(
                name = name,
                path = childPath(normalized, name),
                isDirectory = isDir,
                size = obj["size"]?.jsonPrimitive?.longOrNull ?: -1,
                lastModified = parseTime(obj["modified"]?.jsonPrimitive?.contentOrNull),
            )
        }
        DirectoryListing(path = normalized, files = files)
    }

    override suspend fun stat(path: String): RemoteFile = withContext(Dispatchers.IO) {
        ensureToken()
        val normalized = normalize(path)
        val root = apiPost(
            "/api/fs/get",
            buildJsonObject {
                put("path", normalized)
                put("password", "")
            }.toString(),
        )
        val data = root["data"]?.jsonObject ?: throw IOException("OpenList fs/get 无 data: $path")
        val name = data["name"]?.jsonPrimitive?.contentOrNull
            ?: normalized.trimEnd('/').substringAfterLast('/')
        RemoteFile(
            name = name,
            path = normalized,
            isDirectory = data["is_dir"]?.jsonPrimitive?.booleanOrNull ?: false,
            size = data["size"]?.jsonPrimitive?.longOrNull ?: -1,
            lastModified = parseTime(data["modified"]?.jsonPrimitive?.contentOrNull),
            mimeType = data["mime_type"]?.jsonPrimitive?.contentOrNull,
        )
    }

    override suspend fun exists(path: String): Boolean = runCatching { stat(path) }.isSuccess

    override suspend fun openRead(path: String): OpenedStream = withContext(Dispatchers.IO) {
        val rawUrl = rawUrlOf(path)
        val request = Request.Builder().url(rawUrl).get().build()
        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            response.close()
            throw IOException("OpenList GET ${response.code} for $path")
        }
        val body = response.body ?: throw IOException("OpenList GET 无响应体: $path")
        OpenedStream(
            input = object : FilterInputStream(body.byteStream()) {
                override fun close() {
                    super.close()
                    response.close()
                }
            },
            length = body.contentLength(),
            mimeType = body.contentType()?.toString(),
            supportsRange = response.header("Accept-Ranges")?.contains("bytes") == true ||
                response.header("Content-Range") != null,
        )
    }

    override suspend fun openReadRange(
        path: String,
        start: Long,
        endInclusive: Long,
    ): OpenedStream = withContext(Dispatchers.IO) {
        val rawUrl = rawUrlOf(path)
        val range = if (endInclusive >= start) "bytes=$start-$endInclusive" else "bytes=$start-"
        val request = Request.Builder()
            .url(rawUrl)
            .header("Range", range)
            .get()
            .build()
        val response = runCatching { okHttpClient.newCall(request).execute() }.getOrNull()
        if (response == null || !response.isSuccessful || response.code != 206) {
            response?.close()
            // 服务端不支持 Range：回退整段流（由基类跳过前 start 字节）
            return@withContext openReadFallback(path, start)
        }
        val body = response.body ?: run {
            response.close()
            return@withContext openReadFallback(path, start)
        }
        val total = body.contentLength()
        OpenedStream(
            input = object : FilterInputStream(body.byteStream()) {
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

    private suspend fun openReadFallback(path: String, start: Long): OpenedStream {
        val fallback = openRead(path)
        if (start <= 0L) return fallback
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
        token = null
    }

    /** 通过 `/api/fs/get` 拿带 sign 的 raw_url。 */
    private suspend fun rawUrlOf(path: String): String {
        ensureToken()
        val normalized = normalize(path)
        val root = apiPost(
            "/api/fs/get",
            buildJsonObject {
                put("path", normalized)
                put("password", "")
            }.toString(),
        )
        val data = root["data"]?.jsonObject ?: throw IOException("OpenList fs/get 无 data: $path")
        val raw = data["raw_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw IOException("OpenList fs/get 未返回 raw_url: $path")
        return if (raw.startsWith("http://") || raw.startsWith("https://")) raw
        else baseUrl() + (if (raw.startsWith("/")) raw else "/$raw")
    }

    private suspend fun ensureToken() {
        if (connection.anonymous || token != null) return
        loginMutex.withLock {
            if (token == null) login()
        }
    }

    private suspend fun login() {
        val password = secretProvider(connection.secretRef)
        val body = buildJsonObject {
            put("username", connection.username)
            put("password", password)
        }.toString()
        val request = Request.Builder()
            .url(baseUrl() + "/api/auth/login")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: throw IOException("OpenList 登录响应非 JSON (${response.code})")
            val code = root["code"]?.jsonPrimitive?.intOrNull ?: response.code
            if (code != 200) {
                throw IOException("OpenList 登录失败 code=$code: ${root["message"]?.jsonPrimitive?.contentOrNull}")
            }
            token = root["data"]?.jsonObject?.get("token")?.jsonPrimitive?.contentOrNull
            if (token.isNullOrBlank()) throw IOException("OpenList 登录成功但未返回 token")
        }
    }

    /** POST JSON 到 OpenList API；业务 code=401 时清 token 重登一次。 */
    private suspend fun apiPost(path: String, body: String, retryAuth: Boolean = true): JsonObject {
        val request = Request.Builder()
            .url(baseUrl() + path)
            .post(body.toRequestBody(JSON_MEDIA))
            .apply { token?.let { header("Authorization", "Bearer $it") } }
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: throw IOException("OpenList $path 响应非 JSON (${response.code})")
            val code = root["code"]?.jsonPrimitive?.intOrNull ?: response.code
            if (code == 401 && retryAuth && !connection.anonymous) {
                AppLog.w(TAG, "OpenList token 过期，重新登录")
                token = null
                loginMutex.withLock { if (token == null) login() }
                return apiPost(path, body, retryAuth = false)
            }
            if (code != 200) {
                throw IOException("OpenList $path 失败 code=$code: ${root["message"]?.jsonPrimitive?.contentOrNull}")
            }
            return root
        }
    }

    private fun baseUrl(): String {
        val scheme = if (connection.useTls) "https" else "http"
        val defaultPort = if (connection.useTls) 443 else 80
        val portPart = if (connection.port <= 0 || connection.port == defaultPort) "" else ":${connection.port}"
        return "$scheme://${connection.host}$portPart"
    }

    private fun normalize(path: String): String {
        val p = path.trim()
        if (p.isEmpty() || p == "/") return "/"
        val withSlash = if (p.startsWith("/")) p else "/$p"
        return withSlash.trimEnd('/').ifEmpty { "/" }
    }

    private fun childPath(parent: String, name: String): String =
        if (parent == "/") "/$name" else "$parent/$name"

    private fun parseTime(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .recoverCatching { java.time.Instant.parse(value).toEpochMilli() }
            .getOrDefault(0L)
    }

    private fun JsonElement?.asArrayOrNull(): JsonArray? = when (this) {
        null, is JsonNull -> null
        is JsonArray -> this
        else -> null
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        private const val TAG = "OpenListClient"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
