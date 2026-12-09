package com.linkspace.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.linkspace.app.data.preferences.UserPreferencesRepository
import com.linkspace.app.domain.model.ThemeMode
import com.linkspace.app.domain.model.UserPreferences
import com.linkspace.app.domain.model.ViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserPreferencesRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repo: UserPreferencesRepository

    @Before fun setUp() {
        val store = PreferenceDataStoreFactory.create(scope = scope) { java.io.File(tmp.root, "prefs.preferences_pb") }
        repo = UserPreferencesRepository(store)
    }

    @After fun tearDown() = scope.cancel()

    @Test fun defaults_areDarkGridAndNotOnboarded() = runTest {
        assertEquals(UserPreferences(), repo.preferences.first())
    }

    // One write per test: DataStore's temp-file rename fails on a second write on Windows JVMs.
    @Test fun themeMode_isPersisted() = runTest {
        repo.setThemeMode(ThemeMode.LIGHT)
        assertEquals(UserPreferences(themeMode = ThemeMode.LIGHT), repo.preferences.first())
    }

    @Test fun viewMode_isPersisted() = runTest {
        repo.setViewMode(ViewMode.LIST)
        assertEquals(UserPreferences(viewMode = ViewMode.LIST), repo.preferences.first())
    }

    @Test fun onboardingCompleted_isPersisted() = runTest {
        repo.setOnboardingCompleted(true)
        assertEquals(UserPreferences(onboardingCompleted = true), repo.preferences.first())
    }
}
