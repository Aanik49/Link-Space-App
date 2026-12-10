package com.linkspace.app.data.repository

import androidx.room.withTransaction
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.ReminderDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.data.local.dao.TagDao
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.domain.model.TrashPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.linkspace.app.data.local.entity.SavedItemEntity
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
    private val reminderDao: ReminderDao,
    private val reminderScheduler: ReminderScheduler,
) {
    suspend fun setFavorite(ids: Collection<String>, value: Boolean) = inChunks(ids) { itemDao.setFavorite(it, value, nowMillis()) }

    suspend fun setArchived(ids: Collection<String>, value: Boolean) = inChunks(ids) { itemDao.setArchived(it, value, nowMillis()) }

    suspend fun updateTitle(id: String, title: String) {
        val clean = title.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE)
        if (clean.isNotEmpty()) itemDao.updateTitle(id, clean, nowMillis())
    }

    suspend fun updateNote(id: String, note: String?) =
        itemDao.updateNote(id, note?.trim()?.take(MAX_NOTE)?.ifEmpty { null }, nowMillis())

    /** Repeat opens within [REOPEN_GAP] are ignored, so rapid taps and recompositions write once. */
    suspend fun markOpened(id: String) {
        val now = nowMillis()
        itemDao.markOpened(id, now, now - REOPEN_GAP)
    }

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

    private val _trashed = MutableSharedFlow<List<String>>(extraBufferCapacity = 8)

    /** Ids of items just moved to the Trash by the user. The app shows an Undo message for them. */
    val trashed = _trashed.asSharedFlow()

    val trash: Flow<List<SavedItemEntity>> get() = itemDao.observeTrash()
    val trashCount: Flow<Int> get() = itemDao.observeTrashCount()

    /**
     * Moves the items to the Trash. Nothing is removed: the rows, files, tags, collections and reminders stay,
     * so a restore brings back exactly what was there. Cloud copies are untouched until the item is deleted for good.
     */
    suspend fun moveToTrash(ids: Collection<String>) {
        val list = ids.distinct()
        if (list.isEmpty()) return
        inChunks(list) { itemDao.trash(it, nowMillis()) }
        _trashed.tryEmit(list)
    }

    suspend fun restore(ids: Collection<String>) {
        val list = ids.distinct()
        inChunks(list) { itemDao.restore(it, nowMillis()) }
        // Reminders that were skipped while the item was in the Trash are queued again. Overdue ones fire at once.
        list.chunked(CHUNK).flatMap { reminderDao.openForItems(it) }.forEach { reminderScheduler.schedule(it.id, it.remindAt) }
    }

    /** Deletes everything in the Trash for good. Returns how many items went. */
    suspend fun emptyTrash(): Int = itemDao.trashedIds().also { delete(it) }.size

    /** Deletes items that have been in the Trash for [TrashPolicy.KEEP_DAYS] days. Returns how many went. */
    suspend fun purgeExpired(now: Long = nowMillis()): Int =
        itemDao.expiredTrashIds(TrashPolicy.cutoff(now)).also { if (it.isNotEmpty()) delete(it) }.size

    /** Sets where the user is with the items. Finished items leave the Up next list. */
    suspend fun setReadStatus(ids: Collection<String>, status: ReadStatus) = db.withTransaction {
        inChunks(ids) { itemDao.setReadStatus(it, status) }
        if (status == ReadStatus.DONE) inChunks(ids) { itemDao.setQueuedAt(it, null) }
    }

    /** Puts items at the end of the Up next list, or takes them off it. */
    suspend fun setQueued(ids: Collection<String>, queued: Boolean) {
        val at = if (queued) nowMillis() else null
        inChunks(ids) { itemDao.setQueuedAt(it, at) }
    }

    /** Permanently removes the items and any files LinkSpace copied for them. Works on live and trashed items. */
    suspend fun delete(ids: Collection<String>) {
        val list = ids.toList()
        val paths = list.chunked(CHUNK).flatMap { itemDao.getLocalPaths(it) }
        // The rows go with the item, but queued work would otherwise sit until its time and then find nothing.
        val reminderIds = list.chunked(CHUNK).flatMap { reminderDao.idsForItems(it) }
        db.withTransaction {
            inChunks(list) { itemDao.deleteByIds(it) }
            tagDao.deleteUnused()
        }
        reminderIds.forEach(reminderScheduler::cancel)
        paths.forEach { fileImporter.deleteFolderOf(it) }
    }

    private suspend fun inChunks(ids: Collection<String>, block: suspend (List<String>) -> Unit) {
        ids.toList().chunked(CHUNK).forEach { block(it) }
    }

    private companion object {
        const val CHUNK = 500
        const val REOPEN_GAP = 60_000L
        const val MAX_TITLE = 200
        const val MAX_NOTE = 10_000
    }
}
