package com.linkspace.app.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.linkspace.app.domain.model.ThemeMode

/** Colours Material 3 has no slot for. Read them through [LinkSpaceTheme.colors]. */
@Immutable
data class LinkSpaceColors(
    val success: Color,
    val elevated: Color,
    val border: Color,
)

private val DarkExtras = LinkSpaceColors(success = Mint, elevated = NightElevated, border = NightBorder)
private val LightExtras = LinkSpaceColors(success = DaySuccess, elevated = DayElevated, border = DayBorder)

private val LocalLinkSpaceColors = staticCompositionLocalOf { DarkExtras }

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Cyan,
    onPrimary = OnCyan,
    primaryContainer = NightElevated,
    onPrimaryContainer = Cyan,
    secondary = Cyan,
    onSecondary = OnCyan,
    background = NightBackground,
    onBackground = NightTextPrimary,
    surface = NightSurface,
    onSurface = NightTextPrimary,
    surfaceVariant = NightElevated,
    onSurfaceVariant = NightTextSecondary,
    surfaceContainerLowest = NightBackground,
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightElevated,
    surfaceContainerHighest = NightElevated,
    outline = NightBorder,
    outlineVariant = NightBorder,
    error = Coral,
    onError = OnCyan,
)

private val LightScheme: ColorScheme = lightColorScheme(
    primary = DayAccent,
    onPrimary = Color.White,
    primaryContainer = DayElevated,
    onPrimaryContainer = DayAccent,
    secondary = DayAccent,
    onSecondary = Color.White,
    background = DayBackground,
    onBackground = DayTextPrimary,
    surface = DaySurface,
    onSurface = DayTextPrimary,
    surfaceVariant = DayElevated,
    onSurfaceVariant = DayTextSecondary,
    surfaceContainerLowest = DaySurface,
    surfaceContainerLow = DaySurface,
    surfaceContainer = DaySurface,
    surfaceContainerHigh = DayElevated,
    surfaceContainerHighest = DayElevated,
    outline = DayBorder,
    outlineVariant = DayBorder,
    error = DayError,
    onError = Color.White,
)

@Composable
fun LinkSpaceTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalLinkSpaceColors provides if (dark) DarkExtras else LightExtras) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = LinkSpaceTypography,
            shapes = LinkSpaceShapes,
            content = content,
        )
    }
}

object LinkSpaceTheme {
    val colors: LinkSpaceColors
        @Composable @ReadOnlyComposable get() = LocalLinkSpaceColors.current
}
