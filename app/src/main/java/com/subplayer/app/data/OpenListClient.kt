package com.subplayer.app.data

import android.net.Uri
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * AList / OpenList gateway client.
 *
 * Endpoints used (AList v3 API):
 *   POST /api/auth/login   {username, password} -> {data:{token}}
 *   POST /api/fs/list      {path, password, page, per_page, refresh} -> {data:{content:[...]}}
 *   GET  /d/<path>         direct stream URL (optionally with ?sign= for protected storage)
 *
 * Playback goes straight to the HTTP direct link, so ExoPlayer can use it as-is.
 */
class OpenListClient(
  private val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build(),
) {

  private val tokens = ConcurrentHashMap<String, String>()

  private fun base(connection: RemoteConnection): String =
    connection.address.trim().trimEnd('/')

  /** AList tokens expire; cache per server+user and re-login on 401. */
  private fun token(connection: RemoteConnection, forceRefresh: Boolean = false): String {
    val key = "${base(connection)}|${connection.username}"
    if (!forceRefresh) tokens[key]?.let { return it }

    val body = JSONObject()
      .put("username", connection.username)
      .put("password", connection.password)
      .toString()
      .toRequestBody(JSON)
    val request = Request.Builder()
      .url("${base(connection)}/api/auth/login")
      .post(body)
      .build()

    http.newCall(request).execute().use { response ->
      val text = response.body.string()
      if (!response.isSuccessful) {
        throw IOException(if (response.code == 401 || response.code == 400) "账号或密码错误" else "登录失败 HTTP ${response.code}")
      }
      val json = runCatching { JSONObject(text) }.getOrElse { throw IOException("登录响应不是合法 JSON") }
      val data = json.optJSONObject("data")
      val fresh = data?.optString("token").orEmpty()
      if (fresh.isBlank()) {
        throw IOException(json.optString("message").ifBlank { "登录响应缺少 token" })
      }
      tokens[key] = fresh
      return fresh
    }
  }

  fun list(connection: RemoteConnection, path: String): List<RemoteEntry> {
    val cleanPath = if (path.isBlank()) "/" else path
    return requestList(connection, cleanPath, forceRefresh = false)
      ?: requestList(connection, cleanPath, forceRefresh = true)
      ?: throw IOException("目录读取失败")
  }

  private fun requestList(
    connection: RemoteConnection,
    path: String,
    forceRefresh: Boolean,
  ): List<RemoteEntry>? {
    val body = JSONObject()
      .put("path", path)
      .put("password", "")
      .put("page", 1)
      .put("per_page", 1000)
      .put("refresh", false)
      .toString()
      .toRequestBody(JSON)

    val request = Request.Builder()
      .url("${base(connection)}/api/fs/list")
      .post(body)
      .header("Authorization", token(connection, forceRefresh))
      .build()

    http.newCall(request).execute().use { response ->
      if (response.code == 401) return null // caller retries with a fresh token
      if (!response.isSuccessful) throw IOException("目录读取失败 HTTP ${response.code}")
      val json = runCatching { JSONObject(response.body.string()) }.getOrNull()
        ?: throw IOException("目录响应不是合法 JSON")
      if (json.optInt("code", -1) != 200) {
        throw IOException(json.optString("message").ifBlank { "服务端返回 code=${json.optInt("code")}" })
      }
      val content = json.optJSONObject("data")?.optJSONArray("content") ?: return emptyList()

      val entries = mutableListOf<RemoteEntry>()
      for (i in 0 until content.length()) {
        val item = content.optJSONObject(i) ?: continue
        val name = item.optString("name")
        if (name.isBlank()) continue
        val isDir = item.optBoolean("is_dir")
        val childPath = if (path == "/") "/$name" else "$path/$name"
        entries += RemoteEntry(
          name = name,
          path = if (isDir) "$childPath/" else childPath,
          isDirectory = isDir,
          sizeBytes = item.optLong("size", 0L),
        )
      }
      return entries.sortedWith(
        compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase() },
      )
    }
  }

  /** Direct stream URL; AList serves files under /d/ with the same relative path. */
  fun streamUrl(connection: RemoteConnection, entryPath: String): String {
    val raw = entryPath.trim()
    val encoded = raw.split('/').filter { it.isNotEmpty() }.joinToString("/") {
      Uri.encode(it)
    }
    return "${base(connection)}/d/$encoded"
  }

  fun clearToken(connection: RemoteConnection) {
    tokens.remove("${base(connection)}|${connection.username}")
  }

  private companion object {
    val JSON = "application/json".toMediaType()
  }
}
