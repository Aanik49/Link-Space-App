package com.linkspace.app.feature.duplicates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.data.repository.DuplicateGroup
import com.linkspace.app.data.repository.DuplicateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** null while loading. */
@HiltViewModel
class DuplicatesViewModel @Inject constructor(private val repository: DuplicateRepository) : ViewModel() {
    val groups: StateFlow<List<DuplicateGroup>?> = repository.observeGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun merge(group: DuplicateGroup, keepId: String) {
        viewModelScope.launch { runCatching { repository.merge(keepId, group.items.map { it.id }) } }
    }
}
