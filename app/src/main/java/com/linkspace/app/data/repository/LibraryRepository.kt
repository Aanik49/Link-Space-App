package com.linkspace.app.data.repository

import com.linkspace.app.data.local.dao.CollectionDao
import com.linkspace.app.data.local.dao.ReminderDao
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.dao.TagDao
import com.linkspace.app.data.local.toDomain
import com.linkspace.app.domain.model.CollectionRef
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.ItemDetail
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.domain.model.ReminderInfo
import com.linkspace.app.domain.model.SmartCounts
import com.linkspace.app.data.local.entity.SavedItemEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Read side of the library. UI code goes through this, never through DAOs. */
@Singleton
class LibraryRepository @Inject constructor(
    private val itemDao: SavedItemDao,
    private val collectionDao: CollectionDao,
    private val tagDao: TagDao,
    private val reminderDao: ReminderDao,
) {
    // Last copy of every item a list showed. Lets a detail page draw on its first frame, before its own query returns.
    private val seen = java.util.concurrent.ConcurrentHashMap<String, LibraryItem>()

    fun peek(id: String): LibraryItem? = seen[id]

    fun observeLibrary(scope: LibraryScope): Flow<List<LibraryItem>> {
        val items = when (scope) {
            LibraryScope.All -> itemDao.observeAll()
            LibraryScope.Favorites -> itemDao.observeFavorites()
            LibraryScope.Recent -> itemDao.observeRecent(RECENT_LIMIT)
            LibraryScope.Unorganized -> itemDao.observeUnorganized()
            LibraryScope.Archived -> itemDao.observeArchived()
            is LibraryScope.Collection -> collectionDao.observeItems(scope.id)
        }
        return combine(items, tagDao.observeLinks(), collectionDao.observeLinks()) { list, tagLinks, collectionLinks ->
            val tagsByItem = tagLinks.groupBy({ it.itemId }, { it.name })
            val collectionsByItem = collectionLinks.groupBy({ it.itemId }, { CollectionRef(it.collectionId, it.name) })
            list.map { LibraryItem(it.toDomain(), tagsByItem[it.id].orEmpty().sortedBy(String::lowercase), collectionsByItem[it.id].orEmpty()) }
                .onEach { seen[it.item.id] = it }
        }
    }

    /**
     * Adds tags and collections to a bounded list of items. Only links of these ids are read, so a large library is
     * never loaded whole. Callers keep the list at 900 ids or fewer (SQLite's bound-argument limit is 999).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun linked(items: Flow<List<SavedItemEntity>>): Flow<List<LibraryItem>> = items.flatMapLatest { list ->
        if (list.isEmpty()) {
            flowOf(emptyList())
        } else {
            val ids = list.map { it.id }
            combine(tagDao.observeLinksFor(ids), collectionDao.observeLinksFor(ids)) { tagLinks, collectionLinks ->
                val tagsByItem = tagLinks.groupBy({ it.itemId }, { it.name })
                val collectionsByItem = collectionLinks.groupBy({ it.itemId }, { CollectionRef(it.collectionId, it.name) })
                list.map { LibraryItem(it.toDomain(), tagsByItem[it.id].orEmpty().sortedBy(String::lowercase), collectionsByItem[it.id].orEmpty()) }
                    .onEach { seen[it.item.id] = it }
            }
        }
    }

    fun observeItem(id: String): Flow<ItemDetail?> = combine(
        itemDao.observeById(id),
        tagDao.observeForItem(id),
        collectionDao.observeForItem(id),
        reminderDao.observeForItem(id),
    ) { item, tags, collections, reminders ->
        item?.let {
            ItemDetail(
                LibraryItem(it.toDomain(), tags.map { t -> t.name }, collections.map { c -> CollectionRef(c.id, c.name) }),
                reminders.map { r -> ReminderInfo(r.id, r.remindAt, r.isDone) },
            )
        }
    }

    fun observeCollections(): Flow<List<CollectionSummary>> =
        collectionDao.observeWithCounts().map { list -> list.map { it.toDomain() } }

    fun observeCollection(id: String): Flow<CollectionSummary?> =
        observeCollections().map { list -> list.firstOrNull { it.id == id } }

    fun observeTagNames(): Flow<List<String>> = tagDao.observeAll().map { list -> list.map { it.name } }

    fun observeSmartCounts(): Flow<SmartCounts> = itemDao.observeCounts().map {
        SmartCounts(
            all = it.total,
            favorites = it.favorites,
            recent = minOf(it.total, RECENT_LIMIT),
            unorganized = it.unorganized,
            archived = it.archived,
        )
    }

    private companion object {
        const val RECENT_LIMIT = 50
    }
}
