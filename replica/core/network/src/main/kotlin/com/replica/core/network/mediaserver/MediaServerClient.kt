package com.replica.core.network.mediaserver

import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/** 网络媒体库类型。 */
enum class MediaServerType {
    PLEX, EMBY, NAVIDROME;

    companion object {
        fun fromKey(key: String?): MediaServerType = when (key?.uppercase()) {
            "PLEX" -> PLEX
            "EMBY", "JELLYFIN" -> EMBY
            "NAVIDROME", "SUBSONIC" -> NAVIDROME
            else -> EMBY
        }
    }
}

/** 媒体库中的一首可播放曲目。 */
data class MediaTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val streamUrl: String,
)

/**
 * 网络媒体库客户端（Plex / Emby(Jellyfin) / Navidrome(Subsonic)）。
 *
 * 纯 HTTP + JSON，无原生依赖；认证 token 只存内存。凭据调用方从加密偏好按需取。
 */
class MediaServerClient(
    val type: MediaServerType,
    val baseUrl: String,
    private val username: String,
    private val password: String,
    private val okHttp: OkHttpClient = OkHttpClient(),
) {
    @Volatile
    private var token: String? = null
    @Volatile
    private var userId: String? = null

    private val root = baseUrl.trim().trimEnd('/')

    /** 认证并缓存 token；返回是否成功。 */
    suspend fun authenticate(): Boolean = withContext(Dispatchers.IO) {
        when (type) {
            MediaServerType.PLEX -> authenticatePlex()
            MediaServerType.EMBY -> authenticateEmby()
            MediaServerType.NAVIDROME -> pingSubsonic()
        }
    }

    /** 拉取音频库列表（最多 200 首）。 */
    suspend fun listAudio(): List<MediaTrack> = withContext(Dispatchers.IO) {
        when (type) {
            MediaServerType.PLEX -> listPlex()
            MediaServerType.EMBY -> listEmby()
            MediaServerType.NAVIDROME -> listNavidrome()
        }
    }

    // ---------------------------------------------------------------- Plex
    private fun authenticatePlex(): Boolean {
        val url = "$root/users/sign_in.json?user%5Blogin%5D=${enc(username)}&user%5Bpassword%5D=${enc(password)}"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(EMPTY_BODY)
            .build()
        okHttp.newCall(req).execute().use { resp ->
            val obj = resp.asJsonObject() ?: return false
            val t = obj["user"]?.jsonObject?.get("authentication_token")?.jsonPrimitive?.contentOrNull
            token = t?.takeIf { it.isNotBlank() }
            return token != null
        }
    }

    private fun listPlex(): List<MediaTrack> {
        ensureToken()
        val req = Request.Builder()
            .url("$root/library/all?type=10&X-Plex-Token=${enc(token.orEmpty())}")
            .header("Accept", "application/json")
            .get().build()
        okHttp.newCall(req).execute().use { resp ->
            val obj = resp.asJsonObject() ?: return emptyList()
            val arr = obj["MediaContainer"]?.jsonObject?.get("Metadata").asArrayOrNull()
            return arr.orEmpty().mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val ratingKey = o["ratingKey"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val partId = o["Media"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("Part")?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: ratingKey
                MediaTrack(
                    id = ratingKey,
                    title = o["title"]?.jsonPrimitive?.contentOrNull ?: "未命名",
                    artist = o["artist"]?.jsonPrimitive?.contentOrNull ?: "未知艺术家",
                    album = o["album"]?.jsonPrimitive?.contentOrNull ?: "未知专辑",
                    durationMs = (o["duration"]?.jsonPrimitive?.longOrNull ?: 0L),
                    streamUrl = "$root/library/parts/$partId/file?X-Plex-Token=${enc(token.orEmpty())}",
                )
            }
        }
    }

    // ---------------------------------------------------------------- Emby/Jellyfin
    private fun authenticateEmby(): Boolean {
        val body = """{"Username":"${esc(username)}","Pw":"${esc(password)}"}"""
            .toRequestBody(JSON_MEDIA)
        val req = Request.Builder()
            .url("$root/Users/AuthenticateByName")
            .header("X-Emby-Authorization", "MediaBrowser Client=\"SubPlayer\", Device=\"Android\", DeviceId=\"subplayer\", Version=\"1.0\", Token=\"\"")
            .header("Accept", "application/json")
            .post(body).build()
        okHttp.newCall(req).execute().use { resp ->
            val obj = resp.asJsonObject() ?: return false
            token = obj["AccessToken"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            userId = obj["User"]?.jsonObject?.get("Id")?.jsonPrimitive?.contentOrNull
            return token != null
        }
    }

    private fun listEmby(): List<MediaTrack> {
        ensureToken()
        val uid = userId ?: return emptyList()
        val req = Request.Builder()
            .url("$root/Users/$uid/Items?Type=Audio&Limit=200&api_key=${enc(token.orEmpty())}")
            .header("Accept", "application/json")
            .get().build()
        okHttp.newCall(req).execute().use { resp ->
            val obj = resp.asJsonObject() ?: return emptyList()
            val arr = obj["Items"].asArrayOrNull()
            return arr.orEmpty().mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val id = o["Id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val artists = o["Artists"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
                val ticks = o["RunTimeTicks"]?.jsonPrimitive?.longOrNull ?: 0L
                MediaTrack(
                    id = id,
                    title = o["Name"]?.jsonPrimitive?.contentOrNull ?: "未命名",
                    artist = artists ?: "未知艺术家",
                    album = o["Album"]?.jsonPrimitive?.contentOrNull ?: "未知专辑",
                    durationMs = ticks / 10_000L,
                    streamUrl = "$root/Audio/$id/stream?api_key=${enc(token.orEmpty())}",
                )
            }
        }
    }

    // ---------------------------------------------------------------- Navidrome / Subsonic
    private fun pingSubsonic(): Boolean {
        val req = Request.Builder()
            .url(subsonicUrl("ping"))
            .get().build()
        okHttp.newCall(req).execute().use { resp ->
            val obj = resp.asJsonObject() ?: return false
            val inner = obj["subsonic-response"]?.jsonObject ?: return false
            val ok = inner["status"]?.jsonPrimitive?.contentOrNull?.equals("ok", true) == true
            if (ok) token = "ok" // Subsonic 每次请求带 u/p，不需要额外 token
            return ok
        }
    }

    private fun listNavidrome(): List<MediaTrack> {
        val req = Request.Builder()
            .url(subsonicUrl("search3") + "&query=&songCount=200&albumCount=0&artistCount=0")
            .get().build()
        okHttp.newCall(req).execute().use { resp ->
            val obj = resp.asJsonObject() ?: return emptyList()
            val songs = obj["subsonic-response"]?.jsonObject
                ?.get("searchResult3")?.jsonObject
                ?.get("song").asArrayOrNull()
            return songs.orEmpty().mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                MediaTrack(
                    id = id,
                    title = o["title"]?.jsonPrimitive?.contentOrNull ?: "未命名",
                    artist = o["artist"]?.jsonPrimitive?.contentOrNull ?: "未知艺术家",
                    album = o["album"]?.jsonPrimitive?.contentOrNull ?: "未知专辑",
                    durationMs = (o["duration"]?.jsonPrimitive?.intOrNull ?: 0) * 1000L,
                    streamUrl = subsonicUrl("stream") + "&id=${enc(id)}",
                )
            }
        }
    }

    private fun subsonicUrl(method: String): String =
        "$root/rest/$method?u=${enc(username)}&p=${enc(password)}&v=1.16.1&c=SubPlayer&f=json"

    private fun ensureToken() {
        if (token == null) throw IOException("尚未认证，请先调用 authenticate()")
    }

    private fun okhttp3.Response.asJsonObject(): JsonObject? {
        val text = body?.string().orEmpty()
        if (!isSuccessful) throw IOException("HTTP ${code}: ${text.take(200)}")
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun esc(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun JsonElement?.asArrayOrNull(): JsonArray? = when (this) {
        null -> null
        is JsonArray -> this
        else -> null
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val EMPTY_BODY = ByteArray(0).toRequestBody(null)
    }
}
