package com.linkspace.app.domain.model

data class SavedItem(
    val id: String,
    val type: ItemType,
    val title: String,
    val url: String?,
    val domain: String?,
    val siteName: String?,
    val description: String?,
    val note: String?,
    val thumbnailUri: String?,
    /** Imported file path relative to the app files directory. */
    val localPath: String?,
    val mimeType: String?,
    val isFavorite: Boolean,
    val isArchived: Boolean,
    val metadataStatus: MetadataStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val lastOpenedAt: Long?,
    val readStatus: ReadStatus = ReadStatus.UNREAD,
    val queuedAt: Long? = null,
)

data class CollectionSummary(
    val id: String,
    val name: String,
    val itemCount: Int,
    val description: String? = null,
    val iconName: String? = null,
    val colorHex: String? = null,
    val coverPath: String? = null,
)

data class CollectionRef(val id: String, val name: String)

/** An item with the tags and collections it belongs to. */
data class LibraryItem(
    val item: SavedItem,
    val tags: List<String>,
    val collections: List<CollectionRef>,
)

data class ReminderInfo(val id: String, val remindAt: Long, val isDone: Boolean)

data class ItemDetail(val library: LibraryItem, val reminders: List<ReminderInfo>)

data class SmartCounts(val all: Int, val favorites: Int, val recent: Int, val unorganized: Int, val archived: Int)

/** Which slice of the library a screen shows. [key] is the navigation argument. */
sealed interface LibraryScope {
    val key: String

    data object All : LibraryScope { override val key = "all" }
    data object Favorites : LibraryScope { override val key = "favorites" }
    data object Recent : LibraryScope { override val key = "recent" }
    data object Unorganized : LibraryScope { override val key = "unorganized" }
    data object Archived : LibraryScope { override val key = "archived" }
    data class Collection(val id: String) : LibraryScope { override val key = "collection:$id" }

    companion object {
        fun fromKey(key: String?): LibraryScope = when {
            key == null || key == "all" -> All
            key == "favorites" -> Favorites
            key == "recent" -> Recent
            key == "unorganized" -> Unorganized
            key == "archived" -> Archived
            key.startsWith("collection:") -> Collection(key.removePrefix("collection:"))
            else -> All
        }
    }
}


/** Everything needed to create one item. Ids are made up front so imported files can be named after them. */
data class NewItem(
    val id: String,
    val type: ItemType,
    val title: String,
    val url: String? = null,
    val normalizedUrl: String? = null,
    val domain: String? = null,
    val siteName: String? = null,
    val description: String? = null,
    val thumbnailUri: String? = null,
    val localPath: String? = null,
    val mimeType: String? = null,
    val content: String? = null,
    val metadataStatus: MetadataStatus = MetadataStatus.NONE,
)

data class SaveOptions(
    /** Empty means the item stays in the Inbox. */
    val collectionIds: Set<String> = emptySet(),
    val tags: List<String> = emptyList(),
    val note: String? = null,
    val favorite: Boolean = false,
)

/** An open reminder with the item it belongs to. */
data class ReminderEntry(val reminderId: String, val remindAt: Long, val item: SavedItem)
