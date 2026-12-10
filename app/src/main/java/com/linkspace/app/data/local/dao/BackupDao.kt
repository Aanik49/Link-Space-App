package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.domain.model.ItemType

data class IdName(val id: String, val name: String)
data class NameLink(val itemId: String, val name: String)

/** Reads for export, lookups for import and the wipe for "delete library". All other screens use their own DAOs. */
@Dao
interface BackupDao {
    // ---------- export ----------

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL")
    suspend fun liveItemCount(): Int

    /** Keyset paging: stable even if the library changes while the export runs. */
    @Query(
        "SELECT * FROM saved_items WHERE deletedAt IS NULL AND (createdAt > :createdAt OR (createdAt = :createdAt AND id > :id)) " +
            "ORDER BY createdAt, id LIMIT :limit",
    )
    suspend fun itemsAfter(createdAt: Long, id: String, limit: Int): List<SavedItemEntity>

    @Query("SELECT * FROM collections WHERE deletedAt IS NULL ORDER BY sortOrder, createdAt, id")
    suspend fun collections(): List<CollectionEntity>

    @Query("SELECT * FROM tags ORDER BY normalizedName")
    suspend fun tags(): List<TagEntity>

    @Query("SELECT * FROM item_collection")
    suspend fun itemCollections(): List<ItemCollectionCrossRef>

    @Query("SELECT * FROM item_tag")
    suspend fun itemTags(): List<ItemTagCrossRef>

    @Query("SELECT * FROM reminders")
    suspend fun reminders(): List<ReminderEntity>

    @Query("SELECT ic.itemId AS itemId, c.name AS name FROM item_collection ic JOIN collections c ON c.id = ic.collectionId WHERE c.deletedAt IS NULL AND ic.itemId IN (:ids) ORDER BY c.name")
    suspend fun collectionNamesFor(ids: List<String>): List<NameLink>

    @Query("SELECT it.itemId AS itemId, t.name AS name FROM item_tag it JOIN tags t ON t.id = it.tagId WHERE it.itemId IN (:ids) ORDER BY t.name")
    suspend fun tagNamesFor(ids: List<String>): List<NameLink>

    // ---------- import lookups ----------

    /** Includes deleted rows: their ids are still taken. */
    @Query("SELECT id FROM saved_items WHERE id IN (:ids)")
    suspend fun anyItemIds(ids: List<String>): List<String>

    @Query("SELECT id FROM saved_items WHERE deletedAt IS NULL AND id IN (:ids)")
    suspend fun liveItemIds(ids: List<String>): List<String>

    @Query("SELECT normalizedUrl FROM saved_items WHERE deletedAt IS NULL AND normalizedUrl IN (:keys)")
    suspend fun liveUrlKeys(keys: List<String>): List<String>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND url IS NULL AND type = :type AND createdAt = :createdAt AND title = :title AND COALESCE(content, '') = :content")
    suspend fun countSameNote(type: ItemType, createdAt: Long, title: String, content: String): Int

    @Query("SELECT id, LOWER(name) AS name FROM collections WHERE deletedAt IS NULL")
    suspend fun liveCollectionNames(): List<IdName>

    @Query("SELECT id FROM collections WHERE id IN (:ids)")
    suspend fun anyCollectionIds(ids: List<String>): List<String>

    @Query("SELECT MAX(sortOrder) FROM collections")
    suspend fun maxCollectionOrder(): Int?

    @Query("SELECT id, normalizedName AS name FROM tags")
    suspend fun tagIndex(): List<IdName>

    @Query("SELECT id FROM reminders WHERE id IN (:ids)")
    suspend fun anyReminderIds(ids: List<String>): List<String>

    // ---------- import writes (OR IGNORE: a row that appeared meanwhile is kept, never overwritten) ----------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollections(rows: List<CollectionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTags(rows: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItems(rows: List<SavedItemEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollectionRefs(rows: List<ItemCollectionCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagRefs(rows: List<ItemTagCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReminders(rows: List<ReminderEntity>)

    // ---------- storage and delete library ----------

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND localUri IS NOT NULL")
    suspend fun attachmentCount(): Int

    @Query("SELECT id FROM reminders")
    suspend fun allReminderIds(): List<String>

    @Query("DELETE FROM reminders") suspend fun deleteReminders()
    @Query("DELETE FROM item_collection") suspend fun deleteItemCollections()
    @Query("DELETE FROM item_tag") suspend fun deleteItemTags()
    @Query("DELETE FROM saved_items") suspend fun deleteItems()
    @Query("DELETE FROM collections") suspend fun deleteCollections()
    @Query("DELETE FROM tags") suspend fun deleteTags()
    /** Saved filters point at collections and tags that are gone after the wipe. */
    @Query("DELETE FROM smart_lists") suspend fun deleteSmartLists()
}
