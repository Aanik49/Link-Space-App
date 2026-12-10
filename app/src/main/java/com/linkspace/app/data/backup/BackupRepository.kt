package com.linkspace.app.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.data.local.LinkSpaceDatabase
import com.linkspace.app.data.local.dao.BackupDao
import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.data.repository.ReminderRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

enum class ExportFormat(val mime: String, val extension: String) {
    JSON("application/json", "json"),
    CSV("text/csv", "csv"),
}

data class ExportProgress(val done: Int, val total: Int)
data class ExportReport(val items: Int, val collections: Int, val tags: Int, val reminders: Int)

data class ImportStats(
    val itemsToAdd: Int,
    val itemsDuplicate: Int,
    val itemsRejected: Int,
    val collectionsToAdd: Int,
    val collectionsExisting: Int,
    val tagsToAdd: Int,
    val tagsExisting: Int,
    val collectionLinks: Int,
    val tagLinks: Int,
    val remindersToAdd: Int,
    val remindersSkipped: Int,
    /** Added items that had a file (image, PDF) on the old device. Backups hold no file bytes. */
    val attachmentsMissing: Int,
)

/** What the user sees before confirming. Nothing has been written yet. */
data class ImportPreview(val backup: ParsedBackup, val stats: ImportStats)

private class Resolved(
    val items: List<SavedItemEntity>,
    val collections: List<CollectionEntity>,
    val tags: List<TagEntity>,
    val collectionRefs: List<ItemCollectionCrossRef>,
    val tagRefs: List<ItemTagCrossRef>,
    val reminders: List<ReminderEntity>,
    val stats: ImportStats,
)

