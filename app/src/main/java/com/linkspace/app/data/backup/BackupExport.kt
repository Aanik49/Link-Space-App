package com.linkspace.app.data.backup

import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ItemCollectionCrossRef
import com.linkspace.app.data.local.entity.ItemTagCrossRef
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.TagEntity
import org.json.JSONObject
import java.time.Instant

/** Database rows as backup records. Only user content is written: no tokens, no account data, no file paths. */
object BackupMapper {
    fun item(e: SavedItemEntity): JSONObject = JSONObject()
        .put("id", e.id).put("type", e.type.name).put("title", e.title).put("url", e.url)
        .put("description", e.description).put("note", e.content).put("siteName", e.siteName)
        // Only a web address is kept. A path to a file inside this app means nothing on another device.
        .put("thumbnailUrl", e.thumbnailUri?.takeIf { it.startsWith("http", ignoreCase = true) })
        .put("mimeType", e.mimeType).put("attachmentName", e.localUri?.substringAfterLast('/'))
        .put("metadataStatus", e.metadataStatus.name)
        .put("favorite", e.isFavorite).put("archived", e.isArchived).put("inbox", e.isInbox)
        .put("lastOpenedAt", e.lastOpenedAt).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
        .put("readStatus", e.readStatus.name).put("queuedAt", e.queuedAt)

    fun collection(c: CollectionEntity): JSONObject = JSONObject()
        .put("id", c.id).put("name", c.name).put("description", c.description).put("color", c.colorHex)
        .put("icon", c.iconName).put("sortOrder", c.sortOrder).put("createdAt", c.createdAt).put("updatedAt", c.updatedAt)

    fun tag(t: TagEntity): JSONObject = JSONObject().put("id", t.id).put("name", t.name).put("createdAt", t.createdAt)

    fun itemCollection(r: ItemCollectionCrossRef): JSONObject =
        JSONObject().put("itemId", r.itemId).put("collectionId", r.collectionId).put("addedAt", r.addedAt)

    fun itemTag(r: ItemTagCrossRef): JSONObject = JSONObject().put("itemId", r.itemId).put("tagId", r.tagId)

    fun reminder(r: ReminderEntity): JSONObject = JSONObject()
        .put("id", r.id).put("itemId", r.itemId).put("remindAt", r.remindAt).put("done", r.isDone).put("createdAt", r.createdAt)
}

/** RFC 4180 cells. Text that a spreadsheet would run as a formula gets a leading apostrophe. */
object Csv {
    val HEADER = listOf(
        "id", "type", "title", "url", "domain", "site", "description", "note", "favorite", "archived", "in_inbox",
        "collections", "tags", "saved_at", "updated_at", "last_opened_at", "reminder_at", "attachment_name", "reading_status",
    )

    fun cell(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        val safe = if (value[0] in "=+-@\t\r") "'$value" else value
        val needsQuotes = safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || safe.first() == ' ' || safe.last() == ' '
        return if (needsQuotes) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    /** Numbers and dates are written as they are: they never start with a formula character. */
    private fun raw(value: String?) = value.orEmpty()

    fun row(cells: List<String?>) = cells.joinToString(",") { cell(it) } + "\r\n"

    fun itemRow(e: SavedItemEntity, collections: List<String>, tags: List<String>, reminderAt: Long?): String = listOf(
        cell(e.id), raw(e.type.name), cell(e.title), cell(e.url), cell(e.domain), cell(e.siteName), cell(e.description), cell(e.content),
        raw(e.isFavorite.toString()), raw(e.isArchived.toString()), raw(e.isInbox.toString()),
        cell(collections.joinToString("; ")), cell(tags.joinToString("; ")),
        raw(iso(e.createdAt)), raw(iso(e.updatedAt)), raw(e.lastOpenedAt?.let(::iso)), raw(reminderAt?.let(::iso)),
        cell(e.localUri?.substringAfterLast('/')), raw(e.readStatus.name),
    ).joinToString(",") + "\r\n"

    private fun iso(millis: Long) = Instant.ofEpochMilli(millis).toString()
}
