package com.subplayer.app.data

import androidx.core.content.edit

import android.content.Context
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cloud sync of settings + playback progress through a WebDAV folder.
 *
 * Deliberately server-agnostic: the user points it at any WebDAV home (NAS, AList,
 * Nextcloud…) and we keep a single `subplayer/sync.json` document there.
 */
class CloudSync(
  private val context: Context,
  /** The live app instance, so a download repaints settings immediately. */
  private val settings: SettingsStore,
) {

  private val http = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

  private val prefs = context.getSharedPreferences("cloud_sync", Context.MODE_PRIVATE)
  private val playback = PlaybackPrefs(context)

  fun lastSyncAt(): Long = prefs.getLong(KEY_LAST_SYNC, 0L)

  fun targetAddress(): String? = prefs.getString(KEY_ADDRESS, null)

  fun setTarget(address: String?) {
    prefs.edit { if (address == null) remove(KEY_ADDRESS) else putString(KEY_ADDRESS, address) }
  }

  fun autoSyncEnabled(): Boolean = prefs.getBoolean(KEY_AUTO, false)

  fun setAutoSync(enabled: Boolean) {
    prefs.edit { putBoolean(KEY_AUTO, enabled) }
  }

  /** Build the document that gets uploaded. */
  fun buildPayload(): JSONObject {
    val root = JSONObject()
    root.put("version", 1)
    root.put("updatedAt", System.currentTimeMillis())
    root.put("settings", JSONObject().also { settings.exportTo(it) })
    val positions = JSONObject()
    playback.exportPositions().forEach { (uri, value) ->
      positions.put(uri, JSONObject().put("pos", value.first).put("dur", value.second))
    }
    root.put("positions", positions)
    return root
  }

  fun upload(connection: RemoteConnection): Unit {
    val payload = buildPayload().toString()
    val url = "${base(connection)}$FILE_PATH"
    ensureParents(connection)

    val request = Request.Builder()
      .url(url)
      .put(payload.toRequestBody(JSON))
      .apply { auth(connection)?.let { header("Authorization", it) } }
      .build()

    http.newCall(request).execute().use { response ->
      if (!response.isSuccessful) throw IOException("上传失败 HTTP ${response.code}")
    }
    prefs.edit { putLong(KEY_LAST_SYNC, System.currentTimeMillis()) }
  }

  /** Download + merge into local state; returns the remote update timestamp. */
  fun download(connection: RemoteConnection): Long {
    val url = "${base(connection)}$FILE_PATH"
    val request = Request.Builder()
      .url(url)
      .get()
      .apply { auth(connection)?.let { header("Authorization", it) } }
      .build()

    val text = http.newCall(request).execute().use { response ->
      if (response.code == 404) throw IOException("云端还没有同步数据")
      if (!response.isSuccessful) throw IOException("下载失败 HTTP ${response.code}")
      response.body.string()
    }

    val root = runCatching { JSONObject(text) }.getOrElse { throw IOException("云端数据不是合法 JSON") }
    root.optJSONObject("settings")?.let { settings.importFrom(it) }
    root.optJSONObject("positions")?.let { positions ->
      val map = linkedMapOf<String, Pair<Long, Long>>()
      positions.keys().forEach { uri ->
        val item = positions.optJSONObject(uri) ?: return@forEach
        map[uri] = item.optLong("pos") to item.optLong("dur")
      }
      playback.importPositions(map)
    }
    prefs.edit { putLong(KEY_LAST_SYNC, System.currentTimeMillis()) }
    return root.optLong("updatedAt", 0L)
  }

  /** WebDAV needs the collection to exist before PUT; ignore "already exists". */
  private fun ensureParents(connection: RemoteConnection) {
    val parent = "${base(connection)}subplayer/"
    val request = Request.Builder()
      .url(parent)
      .method("MKCOL", null)
      .apply { auth(connection)?.let { header("Authorization", it) } }
      .build()
    runCatching { http.newCall(request).execute().close() }
  }

  private fun base(connection: RemoteConnection): String =
    connection.address.trim().let { if (it.endsWith("/")) it else "$it/" }

  private fun auth(connection: RemoteConnection): String? =
    if (connection.username.isBlank()) null
    else Credentials.basic(connection.username, connection.password)

  private companion object {
    val JSON = "application/json".toMediaType()
    const val FILE_PATH = "subplayer/sync.json"
    const val KEY_LAST_SYNC = "last_sync_at"
    const val KEY_ADDRESS = "target_address"
    const val KEY_AUTO = "auto_sync"
  }
}
