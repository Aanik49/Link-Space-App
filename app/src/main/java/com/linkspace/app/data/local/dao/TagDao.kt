package com.linkspace.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.TagEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TagDao {
    /** Returns the new row id, or -1 when a tag with the same normalized name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: TagEntity): Long

    @Query("SELECT * FROM tags WHERE normalizedName = :normalizedName")
    suspend fun getByNormalizedName(normalizedName: String): TagEntity?

    @Query("SELECT * FROM tags ORDER BY normalizedName")
    fun observeAll(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE id IN (SELECT tagId FROM item_tag WHERE itemId = :itemId)")
    suspend fun getForItem(itemId: String): List<TagEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attach(ref: ItemTagCrossRef)

    @Query("DELETE FROM item_tag WHERE itemId = :itemId AND tagId = :tagId")
    suspend fun detach(itemId: String, tagId: String)

    @Query(
        """
        SELECT t.* FROM tags t
        INNER JOIN item_tag it ON it.tagId = t.id
        WHERE it.itemId = :itemId
        ORDER BY t.normalizedName
        """,
    )
    fun observeForItem(itemId: String): Flow<List<TagEntity>>

    @Query("SELECT it.itemId AS itemId, t.name AS name FROM item_tag it INNER JOIN tags t ON t.id = it.tagId")
    fun observeLinks(): Flow<List<ItemTagName>>

    @Query("SELECT it.itemId AS itemId, t.name AS name FROM item_tag it INNER JOIN tags t ON t.id = it.tagId WHERE it.itemId IN (:itemIds)")
    fun observeLinksFor(itemIds: List<String>): Flow<List<ItemTagName>>

    @Query("DELETE FROM item_tag WHERE itemId = :itemId")
    suspend fun detachAll(itemId: String)

    @Query("DELETE FROM item_tag WHERE itemId IN (:itemIds) AND tagId IN (:tagIds)")
    suspend fun detachMany(itemIds: List<String>, tagIds: List<String>)

    @Query("SELECT id FROM tags WHERE normalizedName IN (:normalizedNames)")
    suspend fun idsForNames(normalizedNames: List<String>): List<String>

    /** Keeps the tag suggestion list free of tags nothing uses. */
    @Query("DELETE FROM tags WHERE id NOT IN (SELECT tagId FROM item_tag)")
    suspend fun deleteUnused()
}

data class ItemTagName(val itemId: String, val name: String)
