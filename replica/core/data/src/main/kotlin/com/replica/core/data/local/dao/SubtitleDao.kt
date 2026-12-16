package com.replica.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.replica.core.data.local.entity.DanmakuMatchEntity
import com.replica.core.data.local.entity.DanmakuServerEntity
import com.replica.core.data.local.entity.ExternalSubtitleEntity
import com.replica.core.data.local.entity.SubtitleCacheEntity
import com.replica.core.data.local.entity.VideoMetadataEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubtitleDao {

    @Query("SELECT * FROM ExternalSubtitleEntity ORDER BY addedTimestamp DESC")
    fun observeExternal(): Flow<List<ExternalSubtitleEntity>>

    @Query("SELECT * FROM ExternalSubtitleEntity WHERE mediaTitle = :title LIMIT 1")
    suspend fun findExternalByTitle(title: String): ExternalSubtitleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExternal(item: ExternalSubtitleEntity): Long

    @Query("DELETE FROM ExternalSubtitleEntity WHERE id = :id")
    suspend fun deleteExternal(id: Long)

    @Query("SELECT * FROM subtitle_cache WHERE mediaTitle = :title AND language = :language LIMIT 1")
    suspend fun findCachedSubtitle(title: String, language: String): SubtitleCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCachedSubtitle(item: SubtitleCacheEntity): Long

    @Query("SELECT * FROM danmaku_servers ORDER BY createdAt ASC")
    fun observeDanmakuServers(): Flow<List<DanmakuServerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDanmakuServer(item: DanmakuServerEntity): Long

    @Query("UPDATE danmaku_servers SET isDefault = 0 WHERE id != :id")
    suspend fun clearOtherDefaults(id: Long)

    @Query("DELETE FROM danmaku_servers WHERE id = :id")
    suspend fun deleteDanmakuServer(id: Long)

    @Query("SELECT * FROM danmaku_match WHERE mediaTitle = :title LIMIT 1")
    suspend fun findMatch(title: String): DanmakuMatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatch(match: DanmakuMatchEntity): Long

    @Query("SELECT * FROM video_metadata_cache WHERE mediaTitle = :title LIMIT 1")
    suspend fun findMetadata(title: String): VideoMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMetadata(entity: VideoMetadataEntity)
}
