package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.linkspace.app.data.local.entity.ReminderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Upsert
    suspend fun upsert(reminder: ReminderEntity)

    @Query("SELECT * FROM reminders WHERE itemId = :itemId ORDER BY remindAt")
    fun observeForItem(itemId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE isDone = 0 AND remindAt <= :now ORDER BY remindAt")
    fun observeDue(now: Long): Flow<List<ReminderEntity>>

    @Query("UPDATE reminders SET isDone = 1 WHERE id = :id")
    suspend fun markDone(id: String)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)
}
