package com.replica.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.dao.NetworkConnectionDao
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.dao.SubtitleDao
import com.replica.core.data.local.entity.DanmakuMatchEntity
import com.replica.core.data.local.entity.DanmakuServerEntity
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.ExternalSubtitleEntity
import com.replica.core.data.local.entity.HistoryEntity
import com.replica.core.data.local.entity.NetworkConnectionEntity
import com.replica.core.data.local.entity.PlaybackStateEntity
import com.replica.core.data.local.entity.PreferenceEntity
import com.replica.core.data.local.entity.RecentPlayEntity
import com.replica.core.data.local.entity.SubtitleCacheEntity
import com.replica.core.data.local.entity.VideoMetadataEntity

/**
 * 复刻文档第 5 节：把逆向所得的 `download_items`、`ExternalSubtitleEntity`、`danmaku_servers`、
 * `subtitle_cache`、`danmaku_match`、`video_metadata_cache`、`playback_state`、`recently_played`、
 * `History`、`Preference` 收进同一个库；`xy_*` 媒体库家族属于音乐产品线，本阶段不建。
 *
 * version 2 新增 `network_connections`（本地网络浏览），迁移见 [MIGRATION_1_2]。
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
        NetworkConnectionEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun subtitleDao(): SubtitleDao
    abstract fun playbackDao(): PlaybackDao
    abstract fun networkConnectionDao(): NetworkConnectionDao

    companion object {
        const val NAME = "subplayer.db"

        /**
         * v1 → v2：新建网络连接表。字段与 [NetworkConnectionEntity] 逐列对应，
         * 用显式迁移而不是 destructiveMigration——用户已存的播放记录不能因为加功能被清掉。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_connections (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        displayName TEXT NOT NULL,
                        protocol TEXT NOT NULL,
                        host TEXT NOT NULL,
                        port INTEGER NOT NULL,
                        username TEXT NOT NULL,
                        secretRef TEXT NOT NULL,
                        basePath TEXT NOT NULL DEFAULT '/',
                        useTls INTEGER NOT NULL DEFAULT 0,
                        anonymous INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_connections_host ON network_connections (host)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_connections_protocol ON network_connections (protocol)")
            }
        }
    }
}