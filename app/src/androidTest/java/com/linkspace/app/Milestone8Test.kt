package com.linkspace.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.DuplicateRepository
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.TagResolver
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.data.work.ReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Milestone 8 on a device: the duplicate finder. */
@RunWith(AndroidJUnit4::class)
class Milestone8Test {
    private lateinit var context: Context
    private lateinit var db: LinkSpaceDatabase
    private lateinit var items: ItemRepository
    private lateinit var library: LibraryRepository
    private lateinit var duplicates: DuplicateRepository
    private val dao get() = db.savedItemDao()

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, LinkSpaceDatabase::class.java).allowMainThreadQueries().build()
        items = ItemRepository(db, dao, db.collectionDao(), db.tagDao(), TagResolver(db.tagDao()), FileImporter(context), db.reminderDao(), ReminderScheduler(context))
        library = LibraryRepository(dao, db.collectionDao(), db.tagDao(), db.reminderDao())
        duplicates = DuplicateRepository(db, dao, items)
    }

    @After fun tearDown() = db.close()

    private suspend fun add(id: String, url: String?, createdAt: Long, favorite: Boolean = false) =
        dao.upsert(SavedItemEntity(id = id, type = ItemType.LINK, title = id, normalizedUrl = url, createdAt = createdAt, isFavorite = favorite))

    @Test fun groups_listOnlyLinksSavedTwice_oldestFirst() = runBlocking {
        add("new", "a.com/x", 20); add("old", "a.com/x", 10); add("solo", "b.com/y", 5); add("note", null, 1); add("note2", null, 2)
        val groups = duplicates.observeGroups().first()
        assertEquals(1, groups.size)
        assertEquals(listOf("old", "new"), groups.single().items.map { it.id })
        assertEquals(1, duplicates.observeGroupCount().first())
    }

    @Test fun trashedCopy_isNotADuplicate() = runBlocking {
        add("a", "a.com/x", 1); add("b", "a.com/x", 2)
        items.moveToTrash(listOf("b"))
        assertTrue(duplicates.observeGroups().first().isEmpty())
    }

    @Test fun merge_keeperTakesCollectionsTagsAndFavorite_othersGoToTrash() = runBlocking {
        add("keep", "a.com/x", 1); add("dup", "a.com/x", 2, favorite = true)
        val collection = (CollectionRepository(db, db.collectionDao(), FileImporter(context)).create(CollectionDraft(name = "Reading")) as CollectionResult.Saved).id
        items.addToCollections(listOf("dup"), listOf(collection))
        items.addTags(listOf("dup"), listOf("design"))
        items.addTags(listOf("keep"), listOf("own"))

        duplicates.merge("keep", listOf("keep", "dup"))

        val detail = library.observeItem("keep").first()!!
        assertEquals(listOf("Reading"), detail.library.collections.map { it.name })
        assertEquals(setOf("design", "own"), detail.library.tags.toSet())
        assertTrue(detail.library.item.isFavorite)
        assertEquals(listOf("dup"), items.trash.first().map { it.id })
        assertTrue(duplicates.observeGroups().first().isEmpty())
        // Undo brings the copy back.
        items.restore(listOf("dup"))
        assertEquals(1, duplicates.observeGroups().first().size)
    }
}
