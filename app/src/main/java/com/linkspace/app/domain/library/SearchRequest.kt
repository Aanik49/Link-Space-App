package com.linkspace.app.domain.library

enum class ArchiveFilter { EXCLUDE, INCLUDE, ONLY }

enum class DateRange(val days: Int?) { ANY(null), WEEK(7), MONTH(30), YEAR(365) }

/** Filters combine with AND. Within one filter: types and collections match ANY, tags must ALL match. */
data class SearchFilters(
    val types: Set<ContentFilter> = emptySet(),
    val collectionIds: Set<String> = emptySet(),
    /** Lower-cased tag names. */
    val tags: Set<String> = emptySet(),
    val favoritesOnly: Boolean = false,
    val archive: ArchiveFilter = ArchiveFilter.EXCLUDE,
    val dateRange: DateRange = DateRange.ANY,
    val domain: String? = null,
) {
    val activeCount: Int
        get() = listOf(
            types.isNotEmpty(), collectionIds.isNotEmpty(), tags.isNotEmpty(), favoritesOnly,
            archive != ArchiveFilter.EXCLUDE, dateRange != DateRange.ANY, domain != null,
        ).count { it }
}

data class SearchRequest(
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    val sort: SortOrder = SortOrder.RECENTLY_SAVED,
    /** Size of the window shown. It grows as the user scrolls, so memory stays bounded. */
    val limit: Int = SearchRequest.PAGE,
) {
    companion object {
        const val PAGE = 60
        const val MAX_LIMIT = 900
    }
}
