package com.replica.app.download

import com.replica.core.data.local.entity.DownloadStatus

/**
 * 把引擎事件映射成「要写进 download_items 的字段」。
 *
 * 纯逻辑、可 JVM 单测：Service 只负责把结果写库。
 * 修掉的语义问题：
 * - 旧实现收到 Completed 时 downloadedBytes 用 totalBytes 推，若引擎给的总长未知（-1）会写 0；
 * - 旧实现收到 Failed("cancelled") 也标 FAILED；现在取消 = PAUSED（用户可续传）；
 * - 失败必须带 failureReason（旧实现留空，界面无从解释）。
 */
object DownloadEvents {

    data class Update(
        val status: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progress: Int,
        val failureReason: String? = null,
    )

    /** Started / Progress 用这个。 */
    fun running(
        downloadedBytes: Long,
        totalBytes: Long,
        progress: Int,
    ): Update = Update(
        status = DownloadStatus.RUNNING,
        downloadedBytes = downloadedBytes.coerceAtLeast(0L),
        totalBytes = totalBytes,
        progress = progress.coerceIn(0, 100),
        failureReason = null,
    )

    /** Completed：以落盘文件长度为准；已知总长时两者应一致。 */
    fun completed(fileSize: Long, knownTotal: Long): Update {
        val size = when {
            fileSize > 0L -> fileSize
            knownTotal > 0L -> knownTotal
            else -> 0L
        }
        return Update(
            status = DownloadStatus.COMPLETED,
            downloadedBytes = size,
            totalBytes = size,
            progress = 100,
            failureReason = null,
        )
    }

    /** Failed：cancelled 视为暂停（保留已下字节与分片），其余为真失败。 */
    fun failed(reason: String, downloadedBytes: Long, totalBytes: Long, progress: Int): Update {
        val cancelled = reason.startsWith("cancelled")
        return Update(
            status = if (cancelled) DownloadStatus.PAUSED else DownloadStatus.FAILED,
            downloadedBytes = downloadedBytes.coerceAtLeast(0L),
            totalBytes = totalBytes,
            progress = progress.coerceIn(0, 100),
            failureReason = if (cancelled) null else reason.ifBlank { "下载失败" },
        )
    }

    /**
     * 一条事件流是否已经走到终态（Completed/Failed）：Service 的收集协程据此收尾。
     * Paused/Started/Progress 都不算终态。
     */
    fun isTerminal(status: String): Boolean =
        status == DownloadStatus.COMPLETED || status == DownloadStatus.FAILED || status == DownloadStatus.PAUSED

    /**
     * 迟到的中间态事件不能覆盖终态：已 COMPLETED 的任务不能被之后到达的
     * PAUSED/RUNNING 覆盖回去（模拟器实测：暂停正好落在合并完成之后，
     * 完整文件被标成"已暂停 3.2 MB / 3.8 MB"）。
     */
    fun shouldApply(currentStatus: String?, update: Update): Boolean {
        if (currentStatus != DownloadStatus.COMPLETED) return true
        return update.status == DownloadStatus.COMPLETED
    }
}
