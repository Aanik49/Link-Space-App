package com.linkspace.app.feature.browser

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.ItemRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.data.repository.SaveRepository
import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.LibraryQuery
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.domain.model.ViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class BrowserStatus { Loading, Ready, Error }

data class BrowserState(
    val scope: LibraryScope,
    val status: BrowserStatus = BrowserStatus.Loading,
    /** Items in this scope before search and filter. Tells "empty" apart from "no results". */
    val total: Int = 0,
    val items: List<LibraryItem> = emptyList(),
    val query: String = "",
    val filter: ContentFilter = ContentFilter.ALL,
    val sort: SortOrder = SortOrder.RECENTLY_SAVED,
    val viewMode: ViewMode = ViewMode.GRID,
    val selected: Set<String> = emptySet(),
    val collection: CollectionSummary? = null,
    val collectionGone: Boolean = false,
    val allCollections: List<CollectionSummary> = emptyList(),
    val tagNames: List<String> = emptyList(),
) {
    val selecting get() = selected.isNotEmpty()
}

private sealed interface Data {
    data object Loading : Data
    data object Error : Data
    data class Items(val items: List<LibraryItem>) : Data
}

private data class Controls(val query: String, val filter: ContentFilter, val sort: SortOrder, val selected: Set<String>)
private data class Extras(val viewMode: ViewMode, val collection: CollectionSummary?, val all: List<CollectionSummary>, val tags: List<String>)

/** One screen model for every list of items: Inbox, smart collections and user collections. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BrowserViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val library: LibraryRepository,
    private val items: ItemRepository,
    private val collections: CollectionRepository,
    private val saveRepository: SaveRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {
    val scope: LibraryScope = LibraryScope.fromKey(handle.get<String>("scope"))

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(ContentFilter.ALL)
    private val sort = MutableStateFlow(SortOrder.RECENTLY_SAVED)
    private val selected = MutableStateFlow<Set<String>>(emptySet())
    private val retryTrigger = MutableStateFlow(0)

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    /** String resources for one-off errors (shown as a toast). */
    val messages = _messages.asSharedFlow()

    private val data = retryTrigger.flatMapLatest {
        library.observeLibrary(scope)
            .map<List<LibraryItem>, Data> { Data.Items(it) }
            .onStart { emit(Data.Loading) }
            .catch { emit(Data.Error) }
    }

    private val controls = combine(query, filter, sort, selected) { q, f, s, sel -> Controls(q, f, s, sel) }

    private val extras = combine(
        preferences.preferences.map { it.viewMode },
        if (scope is LibraryScope.Collection) library.observeCollection(scope.id) else flowOf(null),
        library.observeCollections(),
        library.observeTagNames(),
    ) { v, c, all, tags -> Extras(v, c, all, tags) }

    val state: StateFlow<BrowserState> = combine(data, controls, extras) { d, c, e ->
        val all = (d as? Data.Items)?.items.orEmpty()
        BrowserState(
            scope = scope,
            status = when (d) {
                Data.Loading -> BrowserStatus.Loading
                Data.Error -> BrowserStatus.Error
                is Data.Items -> BrowserStatus.Ready
            },
            total = all.size,
            items = LibraryQuery.apply(all, c.query, c.filter, c.sort),
            query = c.query,
            filter = c.filter,
            sort = c.sort,
            viewMode = e.viewMode,
            // Items that were deleted or moved away drop out of the selection.
            selected = c.selected intersect all.map { it.item.id }.toSet(),
            collection = e.collection,
            collectionGone = scope is LibraryScope.Collection && d is Data.Items && e.collection == null,
            allCollections = e.all,
            tagNames = e.tags,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserState(scope))

    fun retry() = retryTrigger.update { it + 1 }
    fun setQuery(value: String) { query.value = value.take(200) }
    fun setFilter(value: ContentFilter) { filter.value = value }
    fun setSort(value: SortOrder) { sort.value = value }

    fun toggleViewMode() {
        val next = if (state.value.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID
        viewModelScope.launch { preferences.setViewMode(next) }
    }

    // ---- selection -------------------------------------------------------------------------

    fun toggleSelected(id: String) = selected.update { if (id in it) it - id else it + id }
    fun startSelection(id: String) = selected.update { it + id }
    fun clearSelection() { selected.value = emptySet() }
    fun selectAllVisible() { selected.value = state.value.items.map { it.item.id }.toSet() }

    // ---- item actions ----------------------------------------------------------------------

    fun setFavorite(ids: Collection<String>, value: Boolean) = guarded { items.setFavorite(ids, value) }.also { clearSelection() }
    fun setArchived(ids: Collection<String>, value: Boolean) = guarded { items.setArchived(ids, value) }.also { clearSelection() }
    /** Moves the items to the Trash. The app offers Undo. */
    fun delete(ids: Collection<String>) = guarded { items.moveToTrash(ids) }.also { clearSelection() }
    fun setReadStatus(ids: Collection<String>, status: com.linkspace.app.domain.model.ReadStatus) = guarded { items.setReadStatus(ids, status) }.also { clearSelection() }
    fun setQueued(ids: Collection<String>, queued: Boolean) = guarded { items.setQueued(ids, queued) }.also { clearSelection() }
    fun addToCollections(ids: Collection<String>, collectionIds: Collection<String>) =
        guarded { items.addToCollections(ids, collectionIds) }.also { clearSelection() }
    fun removeFromThisCollection(ids: Collection<String>) {
        val id = (scope as? LibraryScope.Collection)?.id ?: return
        guarded { items.removeFromCollection(ids, id) }
        clearSelection()
    }
    fun updateTags(ids: Collection<String>, add: List<String>, remove: List<String>) {
        guarded {
            if (add.isNotEmpty()) items.addTags(ids, add)
            if (remove.isNotEmpty()) items.removeTags(ids, remove)
        }
        clearSelection()
    }
    fun markOpened(id: String) = guarded { items.markOpened(id) }

    fun createCollection(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val id = runCatching { saveRepository.createCollection(name) }.getOrNull()
            if (id != null) onCreated(id) else _messages.tryEmit(R.string.action_failed)
        }
    }

    // ---- collection actions (only meaningful in a collection scope) -------------------------

    fun updateCollection(draft: CollectionDraft, onResult: (CollectionResult) -> Unit) {
        val id = (scope as? LibraryScope.Collection)?.id ?: return
        viewModelScope.launch {
            val result = try {
                collections.update(id, draft)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _messages.tryEmit(R.string.collection_save_failed)
                CollectionResult.InvalidName
            }
            onResult(result)
        }
    }

    fun deleteCollection(onDone: () -> Unit) {
        val id = (scope as? LibraryScope.Collection)?.id ?: return
        viewModelScope.launch {
            try {
                collections.delete(id)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _messages.tryEmit(R.string.action_failed)
            }
        }
    }

    fun importCover(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch { onResult(collections.importCover(uri)) }
    }

    fun discardCover(path: String) {
        viewModelScope.launch { collections.discardCover(path) }
    }

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _messages.tryEmit(R.string.action_failed)
            }
        }
    }
}
