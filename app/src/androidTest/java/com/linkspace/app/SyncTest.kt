package com.linkspace.app

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.linkspace.app.data.files.FileImporter
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.SyncSchema
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.data.repository.TagResolver
import com.linkspace.app.data.sync.CloudAuth
import com.linkspace.app.data.sync.CloudException
import com.linkspace.app.data.sync.CloudFiles
import com.linkspace.app.data.sync.CloudStore
import com.linkspace.app.data.sync.DeleteAccountResult
import com.linkspace.app.data.sync.PutResult
import com.linkspace.app.data.sync.RemotePage
import com.linkspace.app.data.sync.SignInResult
import com.linkspace.app.data.sync.SyncEngine
import com.linkspace.app.data.sync.SyncRepository
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.data.work.SyncScheduler
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.NewItem
import com.linkspace.app.domain.model.SaveOptions
import com.linkspace.app.domain.sync.AccountState
import com.linkspace.app.domain.sync.ConflictPolicy
import com.linkspace.app.domain.sync.EntityType
import com.linkspace.app.domain.sync.RemoteDoc
import com.linkspace.app.domain.sync.SyncPhase
import com.linkspace.app.domain.sync.VersionInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/** In-memory cloud with the same conflict rules as the Firestore transaction, so two "devices" can sync through it. */
class FakeCloud : CloudStore, CloudFiles {
    class Stored(val doc: RemoteDoc, val seq: Long)

    val docs = mutableMapOf<Pair<EntityType, String>, Stored>()
    val putLog = mutableListOf<Pair<EntityType, String>>()
    val blobs = mutableMapOf<String, ByteArray>()
    var profile = false
    var offline = false
    var failAfterPuts: Int? = null
    val permanentFailIds = mutableSetOf<String>()
    private var seq = 0L
    private var puts = 0

    fun live(type: EntityType) = docs.filter { it.key.first == type && !it.value.doc.isDeleted }.values.map { it.doc }
    fun doc(type: EntityType, id: String) = docs[type to id]?.doc

    private fun checkOnline() { if (offline) throw CloudException(true, "offline") }

    override suspend fun libraryExists(uid: String): Boolean { checkOnline(); return profile || docs.keys.any { it.first == EntityType.ITEM } }
    override suspend fun counts(uid: String): Map<EntityType, Int> { checkOnline(); return EntityType.entries.associateWith { live(it).size } }
    override suspend fun writeProfile(uid: String) { checkOnline(); profile = true }
    override suspend fun deleteAll(uid: String) { docs.clear(); blobs.clear(); profile = false }

    override suspend fun put(uid: String, type: EntityType, doc: RemoteDoc): PutResult {
        checkOnline()
        if (doc.id in permanentFailIds) throw CloudException(false, "permission denied")
        failAfterPuts?.let { if (puts >= it) throw CloudException(true, "unavailable") }
        val existing = docs[type to doc.id]?.doc
        val result = when (ConflictPolicy.checkWrite(existing?.let { VersionInfo(it.updatedAt, it.isDeleted) }, VersionInfo(doc.updatedAt, doc.isDeleted))) {
            ConflictPolicy.Write.ALLOW -> { docs[type to doc.id] = Stored(doc, ++seq); puts++; putLog += type to doc.id; PutResult.WRITTEN }
            ConflictPolicy.Write.REJECT_REMOTE_NEWER -> PutResult.REJECTED_REMOTE_NEWER
            ConflictPolicy.Write.REJECT_TOMBSTONED -> PutResult.REJECTED_TOMBSTONED
        }
        return result
    }

    override suspend fun page(uid: String, type: EntityType, cursor: Long, limit: Int): RemotePage {
        checkOnline()
        val rows = docs.filter { it.key.first == type && it.value.seq > cursor }.values.sortedBy { it.seq }.take(limit)
        return RemotePage(rows.map { it.doc }, rows.lastOrNull()?.seq ?: cursor)
    }

