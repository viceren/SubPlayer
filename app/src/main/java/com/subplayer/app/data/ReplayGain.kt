package com.subplayer.app.data

import androidx.core.content.edit
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

/**
 * ReplayGain loudness normalisation (NeoPlayer report §12.5: `GainControl` +
 * `ReplayGainScanner` with taglib metadata).
 *
 * Track gain/peak usually come from tag metadata (`REPLAYGAIN_TRACK_GAIN` in dB);
 * album gain smooths whole-album loudness. Applying the gain is a pure attenuation so
 * the math can be unit-tested without audio hardware.
 */
enum class ReplayGainMode(val label: String) {
  OFF("关闭"),
  TRACK("单曲"),
  ALBUM("专辑"),
}

data class ReplayGainInfo(
  val trackGainDb: Double? = null,
  val trackPeakDb: Double? = null,
  val albumGainDb: Double? = null,
  val albumPeakDb: Double? = null,
)

data class ReplayGainSettings(
  val mode: ReplayGainMode = ReplayGainMode.OFF,
  /** Extra headroom in dB so loud tracks never clip (mpv `replaygain=track|album`). */
  val preAmpDb: Double = 0.0,
  val preventClipping: Boolean = true,
  val targetGainDb: Double = -18.0,
)

/**
 * Linear gain factor for [info] under [settings]; 1.0 means "do not touch".
 * Peak limiting is applied when [ReplayGainSettings.preventClipping] is on and applying
 * the plain gain would push the peak past 0 dBFS.
 */
fun replayGainFactor(info: ReplayGainInfo, settings: ReplayGainSettings): Double {
  if (settings.mode == ReplayGainMode.OFF) return 1.0
  val gainDb = when (settings.mode) {
    ReplayGainMode.TRACK -> info.trackGainDb
    ReplayGainMode.ALBUM -> info.albumGainDb
    ReplayGainMode.OFF -> null
  } ?: return 1.0

  val appliedDb = gainDb + settings.preAmpDb
  var factor = 10.0.pow(appliedDb / 20.0)

  if (settings.preventClipping) {
    val peak = when (settings.mode) {
      ReplayGainMode.TRACK -> info.trackPeakDb
      ReplayGainMode.ALBUM -> info.albumPeakDb
      ReplayGainMode.OFF -> null
    }
    if (peak != null) {
      val resultingPeakDb = peak + appliedDb
      if (resultingPeakDb > 0.0) {
        factor *= 10.0.pow(-resultingPeakDb / 20.0)
      }
    }
  }
  return factor.coerceIn(0.0, 8.0)
}

/**
 * Stores gains in JSON, one entry per uri, so repeated playback does not rescan the file.
 */
class ReplayGainStore(private val context: android.content.Context) {

  private val prefs = context.getSharedPreferences("subplayer_replaygain", android.content.Context.MODE_PRIVATE)

  fun load(): Map<String, ReplayGainInfo> {
    val raw = prefs.getString(KEY, null) ?: return emptyMap()
    val root = org.json.JSONObject(raw)
    val out = mutableMapOf<String, ReplayGainInfo>()
    root.keys().forEach { uri ->
      val obj = root.optJSONObject(uri) ?: return@forEach
      out[uri] = ReplayGainInfo(
        trackGainDb = obj.optDouble("tg", Double.NaN).takeIf { !it.isNaN() },
        trackPeakDb = obj.optDouble("tp", Double.NaN).takeIf { !it.isNaN() },
        albumGainDb = obj.optDouble("ag", Double.NaN).takeIf { !it.isNaN() },
        albumPeakDb = obj.optDouble("ap", Double.NaN).takeIf { !it.isNaN() },
      )
    }
    return out
  }

  fun put(uri: String, info: ReplayGainInfo) {
    val map = load().toMutableMap()
    map[uri] = info
    val root = org.json.JSONObject()
    map.forEach { (uri, info) ->
      val obj = org.json.JSONObject()
      info.trackGainDb?.let { obj.put("tg", it) }
      info.trackPeakDb?.let { obj.put("tp", it) }
      info.albumGainDb?.let { obj.put("ag", it) }
      info.albumPeakDb?.let { obj.put("ap", it) }
      root.put(uri, obj)
    }
    prefs.edit { putString(KEY, root.toString()) }
  }

  fun remove(uri: String) {
    val map = load().toMutableMap()
    map.remove(uri)
    val root = org.json.JSONObject()
    map.forEach { (uri, info) ->
      val obj = org.json.JSONObject()
      info.trackGainDb?.let { obj.put("tg", it) }
      info.trackPeakDb?.let { obj.put("tp", it) }
      info.albumGainDb?.let { obj.put("ag", it) }
      info.albumPeakDb?.let { obj.put("ap", it) }
      root.put(uri, obj)
    }
    prefs.edit { putString(KEY, root.toString()) }
  }

  fun clear() {
    prefs.edit { remove(KEY) }
  }

  private companion object {
    const val KEY = "gains"
  }
}

/**
 * Parse a `REPLAYGAIN_*` tag value: " −6.0 dB" → -6.0. Returns null when missing.
 */
fun parseReplayGainTag(raw: String?): Double? {
  if (raw.isNullOrBlank()) return null
  val match = Regex("""-?\d+(?:\.\d+)?""").find(raw.trim()) ?: return null
  return match.value.toDoubleOrNull()
}

/** Peak value is often stored as a fraction (0..1); convert to dBFS. */
fun peakToDb(linear: Double): Double =
  if (linear <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(abs(linear))