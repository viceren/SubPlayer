package com.subplayer.app.data

import androidx.core.content.edit

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class VideoSort { NAME, DATE, SIZE }

/** Two playback engines: Media3/ExoPlayer (default) or MPV for hard formats. */
enum class VideoEngine { MEDIA3, MPV }

/**
 * User settings. Values are Compose state so every screen reacts immediately,
 * and each setter persists to SharedPreferences.
 */
class SettingsStore(private val context: Context) {

  private val prefs = context.getSharedPreferences("subplayer_settings", Context.MODE_PRIVATE)

  var themeMode by mutableStateOf(readTheme())
    private set
  var videoSort by mutableStateOf(readSort())
    private set
  var resumeEnabled by mutableStateOf(prefs.getBoolean(KEY_RESUME, true))
    private set
  var autoSubtitleEnabled by mutableStateOf(prefs.getBoolean(KEY_AUTO_SUBTITLE, true))
    private set
  var videoEngine by mutableStateOf(readEngine())
    private set
  var proUnlocked by mutableStateOf(prefs.getBoolean(KEY_PRO, false))
    private set
  var danmakuConfig by mutableStateOf(readDanmaku())
    private set
  var playbackSpeed by mutableStateOf(prefs.getFloat(KEY_SPEED, 1.0f))
    private set
  var audioDelayMs by mutableStateOf(prefs.getInt(KEY_AUDIO_DELAY, 0))
    private set
  var subtitleDelayMs by mutableStateOf(prefs.getInt(KEY_SUB_DELAY, 0))
    private set
  var mpvInterpolation by mutableStateOf(prefs.getBoolean("mpv_interp", false))
    private set
  var mpvHdrHint by mutableStateOf(prefs.getBoolean("mpv_hdr", false))
    private set
  var mpvDeband by mutableStateOf(prefs.getBoolean("mpv_deband", true))
    private set
  var hdrToneMapping by mutableStateOf(readHdrToneMapping())
    private set
  var hwDecodeMode by mutableStateOf(readHwDecodeMode())
    private set
  var videoFilter by mutableStateOf(readVideoFilter())
    private set
  var replayGainMode by mutableStateOf(readReplayGainMode())
    private set
  var privatePin by mutableStateOf(prefs.getString("private_pin", "") ?: "")
    private set
  var appLanguage by mutableStateOf(prefs.getString("app_language", "") ?: "")
    private set
  var mpvAnime4kQuality by mutableStateOf(readAnime4kQuality())
    private set

  fun setTheme(mode: ThemeMode) {
    themeMode = mode
    prefs.edit { putString(KEY_THEME, mode.name) }
  }

  fun updateVideoSort(sort: VideoSort) {
    videoSort = sort
    prefs.edit { putString(KEY_SORT, sort.name) }
  }

  fun updateResume(enabled: Boolean) {
    resumeEnabled = enabled
    prefs.edit { putBoolean(KEY_RESUME, enabled) }
  }

  fun updateAutoSubtitle(enabled: Boolean) {
    autoSubtitleEnabled = enabled
    prefs.edit { putBoolean(KEY_AUTO_SUBTITLE, enabled) }
  }

  /** Cycles SYSTEM → LIGHT → DARK → SYSTEM for the simple settings row. */
  fun cycleTheme() {
    setTheme(
      when (themeMode) {
        ThemeMode.SYSTEM -> ThemeMode.LIGHT
        ThemeMode.LIGHT -> ThemeMode.DARK
        ThemeMode.DARK -> ThemeMode.SYSTEM
      },
    )
  }

  fun cycleVideoSort() {
    updateVideoSort(
      when (videoSort) {
        VideoSort.DATE -> VideoSort.NAME
        VideoSort.NAME -> VideoSort.SIZE
        VideoSort.SIZE -> VideoSort.DATE
      },
    )
  }

  fun updateMpvInterpolation(on: Boolean) {
    mpvInterpolation = on
    prefs.edit { putBoolean("mpv_interp", on) }
  }

  fun updateMpvHdrHint(on: Boolean) {
    mpvHdrHint = on
    prefs.edit { putBoolean("mpv_hdr", on) }
  }

  fun updateMpvAnime4kQuality(quality: com.subplayer.app.playback.Anime4kQuality) {
    mpvAnime4kQuality = quality
    prefs.edit { putString("mpv_anime4k_quality", quality.name) }
  }

