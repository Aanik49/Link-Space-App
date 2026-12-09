package com.linkspace.app.core.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

sealed interface ListUiState<out T> {
    data object Loading : ListUiState<Nothing>
    data object Empty : ListUiState<Nothing>
    data class Content<T>(val items: List<T>) : ListUiState<T>
    data object Error : ListUiState<Nothing>
}

/** Turns a Room list flow into screen state: loading, empty, content or error, with retry. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class ListStateViewModel<T>(source: Flow<List<T>>) : ViewModel() {
    private val retryTrigger = MutableStateFlow(0)

    val uiState: StateFlow<ListUiState<T>> = retryTrigger
        .flatMapLatest {
            source
                .map<List<T>, ListUiState<T>> { if (it.isEmpty()) ListUiState.Empty else ListUiState.Content(it) }
                .onStart { emit(ListUiState.Loading) }
                .catch { emit(ListUiState.Error) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListUiState.Loading)

    fun retry() = retryTrigger.update { it + 1 }
}
