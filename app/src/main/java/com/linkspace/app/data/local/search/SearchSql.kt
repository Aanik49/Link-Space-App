package com.linkspace.app.data.local.search

import com.linkspace.app.domain.library.ArchiveFilter
import com.linkspace.app.domain.library.SearchRequest
import com.linkspace.app.domain.library.SortOrder

class SqlQuery(val sql: String, val args: List<Any>)

/**
 * Builds the one search query. Values are always bound as arguments, never put in the SQL text.
 * Every search word must match somewhere (title, link, domain, site, description, note, a tag or a collection name).
 * LIKE with a leading wildcard cannot use an index, so the other filters narrow the rows first.
 */
object SearchSql {
    private const val MAX_TERMS = 8
    private const val MAX_TERM_LENGTH = 64
    private const val DAY_MILLIS = 86_400_000L

    fun list(request: SearchRequest, now: Long): SqlQuery {
        val where = where(request, now)
        val limit = request.limit.coerceIn(1, SearchRequest.MAX_LIMIT)
        return SqlQuery(
            "SELECT * FROM saved_items WHERE ${where.sql} ORDER BY ${orderBy(request.sort)} LIMIT ?",
            where.args + limit,
        )
    }

    fun count(request: SearchRequest, now: Long): SqlQuery {
        val where = where(request, now)
        return SqlQuery("SELECT COUNT(*) FROM saved_items WHERE ${where.sql}", where.args)
    }

    fun terms(query: String): List<String> =
        query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(MAX_TERMS).map { it.take(MAX_TERM_LENGTH) }

    fun escapeLike(raw: String): String = raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun where(request: SearchRequest, now: Long): SqlQuery {
        val clauses = mutableListOf("saved_items.deletedAt IS NULL")
        val args = mutableListOf<Any>()
        val f = request.filters

        when (f.archive) {
            ArchiveFilter.EXCLUDE -> clauses += "saved_items.isArchived = 0"
            ArchiveFilter.ONLY -> clauses += "saved_items.isArchived = 1"
            ArchiveFilter.INCLUDE -> Unit
        }
        if (f.favoritesOnly) clauses += "saved_items.isFavorite = 1"

        val typeNames = f.types.flatMap { it.itemTypes.orEmpty() }.map { it.name }.distinct()
        if (typeNames.isNotEmpty()) {
            clauses += "saved_items.type IN (${placeholders(typeNames.size)})"
            args.addAll(typeNames)
        }
        f.dateRange.days?.let {
            clauses += "saved_items.createdAt >= ?"
            args += now - it * DAY_MILLIS
        }
        f.olderThan.days?.let {
            clauses += "saved_items.createdAt < ?"
            args += now - it * DAY_MILLIS
        }
        if (f.readStatuses.isNotEmpty()) {
            clauses += "saved_items.readStatus IN (${placeholders(f.readStatuses.size)})"
            args.addAll(f.readStatuses.map { it.name })
        }
        f.domain?.let {
            clauses += "saved_items.domain = ?"
            args += it.lowercase()
        }
        if (f.collectionIds.isNotEmpty()) {
            clauses += "EXISTS (SELECT 1 FROM item_collection fc WHERE fc.itemId = saved_items.id AND fc.collectionId IN (${placeholders(f.collectionIds.size)}))"
            args.addAll(f.collectionIds)
        }
        if (f.tags.isNotEmpty()) {
            val names = f.tags.map { it.trim().lowercase() }
            clauses += "(SELECT COUNT(DISTINCT ft.id) FROM item_tag fit INNER JOIN tags ft ON ft.id = fit.tagId " +
                "WHERE fit.itemId = saved_items.id AND ft.normalizedName IN (${placeholders(names.size)})) = ?"
            args.addAll(names)
            args += names.size
        }

        for (term in terms(request.query)) {
            val like = "%${escapeLike(term)}%"
            clauses += "(" + listOf("title", "url", "domain", "siteName", "description", "content")
                .joinToString(" OR ") { "saved_items.$it LIKE ? ESCAPE '\\'" } +
                " OR EXISTS (SELECT 1 FROM item_tag st INNER JOIN tags stt ON stt.id = st.tagId WHERE st.itemId = saved_items.id AND stt.name LIKE ? ESCAPE '\\')" +
                " OR EXISTS (SELECT 1 FROM item_collection sc INNER JOIN collections scc ON scc.id = sc.collectionId WHERE sc.itemId = saved_items.id AND scc.deletedAt IS NULL AND scc.name LIKE ? ESCAPE '\\'))"
            repeat(8) { args += like }
        }
        return SqlQuery(clauses.joinToString(" AND "), args)
    }

    // id breaks ties so rows never swap places between two reads.
    private fun orderBy(sort: SortOrder) = when (sort) {
        SortOrder.RECENTLY_SAVED -> "saved_items.createdAt DESC, saved_items.id"
        SortOrder.OLDEST -> "saved_items.createdAt ASC, saved_items.id"
        SortOrder.ALPHABETICAL -> "saved_items.title COLLATE NOCASE ASC, saved_items.id"
        SortOrder.RECENTLY_OPENED -> "(saved_items.lastOpenedAt IS NULL), saved_items.lastOpenedAt DESC, saved_items.id"
        SortOrder.RECENTLY_MODIFIED -> "saved_items.updatedAt DESC, saved_items.id"
    }

    private fun placeholders(n: Int) = List(n) { "?" }.joinToString(",")
}
