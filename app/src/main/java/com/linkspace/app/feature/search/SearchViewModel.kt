package com.linkspace.app.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.data.local.dao.DomainCount
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.SearchRepository
import com.linkspace.app.data.repository.SmartListRepository
import com.linkspace.app.domain.library.OlderThan
import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.domain.library.ArchiveFilter
import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.DateRange
import com.linkspace.app.domain.library.SearchFilters
import com.linkspace.app.domain.library.SearchRequest
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.ViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchStatus { Loading, Ready, Error }

data class SearchUiState(
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    val sort: SortOrder = SortOrder.RECENTLY_SAVED,
    val status: SearchStatus = SearchStatus.Loading,
    val items: List<LibraryItem> = emptyList(),
    /** Every match, not just the window on screen. */
    val count: Int = 0,
    val viewMode: ViewMode = ViewMode.GRID,
    val collections: List<CollectionSummary> = emptyList(),
    val tagNames: List<String> = emptyList(),
    val domains: List<DomainCount> = emptyList(),
) {
    /** With nothing typed and no filter, the screen offers suggestions instead of listing the whole library. */
    val hasCriteria get() = query.isNotBlank() || filters.activeCount > 0
}

private data class Lookups(val collections: List<CollectionSummary>, val tags: List<String>, val domains: List<DomainCount>, val view: ViewMode)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val search: SearchRepository,
    library: LibraryRepository,
    private val preferences: UserPreferencesRepository,
    private val smartLists: SmartListRepository,
) : ViewModel() {
    // The text survives process death. Filters and sort live as long as the screen's back-stack entry.
    private val query = handle.getStateFlow(KEY_QUERY, "")
    private val filters = MutableStateFlow(SearchFilters())
    private val sort = MutableStateFlow(SortOrder.RECENTLY_SAVED)
    private val limit = MutableStateFlow(SearchRequest.PAGE)
    private val retry = MutableStateFlow(0)

    init {
        // Opened from a smart list on Home: replay its saved search. A list deleted meanwhile just opens an empty search.
        handle.get<String>(ARG_LIST)?.takeIf { it.isNotEmpty() }?.let { id ->
            viewModelScope.launch {
                smartLists.get(id)?.let { l ->
                    handle[KEY_QUERY] = l.query
                    filters.value = l.filters
                    sort.value = l.sort
                }
            }
        }
    }

    private val request = combine(query.debounce(DEBOUNCE_MS), filters, sort, limit) { q, f, s, l -> SearchRequest(q, f, s, l) }
        .distinctUntilChanged()

    private data class Results(val status: SearchStatus, val items: List<LibraryItem>, val count: Int)

    private val results = combine(retry, request) { _, r -> r }.flatMapLatest { r ->
        combine(search.observe(r), search.observeCount(r)) { items, count -> Results(SearchStatus.Ready, items, count) }
            .catch { emit(Results(SearchStatus.Error, emptyList(), 0)) }
    }

    private val lookups = combine(
        library.observeCollections(), library.observeTagNames(), search.observeDomains(), preferences.preferences.map { it.viewMode },
    ) { c, t, d, v -> Lookups(c, t, d, v) }

    val state: StateFlow<SearchUiState> = combine(query, filters, sort, results, lookups) { q, f, s, r, l ->
        SearchUiState(q, f, s, r.status, r.items, r.count, l.view, l.collections, l.tags, l.domains)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query = handle.get<String>(KEY_QUERY).orEmpty()))

    fun setQuery(value: String) {
        handle[KEY_QUERY] = value.take(MAX_QUERY)
        limit.value = SearchRequest.PAGE
    }

    fun clearQuery() = setQuery("")

    fun setSort(order: SortOrder) { sort.value = order; limit.value = SearchRequest.PAGE }

    fun updateFilters(change: (SearchFilters) -> SearchFilters) {
        filters.update(change)
        limit.value = SearchRequest.PAGE
    }

    fun clearFilters() = updateFilters { SearchFilters() }

    fun toggleType(type: ContentFilter) = updateFilters { f -> f.copy(types = if (type in f.types) f.types - type else f.types + type) }
    fun toggleCollection(id: String) = updateFilters { f -> f.copy(collectionIds = if (id in f.collectionIds) f.collectionIds - id else f.collectionIds + id) }
    fun toggleTag(name: String) = updateFilters { f ->
        val key = name.lowercase()
        f.copy(tags = if (key in f.tags) f.tags - key else f.tags + key)
    }
    fun setFavoritesOnly(value: Boolean) = updateFilters { it.copy(favoritesOnly = value) }
    fun setArchive(value: ArchiveFilter) = updateFilters { it.copy(archive = value) }
    fun setDateRange(value: DateRange) = updateFilters { it.copy(dateRange = value) }
    fun setDomain(value: String?) = updateFilters { it.copy(domain = value) }
    fun toggleStatus(status: ReadStatus) = updateFilters { f -> f.copy(readStatuses = if (status in f.readStatuses) f.readStatuses - status else f.readStatuses + status) }
    fun setOlderThan(value: OlderThan) = updateFilters { it.copy(olderThan = value) }

    /** Saves what is on screen as a one-tap list on Home. */
    fun saveSmartList(name: String) {
        viewModelScope.launch { smartLists.save(name, query.value, filters.value, sort.value) }
    }

    /** Grows the window by one page when the list may hold more than it shows. */
    fun loadMore() {
        val s = state.value
        if (s.items.size >= limit.value && limit.value < SearchRequest.MAX_LIMIT && s.items.size < s.count) {
            limit.update { (it + SearchRequest.PAGE).coerceAtMost(SearchRequest.MAX_LIMIT) }
        }
    }

    fun toggleView() {
        val next = if (state.value.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID
        viewModelScope.launch { preferences.setViewMode(next) }
    }

    fun retry() = retry.update { it + 1 }

    private companion object {
        const val ARG_LIST = "list"
        const val KEY_QUERY = "q"
        const val MAX_QUERY = 200
        const val DEBOUNCE_MS = 200L
    }
}
