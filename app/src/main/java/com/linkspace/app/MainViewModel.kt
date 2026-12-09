package com.linkspace.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.domain.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    preferences: UserPreferencesRepository,
) : ViewModel() {
    /** Null until the first DataStore read finishes, so we never flash the wrong start screen. */
    val preferences: StateFlow<UserPreferences?> = preferences.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
