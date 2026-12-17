package com.replica.app.ui

import com.replica.app.ui.player.fractionToMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFormattingTest {

    @Test
    fun `duration badge uses seconds below one minute`() {
        assertEquals("4s", formatDuration(4_000))
        assertEquals("10s", formatDuration(10_000))
        assertEquals("59s", formatDuration(59_999))
        assertEquals("0s", formatDuration(0))
        assertEquals("0s", formatDuration(-5))
    }

    @Test
    fun `duration badge uses m ss from one minute`() {
        assertEquals("1:00", formatDuration(60_000))
        assertEquals("1:04", formatDuration(64_000))
        assertEquals("2:05", formatDuration(125_000))
        assertEquals("1:00:00", formatDuration(3_600_000))
        assertEquals("1:01:05", formatDuration(3_665_000))
    }

    @Test
    fun `clock uses two digit minutes and rounds to nearest second`() {
        assertEquals("00:09", formatClock(9_000))
        assertEquals("00:39", formatClock(39_000))
        assertEquals("01:05", formatClock(65_000))
        assertEquals("00:00", formatClock(0))
        assertEquals("00:01", formatClock(600))
        assertEquals("1:00:00", formatClock(3_600_000))
    }

    @Test
    fun `playlist header is one based like 8 slash 15`() {
        assertEquals("8/15", playlistHeader(7, 15))
        assertEquals("1/1", playlistHeader(0, 1))
        assertEquals("", playlistHeader(0, 0))
    }

    @Test
    fun `video files sort ascending by display name`() {
        val files = listOf(
            UiVideoFile(1, "/a/VID_20240610_185321.mp4", "VID_20240610_185321.mp4", 10_000, 1),
            UiVideoFile(2, "/a/VID20260102111704.mp4", "VID20260102111704.mp4", 4_000, 1),
            UiVideoFile(3, "/a/VID_20240706_133438_DOLBY.mp4", "VID_20240706_133438_DOLBY.mp4", 39_000, 1),
        )
        val sorted = sortVideoFiles(files)
        assertEquals(
            listOf("VID20260102111704.mp4", "VID_20240610_185321.mp4", "VID_20240706_133438_DOLBY.mp4"),
            sorted.map { it.displayName },
        )
    }

    @Test
    fun `seek fraction maps to milliseconds and clamps`() {
        assertEquals(5_000L, fractionToMs(0.5f, 10_000L))
        assertEquals(0L, fractionToMs(-1f, 10_000L))
        assertEquals(10_000L, fractionToMs(2f, 10_000L))
        assertEquals(0L, fractionToMs(0.5f, 0L))
    }
}