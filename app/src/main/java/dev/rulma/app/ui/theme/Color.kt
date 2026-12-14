package dev.rulma.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The launcher icon background is #D34516 and the app keeps that rust as its
 * primary accent. Supporting surfaces stay warm and neutral so the accent is
 * the only strong colour on screen; secondary and tertiary carry lighter rust
 * and bronze shades for tinting content.
 */
val IconRust = Color(0xFFD34516)

/** Lighter rust for text and icons on dark surfaces, where IconRust is too dim. */
val DarkRustAccent = Color(0xFFFFB59B)

internal val RulmaLightScheme: ColorScheme by lazy {
    lightColorScheme(
        primary = IconRust,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCCF),
        onPrimaryContainer = Color(0xFF3B0F00),
        inversePrimary = Color(0xFFFFB59B),
        secondary = Color(0xFF8C4A2F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF6DDD1),
        onSecondaryContainer = Color(0xFF33150A),
        tertiary = Color(0xFF7A5A2E),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF5E3C2),
        onTertiaryContainer = Color(0xFF2B1D05),
        background = Color(0xFFFFFBF8),
        onBackground = Color(0xFF1D1512),
        surface = Color(0xFFFFFBF8),
        onSurface = Color(0xFF1D1512),
        surfaceVariant = Color(0xFFF2EBE6),
        onSurfaceVariant = Color(0xFF5C5049),
        surfaceTint = IconRust,
        inverseSurface = Color(0xFF352D29),
        inverseOnSurface = Color(0xFFF7EFEA),
        outline = Color(0xFF8A7B73),
        outlineVariant = Color(0xFFDED4CD),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF5F1),
        surfaceContainer = Color(0xFFF5EFEA),
        surfaceContainerHigh = Color(0xFFEFE8E2),
        surfaceContainerHighest = Color(0xFFE8E0D9),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        scrim = Color.Black
    )
}

internal val RulmaDarkScheme: ColorScheme by lazy {
    darkColorScheme(
        primary = DarkRustAccent,
        onPrimary = Color(0xFF571C00),
        primaryContainer = Color(0xFF7C2D10),
        onPrimaryContainer = Color(0xFFFFDCCF),
        inversePrimary = Color(0xFFD34516),
        secondary = Color(0xFFE3B6A3),
        onSecondary = Color(0xFF442A1E),
        secondaryContainer = Color(0xFF5A3A2C),
        onSecondaryContainer = Color(0xFFFFDCCF),
        tertiary = Color(0xFFE9C27E),
        onTertiary = Color(0xFF412D00),
        tertiaryContainer = Color(0xFF5A3F10),
        onTertiaryContainer = Color(0xFFFFE2B0),
        background = Color(0xFF14110F),
        onBackground = Color(0xFFEFE6E1),
        surface = Color(0xFF14110F),
        onSurface = Color(0xFFEFE6E1),
        surfaceVariant = Color(0xFF342C27),
        onSurfaceVariant = Color(0xFFD4C5BC),
        surfaceTint = Color(0xFFFFB59B),
        inverseSurface = Color(0xFFEFE6E1),
        inverseOnSurface = Color(0xFF342C27),
        outline = Color(0xFFA1938B),
        outlineVariant = Color(0xFF4C423C),
        surfaceContainerLowest = Color(0xFF0E0C0A),
        surfaceContainerLow = Color(0xFF1B1715),
        surfaceContainer = Color(0xFF201C19),
        surfaceContainerHigh = Color(0xFF2A2420),
        surfaceContainerHighest = Color(0xFF352E29),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        scrim = Color.Black
    )
}
