package com.replica.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.replica.core.data.local.entity.HistoryEntity
import com.replica.core.data.local.entity.PlaybackStateEntity
import com.replica.core.data.local.entity.RecentPlayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaybackDao {

    @Upsert
    suspend fun upsertState(state: PlaybackStateEntity)

    @Query("SELECT * FROM playback_state WHERE sourceUri = :uri LIMIT 1")
    suspend fun stateFor(uri: String): PlaybackStateEntity?

    @Query("SELECT positionMs FROM playback_state WHERE sourceUri = :uri LIMIT 1")
    fun observePosition(uri: String): Flow<Long?>

    @Query("SELECT * FROM recently_played ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<RecentPlayEntity>>

    @Upsert
    suspend fun upsertRecent(entity: RecentPlayEntity)

    @Query("DELETE FROM recently_played WHERE sourceUri = :uri")
    suspend fun deleteRecent(uri: String)

    @Query("DELETE FROM recently_played")
    suspend fun clearRecent()

    @Query("DELETE FROM playback_state")
    suspend fun clearPlaybackState()

    @Query("SELECT COUNT(*) FROM recently_played")
    suspend fun recentCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: HistoryEntity)

    @Query("SELECT * FROM History WHERE audioId = :audioId LIMIT 1")
    suspend fun historyFor(audioId: Long): HistoryEntity?

    @Update
    suspend fun updateHistory(item: HistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putPreference(entity: com.replica.core.data.local.entity.PreferenceEntity)

    @Query("SELECT * FROM Preference WHERE `key` = :key LIMIT 1")
    suspend fun preference(key: String): com.replica.core.data.local.entity.PreferenceEntity?
}