    override suspend fun upload(uid: String, itemId: String, fileName: String, mimeType: String, file: File): String {
        checkOnline()
        val path = "users/$uid/items/$itemId/attachment.${file.extension}"
        blobs[path] = file.readBytes()
        return path
    }

    override suspend fun download(path: String, dest: File) {
        checkOnline()
        dest.writeBytes(blobs[path] ?: throw CloudException(false, "missing"))
    }

    override suspend fun deleteItemFiles(uid: String, itemId: String) { blobs.keys.removeAll { it.contains("/items/$itemId/") } }
}

class FakeAuth(uid: String? = "u1") : CloudAuth {
    private val s = MutableStateFlow<AccountState>(if (uid == null) AccountState.Guest else AccountState.SignedIn(uid, "Test", "t@example.org", null))
    override val state: StateFlow<AccountState> = s
    override suspend fun signIn(activity: android.app.Activity) = SignInResult.Success
    override suspend fun signOut() { s.value = AccountState.Guest }
    override suspend fun deleteAccount() = DeleteAccountResult.Done
}

@RunWith(AndroidJUnit4::class)
class SyncTest {
    private lateinit var base: Context
    private lateinit var cloud: FakeCloud
    private val devices = mutableListOf<Device>()
    private val uid = "u1"

    inner class Device(name: String) {
        val dir = File(base.cacheDir, "dev-$name-${System.nanoTime()}").also { it.mkdirs() }
        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir(): File = dir
            override fun getApplicationContext(): Context = this
        }
        val db = Room.inMemoryDatabaseBuilder(ctx, LinkSpaceDatabase::class.java).allowMainThreadQueries().addCallback(SyncSchema.callback).build()
        val dao = db.syncDao()
        private val reminderScheduler = ReminderScheduler(ctx)
        val engine = SyncEngine(ctx, db, dao, cloud, cloud, reminderScheduler)
        private val tags = TagResolver(db.tagDao())
        private val importer = FileImporter(ctx)
        val save = SaveRepository(db, db.savedItemDao(), db.collectionDao(), db.tagDao(), tags, importer)
        val items = ItemRepository(db, db.savedItemDao(), db.collectionDao(), db.tagDao(), tags, importer, db.reminderDao(), reminderScheduler)
        val collections = CollectionRepository(db, db.collectionDao(), importer)

        init { devices += this }

