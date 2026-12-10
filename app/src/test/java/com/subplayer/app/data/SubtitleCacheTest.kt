package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleCacheTest {

  private fun e(name: String, at: Long) = SubtitleCacheEntry(name, at)

  @Test
  fun `keeps most recently accessed entries`() {
    val entries = listOf(
      e("old.srt", 100L),
      e("newest.srt", 300L),
      e("mid.srt", 200L),
    )
    val doomed = pruneSubtitleCache(entries, maxEntries = 2)
    assertEquals(listOf("old.srt"), doomed.map { it.fileName })
  }

  @Test
  fun `nothing to prune when under limit`() {
    val entries = listOf(e("a.srt", 1L), e("b.srt", 2L))
    assertTrue(pruneSubtitleCache(entries, maxEntries = 5).isEmpty())
  }

  @Test
  fun `prunes everything when limit is zero`() {
    val entries = listOf(e("a.srt", 1L), e("b.srt", 2L))
    assertEquals(2, pruneSubtitleCache(entries, maxEntries = 0).size)
  }

  @Test
  fun `negative limit is treated as no-op`() {
    val entries = listOf(e("a.srt", 1L))
    assertTrue(pruneSubtitleCache(entries, maxEntries = -1).isEmpty())
  }

  @Test
  fun `empty cache is safe`() {
    assertTrue(pruneSubtitleCache(emptyList(), maxEntries = 10).isEmpty())
  }
}
