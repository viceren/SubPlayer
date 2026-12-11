package com.subplayer.app.playback

import android.content.Context
import android.util.Log
import `is`.xyz.mpv.BaseMPVView
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode

/**
 * Minimal MPV view used as the second playback engine.
 * MPV handles formats Media3/ExoPlayer cannot (VP9-in-MKV, AV1 without a platform
 * decoder, HDR passthrough on supporting devices), so it is exposed as an engine
 * switch rather than a replacement.
 *
 * Progress comes from mpv property events — polling getPropertyDouble("time-pos")
 * returns "format unavailable" before observation starts.
 */
data class MpvTrack(
  val id: Int,
  val type: String,
  val title: String?,
  val lang: String?,
  val selected: Boolean,
  val external: Boolean,
)

class MpvVideoView(private val context: Context) :
  BaseMPVView(context, realAttributeSet(context)),
  MPVLib.EventObserver {
  private var initialized = false

  @Volatile private var positionMs: Long = 0L
  @Volatile private var durationMs: Long = 0L
  @Volatile private var paused: Boolean = true

  /** Quality switches applied at init; set before [start]. */
  @Volatile var motionInterpolation: Boolean = false
  @Volatile var hdrPassthrough: Boolean = false
  @Volatile var deband: Boolean = true
  @Volatile var anime4kQuality: Anime4kQuality = Anime4kQuality.OFF
  @Volatile var anime4kMode: Anime4kMode = Anime4kMode.UPSCALE
  @Volatile var filterPreset: VideoFilterPreset = VideoFilterPreset.NONE
  @Volatile var hdrToneMapping: HdrToneMapping = HdrToneMapping.PASSTHROUGH
  @Volatile var hwDecodeMode: HwDecodeMode = HwDecodeMode.AUTO

  init {
    // Observer registration happens in observeProperties(), after MPVLib.create().
  }

  fun start(filesDir: String, cacheDir: String) {
    if (initialized) return
    initialized = true
    runCatching { initialize(filesDir, cacheDir) }
      .onSuccess {
        // Register after initialize(): the JNI lib only exists once create() ran.
        runCatching { MPVLib.addObserver(this) }
        runCatching {
          MPVLib.observeProperty("time-pos", FORMAT_DOUBLE)
          MPVLib.observeProperty("duration", FORMAT_DOUBLE)
          MPVLib.observeProperty("pause", FORMAT_FLAG)
        }
        Log.d(TAG, "mpv initialized, observer registered")
      }
      .onFailure { Log.e(TAG, "mpv initialize failed", it) }
  }

  override fun initOptions() {
    MPVLib.setOptionString("vo", "gpu")
    // Required on Android: render into the ANativeWindow from SurfaceView.
    MPVLib.setOptionString("gpu-context", "android")
    MPVLib.setOptionString("hwdec", hwDecodeMode.mpvValue)
    MPVLib.setOptionString("hwdec-codecs", "all")
    MPVLib.setOptionString("keep-open", "yes")
    MPVLib.setOptionString("user-agent", "SubPlayer/1.0")
    MPVLib.setOptionString("cache", "yes")
    MPVLib.setOptionString("demuxer-max-bytes", "64MiB")
    MPVLib.setOptionString("screenshot-directory", "/storage/emulated/0/Pictures/SubPlayer")

    // --- quality switches (each one is a plain mpv option) ---
    if (deband) MPVLib.setOptionString("deband", "yes")
    if (motionInterpolation) {
      // MEMC: interpolate to the display refresh rate.
      MPVLib.setOptionString("video-sync", "display-resample")
      MPVLib.setOptionString("interpolation", "yes")
      MPVLib.setOptionString("tscale", "oversample")
    }
    if (hdrPassthrough) {
      // Passthrough hands HDR to the compositor; other tiers tone-map in mpv.
      if (hdrToneMapping == HdrToneMapping.PASSTHROUGH) {
        MPVLib.setOptionString("target-colorspace-hint", "yes")
      }
      MPVLib.setOptionString("hdr-compute-peak", "yes")
      MPVLib.setOptionString("tone-mapping", hdrToneMapping.mpvValue)
    }
    if (anime4kQuality != Anime4kQuality.OFF) {
      // Real Anime4K chain (Clamp -> CNN -> optional Deblur) from the bundled shader set.
      runCatching {
        val paths = anime4kShaderChain(anime4kQuality, anime4kMode)
          .mapNotNull { name -> shaderPath(name) }
        if (paths.isNotEmpty()) {
          MPVLib.setOptionString("glsl-shaders", paths.joinToString(":") )
          Log.d(TAG, "anime4k ${anime4kQuality.name}/${anime4kMode.name}: ${paths.joinToString(":")}")
        }
      }.onFailure { Log.e(TAG, "anime4k setup failed", it) }
    }
  }

  /** Copy a bundled shader into filesDir once and return its path. */
  private fun shaderPath(name: String): String? {
    val dir = java.io.File(context.filesDir, "shaders").apply { mkdirs() }
    val target = java.io.File(dir, name)
    if (!target.isFile) {
      runCatching {
        context.assets.open("shaders/anime4k/$name").use { input ->
          target.outputStream().use { output -> input.copyTo(output) }
        }
      }.onFailure { Log.e(TAG, "copy shader failed: $name", it); return null }
    }
    return target.takeIf { it.isFile }?.absolutePath
  }

  override fun postInitOptions() = Unit

  override fun observeProperties() = Unit

  fun open(path: String) {
    Log.d(TAG, "open($path)")
    positionMs = 0L
    durationMs = 0L
    runCatching {
      // BaseMPVView.playFile() does not start the playback loop in this AAR build
      // (no "Playing:" in mpv log); the command API does.
      MPVLib.command("loadfile", path, "replace")
      MPVLib.setPropertyBoolean("pause", false)
      Log.d(TAG, "loadfile issued")
    }.onFailure { Log.e(TAG, "loadfile failed: $path", it) }
  }

  fun setPaused(value: Boolean) {
    paused = value
    runCatching { MPVLib.setPropertyBoolean("pause", value) }
  }

  /** Panorama / 360-degree camera; only meaningful for equirectangular input. */
  fun setPanoramaState(state: com.subplayer.app.playback.Mpv360Controller.State) {
    runCatching {
      com.subplayer.app.playback.Mpv360Controller.viewRotationCommands(state)
        .forEach { command -> MPVLib.command(command[0], *command.drop(1).toTypedArray()) }
      Log.d(TAG, "panorama yaw=${state.yawDegrees} pitch=${state.pitchDegrees} fov=${state.fov}")
    }.onFailure { Log.e(TAG, "apply panorama failed", it) }
  }

  /** Playback rate (0.5x–2x). Uses the generic `set` command (stable across mpv AAR builds). */
  fun setSpeed(value: Float) {
    val rate = value.coerceIn(0.25f, 4f)
    runCatching { MPVLib.command("set", "speed", rate.toString()) }
      .onFailure { Log.e(TAG, "set speed failed: $rate", it) }
  }

  /** Switch tone-mapping at runtime (takes effect on the next frame). */
  fun applyHdrToneMapping(mapping: HdrToneMapping) {
    hdrToneMapping = mapping
    runCatching {
      MPVLib.command("set", "tone-mapping", mapping.mpvValue)
      Log.d(TAG, "tone-mapping: ${mapping.mpvValue}")
    }.onFailure { Log.e(TAG, "set tone-mapping failed", it) }
  }

  /** Switch the hardware-decode chain at runtime; mpv may need a reload to pick it up. */
  fun applyHwDecode(mode: HwDecodeMode) {
    hwDecodeMode = mode
    runCatching {
      MPVLib.command("set", "hwdec", mode.mpvValue)
      Log.d(TAG, "hwdec: ${mode.mpvValue}")
    }.onFailure { Log.e(TAG, "set hwdec failed", it) }
  }

  /** Apply a colour preset; other presets reset to 0 first so switching is clean. */
  fun applyFilterPreset(preset: VideoFilterPreset) {
    filterPreset = preset
    runCatching {
      // Clear every property we ever touch, then apply the preset's non-zero values.
      listOf("brightness", "saturation", "contrast", "gamma", "hue", "sharpen").forEach { name ->
        MPVLib.command("set", name, "0")
      }
      filterProperties(preset).forEach { (name, value) ->
        MPVLib.command("set", name, value.toString())
      }
      Log.d(TAG, "filter preset: ${preset.name}")
    }.onFailure { Log.e(TAG, "apply filter preset failed", it) }
  }

  /** Subtitle delay in seconds (positive = subtitles appear later). */
  fun setSubtitleDelay(seconds: Double) {
    runCatching { MPVLib.command("set", "sub-delay", seconds.toString()) }
      .onFailure { Log.e(TAG, "set sub-delay failed: $seconds", it) }
  }

  /** Audio delay in seconds (positive = audio plays later). */
  fun setAudioDelay(seconds: Double) {
    runCatching { MPVLib.command("set", "audio-delay", seconds.toString()) }
      .onFailure { Log.e(TAG, "set audio-delay failed: $seconds", it) }
  }

  /** Seek that must wait until the file has actually started (early seeks are dropped). */
  @Volatile private var pendingSeekSeconds: Double = -1.0

  fun seekWhenReady(seconds: Double) {
    pendingSeekSeconds = seconds
  }

  fun seekTo(seconds: Double) {
    runCatching { MPVLib.command("seek", seconds.toString(), "absolute") }
  }

  /** Attach an external subtitle file and select it. */
  fun addSubtitle(path: String) {
    Log.d(TAG, "sub-add($path)")
    runCatching { MPVLib.command("sub-add", path, "select") }
      .onFailure { Log.e(TAG, "sub-add failed: $path", it) }
  }

  /** Reads mpv's track-list as JSON (MPVNode.toJson) and maps it to plain data. */
  fun tracks(): List<MpvTrack> {
    val json = runCatching { MPVLib.getPropertyNode("track-list")?.toJson() }.getOrNull()
      ?: return emptyList()
    return runCatching {
      val array = org.json.JSONArray(json)
      buildList {
        for (i in 0 until array.length()) {
          val item = array.optJSONObject(i) ?: continue
          add(
            MpvTrack(
              id = item.optInt("id"),
              type = item.optString("type"),
              title = item.optString("title").ifBlank { null },
              lang = item.optString("lang").ifBlank { null },
              selected = item.optBoolean("selected"),
              external = item.optBoolean("external"),
            ),
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  /** type is "audio" or "sub"; id -1 disables the track type. */
  fun selectTrack(type: String, id: Int) {
    val property = if (type == "audio") "aid" else "sid"
    Log.d(TAG, "set $property=$id")
    runCatching { MPVLib.setPropertyInt(property, id) }
      .onFailure { Log.e(TAG, "set $property failed", it) }
  }

  fun position(): Long = positionMs

  fun duration(): Long = durationMs

  fun isPaused(): Boolean = paused

  fun shutdown() {
    runCatching { MPVLib.removeObserver(this) }
    runCatching { MPVLib.command("quit") }
    runCatching { destroy() }
  }

  // --- MPVLib.EventObserver ---

  override fun eventProperty(name: String) = Unit

  override fun eventProperty(name: String, value: Long) = Unit

  override fun eventProperty(name: String, value: Boolean) {
    if (name == "pause") paused = value
  }

  override fun eventProperty(name: String, value: String) = Unit

  override fun eventProperty(name: String, value: Double) {
    when (name) {
      "time-pos" -> {
        positionMs = (value * 1000).toLong()
        // First position event means playback really started — apply a pending seek now.
        val pending = pendingSeekSeconds
        if (pending >= 0.0) {
          pendingSeekSeconds = -1.0
          seekTo(pending)
          Log.d(TAG, "applied pending seek to $pending s")
        }
      }
      "duration" -> durationMs = (value * 1000).toLong()
    }
  }

  override fun eventProperty(name: String, value: MPVNode) = Unit

  override fun surfaceCreated(holder: android.view.SurfaceHolder) {
    Log.d(TAG, "surfaceCreated ${holder.surface}")
    super.surfaceCreated(holder)
  }

  override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
    Log.d(TAG, "surfaceChanged ${width}x$height")
    super.surfaceChanged(holder, format, width, height)
  }

  override fun event(eventId: Int, data: MPVNode) = Unit

  private companion object {
    const val TAG = "MpvVideoView"

    // mpv property formats (mpv/client.h): FLAG=3, DOUBLE=5.
    const val FORMAT_FLAG = 3
    const val FORMAT_DOUBLE = 5

    /**
     * SurfaceView's constructor calls obtainStyledAttributes, which requires a real
     * XmlBlock.Parser — a hand-built AttributeSet throws ClassCastException.
     */
    fun realAttributeSet(context: Context): android.util.AttributeSet {
      val parser = context.resources.getXml(com.subplayer.app.R.xml.mpv_placeholder)
      while (parser.next() != org.xmlpull.v1.XmlPullParser.START_TAG) {
        if (parser.eventType == org.xmlpull.v1.XmlPullParser.END_DOCUMENT) break
      }
      return android.util.Xml.asAttributeSet(parser)
    }
  }
}


/**
 * Small indirection so callers never spell `is.xyz.mpv.MPVLib`: the `xyz` token in that
 * package collides with Kotlin's `is` keyword when written out fully qualified.
 */
object MPVLibCompat {
  fun setOption(key: String, value: String) {
    runCatching {
      val cls = Class.forName("is.xyz.mpv.MPVLib")
      val instance = cls.getField("INSTANCE").get(null)
      cls.getMethod("setOptionString", String::class.java, String::class.java)
        .invoke(instance, key, value)
    }
  }
}
