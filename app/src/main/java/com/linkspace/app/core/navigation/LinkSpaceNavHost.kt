package com.linkspace.app.core.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.navigation.NavBackStackEntry
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.linkspace.app.core.designsystem.theme.LinkSpaceTheme
import androidx.compose.material.icons.Icons
import com.linkspace.app.R
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.linkspace.app.domain.model.LibraryScope
import com.linkspace.app.feature.add.AddItemSheet
import com.linkspace.app.feature.add.AddItemViewModel
import com.linkspace.app.feature.browser.BrowserScreen
import com.linkspace.app.feature.data.DataManagementScreen
import com.linkspace.app.feature.data.PrivacyPolicyScreen
import com.linkspace.app.feature.detail.ItemDetailScreen
import com.linkspace.app.feature.library.titleFor
import com.linkspace.app.feature.collections.CollectionsScreen
import com.linkspace.app.feature.duplicates.DuplicatesScreen
import com.linkspace.app.feature.home.HomeScreen
import com.linkspace.app.widget.QuickAction
import com.linkspace.app.feature.inbox.InboxScreen
import com.linkspace.app.feature.onboarding.OnboardingScreen
import com.linkspace.app.feature.profile.ProfileScreen
import com.linkspace.app.feature.revisit.RevisitScreen
import com.linkspace.app.feature.search.SearchScreen
import com.linkspace.app.feature.settings.SettingsScreen
import com.linkspace.app.feature.trash.TrashScreen
import com.linkspace.app.feature.trash.TrashUndoHost
import com.linkspace.app.feature.trash.rememberTrashSnackbarState
import com.linkspace.app.feature.reader.ReaderScreen

