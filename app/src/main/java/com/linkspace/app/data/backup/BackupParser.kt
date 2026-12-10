package com.linkspace.app.data.backup

import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.share.UrlNormalizer
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

private fun JSONObject.value(key: String): Any? = opt(key).takeIf { it != null && it != JSONObject.NULL }

/** Upgrades an older backup one version at a time. Key = the version a step upgrades FROM. */
object BackupMigrations {
    /** Empty while schema 1 is the only version. A future schema 2 adds `1 to { json -> ... }` here. */
    val steps: Map<Int, (JSONObject) -> JSONObject> = emptyMap()
}

/**
 * Reads and validates a backup. Nothing from the file is trusted: ids, types, URLs and sizes are checked,
 * no file path from the backup is ever used, and a bad record is reported instead of imported or hidden.
 * Plain org.json parsing builds only JSON values, so there is no object deserialization to abuse.
 */
object BackupParser {
    private const val MAX_DEPTH = 24

    private val ROOT_KEYS = setOf("format", "schemaVersion", "exportedAt", "exportedAtIso", "appVersion", "counts", "items", "collections", "tags", "itemCollections", "itemTags", "reminders")
    private val ITEM_KEYS = setOf(
        "id", "type", "title", "url", "description", "note", "siteName", "thumbnailUrl", "mimeType", "attachmentName",
        "metadataStatus", "favorite", "archived", "inbox", "lastOpenedAt", "createdAt", "updatedAt", "readStatus", "queuedAt",
    )
    private val COLLECTION_KEYS = setOf("id", "name", "description", "color", "icon", "sortOrder", "createdAt", "updatedAt")
    private val TAG_KEYS = setOf("id", "name", "createdAt")
    private val ITEM_COLLECTION_KEYS = setOf("itemId", "collectionId", "addedAt")
    private val ITEM_TAG_KEYS = setOf("itemId", "tagId")
    private val REMINDER_KEYS = setOf("id", "itemId", "remindAt", "done", "createdAt")

