package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.linkspace.app.data.local.entity.SyncOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncOperationDao {
    @Insert
    suspend fun insert(operation: SyncOperationEntity)

    @Query("SELECT * FROM sync_operations ORDER BY createdAt LIMIT :limit")
    suspend fun getPending(limit: Int): List<SyncOperationEntity>

    @Query("SELECT COUNT(*) FROM sync_operations")
    fun observePendingCount(): Flow<Int>

    @Query("DELETE FROM sync_operations WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("UPDATE sync_operations SET attempts = attempts + 1 WHERE id = :id")
    suspend fun incrementAttempts(id: String)
}
