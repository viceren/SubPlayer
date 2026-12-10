package com.subplayer.app.playback

/**
 * Video colour presets mapped to mpv property values.
 *
 * mpv ranges: brightness/saturation/contrast/gamma/hue are -100..100, sharpen is -5..5.
 * Values are plain ints so the mapping table is unit-testable without mpv.
 */
enum class VideoFilterPreset(
  val label: String,
  val brightness: Int = 0,
  val saturation: Int = 0,
  val contrast: Int = 0,
  val gamma: Int = 0,
  val hue: Int = 0,
  val sharpen: Int = 0,
) {
  NONE("原始"),
  VIVID("鲜艳", brightness = 5, saturation = 25, contrast = 15),
  CINEMATIC("电影感", brightness = -5, saturation = -10, contrast = 20, gamma = -5, hue = 5),
  NIGHT("夜间", brightness = -20, saturation = -5, contrast = 5, gamma = -10),
  RETRO("怀旧", brightness = 5, saturation = -20, contrast = 10, hue = 20),
  SHARP("锐化", sharpen = 3),
  ;
  val isDefault: Boolean get() = this == NONE

  /** Next preset in the cycle, used by the settings row and player shortcut. */
  fun next(): VideoFilterPreset {
    val all = VideoFilterPreset.entries
    return all[(ordinal + 1) % all.size]
  }
}

/**
 * mpv property name → value for [preset]. Properties set to 0 are omitted so mpv keeps
 * its own defaults; including them would force an explicit 0 which is still correct but
 * noisy in the log.
 */
fun filterProperties(preset: VideoFilterPreset): Map<String, Int> = buildMap {
  if (preset.brightness != 0) put("brightness", preset.brightness)
  if (preset.saturation != 0) put("saturation", preset.saturation)
  if (preset.contrast != 0) put("contrast", preset.contrast)
  if (preset.gamma != 0) put("gamma", preset.gamma)
  if (preset.hue != 0) put("hue", preset.hue)
  if (preset.sharpen != 0) put("sharpen", preset.sharpen)
}

