package com.replica.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 播放位置与偏好（音轨/字幕选择），按源唯一。 */
@Entity(tableName = "playback_state", indices = [Index("sourceUri", unique = true)])
data class PlaybackStateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUri: String,
    val mediaTitle: String? = null,
    val positionMs: Long,
    val durationMs: Long,
    val audioTrackIndex: Int? = null,
    val subtitleTrackIndex: Int? = null,
    val subtitleDelayMs: Long = 0,
    val speed: Double = 1.0,
    val updatedAt: Long,
)

/** 最近播放（本地与网络两种来源统一一张表）。 */
@Entity(tableName = "recently_played", indices = [Index("lastPlayedAt")])
data class RecentPlayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUri: String,
    val mediaTitle: String?,
    val posterUrl: String? = null,
    val isNetwork: Boolean,
    val lastPlayedAt: Long,
    val playCount: Int = 1,
)

/** 播放历史统计表，字段与逆向所得的 `History` 一致。 */
@Entity(tableName = "History")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val audioId: Long,
    val playCount: Int,
    val lastPlay: Long,
)

/** 通用键值偏好表，字段与逆向所得的 `Preference` 一致。 */
@Entity(tableName = "Preference")
data class PreferenceEntity(
    @PrimaryKey val key: String,
    val longValue: Long? = null,
    val stringValue: String? = null,
    val booleanValue: Boolean? = null,
)
