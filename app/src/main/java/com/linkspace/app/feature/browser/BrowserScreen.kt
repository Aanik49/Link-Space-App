package com.linkspace.app.feature.browser

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.linkspace.app.R
import com.linkspace.app.domain.model.ReadStatus
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.components.LsErrorState
import com.linkspace.app.core.designsystem.components.LsLoadingState
import com.linkspace.app.core.designsystem.components.LsSearchBar
import com.linkspace.app.core.designsystem.components.LsSecondaryButton
import com.linkspace.app.core.designsystem.components.lsChipColors
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.library.ContentFilter
import com.linkspace.app.domain.library.SortOrder
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.feature.collections.CollectionEditorSheet
import com.linkspace.app.feature.collections.CollectionStyle
import com.linkspace.app.feature.library.CollectionPickerSheet
import com.linkspace.app.feature.library.ItemOpener
import com.linkspace.app.feature.library.LibraryItemCollection
import com.linkspace.app.feature.library.TagSheet
import com.linkspace.app.feature.library.labelFor
import java.io.File

private sealed interface Pending {
    data class Collections(val ids: List<String>) : Pending
    data class Tags(val ids: List<String>) : Pending
    data object EditCollection : Pending
    data object DeleteCollection : Pending
}

/**
 * Browse a slice of the library: search, filter, sort, grid or list, multi-select and bulk actions.
 * Serves the Inbox, the smart collections and every user collection.
 */
@Composable
fun BrowserScreen(
    title: String,
    subtitle: String?,
    onOpenItem: (String) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    viewModel: BrowserViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pending by remember { mutableStateOf<Pending?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    // A collection deleted from here (or elsewhere) leaves nothing to show.
    LaunchedEffect(state.collectionGone) { if (state.collectionGone) onLeave() }
    BackHandler(enabled = state.selecting) { viewModel.clearSelection() }

    val scopeIsCollection = state.scope is LibraryScope.Collection
    val screenTitle = if (scopeIsCollection) state.collection?.name.orEmpty() else title

    Column(modifier.fillMaxSize().padding(horizontal = Spacing.screen).padding(top = Spacing.sm)) {
        if (state.selecting) {
            SelectionBar(state, viewModel) { pending = it }
        } else {
            Toolbar(
                title = screenTitle,
                subtitle = subtitle,
                state = state,
                searchOpen = searchOpen,
                onBack = onBack,
                onToggleSearch = {
                    searchOpen = !searchOpen
                    if (!searchOpen) viewModel.setQuery("")
                },
                onToggleView = viewModel::toggleViewMode,
                onSort = viewModel::setSort,
            )
        }
        AnimatedVisibility(searchOpen && !state.selecting) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            LsSearchBar(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                modifier = Modifier.padding(bottom = Spacing.sm).focusRequester(focus),
            )
        }
        FilterRow(state.filter, viewModel::setFilter)

        val header: (@Composable () -> Unit)? = state.collection?.let { c ->
            { CollectionHeader(c, onEdit = { pending = Pending.EditCollection }, onDelete = { pending = Pending.DeleteCollection }) }
        }

        when (state.status) {
            BrowserStatus.Loading -> LsLoadingState()
            BrowserStatus.Error -> LsErrorState(onRetry = viewModel::retry)
            BrowserStatus.Ready -> if (state.items.isEmpty()) {
                Column(Modifier.fillMaxSize()) {
                    header?.invoke()
                    EmptyContent(state)
                }
            } else {
                LibraryItemCollection(
                    items = state.items,
                    viewMode = state.viewMode,
                    selectedIds = state.selected,
                    header = header,
                    onClick = { entry ->
                        if (state.selecting) viewModel.toggleSelected(entry.item.id) else onOpenItem(entry.item.id)
                    },
                    onLongClick = { entry -> if (state.selecting) viewModel.toggleSelected(entry.item.id) else viewModel.startSelection(entry.item.id) },
                    menu = { entry, dismiss ->
                        ItemMenu(entry, state.scope, viewModel, onOpenItem, setPending = { pending = it }, dismiss = dismiss)
                    },
                )
            }
        }
    }

    // ---- sheets and dialogs ----------------------------------------------------------------
    when (val p = pending) {
        is Pending.Collections -> CollectionPickerSheet(
            title = stringResource(R.string.add_to_collection_title),
            collections = state.allCollections,
            initialSelected = emptySet(),
            onConfirm = { ids -> viewModel.addToCollections(p.ids, ids); pending = null },
            onDismiss = { pending = null },
            onCreateCollection = viewModel::createCollection,
        )
        is Pending.Tags -> TagSheet(
            currentTags = state.items.filter { it.item.id in p.ids }.flatMap { it.tags }.distinctBy { it.lowercase() },
            allTags = state.tagNames,
            onConfirm = { add, remove -> viewModel.updateTags(p.ids, add, remove); pending = null },
            onDismiss = { pending = null },
        )
        Pending.EditCollection -> CollectionEditorSheet(
            initial = state.collection,
            onSave = { draft, onResult -> viewModel.updateCollection(draft, onResult) },
            onImportCover = viewModel::importCover,
            onDiscardCover = viewModel::discardCover,
            onDismiss = { pending = null },
        )
        Pending.DeleteCollection -> androidx.compose.material3.AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.collection_delete_title)) },
            text = { Text(stringResource(R.string.collection_delete_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pending = null; viewModel.deleteCollection {} },
                    modifier = Modifier.height(Spacing.minTouchTarget),
                ) { Text(stringResource(R.string.delete_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pending = null }, modifier = Modifier.height(Spacing.minTouchTarget)) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
        null -> Unit
    }
}

