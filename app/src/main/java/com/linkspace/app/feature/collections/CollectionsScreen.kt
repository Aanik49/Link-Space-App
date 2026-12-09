package com.linkspace.app.feature.collections

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.components.LsErrorState
import com.linkspace.app.core.designsystem.components.LsLoadingState
import com.linkspace.app.core.designsystem.components.LsPrimaryButton
import com.linkspace.app.core.designsystem.components.LsScreenHeader
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.data.repository.CollectionDraft
import com.linkspace.app.data.repository.CollectionRepository
import com.linkspace.app.data.repository.CollectionResult
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.domain.model.CollectionSummary
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.domain.model.SmartCounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

sealed interface CollectionsUiState {
    data object Loading : CollectionsUiState
    data object Error : CollectionsUiState
    data class Ready(val counts: SmartCounts, val collections: List<CollectionSummary>) : CollectionsUiState
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class CollectionsViewModel @Inject constructor(
    library: LibraryRepository,
    private val repository: CollectionRepository,
) : ViewModel() {
    private val retryTrigger = MutableStateFlow(0)

    val uiState: StateFlow<CollectionsUiState> = retryTrigger.flatMapLatest {
        combine(library.observeSmartCounts(), library.observeCollections()) { c, l -> CollectionsUiState.Ready(c, l) as CollectionsUiState }
            .onStart { emit(CollectionsUiState.Loading) }
            .catch { emit(CollectionsUiState.Error) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionsUiState.Loading)

    fun retry() = retryTrigger.update { it + 1 }

    fun create(draft: CollectionDraft, onResult: (CollectionResult) -> Unit) {
        viewModelScope.launch {
            val result = try {
                repository.create(draft)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CollectionResult.InvalidName
            }
            onResult(result)
        }
    }

    fun importCover(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch { onResult(repository.importCover(uri)) }
    }

    fun discardCover(path: String) {
        viewModelScope.launch { repository.discardCover(path) }
    }
}

@Composable
fun CollectionsScreen(
    onOpenScope: (LibraryScope) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CollectionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().padding(horizontal = Spacing.screen).padding(top = Spacing.lg)) {
        LsScreenHeader(stringResource(R.string.collections_title), subtitle = stringResource(R.string.collections_subtitle))
        when (val s = state) {
            CollectionsUiState.Loading -> LsLoadingState()
            CollectionsUiState.Error -> LsErrorState(onRetry = viewModel::retry)
            is CollectionsUiState.Ready -> LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item { SectionLabel(stringResource(R.string.collections_smart)) }
                items(smartRows(s.counts), key = { it.scope.key }) { row ->
                    Row(
                        row.scope,
                        title = stringResource(row.title),
                        subtitle = stringResource(row.subtitle),
                        count = row.count,
                        leading = { Badge(row.icon, MaterialTheme.colorScheme.primary) },
                        onClick = { onOpenScope(row.scope) },
                    )
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionLabel(stringResource(R.string.collections_yours)) }
                        if (s.collections.isNotEmpty()) {
                            androidx.compose.material3.TextButton(onClick = { creating = true }, modifier = Modifier.heightIn(min = Spacing.minTouchTarget)) {
                                Icon(Icons.Outlined.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.collection_new), modifier = Modifier.padding(start = Spacing.sm))
                            }
                        }
                    }
                }
                if (s.collections.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            LsEmptyState(
                                icon = Icons.Outlined.FolderOpen,
                                title = stringResource(R.string.collections_empty_title),
                                message = stringResource(R.string.collections_empty_body),
                                modifier = Modifier.heightIn(max = 280.dp),
                            )
                            LsPrimaryButton(stringResource(R.string.collection_new), onClick = { creating = true })
                        }
                    }
                } else {
                    items(s.collections, key = { it.id }) { c ->
                        val tint = CollectionStyle.color(c.colorHex) ?: MaterialTheme.colorScheme.primary
                        Row(
                            LibraryScope.Collection(c.id),
                            title = c.name,
                            subtitle = c.description?.takeIf { it.isNotBlank() },
                            count = c.itemCount,
                            leading = { CollectionBadge(c, tint) },
                            onClick = { onOpenScope(LibraryScope.Collection(c.id)) },
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        CollectionEditorSheet(
            initial = null,
            onSave = { draft, onResult ->
                viewModel.create(draft) { result ->
                    if (result is CollectionResult.Saved) creating = false
                    onResult(result)
                }
            },
            onImportCover = viewModel::importCover,
            onDiscardCover = viewModel::discardCover,
            onDismiss = { creating = false },
        )
    }
}

private class SmartRow(val scope: LibraryScope, val title: Int, val subtitle: Int, val icon: ImageVector, val count: Int)

private fun smartRows(c: SmartCounts) = listOf(
    SmartRow(LibraryScope.All, R.string.scope_all, R.string.scope_all_subtitle, Icons.Outlined.Inbox, c.all),
    SmartRow(LibraryScope.Favorites, R.string.scope_favorites, R.string.scope_favorites_subtitle, Icons.Outlined.StarBorder, c.favorites),
    SmartRow(LibraryScope.Recent, R.string.scope_recent, R.string.scope_recent_subtitle, Icons.Outlined.History, c.recent),
    SmartRow(LibraryScope.Unorganized, R.string.scope_unorganized, R.string.scope_unorganized_subtitle, Icons.Outlined.Bookmarks, c.unorganized),
    SmartRow(LibraryScope.Archived, R.string.scope_archived, R.string.scope_archived_subtitle, Icons.Outlined.Archive, c.archived),
)

@Composable
private fun SectionLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Badge(icon: ImageVector, tint: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint)
    }
}

@Composable
private fun CollectionBadge(c: CollectionSummary, tint: androidx.compose.ui.graphics.Color) {
    val context = LocalContext.current
    if (c.coverPath != null) {
        AsyncImage(
            File(context.filesDir, c.coverPath), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(CircleShape),
        )
    } else {
        Badge(CollectionStyle.icon(c.iconName), tint)
    }
}

@Composable
private fun Row(
    @Suppress("UNUSED_PARAMETER") scope: LibraryScope,
    title: String,
    subtitle: String?,
    count: Int,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
