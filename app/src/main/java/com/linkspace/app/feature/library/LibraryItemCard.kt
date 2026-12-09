package com.linkspace.app.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.domain.model.ItemType
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.MetadataStatus
import com.linkspace.app.domain.model.ViewMode
import java.io.File

private val ListPadding = PaddingValues(bottom = Spacing.xxl)

/**
 * Items as a grid or a list. Selection and the per-card menu are optional, so Home can reuse it read-only.
 * [header] scrolls with the items and spans the full width.
 */
@Composable
fun LibraryItemCollection(
    items: List<LibraryItem>,
    viewMode: ViewMode,
    onClick: (LibraryItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedIds: Set<String> = emptySet(),
    onLongClick: ((LibraryItem) -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    menu: (@Composable (LibraryItem, dismiss: () -> Unit) -> Unit)? = null,
    /** Called when the user scrolls close to the last item, so a windowed source can load more. */
    onNearEnd: (() -> Unit)? = null,
) {
    val selecting = selectedIds.isNotEmpty()
    val headerCount = if (header != null) 1 else 0
    when (viewMode) {
        ViewMode.LIST -> LazyColumn(modifier.fillMaxSize(), state = rememberLazyListState().also { state ->
            NearEndEffect(onNearEnd, items.size + headerCount) { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
        }, contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            if (header != null) item(key = "header") { header() }
            items(items, key = { it.item.id }) { entry ->
                LibraryItemCard(entry, grid = false, selected = entry.item.id in selectedIds, selecting = selecting, onClick = { onClick(entry) }, onLongClick = onLongClick?.let { { it(entry) } }, menu = menu)
            }
        }
        ViewMode.GRID -> LazyVerticalGrid(
            GridCells.Fixed(2),
            modifier.fillMaxSize(),
            state = rememberLazyGridState().also { state ->
                NearEndEffect(onNearEnd, items.size + headerCount) { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            },
            contentPadding = ListPadding,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            items(items, key = { it.item.id }) { entry ->
                LibraryItemCard(entry, grid = true, selected = entry.item.id in selectedIds, selecting = selecting, onClick = { onClick(entry) }, onLongClick = onLongClick?.let { { it(entry) } }, menu = menu)
            }
        }
    }
}

private const val NEAR_END = 6

/** Calls [onNearEnd] once the last visible index gets within a few items of [total]. */
@Composable
private fun NearEndEffect(onNearEnd: (() -> Unit)?, total: Int, lastVisible: () -> Int) {
    if (onNearEnd == null) return
    val latest by rememberUpdatedState(onNearEnd)
    LaunchedEffect(total) {
        snapshotFlow(lastVisible).collect { if (it >= total - NEAR_END) latest() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryItemCard(
    entry: LibraryItem,
    grid: Boolean,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    menu: (@Composable (LibraryItem, dismiss: () -> Unit) -> Unit)?,
) {
    val item = entry.item
    val haptics = LocalHapticFeedback.current
    val selectedLabel = stringResource(R.string.selected_item, item.title)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) LinkSpaceTheme.colors.elevated else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else LinkSpaceTheme.colors.border),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected; if (selected) contentDescription = selectedLabel },
    ) {
        Box(
            Modifier.combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
            ),
        ) {
            if (grid) {
                Column(Modifier.padding(Spacing.md)) {
                    Box {
                        Thumbnail(entry, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
                        if (selecting) SelectionMark(selected, Modifier.align(Alignment.TopStart).padding(Spacing.xs))
                    }
                    CardText(entry, Modifier.padding(top = Spacing.sm).fillMaxWidth(), showBody = false)
                    if (menu != null && !selecting) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { CardMenu(entry, menu) }
                    }
                }
            } else {
                Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.Top) {
                    Box {
                        Thumbnail(entry, Modifier.size(72.dp))
                        if (selecting) SelectionMark(selected, Modifier.align(Alignment.TopStart).padding(Spacing.xs))
                    }
                    CardText(entry, Modifier.weight(1f).padding(start = Spacing.md), showBody = true)
                    if (menu != null && !selecting) CardMenu(entry, menu)
                }
            }
        }
    }
}

@Composable
private fun SelectionMark(selected: Boolean, modifier: Modifier) {
    Box(modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
        Icon(
            if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun CardMenu(entry: LibraryItem, menu: @Composable (LibraryItem, () -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(Spacing.minTouchTarget)) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { menu(entry) { expanded = false } }
    }
}

@Composable
private fun CardText(entry: LibraryItem, modifier: Modifier, showBody: Boolean) {
    val item = entry.item
    val typeLabel = stringResource(labelFor(item.type))
    val source = item.domain ?: item.siteName
    Column(modifier) {
        Text(item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            if (source != null) "$typeLabel · $source" else typeLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.xs),
        )
        Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.saved_on, rememberDate(item.createdAt)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (item.isFavorite) {
                Icon(Icons.Filled.Star, contentDescription = stringResource(R.string.item_favorite), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = Spacing.sm).size(14.dp))
            }
            if (entry.collections.isNotEmpty()) {
                Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Spacing.sm).size(14.dp))
                Text(
                    if (entry.collections.size == 1) entry.collections.first().name else stringResource(R.string.in_collections, entry.collections.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = Spacing.xxs).weight(1f, fill = false),
                )
            }
        }
        val body = item.description ?: item.note
        if (showBody && body != null) {
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = Spacing.xs))
        } else if (item.metadataStatus == MetadataStatus.PENDING) {
            Text(stringResource(R.string.item_details_pending), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.xs))
        }
    }
}

@Composable
fun Thumbnail(entry: LibraryItem, modifier: Modifier) {
    val item = entry.item
    val context = LocalContext.current
    val model: Any? = if (item.type == ItemType.IMAGE && item.localPath != null) File(context.filesDir, item.localPath) else item.thumbnailUri
    Box(modifier.clip(MaterialTheme.shapes.small).background(LinkSpaceTheme.colors.elevated), contentAlignment = Alignment.Center) {
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        } else {
            Icon(iconFor(item.type), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
    }
}