  /** Cycles OFF -> S -> M -> L -> OFF. */
  fun cycleMpvAnime4kQuality() {
    val next = when (mpvAnime4kQuality) {
      com.subplayer.app.playback.Anime4kQuality.OFF -> com.subplayer.app.playback.Anime4kQuality.S
      com.subplayer.app.playback.Anime4kQuality.S -> com.subplayer.app.playback.Anime4kQuality.M
      com.subplayer.app.playback.Anime4kQuality.M -> com.subplayer.app.playback.Anime4kQuality.L
      com.subplayer.app.playback.Anime4kQuality.L -> com.subplayer.app.playback.Anime4kQuality.OFF
    }
    updateMpvAnime4kQuality(next)
  }

  private fun readAnime4kQuality(): com.subplayer.app.playback.Anime4kQuality = runCatching {
    // Migrate the old boolean on first run.
    if (prefs.contains("mpv_anime4k") && !prefs.contains("mpv_anime4k_quality")) {
      if (prefs.getBoolean("mpv_anime4k", false)) {
        com.subplayer.app.playback.Anime4kQuality.M
      } else {
        com.subplayer.app.playback.Anime4kQuality.OFF
      }
    } else {
      com.subplayer.app.playback.Anime4kQuality.valueOf(
        prefs.getString("mpv_anime4k_quality", com.subplayer.app.playback.Anime4kQuality.OFF.name)!!,
      )
    }
  }.getOrDefault(com.subplayer.app.playback.Anime4kQuality.OFF)

  fun updateMpvDeband(on: Boolean) {
    mpvDeband = on
    prefs.edit { putBoolean("mpv_deband", on) }
  }


  /** Danmaku look: opacity, drift speed, font size and top/bottom switches. */

  fun updateDanmakuOpacity(value: Float) = persistDanmaku(danmakuConfig.copy(opacity = value))

  fun updateDanmakuSpeed(value: Float) = persistDanmaku(danmakuConfig.copy(speed = value))

  fun updateDanmakuFontSize(value: Int) = persistDanmaku(danmakuConfig.copy(fontSizeSp = value))

  fun updateDanmakuShowTop(enabled: Boolean) =
    persistDanmaku(danmakuConfig.copy(showTop = enabled))

  fun updateDanmakuShowBottom(enabled: Boolean) =
    persistDanmaku(danmakuConfig.copy(showBottom = enabled))

  fun updateAudioDelay(ms: Int) {
    audioDelayMs = ms.coerceIn(-5000, 5000)
    prefs.edit { putInt(KEY_AUDIO_DELAY, audioDelayMs) }
  }

  fun updateSubtitleDelay(ms: Int) {
    subtitleDelayMs = ms.coerceIn(-5000, 5000)
    prefs.edit { putInt(KEY_SUB_DELAY, subtitleDelayMs) }
  }

  fun updatePlaybackSpeed(value: Float) {
    playbackSpeed = value
    prefs.edit { putFloat(KEY_SPEED, value) }
  }

  private fun persistDanmaku(config: DanmakuConfig) {
    danmakuConfig = config
    prefs.edit {
      putFloat("danmaku_opacity", config.opacity)
      putFloat("danmaku_speed", config.speed)
      putInt("danmaku_font_sp", config.fontSizeSp)
      putBoolean("danmaku_show_top", config.showTop)
      putBoolean("danmaku_show_bottom", config.showBottom)
    }
  }

  private fun readDanmaku(): DanmakuConfig = DanmakuConfig(
    opacity = prefs.getFloat("danmaku_opacity", 1.0f),
    speed = prefs.getFloat("danmaku_speed", 1.0f),
    fontSizeSp = prefs.getInt("danmaku_font_sp", 18),
    showTop = prefs.getBoolean("danmaku_show_top", true),
    showBottom = prefs.getBoolean("danmaku_show_bottom", true),
  )
  fun updateHdrToneMapping(mapping: com.subplayer.app.playback.HdrToneMapping) {
    hdrToneMapping = mapping
    prefs.edit { putString("hdr_tone_mapping", mapping.name) }
  }

  fun cycleHdrToneMapping() = updateHdrToneMapping(hdrToneMapping.next())

  fun updateHwDecode(mode: com.subplayer.app.playback.HwDecodeMode) {
    hwDecodeMode = mode
    prefs.edit { putString("hw_decode_mode", mode.name) }
  }

