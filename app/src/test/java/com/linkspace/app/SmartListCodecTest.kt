package com.linkspace.app

import com.linkspace.app.data.local.search.SearchSql
import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.OlderThan
import com.linkspace.app.domain.library.SearchFilters
import com.linkspace.app.domain.library.SearchRequest
import com.linkspace.app.domain.library.SmartListCodec
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.ReadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartListCodecTest {
    private val full = SearchFilters(
        types = setOf(ContentFilter.VIDEOS), tags = setOf("x"), readStatuses = setOf(ReadStatus.UNREAD),
        olderThan = OlderThan.MONTH, favoritesOnly = true, domain = "youtu.be",
    )

    @Test
    fun roundTrip() {
        val list = SmartListCodec.decode("1", "Old videos", SmartListCodec.encode("cats", full, SortOrder.OLDEST))
        assertEquals(full, list.filters)
        assertEquals("cats", list.query)
        assertEquals(SortOrder.OLDEST, list.sort)
    }

    @Test
    fun badJsonGivesDefaults() {
        val list = SmartListCodec.decode("1", "x", "not json")
        assertEquals(SearchFilters(), list.filters)
        assertEquals("", list.query)
    }

    @Test
    fun sqlUsesStatusAndOlderThan() {
        val q = SearchSql.count(SearchRequest(filters = full), now = 100L * 86_400_000L)
        assertTrue(q.sql.contains("saved_items.readStatus IN (?)"))
        assertTrue(q.sql.contains("saved_items.createdAt < ?"))
        assertTrue(q.args.contains(70L * 86_400_000L))
        assertTrue(q.args.contains("UNREAD"))
    }
}
