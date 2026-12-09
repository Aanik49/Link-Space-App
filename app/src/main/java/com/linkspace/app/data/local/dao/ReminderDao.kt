package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import kotlinx.coroutines.flow.Flow

data class ReminderWithItem(
    @Embedded val reminder: ReminderEntity,
    @Relation(parentColumn = "itemId", entityColumn = "id") val item: SavedItemEntity,
)

@Dao
interface ReminderDao {
    @Upsert
    suspend fun upsert(reminder: ReminderEntity)

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getById(id: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE itemId = :itemId ORDER BY remindAt")
    fun observeForItem(itemId: String): Flow<List<ReminderEntity>>

    /** Reminders still open, soonest first. Overdue ones come first. */
    @Transaction
    @Query("SELECT * FROM reminders WHERE isDone = 0 ORDER BY remindAt, id")
    fun observePending(): Flow<List<ReminderWithItem>>

    @Query("SELECT COUNT(*) FROM reminders WHERE isDone = 0 AND remindAt <= :now")
    suspend fun countDue(now: Long): Int

    /** Reminders whose notification has not been shown yet. These are the ones to (re)schedule. */
    @Query("SELECT * FROM reminders WHERE isDone = 0 AND notifiedAt IS NULL")
    suspend fun getSchedulable(): List<ReminderEntity>

    @Query("UPDATE reminders SET notifiedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun markNotified(id: String, now: Long)

    @Query("UPDATE reminders SET isDone = 1, updatedAt = CAST(strftime('%s','now') AS INTEGER) * 1000 WHERE id = :id")
    suspend fun markDone(id: String)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT id FROM reminders WHERE itemId IN (:itemIds)")
    suspend fun idsForItems(itemIds: List<String>): List<String>

    @Query("SELECT id FROM reminders WHERE itemId = :itemId")
    suspend fun idsForItem(itemId: String): List<String>

    @Query("DELETE FROM reminders WHERE itemId = :itemId")
    suspend fun deleteForItem(itemId: String)
}
