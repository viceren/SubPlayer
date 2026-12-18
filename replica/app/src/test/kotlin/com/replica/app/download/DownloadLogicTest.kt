package com.replica.app.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 下载中心纯逻辑：URL 校验、文件名、状态名、HLS/音频识别、完成校验。 */
class DownloadLogicTest {

    @Test
    fun `only http and https urls are accepted`() {
        assertEquals("https://example.com/a.mp4", DownloadLogic.normalizeUrl("https://example.com/a.mp4"))
        assertEquals("http://127.0.0.1:8000/x.bin", DownloadLogic.normalizeUrl("  http://127.0.0.1:8000/x.bin  "))
        assertNull(DownloadLogic.normalizeUrl(""))
        assertNull(DownloadLogic.normalizeUrl("   "))
        assertNull(DownloadLogic.normalizeUrl("file:///etc/passwd"))
        assertNull(DownloadLogic.normalizeUrl("javascript:alert(1)"))
        assertNull(DownloadLogic.normalizeUrl("ftp://example.com/a.mp4"))
        assertNull(DownloadLogic.normalizeUrl("https://"))
    }

    @Test
    fun `file name is taken from url path and decoded`() {
        assertEquals("movie.mp4", DownloadLogic.fileNameFromUrl("https://cdn.example.com/v/movie.mp4"))
        assertEquals("movie.mp4", DownloadLogic.fileNameFromUrl("https://cdn.example.com/v/movie.mp4?token=abc&x=1"))
        assertEquals("movie.mp4", DownloadLogic.fileNameFromUrl("https://cdn.example.com/v/movie.mp4#frag"))
        assertEquals("中文 标题.mkv", DownloadLogic.fileNameFromUrl("https://cdn.example.com/%E4%B8%AD%E6%96%87%20%E6%A0%87%E9%A2%98.mkv"))
        // 没有路径段时给兜底名
        assertEquals("download.bin", DownloadLogic.fileNameFromUrl("https://example.com/"))
        assertEquals("download.bin", DownloadLogic.fileNameFromUrl("https://example.com"))
    }

    @Test
    fun `file name is sanitized against path traversal and illegal chars`() {
        assertEquals("a_b_c", DownloadLogic.sanitizeFileName("a/b\\c"))
        assertEquals("a_b", DownloadLogic.sanitizeFileName("a:b"))
        assertEquals("a_b", DownloadLogic.sanitizeFileName("a|b"))
        assertEquals("x", DownloadLogic.sanitizeFileName("x..."))
        assertFalse(DownloadLogic.fileNameFromUrl("https://h/a%2F..%2Fb.mp4").contains(".." + "/"))
    }

    @Test
    fun `m3u8 and audio detection`() {
        assertTrue(DownloadLogic.isM3u8("https://h/live.m3u8"))
        assertTrue(DownloadLogic.isM3u8("https://h/live.m3u8?token=1"))
        assertTrue(DownloadLogic.isM3u8("https://h/play", "stream.m3u"))
        assertFalse(DownloadLogic.isM3u8("https://h/video.mp4"))
        assertTrue(DownloadLogic.isAudio("song.mp3"))
        assertTrue(DownloadLogic.isAudio("voice.flac"))
        assertFalse(DownloadLogic.isAudio("video.mp4"))
    }

    @Test
    fun `status labels are chinese and unknown passes through`() {
        assertEquals("下载中", DownloadLogic.statusLabel("RUNNING"))
        assertEquals("已完成", DownloadLogic.statusLabel("COMPLETED"))
        assertEquals("失败", DownloadLogic.statusLabel("FAILED"))
        assertEquals("已暂停", DownloadLogic.statusLabel("PAUSED"))
        assertEquals("排队中", DownloadLogic.statusLabel("QUEUED"))
        assertEquals("WEIRD", DownloadLogic.statusLabel("WEIRD"))
    }

    @Test
    fun `resume applies to paused and failed only`() {
        assertTrue(DownloadLogic.canResume("PAUSED"))
        assertTrue(DownloadLogic.canResume("FAILED"))
        assertFalse(DownloadLogic.canResume("RUNNING"))
        assertFalse(DownloadLogic.canResume("COMPLETED"))
        assertFalse(DownloadLogic.canResume("QUEUED"))
    }

    @Test
    fun `completion requires matching non zero length`() {
        assertTrue(DownloadLogic.isCompletedValid(1000, 1000))
        assertTrue(DownloadLogic.isCompletedValid(1000, -1))      // 总长未知时只要非空即可
        assertFalse(DownloadLogic.isCompletedValid(0, 1000))      // 空文件不算完成
        assertFalse(DownloadLogic.isCompletedValid(999, 1000))    // 长度不符不算完成
        assertFalse(DownloadLogic.isCompletedValid(1001, 1000))
    }

    @Test
    fun `media extension detection`() {
        assertTrue(DownloadLogic.mediaExtension("a.mp4"))
        assertTrue(DownloadLogic.mediaExtension("a.MKV"))
        assertFalse(DownloadLogic.mediaExtension("a.bin"))
        assertFalse(DownloadLogic.mediaExtension("a"))
    }
}
