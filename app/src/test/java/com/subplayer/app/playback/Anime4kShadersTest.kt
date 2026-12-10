package com.subplayer.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Anime4kShadersTest {

  @Test
  fun `off produces no shaders`() {
    assertTrue(anime4kShaderChain(Anime4kQuality.OFF, Anime4kMode.UPSCALE).isEmpty())
  }

  @Test
  fun `upscale chain is clamp then cnn then deblur`() {
    assertEquals(
      listOf(
        "Anime4K_Clamp_Highlights.glsl",
        "Anime4K_Upscale_CNN_x2_M.glsl",
        "Anime4K_Deblur_DoG.glsl",
      ),
      anime4kShaderChain(Anime4kQuality.M, Anime4kMode.UPSCALE),
    )
  }

  @Test
  fun `deblur can be omitted`() {
    val chain = anime4kShaderChain(Anime4kQuality.S, Anime4kMode.UPSCALE, deblur = false)
    assertEquals(2, chain.size)
    assertEquals("Anime4K_Upscale_CNN_x2_S.glsl", chain[1])
  }

  @Test
  fun `each quality tier maps to its own file`() {
    val names = Anime4kQuality.entries
      .filter { it != Anime4kQuality.OFF }
      .map { anime4kShaderChain(it, Anime4kMode.UPSCALE).getOrNull(1) }
    assertEquals(3, names.toSet().size)
    assertTrue(names.all { it != null })
  }

  @Test
  fun `all modes produce distinct files`() {
    val files = Anime4kMode.entries
      .map { anime4kShaderChain(Anime4kQuality.M, it).getOrNull(1) }
    assertEquals(3, files.toSet().size)
  }

  @Test
  fun `every referenced shader is actually bundled`() {
    for (quality in Anime4kQuality.entries) {
      for (mode in Anime4kMode.entries) {
        for (name in anime4kShaderChain(quality, mode)) {
          assertTrue("missing bundled shader: $name", name in ANIME4K_BUNDLED_SHADERS)
        }
      }
    }
  }

  @Test
  fun `bundle has the full shipped set`() {
    assertEquals(15, ANIME4K_BUNDLED_SHADERS.size)
  }
}
