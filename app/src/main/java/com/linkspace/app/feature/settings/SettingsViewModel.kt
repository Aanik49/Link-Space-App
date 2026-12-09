package com.linkspace.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.data.repository.ReminderRepository
import com.linkspace.app.domain.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val reminders: ReminderRepository,
) : ViewModel() {
    val state: StateFlow<UserPreferences> = preferences.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    fun setForgottenDays(days: Int) = launch { preferences.setForgottenDays(days) }
    fun setNotificationsEnabled(on: Boolean) = launchAndReschedule { preferences.setNotificationsEnabled(on) }
    fun setDailyNudge(on: Boolean) = launchAndReschedule { preferences.setDailyNudge(on) }
    fun setWeeklyRecap(on: Boolean) = launchAndReschedule { preferences.setWeeklyRecap(on) }
    fun setReminderMinute(minute: Int) = launchAndReschedule { preferences.setReminderMinute(minute) }
    fun setQuietHours(enabled: Boolean, start: Int, end: Int) = launchAndReschedule { preferences.setQuietHours(enabled, start, end) }

    private fun launch(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    // The next digest depends on every notification setting, so each change re-plans it.
    private fun launchAndReschedule(block: suspend () -> Unit) = launch {
        block()
        reminders.rescheduleDigest()
    }
}
