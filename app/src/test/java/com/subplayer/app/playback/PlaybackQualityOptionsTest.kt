package com.subplayer.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQualityOptionsTest {

  @Test
  fun `hdr tones cycle through all tiers`() {
    var tone = HdrToneMapping.PASSTHROUGH
    val seen = mutableListOf(tone)
    repeat(HdrToneMapping.entries.size - 1) {
      tone = tone.next()
      seen += tone
    }
    assertEquals(HdrToneMapping.entries.size, seen.toSet().size)
    assertEquals(HdrToneMapping.PASSTHROUGH, tone.next())
  }

  @Test
  fun `hdr values are real mpv tone-mapping names`() {
    val allowed = setOf("clip", "mobius", "bt.2390", "spline", "reinhard", "hable")
    HdrToneMapping.entries.forEach {
      assertTrue("unexpected mpv value: ${it.mpvValue}", it.mpvValue in allowed)
    }
  }

  @Test
  fun `hwdec values are real mpv hwdec names`() {
    val allowed = setOf("auto-safe", "mediacodec", "mediacodec-copy", "no")
    HwDecodeMode.entries.forEach {
      assertTrue("unexpected hwdec: ${it.mpvValue}", it.mpvValue in allowed)
    }
  }

  @Test
  fun `hwdec cycles`() {
    var mode = HwDecodeMode.AUTO
    repeat(HwDecodeMode.entries.size) { mode = mode.next() }
    assertEquals(HwDecodeMode.AUTO, mode)
  }

  @Test
  fun `labels are non blank`() {
    HdrToneMapping.entries.forEach { assertTrue(it.label.isNotBlank()) }
    HwDecodeMode.entries.forEach { assertTrue(it.label.isNotBlank()) }
  }
}
