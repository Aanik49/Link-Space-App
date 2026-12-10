package com.linkspace.app.data.backup

import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus

/** The LinkSpace backup file. See IMPORT_EXPORT_FORMAT.md for the full description. */
object BackupFormat {
    const val FORMAT = "linkspace-backup"
    const val SCHEMA_VERSION = 1
    const val MIN_SUPPORTED_VERSION = 1

    /** A bigger file is refused before it is parsed (the whole file is held in memory). */
    const val MAX_BYTES = 25L * 1024 * 1024
    const val MAX_ITEMS = 100_000
    const val MAX_COLLECTIONS = 5_000
    const val MAX_TAGS = 20_000
    const val MAX_RELATIONS = 500_000

    const val MAX_TITLE = 500
    const val MAX_DESCRIPTION = 5_000
    const val MAX_NOTE = 100_000
    const val MAX_NAME = 200
    const val MAX_URL = 2048
    const val MAX_TIMESTAMP = 4_102_444_800_000L // 2100-01-01, anything later is a corrupt value

    val ID_PATTERN = Regex("^[A-Za-z0-9_-]{1,64}$")
    val MIME_PATTERN = Regex("^[a-z0-9][a-z0-9.+-]{0,60}/[a-z0-9][a-z0-9.+-]{0,60}$")
    val COLOR_PATTERN = Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$")
    val ICON_PATTERN = Regex("^[A-Za-z0-9_]{1,40}$")

    val LINK_TYPES = setOf(ItemType.LINK, ItemType.ARTICLE, ItemType.YOUTUBE, ItemType.SOCIAL)
    val FILE_TYPES = setOf(ItemType.IMAGE, ItemType.PDF, ItemType.FILE)
}

data class BItem(
    val id: String,
    val type: ItemType,
    val title: String,
    val url: String?,
    val normalizedUrl: String?,
    val domain: String?,
    val description: String?,
    val note: String?,
    val siteName: String?,
    val thumbnailUrl: String?,
    val mimeType: String?,
    val attachmentName: String?,
    val metadataStatus: MetadataStatus,
    val isFavorite: Boolean,
    val isArchived: Boolean,
    val isInbox: Boolean,
    val lastOpenedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val readStatus: com.linkspace.app.domain.model.ReadStatus = com.linkspace.app.domain.model.ReadStatus.UNREAD,
    val queuedAt: Long? = null,
) {
    /** The file this item had on the device it was exported from. Backups carry no file bytes. */
    val hadAttachment get() = type in BackupFormat.FILE_TYPES
}

data class BCollection(
    val id: String, val name: String, val description: String?, val colorHex: String?, val iconName: String?,
    val sortOrder: Int, val createdAt: Long, val updatedAt: Long,
)

data class BTag(val id: String, val name: String, val createdAt: Long)
data class BItemCollection(val itemId: String, val collectionId: String, val addedAt: Long)
data class BItemTag(val itemId: String, val tagId: String)
data class BReminder(val id: String, val itemId: String, val remindAt: Long, val isDone: Boolean, val createdAt: Long)

/** One record that could not be used, with the reason. Shown to the user; never dropped silently. */
data class Rejected(val section: String, val position: Int, val reason: String)

data class ParsedBackup(
    val schemaVersion: Int,
    val exportedAt: Long?,
    val appVersion: String?,
    val items: List<BItem>,
    val collections: List<BCollection>,
    val tags: List<BTag>,
    val itemCollections: List<BItemCollection>,
    val itemTags: List<BItemTag>,
    val reminders: List<BReminder>,
    val rejected: List<Rejected>,
    /** Field names this version does not know, for example "items.rating". Their values are not imported. */
    val ignoredFields: Set<String>,
    /** Optional values that were wrong or too long and were cleared or shortened. */
    val adjusted: Int,
    /** Links to a record that is not in the file. */
    val orphanRelations: Int,
    val migratedFrom: Int?,
)

enum class BackupProblem {
    /** Not JSON, not a LinkSpace backup, or cut short. */
    NOT_A_BACKUP,
    TOO_LARGE,
    BAD_ENCODING,
    NEWER_VERSION,
    UNSUPPORTED_VERSION,
    INCOMPLETE,
    TOO_MANY_RECORDS,
    UNREADABLE,
}

class BackupException(val problem: BackupProblem, detail: String? = null) : Exception(detail ?: problem.name)
