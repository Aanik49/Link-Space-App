package com.linkspace.app.feature.revisit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.data.repository.RevisitData
import com.linkspace.app.data.repository.RevisitRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface RevisitUiState {
    data object Loading : RevisitUiState
    data object Error : RevisitUiState
    data class Ready(val data: RevisitData) : RevisitUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RevisitViewModel @Inject constructor(repository: RevisitRepository, private val items: com.linkspace.app.data.repository.ItemRepository) : ViewModel() {
    private val retry = MutableStateFlow(0)

    // Re-collected after five seconds without a screen, so "today" and the week window are never stale for long.
    val state: StateFlow<RevisitUiState> = retry.flatMapLatest {
        repository.observe()
            .map<RevisitData, RevisitUiState> { RevisitUiState.Ready(it) }
            .onStart { emit(RevisitUiState.Loading) }
            .catch { emit(RevisitUiState.Error) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RevisitUiState.Loading)

    fun retry() = retry.update { it + 1 }

    fun markDone(id: String) {
        viewModelScope.launch { runCatching { items.setReadStatus(listOf(id), com.linkspace.app.domain.model.ReadStatus.DONE) } }
    }

}
