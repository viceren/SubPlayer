package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePlayableTest {

  private fun entry(name: String, isDir: Boolean = false): RemoteEntry =
    RemoteEntry(name = name, path = "/$name", isDirectory = isDir, sizeBytes = 0L)

  @Test
  fun `isPlayable accepts video extensions case-insensitively`() {
    assertTrue(isPlayable("movie.mp4"))
    assertTrue(isPlayable("movie.MKV"))
    assertTrue(isPlayable("clip.AVI"))
    assertTrue(isPlayable("movie.ts"))
    assertFalse(isPlayable("movie.srt"))
    assertFalse(isPlayable("movie.jpg"))
    assertFalse(isPlayable("noext"))
  }

  @Test
  fun `finds exact same-stem subtitle`() {
    val entries = listOf(entry("Movie.srt"), entry("Movie.mp4"))
    val found = findRemoteSubtitle(entries, "Movie.mp4")
    assertEquals("Movie.srt", found?.name)
  }

  @Test
  fun `finds language-suffixed subtitle and prefers shortest name`() {
    val entries = listOf(
      entry("Movie.en.srt"),
      entry("Movie.zh.srt"),
      entry("Movie.mp4"),
    )
    val found = findRemoteSubtitle(entries, "Movie.mp4")
    // Both match; minByOrNull picks the shorter name.
    assertEquals("Movie.en.srt", found?.name)
  }

  @Test
  fun `ignores directories and unrelated extensions`() {
    val entries = listOf(
      entry("Movie", isDir = true),
      entry("Movie.txt"),
      entry("Other.srt"),
    )
    assertNull(findRemoteSubtitle(entries, "Movie.mp4"))
    assertNull(findRemoteSubtitle(entries, "Movie"))
  }

  @Test
  fun `empty stem yields null`() {
    assertNull(findRemoteSubtitle(listOf(entry(".srt")), ".mp4"))
  }
}
