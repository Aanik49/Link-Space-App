package com.linkspace.app.feature.trash

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.R
import com.linkspace.app.data.repository.ItemRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Lets the app-wide snackbar undo a move to the Trash, whichever screen did it. */
@HiltViewModel
class TrashUndoViewModel @Inject constructor(private val items: ItemRepository) : ViewModel() {
    val trashed: SharedFlow<List<String>> = items.trashed
    fun undo(ids: List<String>) {
        viewModelScope.launch { runCatching { items.restore(ids) } }
    }
}

@Composable
fun rememberTrashSnackbarState(): SnackbarHostState = remember { SnackbarHostState() }

/** Shows "Moved to Trash" with Undo for ten seconds after the user deletes items. */
@Composable
fun TrashUndoHost(state: SnackbarHostState, viewModel: TrashUndoViewModel = hiltViewModel()) {
    val one = stringResource(R.string.trash_moved_one)
    val resources = androidx.compose.ui.platform.LocalResources.current
    val undo = stringResource(R.string.trash_undo)
    LaunchedEffect(viewModel) {
        viewModel.trashed.collect { ids ->
            val text = if (ids.size == 1) one else resources.getString(R.string.trash_moved_many, ids.size)
            // A newer delete replaces the older message, so Undo always means the latest delete.
            state.currentSnackbarData?.dismiss()
            launch {
                val result = state.showSnackbar(text, actionLabel = undo, withDismissAction = true, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) viewModel.undo(ids)
            }
        }
    }
    SnackbarHost(state)
}
