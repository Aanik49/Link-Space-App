package com.linkspace.app

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.Migrations
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.notify.Notifier
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.ReminderOutcome
import com.linkspace.app.data.repository.ReminderProcessor
import com.linkspace.app.data.repository.ReminderRepository
import com.linkspace.app.data.repository.RevisitRepository
import com.linkspace.app.data.repository.TagResolver
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.ReadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneOffset

/** Milestone 7 on a device: the Trash, Undo, reading status, the Up next list and the 5 to 6 migration. */
@RunWith(AndroidJUnit4::class)
class Milestone7Test {
    private lateinit var context: Context
    private lateinit var db: LinkSpaceDatabase
    private lateinit var items: ItemRepository
    private lateinit var library: LibraryRepository
    private lateinit var reminders: ReminderRepository
    private lateinit var revisit: RevisitRepository
    private lateinit var scheduler: ReminderScheduler
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var prefsFile: File
    private lateinit var storeScope: CoroutineScope
    private val dao get() = db.savedItemDao()
    private val day = 24L * 60 * 60 * 1000

    private class FakeNotifier : Notifier {
        val posted = mutableListOf<String>()
        override fun canPost() = true
        override fun postReminder(reminderId: String, itemId: String, itemTitle: String) { posted += itemId }
        override fun postDailyNudge(forgotten: Int, onThisDay: Int, dueReminders: Int) = Unit
        override fun postWeeklyRecap(saved: Int, opened: Int) = Unit
    }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, LinkSpaceDatabase::class.java).allowMainThreadQueries().build()
        prefsFile = File(context.cacheDir, "m7-${System.nanoTime()}.preferences_pb")
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        prefs = UserPreferencesRepository(PreferenceDataStoreFactory.create(scope = storeScope) { prefsFile })
        val importer = FileImporter(context)
        scheduler = ReminderScheduler(context)
        items = ItemRepository(db, dao, db.collectionDao(), db.tagDao(), TagResolver(db.tagDao()), importer, db.reminderDao(), scheduler)
        library = LibraryRepository(dao, db.collectionDao(), db.tagDao(), db.reminderDao())
        reminders = ReminderRepository(db, db.reminderDao(), scheduler, prefs)
        revisit = RevisitRepository(dao, db.collectionDao(), library, reminders, prefs)
    }

    @After fun tearDown() { db.close(); storeScope.cancel(); prefsFile.delete() }

    private suspend fun add(id: String, title: String = id, type: ItemType = ItemType.LINK, createdAt: Long = System.currentTimeMillis(), archived: Boolean = false, localUri: String? = null) =
        dao.upsert(SavedItemEntity(id = id, type = type, title = title, createdAt = createdAt, isArchived = archived, localUri = localUri))

    private suspend fun liveIds() = dao.observeAll().first().map { it.id }.toSet()

    // ---------- Trash ----------

    @Test fun trash_hidesTheItemEverywhereButKeepsTheRow() = runBlocking {
        add("a"); add("b"); add("c")
        items.moveToTrash(listOf("b"))
        assertEquals(setOf("a", "c"), liveIds())
        assertNull(dao.getById("b"))
        assertEquals(2, dao.observeCount().first())
        assertEquals(1, items.trashCount.first())
        assertEquals(listOf("b"), items.trash.first().map { it.id })
        assertNotNull(dao.observeTrash().first().single().deletedAt)
    }

    @Test fun trash_announcesTheIdsSoTheAppCanOfferUndo() = runBlocking {
        add("a"); add("b")
        val seen = async(start = CoroutineStart.UNDISPATCHED) { items.trashed.first() }
        items.moveToTrash(listOf("a", "b"))
        assertEquals(listOf("a", "b"), seen.await())
        items.restore(seen.await()) // what Undo does
        assertEquals(setOf("a", "b"), liveIds())
        assertEquals(0, items.trashCount.first())
    }

    @Test fun restore_bringsBackCollectionsTagsAndReminders() = runBlocking {
        add("a", title = "Keep me")
        val collection = (CollectionRepository(db, db.collectionDao(), FileImporter(context))
            .create(com.linkspace.app.data.repository.CollectionDraft(name = "Reading")) as com.linkspace.app.data.repository.CollectionResult.Saved).id
        items.addToCollections(listOf("a"), listOf(collection))
        items.addTags(listOf("a"), listOf("design"))
        items.setFavorite(listOf("a"), true)
        reminders.set("a", System.currentTimeMillis() + 3_600_000)
        assertEquals(1, reminders.observePending().first().size)

        items.moveToTrash(listOf("a"))
        assertTrue("a trashed item has no pending reminder", reminders.observePending().first().isEmpty())
        assertTrue(db.collectionDao().observeWithCounts().first().all { it.itemCount == 0 })

        items.restore(listOf("a"))
        val detail = library.observeItem("a").first()!!
        assertEquals(listOf("Reading"), detail.library.collections.map { it.name })
        assertEquals(listOf("design"), detail.library.tags)
        assertTrue(detail.library.item.isFavorite)
        assertEquals(1, reminders.observePending().first().size)
    }

    @Test fun trashedItem_reminderDoesNotFireAndFiresAgainAfterRestore() = runBlocking {
        add("a")
        reminders.set("a", System.currentTimeMillis() + 1000)
        val reminderId = reminders.observePending().first().single().reminderId
        val fake = FakeNotifier()
        val processor = ReminderProcessor(db.reminderDao(), dao, prefs, fake, scheduler)
        val later = System.currentTimeMillis() + 5000
        items.moveToTrash(listOf("a"))
        assertEquals(ReminderOutcome.Skipped, processor.process(reminderId, now = later, zone = ZoneOffset.UTC))
        assertTrue(fake.posted.isEmpty())
        items.restore(listOf("a"))
        assertEquals(ReminderOutcome.Posted, processor.process(reminderId, now = later + 1, zone = ZoneOffset.UTC))
        assertEquals(listOf("a"), fake.posted)
    }

    @Test fun purgeExpired_deletesOnlyItemsOlderThanThirtyDays_andTheirFiles() = runBlocking {
        val oldFile = File(context.filesDir, "items/m7-old/doc.pdf").also { it.parentFile!!.mkdirs(); it.writeText("x") }
        val youngFile = File(context.filesDir, "items/m7-young/doc.pdf").also { it.parentFile!!.mkdirs(); it.writeText("x") }
        add("m7-old", type = ItemType.PDF, localUri = "items/m7-old/doc.pdf")
        add("m7-young", type = ItemType.PDF, localUri = "items/m7-young/doc.pdf")
        val now = System.currentTimeMillis()
        dao.trash(listOf("m7-old"), now - 31 * day)
        dao.trash(listOf("m7-young"), now - 10 * day)
        assertEquals(1, items.purgeExpired(now))
        assertEquals(listOf("m7-young"), dao.trashedIds())
        assertFalse(oldFile.exists())
        assertTrue(youngFile.exists())
        items.emptyTrash()
        assertFalse(youngFile.exists())
        youngFile.parentFile!!.deleteRecursively(); Unit
    }

    @Test fun emptyTrash_deletesOnlyTrashedItems_andTagsNothingUsesAnyMore() = runBlocking {
        add("a"); add("b")
        items.addTags(listOf("b"), listOf("temp"))
        items.moveToTrash(listOf("b"))
        assertEquals(1, items.emptyTrash())
        assertEquals(setOf("a"), liveIds())
        assertEquals(0, items.trashCount.first())
        assertTrue(library.observeTagNames().first().isEmpty())
    }

    @Test fun trashingTwiceKeepsTheFirstDate_andRestoringALiveItemChangesNothing() = runBlocking {
        add("a")
        dao.trash(listOf("a"), 1_000)
        dao.trash(listOf("a"), 9_000)
        assertEquals(1_000L, dao.observeTrash().first().single().deletedAt)
        add("b")
        val before = dao.getById("b")
        items.restore(listOf("b"))
        assertEquals(before, dao.getById("b"))
    }

    // ---------- Reading status ----------

    @Test fun readStatus_defaultsToUnread_andChangesWithoutTouchingTheEditDate() = runBlocking {
        add("a", createdAt = 5_000)
        assertEquals(ReadStatus.UNREAD, dao.getById("a")!!.readStatus)
        val updated = dao.getById("a")!!.updatedAt
        items.setReadStatus(listOf("a"), ReadStatus.READING)
        assertEquals(ReadStatus.READING, dao.getById("a")!!.readStatus)
        assertEquals(updated, dao.getById("a")!!.updatedAt)
    }

    @Test fun upNext_readingFirst_thenQueueOrder_andDoneLeavesTheList() = runBlocking {
        add("a"); add("b"); add("c"); add("d"); add("arch", archived = true)
        items.setQueued(listOf("a"), true)
        Thread.sleep(5)
        items.setQueued(listOf("b"), true)
        Thread.sleep(5)
        items.setReadStatus(listOf("c"), ReadStatus.READING)
        items.setQueued(listOf("arch"), true)
        assertEquals(listOf("c", "a", "b"), dao.observeUpNext(10).first().map { it.id })
        assertEquals(3, dao.observeUpNextCount().first())

        items.setReadStatus(listOf("a"), ReadStatus.DONE) // finished: off the list, queue mark cleared
        assertEquals(listOf("c", "b"), dao.observeUpNext(10).first().map { it.id })
        assertNull(dao.getById("a")!!.queuedAt)
        items.setQueued(listOf("b"), false)
        assertEquals(listOf("c"), dao.observeUpNext(10).first().map { it.id })
        items.moveToTrash(listOf("c"))
        assertTrue(dao.observeUpNext(10).first().isEmpty())
    }

    @Test fun upNext_showsInRevisit() = runBlocking {
        add("a", title = "Read this"); add("b")
        items.setQueued(listOf("a"), true)
        val data = revisit.observe().first()
        assertEquals(listOf("a"), data.upNext.map { it.item.id })
        assertEquals(1, data.upNextCount)
        assertEquals(ReadStatus.UNREAD, data.upNext.single().item.readStatus)
    }

    @Test fun readStatusSurvivesTrashAndRestore() = runBlocking {
        add("a")
        items.setReadStatus(listOf("a"), ReadStatus.READING)
        items.setQueued(listOf("a"), true)
        items.moveToTrash(listOf("a"))
        items.restore(listOf("a"))
        val e = dao.getById("a")!!
        assertEquals(ReadStatus.READING, e.readStatus)
        assertNotNull(e.queuedAt)
    }

    // ---------- Migration 5 -> 6 ----------

    @Test fun migration5to6_keepsRows_andAddsDefaults() {
        val name = "m7-migration-${System.nanoTime()}.db"
        val schema = JSONObject(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("com.linkspace.app.data.local.LinkSpaceDatabase/5.json").bufferedReader().use { it.readText() },
        ).getJSONObject("database")
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val e = entities.getJSONObject(i)
                        db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                        val indices = e.optJSONArray("indices")
                        for (j in 0 until (indices?.length() ?: 0)) {
                            db.execSQL(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                        }
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                    db.execSQL("INSERT INTO saved_items (id, type, title, isFavorite, isArchived, isInbox, createdAt, updatedAt) VALUES ('old', 'LINK', 'Old item', 1, 0, 1, 1000, 2000)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        FrameworkSQLiteOpenHelperFactory().create(config).also { it.writableDatabase; it.close() }

        val migrated = Room.databaseBuilder(context, LinkSpaceDatabase::class.java, name)
            .addMigrations(Migrations.MIGRATION_5_6).allowMainThreadQueries().build()
        try {
            val old = runBlocking { migrated.savedItemDao().getById("old") }!!
            assertEquals("Old item", old.title)
            assertTrue(old.isFavorite)
            assertEquals(ReadStatus.UNREAD, old.readStatus)
            assertNull(old.queuedAt)
            assertNull(old.deletedAt)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
