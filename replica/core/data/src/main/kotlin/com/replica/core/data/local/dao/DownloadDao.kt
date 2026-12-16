package com.replica.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM download_items ORDER BY timeQueued DESC")
    fun observeAll(): Flow<List<DownloadItemEntity>>

    @Query("SELECT * FROM download_items WHERE status = :status ORDER BY timeQueued ASC")
    suspend fun byStatus(status: String): List<DownloadItemEntity>

    @Query("SELECT * FROM download_items WHERE id = :id")
    suspend fun byId(id: Long): DownloadItemEntity?

    @Query("SELECT * FROM download_items WHERE url = :url AND fileName = :fileName LIMIT 1")
    suspend fun findDuplicate(url: String, fileName: String): DownloadItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DownloadItemEntity): Long

    @Update
    suspend fun update(item: DownloadItemEntity)

    @Query(
        """
        UPDATE download_items SET
            status = :status,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            progress = :progress,
            failureReason = :failureReason
        WHERE id = :id
        """,
    )
    suspend fun updateProgress(
        id: Long,
        status: String,
        downloadedBytes: Long,
        totalBytes: Long,
        progress: Int,
        failureReason: String?,
    )

    @Query("UPDATE download_items SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("DELETE FROM download_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM download_items WHERE status = 'RUNNING'")
    fun observeRunningCount(): Flow<Int>

    companion object {
        val ALL_ACTIVE = listOf(DownloadStatus.QUEUED, DownloadStatus.RUNNING)
    }
}
