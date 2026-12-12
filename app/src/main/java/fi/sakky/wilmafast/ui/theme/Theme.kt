package fi.sakky.wilmafast.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/** Light / dark / follow-system appearance mode, persisted alongside the palette. */
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromStorageKey(value: String?): ThemeMode =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

/**
 * Resolves a palette into a Material 3 [ColorScheme] for the requested mode.
 * Only the selected scheme is built; no wallpaper/dynamic-color lookup runs.
 */
fun AppColorTheme.colorScheme(darkTheme: Boolean): ColorScheme {
    val palette = palette(darkTheme)
    return if (darkTheme) palette.toDarkColorScheme() else palette.toLightColorScheme()
}

private fun ThemePalette.toLightColorScheme(): ColorScheme {
    val a = accent
    val s = surface
    return lightColorScheme(
        primary = a.primary,
        onPrimary = a.onPrimary,
        primaryContainer = a.primaryContainer,
        onPrimaryContainer = a.onPrimaryContainer,
        inversePrimary = a.inversePrimary,
        secondary = a.secondary,
        onSecondary = a.onSecondary,
        secondaryContainer = a.secondaryContainer,
        onSecondaryContainer = a.onSecondaryContainer,
        tertiary = a.tertiary,
        onTertiary = a.onTertiary,
        tertiaryContainer = a.tertiaryContainer,
        onTertiaryContainer = a.onTertiaryContainer,
        background = s.background,
        onBackground = s.onSurface,
        surface = s.surface,
        onSurface = s.onSurface,
        surfaceVariant = s.surfaceVariant,
        onSurfaceVariant = s.onSurfaceVariant,
        surfaceTint = a.primary,
        inverseSurface = s.inverseSurface,
        inverseOnSurface = s.inverseOnSurface,
        outline = s.outline,
        outlineVariant = s.outlineVariant,
        surfaceContainerLowest = s.surfaceContainerLowest,
        surfaceContainerLow = s.surfaceContainerLow,
        surfaceContainer = s.surfaceContainer,
        surfaceContainerHigh = s.surfaceContainerHigh,
        surfaceContainerHighest = s.surfaceContainerHighest,
        error = LightError,
        onError = LightOnError,
        errorContainer = LightErrorContainer,
        onErrorContainer = LightOnErrorContainer,
        scrim = Color.Black
    )
}

private fun ThemePalette.toDarkColorScheme(): ColorScheme {
    val a = accent
    val s = surface
    return darkColorScheme(
        primary = a.primary,
        onPrimary = a.onPrimary,
        primaryContainer = a.primaryContainer,
        onPrimaryContainer = a.onPrimaryContainer,
        inversePrimary = a.inversePrimary,
        secondary = a.secondary,
        onSecondary = a.onSecondary,
        secondaryContainer = a.secondaryContainer,
        onSecondaryContainer = a.onSecondaryContainer,
        tertiary = a.tertiary,
        onTertiary = a.onTertiary,
        tertiaryContainer = a.tertiaryContainer,
        onTertiaryContainer = a.onTertiaryContainer,
        background = s.background,
        onBackground = s.onSurface,
        surface = s.surface,
        onSurface = s.onSurface,
        surfaceVariant = s.surfaceVariant,
        onSurfaceVariant = s.onSurfaceVariant,
        surfaceTint = a.primary,
        inverseSurface = s.inverseSurface,
        inverseOnSurface = s.inverseOnSurface,
        outline = s.outline,
        outlineVariant = s.outlineVariant,
        surfaceContainerLowest = s.surfaceContainerLowest,
        surfaceContainerLow = s.surfaceContainerLow,
        surfaceContainer = s.surfaceContainer,
        surfaceContainerHigh = s.surfaceContainerHigh,
        surfaceContainerHighest = s.surfaceContainerHighest,
        error = DarkError,
        onError = DarkOnError,
        errorContainer = DarkErrorContainer,
        onErrorContainer = DarkOnErrorContainer,
        scrim = Color.Black
    )
}

@Composable
fun WilmaFastTheme(
    colorTheme: AppColorTheme = AppColorTheme.DEFAULT,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = remember(colorTheme, darkTheme) {
        colorTheme.colorScheme(darkTheme)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RulmaTypography,
        content = content
    )
}
