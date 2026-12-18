package com.replica.core.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.replica.core.data.local.entity.NetworkConnectionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NetworkConnectionDao {

    @Query("SELECT * FROM network_connections ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<NetworkConnectionEntity>>

    @Query("SELECT * FROM network_connections WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): NetworkConnectionEntity?

    @Query("SELECT * FROM network_connections ORDER BY createdAt DESC")
    suspend fun all(): List<NetworkConnectionEntity>

    @Insert
    suspend fun insert(entity: NetworkConnectionEntity): Long

    @Update
    suspend fun update(entity: NetworkConnectionEntity)

    @Delete
    suspend fun delete(entity: NetworkConnectionEntity)

    @Query("DELETE FROM network_connections WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** 同协议+同名视作同一条，避免重复添加（保存时先查）。 */
    @Query(
        """
        SELECT * FROM network_connections
        WHERE protocol = :protocol AND host = :host AND port = :port AND username = :username
        LIMIT 1
        """,
    )
    suspend fun findSame(
        protocol: String,
        host: String,
        port: Int,
        username: String,
    ): NetworkConnectionEntity?
}