@Composable
private fun Toolbar(
    title: String,
    subtitle: String?,
    state: BrowserState,
    searchOpen: Boolean,
    onBack: (() -> Unit)?,
    onToggleSearch: () -> Unit,
    onToggleView: () -> Unit,
    onSort: (SortOrder) -> Unit,
) {
    var sortOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(Spacing.minTouchTarget)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        }
        Column(Modifier.weight(1f).padding(start = if (onBack == null) Spacing.xs else 0.dp, bottom = Spacing.sm, top = Spacing.sm)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onToggleSearch, modifier = Modifier.size(Spacing.minTouchTarget)) {
            Icon(
                if (searchOpen) Icons.Filled.Close else Icons.Outlined.Search,
                contentDescription = stringResource(if (searchOpen) R.string.library_search_close else R.string.library_search),
            )
        }
        IconButton(onClick = onToggleView, modifier = Modifier.size(Spacing.minTouchTarget)) {
            val toList = state.viewMode == com.linkspace.app.domain.model.ViewMode.GRID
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
                        leadingIcon = { if (order == state.sort) Icon(Icons.Filled.Check, contentDescription = null) else Box(Modifier.size(24.dp)) },
                        onClick = { onSort(order); sortOpen = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterRow(current: ContentFilter, onSelect: (ContentFilter) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.padding(bottom = Spacing.md)) {
        items(ContentFilter.entries.toList()) { f ->
            FilterChip(
                selected = f == current,
                onClick = { onSelect(f) },
                label = { Text(stringResource(labelFor(f))) },
                colors = lsChipColors(),
            )
        }
    }
}

@Composable
private fun SelectionBar(state: BrowserState, vm: BrowserViewModel, setPending: (Pending) -> Unit) {
    val ids = state.selected.toList()
    val chosen = state.items.filter { it.item.id in state.selected }
    val allFavorite = chosen.isNotEmpty() && chosen.all { it.item.isFavorite }
    val archivedScope = state.scope == LibraryScope.Archived
    var more by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(bottom = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = vm::clearSelection, modifier = Modifier.size(Spacing.minTouchTarget)) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.selection_close))
        }
        Text(
            stringResource(R.string.selection_count, ids.size),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).semantics { heading() },
            maxLines = 1,
        )
        BarIcon(Icons.Outlined.SelectAll, R.string.selection_all, vm::selectAllVisible)
        BarIcon(
            if (allFavorite) Icons.Outlined.StarBorder else Icons.Outlined.Star,
            if (allFavorite) R.string.action_unfavorite else R.string.action_favorite,
        ) { vm.setFavorite(ids, !allFavorite) }
        BarIcon(Icons.Outlined.CreateNewFolder, R.string.action_add_to_collection) { setPending(Pending.Collections(ids)) }
        BarIcon(Icons.Outlined.Delete, R.string.action_trash) { vm.delete(ids) }
        Box {
            BarIcon(Icons.Filled.MoreVert, R.string.action_more) { more = true }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (archivedScope) R.string.action_unarchive else R.string.action_archive)) },
                    leadingIcon = { Icon(if (archivedScope) Icons.Outlined.Unarchive else Icons.Outlined.Archive, contentDescription = null) },
                    onClick = { more = false; vm.setArchived(ids, !archivedScope) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_manage_tags)) },
                    onClick = { more = false; setPending(Pending.Tags(ids)) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.read_queue)) },
                    onClick = { more = false; vm.setQueued(ids, true) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.read_mark_done)) },
                    onClick = { more = false; vm.setReadStatus(ids, ReadStatus.DONE) },
                )
                if (state.scope is LibraryScope.Collection) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_remove_from_collection)) },
                        onClick = { more = false; vm.removeFromThisCollection(ids) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BarIcon(icon: ImageVector, description: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(Spacing.minTouchTarget)) {
        Icon(icon, contentDescription = stringResource(description))
    }
}