@Composable
fun LinkSpaceNavHost(
    startRoute: String,
    pendingItemId: String? = null,
    onPendingItemHandled: () -> Unit = {},
    pendingAction: QuickAction? = null,
    onPendingActionHandled: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = TopLevelDestination.entries.any { top -> destination?.hierarchy?.any { it.route == top.route } == true }
    val onFabScreen = destination?.route == TopLevelDestination.HOME.route || destination?.route == TopLevelDestination.INBOX.route
    var adding by rememberSaveable { mutableStateOf(false) }
    var addKey by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val openItem: (String) -> Unit = { navController.navigate(Routes.item(it)) }
    // A tapped notification names an item; open it once the graph exists, never during onboarding.
    androidx.compose.runtime.LaunchedEffect(pendingItemId) {
        if (pendingItemId != null) {
            if (startRoute != Routes.ONBOARDING) openItem(pendingItemId)
            onPendingItemHandled()
        }
    }
    // A tap on a home-screen widget button. Ignored during onboarding.
    androidx.compose.runtime.LaunchedEffect(pendingAction) {
        if (pendingAction != null) {
            if (startRoute != Routes.ONBOARDING) when (pendingAction) {
                QuickAction.SAVE -> { addKey++; adding = true }
                QuickAction.SEARCH -> navController.navigate(Routes.search())
                QuickAction.REVISIT -> navController.navigate(TopLevelDestination.REVISIT.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
            }
            onPendingActionHandled()
        }
    }
    // Fixed height of the tab bar, so tab screens keep one bottom padding whether or not the bar is showing.
    val tabBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 80.dp
    val tabModifier = Modifier.background(MaterialTheme.colorScheme.background).padding(bottom = tabBottom)
    val pushIn: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { EnterTransition.None }
    val pushOut: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { ExitTransition.None }

    val snackbars = rememberTrashSnackbarState()
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { TrashUndoHost(snackbars) },
        floatingActionButton = {
            if (onFabScreen) {
                FloatingActionButton(
                    onClick = { addKey++; adding = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.add_open)) }
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    TopLevelDestination.entries.forEach { top ->
                        val selected = destination?.hierarchy?.any { it.route == top.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(top.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(if (selected) top.selectedIcon else top.icon, contentDescription = null) },
                            label = { Text(stringResource(top.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = LinkSpaceTheme.colors.elevated,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startRoute,
            // Only the top inset: the bar appears and vanishes mid-transition, and re-padding then makes the lists re-layout (the lag).
            modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
            // The old screen stays put underneath. Only the new or leaving one animates, and it is opaque, so nothing ghosts.
            enterTransition = { fadeIn(tween(150)) },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            composable(Routes.ONBOARDING) {
                Box(Modifier.navigationBarsPadding()) {
                    OnboardingScreen(
                        onFinished = {
                            navController.navigate(TopLevelDestination.HOME.route) {
                                popUpTo(Routes.ONBOARDING) { inclusive = true }
                            }
                        },
                    )
                }
            }
            composable(TopLevelDestination.HOME.route) { Box(tabModifier) { HomeScreen(onOpenItem = openItem, onOpenSearch = { navController.navigate(Routes.search()) }, onOpenList = { navController.navigate(Routes.search(it)) }) } }
            composable(TopLevelDestination.INBOX.route) { Box(tabModifier) { InboxScreen(onOpenItem = openItem) } }
            composable(TopLevelDestination.COLLECTIONS.route) {
                Box(tabModifier) { CollectionsScreen(onOpenScope = { navController.navigate(Routes.browse(it)) }) }
            }
            composable(
                Routes.BROWSE,
                arguments = listOf(navArgument("scope") { type = NavType.StringType }),
                enterTransition = pushIn,
                popExitTransition = pushOut,
            ) { entry ->
                val scope = LibraryScope.fromKey(entry.arguments?.getString("scope"))
                BrowserScreen(
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding(),
                    title = if (scope is LibraryScope.Collection) "" else stringResource(titleFor(scope)),
                    subtitle = null,
                    onOpenItem = openItem,
                    onLeave = { navController.popBackStack() },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                Routes.ITEM,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
                enterTransition = pushIn,
                popExitTransition = pushOut,
            ) {
                ItemDetailScreen(onBack = { navController.popBackStack() }, onOpenReader = { navController.navigate(Routes.reader(it)) }, modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding())
            }
            composable(
                Routes.SEARCH,
                arguments = listOf(navArgument("list") { type = NavType.StringType; nullable = true; defaultValue = null }),
                enterTransition = pushIn,
                popExitTransition = pushOut,
            ) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenItem = openItem,
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding(),
                )
            }
            composable(Routes.SETTINGS, enterTransition = pushIn, popExitTransition = pushOut) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenData = { navController.navigate(Routes.DATA) },
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding(),
                )
            }
            composable(Routes.DATA, enterTransition = pushIn, popExitTransition = pushOut) {
                DataManagementScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                    onOpenTrash = { navController.navigate(Routes.TRASH) },
                    onOpenDuplicates = { navController.navigate(Routes.DUPLICATES) },
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding(),
                )
            }
            composable(Routes.DUPLICATES, enterTransition = pushIn, popExitTransition = pushOut) {
                DuplicatesScreen(onBack = { navController.popBackStack() }, modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding())
            }
            composable(Routes.TRASH, enterTransition = pushIn, popExitTransition = pushOut) {
                TrashScreen(onBack = { navController.popBackStack() }, modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding())
            }
            composable(Routes.READER, enterTransition = pushIn, popExitTransition = pushOut) {
                ReaderScreen(onBack = { navController.popBackStack() }, modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding())
            }
            composable(Routes.PRIVACY, enterTransition = pushIn, popExitTransition = pushOut) {
                PrivacyPolicyScreen(
                    onBack = { navController.popBackStack() },
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding(),
                )
            }
            composable(TopLevelDestination.REVISIT.route) { Box(tabModifier) { RevisitScreen(onOpenItem = openItem, onOpenSettings = { navController.navigate(Routes.SETTINGS) }) } }
            composable(TopLevelDestination.PROFILE.route) { Box(tabModifier) { ProfileScreen(onOpenSettings = { navController.navigate(Routes.SETTINGS) }, onOpenData = { navController.navigate(Routes.DATA) }, onOpenPrivacy = { navController.navigate(Routes.PRIVACY) }) } }
        }
    }

    if (adding) {
        // A fresh key per opening gives each Add sheet its own empty form.
        val addViewModel: AddItemViewModel = hiltViewModel(key = "add-$addKey")
        AddItemSheet(addViewModel, onClose = { adding = false }, onViewItem = openItem)
    }
}
