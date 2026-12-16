package com.replica.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.dao.SubtitleDao
import com.replica.core.data.local.entity.DanmakuMatchEntity
import com.replica.core.data.local.entity.DanmakuServerEntity
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.ExternalSubtitleEntity
import com.replica.core.data.local.entity.HistoryEntity
import com.replica.core.data.local.entity.PlaybackStateEntity
import com.replica.core.data.local.entity.PreferenceEntity
import com.replica.core.data.local.entity.RecentPlayEntity
import com.replica.core.data.local.entity.SubtitleCacheEntity
import com.replica.core.data.local.entity.VideoMetadataEntity

/**
 * 复刻文档第 5 节：把逆向所得的 `download_items`、`ExternalSubtitleEntity`、`danmaku_servers`、
 * `subtitle_cache`、`danmaku_match`、`video_metadata_cache`、`playback_state`、`recently_played`、
 * `History`、`Preference` 收进同一个库；`xy_*` 媒体库家族属于音乐产品线，本阶段不建。
 */
@Database(
    entities = [
        DownloadItemEntity::class,
        ExternalSubtitleEntity::class,
        SubtitleCacheEntity::class,
        DanmakuServerEntity::class,
        DanmakuMatchEntity::class,
        VideoMetadataEntity::class,
        PlaybackStateEntity::class,
        RecentPlayEntity::class,
        HistoryEntity::class,
        PreferenceEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun subtitleDao(): SubtitleDao
    abstract fun playbackDao(): PlaybackDao

    companion object {
        const val NAME = "subplayer.db"
    }
}
