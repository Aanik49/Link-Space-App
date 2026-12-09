package com.linkspace.app.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.data.local.dao.SyncDao
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.domain.model.ThemeMode
import com.linkspace.app.domain.model.UserPreferences
import com.linkspace.app.domain.model.ViewMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileStats(val items: Int = 0, val collections: Int = 0, val tags: Int = 0)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    stats: SyncDao,
) : ViewModel() {
    val uiState: StateFlow<UserPreferences> = preferences.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val stats: StateFlow<ProfileStats> = combine(stats.observeItemTotal(), stats.observeCollectionTotal(), stats.observeTagTotal(), ::ProfileStats)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileStats())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch { preferences.setViewMode(mode) }
    }
}
