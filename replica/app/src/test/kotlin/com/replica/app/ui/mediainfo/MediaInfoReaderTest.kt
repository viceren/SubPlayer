package com.replica.app.ui.mediainfo

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaInfoReaderTest {

    @Test
    fun `format size scales by 1024`() {
        assertEquals("0 B", MediaInfoReader.formatSize(0))
        assertEquals("512 B", MediaInfoReader.formatSize(512))
        assertEquals("1.00 KB", MediaInfoReader.formatSize(1024))
        assertEquals("1.50 MB", MediaInfoReader.formatSize((1024 * 1024 * 1.5).toLong()))
    }

    @Test
    fun `format bitrate uses mbps and kbps`() {
        assertEquals("未知", MediaInfoReader.formatBitrate(0))
        assertEquals("500 kbps", MediaInfoReader.formatBitrate(500_000))
        assertEquals("2.50 Mbps", MediaInfoReader.formatBitrate(2_500_000))
    }

    @Test
    fun `format duration handles minutes and hours`() {
        assertEquals("0:00", MediaInfoReader.formatDurationText(0))
        assertEquals("1:30", MediaInfoReader.formatDurationText(90_000))
        assertEquals("1:01:05", MediaInfoReader.formatDurationText(3_665_000))
    }

    @Test
    fun `media info rows include core fields`() {
        val info = MediaInfo(
            title = "a.mp4", path = "/x/a.mp4", sizeBytes = 1024, durationMs = 10_000,
            width = 1920, height = 1080, videoCodec = "h264", audioCodec = "aac",
            frameRate = "30", bitRate = "2.00 Mbps", mimeType = "video/mp4",
        )
        val rows = info.rows()
        assertEquals("1920×1080", rows.first { it.first == "分辨率" }.second)
        assertEquals("h264", rows.first { it.first == "视频编码" }.second)
        assertEquals("2.00 Mbps", rows.first { it.first == "总码率" }.second)
    }
}
