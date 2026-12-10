package com.linkspace.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
import com.linkspace.app.feature.profile.MergeDecisionDialog
import com.linkspace.app.widget.QuickAction
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var pendingItemId by mutableStateOf<String?>(null)
    private var pendingAction by mutableStateOf<QuickAction?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingItemId = intent.getStringExtra(AndroidNotifier.EXTRA_ITEM_ID)
        pendingAction = QuickAction.fromIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keeps the splash up until the saved settings are read, so the first frame is already the right theme and start screen.
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { viewModel.preferences.value == null }
        // Hand-off: the icon eases out (fade and a small zoom) while the app fades in under it.
        splash.setOnExitAnimationListener { provider ->
            val view = provider.view
            // Launches from a widget or shortcut come with no splash icon, and iconView then throws.
            runCatching { provider.iconView }.getOrNull()
                ?.animate()?.scaleX(1.18f)?.scaleY(1.18f)?.alpha(0f)?.setDuration(280)?.setInterpolator(AccelerateDecelerateInterpolator())?.start()
            view.animate().alpha(0f).setDuration(380).setStartDelay(60).setInterpolator(AccelerateDecelerateInterpolator())
                .withEndAction { provider.remove() }.start()
        }
        super.onCreate(savedInstanceState)
        // After a restore the intent is the old one, and its item was already opened.
        if (savedInstanceState == null) {
            pendingItemId = intent.getStringExtra(AndroidNotifier.EXTRA_ITEM_ID)
            pendingAction = QuickAction.fromIntent(intent)
        }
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
                    var shown by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { shown = true }
                    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(420), label = "appFadeIn")
                    Box(Modifier.graphicsLayer { alpha = fade }) {
                        LinkSpaceNavHost(
                            startRoute = startRoute, pendingItemId = pendingItemId, onPendingItemHandled = { pendingItemId = null },
                            pendingAction = pendingAction, onPendingActionHandled = { pendingAction = null },
                        )
                    }
                    MergeDecisionDialog()
                }
            }
        }
    }
}
