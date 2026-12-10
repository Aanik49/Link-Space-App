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
    @Query("SELECT r.* FROM reminders r INNER JOIN saved_items i ON i.id = r.itemId WHERE r.isDone = 0 AND i.deletedAt IS NULL ORDER BY r.remindAt, r.id")
    fun observePending(): Flow<List<ReminderWithItem>>

    @Query("SELECT COUNT(*) FROM reminders r INNER JOIN saved_items i ON i.id = r.itemId WHERE r.isDone = 0 AND r.remindAt <= :now AND i.deletedAt IS NULL")
    suspend fun countDue(now: Long): Int

    /** Reminders whose notification has not been shown yet. These are the ones to (re)schedule. */
    @Query("SELECT r.* FROM reminders r INNER JOIN saved_items i ON i.id = r.itemId WHERE r.isDone = 0 AND r.notifiedAt IS NULL AND i.deletedAt IS NULL")
    suspend fun getSchedulable(): List<ReminderEntity>

    /** Open reminders of these items that have not fired. Used to schedule them again after a restore. */
    @Query("SELECT * FROM reminders WHERE itemId IN (:itemIds) AND isDone = 0 AND notifiedAt IS NULL")
    suspend fun openForItems(itemIds: List<String>): List<ReminderEntity>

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
