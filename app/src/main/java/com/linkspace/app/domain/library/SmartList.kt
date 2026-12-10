package com.linkspace.app.domain.library

import com.linkspace.app.domain.model.ReadStatus
import org.json.JSONArray
import org.json.JSONObject

/** A saved search: the query text, every filter and the sort, replayed with one tap. */
data class SmartList(val id: String, val name: String, val query: String, val filters: SearchFilters, val sort: SortOrder)

/** Stores the criteria as JSON so a new filter never needs a table change. Unknown or bad values fall back to defaults. */
object SmartListCodec {
    fun encode(query: String, filters: SearchFilters, sort: SortOrder): String = JSONObject()
        .put("q", query)
        .put("sort", sort.name)
        .put("types", JSONArray(filters.types.map { it.name }))
        .put("collections", JSONArray(filters.collectionIds.toList()))
        .put("tags", JSONArray(filters.tags.toList()))
        .put("favorites", filters.favoritesOnly)
        .put("archive", filters.archive.name)
        .put("date", filters.dateRange.name)
        .put("older", filters.olderThan.name)
        .put("status", JSONArray(filters.readStatuses.map { it.name }))
        .put("domain", filters.domain ?: JSONObject.NULL)
        .toString()

    fun decode(id: String, name: String, criteria: String): SmartList {
        val o = runCatching { JSONObject(criteria) }.getOrDefault(JSONObject())
        val filters = SearchFilters(
            types = o.names("types").mapNotNull { n -> ContentFilter.entries.firstOrNull { it.name == n } }.toSet(),
            collectionIds = o.names("collections").toSet(),
            tags = o.names("tags").toSet(),
            favoritesOnly = o.optBoolean("favorites"),
            archive = o.enumOf("archive", ArchiveFilter.EXCLUDE),
            dateRange = o.enumOf("date", DateRange.ANY),
            olderThan = o.enumOf("older", OlderThan.ANY),
            readStatuses = o.names("status").map { ReadStatus.fromName(it) }.toSet(),
            domain = if (o.isNull("domain")) null else o.optString("domain").ifBlank { null },
        )
        return SmartList(id, name, o.optString("q"), filters, o.enumOf("sort", SortOrder.RECENTLY_SAVED))
    }

    private fun JSONObject.names(key: String): List<String> =
        optJSONArray(key)?.let { a -> List(a.length()) { a.optString(it) }.filter { it.isNotEmpty() } }.orEmpty()

    private inline fun <reified E : Enum<E>> JSONObject.enumOf(key: String, default: E): E =
        enumValues<E>().firstOrNull { it.name == optString(key) } ?: default
}
