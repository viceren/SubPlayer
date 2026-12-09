package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {

  @Test
  fun `formatBytes handles sizes`() {
    assertEquals("0 B", formatBytes(0L))
    assertEquals("512 B", formatBytes(512L))
    assertEquals("1.0 KB", formatBytes(1024L))
    assertEquals("1.0 MB", formatBytes(1024L * 1024L))
    assertEquals("22.9 MB", formatBytes(24_001_139L))
    assertEquals("1.0 GB", formatBytes(1024L * 1024L * 1024L))
  }

  @Test
  fun `formatDuration handles ranges`() {
    assertEquals("0s", formatDuration(0L))
    assertEquals("00:05", formatDuration(5_000L))
    assertEquals("01:00", formatDuration(60_000L))
    assertEquals("1:01:01", formatDuration(3_661_000L))
  }

  @Test
  fun `formatDurationBadge shortens`() {
    assertEquals("4s", formatDurationBadge(4_000L))
    assertEquals("1m", formatDurationBadge(60_000L))
    assertEquals("2h", formatDurationBadge(7_200_000L))
  }
}