    fun read(input: InputStream, steps: Map<Int, (JSONObject) -> JSONObject> = BackupMigrations.steps, now: Long = System.currentTimeMillis(), current: Int = BackupFormat.SCHEMA_VERSION): ParsedBackup {
        val buffer = ByteArrayOutputStream()
        try {
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                if (buffer.size() + n > BackupFormat.MAX_BYTES) throw BackupException(BackupProblem.TOO_LARGE)
                buffer.write(chunk, 0, n)
            }
        } catch (e: IOException) {
            throw BackupException(BackupProblem.UNREADABLE, e.message)
        } catch (e: SecurityException) {
            throw BackupException(BackupProblem.UNREADABLE, e.message)
        }
        return parse(decode(buffer.toByteArray()), steps, now, current)
    }

    /** Strict UTF-8: a file with broken bytes is refused instead of being quietly repaired. */
    private fun decode(raw: ByteArray): String {
        val start = if (raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte()) 3 else 0
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw, start, raw.size - start)).toString()
        } catch (_: CharacterCodingException) {
            throw BackupException(BackupProblem.BAD_ENCODING)
        }
    }

    /** [current] is the newest version this app understands; tests pass another one to exercise the upgrade steps. */
    fun parse(text: String, steps: Map<Int, (JSONObject) -> JSONObject> = BackupMigrations.steps, now: Long = System.currentTimeMillis(), current: Int = BackupFormat.SCHEMA_VERSION): ParsedBackup {
        if (nesting(text) > MAX_DEPTH) throw BackupException(BackupProblem.NOT_A_BACKUP, "nested too deeply")
        var root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw BackupException(BackupProblem.NOT_A_BACKUP, e.message)
        }
        if (root.value("format") != BackupFormat.FORMAT) throw BackupException(BackupProblem.NOT_A_BACKUP, "format")
        val declared = root.value("schemaVersion").let { if (it is Int || it is Long) (it as Number).toLong() else null }
            ?: throw BackupException(BackupProblem.NOT_A_BACKUP, "schemaVersion")
        if (declared > current) throw BackupException(BackupProblem.NEWER_VERSION, declared.toString())
        if (declared < BackupFormat.MIN_SUPPORTED_VERSION) throw BackupException(BackupProblem.UNSUPPORTED_VERSION, declared.toString())

        var version = declared.toInt()
        val from = version
        while (version < current) {
            val step = steps[version] ?: throw BackupException(BackupProblem.UNSUPPORTED_VERSION, "no upgrade from $version")
            root = try {
                step(root)
            } catch (e: JSONException) {
                throw BackupException(BackupProblem.NOT_A_BACKUP, "upgrade from $version failed")
            }
            version++
            root.put("schemaVersion", version)
        }

        val ctx = Ctx(now)
        root.keys().forEach { if (it !in ROOT_KEYS) ctx.ignored += it }
        val rawItems = array(root, "items", BackupFormat.MAX_ITEMS)
        val rawCollections = array(root, "collections", BackupFormat.MAX_COLLECTIONS)
        val rawTags = array(root, "tags", BackupFormat.MAX_TAGS)
        val rawItemCollections = array(root, "itemCollections", BackupFormat.MAX_RELATIONS)
        val rawItemTags = array(root, "itemTags", BackupFormat.MAX_RELATIONS)
        val rawReminders = array(root, "reminders", BackupFormat.MAX_ITEMS)

        // The footer holds what the exporter actually wrote. A mismatch means the file was cut or edited.
        (root.value("counts") as? JSONObject)?.let { counts ->
            listOf("items" to rawItems, "collections" to rawCollections, "tags" to rawTags, "itemCollections" to rawItemCollections, "itemTags" to rawItemTags, "reminders" to rawReminders)
                .forEach { (name, arr) ->
                    val expected = (counts.value(name) as? Number)?.toInt()
                    if (expected != null && expected != arr.length()) throw BackupException(BackupProblem.INCOMPLETE, name)
                }
        }

        val items = ctx.each("items", rawItems, ITEM_KEYS, BItem::id) { ctx.item(it) }
        val collections = ctx.each("collections", rawCollections, COLLECTION_KEYS, BCollection::id) { ctx.collection(it) }
        val tags = ctx.each("tags", rawTags, TAG_KEYS, BTag::id) { ctx.tag(it) }
        val itemIds = items.mapTo(HashSet()) { it.id }
        val collectionIds = collections.mapTo(HashSet()) { it.id }
        val tagIds = tags.mapTo(HashSet()) { it.id }
        val stamp = (root.value("exportedAt") as? Number)?.toLong()?.takeIf { it in 0..BackupFormat.MAX_TIMESTAMP }

        var orphans = 0
        val seenCollectionLinks = HashSet<String>()
        val itemCollections = ArrayList<BItemCollection>()
        for (o in ctx.objects("itemCollections", rawItemCollections, ITEM_COLLECTION_KEYS)) {
            val item = ctx.id(o, "itemId"); val col = ctx.id(o, "collectionId")
            if (item == null || col == null || item !in itemIds || col !in collectionIds) { orphans++; continue }
            if (seenCollectionLinks.add("$item/$col")) itemCollections += BItemCollection(item, col, ctx.stamp(o, "addedAt") ?: stamp ?: now)
        }
        val seenTagLinks = HashSet<String>()
        val itemTags = ArrayList<BItemTag>()
        for (o in ctx.objects("itemTags", rawItemTags, ITEM_TAG_KEYS)) {
            val item = ctx.id(o, "itemId"); val tag = ctx.id(o, "tagId")
            if (item == null || tag == null || item !in itemIds || tag !in tagIds) { orphans++; continue }
            if (seenTagLinks.add("$item/$tag")) itemTags += BItemTag(item, tag)
        }
        val reminderIds = HashSet<String>()
        val reminders = ArrayList<BReminder>()
        ctx.objects("reminders", rawReminders, REMINDER_KEYS).forEachIndexed { index, o ->
            val id = ctx.id(o, "id"); val item = ctx.id(o, "itemId"); val at = ctx.stamp(o, "remindAt")
            when {
                id == null || at == null -> ctx.reject("reminders", index, "id or time missing or invalid")
                item == null || item !in itemIds -> orphans++
                !reminderIds.add(id) -> ctx.reject("reminders", index, "duplicate id")
                else -> reminders += BReminder(id, item, at, ctx.flag(o, "done", false), ctx.stamp(o, "createdAt") ?: stamp ?: now)
            }
        }

        return ParsedBackup(
            schemaVersion = version, exportedAt = stamp, appVersion = (root.value("appVersion") as? String)?.take(40),
            items = items, collections = collections, tags = tags, itemCollections = itemCollections, itemTags = itemTags, reminders = reminders,
            rejected = ctx.rejected, ignoredFields = ctx.ignored, adjusted = ctx.adjusted, orphanRelations = orphans,
            migratedFrom = from.takeIf { it != version },
        )
    }

    // ---------- helpers ----------

    private fun array(root: JSONObject, name: String, max: Int): JSONArray {
        val v = root.value(name) ?: return JSONArray()
        if (v !is JSONArray) throw BackupException(BackupProblem.NOT_A_BACKUP, name)
        if (v.length() > max) throw BackupException(BackupProblem.TOO_MANY_RECORDS, name)
        return v
    }

    /** Deepest bracket nesting outside strings. org.json recurses, so a hostile file could otherwise overflow the stack. */
    private fun nesting(text: String): Int {
        var depth = 0; var max = 0; var inString = false; var escaped = false
        for (c in text) {
            if (inString) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false
            } else when (c) {
                '"' -> inString = true
                '{', '[' -> { depth++; if (depth > max) max = depth }
                '}', ']' -> depth--
            }
        }
        return max
    }

    private class Ctx(val now: Long) {
        var adjusted = 0
        val rejected = ArrayList<Rejected>()
        val ignored = java.util.TreeSet<String>()

        fun reject(section: String, position: Int, reason: String) { rejected += Rejected(section, position, reason) }

        fun objects(section: String, array: JSONArray, known: Set<String>): List<JSONObject> {
            val out = ArrayList<JSONObject>(array.length())
            for (i in 0 until array.length()) {
                val o = array.opt(i) as? JSONObject
                if (o == null) { reject(section, i, "not an object"); continue }
                o.keys().forEach { if (it !in known) ignored += "$section.$it" }
                out += o
            }
            return out
        }

        fun <T> each(section: String, array: JSONArray, known: Set<String>, idOf: (T) -> String, build: (JSONObject) -> Result<T>): List<T> {
            val seen = HashSet<String>()
            val out = ArrayList<T>()
            for (i in 0 until array.length()) {
                val o = array.opt(i) as? JSONObject
                if (o == null) { reject(section, i, "not an object"); continue }
                o.keys().forEach { if (it !in known) ignored += "$section.$it" }
                val built = build(o)
                val value = built.getOrNull()
                when {
                    value == null -> reject(section, i, built.exceptionOrNull()?.message ?: "invalid")
                    !seen.add(idOf(value)) -> reject(section, i, "duplicate id in the file")
                    else -> out += value
                }
            }
            return out
        }

        private fun fail(reason: String): Result<Nothing> = Result.failure(IllegalArgumentException(reason))

        fun id(o: JSONObject, key: String): String? = (o.value(key) as? String)?.takeIf { BackupFormat.ID_PATTERN.matches(it) }

        fun text(o: JSONObject, key: String, max: Int, trim: Boolean = true): String? {
            val v = o.value(key) ?: return null
            if (v !is String) { adjusted++; return null }
            val s = if (trim) v.trim() else v
            if (s.isBlank()) return null
            if (s.length <= max) return s
            adjusted++
            return s.take(max).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }
        }

        fun flag(o: JSONObject, key: String, default: Boolean): Boolean {
            val v = o.value(key) ?: return default
            if (v is Boolean) return v
            adjusted++
            return default
        }

        fun stamp(o: JSONObject, key: String): Long? {
            val v = o.value(key) ?: return null
            val n = (v as? Number)?.toLong()
            if (n == null || (v is Double && v != n.toDouble()) || n !in 0..BackupFormat.MAX_TIMESTAMP) { adjusted++; return null }
            return n
        }

        fun item(o: JSONObject): Result<BItem> {
            val id = id(o, "id") ?: return fail("id missing or invalid")
            val typeName = o.value("type") as? String
            val type = ItemType.entries.firstOrNull { it.name == typeName } ?: return fail("unknown type")
            val rawUrl = text(o, "url", BackupFormat.MAX_URL)
            val normalized = rawUrl?.let { UrlNormalizer.normalize(it) }
            if (rawUrl != null && normalized == null) {
                if (type in BackupFormat.LINK_TYPES) return fail("invalid or unsupported URL")
                adjusted++
            }
            if (type in BackupFormat.LINK_TYPES && normalized == null) return fail("link without a URL")
            val thumb = text(o, "thumbnailUrl", BackupFormat.MAX_URL)?.let { raw ->
                (if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) UrlNormalizer.normalize(raw)?.url else null)
                    .also { if (it == null) adjusted++ }
            }
            val mime = text(o, "mimeType", 120)?.lowercase()?.takeIf { BackupFormat.MIME_PATTERN.matches(it).also { ok -> if (!ok) adjusted++ } }
            val createdAt = stamp(o, "createdAt") ?: now.also { adjusted++ }
            val title = text(o, "title", BackupFormat.MAX_TITLE) ?: (normalized?.host ?: "Untitled").also { adjusted++ }
            val rawStatus = o.value("readStatus") as? String
            val readStatus = com.linkspace.app.domain.model.ReadStatus.fromName(rawStatus?.uppercase())
            if (rawStatus != null && rawStatus.uppercase() !in com.linkspace.app.domain.model.ReadStatus.entries.map { it.name }) adjusted++
            return Result.success(
                BItem(
                    id = id, type = type, title = title, url = normalized?.url, normalizedUrl = normalized?.dedupeKey, domain = normalized?.host,
                    description = text(o, "description", BackupFormat.MAX_DESCRIPTION, trim = false),
                    note = text(o, "note", BackupFormat.MAX_NOTE, trim = false),
                    siteName = text(o, "siteName", BackupFormat.MAX_NAME), thumbnailUrl = thumb, mimeType = mime,
                    attachmentName = text(o, "attachmentName", BackupFormat.MAX_NAME)?.substringAfterLast('/')?.substringAfterLast('\\'),
                    metadataStatus = MetadataStatus.fromName(o.value("metadataStatus") as? String ?: ""),
                    isFavorite = flag(o, "favorite", false), isArchived = flag(o, "archived", false), isInbox = flag(o, "inbox", true),
                    lastOpenedAt = stamp(o, "lastOpenedAt"), createdAt = createdAt, updatedAt = stamp(o, "updatedAt") ?: createdAt,
                    readStatus = readStatus, queuedAt = stamp(o, "queuedAt"),
                ),
            )
        }

        fun collection(o: JSONObject): Result<BCollection> {
            val id = id(o, "id") ?: return fail("id missing or invalid")
            val name = text(o, "name", BackupFormat.MAX_NAME) ?: return fail("name missing")
            val createdAt = stamp(o, "createdAt") ?: now.also { adjusted++ }
            val color = text(o, "color", 12)?.takeIf { BackupFormat.COLOR_PATTERN.matches(it).also { ok -> if (!ok) adjusted++ } }
            val icon = text(o, "icon", 60)?.takeIf { BackupFormat.ICON_PATTERN.matches(it).also { ok -> if (!ok) adjusted++ } }
            val order = ((o.value("sortOrder") as? Number)?.toLong() ?: 0L).coerceIn(-1_000_000L, 1_000_000L).toInt()
            return Result.success(
                BCollection(id, name, text(o, "description", BackupFormat.MAX_DESCRIPTION), color, icon, order, createdAt, stamp(o, "updatedAt") ?: createdAt),
            )
        }

        fun tag(o: JSONObject): Result<BTag> {
            val id = id(o, "id") ?: return fail("id missing or invalid")
            val name = text(o, "name", BackupFormat.MAX_NAME) ?: return fail("name missing")
            return Result.success(BTag(id, name, stamp(o, "createdAt") ?: now.also { adjusted++ }))
        }
    }
}
