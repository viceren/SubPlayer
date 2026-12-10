package com.subplayer.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFilterPresetTest {

  @Test
  fun `none sets no properties`() {
    assertTrue(filterProperties(VideoFilterPreset.NONE).isEmpty())
    assertTrue(VideoFilterPreset.NONE.isDefault)
  }

  @Test
  fun `vivid sets brightness saturation contrast only`() {
    val props = filterProperties(VideoFilterPreset.VIVID)
    assertEquals(5, props["brightness"])
    assertEquals(25, props["saturation"])
    assertEquals(15, props["contrast"])
    assertEquals(3, props.size)
  }

  @Test
  fun `cinematic includes negative gamma and hue`() {
    val props = filterProperties(VideoFilterPreset.CINEMATIC)
    assertEquals(-5, props["gamma"])
    assertEquals(5, props["hue"])
    assertEquals(20, props["contrast"])
  }

  @Test
  fun `sharp sets only sharpen`() {
    val props = filterProperties(VideoFilterPreset.SHARP)
    assertEquals(1, props.size)
    assertEquals(3, props["sharpen"])
  }

  @Test
  fun `cycle wraps around`() {
    var preset = VideoFilterPreset.NONE
    val seen = mutableListOf(preset)
    repeat(VideoFilterPreset.entries.size - 1) {
      preset = preset.next()
      seen += preset
    }
    assertEquals(VideoFilterPreset.entries.size, seen.toSet().size)
    assertEquals(VideoFilterPreset.NONE, preset.next())
  }

  @Test
  fun `all presets stay inside mpv ranges`() {
    VideoFilterPreset.entries.forEach { preset ->
      listOf(preset.brightness, preset.saturation, preset.contrast, preset.gamma, preset.hue)
        .forEach { assertTrue("$preset out of range: $it", it in -100..100) }
      assertTrue("$preset sharpen out of range", preset.sharpen in -5..5)
    }
  }
}