  fun cycleHwDecode() = updateHwDecode(hwDecodeMode.next())

  private fun readHdrToneMapping(): com.subplayer.app.playback.HdrToneMapping = runCatching {
    com.subplayer.app.playback.HdrToneMapping.valueOf(
      prefs.getString(
        "hdr_tone_mapping",
        com.subplayer.app.playback.HdrToneMapping.PASSTHROUGH.name,
      )!!,
    )
  }.getOrDefault(com.subplayer.app.playback.HdrToneMapping.PASSTHROUGH)

  private fun readHwDecodeMode(): com.subplayer.app.playback.HwDecodeMode = runCatching {
    com.subplayer.app.playback.HwDecodeMode.valueOf(
      prefs.getString(
        "hw_decode_mode",
        com.subplayer.app.playback.HwDecodeMode.AUTO.name,
      )!!,
    )
  }.getOrDefault(com.subplayer.app.playback.HwDecodeMode.AUTO)

  fun updateVideoFilter(preset: com.subplayer.app.playback.VideoFilterPreset) {
    videoFilter = preset
    prefs.edit { putString("video_filter", preset.name) }
  }

  fun cycleVideoFilter() {
    updateVideoFilter(videoFilter.next())
  }

  private fun readVideoFilter(): com.subplayer.app.playback.VideoFilterPreset = runCatching {
    com.subplayer.app.playback.VideoFilterPreset.valueOf(
      prefs.getString("video_filter", com.subplayer.app.playback.VideoFilterPreset.NONE.name)!!,
    )
  }.getOrDefault(com.subplayer.app.playback.VideoFilterPreset.NONE)

  /** Empty means no PIN set yet. Stored as a plain string (local-only convenience). */
  fun updateReplayGainMode(mode: com.subplayer.app.data.ReplayGainMode) {
    replayGainMode = mode
    prefs.edit { putString("replay_gain_mode", mode.name) }
  }

  /** OFF -> TRACK -> ALBUM -> OFF. */
  fun cycleReplayGainMode() {
    val all = com.subplayer.app.data.ReplayGainMode.entries
    val next = all[(replayGainMode.ordinal + 1) % all.size]
    updateReplayGainMode(next)
  }

  private fun readReplayGainMode(): com.subplayer.app.data.ReplayGainMode = runCatching {
    com.subplayer.app.data.ReplayGainMode.valueOf(
      prefs.getString("replay_gain_mode", com.subplayer.app.data.ReplayGainMode.OFF.name)!!,
    )
  }.getOrDefault(com.subplayer.app.data.ReplayGainMode.OFF)


  fun updatePrivatePin(pin: String) {
    privatePin = pin
    prefs.edit { putString("private_pin", pin) }
  }

  /** Folder bucket ids the user marked as private. */
  fun privateFolders(): Set<Long> =
    prefs.getString("private_folders", "")?.split(',')?.mapNotNull { it.toLongOrNull() }?.toSet()
      .orEmpty()

  fun togglePrivateFolder(bucketId: Long) {
    val current = privateFolders().toMutableSet()
    if (!current.add(bucketId)) current.remove(bucketId)
    prefs.edit { putString("private_folders", current.joinToString(",")) }
  }

  /** Empty = follow system; otherwise a BCP-47 language tag. */
  fun updateAppLanguage(tag: String) {
    appLanguage = tag
    prefs.edit { putString("app_language", tag) }
    applyAppLanguage(tag)
  }

  /** Cycles system -> zh-CN -> en -> system. */
  fun cycleAppLanguage() {
    val next = when (appLanguage) {
      "" -> "zh-CN"
      "zh-CN" -> "en"
      else -> ""
    }
    updateAppLanguage(next)
  }

  fun appLanguageLabel(): String = when (appLanguage) {
    "" -> "跟随系统"
    "zh-CN" -> "中文"
    "en" -> "English"
    else -> appLanguage
  }

  /**
   * Per-app language via the platform LocaleManager (API 33+). Below that the setting is
   * stored but only takes effect on the next install — no appcompat dependency is pulled in
   * just for this, to keep the build fully offline.
   */
  private fun applyAppLanguage(tag: String) {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    runCatching {
      val manager = context.getSystemService(android.app.LocaleManager::class.java) ?: return
      manager.applicationLocales = if (tag.isEmpty()) {
        android.os.LocaleList.getEmptyLocaleList()
      } else {
        android.os.LocaleList.forLanguageTags(tag)
      }
    }
  }

