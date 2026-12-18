package com.replica.app.download

import com.replica.core.data.local.entity.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 引擎事件 → 落库字段的映射语义。 */
class DownloadEventsTest {

    @Test
    fun `running keeps progress clamped and clears failure`() {
        val u = DownloadEvents.running(downloadedBytes = 5_000, totalBytes = 10_000, progress = 50)
        assertEquals(DownloadStatus.RUNNING, u.status)
        assertEquals(5_000L, u.downloadedBytes)
        assertEquals(10_000L, u.totalBytes)
        assertEquals(50, u.progress)
        assertNull(u.failureReason)

        assertEquals(100, DownloadEvents.running(0, 1000, 150).progress)
        assertEquals(0, DownloadEvents.running(0, 1000, -5).progress)
    }

    @Test
    fun `completed prefers real file size over engine totals`() {
        // 引擎给的 total 未知（-1）时，旧实现会把 downloadedBytes 写成 0；这里以文件实际长度为准
        val u = DownloadEvents.completed(fileSize = 10_000, knownTotal = -1)
        assertEquals(DownloadStatus.COMPLETED, u.status)
        assertEquals(10_000L, u.downloadedBytes)
        assertEquals(10_000L, u.totalBytes)
        assertEquals(100, u.progress)
        assertNull(u.failureReason)

        // 两者一致时照用
        val v = DownloadEvents.completed(fileSize = 10_000, knownTotal = 10_000)
        assertEquals(10_000L, v.totalBytes)
    }

    @Test
    fun `completed falls back to known total when file is missing`() {
        val u = DownloadEvents.completed(fileSize = 0, knownTotal = 8_000)
        assertEquals(8_000L, u.downloadedBytes)
        assertEquals(8_000L, u.totalBytes)
        assertEquals(100, u.progress)
    }

    @Test
    fun `cancelled failure is stored as paused and without error text`() {
        val u = DownloadEvents.failed("cancelled", downloadedBytes = 3_000, totalBytes = 10_000, progress = 30)
        assertEquals(DownloadStatus.PAUSED, u.status)
        assertEquals(3_000L, u.downloadedBytes)
        assertEquals(30, u.progress)
        assertNull(u.failureReason)
    }

    @Test
    fun `real failure keeps reason and bytes`() {
        val u = DownloadEvents.failed("分片 2/4 失败：HTTP 500", 4_000, 10_000, 40)
        assertEquals(DownloadStatus.FAILED, u.status)
        assertEquals("分片 2/4 失败：HTTP 500", u.failureReason)
        assertEquals(4_000L, u.downloadedBytes)
        // 空 reason 也要有兜底文案，不能给界面一个空字符串
        assertEquals("下载失败", DownloadEvents.failed("", 0, 0, 0).failureReason)
    }

    @Test
    fun `terminal statuses are completed failed and paused`() {
        assertTrue(DownloadEvents.isTerminal(DownloadStatus.COMPLETED))
        assertTrue(DownloadEvents.isTerminal(DownloadStatus.FAILED))
        assertTrue(DownloadEvents.isTerminal(DownloadStatus.PAUSED))
        assertFalse(DownloadEvents.isTerminal(DownloadStatus.RUNNING))
        assertFalse(DownloadEvents.isTerminal(DownloadStatus.QUEUED))
    }

    @Test
    fun `completed is never overwritten by late progress or pause`() {
        val pause = DownloadEvents.failed("cancelled", 3_200_000, 4_011_790, 80)
        val progress = DownloadEvents.running(3_200_000, 4_011_790, 80)
        // 已 COMPLETED 的任务：迟到的事件一律不落库
        assertFalse(DownloadEvents.shouldApply(DownloadStatus.COMPLETED, pause))
        assertFalse(DownloadEvents.shouldApply(DownloadStatus.COMPLETED, progress))
        // COMPLETED 自身仍可写（重复的完成事件幂等）
        assertTrue(DownloadEvents.shouldApply(DownloadStatus.COMPLETED, DownloadEvents.completed(4_011_790, 4_011_790)))
        // 其他任何状态都允许更新
        assertTrue(DownloadEvents.shouldApply(DownloadStatus.RUNNING, progress))
        assertTrue(DownloadEvents.shouldApply(DownloadStatus.PAUSED, progress))
        assertTrue(DownloadEvents.shouldApply(DownloadStatus.FAILED, pause))
        assertTrue(DownloadEvents.shouldApply(null, progress))
    }
}
