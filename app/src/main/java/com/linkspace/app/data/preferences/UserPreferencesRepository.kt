package com.linkspace.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.linkspace.app.domain.model.ThemeMode
import com.linkspace.app.domain.model.UserPreferences
import com.linkspace.app.domain.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            UserPreferences(
                themeMode = ThemeMode.fromName(prefs[THEME_MODE]),
                onboardingCompleted = prefs[ONBOARDING_COMPLETED] ?: false,
                viewMode = ViewMode.fromName(prefs[VIEW_MODE]),
                forgottenDays = prefs[FORGOTTEN_DAYS]?.takeIf { it in UserPreferences.FORGOTTEN_DAY_OPTIONS }
                    ?: UserPreferences.DEFAULT_FORGOTTEN_DAYS,
                notificationsEnabled = prefs[NOTIFICATIONS] ?: true,
                dailyNudge = prefs[DAILY_NUDGE] ?: false,
                crashReports = prefs[CRASH_REPORTS] ?: false,
                weeklyRecap = prefs[WEEKLY_RECAP] ?: false,
                reminderMinute = (prefs[REMINDER_MINUTE] ?: (9 * 60)).coerceIn(0, MINUTES_PER_DAY - 1),
                quietHoursEnabled = prefs[QUIET_ENABLED] ?: false,
                quietStartMinute = (prefs[QUIET_START] ?: (22 * 60)).coerceIn(0, MINUTES_PER_DAY - 1),
                quietEndMinute = (prefs[QUIET_END] ?: (7 * 60)).coerceIn(0, MINUTES_PER_DAY - 1),
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[THEME_MODE] = mode.name }

    suspend fun setViewMode(mode: ViewMode) = dataStore.edit { it[VIEW_MODE] = mode.name }

    suspend fun setForgottenDays(days: Int) {
        if (days in UserPreferences.FORGOTTEN_DAY_OPTIONS) dataStore.edit { it[FORGOTTEN_DAYS] = days }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) = dataStore.edit { it[NOTIFICATIONS] = enabled }
    suspend fun setCrashReports(enabled: Boolean) = dataStore.edit { it[CRASH_REPORTS] = enabled }
    suspend fun setDailyNudge(enabled: Boolean) = dataStore.edit { it[DAILY_NUDGE] = enabled }
    suspend fun setWeeklyRecap(enabled: Boolean) = dataStore.edit { it[WEEKLY_RECAP] = enabled }
    suspend fun setReminderMinute(minute: Int) = dataStore.edit { it[REMINDER_MINUTE] = minute.coerceIn(0, MINUTES_PER_DAY - 1) }

    suspend fun setQuietHours(enabled: Boolean, startMinute: Int, endMinute: Int) = dataStore.edit {
        it[QUIET_ENABLED] = enabled
        it[QUIET_START] = startMinute.coerceIn(0, MINUTES_PER_DAY - 1)
        it[QUIET_END] = endMinute.coerceIn(0, MINUTES_PER_DAY - 1)
    }

    suspend fun setOnboardingCompleted(completed: Boolean) =
        dataStore.edit { it[ONBOARDING_COMPLETED] = completed }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val FORGOTTEN_DAYS = intPreferencesKey("forgotten_days")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val DAILY_NUDGE = booleanPreferencesKey("daily_nudge")
        val CRASH_REPORTS = booleanPreferencesKey("crash_reports")
        val WEEKLY_RECAP = booleanPreferencesKey("weekly_recap")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val QUIET_START = intPreferencesKey("quiet_start")
        val QUIET_END = intPreferencesKey("quiet_end")
        const val MINUTES_PER_DAY = 24 * 60
    }
}
