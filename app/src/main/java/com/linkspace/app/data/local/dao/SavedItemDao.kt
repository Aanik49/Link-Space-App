package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.domain.model.MetadataStatus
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

    @Insert
    suspend fun insertAll(items: List<SavedItemEntity>)

    @Query("SELECT * FROM saved_items WHERE deletedAt IS NULL AND isArchived = 0 AND isInbox = 1 ORDER BY createdAt DESC")
    fun observeInbox(): Flow<List<SavedItemEntity>>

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

    @Query("UPDATE saved_items SET lastOpenedAt = :now WHERE id = :id")
    suspend fun markOpened(id: String, now: Long)

    @Query("SELECT localUri FROM saved_items WHERE id IN (:ids) AND localUri IS NOT NULL")
    suspend fun getLocalPaths(ids: List<String>): List<String>

    @Query("DELETE FROM saved_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

data class ItemCounts(val total: Int, val favorites: Int, val archived: Int, val unorganized: Int)
