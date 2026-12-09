package com.linkspace.app.feature.collections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** Icon and colour choices for collections. Keys are what the database stores. */
object CollectionStyle {
    const val DEFAULT_ICON = "folder"

    val icons: Map<String, ImageVector> = linkedMapOf(
        "folder" to Icons.Outlined.Folder,
        "star" to Icons.Outlined.Star,
        "bookmark" to Icons.Outlined.Bookmark,
        "heart" to Icons.Outlined.Favorite,
        "work" to Icons.Outlined.Work,
        "home" to Icons.Outlined.Home,
        "book" to Icons.Outlined.MenuBook,
        "school" to Icons.Outlined.School,
        "movie" to Icons.Outlined.Movie,
        "music" to Icons.Outlined.MusicNote,
        "shopping" to Icons.Outlined.ShoppingCart,
        "travel" to Icons.Outlined.Flight,
        "code" to Icons.Outlined.Code,
        "idea" to Icons.Outlined.Lightbulb,
    )

    /** Hex strings, so they can be stored as plain text. */
    val colors: List<String> = listOf("#45D4F0", "#39C98A", "#F87171", "#F5B74A", "#A78BFA", "#F472B6", "#60A5FA", "#94A3B8")

    fun icon(key: String?): ImageVector = icons[key] ?: icons.getValue(DEFAULT_ICON)

    fun color(hex: String?): Color? = hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
}
