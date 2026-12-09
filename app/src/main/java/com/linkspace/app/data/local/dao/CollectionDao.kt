package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.SavedItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {
    @Upsert
    suspend fun upsert(collection: CollectionEntity)

    @Query("SELECT * FROM collections WHERE deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query("SELECT COUNT(*) FROM collections WHERE deletedAt IS NULL")
    fun observeCount(): Flow<Int>

    @Query("UPDATE collections SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Upsert
    suspend fun addItem(ref: ItemCollectionCrossRef)

    @Query("DELETE FROM item_collection WHERE itemId = :itemId AND collectionId = :collectionId")
    suspend fun removeItem(itemId: String, collectionId: String)

    @Query(
        """
        SELECT i.* FROM saved_items i
        INNER JOIN item_collection ic ON ic.itemId = i.id
        WHERE ic.collectionId = :collectionId AND i.deletedAt IS NULL AND i.isArchived = 0
        ORDER BY ic.addedAt DESC
        """,
    )
    fun observeItems(collectionId: String): Flow<List<SavedItemEntity>>

    @Query(
        """
        SELECT c.* FROM collections c
        INNER JOIN item_collection ic ON ic.collectionId = c.id
        WHERE ic.itemId = :itemId AND c.deletedAt IS NULL
        ORDER BY c.sortOrder, c.createdAt
        """,
    )
    fun observeForItem(itemId: String): Flow<List<CollectionEntity>>

    @Query(
        """
        SELECT c.*, (
            SELECT COUNT(*) FROM item_collection ic
            INNER JOIN saved_items i ON i.id = ic.itemId
            WHERE ic.collectionId = c.id AND i.deletedAt IS NULL AND i.isArchived = 0
        ) AS itemCount
        FROM collections c WHERE c.deletedAt IS NULL ORDER BY c.sortOrder, c.createdAt
        """,
    )
    fun observeWithCounts(): Flow<List<CollectionWithCount>>

    @Query("SELECT * FROM collections WHERE deletedAt IS NULL AND LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): CollectionEntity?

    @Query("SELECT * FROM collections WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): CollectionEntity?

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM item_collection WHERE itemId IN (:itemIds) AND collectionId = :collectionId")
    suspend fun removeItems(itemIds: List<String>, collectionId: String)

    @Query("DELETE FROM item_collection WHERE itemId = :itemId")
    suspend fun removeAllForItem(itemId: String)

    @Query(
        """
        SELECT ic.itemId AS itemId, c.id AS collectionId, c.name AS name FROM item_collection ic
        INNER JOIN collections c ON c.id = ic.collectionId
        WHERE c.deletedAt IS NULL ORDER BY c.sortOrder, c.createdAt
        """,
    )
    fun observeLinks(): Flow<List<ItemCollectionName>>

    @Query(
        """
        SELECT ic.itemId AS itemId, c.id AS collectionId, c.name AS name FROM item_collection ic
        INNER JOIN collections c ON c.id = ic.collectionId
        WHERE c.deletedAt IS NULL AND ic.itemId IN (:itemIds) ORDER BY c.sortOrder, c.createdAt
        """,
    )
    fun observeLinksFor(itemIds: List<String>): Flow<List<ItemCollectionName>>

    /** Collections ranked by how many of their items were saved or opened since [since]. */
    @Query(
        """
        SELECT c.id AS id, c.name AS name, COUNT(DISTINCT i.id) AS count FROM collections c
        INNER JOIN item_collection ic ON ic.collectionId = c.id
        INNER JOIN saved_items i ON i.id = ic.itemId
        WHERE c.deletedAt IS NULL AND i.deletedAt IS NULL AND (i.createdAt >= :since OR i.lastOpenedAt >= :since)
        GROUP BY c.id ORDER BY count DESC, c.name LIMIT :limit
        """,
    )
    fun observeMostUsedSince(since: Long, limit: Int): Flow<List<CollectionUse>>
}

data class ItemCollectionName(val itemId: String, val collectionId: String, val name: String)

data class CollectionUse(val id: String, val name: String, val count: Int)
