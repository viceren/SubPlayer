package com.subplayer.app.playback

/**
 * HDR tone-mapping tiers mapped to mpv's `tone-mapping` option.
 *
 * `tone-mapping` only matters when the video is HDR and the display cannot take it
 * directly; `clip` keeps the old behaviour of letting the compositor decide.
 */
enum class HdrToneMapping(val label: String, val mpvValue: String) {
  /** Hand HDR to the system compositor (no tone-mapping in mpv). */
  PASSTHROUGH("直通（系统处理）", "clip"),
  SOFT("柔和", "mobius"),
  STANDARD("标准 BT.2390", "bt.2390"),
  HIGH_DYNAMIC("高动态", "spline"),
  ;

  fun next(): HdrToneMapping {
    val all = entries
    return all[(ordinal + 1) % all.size]
  }
}

/**
 * Hardware-decoding decision chain mapped to mpv's `hwdec`.
 *
 * Mirrors the reference app's decode strategy: try direct MediaCodec output, fall back to
 * a copy path, and allow forcing pure software decoding for broken drivers.
 */
enum class HwDecodeMode(val label: String, val mpvValue: String) {
  /** Let mpv pick, including fallback to software. */
  AUTO("自动（含回退）", "auto-safe"),
  DIRECT("硬解直出", "mediacodec"),
  COPY("硬解拷贝", "mediacodec-copy"),
  SOFTWARE("软件解码", "no"),
  ;

  fun next(): HwDecodeMode {
    val all = entries
    return all[(ordinal + 1) % all.size]
  }
}
