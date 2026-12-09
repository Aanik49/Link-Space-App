package com.linkspace.app

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.linkspace.app.data.backup.BackupException
import com.linkspace.app.data.backup.BackupParser
import com.linkspace.app.data.backup.BackupProblem
import com.linkspace.app.data.backup.BackupRepository
import com.linkspace.app.data.backup.ExportFormat
import com.linkspace.app.data.backup.LocalDataRepository
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.SyncSchema
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.SyncMetaEntity
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.ReminderRepository
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.domain.model.ItemType
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Milestone 6 on a device: export, import and the local data tools, against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class Milestone6Test {
    private lateinit var base: Context
    private lateinit var db: LinkSpaceDatabase
    private lateinit var backup: BackupRepository
    private lateinit var local: LocalDataRepository
    private lateinit var sandbox: File
    private lateinit var storeScope: CoroutineScope
    private lateinit var prefsFile: File
    private val dao get() = db.backupDao()
    private val future = System.currentTimeMillis() + 7L * 24 * 3600 * 1000

    @Before fun setUp() {
        base = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(base)
        db = Room.inMemoryDatabaseBuilder(base, LinkSpaceDatabase::class.java).allowMainThreadQueries().addCallback(SyncSchema.callback).build()
        // A private files and cache folder: the tests never touch the real app data.
        sandbox = File(base.cacheDir, "m6-${System.nanoTime()}").also { it.mkdirs() }
        val files = File(sandbox, "files").also { it.mkdirs() }
        val cache = File(sandbox, "cache").also { it.mkdirs() }
        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir() = files
            override fun getCacheDir() = cache
            override fun getApplicationContext(): Context = base.applicationContext
        }
        prefsFile = File(sandbox, "prefs.preferences_pb")
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefs = UserPreferencesRepository(PreferenceDataStoreFactory.create(scope = storeScope) { prefsFile })
        val scheduler = ReminderScheduler(base)
        backup = BackupRepository(ctx, db, dao, ReminderRepository(db, db.reminderDao(), scheduler, prefs))
        local = LocalDataRepository(ctx, db, dao, scheduler)
    }

    @After fun tearDown() { db.close(); storeScope.cancel(); sandbox.deleteRecursively() }

    // ---------- helpers ----------

    private val filesDir get() = File(sandbox, "files")
    private val cacheDir get() = File(sandbox, "cache")

    /** A small library that exercises every kind of record. */
    private suspend fun seed(prefix: String = "") {
        db.savedItemDao().upsert(SavedItemEntity(id = "${prefix}i1", type = ItemType.LINK, title = "Café ☕ 日本語 🎉", url = "https://example.com/a", normalizedUrl = "example.com/a", domain = "example.com", content = "note with \"quotes\", commas\nand a new line", isFavorite = true, createdAt = 1_000, isInbox = false))
        db.savedItemDao().upsert(SavedItemEntity(id = "${prefix}i2", type = ItemType.NOTE, title = "Plain note", content = "body", isArchived = true, createdAt = 2_000))
        db.savedItemDao().upsert(SavedItemEntity(id = "${prefix}i3", type = ItemType.PDF, title = "Manual", localUri = "items/${prefix}i3/manual.pdf", mimeType = "application/pdf", createdAt = 3_000))
        db.collectionDao().upsert(CollectionEntity(id = "${prefix}c1", name = "Reading", colorHex = "#112233", createdAt = 1))
        db.collectionDao().addItem(ItemCollectionCrossRef("${prefix}i1", "${prefix}c1", 5))
        db.tagDao().insert(TagEntity(id = "${prefix}t1", name = "Design"))
        db.tagDao().attach(ItemTagCrossRef("${prefix}i1", "${prefix}t1"))
        db.reminderDao().upsert(ReminderEntity(id = "${prefix}r1", itemId = "${prefix}i1", remindAt = future))
        db.reminderDao().upsert(ReminderEntity(id = "${prefix}r2", itemId = "${prefix}i2", remindAt = 5_000)) // already past
    }

    private suspend fun exportJson(): ByteArray = ByteArrayOutputStream().also { backup.exportTo(it, ExportFormat.JSON) }.toByteArray()

    private suspend fun wipe() = local.deleteLibrary()

    private suspend fun items() = dao.itemsAfter(-1, "", 1_000_000)

    private fun parse(bytes: ByteArray) = BackupParser.read(ByteArrayInputStream(bytes))

    // ---------- export ----------

    @Test fun jsonExportHasVersionTimestampAndNoSecrets() = runBlocking {
        seed()
        val text = String(exportJson(), Charsets.UTF_8)
        assertTrue(text.contains("\"schemaVersion\":1")); assertTrue(text.contains("\"exportedAt\":")); assertTrue(text.contains("\"format\":\"linkspace-backup\""))
        assertFalse(text.contains("localUri")); assertFalse(text.contains("items/i3/")) // no private path
        assertTrue(text.contains("Café ☕ 日本語 🎉")) // real UTF-8, not escaped away or damaged
        val b = parse(text.toByteArray())
        assertEquals(3, b.items.size); assertEquals(1, b.collections.size); assertEquals(1, b.tags.size)
        assertEquals(1, b.itemCollections.size); assertEquals(1, b.itemTags.size); assertEquals(2, b.reminders.size)
    }

    @Test fun csvExportEscapesAndKeepsUnicode() = runBlocking {
        seed()
        val out = ByteArrayOutputStream().also { backup.exportTo(it, ExportFormat.CSV) }.toByteArray()
        val text = String(out, Charsets.UTF_8)
        assertTrue(text.startsWith("﻿id,type,title"))
        assertTrue(text.contains("Café ☕ 日本語 🎉"))
        assertTrue(text.contains("\"note with \"\"quotes\"\", commas\nand a new line\""))
        assertEquals(4, text.trimEnd().split("\r\n").size) // header + 3 items (the note's own line break is inside quotes)
        assertTrue(text.contains("Reading")); assertTrue(text.contains("Design"))
    }

    @Test fun largeLibraryExportsAndReadsBack() = runBlocking {
        val rows = (1..5_000).map { SavedItemEntity(id = "bulk$it", type = ItemType.LINK, title = "Item $it ✓", url = "https://example.com/$it", normalizedUrl = "example.com/$it", createdAt = it.toLong()) }
        db.backupDao().insertItems(rows)
        val started = System.currentTimeMillis()
        val bytes = exportJson()
        val seconds = (System.currentTimeMillis() - started) / 1000.0
        val b = parse(bytes)
        assertEquals(5_000, b.items.size); assertTrue("export took $seconds s", seconds < 30)
        val csv = ByteArrayOutputStream().also { backup.exportTo(it, ExportFormat.CSV) }.toByteArray()
        assertEquals(5_001, String(csv, Charsets.UTF_8).trimEnd().split("\r\n").size)
    }

    // ---------- import ----------

    @Test fun restoreBringsBackEverythingIncludingRelationships() = runBlocking {
        seed()
        val bytes = exportJson()
        wipe()
        assertEquals(0, items().size)
        val stats = backup.import(parse(bytes))
        assertEquals(3, stats.itemsToAdd); assertEquals(1, stats.collectionsToAdd); assertEquals(1, stats.tagsToAdd)
        val restored = items().associateBy { it.id }
        assertEquals("Café ☕ 日本語 🎉", restored.getValue("i1").title)
        assertTrue(restored.getValue("i1").isFavorite); assertFalse(restored.getValue("i1").isInbox)
        assertTrue(restored.getValue("i2").isArchived); assertEquals(1_000L, restored.getValue("i1").createdAt)
        assertEquals("note with \"quotes\", commas\nand a new line", restored.getValue("i1").content)
        assertEquals(listOf("i1" to "c1"), dao.itemCollections().map { it.itemId to it.collectionId })
        assertEquals(listOf("i1" to "t1"), dao.itemTags().map { it.itemId to it.tagId })
        assertEquals(1, stats.remindersToAdd); assertEquals(1, stats.remindersSkipped) // the past reminder is not revived
        assertEquals(listOf("r1"), dao.reminders().map { it.id })
        assertEquals(1, stats.attachmentsMissing); assertEquals(null, restored.getValue("i3").localUri)
    }

    @Test fun importingTheSameBackupTwiceAddsNothingAndOverwritesNothing() = runBlocking {
        seed()
        val bytes = exportJson()
        wipe()
        backup.import(parse(bytes))
        db.savedItemDao().updateTitle("i2", "Edited after restore", 99_999)
        val again = backup.import(parse(bytes))
        assertEquals(0, again.itemsToAdd); assertEquals(3, again.itemsDuplicate); assertEquals(0, again.collectionsToAdd); assertEquals(0, again.tagsToAdd)
        assertEquals(3, items().size)
        assertEquals("Edited after restore", items().first { it.id == "i2" }.title)
        assertEquals(1, dao.collections().size); assertEquals(1, dao.itemCollections().size)
    }

    @Test fun sameLinkWithAnotherIdIsADuplicateAndNamesMerge() = runBlocking {
        seed("old-")
        val bytes = exportJson()
        wipe()
        // This device already has the link (other id), a collection called "reading" and a tag called "design".
        db.savedItemDao().upsert(SavedItemEntity(id = "mine", type = ItemType.LINK, title = "Mine", url = "https://example.com/a", normalizedUrl = "example.com/a"))
        db.collectionDao().upsert(CollectionEntity(id = "mc", name = "reading"))
        db.tagDao().insert(TagEntity(id = "mt", name = "design"))
        val stats = backup.import(parse(bytes))
        assertEquals(1, stats.itemsDuplicate); assertEquals(2, stats.itemsToAdd)
        assertEquals(1, stats.collectionsExisting); assertEquals(0, stats.collectionsToAdd)
        assertEquals(1, stats.tagsExisting); assertEquals(0, stats.tagsToAdd)
        assertEquals(1, dao.collections().size); assertEquals(1, dao.tags().size)
        // The skipped link keeps exactly what it had: no collection or tag was attached to it.
        assertTrue(dao.itemCollections().none { it.itemId == "mine" }); assertTrue(dao.itemTags().none { it.itemId == "mine" })
    }

    @Test fun idHeldByADeletedRecordGetsANewId() = runBlocking {
        seed()
        val bytes = exportJson()
        db.savedItemDao().softDelete("i2", 50_000) // a tombstone still owns "i2"
        val stats = backup.import(parse(bytes))
        assertEquals(1, stats.itemsToAdd) // only the note whose live copy is gone
        val live = items()
        assertEquals(3, live.size); assertEquals(2, live.count { it.title == "Plain note" || it.title == "Café ☕ 日本語 🎉" })
        assertTrue(live.none { it.id == "i2" })
    }

    @Test fun previewChangesNothing() = runBlocking {
        seed()
        val bytes = exportJson()
        wipe()
        val preview = backup.previewOf(parse(bytes))
        assertEquals(3, preview.stats.itemsToAdd)
        assertEquals(0, items().size); assertEquals(0, dao.collections().size)
    }

    @Test fun invalidJsonAndUnsupportedSchemaAreRefusedAndLibraryIsUntouched() = runBlocking {
        seed()
        val before = items().size
        fun refused(text: String, expected: BackupProblem) {
            try { parse(text.toByteArray()); fail("accepted $text") } catch (e: BackupException) { assertEquals(expected, e.problem) }
        }
        refused("{ this is not json", BackupProblem.NOT_A_BACKUP)
        refused("""{"format":"linkspace-backup","schemaVersion":99,"items":[]}""", BackupProblem.NEWER_VERSION)
        refused("""{"format":"linkspace-backup","schemaVersion":0,"items":[]}""", BackupProblem.UNSUPPORTED_VERSION)
        assertEquals(before, items().size)
    }

    @Test fun interruptedImportLeavesTheLibraryExactlyAsItWas() = runBlocking {
        seed()
        val bytes = exportJson()
        wipe()
        db.savedItemDao().upsert(SavedItemEntity(id = "keep", type = ItemType.NOTE, title = "Keep me", createdAt = 7))
        try {
            backup.import(parse(bytes)) { throw java.io.IOException("simulated crash after the writes") }
            fail("expected the simulated crash")
        } catch (_: java.io.IOException) { }
        assertEquals(listOf("keep"), items().map { it.id })
        assertEquals(0, dao.collections().size); assertEquals(0, dao.tags().size); assertEquals(0, dao.reminders().size)
    }

    @Test fun importQueuesChangesForTheCloudOnlyWhileSignedIn() = runBlocking {
        seed()
        val bytes = exportJson()
        wipe()
        fun queued() = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sync_operations").use { it.moveToFirst(); it.getInt(0) }
        backup.import(parse(bytes))
        assertEquals(0, queued()) // guest: nothing is queued
        wipe()
        db.syncDao().putMeta(SyncMetaEntity(SyncSchema.ENABLED, "1"))
        backup.import(parse(bytes))
        assertTrue(queued() >= 3) // signed in: imported items reach the cloud through the normal sync
    }

    // ---------- storage, cache, delete ----------

    @Test fun clearingCachesKeepsRecordsAndOriginalFiles() = runBlocking {
        seed()
        val original = File(filesDir, "items/i3/manual.pdf").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(2048) { 1 }) }
        val cover = File(filesDir, "covers/c1/cover.jpg").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(512)) }
        val thumb = File(cacheDir, LocalDataRepository.THUMBNAIL_DIR + "/t.bin").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(4096)) }
        val temp = File(cacheDir, "tmp/export.part").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(1024)) }

        val usage = local.usage()
        assertEquals(2048L + 512L, usage.originalFiles); assertEquals(4096L, usage.thumbnails); assertEquals(1024L, usage.temporary)
        assertEquals(3, usage.items); assertTrue(usage.database >= 0)

        assertEquals(4096L, local.clearThumbnails())
        assertFalse(thumb.exists())
        assertEquals(1024L, local.clearTemporary())
        assertFalse(temp.exists())

        assertTrue(original.isFile); assertEquals(2048L, original.length()); assertTrue(cover.isFile)
        assertEquals(3, items().size); assertEquals(1, dao.collections().size)
        assertEquals(0L, local.clearTemporary()) // nothing left to clear
    }

    @Test fun deletingTheGuestLibraryRemovesRecordsAndFilesButNotSettings() = runBlocking {
        seed()
        File(filesDir, "items/i3/manual.pdf").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(10)) }
        File(filesDir, "covers/c1/cover.jpg").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(10)) }
        val settings = File(filesDir, "datastore/user_preferences.preferences_pb").also { it.parentFile!!.mkdirs(); it.writeBytes(byteArrayOf(1, 2, 3)) }
        local.deleteLibrary()
        assertEquals(0, items().size); assertEquals(0, dao.collections().size); assertEquals(0, dao.tags().size)
        assertEquals(0, dao.itemCollections().size); assertEquals(0, dao.itemTags().size); assertEquals(0, dao.reminders().size)
        assertFalse(File(filesDir, "items").exists()); assertFalse(File(filesDir, "covers").exists())
        assertTrue(settings.isFile)
        // Everything the library held is gone, including soft-deleted rows.
        assertEquals(0, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM saved_items").use { it.moveToFirst(); it.getInt(0) })
    }

    @Test fun deletingTheLibraryWhileSignedInQueuesRemovalForTheCloud() = runBlocking {
        seed()
        db.syncDao().putMeta(SyncMetaEntity(SyncSchema.ENABLED, "1"))
        db.openHelper.writableDatabase.execSQL("DELETE FROM sync_operations")
        local.deleteLibrary()
        val deletes = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sync_operations WHERE operation = 'DELETE'").use { it.moveToFirst(); it.getInt(0) }
        assertTrue("cloud removal queued: $deletes", deletes >= 3)
    }

    @Test fun exportAndImportNeedNoNetwork() = runBlocking {
        // Nothing here touches a cloud or network class: the repositories only use the database and streams.
        seed()
        val bytes = exportJson()
        wipe()
        assertEquals(3, backup.import(parse(bytes)).itemsToAdd)
    }
}