        suspend fun addLink(id: String, url: String, title: String = id, tagNames: List<String> = emptyList(), inCollections: Set<String> = emptySet()) {
            save.save(listOf(NewItem(id = id, type = ItemType.LINK, title = title, url = url, normalizedUrl = url, domain = "example.org")), SaveOptions(collectionIds = inCollections, tags = tagNames))
        }
        suspend fun addCollection(name: String) = (collections.create(CollectionDraft(name = name)) as CollectionResult.Saved).id
        suspend fun upload() { engine.setRecording(true); engine.enqueueEverything(); engine.push(uid) }
        suspend fun pending() = dao.pendingCount(SyncEngine.MAX_ATTEMPTS)
        suspend fun title(id: String) = dao.item(id)?.title
    }

    @Before fun setUp() {
        base = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(base)
        cloud = FakeCloud()
        com.linkspace.app.data.sync.CloudConfig.fileSync = true
    }

    @After fun tearDown() {
        com.linkspace.app.data.sync.CloudConfig.fileSync = false; devices.forEach { it.db.close(); it.dir.deleteRecursively() } }

    @Test fun guest_recordsNothingAndNeverTouchesTheCloud() = runBlocking {
        val a = Device("a")
        a.addLink("i1", "https://a.com")
        a.items.updateTitle("i1", "edited")
        assertEquals(0, a.pending())
        assertTrue(cloud.putLog.isEmpty())
        assertEquals("edited", a.title("i1"))
    }

    @Test fun initialUpload_keepsIdsCollectionsTagsAndMemberships() = runBlocking {
        val a = Device("a")
        val c = a.addCollection("Reading")
        a.addLink("i1", "https://a.com", tagNames = listOf("kotlin"), inCollections = setOf(c))
        a.addLink("i2", "https://b.com")
        a.upload()
        assertEquals(2, cloud.live(EntityType.ITEM).size)
        assertEquals(1, cloud.live(EntityType.COLLECTION).size)
        assertEquals(1, cloud.live(EntityType.TAG).size)
        val doc = cloud.doc(EntityType.ITEM, "i1")!!
        assertEquals(listOf(c), doc.fields["collectionIds"])
        assertEquals(a.dao.tagIdsOf("i1"), doc.fields["tagIds"])
        assertEquals(0, a.pending())
        assertTrue(a.engine.verify(uid))
    }

    @Test fun restoreOnSecondDevice_sameIdsAndRelations_andNothingIsSentBack() = runBlocking {
        val a = Device("a")
        val c = a.addCollection("Reading")
        a.addLink("i1", "https://a.com", tagNames = listOf("kotlin"), inCollections = setOf(c))
        a.upload()
        val b = Device("b")
        b.engine.setRecording(true)
        b.engine.pull(uid)
        assertEquals("i1", b.dao.item("i1")?.id)
        assertEquals(listOf(c), b.dao.collectionIdsOf("i1"))
        assertEquals(a.dao.tagIdsOf("i1"), b.dao.tagIdsOf("i1"))
        assertEquals(0, b.pending()) // applying cloud data is not an edit
    }

    @Test fun offlineEdit_waitsInTheQueue_thenSyncs() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val b = Device("b"); b.engine.setRecording(true); b.engine.pull(uid)
        cloud.offline = true
        a.items.updateTitle("i1", "Edited offline")
        assertEquals(1, a.pending())
        val failure = runCatching { a.engine.push(uid) }.exceptionOrNull()
        assertTrue(failure is CloudException && failure.transient)
        assertEquals(1, a.pending())
        assertEquals("Edited offline", a.title("i1")) // local data is never lost
        cloud.offline = false
        a.engine.push(uid)
        assertEquals(0, a.pending())
        b.engine.pull(uid)
        assertEquals("Edited offline", b.title("i1"))
    }

    @Test fun conflict_newerEditWins_olderIsNotWrittenOver() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val b = Device("b"); b.engine.setRecording(true); b.engine.pull(uid)
        a.items.updateTitle("i1", "from A")
        delay(15)
        b.items.updateTitle("i1", "from B")
        b.engine.push(uid)
        a.engine.push(uid) // older: rejected, not written
        assertEquals("from B", cloud.doc(EntityType.ITEM, "i1")!!.fields["title"])
        a.engine.pull(uid)
        assertEquals("from B", a.title("i1"))
    }

    @Test fun deletion_propagates_andAnOldDeviceCannotResurrectIt() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val b = Device("b"); b.engine.setRecording(true); b.engine.pull(uid)
        a.items.delete(listOf("i1"))
        a.engine.push(uid)
        assertTrue(cloud.doc(EntityType.ITEM, "i1")!!.isDeleted)
        // B never saw the deletion and edits the item: its newer edit must not bring the item back.
        delay(15)
        b.items.updateTitle("i1", "late edit")
        b.engine.push(uid)
        assertNull(b.dao.item("i1"))
        assertTrue(cloud.doc(EntityType.ITEM, "i1")!!.isDeleted)
        b.engine.pull(uid)
        assertNull(b.dao.item("i1"))
        val c = Device("c"); c.engine.pull(uid)
        assertNull(c.dao.item("i1"))
    }

    @Test fun deletionPropagatesToAnUpToDateDevice() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val b = Device("b"); b.engine.setRecording(true); b.engine.pull(uid)
        a.items.delete(listOf("i1")); a.engine.push(uid)
        b.engine.pull(uid)
        assertNull(b.dao.item("i1"))
        assertEquals(0, b.pending())
    }

    @Test fun deletedLocallyButNotYetReported_isNotRestoredByAPull() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        cloud.offline = true
        a.items.delete(listOf("i1"))
        cloud.offline = false
        a.engine.pull(uid) // the cloud still has the item; the queued deletion must win
        assertNull(a.dao.item("i1"))
        a.engine.push(uid)
        assertTrue(cloud.doc(EntityType.ITEM, "i1")!!.isDeleted)
    }

    @Test fun mergeWithExistingCloud_dedupesLinksAndCollections_keepsLocalRecords() = runBlocking {
        val b = Device("b")
        val cB = b.addCollection("Reading")
        b.addLink("b1", "https://dup.com", "Dup in cloud", inCollections = setOf(cB))
        b.addLink("b2", "https://only-cloud.com", inCollections = setOf(cB))
        b.upload()

        val a = Device("a") // a guest with its own library
        val cA = a.addCollection("reading")
        a.addLink("a1", "https://dup.com", "Dup local", inCollections = setOf(cA))
        a.addLink("a3", "https://only-local.com")
        val preview = a.engine.inspect(uid)
        assertNotNull(preview)
        assertEquals(2, preview!!.cloudItems)

        a.engine.pull(uid, merge = true)
        a.engine.setRecording(true); a.engine.enqueueEverything(); a.engine.push(uid)

        val urls = a.db.savedItemDao().let { _ -> listOf("a1", "a3", "b2").mapNotNull { a.dao.item(it)?.url } }
        assertEquals(3, urls.size)
        assertNull(a.dao.item("b1")) // the cloud duplicate was not imported
        assertEquals("Dup local", a.title("a1")) // the local record is kept
        assertEquals(1, a.dao.collectionCount())
        assertEquals(listOf(cA), a.dao.collectionIdsOf("a1"))
        assertEquals(listOf(cA), a.dao.collectionIdsOf("b2")) // cloud memberships land in the merged collection
        assertTrue(cloud.doc(EntityType.ITEM, "b1")!!.isDeleted)
        assertTrue(a.engine.verify(uid))

        b.engine.pull(uid) // the other device ends up with one copy of everything
        assertNull(b.dao.item("b1"))
        assertNotNull(b.dao.item("a1"))
        assertNotNull(b.dao.item("a3"))
        assertEquals(1, b.dao.collectionCount())
        assertEquals(listOf(cA), b.dao.collectionIdsOf("b2"))
    }

    @Test fun interruptedUpload_resumesWithoutDuplicates_andKeepsLocalData() = runBlocking {
        val a = Device("a")
        repeat(5) { a.addLink("i$it", "https://site$it.com") }
        cloud.failAfterPuts = 2
        a.engine.setRecording(true); a.engine.enqueueEverything()
        val failure = runCatching { a.engine.push(uid) }.exceptionOrNull()
        assertTrue(failure is CloudException && failure.transient)
        assertEquals(5, a.dao.itemCountAll()) // nothing local is lost
        assertEquals(3, a.pending())
        assertEquals(2, cloud.live(EntityType.ITEM).size)
        assertTrue(!a.engine.verify(uid))
        cloud.failAfterPuts = null
        a.engine.enqueueEverything() // what resuming does: INSERT OR IGNORE keeps the progress
        a.engine.push(uid)
        assertEquals(5, cloud.live(EntityType.ITEM).size)
        assertTrue(cloud.putLog.groupBy { it }.all { it.value.size == 1 })
        assertTrue(a.engine.verify(uid))
    }

    @Test fun failedUpload_countsAttempts_stops_andRetriesOnRequest() = runBlocking {
        val a = Device("a")
        a.addLink("i1", "https://a.com"); a.addLink("i2", "https://b.com")
        cloud.permanentFailIds += "i2"
        a.upload()
        assertEquals(1, cloud.live(EntityType.ITEM).size)
        assertEquals(1, a.dao.observeFailed(SyncEngine.MAX_ATTEMPTS).first())
        assertEquals(0, a.pending()) // parked, not retried forever
        cloud.permanentFailIds.clear()
        a.engine.resetFailures()
        a.engine.push(uid)
        assertEquals(2, cloud.live(EntityType.ITEM).size)
    }

    @Test fun pdfAttachment_uploadsAndRestoresOnAnotherDevice() = runBlocking {
        val a = Device("a")
        val bytes = ByteArray(2048) { (it % 251).toByte() }
        File(a.dir, "items/p1").mkdirs()
        File(a.dir, "items/p1/doc.pdf").writeBytes(bytes)
        a.db.savedItemDao().upsert(SavedItemEntity(id = "p1", type = ItemType.PDF, title = "Doc", localUri = "items/p1/doc.pdf", mimeType = "application/pdf"))
        a.upload()
        assertEquals(1, cloud.blobs.size)
        val b = Device("b"); b.engine.pull(uid)
        assertEquals("items/p1/doc.pdf", b.dao.item("p1")?.localUri)
        assertTrue(bytes.contentEquals(File(b.dir, "items/p1/doc.pdf").readBytes()))
    }

    @Test fun oversizedFile_staysLocal_itemStillSyncs() = runBlocking {
        val a = Device("a")
        File(a.dir, "items/big").mkdirs()
        val f = File(a.dir, "items/big/big.pdf")
        java.io.RandomAccessFile(f, "rw").use { it.setLength(SyncEngine.MAX_FILE_BYTES + 1) }
        a.db.savedItemDao().upsert(SavedItemEntity(id = "big", type = ItemType.PDF, title = "Big", localUri = "items/big/big.pdf", mimeType = "application/pdf"))
        a.upload()
        assertTrue(cloud.blobs.isEmpty())
        assertEquals("Big", cloud.doc(EntityType.ITEM, "big")!!.fields["title"])
    }

    @Test fun reminders_syncBetweenDevices() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com")
        val at = System.currentTimeMillis() + 3_600_000
        a.db.reminderDao().upsert(com.linkspace.app.data.local.entity.ReminderEntity(id = "r1", itemId = "i1", remindAt = at))
        a.upload()
        val b = Device("b"); b.engine.pull(uid)
        assertEquals(at, b.dao.reminder("r1")?.remindAt)
    }

    @Test fun repository_emptyCloud_uploadsEverythingAndFinishes() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com")
        val repo = SyncRepository(FakeAuth(), cloud, cloud, a.engine, a.dao, SyncScheduler(a.ctx))
        assertTrue(repo.run())
        assertEquals("DONE", a.dao.meta("migration"))
        assertEquals(1, cloud.live(EntityType.ITEM).size)
        val status = repo.status.first()
        assertEquals(SyncPhase.IDLE, status.phase)
        assertNotNull(status.lastSyncAt)
    }

    @Test fun repository_existingCloud_asksFirst_neverOverwrites_thenMerges() = runBlocking {
        val b = Device("b"); b.addLink("b1", "https://cloud.com"); b.upload()
        val a = Device("a"); a.addLink("a1", "https://local.com")
        val repo = SyncRepository(FakeAuth(), cloud, cloud, a.engine, a.dao, SyncScheduler(a.ctx))
        assertTrue(repo.run())
        assertEquals("NEEDS_DECISION", a.dao.meta("migration"))
        assertEquals(SyncPhase.NEEDS_DECISION, repo.status.first().phase)
        assertEquals(1, cloud.live(EntityType.ITEM).size) // nothing uploaded yet
        assertEquals(1, a.dao.itemCountAll())             // nothing downloaded yet
        assertTrue(repo.run())                         // still waiting
        assertEquals("NEEDS_DECISION", a.dao.meta("migration"))
        repo.chooseMerge()
        assertTrue(repo.run())
        assertEquals("DONE", a.dao.meta("migration"))
        assertEquals(2, a.dao.itemCountAll())
        assertEquals(2, cloud.live(EntityType.ITEM).size)
    }

    @Test fun repository_signOut_keepsLocalLibrary_andStopsQueueing() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com")
        val auth = FakeAuth()
        val repo = SyncRepository(auth, cloud, cloud, a.engine, a.dao, SyncScheduler(a.ctx))
        repo.run()
        repo.signOut()
        assertEquals(1, a.dao.itemCountAll())
        assertNull(a.dao.meta("migration"))
        a.items.updateTitle("i1", "after sign out")
        assertEquals(0, a.pending())
    }

    @Test fun uploadingTwice_isIdempotent() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val before = cloud.putLog.size
        a.engine.enqueueEverything(); a.engine.push(uid)
        assertEquals(1, cloud.live(EntityType.ITEM).size)
        assertEquals(before, cloud.putLog.size)
    }

    @Test fun freePlan_syncsLinksAndNotes_butNotFileItems() = runBlocking {
        com.linkspace.app.data.sync.CloudConfig.fileSync = false
        val a = Device("a")
        a.addLink("l1", "https://a.com")
        a.db.savedItemDao().upsert(SavedItemEntity(id = "n1", type = ItemType.NOTE, title = "Note", content = "milk"))
        a.db.savedItemDao().upsert(SavedItemEntity(id = "p1", type = ItemType.PDF, title = "Doc", localUri = "items/p1/doc.pdf", mimeType = "application/pdf"))
        a.upload()
        assertEquals(setOf("l1", "n1"), cloud.live(EntityType.ITEM).map { it.id }.toSet())
        assertEquals(0, a.pending())
        assertTrue(cloud.blobs.isEmpty())
        assertNotNull(a.dao.item("p1")) // the file item stays on the device
        assertTrue(a.engine.verify(uid))
    }

    // ---------- Milestone 7: Trash and reading status ----------

    @Test fun trashedItem_isNotChangedInTheCloud_untilItIsDeletedForGood() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        a.items.moveToTrash(listOf("i1"))
        a.engine.push(uid)
        assertEquals(false, cloud.doc(EntityType.ITEM, "i1")!!.isDeleted) // still a live copy in the cloud
        assertEquals(0, a.pending())
        a.items.restore(listOf("i1"))
        a.engine.push(uid)
        assertEquals(false, cloud.doc(EntityType.ITEM, "i1")!!.isDeleted)
        a.items.moveToTrash(listOf("i1"))
        a.items.delete(listOf("i1")) // empty trash
        a.engine.push(uid)
        assertTrue(cloud.doc(EntityType.ITEM, "i1")!!.isDeleted)
    }

    @Test fun aNewerCloudCopy_doesNotBringATrashedItemBack() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val b = Device("b"); b.engine.setRecording(true); b.engine.pull(uid)
        a.items.moveToTrash(listOf("i1"))
        delay(15)
        b.items.updateTitle("i1", "edited on B"); b.engine.push(uid)
        a.engine.pull(uid)
        assertNull(a.db.savedItemDao().getById("i1")) // still in the Trash on A
        assertNotNull(a.dao.item("i1")!!.deletedAt)
        // A deletion from another device still applies.
        b.items.delete(listOf("i1")); b.engine.push(uid)
        a.engine.pull(uid)
        assertNull(a.dao.item("i1"))
    }

    @Test fun readStatusAndQueue_arePerDevice_andASyncedEditDoesNotResetThem() = runBlocking {
        val a = Device("a"); a.addLink("i1", "https://a.com"); a.upload()
        val b = Device("b"); b.engine.setRecording(true); b.engine.pull(uid)
        b.items.setReadStatus(listOf("i1"), com.linkspace.app.domain.model.ReadStatus.READING)
        b.items.setQueued(listOf("i1"), true)
        delay(15)
        a.items.updateTitle("i1", "renamed on A"); a.engine.push(uid)
        b.engine.pull(uid)
        val e = b.dao.item("i1")!!
        assertEquals("renamed on A", e.title)
        assertEquals(com.linkspace.app.domain.model.ReadStatus.READING, e.readStatus)
        assertNotNull(e.queuedAt)
        assertEquals(com.linkspace.app.domain.model.ReadStatus.UNREAD, a.dao.item("i1")!!.readStatus)
    }
}
