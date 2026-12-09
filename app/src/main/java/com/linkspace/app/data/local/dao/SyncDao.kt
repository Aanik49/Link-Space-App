package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.SyncMetaEntity
import com.linkspace.app.data.local.entity.SyncOperationEntity
import com.linkspace.app.data.local.entity.TagEntity
import kotlinx.coroutines.flow.Flow

/** Everything the sync engine needs that the screens' DAOs do not offer. Only the sync layer uses it. */
@Dao
interface SyncDao {
    // state
    @Query("SELECT value FROM sync_meta WHERE `key` = :key")
    suspend fun meta(key: String): String?

    @Query("SELECT value FROM sync_meta WHERE `key` = :key")
    fun observeMeta(key: String): Flow<String?>

    @Upsert
    suspend fun putMeta(meta: SyncMetaEntity)

    @Query("DELETE FROM sync_meta WHERE `key` = :key")
    suspend fun dropMeta(key: String)

    @Query("SELECT * FROM sync_meta WHERE `key` LIKE :prefix || '%'")
    suspend fun metaWithPrefix(prefix: String): List<SyncMetaEntity>

    @Query("SELECT * FROM sync_meta")
    fun observeAllMeta(): Flow<List<SyncMetaEntity>>

    @Query("DELETE FROM sync_meta")
    suspend fun clearMeta()

    // outbox
    @Query("SELECT * FROM sync_operations WHERE attempts < :maxAttempts ORDER BY createdAt LIMIT :limit")
    suspend fun pending(maxAttempts: Int, limit: Int): List<SyncOperationEntity>

    @Query("DELETE FROM sync_operations WHERE entityType = :type AND entityId = :id AND createdAt = :createdAt")
    suspend fun removeIfUnchanged(type: String, id: String, createdAt: Long)

    @Query("UPDATE sync_operations SET attempts = attempts + 1, lastError = :error WHERE entityType = :type AND entityId = :id")
    suspend fun fail(type: String, id: String, error: String?)

    @Query("SELECT COUNT(*) FROM sync_operations WHERE attempts < :maxAttempts")
    fun observePending(maxAttempts: Int): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE attempts >= :maxAttempts")
    fun observeFailed(maxAttempts: Int): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE attempts < :maxAttempts")
    suspend fun pendingCount(maxAttempts: Int): Int

    @Query("DELETE FROM sync_operations")
    suspend fun clearOps()

    @Query("UPDATE sync_operations SET attempts = 0, lastError = NULL")
    suspend fun resetFailures()

    @Query("SELECT COUNT(*) FROM sync_operations WHERE entityType = :type AND entityId = :id AND operation = 'DELETE'")
    suspend fun deleteQueued(type: String, id: String): Int

    @Query("INSERT OR IGNORE INTO sync_operations(entityType, entityId, operation, attempts, createdAt) SELECT 'tag', id, 'UPSERT', 0, :now FROM tags")
    suspend fun enqueueAllTags(now: Long)

    @Query("INSERT OR IGNORE INTO sync_operations(entityType, entityId, operation, attempts, createdAt) SELECT 'collection', id, 'UPSERT', 0, :now FROM collections")
    suspend fun enqueueAllCollections(now: Long)

    @Query("INSERT OR IGNORE INTO sync_operations(entityType, entityId, operation, attempts, createdAt) SELECT 'item', id, 'UPSERT', 0, :now FROM saved_items")
    suspend fun enqueueAllItems(now: Long)

    @Query("INSERT OR IGNORE INTO sync_operations(entityType, entityId, operation, attempts, createdAt) SELECT 'reminder', id, 'UPSERT', 0, :now FROM reminders")
    suspend fun enqueueAllReminders(now: Long)

    @Query("INSERT OR REPLACE INTO sync_operations(entityType, entityId, operation, attempts, createdAt) VALUES(:type, :id, 'UPSERT', 0, :now)")
    suspend fun enqueueUpsert(type: String, id: String, now: Long)

    @Query("INSERT OR REPLACE INTO sync_operations(entityType, entityId, operation, attempts, createdAt) VALUES(:type, :id, 'DELETE', 0, :now)")
    suspend fun enqueueDelete(type: String, id: String, now: Long)

