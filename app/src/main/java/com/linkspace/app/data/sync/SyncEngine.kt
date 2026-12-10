package com.linkspace.app.data.sync

import android.content.Context
import androidx.room.withTransaction
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.SyncSchema
import com.linkspace.app.data.local.dao.SyncDao
import com.linkspace.app.data.local.entity.SyncMetaEntity
import com.linkspace.app.data.local.entity.SyncOperationEntity
import com.linkspace.app.data.work.ReminderScheduler
import com.linkspace.app.domain.sync.ConflictPolicy
import com.linkspace.app.domain.sync.EntityType
import com.linkspace.app.domain.sync.MergePreview
import com.linkspace.app.domain.sync.RemoteDoc
import com.linkspace.app.domain.sync.VersionInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

class PushReport(val pushed: Int, val failed: Int)

/**
 * Moves changes between Room and the cloud. Room stays the source of truth: nothing here deletes local data
 * because a cloud call failed. Changes that come FROM the cloud are applied with the outbox triggers suppressed,
 * so they are not sent straight back.
 */
@Singleton
class SyncEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: LinkSpaceDatabase,
    private val dao: SyncDao,
    private val store: CloudStore,
    private val files: CloudFiles,
    private val scheduler: ReminderScheduler,
) {
    private val filesRoot: File get() = context.filesDir

    // ---------- state ----------

    suspend fun meta(key: String): String? = dao.meta(key)
    suspend fun setMeta(key: String, value: String) = dao.putMeta(SyncMetaEntity(key, value))

    suspend fun clearError() = dao.dropMeta("lastError")
    suspend fun resetFailures() = dao.resetFailures()

    /** Turns outbox recording on or off. Off means a guest: nothing is queued. */
    suspend fun setRecording(on: Boolean) = setMeta(SyncSchema.ENABLED, if (on) "1" else "0")

    /** Forgets this account on this device: queue, cursors, progress. Local library records are not touched. */
    suspend fun resetState() = db.withTransaction {
        dao.clearOps()
        dao.clearMeta()
    }

    // ---------- push ----------

    /**
     * Sends every queued change. Stops at the first transient error (no network): the queue stays, WorkManager retries.
     * A permanent error on one record counts an attempt against it and moves on.
     */
    suspend fun push(uid: String, maxAttempts: Int = MAX_ATTEMPTS): PushReport {
        var pushed = 0
        var failed = 0
        while (true) {
            val batch = dao.pending(maxAttempts, BATCH)
            if (batch.isEmpty()) break
            for (op in batch) {
                try {
                    handle(uid, op)
                    pushed++
                } catch (e: CloudException) {
                    if (e.transient) throw e
                    dao.fail(op.entityType, op.entityId, e.message?.take(200))
                    failed++
                }
            }
        }
        return PushReport(pushed, failed)
    }

    private suspend fun handle(uid: String, op: SyncOperationEntity) {
        val type = EntityType.fromKey(op.entityType)
        if (op.operation == "DELETE") {
            store.put(uid, type, SyncMapper.tombstone(op.entityId, nowMillis()))
            if (type == EntityType.ITEM && CloudConfig.fileSync) runCatching { files.deleteItemFiles(uid, op.entityId) }
            dao.removeIfUnchanged(op.entityType, op.entityId, op.createdAt)
            return
        }
        val doc = buildDoc(uid, type, op.entityId)
        if (doc == null) { // gone locally; a DELETE entry will follow if it was removed
            dao.removeIfUnchanged(op.entityType, op.entityId, op.createdAt)
            return
        }
        when (store.put(uid, type, doc)) {
            PutResult.WRITTEN -> Unit
            // The cloud copy is newer. It is pulled next; nothing local is overwritten here.
            PutResult.REJECTED_REMOTE_NEWER -> Unit
            // The record was deleted elsewhere. A deletion is final, so the local copy goes too.
            PutResult.REJECTED_TOMBSTONED -> {
                db.withTransaction { quietly { applyRemote(type, SyncMapper.tombstone(op.entityId, nowMillis()), merge = false, downloads = mutableListOf()) } }
                fetchFiles(emptyList())
            }
        }
        dao.removeIfUnchanged(op.entityType, op.entityId, op.createdAt)
    }

    private suspend fun buildDoc(uid: String, type: EntityType, id: String): RemoteDoc? = when (type) {
        EntityType.TAG -> dao.tag(id)?.let(SyncMapper::tagDoc)
        EntityType.COLLECTION -> dao.collection(id)?.let(SyncMapper::collectionDoc)
        EntityType.REMINDER -> dao.reminder(id)?.let(SyncMapper::reminderDoc)
        // An item in the Trash is not uploaded or changed in the cloud. The cloud copy stays as it was until the item is deleted for good.
        EntityType.ITEM -> dao.item(id)?.takeIf { it.deletedAt == null && CloudConfig.syncs(it.type) }?.let { e ->
            SyncMapper.itemDoc(e, dao.collectionIdsOf(id), dao.tagIdsOf(id), uploadAttachment(uid, e))
        }
    }

    /** Uploads the item's private file once per version of the file. Too big or unsupported files stay on this device. */
    private suspend fun uploadAttachment(uid: String, e: com.linkspace.app.data.local.entity.SavedItemEntity): SyncMapper.Attachment? {
        if (!CloudConfig.fileSync) return null
        val rel = e.localUri ?: return null
        val file = File(filesRoot, rel)
        if (!file.isFile || file.length() > MAX_FILE_BYTES) return null
        val mime = e.mimeType ?: return null
        if (!(mime == "application/pdf" || mime.startsWith("image/"))) return null
        val marker = "uploaded.${e.id}"
        val stamp = "$rel:${file.length()}:${file.lastModified()}"
        val known = dao.meta(marker)
        val path = if (known != null && known.startsWith("$stamp|")) known.substringAfter("|") else {
            val uploaded = files.upload(uid, e.id, file.name, mime, file)
            dao.putMeta(SyncMetaEntity(marker, "$stamp|$uploaded"))
            uploaded
        }
        return SyncMapper.Attachment(path, file.name, mime, file.length())
    }

    // ---------- pull ----------

    /** Applies everything that changed in the cloud since the last pull. Returns the number of documents seen. */
    suspend fun pull(uid: String, merge: Boolean = false): Int {
        var seen = 0
        val downloads = mutableListOf<Pair<String, SyncMapper.Attachment>>()
        for (type in EntityType.entries) {
            var cursor = dao.meta("cursor.${type.key}")?.toLongOrNull() ?: 0L
            while (true) {
                val page = store.page(uid, type, cursor, PAGE)
                if (page.docs.isEmpty()) break
                db.withTransaction {
                    dao.putMeta(SyncMetaEntity(SyncSchema.SUPPRESS, "1"))
                    try {
                        page.docs.forEach { applyRemote(type, it, merge, downloads) }
                    } finally {
                        dao.putMeta(SyncMetaEntity(SyncSchema.SUPPRESS, "0"))
                    }
                    dao.putMeta(SyncMetaEntity("cursor.${type.key}", page.nextCursor.toString()))
                }
                seen += page.docs.size
                cursor = page.nextCursor
            }
        }
        fetchFiles(downloads)
        return seen
    }

    /** Applies one remote document. Must run inside a suppressed transaction when called from [pull]. */
    private suspend fun applyRemote(type: EntityType, doc: RemoteDoc, merge: Boolean, downloads: MutableList<Pair<String, SyncMapper.Attachment>>) {
        when (type) {
            EntityType.TAG -> applyTag(doc)
            EntityType.COLLECTION -> applyCollection(doc, merge)
            EntityType.ITEM -> applyItem(doc, merge, downloads)
            EntityType.REMINDER -> applyReminder(doc)
        }
    }

    private suspend fun <T> quietly(block: suspend () -> T): T {
        dao.putMeta(SyncMetaEntity(SyncSchema.SUPPRESS, "1"))
        try { return block() } finally { dao.putMeta(SyncMetaEntity(SyncSchema.SUPPRESS, "0")) }
    }

    private suspend fun applyTag(doc: RemoteDoc) {
        if (doc.isDeleted) { dao.deleteTag(doc.id); return }
        val remote = SyncMapper.tag(doc)
        val local = dao.tag(doc.id)
        if (local != null) return // tags never change after creation
        val sameName = dao.tagByName(remote.normalizedName)
        if (sameName != null) dao.putMeta(SyncMetaEntity("tagmap.${doc.id}", sameName.id)) // one tag per name: remember the alias
        else dao.upsertTag(remote)
    }

    private suspend fun applyCollection(doc: RemoteDoc, merge: Boolean) {
        val local = dao.collection(doc.id)
        if (local == null && merge && !doc.isDeleted) {
            val same = dao.collectionByName(doc.fields["name"] as? String ?: "")
            if (same != null) {
                // Same name on both sides: one collection. The local one stays; the cloud twin is retired for every device.
                dao.putMeta(SyncMetaEntity("colmap.${doc.id}", same.id))
                dao.enqueueDelete("collection", doc.id, nowMillis())
                return
            }
        }
        when (ConflictPolicy.incoming(local?.let { VersionInfo(it.updatedAt, it.deletedAt != null) }, VersionInfo(doc.updatedAt, doc.isDeleted))) {
            ConflictPolicy.Incoming.INSERT, ConflictPolicy.Incoming.REPLACE_LOCAL -> dao.upsertCollection(SyncMapper.collection(doc))
            ConflictPolicy.Incoming.DELETE_LOCAL -> { dao.softDeleteCollection(doc.id, doc.deletedAt ?: nowMillis()); dao.clearMembersOf(doc.id) }
            ConflictPolicy.Incoming.KEEP_LOCAL_AND_PUSH -> dao.enqueueUpsert("collection", doc.id, nowMillis())
            ConflictPolicy.Incoming.IGNORE -> Unit
        }
    }

    private suspend fun applyItem(doc: RemoteDoc, merge: Boolean, downloads: MutableList<Pair<String, SyncMapper.Attachment>>) {
        val local = dao.item(doc.id)
        // In the Trash here: a newer cloud copy must not bring it back. Only a deletion from elsewhere applies.
        if (local?.deletedAt != null && !doc.isDeleted) return
        // Deleted here and not yet reported: do not bring it back.
        if (local == null && !doc.isDeleted && dao.deleteQueued("item", doc.id) > 0) return
        if (local == null && merge && !doc.isDeleted) {
            val twin = (doc.fields["normalizedUrl"] as? String)?.let { dao.itemByUrl(it) }
            if (twin != null && twin.id != doc.id) {
                // The same link already exists here. Keep the local record, add the cloud memberships, retire the cloud duplicate.
                attachMemberships(twin.id, doc)
                dao.putMeta(SyncMetaEntity("itemmap.${doc.id}", twin.id))
                dao.putMeta(SyncMetaEntity("dupe.${doc.id}", twin.id))
                dao.enqueueDelete("item", doc.id, nowMillis())
                dao.enqueueUpsert("item", twin.id, nowMillis())
                return
            }
        }
        when (ConflictPolicy.incoming(local?.let { VersionInfo(it.updatedAt, false) }, VersionInfo(doc.updatedAt, doc.isDeleted))) {
            ConflictPolicy.Incoming.INSERT, ConflictPolicy.Incoming.REPLACE_LOCAL -> {
                val attachment = SyncMapper.attachment(doc)
                val rel = attachment?.let { "items/${doc.id}/${File(it.name).name}" }
                dao.upsertItem(SyncMapper.item(doc, rel ?: local?.localUri).withLocalFieldsOf(local))
                dao.clearCollectionsOf(doc.id)
                dao.clearTagsOf(doc.id)
                if (attachMemberships(doc.id, doc)) {
                    // Ids were swapped for local twins, so this record now differs from the cloud copy: let it win and send it back.
                    val now = nowMillis()
                    dao.upsertItem(SyncMapper.item(doc, rel ?: local?.localUri).withLocalFieldsOf(local).copy(updatedAt = maxOf(doc.updatedAt, now)))
                    dao.enqueueUpsert("item", doc.id, now)
                }
                if (attachment != null && rel != null && !File(filesRoot, rel).isFile) downloads += rel to attachment
            }
            ConflictPolicy.Incoming.DELETE_LOCAL -> {
                dao.deleteItem(doc.id)
                dao.putMeta(SyncMetaEntity("purge.${doc.id}", "1")) // files are removed after the transaction
            }
            ConflictPolicy.Incoming.KEEP_LOCAL_AND_PUSH -> dao.enqueueUpsert("item", doc.id, nowMillis())
            ConflictPolicy.Incoming.IGNORE -> Unit
        }
    }

    /** Links the item to its collections and tags. Returns true when an alias replaced an id (the cloud copy is then out of date). */
    private suspend fun attachMemberships(itemId: String, doc: RemoteDoc): Boolean {
        val now = nowMillis()
        var remapped = false
        for (c in SyncMapper.ids(doc, "collectionIds")) {
            val id = dao.meta("colmap.$c") ?: c
            if (id != c) remapped = true
            if (dao.collectionExists(id) > 0) dao.attachCollection(itemId, id, now)
        }
        for (t in SyncMapper.ids(doc, "tagIds")) {
            val id = dao.meta("tagmap.$t") ?: t
            if (id != t) remapped = true
            if (dao.tagExists(id) > 0) dao.attachTag(itemId, id)
        }
        return remapped
    }

    private suspend fun applyReminder(doc: RemoteDoc) {
        if (doc.isDeleted) { dao.deleteReminder(doc.id); scheduler.cancel(doc.id); return }
        val local = dao.reminder(doc.id)
        val remote = SyncMapper.reminder(doc)
        if (dao.itemExists(remote.itemId) == 0) return // its item is not here (yet): nothing to remind about
        when (ConflictPolicy.incoming(local?.let { VersionInfo(it.updatedAt, false) }, VersionInfo(doc.updatedAt, false))) {
            ConflictPolicy.Incoming.INSERT, ConflictPolicy.Incoming.REPLACE_LOCAL -> {
                dao.upsertReminder(remote)
                if (!remote.isDone && remote.notifiedAt == null) scheduler.schedule(remote.id, remote.remindAt) else scheduler.cancel(remote.id)
            }
            ConflictPolicy.Incoming.KEEP_LOCAL_AND_PUSH -> dao.enqueueUpsert("reminder", doc.id, nowMillis())
            else -> Unit
        }
    }

    private suspend fun fetchFiles(downloads: List<Pair<String, SyncMapper.Attachment>>) = withContext(Dispatchers.IO) {
        for (meta in dao.metaWithPrefix("purge.")) {
            File(filesRoot, "items/${meta.key.removePrefix("purge.")}").takeIf { it.parentFile?.name == "items" }?.deleteRecursively()
            dao.dropMeta(meta.key)
        }
        if (!CloudConfig.fileSync) return@withContext
        for ((rel, attachment) in downloads) {
            try {
                val dest = File(filesRoot, rel)
                dest.parentFile?.mkdirs()
                files.download(attachment.path, dest)
            } catch (e: CloudException) {
                // The item is already usable; the file comes on a later run. Transient errors stop the loop.
                if (e.transient) throw e
            }
        }
    }

    // ---------- first connection ----------

    private suspend fun syncableItems() = if (CloudConfig.fileSync) dao.itemCountAll() else dao.itemCountTextOnly()

    suspend fun localCounts(): MergePreview = MergePreview(syncableItems(), 0, dao.collectionCount(), 0)

    /** Null when the account has no cloud library yet; otherwise the numbers for the merge decision. */
    suspend fun inspect(uid: String): MergePreview? {
        if (!store.libraryExists(uid)) return null
        val remote = store.counts(uid)
        return MergePreview(syncableItems(), remote[EntityType.ITEM] ?: 0, dao.collectionCount(), remote[EntityType.COLLECTION] ?: 0)
    }

    /**
     * Queues the whole local library, once per connection. A flag in `sync_meta` makes a resumed run skip this, so records
     * that were already uploaded are not queued (and uploaded) again; the queue itself holds the remaining progress.
     */
    suspend fun enqueueEverything() = db.withTransaction {
        if (dao.meta("enqueuedAll") == "1") return@withTransaction
        val now = nowMillis()
        dao.enqueueAllTags(now)
        dao.enqueueAllCollections(now)
        dao.enqueueAllItems(now)
        dao.enqueueAllReminders(now)
        dao.putMeta(SyncMetaEntity("enqueuedAll", "1"))
    }

    /**
     * True when the cloud holds at least as many live records of each kind as this device and nothing is left in the
     * queue. Local data is never removed by migration, so a failed check only means "try again".
     */
    suspend fun verify(uid: String): Boolean {
        if (dao.pendingCount(Int.MAX_VALUE) > 0) return false
        val remote = store.counts(uid)
        return (remote[EntityType.ITEM] ?: 0) >= syncableItems() &&
            (remote[EntityType.COLLECTION] ?: 0) >= dao.collectionCount() &&
            (remote[EntityType.TAG] ?: 0) >= dao.tagCount() &&
            (remote[EntityType.REMINDER] ?: 0) >= dao.reminderCount()
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        const val BATCH = 50
        const val PAGE = 200
        const val MAX_FILE_BYTES = 25L * 1024 * 1024
    }
}

/** Reading status and the Up next queue are not synced, so a copy from the cloud must not reset them. */
private fun com.linkspace.app.data.local.entity.SavedItemEntity.withLocalFieldsOf(local: com.linkspace.app.data.local.entity.SavedItemEntity?) =
    if (local == null) this else copy(readStatus = local.readStatus, queuedAt = local.queuedAt)
