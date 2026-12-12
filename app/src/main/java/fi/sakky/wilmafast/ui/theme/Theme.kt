package fi.sakky.wilmafast.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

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
 * Exposed so the Settings previews can show exactly what each theme will look
 * like before the user picks it.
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
    // The curated palettes are the brand; dynamic color can still be opted into.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = remember(colorTheme, darkTheme, dynamicColor, context) {
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            else -> colorTheme.colorScheme(darkTheme)
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RulmaTypography,
        content = content
    )
}
