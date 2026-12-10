package com.linkspace.app.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.components.LsErrorState
import com.linkspace.app.core.designsystem.components.LsLoadingState
import com.linkspace.app.core.designsystem.components.LsSearchBar
import com.linkspace.app.core.designsystem.components.lsChipColors
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.library.ArchiveFilter
import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.DateRange
import com.linkspace.app.domain.library.OlderThan
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.data.repository.SmartListRepository
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import com.linkspace.app.domain.model.ViewMode
import com.linkspace.app.feature.library.LibraryItemCollection
import com.linkspace.app.feature.library.labelFor

private enum class FilterSheet { Type, Collection, Tags, Source, Date, Older, Status, Archive }

/** Global search: one query box, combinable filters, sort, and a result window that grows as you scroll. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<FilterSheet?>(null) }
    var sortOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // Open ready to type, unless a query is already there (coming back to the screen).
    LaunchedEffect(Unit) { if (state.query.isEmpty()) focus.requestFocus() }

    Column(modifier.fillMaxSize().padding(horizontal = Spacing.screen).padding(top = Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(Spacing.minTouchTarget)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            LsSearchBar(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                placeholder = stringResource(R.string.search_global_placeholder),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }

        FilterChips(state, onSheet = { sheet = it }, viewModel = viewModel)

        if (!state.hasCriteria) {
            Suggestions(state, viewModel)
        } else {
            Row(Modifier.fillMaxWidth().padding(bottom = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.search_result_count, state.count, state.count),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = { saving = true }, modifier = Modifier.size(Spacing.minTouchTarget)) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = stringResource(R.string.smart_list_save))
                }
                IconButton(onClick = viewModel::toggleView, modifier = Modifier.size(Spacing.minTouchTarget)) {
                    val toList = state.viewMode == ViewMode.GRID
                    Icon(
                        if (toList) Icons.Outlined.ViewAgenda else Icons.Outlined.ViewModule,
                        contentDescription = stringResource(if (toList) R.string.library_view_list else R.string.library_view_grid),
                    )
                }
                Box {
                    IconButton(onClick = { sortOpen = true }, modifier = Modifier.size(Spacing.minTouchTarget)) {
                        Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = stringResource(R.string.library_sort))
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        SortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = { Text(stringResource(labelFor(order))) },
                                leadingIcon = { if (order == state.sort) Icon(Icons.Filled.Check, null) else Box(Modifier.size(24.dp)) },
                                onClick = { viewModel.setSort(order); sortOpen = false },
                            )
                        }
                    }
                }
            }
            when (state.status) {
                SearchStatus.Loading -> LsLoadingState()
                SearchStatus.Error -> LsErrorState(onRetry = viewModel::retry)
                SearchStatus.Ready -> if (state.items.isEmpty()) {
                    LsEmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.empty_search_title),
                        message = stringResource(R.string.empty_search_body),
                        action = if (state.filters.activeCount > 0) {
                            { TextButton(onClick = viewModel::clearFilters, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) { Text(stringResource(R.string.search_clear_filters)) } }
                        } else null,
                    )
                } else {
                    LibraryItemCollection(
                        items = state.items,
                        viewMode = state.viewMode,
                        onClick = { onOpenItem(it.item.id) },
                        onNearEnd = viewModel::loadMore,
                    )
                }
            }
        }
    }

    if (saving) SaveListDialog(onSave = { viewModel.saveSmartList(it); saving = false }, onDismiss = { saving = false })
    sheet?.let { FilterSheetHost(it, state, viewModel, onDismiss = { sheet = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterChips(state: SearchUiState, onSheet: (FilterSheet) -> Unit, viewModel: SearchViewModel) {
    val f = state.filters
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.padding(bottom = Spacing.md)) {
        if (f.activeCount > 0) {
            item {
                AssistChip(onClick = viewModel::clearFilters, label = { Text(stringResource(R.string.search_clear_filters)) })
            }
        }
        item { FilterChip(f.types.isNotEmpty(), { onSheet(FilterSheet.Type) }, { Text(countLabel(R.string.search_filter_type, f.types.size)) }, colors = lsChipColors()) }
        item { FilterChip(f.collectionIds.isNotEmpty(), { onSheet(FilterSheet.Collection) }, { Text(countLabel(R.string.search_filter_collection, f.collectionIds.size)) }, colors = lsChipColors()) }
        item { FilterChip(f.tags.isNotEmpty(), { onSheet(FilterSheet.Tags) }, { Text(countLabel(R.string.search_filter_tags, f.tags.size)) }, colors = lsChipColors()) }
        item { FilterChip(f.favoritesOnly, { viewModel.setFavoritesOnly(!f.favoritesOnly) }, { Text(stringResource(R.string.search_filter_favorites)) }, colors = lsChipColors()) }
        item { FilterChip(f.archive != ArchiveFilter.EXCLUDE, { onSheet(FilterSheet.Archive) }, { Text(stringResource(R.string.search_filter_archived)) }, colors = lsChipColors()) }
        item { FilterChip(f.dateRange != DateRange.ANY, { onSheet(FilterSheet.Date) }, { Text(stringResource(R.string.search_filter_date)) }, colors = lsChipColors()) }
        item { FilterChip(f.readStatuses.isNotEmpty(), { onSheet(FilterSheet.Status) }, { Text(countLabel(R.string.search_filter_status, f.readStatuses.size)) }, colors = lsChipColors()) }
        item { FilterChip(f.olderThan != OlderThan.ANY, { onSheet(FilterSheet.Older) }, { Text(stringResource(R.string.search_filter_older)) }, colors = lsChipColors()) }
        item { FilterChip(f.domain != null, { onSheet(FilterSheet.Source) }, { Text(f.domain ?: stringResource(R.string.search_filter_source)) }, colors = lsChipColors()) }
    }
}

@Composable
private fun countLabel(label: Int, count: Int): String =
    if (count > 0) stringResource(R.string.search_filter_with_count, stringResource(label), count) else stringResource(label)

/** Shown before anything is typed: real tags, collections and sources from the library, one tap to filter by them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(state: SearchUiState, viewModel: SearchViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.tagNames.isNotEmpty()) {
            SuggestionGroup(stringResource(R.string.search_suggest_tags)) {
                state.tagNames.take(SUGGESTIONS).forEach { name ->
                    AssistChip(onClick = { viewModel.toggleTag(name) }, label = { Text("#$name") })
                }
            }
        }
        if (state.collections.isNotEmpty()) {
            SuggestionGroup(stringResource(R.string.search_suggest_collections)) {
                state.collections.take(SUGGESTIONS).forEach { c ->
                    AssistChip(onClick = { viewModel.toggleCollection(c.id) }, label = { Text(c.name) })
                }
            }
        }
        if (state.domains.isNotEmpty()) {
            SuggestionGroup(stringResource(R.string.search_suggest_sources)) {
                state.domains.take(SUGGESTIONS).forEach { d ->
                    AssistChip(onClick = { viewModel.setDomain(d.domain) }, label = { Text(d.domain) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionGroup(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) { chips() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheetHost(kind: FilterSheet, state: SearchUiState, vm: SearchViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screen).verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            val title = when (kind) {
                FilterSheet.Type -> R.string.search_filter_type
                FilterSheet.Collection -> R.string.search_filter_collection
                FilterSheet.Tags -> R.string.search_filter_tags
                FilterSheet.Source -> R.string.search_filter_source
                FilterSheet.Date -> R.string.search_filter_date
                FilterSheet.Older -> R.string.search_filter_older
                FilterSheet.Status -> R.string.search_filter_status
                FilterSheet.Archive -> R.string.search_filter_archived
            }
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            val f = state.filters
            when (kind) {
                FilterSheet.Type -> FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    ContentFilter.entries.filter { it != ContentFilter.ALL }.forEach { t ->
                        FilterChip(t in f.types, { vm.toggleType(t) }, { Text(stringResource(labelFor(t))) }, colors = lsChipColors())
                    }
                }
                FilterSheet.Collection ->
                    if (state.collections.isEmpty()) Text(stringResource(R.string.no_collections_to_pick), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        state.collections.forEach { c -> FilterChip(c.id in f.collectionIds, { vm.toggleCollection(c.id) }, { Text(c.name) }, colors = lsChipColors()) }
                    }
                FilterSheet.Tags ->
                    if (state.tagNames.isEmpty()) Text(stringResource(R.string.detail_tags_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        state.tagNames.forEach { n -> FilterChip(n.lowercase() in f.tags, { vm.toggleTag(n) }, { Text("#$n") }, colors = lsChipColors()) }
                    }
                FilterSheet.Source -> {
                    if (state.domains.isEmpty()) Text(stringResource(R.string.search_no_sources), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RadioRow(stringResource(R.string.search_any), f.domain == null) { vm.setDomain(null) }
                    state.domains.forEach { d -> RadioRow("${d.domain} (${d.count})", f.domain == d.domain) { vm.setDomain(d.domain) } }
                }
                FilterSheet.Date -> DateRange.entries.forEach { r ->
                    RadioRow(stringResource(labelFor(r)), f.dateRange == r) { vm.setDateRange(r) }
                }
                FilterSheet.Older -> OlderThan.entries.forEach { o ->
                    RadioRow(stringResource(labelFor(o)), f.olderThan == o) { vm.setOlderThan(o) }
                }
                FilterSheet.Status -> FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    ReadStatus.entries.forEach { s ->
                        FilterChip(s in f.readStatuses, { vm.toggleStatus(s) }, { Text(stringResource(labelFor(s))) }, colors = lsChipColors())
                    }
                }
                FilterSheet.Archive -> ArchiveFilter.entries.forEach { a ->
                    RadioRow(stringResource(labelFor(a)), f.archive == a) { vm.setArchive(a) }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).heightIn(min = Spacing.minTouchTarget)) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Spacing.minTouchTarget).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.md))
    }
}

private const val SUGGESTIONS = 12

private fun labelFor(r: DateRange): Int = when (r) {
    DateRange.ANY -> R.string.date_any
    DateRange.WEEK -> R.string.date_week
    DateRange.MONTH -> R.string.date_month
    DateRange.YEAR -> R.string.date_year
}

private fun labelFor(a: ArchiveFilter): Int = when (a) {
    ArchiveFilter.EXCLUDE -> R.string.archive_hide
    ArchiveFilter.INCLUDE -> R.string.archive_include
    ArchiveFilter.ONLY -> R.string.archive_only
}

private fun labelFor(o: OlderThan): Int = when (o) {
    OlderThan.ANY -> R.string.older_any
    OlderThan.MONTH -> R.string.older_month
    OlderThan.QUARTER -> R.string.older_quarter
    OlderThan.YEAR -> R.string.older_year
}

private fun labelFor(s: ReadStatus): Int = when (s) {
    ReadStatus.UNREAD -> R.string.read_unread
    ReadStatus.READING -> R.string.read_reading
    ReadStatus.DONE -> R.string.read_done
}

@Composable
private fun SaveListDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.smart_list_save)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(SmartListRepository.MAX_NAME) },
                label = { Text(stringResource(R.string.smart_list_name)) },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
