package com.replica.core.download.engine

import kotlinx.coroutines.flow.Flow

/** 一个可取消的下载任务句柄。 */
interface DownloadHandle {
    val id: Long
    fun cancel()
}

data class DownloadProgress(
    val taskId: Long,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val chunkCount: Int,
    val chunksCompleted: Int,
) {
    val percent: Int
        get() = if (totalBytes > 0) ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else -1
}

sealed interface DownloadEvent {
    data class Started(val taskId: Long, val totalBytes: Long, val chunkCount: Int) : DownloadEvent
    data class Progress(val progress: DownloadProgress) : DownloadEvent
    data class Completed(val taskId: Long, val filePath: String) : DownloadEvent
    data class Failed(val taskId: Long, val reason: String, val cause: Throwable?) : DownloadEvent
    data object Paused : DownloadEvent
}

interface DownloadEngine {
    /** 事件流；同一引擎的所有任务共用一条流，按 [DownloadProgress.taskId] 区分。 */
    fun events(taskId: Long): Flow<DownloadEvent>

    suspend fun download(request: DownloadRequest): DownloadHandle

    fun cancel(taskId: Long)

    fun activeCount(): Int
}

data class DownloadRequest(
    val taskId: Long,
    val url: String,
    val targetPath: String,
    val headers: Map<String, String> = emptyMap(),
    val resumeFromBytes: Long = 0,
    val maxConnections: Int = 4,
    val onCompletion: suspend (filePath: String) -> Unit = {},
)
