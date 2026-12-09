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
    val forgottenDays: Int = DEFAULT_FORGOTTEN_DAYS,
    /** Master switch for every notification LinkSpace posts. Android's own permission still applies on top. */
    val notificationsEnabled: Boolean = true,
    val dailyNudge: Boolean = false,
    /** Crash reports go to Firebase Crashlytics only if the user turns this on (and the build has Firebase). */
    val crashReports: Boolean = false,
    val weeklyRecap: Boolean = false,
    /** Preferred time for reminders set with a preset, and for the daily and weekly notifications. */
    val reminderMinute: Int = 9 * 60,
    val quietHoursEnabled: Boolean = false,
    val quietStartMinute: Int = 22 * 60,
    val quietEndMinute: Int = 7 * 60,
) {
    companion object {
        const val DEFAULT_FORGOTTEN_DAYS = 30
        val FORGOTTEN_DAY_OPTIONS = listOf(7, 14, 30, 60, 90)
    }
}
