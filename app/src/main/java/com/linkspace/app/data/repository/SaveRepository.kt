package com.linkspace.app.data.repository

import androidx.room.withTransaction
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.files.FileCandidate
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.files.ImportResult
import com.linkspace.app.core.util.newId
import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.dao.TagDao
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.data.local.toDomain
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.NewItem
import com.linkspace.app.domain.model.SaveOptions
import com.linkspace.app.domain.model.SavedItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Writes new items, merges into existing ones, and serves collection and tag choices for the save sheet. */
@Singleton
class SaveRepository @Inject constructor(
    private val db: LinkSpaceDatabase,
    private val itemDao: SavedItemDao,
    private val collectionDao: CollectionDao,
    private val tagDao: TagDao,
    private val tagResolver: TagResolver,
    private val fileImporter: FileImporter,
) {
    fun observeCollections(): Flow<List<CollectionSummary>> =
        collectionDao.observeWithCounts().map { list -> list.map { it.toDomain() } }

    fun observeTagNames(): Flow<List<String>> = tagDao.observeAll().map { list -> list.map { it.name } }

    suspend fun findDuplicate(dedupeKey: String): SavedItem? = itemDao.findByNormalizedUrl(dedupeKey)?.toDomain()

    /** Creates a collection, or returns the id of an existing one with the same name (any case). */
    suspend fun createCollection(rawName: String): String? = db.withTransaction {
        val name = cleanName(rawName, MAX_NAME) ?: return@withTransaction null
        collectionDao.findByName(name)?.id ?: CollectionEntity(name = name).also { collectionDao.upsert(it) }.id
    }

    /** Inserts all items and their collection and tag links in one transaction: all saved or none. */
    suspend fun save(items: List<NewItem>, options: SaveOptions) = db.withTransaction {
        val now = nowMillis()
        val tagIds = tagResolver.ensure(options.tags)
        val note = options.note?.trim()?.ifEmpty { null }
        val entities = items.mapIndexed { index, n ->
            SavedItemEntity(
                id = n.id,
                type = n.type,
                title = n.title,
                url = n.url,
                normalizedUrl = n.normalizedUrl,
                domain = n.domain,
                description = n.description,
                content = n.content ?: note,
                siteName = n.siteName,
                thumbnailUri = n.thumbnailUri,
                localUri = n.localPath,
                mimeType = n.mimeType,
                metadataStatus = n.metadataStatus,
                isFavorite = options.favorite,
                isInbox = options.collectionIds.isEmpty(),
                // Keeps the shared order when newest-first sorting meets one timestamp.
                createdAt = now - index,
                updatedAt = now,
            )
        }
        itemDao.insertAll(entities)
        for (e in entities) link(e.id, options.collectionIds, tagIds, now)
    }

    /**
     * Adds the sheet's choices to an item that is already saved. Nothing is removed or replaced:
     * collections and tags are added, a favorite is only ever switched on, and a different note is appended.
     */
    suspend fun updateExisting(itemId: String, options: SaveOptions) = db.withTransaction {
        val existing = itemDao.getById(itemId) ?: return@withTransaction
        val now = nowMillis()
        val note = options.note?.trim()?.ifEmpty { null }
        val mergedNote = when {
            note == null -> existing.content
            existing.content.isNullOrBlank() -> note
            existing.content.contains(note) -> existing.content
            else -> existing.content + "\n\n" + note
        }
        itemDao.upsert(
            existing.copy(
                content = mergedNote,
                isFavorite = existing.isFavorite || options.favorite,
                isInbox = existing.isInbox && options.collectionIds.isEmpty(),
                updatedAt = now,
            ),
        )
        link(itemId, options.collectionIds, tagResolver.ensure(options.tags), now)
    }

    /**
     * Copies each file into app storage, then saves all that worked in one transaction.
     * If the database write fails, the copied files are removed again.
     */
    suspend fun saveFiles(candidates: List<FileCandidate>, singleTitle: String?, options: SaveOptions): FileSaveResult {
        val items = ArrayList<NewItem>()
        var failed = 0
        for (candidate in candidates) {
            val id = newId()
            when (val result = fileImporter.import(candidate, id)) {
                is ImportResult.Success -> items += NewItem(
                    id = id,
                    type = result.file.type,
                    title = singleTitle?.takeIf { candidates.size == 1 && it.isNotBlank() }
                        ?: candidate.displayName.substringBeforeLast('.'),
                    localPath = result.file.relativePath,
                    mimeType = result.file.mimeType,
                )
                is ImportResult.Failure -> failed++
            }
        }
        if (items.isEmpty()) return FileSaveResult(0, failed)
        try {
            save(items, options)
        } catch (e: Exception) {
            items.forEach { fileImporter.discard(it.id) }
            throw e
        }
        return FileSaveResult(items.size, failed)
    }

    private suspend fun link(itemId: String, collectionIds: Set<String>, tagIds: List<String>, now: Long) {
        collectionIds.forEach { collectionDao.addItem(ItemCollectionCrossRef(itemId, it, now)) }
        tagIds.forEach { tagDao.attach(ItemTagCrossRef(itemId, it)) }
    }

    companion object {
        const val MAX_NAME = 60
        const val MAX_TAGS = 10
        const val MAX_TAG_LENGTH = 32

        fun cleanName(raw: String, max: Int): String? =
            raw.trim().replace(Regex("\\s+"), " ").take(max).ifBlank { null }

        fun cleanTag(raw: String): String? = cleanName(raw.trim().trimStart('#'), MAX_TAG_LENGTH)
    }
}

data class FileSaveResult(val saved: Int, val failed: Int)
