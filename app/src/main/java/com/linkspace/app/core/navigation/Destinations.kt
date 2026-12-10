package com.linkspace.app.core.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Person
import androidx.compose.ui.graphics.vector.ImageVector
import com.linkspace.app.R

object Routes {
    const val ONBOARDING = "onboarding"
    const val BROWSE = "browse/{scope}"
    const val ITEM = "item/{id}"
    const val SEARCH = "search?list={list}"
    const val SETTINGS = "settings"
    const val DATA = "data"
    const val PRIVACY = "privacy"
    const val TRASH = "trash"
    const val DUPLICATES = "duplicates"
    const val READER = "reader/{id}"

    fun browse(scope: com.linkspace.app.domain.model.LibraryScope) = "browse/${android.net.Uri.encode(scope.key)}"
    fun search(listId: String? = null) = if (listId == null) "search" else "search?list=$listId"
    fun item(id: String) = "item/$id"
    fun reader(id: String) = "reader/$id"
}

enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME("home", R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    INBOX("inbox", R.string.nav_inbox, Icons.Outlined.Inbox, Icons.Filled.Inbox),
    COLLECTIONS("collections", R.string.nav_collections, Icons.Outlined.FolderOpen, Icons.Filled.Folder),
    REVISIT("revisit", R.string.nav_revisit, Icons.Outlined.History, Icons.Filled.History),
    PROFILE("profile", R.string.nav_profile, Icons.Outlined.Person, Icons.Filled.Person),
}
