package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.domain.model.ItemType
import androidx.room.Upsert
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.ReadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedItemDao {
    @Upsert
    suspend fun upsert(item: SavedItemEntity)

    @Query("SELECT * FROM saved_items WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): SavedItemEntity?

    @Query("SELECT * FROM saved_items WHERE id = :id AND deletedAt IS NULL")
    fun observeById(id: String): Flow<SavedItemEntity?>

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedItemEntity>>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND isInbox = 1")
    fun observeInboxCount(): Flow<Int>

    @Query("UPDATE saved_items SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    /** Moves live items to the Trash. Items already in the Trash keep their original date. */
    @Query("UPDATE saved_items SET deletedAt = :now, updatedAt = :now WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun trash(ids: List<String>, now: Long)

    @Query("UPDATE saved_items SET deletedAt = NULL, updatedAt = :now WHERE id IN (:ids) AND deletedAt IS NOT NULL")
    suspend fun restore(ids: List<String>, now: Long)

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, id")
    fun observeTrash(): Flow<List<SavedItemEntity>>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NOT NULL")
    fun observeTrashCount(): Flow<Int>

    @Query("SELECT id FROM saved_items WHERE deletedAt IS NOT NULL")
    suspend fun trashedIds(): List<String>

    @Query("SELECT id FROM saved_items WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoff")
    suspend fun expiredTrashIds(cutoff: Long): List<String>

    /** Local-only fields: the row's updatedAt is left alone so nothing looks edited. */
    @Query("UPDATE saved_items SET readStatus = :status WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun setReadStatus(ids: List<String>, status: ReadStatus)

    @Query("UPDATE saved_items SET queuedAt = :at WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun setQueuedAt(ids: List<String>, at: Long?)

    /** Reading now first, then the rest of the list in the order the user queued it. Finished items are not listed. */
    @Query(
        """
        SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND readStatus != 'DONE' AND (readStatus = 'READING' OR queuedAt IS NOT NULL)
        ORDER BY CASE WHEN readStatus = 'READING' THEN 0 ELSE 1 END, COALESCE(queuedAt, createdAt), id LIMIT :limit
        """,
    )
    fun observeUpNext(limit: Int): Flow<List<SavedItemEntity>>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND readStatus != 'DONE' AND (readStatus = 'READING' OR queuedAt IS NOT NULL)")
    fun observeUpNextCount(): Flow<Int>

    @Insert
    suspend fun insertAll(items: List<SavedItemEntity>)

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND isInbox = 1 ORDER BY createdAt DESC")
    fun observeInbox(): Flow<List<SavedItemEntity>>

    /** Live items whose link matches another live item. Oldest first inside a link, so the first row is the natural keeper. */
    @Query(
        """
        SELECT * FROM saved_items WHERE deletedAt IS NULL AND normalizedUrl IN (
            SELECT normalizedUrl FROM saved_items WHERE deletedAt IS NULL AND normalizedUrl IS NOT NULL GROUP BY normalizedUrl HAVING COUNT(*) > 1
        ) ORDER BY normalizedUrl, createdAt, id
        """,
    )
    fun observeDuplicateRows(): Flow<List<SavedItemEntity>>

    @Query("SELECT COUNT(*) FROM (SELECT 1 FROM saved_items WHERE deletedAt IS NULL AND normalizedUrl IS NOT NULL GROUP BY normalizedUrl HAVING COUNT(*) > 1)")
    fun observeDuplicateGroupCount(): Flow<Int>

    @Query("INSERT OR IGNORE INTO item_collection (itemId, collectionId, addedAt) SELECT :keepId, collectionId, addedAt FROM item_collection WHERE itemId IN (:otherIds)")
    suspend fun copyCollections(keepId: String, otherIds: List<String>)

    @Query("INSERT OR IGNORE INTO item_tag (itemId, tagId) SELECT :keepId, tagId FROM item_tag WHERE itemId IN (:otherIds)")
    suspend fun copyTags(keepId: String, otherIds: List<String>)

    @Query("UPDATE saved_items SET isFavorite = 1, updatedAt = :now WHERE id = :keepId AND isFavorite = 0 AND EXISTS (SELECT 1 FROM saved_items WHERE id IN (:otherIds) AND isFavorite = 1)")
    suspend fun inheritFavorite(keepId: String, otherIds: List<String>, now: Long)

    @Query("SELECT * FROM saved_items WHERE normalizedUrl = :key AND deletedAt IS NULL LIMIT 1")
    suspend fun findByNormalizedUrl(key: String): SavedItemEntity?

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND metadataStatus = 'PENDING' AND metadataAttempts < :maxAttempts ORDER BY createdAt")
    suspend fun getPendingMetadata(maxAttempts: Int): List<SavedItemEntity>

    /**
     * Fills in fetched details without overwriting user edits: the title is replaced only while it is
     * still the fallback (domain or URL), and description, site and thumbnail only while empty.
     */
    @Query(
        """
        UPDATE saved_items SET
            title = CASE WHEN (title = domain OR title = url) AND :title IS NOT NULL THEN :title ELSE title END,
            description = COALESCE(description, :description),
            siteName = COALESCE(siteName, :siteName),
            thumbnailUri = COALESCE(thumbnailUri, :thumbnailUri),
            type = CASE WHEN type = 'LINK' AND :article = 1 THEN 'ARTICLE' ELSE type END,
            metadataStatus = :status,
            metadataAttempts = metadataAttempts + 1,
            updatedAt = :now
        WHERE id = :id
        """,
    )
    suspend fun applyMetadata(
        id: String,
        title: String?,
        description: String?,
        siteName: String?,
        thumbnailUri: String?,
        article: Boolean,
        status: MetadataStatus,
        now: Long,
    )

    @Query("UPDATE saved_items SET metadataStatus = :status, metadataAttempts = metadataAttempts + 1, updatedAt = :now WHERE id = :id")
    suspend fun recordMetadataAttempt(id: String, status: MetadataStatus, now: Long)

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND isFavorite = 1 ORDER BY createdAt DESC")
    fun observeFavorites(): Flow<List<SavedItemEntity>>

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0
        AND NOT EXISTS (SELECT 1 FROM item_collection ic WHERE ic.itemId = saved_items.id)
        ORDER BY createdAt DESC
        """,
    )
    fun observeUnorganized(): Flow<List<SavedItemEntity>>

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 1 ORDER BY createdAt DESC")
    fun observeArchived(): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN isArchived = 0 THEN 1 ELSE 0 END), 0) AS total,
            COALESCE(SUM(CASE WHEN isArchived = 0 AND isFavorite = 1 THEN 1 ELSE 0 END), 0) AS favorites,
            COALESCE(SUM(CASE WHEN isArchived = 1 THEN 1 ELSE 0 END), 0) AS archived,
            COALESCE(SUM(CASE WHEN isArchived = 0 AND NOT EXISTS
                (SELECT 1 FROM item_collection ic WHERE ic.itemId = saved_items.id) THEN 1 ELSE 0 END), 0) AS unorganized
        FROM saved_items WHERE deletedAt IS NULL
        """,
    )
    fun observeCounts(): Flow<ItemCounts>

    @Query("UPDATE saved_items SET isFavorite = :value, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setFavorite(ids: List<String>, value: Boolean, now: Long)

    @Query("UPDATE saved_items SET isArchived = :value, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setArchived(ids: List<String>, value: Boolean, now: Long)

    @Query("UPDATE saved_items SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, now: Long)

    @Query("UPDATE saved_items SET content = :note, updatedAt = :now WHERE id = :id")
    suspend fun updateNote(id: String, note: String?, now: Long)

    @Query("UPDATE saved_items SET updatedAt = :now WHERE id IN (:ids)")
    suspend fun touch(ids: List<String>, now: Long)

    /** [before] makes repeat opens within a short span a no-op, so a busy UI never floods the database. */
    @Query("UPDATE saved_items SET lastOpenedAt = :now WHERE id = :id AND (lastOpenedAt IS NULL OR lastOpenedAt <= :before)")
    suspend fun markOpened(id: String, now: Long, before: Long)

    @RawQuery(observedEntities = [SavedItemEntity::class, ItemTagCrossRef::class, TagEntity::class, ItemCollectionCrossRef::class, CollectionEntity::class])
    fun search(query: SupportSQLiteQuery): Flow<List<SavedItemEntity>>

    @RawQuery(observedEntities = [SavedItemEntity::class, ItemTagCrossRef::class, TagEntity::class, ItemCollectionCrossRef::class, CollectionEntity::class])
    fun searchCount(query: SupportSQLiteQuery): Flow<Int>

    @Query("SELECT domain AS domain, COUNT(*) AS count FROM saved_items WHERE deletedAt IS NULL AND domain IS NOT NULL GROUP BY domain ORDER BY count DESC, domain LIMIT 100")
    fun observeDomains(): Flow<List<DomainCount>>

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND lastOpenedAt IS NOT NULL ORDER BY lastOpenedAt DESC, id LIMIT :limit")
    fun observeRecentlyOpened(limit: Int): Flow<List<SavedItemEntity>>

    /** Saved on [monthDay] ("MM-dd", device time zone) in an earlier year than the one starting at [yearStart]. */
    @Query(
        """
        SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND createdAt < :yearStart
        AND strftime('%m-%d', createdAt / 1000, 'unixepoch', 'localtime') = :monthDay
        ORDER BY createdAt DESC, id LIMIT :limit
        """,
    )
    fun observeOnThisDay(monthDay: String, yearStart: Long, limit: Int): Flow<List<SavedItemEntity>>

    /** Not opened since [cutoff]. An item never opened counts from the day it was saved. */
    @Query(
        """
        SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND COALESCE(lastOpenedAt, createdAt) < :cutoff
        ORDER BY COALESCE(lastOpenedAt, createdAt) ASC, id LIMIT :limit
        """,
    )
    fun observeForgotten(cutoff: Long, limit: Int): Flow<List<SavedItemEntity>>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND COALESCE(lastOpenedAt, createdAt) < :cutoff")
    fun observeForgottenCount(cutoff: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND createdAt >= :since")
    fun observeSavedSince(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_items WHERE deletedAt IS NULL AND lastOpenedAt >= :since")
    fun observeOpenedSince(since: Long): Flow<Int>

    /** Types of items saved or opened since [since]. */
    @Query("SELECT type AS type, COUNT(*) AS count FROM saved_items WHERE deletedAt IS NULL AND (createdAt >= :since OR lastOpenedAt >= :since) GROUP BY type ORDER BY count DESC, type")
    fun observeTypeCountsSince(since: Long): Flow<List<TypeCount>>

    @Query("SELECT localUri FROM saved_items WHERE id IN (:ids) AND localUri IS NOT NULL")
    suspend fun getLocalPaths(ids: List<String>): List<String>

    @Query("DELETE FROM saved_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

data class DomainCount(val domain: String, val count: Int)

data class TypeCount(val type: ItemType, val count: Int)

data class ItemCounts(val total: Int, val favorites: Int, val archived: Int, val unorganized: Int)
