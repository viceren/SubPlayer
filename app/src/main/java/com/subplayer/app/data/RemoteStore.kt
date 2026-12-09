package com.subplayer.app.data

import androidx.core.content.edit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A saved network location: WebDAV today, SMB in the same shape. */
data class RemoteConnection(
  val id: String,
  val kind: Kind,
  val name: String,
  val address: String,
  val username: String,
  val password: String,
) {
  enum class Kind { WEBDAV, SMB, JELLYFIN, FTP, OPENLIST }
}

/** One row returned by a remote listing. */
data class RemoteEntry(
  val name: String,
  val path: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
)

class RemoteStore(context: Context) {

  private val prefs = context.getSharedPreferences("remote_connections", Context.MODE_PRIVATE)

  fun load(): List<RemoteConnection> {
    val raw = prefs.getString(KEY, null) ?: return emptyList()
    return runCatching {
      val array = JSONArray(raw)
      buildList {
        for (i in 0 until array.length()) {
          val item = array.getJSONObject(i)
          add(
            RemoteConnection(
              id = item.getString("id"),
              kind = runCatching {
                RemoteConnection.Kind.valueOf(item.getString("kind"))
              }.getOrDefault(RemoteConnection.Kind.WEBDAV),
              name = item.getString("name"),
              address = item.getString("address"),
              username = item.optString("username"),
              password = item.optString("password"),
            ),
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  fun add(connection: RemoteConnection) {
    val existing = load().filterNot { it.id == connection.id }
    save(existing + connection)
  }

  fun remove(id: String) {
    save(load().filterNot { it.id == id })
  }

  private fun save(items: List<RemoteConnection>) {
    val array = JSONArray()
    items.forEach { item ->
      array.put(
        JSONObject().apply {
          put("id", item.id)
          put("kind", item.kind.name)
          put("name", item.name)
          put("address", item.address)
          put("username", item.username)
          put("password", item.password)
        },
      )
    }
    prefs.edit { putString(KEY, array.toString()) }
  }

  companion object {
    private const val KEY = "connections"

    fun newId(): String = UUID.randomUUID().toString()
  }
}

private val VIDEO_EXTENSIONS = setOf(
  "mp4", "mkv", "avi", "ts", "mov", "flv", "webm", "m4v", "mpg", "mpeg", "wmv", "iso", "rmvb",
)

/** True when the file name carries a playable video extension. */
fun isPlayable(name: String): Boolean {
  val extension = name.substringAfterLast('.', "").lowercase()
  return extension in VIDEO_EXTENSIONS
}

private val SUBTITLE_EXTENSIONS = setOf("srt", "ass", "ssa", "vtt")

/**
 * Matches `Movie.srt` or `Movie.zh.srt` for `Movie.mp4` in the same remote folder.
 * Pure function — unit-testable on the JVM.
 */
fun findRemoteSubtitle(entries: List<RemoteEntry>, videoName: String): RemoteEntry? {
  val stem = videoName.substringBeforeLast('.', videoName).lowercase()
  if (stem.isEmpty()) return null
  return entries
    .filter { !it.isDirectory }
    .filter { it.name.substringAfterLast('.', "").lowercase() in SUBTITLE_EXTENSIONS }
    .filter { entry ->
      val entryStem = entry.name.substringBeforeLast('.', entry.name).lowercase()
      entryStem == stem || entryStem.startsWith("$stem.")
    }
    .minByOrNull { it.name.length }
}
