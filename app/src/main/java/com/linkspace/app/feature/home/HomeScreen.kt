package com.linkspace.app.feature.home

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
class HomeViewModel @Inject constructor(repository: LibraryRepository, preferences: UserPreferencesRepository) :
    ListStateViewModel<LibraryItem>(repository.observeLibrary(LibraryScope.Recent).map { it.take(HOME_LIMIT) }) {
    val viewMode: StateFlow<ViewMode> = preferences.preferences.map { it.viewMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewMode.GRID)
}

@Composable
fun HomeScreen(onOpenItem: (String) -> Unit, onOpenSearch: () -> Unit, modifier: Modifier = Modifier, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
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
        empty = {
            LsEmptyState(
                icon = Icons.Outlined.Bookmarks,
                title = stringResource(R.string.home_empty_title),
                message = stringResource(R.string.home_empty_body),
            )
        },
    ) { items -> LibraryItemCollection(items = items, viewMode = viewMode, onClick = { onOpenItem(it.item.id) }) }
}
