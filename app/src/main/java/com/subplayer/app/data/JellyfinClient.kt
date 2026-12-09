package com.subplayer.app.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Jellyfin / Emby client covering the four calls SubPlayer needs:
 * authenticate, list libraries, list items, and a direct-play stream URL.
 *
 * Emby shares the same REST shape, so the same client serves both.
 */
class JellyfinClient(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build(),
) {

  data class Session(val server: String, val token: String, val userId: String)

  private val sessions = ConcurrentHashMap<String, Session>()

  fun list(connection: RemoteConnection, path: String): List<RemoteEntry> {
    val session = session(connection)
    return when {
      path.isBlank() || path == "/" -> {
        val json = get("${session.server}/Users/${session.userId}/Views?api_key=${session.token}")
        json.optJSONArray("Items").mapObjects { item ->
          RemoteEntry(
            name = item.optString("Name", "媒体库"),
            path = "/v/${item.optString("Id")}/",
            isDirectory = true,
            sizeBytes = 0L,
          )
        }
      }

      path.startsWith("/v/") || path.startsWith("/i/") -> {
        val parentId = path.trim('/').substringAfter('/')
        val json = get(
          "${session.server}/Users/${session.userId}/Items" +
            "?parentId=$parentId&fields=MediaSources&api_key=${session.token}",
        )
        json.optJSONArray("Items").mapObjects { item ->
          val id = item.optString("Id")
          val name = item.optString("Name", id)
          val type = item.optString("Type")
          val isFolder = item.optBoolean("IsFolder") || type in FOLDER_TYPES
          RemoteEntry(
            name = name,
            path = if (isFolder) "/i/$id/" else "/f/$id/$name",
            isDirectory = isFolder,
            sizeBytes = 0L,
          )
        }
      }

      else -> emptyList()
    }
  }

  fun streamUrl(connection: RemoteConnection, entryPath: String): String {
    val session = session(connection)
    val itemId = entryPath.trim('/').removePrefix("f/").substringBefore('/')
    return "${session.server}/Videos/$itemId/stream?static=true&api_key=${session.token}"
  }

  fun session(connection: RemoteConnection): Session {
    val server = connection.address.trim().trimEnd('/')
    val key = "$server|${connection.username}|${connection.password}"
    sessions[key]?.let { return it }

    val body = JSONObject()
      .put("Username", connection.username)
      .put("Pw", connection.password)
      .toString()
      .toRequestBody(JSON_MEDIA_TYPE)
    val request = Request.Builder()
      .url("$server/Users/AuthenticateByName")
      .post(body)
      .header("Authorization", DEVICE_HEADER)
      .build()

    client.newCall(request).execute().use { response ->
      if (response.code == 401 || response.code == 403) {
        throw IOException("账号或密码错误 (HTTP ${response.code})")
      }
      if (!response.isSuccessful) throw IOException("登录失败 HTTP ${response.code}")
      val json = JSONObject(response.body.string())
      val token = json.optString("AccessToken")
      val userId = json.optJSONObject("User")?.optString("Id").orEmpty()
      if (token.isBlank() || userId.isBlank()) throw IOException("登录响应缺少 AccessToken/UserId")
      val session = Session(server, token, userId)
      sessions[key] = session
      return session
    }
  }

  private fun get(url: String): JSONObject {
    val request = Request.Builder().url(url).header("Authorization", DEVICE_HEADER).build()
    client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
      return JSONObject(response.body.string())
    }
  }

  private fun JSONArray?.mapObjects(
    transform: (JSONObject) -> RemoteEntry,
  ): List<RemoteEntry> {
    if (this == null) return emptyList()
    val result = mutableListOf<RemoteEntry>()
    for (i in 0 until length()) {
      optJSONObject(i)?.let { result += transform(it) }
    }
    return result
  }

  private companion object {
    val JSON_MEDIA_TYPE = "application/json".toMediaType()
    const val DEVICE_HEADER =
      "MediaBrowser Client=\"SubPlayer\", Device=\"Android\", DeviceId=\"subplayer\", Version=\"0.1.0\""
    val FOLDER_TYPES = setOf(
      "Folder", "Series", "Season", "CollectionFolder", "BoxSet", "Playlist", "MusicAlbum",
    )
  }
}
