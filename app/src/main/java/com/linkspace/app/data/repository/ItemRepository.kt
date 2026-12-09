package com.linkspace.app.data.repository

import androidx.room.withTransaction
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.dao.TagDao
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import javax.inject.Inject
import javax.inject.Singleton

/** Changes to saved items: flags, text, collections, tags and deletion. */
@Singleton
class ItemRepository @Inject constructor(
    private val db: LinkSpaceDatabase,
    private val itemDao: SavedItemDao,
    private val collectionDao: CollectionDao,
    private val tagDao: TagDao,
    private val tagResolver: TagResolver,
    private val fileImporter: FileImporter,
) {
    suspend fun setFavorite(ids: Collection<String>, value: Boolean) = inChunks(ids) { itemDao.setFavorite(it, value, nowMillis()) }

    suspend fun setArchived(ids: Collection<String>, value: Boolean) = inChunks(ids) { itemDao.setArchived(it, value, nowMillis()) }

    suspend fun updateTitle(id: String, title: String) {
        val clean = title.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE)
        if (clean.isNotEmpty()) itemDao.updateTitle(id, clean, nowMillis())
    }

    suspend fun updateNote(id: String, note: String?) =
        itemDao.updateNote(id, note?.trim()?.take(MAX_NOTE)?.ifEmpty { null }, nowMillis())

    suspend fun markOpened(id: String) = itemDao.markOpened(id, nowMillis())

    /** Adds the items to each collection. Existing memberships stay. */
    suspend fun addToCollections(ids: Collection<String>, collectionIds: Collection<String>) = db.withTransaction {
        val now = nowMillis()
        for (itemId in ids) for (collectionId in collectionIds) {
            collectionDao.addItem(ItemCollectionCrossRef(itemId, collectionId, now))
        }
        inChunks(ids) { itemDao.touch(it, now) }
    }

    /** Makes the item belong to exactly [collectionIds]. */
    suspend fun setCollections(id: String, collectionIds: Set<String>) = db.withTransaction {
        val now = nowMillis()
        collectionDao.removeAllForItem(id)
        collectionIds.forEach { collectionDao.addItem(ItemCollectionCrossRef(id, it, now)) }
        itemDao.touch(listOf(id), now)
    }

    /** Takes the items out of one collection. The items themselves stay in the library. */
    suspend fun removeFromCollection(ids: Collection<String>, collectionId: String) = db.withTransaction {
        inChunks(ids) { collectionDao.removeItems(it, collectionId) }
        inChunks(ids) { itemDao.touch(it, nowMillis()) }
    }

    suspend fun addTags(ids: Collection<String>, names: List<String>) = db.withTransaction {
        val tagIds = tagResolver.ensure(names)
        for (itemId in ids) tagIds.forEach { tagDao.attach(ItemTagCrossRef(itemId, it)) }
        inChunks(ids) { itemDao.touch(it, nowMillis()) }
    }

    suspend fun removeTags(ids: Collection<String>, names: List<String>) = db.withTransaction {
        val normalized = names.mapNotNull { SaveRepository.cleanTag(it) }.map { it.lowercase() }
        if (normalized.isNotEmpty()) {
            val tagIds = tagDao.idsForNames(normalized)
            inChunks(ids) { tagDao.detachMany(it, tagIds) }
            tagDao.deleteUnused()
        }
        inChunks(ids) { itemDao.touch(it, nowMillis()) }
    }

    /** Permanently removes the items and any files LinkSpace copied for them. */
    suspend fun delete(ids: Collection<String>) {
        val list = ids.toList()
        val paths = list.chunked(CHUNK).flatMap { itemDao.getLocalPaths(it) }
        db.withTransaction {
            inChunks(list) { itemDao.deleteByIds(it) }
            tagDao.deleteUnused()
        }
        paths.forEach { fileImporter.deleteFolderOf(it) }
    }

    private suspend fun inChunks(ids: Collection<String>, block: suspend (List<String>) -> Unit) {
        ids.toList().chunked(CHUNK).forEach { block(it) }
    }

    private companion object {
        const val CHUNK = 500
        const val MAX_TITLE = 200
        const val MAX_NOTE = 10_000
    }
}
