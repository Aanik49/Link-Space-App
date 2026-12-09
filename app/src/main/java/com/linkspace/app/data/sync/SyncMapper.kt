package com.linkspace.app.data.sync

import com.linkspace.app.data.local.entity.CollectionEntity
import com.linkspace.app.data.local.entity.ReminderEntity
import com.linkspace.app.data.local.entity.SavedItemEntity
import com.linkspace.app.data.local.entity.TagEntity
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.sync.RemoteDoc

/** Room rows to Firestore documents and back. Only plain values go into a document: no binary data. */
object SyncMapper {
    const val SCHEMA = 1L

    class Attachment(val path: String, val name: String, val mimeType: String?, val size: Long)

    fun itemDoc(e: SavedItemEntity, collectionIds: List<String>, tagIds: List<String>, attachment: Attachment?): RemoteDoc =
        RemoteDoc(
            id = e.id, updatedAt = e.updatedAt, deletedAt = e.deletedAt,
            fields = mapOf(
                "id" to e.id, "schemaVersion" to SCHEMA,
                "title" to e.title, "url" to e.url, "normalizedUrl" to e.normalizedUrl, "description" to e.description,
                "contentType" to e.type.name, "sourceDomain" to e.domain, "sourceApp" to e.siteName,
                "personalNote" to e.content, "isFavorite" to e.isFavorite, "isArchived" to e.isArchived, "isInbox" to e.isInbox,
                "collectionIds" to collectionIds, "tagIds" to tagIds,
                "savedAt" to e.createdAt, "updatedAt" to e.updatedAt, "lastOpenedAt" to e.lastOpenedAt, "deletedAt" to e.deletedAt,
                // A web thumbnail is just a link; it is fetched again, never copied.
                "thumbnailUrl" to e.thumbnailUri, "mimeType" to e.mimeType,
                "attachmentPath" to attachment?.path, "attachmentName" to attachment?.name, "attachmentSize" to attachment?.size,
            ),
        )

    fun tombstone(id: String, now: Long) = RemoteDoc(id, now, now, mapOf("id" to id, "schemaVersion" to SCHEMA, "updatedAt" to now, "deletedAt" to now))

    fun collectionDoc(e: CollectionEntity) = RemoteDoc(
        e.id, e.updatedAt, e.deletedAt,
        mapOf(
            "id" to e.id, "schemaVersion" to SCHEMA, "name" to e.name, "description" to e.description, "colorHex" to e.colorHex,
            "iconName" to e.iconName, "sortOrder" to e.sortOrder.toLong(), "createdAt" to e.createdAt, "updatedAt" to e.updatedAt, "deletedAt" to e.deletedAt,
        ),
    )

    fun tagDoc(e: TagEntity) = RemoteDoc(
        e.id, e.createdAt, null,
        mapOf("id" to e.id, "schemaVersion" to SCHEMA, "name" to e.name, "normalizedName" to e.normalizedName, "createdAt" to e.createdAt, "updatedAt" to e.createdAt, "deletedAt" to null),
    )

    fun reminderDoc(e: ReminderEntity) = RemoteDoc(
        e.id, e.updatedAt, null,
        mapOf(
            "id" to e.id, "schemaVersion" to SCHEMA, "itemId" to e.itemId, "remindAt" to e.remindAt, "isDone" to e.isDone,
            "notifiedAt" to e.notifiedAt, "createdAt" to e.createdAt, "updatedAt" to e.updatedAt, "deletedAt" to null,
        ),
    )

    private fun Map<String, Any?>.str(k: String) = this[k] as? String
    private fun Map<String, Any?>.lng(k: String) = (this[k] as? Number)?.toLong()
    private fun Map<String, Any?>.bool(k: String) = this[k] as? Boolean ?: false

    @Suppress("UNCHECKED_CAST")
    fun ids(doc: RemoteDoc, key: String): List<String> = (doc.fields[key] as? List<Any?>)?.filterIsInstance<String>().orEmpty()

    /** [localUri] is where the attached file will live on this device, or null when the item has none. */
    fun item(doc: RemoteDoc, localUri: String?): SavedItemEntity {
        val f = doc.fields
        val type = f.str("contentType")?.let { n -> ItemType.entries.firstOrNull { it.name == n } } ?: ItemType.LINK
        val created = f.lng("savedAt") ?: doc.updatedAt
        return SavedItemEntity(
            id = doc.id, type = type, title = f.str("title").orEmpty(), url = f.str("url"), normalizedUrl = f.str("normalizedUrl"),
            domain = f.str("sourceDomain"), description = f.str("description"), content = f.str("personalNote"), siteName = f.str("sourceApp"),
            thumbnailUri = f.str("thumbnailUrl"), localUri = localUri, mimeType = f.str("mimeType"),
            metadataStatus = MetadataStatus.NONE, isFavorite = f.bool("isFavorite"), isArchived = f.bool("isArchived"),
            isInbox = f["isInbox"] as? Boolean ?: true, lastOpenedAt = f.lng("lastOpenedAt"), createdAt = created, updatedAt = doc.updatedAt, deletedAt = null,
        )
    }

    fun collection(doc: RemoteDoc): CollectionEntity {
        val f = doc.fields
        return CollectionEntity(
            id = doc.id, name = f.str("name").orEmpty(), description = f.str("description"), colorHex = f.str("colorHex"), iconName = f.str("iconName"),
            sortOrder = (f.lng("sortOrder") ?: 0).toInt(), createdAt = f.lng("createdAt") ?: doc.updatedAt, updatedAt = doc.updatedAt, deletedAt = doc.deletedAt,
        )
    }

    fun tag(doc: RemoteDoc): TagEntity {
        val f = doc.fields
        val name = f.str("name").orEmpty()
        return TagEntity(id = doc.id, name = name, normalizedName = f.str("normalizedName") ?: name.trim().lowercase(), createdAt = f.lng("createdAt") ?: doc.updatedAt)
    }

    fun reminder(doc: RemoteDoc): ReminderEntity {
        val f = doc.fields
        return ReminderEntity(
            id = doc.id, itemId = f.str("itemId").orEmpty(), remindAt = f.lng("remindAt") ?: 0, isDone = f.bool("isDone"),
            notifiedAt = f.lng("notifiedAt"), createdAt = f.lng("createdAt") ?: doc.updatedAt, updatedAt = doc.updatedAt,
        )
    }

    fun attachment(doc: RemoteDoc): Attachment? {
        val path = doc.fields.str("attachmentPath") ?: return null
        return Attachment(path, doc.fields.str("attachmentName") ?: return null, doc.fields.str("mimeType"), doc.fields.lng("attachmentSize") ?: 0)
    }
}
