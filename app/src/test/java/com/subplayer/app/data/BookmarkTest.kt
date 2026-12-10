package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkTest {

  @Test
  fun `formats bookmark time with and without hours`() {
    assertEquals("0:00", formatBookmarkTime(0))
    assertEquals("1:05", formatBookmarkTime(65_000))
    assertEquals("59:59", formatBookmarkTime(3_599_000))
    assertEquals("1:00:00", formatBookmarkTime(3_600_000))
    assertEquals("2:03:04", formatBookmarkTime(7_384_000))
  }

  @Test
  fun `display label falls back to timestamp when blank`() {
    assertEquals("1:30", VideoBookmark("u", 90_000, "").displayLabel)
    assertEquals("精彩片段", VideoBookmark("u", 90_000, "精彩片段").displayLabel)
  }

  @Test
  fun `encode and decode roundtrip including pipe characters`() {
    val bookmark = VideoBookmark("content://v|1", 12_345, "a|b", 999)
    val decoded = decodeBookmark(encodeBookmark(bookmark))
    assertEquals(bookmark, decoded)
  }

  @Test
  fun `decode rejects malformed lines`() {
    assertNull(decodeBookmark(""))
    assertNull(decodeBookmark("only-uri"))
    assertNull(decodeBookmark("uri|notanumber|1|x"))
  }

  @Test
  fun `add replaces bookmark at nearly the same position`() {
    val existing = listOf(VideoBookmark("v", 10_000, "old", 1))
    val merged = addBookmark(existing, VideoBookmark("v", 10_500, "new", 2))
    assertEquals(1, merged.size)
    assertEquals("new", merged[0].label)
  }

  @Test
  fun `add keeps distant positions and sorts`() {
    val existing = listOf(VideoBookmark("v", 30_000, "b", 1))
    val merged = addBookmark(existing, VideoBookmark("v", 5_000, "a", 2))
    assertEquals(listOf(5_000L, 30_000L), merged.map { it.positionMs })
  }

  @Test
  fun `bookmarksFor filters by video`() {
    val all = listOf(
      VideoBookmark("v1", 1_000, "x", 1),
      VideoBookmark("v2", 2_000, "y", 2),
      VideoBookmark("v1", 500, "z", 3),
    )
    assertEquals(listOf(500L, 1_000L), bookmarksFor(all, "v1").map { it.positionMs })
  }

  @Test
  fun `trim keeps newest per video`() {
    val all = (1..5).map { VideoBookmark("v", it * 1_000L, "b$it", it.toLong()) }
    val trimmed = trimBookmarks(all, maxPerVideo = 2)
    assertEquals(2, trimmed.size)
    // newest two by createdAt are createdAt 4 and 5
    assertEquals(listOf(4_000L, 5_000L), trimmed.map { it.positionMs })
  }

  @Test
  fun `negative trim limit drops everything`() {
    assertTrue(trimBookmarks(listOf(VideoBookmark("v", 1, "", 1)), -1).isEmpty())
  }
}
