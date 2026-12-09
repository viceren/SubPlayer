package com.subplayer.app.data

import androidx.core.content.edit

import android.content.Context
import org.json.JSONObject

/**
 * Playback resume state, keyed by content URI.
 *
 * Stored as one JSON map so a snapshot can be exported for cloud sync — hashed
 * preference keys (the previous scheme) would not survive a different device.
 */
class PlaybackPrefs(context: Context) {

  private val prefs = context.getSharedPreferences("subplayer_playback", Context.MODE_PRIVATE)

  private fun entries(): MutableMap<String, Pair<Long, Long>> {
    val raw = prefs.getString(KEY_POSITIONS, null) ?: return linkedMapOf()
    return runCatching {
      val json = JSONObject(raw)
      val map = linkedMapOf<String, Pair<Long, Long>>()
      json.keys().forEach { uri ->
        val item = json.optJSONObject(uri) ?: return@forEach
        map[uri] = item.optLong("pos", 0L) to item.optLong("dur", 0L)
      }
      map
    }.getOrDefault(linkedMapOf())
  }

  private fun persist(map: Map<String, Pair<Long, Long>>) {
    val json = JSONObject()
    map.forEach { (uri, value) ->
      json.put(uri, JSONObject().put("pos", value.first).put("dur", value.second))
    }
    prefs.edit { putString(KEY_POSITIONS, json.toString()) }
  }

  fun positionOf(uri: String): Long = entries()[uri]?.first ?: 0L

  fun savePosition(uri: String, positionMs: Long, durationMs: Long = 0L) {
    if (positionMs <= 0L) return
    if (durationMs > 0L && positionMs > durationMs - END_THRESHOLD_MS) {
      clearPosition(uri)
      return
    }
    val map = entries()
    map[uri] = positionMs to durationMs
    // Keep the snapshot bounded: drop the oldest half when it grows too large.
    if (map.size > MAX_ENTRIES) {
      val trimmed = map.entries.drop(map.size - MAX_ENTRIES / 2)
      persist(trimmed.associate { it.key to it.value })
      return
    }
    persist(map)
  }

  fun clearPosition(uri: String) {
    val map = entries()
    if (map.remove(uri) != null) persist(map)
  }

  /** All resume points, for cloud sync. */
  fun exportPositions(): Map<String, Pair<Long, Long>> = entries()

  fun importPositions(incoming: Map<String, Pair<Long, Long>>) {
    persist(mergePositions(entries(), incoming))
  }

  fun lastUri(): String? = prefs.getString(KEY_LAST, null)

  fun setLastUri(uri: String) {
    prefs.edit { putString(KEY_LAST, uri) }
  }

  fun lastExternalSubtitle(): String? = prefs.getString(KEY_SUBTITLE, null)

  fun setLastExternalSubtitle(uri: String?) {
    prefs.edit { if (uri == null) remove(KEY_SUBTITLE) else putString(KEY_SUBTITLE, uri) }
  }

  private companion object {
    const val KEY_POSITIONS = "positions_json"
    const val KEY_LAST = "last_uri"
    const val KEY_SUBTITLE = "last_subtitle_uri"
    const val END_THRESHOLD_MS = 3_000L
    const val MAX_ENTRIES = 500
  }
}

/**
 * Pure merge: keep the further-along position per URI so syncing two devices
 * never regresses progress. Top-level so it is unit-testable on the JVM.
 */
internal fun mergePositions(
  current: Map<String, Pair<Long, Long>>,
  incoming: Map<String, Pair<Long, Long>>,
): Map<String, Pair<Long, Long>> {
  val merged = current.toMutableMap()
  incoming.forEach { (uri, value) ->
    val existing = merged[uri]
    if (existing == null || value.first > existing.first) merged[uri] = value
  }
  return merged
}
