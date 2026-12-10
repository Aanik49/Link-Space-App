package com.linkspace.app.data.repository

import androidx.room.withTransaction
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.SavedItemDao
import com.linkspace.app.data.local.entity.SavedItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Items saved more than once under the same link. [items] is oldest first. */
data class DuplicateGroup(val key: String, val items: List<SavedItemEntity>)

@Singleton
class DuplicateRepository @Inject constructor(
    private val db: LinkSpaceDatabase,
    private val itemDao: SavedItemDao,
    private val items: ItemRepository,
) {
    fun observeGroups(): Flow<List<DuplicateGroup>> = itemDao.observeDuplicateRows().map { rows ->
        rows.groupBy { it.normalizedUrl.orEmpty() }.map { (key, list) -> DuplicateGroup(key, list) }
    }

    fun observeGroupCount(): Flow<Int> = itemDao.observeDuplicateGroupCount()

    /**
     * Keeps one item and moves the others to the Trash, so Undo works. The keeper first takes over their
     * collections, tags and favorite mark, so nothing the user organised is lost.
     */
    suspend fun merge(keepId: String, groupItemIds: Collection<String>) {
        val others = groupItemIds.filter { it != keepId }.distinct()
        if (others.isEmpty()) return
        db.withTransaction {
            val now = nowMillis()
            itemDao.copyCollections(keepId, others)
            itemDao.copyTags(keepId, others)
            itemDao.inheritFavorite(keepId, others, now)
            itemDao.touch(listOf(keepId), now)
        }
        items.moveToTrash(others)
    }
}
