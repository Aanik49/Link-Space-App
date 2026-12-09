package com.linkspace.app.library

import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.LibraryQuery
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.CollectionRef
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.SavedItem
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryQueryTest {
    private fun item(
        id: String,
        title: String,
        type: ItemType = ItemType.LINK,
        created: Long = 0,
        updated: Long = 0,
        opened: Long? = null,
        domain: String? = null,
        note: String? = null,
        tags: List<String> = emptyList(),
        collections: List<String> = emptyList(),
    ) = LibraryItem(
        SavedItem(id, type, title, null, domain, null, null, note, null, null, null, false, false, MetadataStatus.NONE, created, updated, opened),
        tags,
        collections.map { CollectionRef("c-$it", it) },
    )

    private val all = listOf(
        item("1", "Banana bread", ItemType.ARTICLE, created = 10, updated = 50, domain = "food.com", tags = listOf("baking")),
        item("2", "apple pie", ItemType.PDF, created = 20, updated = 40, opened = 5, collections = listOf("Recipes")),
        item("3", "Cherry video", ItemType.YOUTUBE, created = 30, updated = 60, opened = 9, note = "watch later"),
        item("4", "Doc scan", ItemType.IMAGE, created = 40, updated = 10),
        item("5", "Social post", ItemType.SOCIAL, created = 50, updated = 20),
        item("6", "Idea", ItemType.NOTE, created = 60, updated = 30),
    )

    private fun ids(query: String = "", filter: ContentFilter = ContentFilter.ALL, sort: SortOrder = SortOrder.RECENTLY_SAVED) =
        LibraryQuery.apply(all, query, filter, sort).map { it.item.id }

    @Test fun recentlySaved_newestFirst() = assertEquals(listOf("6", "5", "4", "3", "2", "1"), ids())
    @Test fun oldest_oldestFirst() = assertEquals(listOf("1", "2", "3", "4", "5", "6"), ids(sort = SortOrder.OLDEST))
    @Test fun alphabetical_ignoresCase() = assertEquals(listOf("2", "1", "3", "4", "6", "5"), ids(sort = SortOrder.ALPHABETICAL))
    @Test fun recentlyModified() = assertEquals(listOf("3", "1", "2", "6", "5", "4"), ids(sort = SortOrder.RECENTLY_MODIFIED))
    @Test fun recentlyOpened_neverOpenedLast() = assertEquals(listOf("3", "2"), ids(sort = SortOrder.RECENTLY_OPENED).take(2))

    @Test fun filter_linksIncludeSocial() = assertEquals(listOf("5"), ids(filter = ContentFilter.LINKS))
    @Test fun filter_videos() = assertEquals(listOf("3"), ids(filter = ContentFilter.VIDEOS))
    @Test fun filter_articles() = assertEquals(listOf("1"), ids(filter = ContentFilter.ARTICLES))
    @Test fun filter_pdfsImagesNotes() {
        assertEquals(listOf("2"), ids(filter = ContentFilter.PDFS))
        assertEquals(listOf("4"), ids(filter = ContentFilter.IMAGES))
        assertEquals(listOf("6"), ids(filter = ContentFilter.NOTES))
    }

    @Test fun search_matchesTitleCaseInsensitive() = assertEquals(listOf("2"), ids("APPLE"))
    @Test fun search_matchesTagCollectionNoteDomain() {
        assertEquals(listOf("1"), ids("baking"))
        assertEquals(listOf("2"), ids("recipes"))
        assertEquals(listOf("3"), ids("later"))
        assertEquals(listOf("1"), ids("food.com"))
    }
    @Test fun search_allTermsMustMatch() {
        assertEquals(listOf("1"), ids("banana baking"))
        assertEquals(emptyList<String>(), ids("banana recipes"))
    }
    @Test fun search_blankReturnsAll() = assertEquals(6, ids("   ").size)
    @Test fun searchAndFilterCombine() = assertEquals(emptyList<String>(), ids("banana", ContentFilter.PDFS))

    @Test fun scopeKeys_roundTrip() {
        listOf(LibraryScope.All, LibraryScope.Favorites, LibraryScope.Recent, LibraryScope.Unorganized, LibraryScope.Archived, LibraryScope.Collection("abc-1"))
            .forEach { assertEquals(it, LibraryScope.fromKey(it.key)) }
    }
    @Test fun scopeKey_unknownFallsBackToAll() {
        assertEquals(LibraryScope.All, LibraryScope.fromKey(null))
        assertEquals(LibraryScope.All, LibraryScope.fromKey("nonsense"))
    }
}
