package com.linkspace.app

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.notify.Notifier
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.ReminderOutcome
import com.linkspace.app.data.repository.ReminderProcessor
import com.linkspace.app.data.repository.ReminderRepository
import com.linkspace.app.data.repository.RevisitRepository
import com.linkspace.app.data.repository.SearchRepository
import com.linkspace.app.data.repository.TagResolver
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.SearchFilters
import com.linkspace.app.domain.library.SearchRequest
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.ItemType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Milestone 4 on a device with an in-memory Room database, a throw-away DataStore file and WorkManager's test driver. */
@RunWith(AndroidJUnit4::class)
class Milestone4Test {
    private lateinit var context: Context
    private lateinit var db: LinkSpaceDatabase
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var items: ItemRepository
    private lateinit var collections: CollectionRepository
    private lateinit var library: LibraryRepository
    private lateinit var search: SearchRepository
    private lateinit var reminders: ReminderRepository
    private lateinit var scheduler: ReminderScheduler
    private lateinit var revisit: RevisitRepository
    private lateinit var prefsFile: File
    private lateinit var storeScope: CoroutineScope
    private val dao get() = db.savedItemDao()

    private class FakeNotifier(var allowed: Boolean = true) : Notifier {
        val posted = mutableListOf<String>()
        override fun canPost() = allowed
        override fun postReminder(reminderId: String, itemId: String, itemTitle: String) { posted += itemId }
        override fun postDailyNudge(forgotten: Int, onThisDay: Int, dueReminders: Int) = Unit
        override fun postWeeklyRecap(saved: Int, opened: Int) = Unit
    }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, LinkSpaceDatabase::class.java).allowMainThreadQueries().build()
        prefsFile = File(context.cacheDir, "m4-${System.nanoTime()}.preferences_pb")
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        prefs = UserPreferencesRepository(PreferenceDataStoreFactory.create(scope = storeScope) { prefsFile })
        val importer = FileImporter(context)
        val tags = TagResolver(db.tagDao())
        scheduler = ReminderScheduler(context)
        items = ItemRepository(db, dao, db.collectionDao(), db.tagDao(), tags, importer, db.reminderDao(), scheduler)
        collections = CollectionRepository(db, db.collectionDao(), importer)
        library = LibraryRepository(dao, db.collectionDao(), db.tagDao(), db.reminderDao())
        search = SearchRepository(dao, library)
        reminders = ReminderRepository(db, db.reminderDao(), scheduler, prefs)
        revisit = RevisitRepository(dao, db.collectionDao(), library, reminders, prefs)
    }

    @After fun tearDown() { db.close(); storeScope.cancel(); prefsFile.delete() }

    private suspend fun add(
        id: String, title: String = id, type: ItemType = ItemType.LINK, url: String? = null, domain: String? = null,
        note: String? = null, createdAt: Long = System.currentTimeMillis(), opened: Long? = null,
        favorite: Boolean = false, archived: Boolean = false,
    ) = dao.upsert(
        SavedItemEntity(id = id, type = type, title = title, url = url, domain = domain, content = note, createdAt = createdAt,
            lastOpenedAt = opened, isFavorite = favorite, isArchived = archived),
    )

    private suspend fun ids(query: String = "", filters: SearchFilters = SearchFilters(), sort: SortOrder = SortOrder.RECENTLY_SAVED) =
        search.observe(SearchRequest(query, filters, sort)).first().map { it.item.id }

    @Test fun search_titleUrlDomainNote() = runBlocking {
        add("t", title = "Kotlin coroutines guide")
        add("u", url = "https://example.org/deep-dive")
        add("d", domain = "androidweekly.net")
        add("n", type = ItemType.NOTE, note = "remember the sourdough ratio")
        assertEquals(listOf("t"), ids("coroutines"))
        assertEquals(listOf("u"), ids("deep-dive"))
        assertEquals(listOf("d"), ids("androidweekly"))
        assertEquals(listOf("n"), ids("sourdough"))
        assertTrue(ids("nothing-matches-this").isEmpty())
    }

    @Test fun search_tagAndCollectionNames() = runBlocking {
        add("a", title = "Alpha"); add("b", title = "Beta")
        items.addTags(listOf("a"), listOf("Recipes"))
        val c = (collections.create(CollectionDraft(name = "Weekend reading")) as CollectionResult.Saved).id
        items.addToCollections(listOf("b"), listOf(c))
        assertEquals(listOf("a"), ids("recipes"))
        assertEquals(listOf("b"), ids("weekend"))
    }

    @Test fun search_allTermsMustMatch_andWildcardsAreLiteral() = runBlocking {
        add("a", title = "red apple"); add("b", title = "red car"); add("c", title = "100% juice")
        assertEquals(listOf("a"), ids("red apple"))
        assertEquals(listOf("c"), ids("100%"))
        assertTrue(ids("_").isEmpty())
    }

    @Test fun search_combinedFilters() = runBlocking {
        add("v1", type = ItemType.YOUTUBE, favorite = true, domain = "youtube.com")
        add("v2", type = ItemType.YOUTUBE, domain = "youtube.com")
        add("l1", type = ItemType.LINK, favorite = true, domain = "example.org")
        add("old", type = ItemType.YOUTUBE, favorite = true, createdAt = System.currentTimeMillis() - 40L * 86_400_000)
        items.addTags(listOf("v1", "v2"), listOf("music"))
        val f = SearchFilters(types = setOf(ContentFilter.VIDEOS), favoritesOnly = true, tags = setOf("music"), domain = "youtube.com")
        assertEquals(listOf("v1"), ids(filters = f))
        assertEquals(1, search.observeCount(SearchRequest(filters = f)).first())
    }

    @Test fun search_archivedHiddenByDefault() = runBlocking {
        add("live"); add("gone", archived = true)
        assertEquals(listOf("live"), ids())
        assertEquals(listOf("gone"), ids(filters = SearchFilters(archive = com.linkspace.app.domain.library.ArchiveFilter.ONLY)))
        assertEquals(2, ids(filters = SearchFilters(archive = com.linkspace.app.domain.library.ArchiveFilter.INCLUDE)).size)
    }

    @Test fun search_sortOrders() = runBlocking {
        val now = System.currentTimeMillis()
        add("b", title = "banana", createdAt = now - 3000, opened = now - 10)
        add("a", title = "Apple", createdAt = now - 2000, opened = now - 500)
        add("c", title = "cherry", createdAt = now - 1000)
        assertEquals(listOf("c", "a", "b"), ids(sort = SortOrder.RECENTLY_SAVED))
        assertEquals(listOf("b", "a", "c"), ids(sort = SortOrder.OLDEST))
        assertEquals(listOf("a", "b", "c"), ids(sort = SortOrder.ALPHABETICAL))
        assertEquals(listOf("b", "a", "c"), ids(sort = SortOrder.RECENTLY_OPENED))
    }

    @Test fun search_windowLimitsResults() = runBlocking {
        repeat(5) { add("i$it", title = "item $it") }
        assertEquals(2, search.observe(SearchRequest(limit = 2)).first().size)
    }

    @Test fun markOpened_setsOnce_thenDebouncesRepeats() = runBlocking {
        add("x")
        items.markOpened("x")
        val first = dao.getById("x")!!.lastOpenedAt
        assertNotNull(first)
        items.markOpened("x")
        assertEquals(first, dao.getById("x")!!.lastOpenedAt)
        dao.upsert(dao.getById("x")!!.copy(lastOpenedAt = System.currentTimeMillis() - 5 * 60_000))
        items.markOpened("x")
        assertTrue(dao.getById("x")!!.lastOpenedAt!! > System.currentTimeMillis() - 60_000)
    }

    private fun localNoon(date: LocalDate) = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun revisit_onThisDay_forgotten_recent_andRecap() = runBlocking {
        val today = LocalDate.of(2026, 12, 9)
        val now = localNoon(today)
        val day = 86_400_000L
        add("otd2", createdAt = localNoon(today.minusYears(2)), opened = now - 1 * day)
        add("otd1", createdAt = localNoon(today.minusYears(1)), opened = now - 1 * day)
        add("thisYear", createdAt = localNoon(today.minusDays(0)), opened = now - 1 * day)
        add("otherDay", createdAt = localNoon(today.minusYears(1).minusDays(3)), opened = now - 1 * day)
        add("forgotten", createdAt = now - 60 * day)
        add("neverOpenedNew", createdAt = now - 2 * day)
        add("opened", createdAt = now - 10 * day, opened = now - 2 * day)
        add("archivedOld", createdAt = now - 90 * day, archived = true)
        val data = revisit.observe(now = { now }).first()

        assertEquals(setOf("otd1", "otd2"), data.onThisDay.map { it.item.id }.toSet())
        assertEquals(30, data.forgottenDays)
        assertTrue(data.forgotten.map { it.item.id }.contains("forgotten"))
        assertTrue("recent items are not forgotten", data.forgotten.none { it.item.id == "neverOpenedNew" || it.item.id == "opened" })
        assertTrue("archived items are not resurfaced", data.forgotten.none { it.item.id == "archivedOld" })
        assertEquals(5, data.recentlyOpened.size)
        assertTrue(data.recentlyOpened.any { it.item.id == "opened" })
        assertEquals(2, data.recap.saved)
        assertEquals(5, data.recap.opened)
    }

    @Test fun revisit_forgottenPeriodIsConfigurable() = runBlocking {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        add("mid", createdAt = now - 20 * day)
        assertTrue(revisit.observe().first().forgotten.none { it.item.id == "mid" })
        prefs.setForgottenDays(14)
        val data = revisit.observe().first()
        assertEquals(14, data.forgottenDays)
        assertEquals(listOf("mid"), data.forgotten.map { it.item.id })
        assertEquals(1, data.forgottenCount)
    }

    @Test fun reminder_setReplacesEarlier_cancelAndDone_scheduleWork() = runBlocking {
        add("r")
        val now = System.currentTimeMillis()
        assertTrue(!reminders.set("r", now - 1000))
        assertTrue(reminders.set("r", now + 3_600_000))
        assertTrue(reminders.set("r", now + 7_200_000))
        val pending = reminders.observePending().first()
        assertEquals(1, pending.size)
        assertEquals(now + 7_200_000, pending.single().remindAt)

        val wm = WorkManager.getInstance(context)
        val workName = "reminder-${pending.single().reminderId}"
        assertEquals(WorkInfo.State.ENQUEUED, wm.getWorkInfosForUniqueWork(workName).get().single().state)

        reminders.cancel(pending.single().reminderId)
        assertTrue(reminders.observePending().first().isEmpty())
        assertEquals(WorkInfo.State.CANCELLED, wm.getWorkInfosForUniqueWork(workName).get().single().state)

        assertTrue(reminders.set("r", now + 3_600_000))
        reminders.markDone(reminders.observePending().first().single().reminderId)
        assertTrue(reminders.observePending().first().isEmpty())
    }

    @Test fun deletingItem_cancelsItsReminderWork() = runBlocking {
        add("del")
        reminders.set("del", System.currentTimeMillis() + 3_600_000)
        val id = reminders.observePending().first().single().reminderId
        items.delete(listOf("del"))
        val state = WorkManager.getInstance(context).getWorkInfosForUniqueWork("reminder-$id").get().single().state
        assertEquals(WorkInfo.State.CANCELLED, state)
    }

    @Test fun rescheduleAll_afterRestart_requeuesPendingOnly() = runBlocking {
        add("p"); add("q")
        val now = System.currentTimeMillis()
        reminders.set("p", now + 3_600_000)
        reminders.set("q", now + 3_600_000)
        val q = reminders.observePending().first().first { it.item.id == "q" }
        reminders.markDone(q.reminderId)
        WorkManager.getInstance(context).cancelAllWork().result.get()
        reminders.rescheduleAll()
        val p = reminders.observePending().first().single()
        assertEquals(WorkInfo.State.ENQUEUED, WorkManager.getInstance(context).getWorkInfosForUniqueWork("reminder-${p.reminderId}").get().single().state)
        assertTrue(WorkManager.getInstance(context).getWorkInfosForUniqueWork("reminder-${q.reminderId}").get().all { it.state != WorkInfo.State.ENQUEUED })
    }

    private fun processor(n: Notifier) = ReminderProcessor(db.reminderDao(), dao, prefs, n, scheduler)

    @Test fun processor_postsOnce_andSkipsAfterwards() = runBlocking {
        add("n", title = "Notify me")
        reminders.set("n", System.currentTimeMillis() + 1000)
        val id = reminders.observePending().first().single().reminderId
        val fake = FakeNotifier()
        assertEquals(ReminderOutcome.Posted, processor(fake).process(id, now = System.currentTimeMillis() + 5000, zone = ZoneOffset.UTC))
        assertEquals(listOf("n"), fake.posted)
        assertEquals(ReminderOutcome.Skipped, processor(fake).process(id, now = System.currentTimeMillis() + 6000, zone = ZoneOffset.UTC))
        assertEquals(1, fake.posted.size)
    }

    @Test fun processor_noNotificationWhenDisabledOrPermissionMissing() = runBlocking {
        add("n")
        reminders.set("n", System.currentTimeMillis() + 1000)
        val id = reminders.observePending().first().single().reminderId
        val denied = FakeNotifier(allowed = false)
        assertEquals(ReminderOutcome.Skipped, processor(denied).process(id, zone = ZoneOffset.UTC))
        prefs.setNotificationsEnabled(false)
        val ok = FakeNotifier()
        assertEquals(ReminderOutcome.Skipped, processor(ok).process(id, zone = ZoneOffset.UTC))
        assertTrue(ok.posted.isEmpty() && denied.posted.isEmpty())
    }

    @Test fun processor_defersInsideQuietHours() = runBlocking {
        add("n")
        reminders.set("n", System.currentTimeMillis() + 1000)
        val id = reminders.observePending().first().single().reminderId
        prefs.setQuietHours(true, 22 * 60, 7 * 60)
        val night = LocalDate.of(2026, 12, 9).atTime(23, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val fake = FakeNotifier()
        val outcome = processor(fake).process(id, now = night, zone = ZoneOffset.UTC)
        assertTrue(outcome is ReminderOutcome.Deferred)
        assertEquals(LocalDate.of(2026, 12, 10).atTime(7, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), (outcome as ReminderOutcome.Deferred).until)
        assertTrue(fake.posted.isEmpty())
        assertNull(db.reminderDao().getById(id)!!.notifiedAt)
    }

    @Test fun preferences_persistAcrossRestart() = runBlocking {
        prefs.setForgottenDays(60); prefs.setDailyNudge(true); prefs.setReminderMinute(18 * 60 + 30)
        storeScope.cancel() // one DataStore per file: close the first before "restarting"
        val reopenScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reopened = UserPreferencesRepository(PreferenceDataStoreFactory.create(scope = reopenScope) { prefsFile }).preferences.first()
        reopenScope.cancel()
        assertEquals(60, reopened.forgottenDays)
        assertTrue(reopened.dailyNudge)
        assertEquals(18 * 60 + 30, reopened.reminderMinute)
    }
}
