package com.linkspace.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.data.repository.TagResolver
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.domain.model.NewItem
import com.linkspace.app.domain.model.SaveOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a device against an in-memory Room database, so the app's real data is never touched. */
@RunWith(AndroidJUnit4::class)
class LibraryRepositoryTest {
    private lateinit var db: LinkSpaceDatabase
    private lateinit var save: SaveRepository
    private lateinit var items: ItemRepository
    private lateinit var collections: CollectionRepository
    private lateinit var library: LibraryRepository

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LinkSpaceDatabase::class.java).allowMainThreadQueries().build()
        val importer = FileImporter(context)
        val tags = TagResolver(db.tagDao())
        save = SaveRepository(db, db.savedItemDao(), db.collectionDao(), db.tagDao(), tags, importer)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        items = ItemRepository(db, db.savedItemDao(), db.collectionDao(), db.tagDao(), tags, importer, db.reminderDao(), ReminderScheduler(context))
        collections = CollectionRepository(db, db.collectionDao(), importer)
        library = LibraryRepository(db.savedItemDao(), db.collectionDao(), db.tagDao(), db.reminderDao())
    }

    @After fun tearDown() = db.close()

    private fun saved(id: String, title: String = id, type: ItemType = ItemType.NOTE) =
        NewItem(id = id, type = type, title = title, content = "body $id")

    private suspend fun collectionId(name: String): String =
        (collections.create(CollectionDraft(name = name)) as CollectionResult.Saved).id

    private suspend fun all() = library.observeLibrary(LibraryScope.All).first()
    private suspend fun find(id: String) = library.observeItem(id).first()!!.library

    @Test fun createCollection_andRejectDuplicateName() = runBlocking {
        val id = collectionId("Recipes")
        assertEquals("Recipes", library.observeCollection(id).first()?.name)
        assertTrue(collections.create(CollectionDraft(name = "recipes")) is CollectionResult.NameTaken)
        assertTrue(collections.create(CollectionDraft(name = "  ")) is CollectionResult.InvalidName)
    }

    @Test fun editCollection_changesFields() = runBlocking {
        val id = collectionId("Old")
        val r = collections.update(id, CollectionDraft(name = "New", description = "d", iconName = "star", colorHex = "#45D4F0"))
        assertTrue(r is CollectionResult.Saved)
        val c = library.observeCollection(id).first()!!
        assertEquals(listOf("New", "d", "star", "#45D4F0"), listOf(c.name, c.description, c.iconName, c.colorHex))
    }

    @Test fun deleteCollection_keepsItems() = runBlocking {
        val c = collectionId("Temp")
        save.save(listOf(saved("a")), SaveOptions(collectionIds = setOf(c)))
        assertEquals(1, library.observeCollection(c).first()!!.itemCount)
        collections.delete(c)
        assertNull(library.observeCollection(c).first())
        val item = find("a")
        assertEquals("a", item.item.id)
        assertTrue(item.collections.isEmpty())
    }

    @Test fun itemCanBelongToSeveralCollections_andBeRemoved() = runBlocking {
        val a = collectionId("A")
        val b = collectionId("B")
        save.save(listOf(saved("x")), SaveOptions())
        items.addToCollections(listOf("x"), listOf(a, b))
        assertEquals(setOf(a, b), find("x").collections.map { it.id }.toSet())
        items.removeFromCollection(listOf("x"), a)
        assertEquals(listOf(b), find("x").collections.map { it.id })
        assertEquals(1, library.observeLibrary(LibraryScope.Collection(b)).first().size)
        assertEquals(0, library.observeLibrary(LibraryScope.Collection(a)).first().size)
        items.setCollections("x", setOf(a))
        assertEquals(listOf(a), find("x").collections.map { it.id })
    }

    @Test fun editItem_titleAndNote() = runBlocking {
        save.save(listOf(saved("e", "Before")), SaveOptions())
        items.updateTitle("e", "  After  ")
        items.updateNote("e", "my note")
        val i = find("e").item
        assertEquals("After", i.title)
        assertEquals("my note", i.note)
        items.updateTitle("e", "   ")
        assertEquals("After", find("e").item.title)
    }

    @Test fun deleteItem_removesIt() = runBlocking {
        save.save(listOf(saved("d1"), saved("d2")), SaveOptions())
        items.delete(listOf("d1"))
        assertEquals(listOf("d2"), all().map { it.item.id })
        assertNull(library.observeItem("d1").first())
    }

    @Test fun archiveAndRestore_movesBetweenScopes() = runBlocking {
        save.save(listOf(saved("r")), SaveOptions())
        items.setArchived(listOf("r"), true)
        assertTrue(all().isEmpty())
        assertEquals(listOf("r"), library.observeLibrary(LibraryScope.Archived).first().map { it.item.id })
        items.setArchived(listOf("r"), false)
        assertEquals(listOf("r"), all().map { it.item.id })
        assertTrue(library.observeLibrary(LibraryScope.Archived).first().isEmpty())
    }

    @Test fun favoriteAndUnfavorite() = runBlocking {
        save.save(listOf(saved("f")), SaveOptions())
        items.setFavorite(listOf("f"), true)
        assertEquals(listOf("f"), library.observeLibrary(LibraryScope.Favorites).first().map { it.item.id })
        assertTrue(find("f").item.isFavorite)
        items.setFavorite(listOf("f"), false)
        assertTrue(library.observeLibrary(LibraryScope.Favorites).first().isEmpty())
    }

    @Test fun addAndRemoveTags() = runBlocking {
        save.save(listOf(saved("t")), SaveOptions(tags = listOf("one")))
        items.addTags(listOf("t"), listOf("two", "ONE"))
        assertEquals(setOf("one", "two"), find("t").tags.map { it.lowercase() }.toSet())
        items.removeTags(listOf("t"), listOf("one", "two"))
        assertTrue(find("t").tags.isEmpty())
        assertFalse(library.observeTagNames().first().contains("two"))
    }

    @Test fun unorganized_excludesItemsInCollections() = runBlocking {
        val c = collectionId("C")
        save.save(listOf(saved("in"), saved("out")), SaveOptions())
        items.addToCollections(listOf("in"), listOf(c))
        assertEquals(listOf("out"), library.observeLibrary(LibraryScope.Unorganized).first().map { it.item.id })
        val counts = library.observeSmartCounts().first()
        assertEquals(2, counts.all)
        assertEquals(1, counts.unorganized)
    }

    @Test fun deleteItem_removesMembershipsButKeepsCollection() = runBlocking {
        val c = collectionId("Keep")
        save.save(listOf(saved("z")), SaveOptions(collectionIds = setOf(c)))
        items.delete(listOf("z"))
        assertNotNull(library.observeCollection(c).first())
        assertEquals(0, library.observeCollection(c).first()!!.itemCount)
    }
}
