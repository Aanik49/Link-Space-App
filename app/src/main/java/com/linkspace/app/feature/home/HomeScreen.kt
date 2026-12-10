package com.linkspace.app.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.linkspace.app.core.designsystem.theme.Spacing
import com.linkspace.app.data.repository.SmartListRepository
import com.linkspace.app.domain.library.SmartList
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.core.designsystem.components.LsEmptyState
import com.linkspace.app.core.designsystem.components.LsListScreen
import com.linkspace.app.core.ui.ListStateViewModel
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.LibraryRepository
import com.linkspace.app.domain.model.LibraryItem
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.domain.model.ViewMode
import com.linkspace.app.feature.library.LibraryItemCollection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

private const val HOME_LIMIT = 12

@HiltViewModel
class HomeViewModel @Inject constructor(repository: LibraryRepository, preferences: UserPreferencesRepository, private val smartLists: SmartListRepository) :
    ListStateViewModel<LibraryItem>(repository.observeLibrary(LibraryScope.Recent).map { it.take(HOME_LIMIT) }) {
    val viewMode: StateFlow<ViewMode> = preferences.preferences.map { it.viewMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewMode.GRID)
    val lists: StateFlow<List<SmartList>> = smartLists.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun deleteList(id: String) { viewModelScope.launch { smartLists.delete(id) } }
}

/** One tap opens the saved search; long press offers to delete it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmartListRow(lists: List<SmartList>, onOpen: (String) -> Unit, onDelete: (String) -> Unit) {
    var deleting by remember { mutableStateOf<SmartList?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.padding(vertical = Spacing.sm)) {
        items(lists, key = { it.id }) { l ->
            // AssistChip eats long press, so the chip look is built by hand to take both gestures.
            Surface(
                shape = AssistChipDefaults.shape,
                color = Color.Transparent,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.heightIn(min = Spacing.minTouchTarget)
                    .clip(AssistChipDefaults.shape)
                    .combinedClickable(role = Role.Button, onClick = { onOpen(l.id) }, onLongClick = { deleting = l }),
            ) {
                Row(Modifier.padding(horizontal = Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Icon(Icons.Outlined.Bookmarks, null, Modifier.size(18.dp))
                    Text(l.name, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    deleting?.let { l ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.smart_list_delete_title)) },
            text = { Text(stringResource(R.string.smart_list_delete_body)) },
            confirmButton = { TextButton(onClick = { onDelete(l.id); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun HomeScreen(onOpenItem: (String) -> Unit, onOpenSearch: () -> Unit, onOpenList: (String) -> Unit, modifier: Modifier = Modifier, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    LsListScreen(
        title = stringResource(R.string.home_title),
        subtitle = stringResource(R.string.tagline),
        state = state,
        onRetry = viewModel::retry,
        modifier = modifier,
        headerAction = {
            IconButton(onClick = onOpenSearch) {
                Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.search_open))
            }
        },
        belowHeader = if (lists.isEmpty()) null else ({ SmartListRow(lists, onOpenList, viewModel::deleteList) }),
        empty = {
            LsEmptyState(
                icon = Icons.Outlined.Bookmarks,
                title = stringResource(R.string.home_empty_title),
                message = stringResource(R.string.home_empty_body),
            )
        },
    ) { items -> LibraryItemCollection(items = items, viewMode = viewMode, onClick = { onOpenItem(it.item.id) }) }
}
