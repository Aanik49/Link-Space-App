package com.linkspace.app.revisit

import com.linkspace.app.data.local.search.SearchSql
import com.linkspace.app.domain.library.ArchiveFilter
import com.linkspace.app.domain.library.DateRange
import com.linkspace.app.domain.library.SearchFilters
import com.linkspace.app.domain.library.SearchRequest
import com.linkspace.app.domain.library.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSqlTest {
    private val now = 1_000_000_000_000L

    @Test fun userTextIsBoundNeverInlined() {
        val q = SearchSql.list(SearchRequest(query = "x'; DROP TABLE saved_items;--"), now)
        assertFalse(q.sql.contains("DROP"))
        assertTrue(q.args.any { it.toString().contains("DROP") })
    }

    @Test fun placeholdersMatchArguments() {
        val filters = SearchFilters(collectionIds = setOf("a", "b"), tags = setOf("kotlin", "android"), favoritesOnly = true, domain = "Example.com", dateRange = DateRange.WEEK)
        val q = SearchSql.list(SearchRequest(query = "hello world", filters = filters), now)
        assertEquals(q.sql.count { it == '?' }, q.args.size)
        assertTrue(q.args.contains("example.com"))
        assertTrue(q.args.contains(now - 7 * 86_400_000L))
    }

    @Test fun everyTermIsRequired() {
        val q = SearchSql.count(SearchRequest(query = "alpha beta"), now)
        assertEquals(2, Regex("saved_items.title LIKE").findAll(q.sql).count())
    }

    @Test fun likeWildcardsInInputAreEscaped() {
        assertEquals("100\\%\\_\\\\", SearchSql.escapeLike("100%_\\"))
        val q = SearchSql.list(SearchRequest(query = "50%"), now)
        assertTrue(q.args.contains("%50\\%%"))
    }

    @Test fun termsAreCapped() {
        assertEquals(8, SearchSql.terms("a b c d e f g h i j").size)
        assertEquals(64, SearchSql.terms("x".repeat(200)).single().length)
        assertTrue(SearchSql.terms("   ").isEmpty())
    }

    @Test fun archiveFilterModes() {
        fun sql(a: ArchiveFilter) = SearchSql.count(SearchRequest(filters = SearchFilters(archive = a)), now).sql
        assertTrue(sql(ArchiveFilter.EXCLUDE).contains("isArchived = 0"))
        assertTrue(sql(ArchiveFilter.ONLY).contains("isArchived = 1"))
        assertFalse(sql(ArchiveFilter.INCLUDE).contains("isArchived"))
    }

    @Test fun limitIsClampedBelowSqliteBindLimit() {
        val q = SearchSql.list(SearchRequest(limit = 100_000), now)
        assertEquals(SearchRequest.MAX_LIMIT, q.args.last())
    }

    @Test fun everySortOrderHasStableTieBreaker() {
        SortOrder.entries.forEach {
            val sql = SearchSql.list(SearchRequest(sort = it), now).sql
            assertTrue(it.name, sql.substringAfter("ORDER BY").contains("saved_items.id"))
        }
    }

    @Test fun activeFilterCount() {
        assertEquals(0, SearchFilters().activeCount)
        assertEquals(3, SearchFilters(favoritesOnly = true, domain = "a.com", archive = ArchiveFilter.ONLY).activeCount)
    }
}
