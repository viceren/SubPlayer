package com.replica.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 外部字幕缓存表，字段与逆向所得 DDL 一致。 */
@Entity(tableName = "ExternalSubtitleEntity", indices = [Index("mediaTitle")])
data class ExternalSubtitleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalUri: String,
    val originalFileName: String,
    val cachedFilePath: String,
    val mediaTitle: String,
    val addedTimestamp: Long,
)

/** 已下载字幕的索引，供"按媒体标题复用"查询。 */
@Entity(
    tableName = "subtitle_cache",
    indices = [Index("mediaTitle"), Index("language")],
)
data class SubtitleCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerId: String,
    val providerItemId: String,
    val mediaTitle: String,
    val language: String,
    val fileName: String,
    val localPath: String,
    val downloadedAt: Long,
)

/** 用户自建弹幕服务器，字段与逆向所得 DDL 一致。 */
@Entity(tableName = "danmaku_servers")
data class DanmakuServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val isEnabled: Boolean,
    val isDefault: Boolean,
    val createdAt: Long,
)

/** 弹幕匹配缓存：媒体标题 -> 剧集，避免重复匹配请求。 */
@Entity(tableName = "danmaku_match", indices = [Index("mediaTitle", unique = true)])
data class DanmakuMatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaTitle: String,
    val animeId: Long,
    val animeTitle: String,
    val episodeId: Long,
    val episodeTitle: String,
    val durationMs: Long,
    val matchedAt: Long,
)

/** 视频元数据缓存（含"是否带内封字幕"标记，对齐原版迁移列）。 */
@Entity(tableName = "video_metadata_cache", indices = [Index("mediaTitle")])
data class VideoMetadataEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaTitle: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoCodec: String?,
    val audioCodec: String?,
    val container: String?,
    val hasEmbeddedSubtitles: Boolean,
    val probedAt: Long,
)