@Composable
private fun ItemMenu(
    entry: LibraryItem,
    scope: LibraryScope,
    vm: BrowserViewModel,
    onOpenItem: (String) -> Unit,
    setPending: (Pending) -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val item = entry.item
    val ids = listOf(item.id)
    DropdownMenuItem(text = { Text(stringResource(R.string.action_details)) }, onClick = { dismiss(); onOpenItem(item.id) })
    if (item.url != null || item.localPath != null) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_open)) },
            onClick = { dismiss(); ItemOpener.open(context, item); vm.markOpened(item.id) },
        )
    }
    DropdownMenuItem(
        text = { Text(stringResource(if (item.isFavorite) R.string.action_unfavorite else R.string.action_favorite)) },
        onClick = { dismiss(); vm.setFavorite(ids, !item.isFavorite) },
    )
    DropdownMenuItem(
        text = { Text(stringResource(if (item.isArchived) R.string.action_unarchive else R.string.action_archive)) },
        onClick = { dismiss(); vm.setArchived(ids, !item.isArchived) },
    )
    DropdownMenuItem(text = { Text(stringResource(R.string.action_add_to_collection)) }, onClick = { dismiss(); setPending(Pending.Collections(ids)) })
    DropdownMenuItem(text = { Text(stringResource(R.string.action_manage_tags)) }, onClick = { dismiss(); setPending(Pending.Tags(ids)) })
    if (scope is LibraryScope.Collection) {
        DropdownMenuItem(text = { Text(stringResource(R.string.action_remove_from_collection)) }, onClick = { dismiss(); vm.removeFromThisCollection(ids) })
    }
    DropdownMenuItem(
        text = { Text(stringResource(if (item.queuedAt != null) R.string.read_unqueue else R.string.read_queue)) },
        onClick = { dismiss(); vm.setQueued(ids, item.queuedAt == null) },
    )
    DropdownMenuItem(
        text = { Text(stringResource(if (item.readStatus == ReadStatus.DONE) R.string.read_mark_unread else R.string.read_mark_done)) },
        onClick = { dismiss(); vm.setReadStatus(ids, if (item.readStatus == ReadStatus.DONE) ReadStatus.UNREAD else ReadStatus.DONE) },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.action_trash), color = MaterialTheme.colorScheme.error) },
        onClick = { dismiss(); vm.delete(ids) },
    )
}

@Composable
private fun EmptyContent(state: BrowserState) {
    if (state.total > 0) {
        val searching = state.query.isNotBlank()
        LsEmptyState(
            icon = Icons.Outlined.SearchOff,
            title = stringResource(if (searching) R.string.empty_search_title else R.string.empty_filter_title),
            message = stringResource(if (searching) R.string.empty_search_body else R.string.empty_filter_body),
        )
        return
    }
    val (icon, title, body) = when (state.scope) {
        LibraryScope.All -> Triple(Icons.Outlined.Inbox, R.string.inbox_empty_title, R.string.inbox_empty_body)
        LibraryScope.Favorites -> Triple(Icons.Outlined.StarBorder, R.string.empty_favorites_title, R.string.empty_favorites_body)
        LibraryScope.Archived -> Triple(Icons.Outlined.Archive, R.string.empty_archived_title, R.string.empty_archived_body)
        LibraryScope.Unorganized -> Triple(Icons.Outlined.Bookmarks, R.string.empty_unorganized_title, R.string.empty_unorganized_body)
        LibraryScope.Recent -> Triple(Icons.Outlined.History, R.string.empty_recent_title, R.string.empty_recent_body)
        is LibraryScope.Collection -> Triple(Icons.Outlined.FolderOpen, R.string.empty_collection_title, R.string.empty_collection_body)
    }
    LsEmptyState(icon = icon, title = stringResource(title), message = stringResource(body))
}

@Composable
private fun CollectionHeader(collection: CollectionSummary, onEdit: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val tint = CollectionStyle.color(collection.colorHex) ?: MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth().padding(bottom = Spacing.lg)) {
        Box(
            Modifier.fillMaxWidth().height(140.dp).clip(MaterialTheme.shapes.medium).background(LinkSpaceTheme.colors.elevated),
            contentAlignment = Alignment.Center,
        ) {
            if (collection.coverPath != null) {
                AsyncImage(File(context.filesDir, collection.coverPath), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.size(64.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(CollectionStyle.icon(collection.iconName), contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
                }
            }
        }
        if (!collection.description.isNullOrBlank()) {
            Text(
                collection.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.md),
            )
        }
        Text(
            if (collection.itemCount == 1) stringResource(R.string.item_count_one) else stringResource(R.string.items_count, collection.itemCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.sm),
        )
        Row(Modifier.padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            LsSecondaryButton(text = stringResource(R.string.collection_edit), onClick = onEdit)
            LsSecondaryButton(text = stringResource(R.string.collection_delete), onClick = onDelete)
        }
    }
}
