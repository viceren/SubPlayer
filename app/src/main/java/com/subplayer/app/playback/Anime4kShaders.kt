package com.subplayer.app.playback

/**
 * Anime4K shader presets. The upstream project ships S/M/L variants of each CNN; picking a
 * tier keeps the option simple while still using the real shaders (no placeholder names).
 *
 * The chain order matters: clamp highlights first (avoid blown-out bloom), then the CNN
 * upscaler/restorer, then the optional deblur pass.
 */
enum class Anime4kQuality(val label: String, val suffix: String) {
  OFF("关闭", ""),
  S("轻量 (S)", "S"),
  M("均衡 (M)", "M"),
  L("高质量 (L)", "L"),
}

/** Which CNN family to apply at the chosen tier. */
enum class Anime4kMode(val label: String, val filePrefix: String) {
  UPSCALE("超分", "Anime4K_Upscale_CNN_x2"),
  DENOISE("超分+降噪", "Anime4K_Upscale_Denoise_CNN_x2"),
  RESTORE("修复（不放大）", "Anime4K_Restore_CNN"),
}

/**
 * Ordered shader file names for [quality] + [mode], or an empty list when off.
 * Pure function so the preset table is unit-testable without mpv.
 */
fun anime4kShaderChain(
  quality: Anime4kQuality,
  mode: Anime4kMode,
  deblur: Boolean = true,
): List<String> {
  if (quality == Anime4kQuality.OFF) return emptyList()
  val chain = mutableListOf<String>()
  chain += "Anime4K_Clamp_Highlights.glsl"
  chain += "${mode.filePrefix}_${quality.suffix}.glsl"
  if (deblur) chain += "Anime4K_Deblur_DoG.glsl"
  return chain
}

/** Shaders bundled in `assets/shaders/anime4k` (kept in one place for tests). */
val ANIME4K_BUNDLED_SHADERS: Set<String> = setOf(
  "Anime4K_AutoDownscalePre_x2.glsl",
  "Anime4K_Clamp_Highlights.glsl",
  "Anime4K_Deblur_DoG.glsl",
  "Anime4K_Restore_CNN_L.glsl",
  "Anime4K_Restore_CNN_M.glsl",
  "Anime4K_Restore_CNN_S.glsl",
  "Anime4K_Restore_CNN_Soft_L.glsl",
  "Anime4K_Restore_CNN_Soft_M.glsl",
  "Anime4K_Restore_CNN_Soft_S.glsl",
  "Anime4K_Upscale_CNN_x2_L.glsl",
  "Anime4K_Upscale_CNN_x2_M.glsl",
  "Anime4K_Upscale_CNN_x2_S.glsl",
  "Anime4K_Upscale_Denoise_CNN_x2_L.glsl",
  "Anime4K_Upscale_Denoise_CNN_x2_M.glsl",
  "Anime4K_Upscale_Denoise_CNN_x2_S.glsl",
)
