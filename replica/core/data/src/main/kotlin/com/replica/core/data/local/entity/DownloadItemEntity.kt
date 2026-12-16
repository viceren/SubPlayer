package com.replica.core.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 下载队列表。字段与逆向所得的 `download_items` 建表语句一致（见复刻文档第 5 节）。
 */
@Entity(
    tableName = "download_items",
    indices = [Index("status"), Index("sourceUrl")],
)
data class DownloadItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val dirPath: String,
    val fileName: String,
    val headersJson: String? = null,
    val status: String,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val failureReason: String? = null,
    val timeQueued: Long,
    val source: String,
    val title: String,
    val posterUrl: String? = null,
    val sourceUrl: String? = null,
    val isM3u8: Boolean,
    val proxyOverride: String? = null,
    val isAudio: Boolean,
    val chunkCount: Int,
)

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
}

object DownloadSource {
    const val BROWSER = "browser"
    const val SUBTITLE = "subtitle"
    const val PLAYER = "player"
}
