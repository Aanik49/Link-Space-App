package com.linkspace.app.domain.library

import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.LibraryItem

enum class ContentFilter(val itemTypes: Set<ItemType>?) {
    ALL(null),
    LINKS(setOf(ItemType.LINK, ItemType.SOCIAL)),
    VIDEOS(setOf(ItemType.YOUTUBE)),
    IMAGES(setOf(ItemType.IMAGE)),
    ARTICLES(setOf(ItemType.ARTICLE)),
    PDFS(setOf(ItemType.PDF)),
    NOTES(setOf(ItemType.NOTE));

    fun matches(type: ItemType) = itemTypes == null || type in itemTypes
}

enum class SortOrder { RECENTLY_SAVED, OLDEST, ALPHABETICAL, RECENTLY_OPENED, RECENTLY_MODIFIED }

/** Search, filter and sort over items already in memory. Personal libraries are small enough for this. */
object LibraryQuery {
    fun apply(items: List<LibraryItem>, query: String, filter: ContentFilter, sort: SortOrder): List<LibraryItem> {
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val filtered = items.filter { filter.matches(it.item.type) && terms.all { term -> matches(it, term) } }
        return when (sort) {
            SortOrder.RECENTLY_SAVED -> filtered.sortedByDescending { it.item.createdAt }
            SortOrder.OLDEST -> filtered.sortedBy { it.item.createdAt }
            SortOrder.ALPHABETICAL -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.item.title })
            // Items never opened go last, newest saved first among them.
            SortOrder.RECENTLY_OPENED -> filtered.sortedWith(
                compareByDescending<LibraryItem> { it.item.lastOpenedAt ?: Long.MIN_VALUE }.thenByDescending { it.item.createdAt },
            )
            SortOrder.RECENTLY_MODIFIED -> filtered.sortedByDescending { it.item.updatedAt }
        }
    }

    /** Every term must appear somewhere in the item's text, tags or collection names. */
    private fun matches(item: LibraryItem, term: String): Boolean {
        val i = item.item
        return listOfNotNull(i.title, i.url, i.domain, i.siteName, i.description, i.note).any { it.contains(term, ignoreCase = true) } ||
            item.tags.any { it.contains(term, ignoreCase = true) } ||
            item.collections.any { it.name.contains(term, ignoreCase = true) }
    }
}