    // reads that build documents
    @Query("SELECT collectionId FROM item_collection WHERE itemId = :itemId ORDER BY collectionId")
    suspend fun collectionIdsOf(itemId: String): List<String>

    @Query("SELECT tagId FROM item_tag WHERE itemId = :itemId ORDER BY tagId")
    suspend fun tagIdsOf(itemId: String): List<String>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun collection(id: String): CollectionEntity?

    @Query("SELECT * FROM tags WHERE id = :id")
    suspend fun tag(id: String): TagEntity?

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun reminder(id: String): ReminderEntity?

    @Query("SELECT * FROM saved_items WHERE id = :id")
    suspend fun item(id: String): SavedItemEntity?

    @Query("SELECT * FROM saved_items WHERE normalizedUrl = :url AND deletedAt IS NULL LIMIT 1")
    suspend fun itemByUrl(url: String): SavedItemEntity?

    @Query("SELECT * FROM collections WHERE LOWER(name) = LOWER(:name) AND deletedAt IS NULL LIMIT 1")
    suspend fun collectionByName(name: String): CollectionEntity?

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL")
    suspend fun itemCountAll(): Int

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND type NOT IN ('IMAGE', 'PDF', 'FILE')")
    suspend fun itemCountTextOnly(): Int

    @Query("SELECT COUNT(*) FROM collections WHERE deletedAt IS NULL")
    suspend fun collectionCount(): Int

    @Query("SELECT COUNT(*) FROM tags")
    suspend fun tagCount(): Int

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL")
    fun observeItemTotal(): Flow<Int>

    @Query("SELECT COUNT(*) FROM collections WHERE deletedAt IS NULL")
    fun observeCollectionTotal(): Flow<Int>

    @Query("SELECT COUNT(*) FROM tags")
    fun observeTagTotal(): Flow<Int>

    @Query("SELECT COUNT(*) FROM reminders")
    suspend fun reminderCount(): Int

    @Query("SELECT COUNT(*) FROM saved_items WHERE id = :id")
    suspend fun itemExists(id: String): Int

    @Query("SELECT COUNT(*) FROM collections WHERE id = :id AND deletedAt IS NULL")
    suspend fun collectionExists(id: String): Int

    @Query("SELECT COUNT(*) FROM tags WHERE id = :id")
    suspend fun tagExists(id: String): Int

    // writes that apply cloud changes (always inside a suppressed transaction)
    @Upsert
    suspend fun upsertItem(item: SavedItemEntity)

    @Upsert
    suspend fun upsertCollection(collection: CollectionEntity)

    @Upsert
    suspend fun upsertTag(tag: TagEntity)

    @Upsert
    suspend fun upsertReminder(reminder: ReminderEntity)

    @Query("DELETE FROM saved_items WHERE id = :id")
    suspend fun deleteItem(id: String)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun deleteTag(id: String)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminder(id: String)

    @Query("UPDATE collections SET deletedAt = :at, updatedAt = :at WHERE id = :id AND deletedAt IS NULL")
    suspend fun softDeleteCollection(id: String, at: Long)

    @Query("DELETE FROM item_collection WHERE itemId = :itemId")
    suspend fun clearCollectionsOf(itemId: String)

    @Query("DELETE FROM item_tag WHERE itemId = :itemId")
    suspend fun clearTagsOf(itemId: String)

    @Query("DELETE FROM item_collection WHERE collectionId = :collectionId")
    suspend fun clearMembersOf(collectionId: String)

    @Query("INSERT OR IGNORE INTO item_collection(itemId, collectionId, addedAt) VALUES(:itemId, :collectionId, :at)")
    suspend fun attachCollection(itemId: String, collectionId: String, at: Long)

    @Query("INSERT OR IGNORE INTO item_tag(itemId, tagId) VALUES(:itemId, :tagId)")
    suspend fun attachTag(itemId: String, tagId: String)

    @Query("SELECT * FROM tags WHERE normalizedName = :name LIMIT 1")
    suspend fun tagByName(name: String): TagEntity?
}
