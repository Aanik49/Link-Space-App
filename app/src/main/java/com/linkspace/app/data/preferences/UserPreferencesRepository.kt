package com.linkspace.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[THEME_MODE] = mode.name }

    suspend fun setViewMode(mode: ViewMode) = dataStore.edit { it[VIEW_MODE] = mode.name }

    suspend fun setOnboardingCompleted(completed: Boolean) =
        dataStore.edit { it[ONBOARDING_COMPLETED] = completed }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }
}
