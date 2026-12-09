package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoSortTest {

  private fun key(
    name: String,
    dateAdded: Long = 0L,
    sizeBytes: Long = 0L,
  ): VideoSortKey = VideoSortKey(name = name, dateAdded = dateAdded, sizeBytes = sizeBytes)

  @Test
  fun `date sort is newest first`() {
    val items = listOf(
      key("old", dateAdded = 100L),
      key("new", dateAdded = 300L),
      key("mid", dateAdded = 200L),
    )
    val sorted = items.sortedWith(VideoSort.DATE.comparator())
    assertEquals(listOf("new", "mid", "old"), sorted.map { it.name })
  }

  @Test
  fun `name sort is alphabetical case-insensitive`() {
    val items = listOf(
      key("bFile"),
      key("AFile"),
      key("cFile"),
    )
    val sorted = items.sortedWith(VideoSort.NAME.comparator())
    assertEquals(listOf("AFile", "bFile", "cFile"), sorted.map { it.name })
  }

  @Test
  fun `size sort is largest first`() {
    val items = listOf(
      key("small", sizeBytes = 10L),
      key("big", sizeBytes = 1000L),
      key("mid", sizeBytes = 100L),
    )
    val sorted = items.sortedWith(VideoSort.SIZE.comparator())
    assertEquals(listOf("big", "mid", "small"), sorted.map { it.name })
  }

  @Test
  fun `labels are present for all modes`() {
    assertEquals("按日期", VideoSort.DATE.label())
    assertEquals("按名称", VideoSort.NAME.label())
    assertEquals("按大小", VideoSort.SIZE.label())
    assertEquals("Media3", VideoEngine.MEDIA3.label())
    assertEquals("MPV", VideoEngine.MPV.label())
  }
}