/**
 * Export and import of the library. Export streams the records to a file the user picked (Storage Access Framework).
 * Import is two steps: [preview] reads and checks the file and changes nothing, [import] then adds the records in one
 * database transaction, so an interrupted import leaves the library exactly as it was. Existing records are never
 * overwritten: a record that is already there is skipped.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: LinkSpaceDatabase,
    private val dao: BackupDao,
    private val reminders: ReminderRepository,
) {
    // ---------- export ----------

    suspend fun export(target: Uri, format: ExportFormat, onProgress: (ExportProgress) -> Unit = {}): ExportReport = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        try {
            val out = resolver.openOutputStream(target, "wt") ?: throw IOException("cannot open the destination")
            out.buffered().use { exportTo(it, format, onProgress) }
        } catch (e: Throwable) {
            // Failed or cancelled: do not leave a half-written file behind.
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw e
        }
    }

    suspend fun exportTo(out: OutputStream, format: ExportFormat, onProgress: (ExportProgress) -> Unit = {}): ExportReport {
        val total = dao.liveItemCount()
        val writer = out.writer(Charsets.UTF_8)
        val report = if (format == ExportFormat.JSON) writeJson(writer, total, onProgress) else writeCsv(writer, total, onProgress)
        writer.flush()
        return report
    }

    private suspend fun writeJson(w: java.io.Writer, total: Int, onProgress: (ExportProgress) -> Unit): ExportReport {
        val now = nowMillis()
        w.write("{\"format\":${JSONObjectQuote(BackupFormat.FORMAT)},\"schemaVersion\":${BackupFormat.SCHEMA_VERSION},")
        w.write("\"exportedAt\":$now,\"exportedAtIso\":\"${Instant.ofEpochMilli(now)}\",\"appVersion\":${JSONObjectQuote(com.linkspace.app.BuildConfig.VERSION_NAME)},")
        w.write("\"items\":[")
        val ids = HashSet<String>()
        var after = -1L to ""
        while (true) {
            val page = dao.itemsAfter(after.first, after.second, PAGE)
            if (page.isEmpty()) break
            for (e in page) {
                if (ids.isNotEmpty()) w.write(",")
                w.write(BackupMapper.item(e).toString())
                ids += e.id
            }
            after = page.last().createdAt to page.last().id
            onProgress(ExportProgress(ids.size, maxOf(total, ids.size)))
        }
        val collections = dao.collections()
        val collectionIds = collections.mapTo(HashSet()) { it.id }
        val tags = dao.tags()
        val tagIds = tags.mapTo(HashSet()) { it.id }
        val itemCollections = dao.itemCollections().filter { it.itemId in ids && it.collectionId in collectionIds }
        val itemTags = dao.itemTags().filter { it.itemId in ids && it.tagId in tagIds }
        val reminderRows = dao.reminders().filter { it.itemId in ids }

        fun <T> section(name: String, rows: List<T>, map: (T) -> org.json.JSONObject) {
            w.write("],\"$name\":[")
            rows.forEachIndexed { i, r -> if (i > 0) w.write(","); w.write(map(r).toString()) }
        }
        section("collections", collections, BackupMapper::collection)
        section("tags", tags, BackupMapper::tag)
        section("itemCollections", itemCollections, BackupMapper::itemCollection)
        section("itemTags", itemTags, BackupMapper::itemTag)
        section("reminders", reminderRows, BackupMapper::reminder)
        // What was actually written. The importer compares it, so a cut-off or edited file is noticed.
        w.write("],\"counts\":{\"items\":${ids.size},\"collections\":${collections.size},\"tags\":${tags.size},")
        w.write("\"itemCollections\":${itemCollections.size},\"itemTags\":${itemTags.size},\"reminders\":${reminderRows.size}}}")
        return ExportReport(ids.size, collections.size, tags.size, reminderRows.size)
    }

    private suspend fun writeCsv(w: java.io.Writer, total: Int, onProgress: (ExportProgress) -> Unit): ExportReport {
        w.write("\uFEFF") // byte order mark: spreadsheets then read the file as UTF-8
        w.write(Csv.row(Csv.HEADER))
        val nextReminder = dao.reminders().filter { !it.isDone }.groupBy { it.itemId }.mapValues { (_, v) -> v.minOf { it.remindAt } }
        var written = 0
        var after = -1L to ""
        while (true) {
            val page = dao.itemsAfter(after.first, after.second, PAGE)
            if (page.isEmpty()) break
            val ids = page.map { it.id }
            val collections = dao.collectionNamesFor(ids).groupBy({ it.itemId }, { it.name })
            val tags = dao.tagNamesFor(ids).groupBy({ it.itemId }, { it.name })
            for (e in page) w.write(Csv.itemRow(e, collections[e.id].orEmpty(), tags[e.id].orEmpty(), nextReminder[e.id]))
            written += page.size
            after = page.last().createdAt to page.last().id
            onProgress(ExportProgress(written, maxOf(total, written)))
        }
        return ExportReport(written, 0, 0, 0)
    }

    // ---------- import ----------

    /** Reads and checks the file. Throws [BackupException] for anything that is not a usable backup. Changes nothing. */
    suspend fun preview(source: Uri): ImportPreview = withContext(Dispatchers.IO) {
        val input = try {
            context.contentResolver.openInputStream(source)
        } catch (e: java.io.FileNotFoundException) {
            null
        } catch (e: SecurityException) {
            null
        } ?: throw BackupException(BackupProblem.UNREADABLE)
        val backup = input.use { BackupParser.read(it) }
        previewOf(backup)
    }

    suspend fun previewOf(backup: ParsedBackup): ImportPreview = ImportPreview(backup, resolve(backup, nowMillis()).stats)

    /**
     * Adds what the preview promised, all or nothing. [beforeCommit] runs inside the transaction after the writes
     * (tests use it to simulate a crash). Returns the numbers that were really written.
     */
    suspend fun import(backup: ParsedBackup, beforeCommit: suspend () -> Unit = {}): ImportStats {
        val stats = db.withTransaction {
            val r = resolve(backup, nowMillis()) // looked up again inside the transaction: the library may have changed since the preview
            dao.insertCollections(r.collections)
            dao.insertTags(r.tags)
            dao.insertItems(r.items)
            dao.insertCollectionRefs(r.collectionRefs)
            dao.insertTagRefs(r.tagRefs)
            dao.insertReminders(r.reminders)
            beforeCommit()
            r.stats
        }
        reminders.rescheduleAll()
        return stats
    }

    private suspend fun resolve(b: ParsedBackup, now: Long): Resolved {
        // ----- items -----
        val taken = HashSet<String>()
        val live = HashSet<String>()
        b.items.map { it.id }.chunked(CHUNK).forEach { taken += dao.anyItemIds(it); live += dao.liveItemIds(it) }
        val liveKeys = HashSet<String>()
        b.items.mapNotNull { it.normalizedUrl }.distinct().chunked(CHUNK).forEach { liveKeys += dao.liveUrlKeys(it) }
        val seenKeys = HashSet<String>()
        val itemIds = HashMap<String, String>()
        val items = ArrayList<SavedItemEntity>()
        var duplicates = 0
        var missingFiles = 0
        for (i in b.items) {
            val duplicate = i.id in live ||
                (i.normalizedUrl != null && (i.normalizedUrl in liveKeys || !seenKeys.add(i.normalizedUrl))) ||
                (i.url == null && dao.countSameNote(i.type, i.createdAt, i.title, i.note.orEmpty()) > 0)
            if (duplicate) { duplicates++; continue }
            // The id stays the same unless a deleted record still holds it.
            val id = if (i.id in taken) newId() else i.id
            taken += id
            itemIds[i.id] = id
            if (i.hadAttachment) missingFiles++
            items += SavedItemEntity(
                id = id, type = i.type, title = i.title, url = i.url, normalizedUrl = i.normalizedUrl, domain = i.domain,
                description = i.description, content = i.note, siteName = i.siteName, thumbnailUri = i.thumbnailUrl,
                localUri = null, mimeType = i.mimeType, metadataStatus = i.metadataStatus, metadataAttempts = 0,
                isFavorite = i.isFavorite, isArchived = i.isArchived, isInbox = i.isInbox, lastOpenedAt = i.lastOpenedAt,
                createdAt = i.createdAt, updatedAt = i.updatedAt, deletedAt = null,
                readStatus = i.readStatus, queuedAt = i.queuedAt,
            )
        }

        // ----- collections: same id or same name (ignoring case) means "already there" -----
        val liveCollections = dao.liveCollectionNames()
        val liveCollectionIds = liveCollections.mapTo(HashSet()) { it.id }
        val collectionByName = HashMap<String, String>().also { m -> liveCollections.forEach { m.putIfAbsent(it.name, it.id) } }
        val takenCollections = HashSet<String>()
        b.collections.map { it.id }.chunked(CHUNK).forEach { takenCollections += dao.anyCollectionIds(it) }
        var order = (dao.maxCollectionOrder() ?: -1) + 1
        val collectionIds = HashMap<String, String>()
        val collections = ArrayList<CollectionEntity>()
        var collectionsExisting = 0
        for (c in b.collections) {
            val key = c.name.lowercase()
            val match = (if (c.id in liveCollectionIds) c.id else null) ?: collectionByName[key]
            if (match != null) { collectionIds[c.id] = match; collectionsExisting++; continue }
            val id = if (c.id in takenCollections) newId() else c.id
            takenCollections += id
            collectionIds[c.id] = id
            collectionByName[key] = id
            collections += CollectionEntity(
                id = id, name = c.name, description = c.description, colorHex = c.colorHex, iconName = c.iconName, coverPath = null,
                sortOrder = order++, createdAt = c.createdAt, updatedAt = c.updatedAt,
            )
        }

        // ----- tags: "Design" and "design" are one tag -----
        val tagIndex = dao.tagIndex()
        val tagByName = HashMap<String, String>().also { m -> tagIndex.forEach { m.putIfAbsent(it.name, it.id) } }
        val takenTags = tagIndex.mapTo(HashSet()) { it.id }
        val tagIds = HashMap<String, String>()
        val tags = ArrayList<TagEntity>()
        var tagsExisting = 0
        for (t in b.tags) {
            val key = t.name.trim().lowercase()
            val match = tagByName[key]
            if (match != null) { tagIds[t.id] = match; tagsExisting++; continue }
            val id = if (t.id in takenTags) newId() else t.id
            takenTags += id
            tagIds[t.id] = id
            tagByName[key] = id
            tags += TagEntity(id = id, name = t.name, normalizedName = key, createdAt = t.createdAt)
        }

        // ----- relationships: only for items that are added now. Items that were skipped keep exactly what they have. -----
        val collectionRefs = b.itemCollections.mapNotNull { r ->
            val item = itemIds[r.itemId]; val col = collectionIds[r.collectionId]
            if (item != null && col != null) ItemCollectionCrossRef(item, col, r.addedAt) else null
        }.distinctBy { it.itemId to it.collectionId }
        val tagRefs = b.itemTags.mapNotNull { r ->
            val item = itemIds[r.itemId]; val tag = tagIds[r.tagId]
            if (item != null && tag != null) ItemTagCrossRef(item, tag) else null
        }.distinctBy { it.itemId to it.tagId }

        // ----- reminders: only future, open ones. A past reminder would fire the moment the import finishes. -----
        val forAdded = b.reminders.filter { it.itemId in itemIds }
        val usable = forAdded.filter { !it.isDone && it.remindAt > now }
        val takenReminders = HashSet<String>()
        usable.map { it.id }.chunked(CHUNK).forEach { takenReminders += dao.anyReminderIds(it) }
        val reminderRows = usable.map { r ->
            val id = if (r.id in takenReminders) newId() else r.id
            ReminderEntity(id = id, itemId = itemIds.getValue(r.itemId), remindAt = r.remindAt, isDone = false, notifiedAt = null, createdAt = r.createdAt, updatedAt = r.createdAt)
        }

        val stats = ImportStats(
            itemsToAdd = items.size, itemsDuplicate = duplicates, itemsRejected = b.rejected.count { it.section == "items" },
            collectionsToAdd = collections.size, collectionsExisting = collectionsExisting,
            tagsToAdd = tags.size, tagsExisting = tagsExisting,
            collectionLinks = collectionRefs.size, tagLinks = tagRefs.size,
            remindersToAdd = reminderRows.size, remindersSkipped = forAdded.size - reminderRows.size,
            attachmentsMissing = missingFiles,
        )
        return Resolved(items, collections, tags, collectionRefs, tagRefs, reminderRows, stats)
    }

    private fun JSONObjectQuote(s: String) = org.json.JSONObject.quote(s)

    private companion object {
        const val PAGE = 500
        const val CHUNK = 500
    }
}