  fun togglePro() {
    proUnlocked = !proUnlocked
    prefs.edit { putBoolean(KEY_PRO, proUnlocked) }
  }

  fun updateVideoEngine(engine: VideoEngine) {
    videoEngine = engine
    prefs.edit { putString(KEY_ENGINE, engine.name) }
  }

  fun cycleVideoEngine() {
    updateVideoEngine(
      if (videoEngine == VideoEngine.MEDIA3) VideoEngine.MPV else VideoEngine.MEDIA3,
    )
  }

  private fun readEngine(): VideoEngine = runCatching {
    VideoEngine.valueOf(prefs.getString(KEY_ENGINE, VideoEngine.MEDIA3.name)!!)
  }.getOrDefault(VideoEngine.MEDIA3)

  private fun readTheme(): ThemeMode = runCatching {
    ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!)
  }.getOrDefault(ThemeMode.SYSTEM)

  private fun readSort(): VideoSort = runCatching {
    VideoSort.valueOf(prefs.getString(KEY_SORT, VideoSort.DATE.name)!!)
  }.getOrDefault(VideoSort.DATE)

  /** Snapshot for cloud sync. */
  fun exportTo(json: org.json.JSONObject) {
    json.put("themeMode", themeMode.name)
    json.put("videoSort", videoSort.name)
    json.put("resumeEnabled", resumeEnabled)
    json.put("autoSubtitleEnabled", autoSubtitleEnabled)
  }

  /** Restore from a cloud snapshot; unknown values keep the current setting. */
  fun importFrom(json: org.json.JSONObject) {
    runCatching { ThemeMode.valueOf(json.optString("themeMode", themeMode.name)) }
      .getOrNull()?.let { setTheme(it) }
    runCatching { VideoSort.valueOf(json.optString("videoSort", videoSort.name)) }
      .getOrNull()?.let { updateVideoSort(it) }
    if (json.has("resumeEnabled")) updateResume(json.optBoolean("resumeEnabled", resumeEnabled))
    if (json.has("autoSubtitleEnabled")) {
      updateAutoSubtitle(json.optBoolean("autoSubtitleEnabled", autoSubtitleEnabled))
    }
  }

  companion object {
    private const val KEY_THEME = "theme_mode"
    private const val KEY_SORT = "video_sort"
    private const val KEY_RESUME = "resume_enabled"
    private const val KEY_AUTO_SUBTITLE = "auto_subtitle"
    private const val KEY_ENGINE = "video_engine"
    private const val KEY_PRO = "pro_unlocked"
    private const val KEY_SPEED = "playback_speed"
    private const val KEY_AUDIO_DELAY = "audio_delay_ms"
    private const val KEY_SUB_DELAY = "sub_delay_ms"
  }
}

fun ThemeMode.label(): String = when (this) {
  ThemeMode.SYSTEM -> "跟随系统"
  ThemeMode.LIGHT -> "浅色"
  ThemeMode.DARK -> "深色"
}

fun VideoEngine.label(): String = when (this) {
  VideoEngine.MEDIA3 -> "Media3"
  VideoEngine.MPV -> "MPV"
}

fun VideoSort.label(): String = when (this) {
  VideoSort.DATE -> "按日期"
  VideoSort.NAME -> "按名称"
  VideoSort.SIZE -> "按大小"
}

/** JVM-friendly sort key: only the fields the sorter actually reads. */
data class VideoSortKey(
  val name: String,
  val dateAdded: Long,
  val sizeBytes: Long,
)

/** Pure comparator — unit-testable without Android classes. */
fun VideoSort.comparator(): Comparator<VideoSortKey> = when (this) {
  VideoSort.DATE -> compareByDescending { it.dateAdded }
  VideoSort.NAME -> compareBy { it.name.lowercase() }
  VideoSort.SIZE -> compareByDescending { it.sizeBytes }
}

fun List<VideoItem>.sortedBy(sort: VideoSort): List<VideoItem> = when (sort) {
  VideoSort.DATE -> sortedByDescending { it.dateAdded }
  VideoSort.NAME -> sortedBy { it.name.lowercase() }
  VideoSort.SIZE -> sortedByDescending { it.sizeBytes }
}
