package com.linkspace.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.linkspace.app.core.util.newId
import com.linkspace.app.core.util.nowMillis
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.ReadStatus

@Entity(
    tableName = "saved_items",
    indices = [
        Index("createdAt"),
        Index("isFavorite"),
        Index("isInbox"),
        Index("lastOpenedAt"),
        Index("deletedAt"),
        Index("url"),
        Index("normalizedUrl"),
        Index("metadataStatus"),
        Index("updatedAt"),
        Index("domain"),
        Index("type"),
        Index("isArchived"),
    ],
)
data class SavedItemEntity(
    @PrimaryKey val id: String = newId(),
    val type: ItemType,
    val title: String,
    val url: String? = null,
    /** Duplicate-detection key derived from [url]. See UrlNormalizer. */
    val normalizedUrl: String? = null,
    /** Host without "www.", for display. */
    val domain: String? = null,
    val description: String? = null,
    /** Free text: note body, or the user's comment on a saved link. */
    val content: String? = null,
    val siteName: String? = null,
    val thumbnailUri: String? = null,
    /** Path of an imported file, relative to the app files directory (for example items/<id>/name.pdf). */
    val localUri: String? = null,
    val mimeType: String? = null,
    @ColumnInfo(defaultValue = "'NONE'") val metadataStatus: MetadataStatus = MetadataStatus.NONE,
    @ColumnInfo(defaultValue = "0") val metadataAttempts: Int = 0,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    /** True until the user sorts the item into a collection. */
    val isInbox: Boolean = true,
    val lastOpenedAt: Long? = null,
    val createdAt: Long = nowMillis(),
    val updatedAt: Long = createdAt,
    /** Set while the item is in the Trash. The row, its files and its memberships stay until it is deleted for good. */
    val deletedAt: Long? = null,
    /** Reading progress. Local to this device (not synced). */
    @ColumnInfo(defaultValue = "'UNREAD'") val readStatus: ReadStatus = ReadStatus.UNREAD,
    /** When the user put the item on the "Up next" list, or null. Local to this device (not synced). */
    val queuedAt: Long? = null,
)
