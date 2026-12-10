package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.linkspace.app.data.local.entity.SmartListEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SmartListDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(list: SmartListEntity)

    @Query("SELECT * FROM smart_lists ORDER BY createdAt, id")
    fun observeAll(): Flow<List<SmartListEntity>>

    @Query("SELECT * FROM smart_lists WHERE id = :id")
    suspend fun get(id: String): SmartListEntity?

    @Query("DELETE FROM smart_lists WHERE id = :id")
    suspend fun delete(id: String)
}
