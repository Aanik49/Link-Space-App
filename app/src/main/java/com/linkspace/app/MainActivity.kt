package com.linkspace.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import com.linkspace.app.core.navigation.LinkSpaceNavHost
import com.linkspace.app.core.navigation.Routes
import com.linkspace.app.core.navigation.TopLevelDestination
import com.linkspace.app.data.notify.AndroidNotifier
import com.linkspace.app.domain.model.ThemeMode
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var pendingItemId by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingItemId = intent.getStringExtra(AndroidNotifier.EXTRA_ITEM_ID)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After a restore the intent is the old one, and its item was already opened.
        if (savedInstanceState == null) pendingItemId = intent.getStringExtra(AndroidNotifier.EXTRA_ITEM_ID)
        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val themeMode = prefs?.themeMode ?: ThemeMode.DARK
            val dark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // System bar icons must follow the app theme, which may differ from the system one.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
                onDispose {}
            }
            LinkSpaceTheme(themeMode = themeMode) {
                // Fixed once preferences first load; finishing onboarding navigates explicitly.
                prefs?.let { loaded ->
                    val startRoute = remember {
                        if (loaded.onboardingCompleted) TopLevelDestination.HOME.route else Routes.ONBOARDING
                    }
                    LinkSpaceNavHost(startRoute = startRoute, pendingItemId = pendingItemId, onPendingItemHandled = { pendingItemId = null })
                }
            }
        }
    }
}
