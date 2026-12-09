package com.linkspace.app.domain.model

enum class ThemeMode {
    DARK, LIGHT, SYSTEM;

    companion object {
        fun fromName(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: DARK
    }
}

enum class ViewMode {
    GRID, LIST;

    companion object {
        fun fromName(name: String?): ViewMode = entries.firstOrNull { it.name == name } ?: GRID
    }
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val onboardingCompleted: Boolean = false,
    val viewMode: ViewMode = ViewMode.GRID,
)
