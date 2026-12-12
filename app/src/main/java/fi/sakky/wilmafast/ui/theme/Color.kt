package fi.sakky.wilmafast.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The launcher icon background is #D34516 and the app uses exactly that rust
 * as its only accent. There is deliberately no runtime palette switching: one
 * static scheme per appearance mode keeps theme construction off the hot path.
 */
val IconRust = Color(0xFFD34516)

internal val RulmaLightScheme: ColorScheme by lazy {
    lightColorScheme(
        primary = IconRust,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD8C9),
        onPrimaryContainer = Color(0xFF3B0A00),
        inversePrimary = Color(0xFFFFB59B),
        secondary = Color(0xFF8E3B1F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9C9),
        onSecondaryContainer = Color(0xFF3A0E00),
        tertiary = Color(0xFF7A5200),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD166),
        onTertiaryContainer = Color(0xFF2A1A00),
        background = Color(0xFFFFF8F6),
        onBackground = Color(0xFF21110C),
        surface = Color(0xFFFFF8F6),
        onSurface = Color(0xFF21110C),
        surfaceVariant = Color(0xFFF6DCD2),
        onSurfaceVariant = Color(0xFF5B3F36),
        surfaceTint = IconRust,
        inverseSurface = Color(0xFF3A2A24),
        inverseOnSurface = Color(0xFFFFEDE6),
        outline = Color(0xFF8E6757),
        outlineVariant = Color(0xFFD0A795),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF1EB),
        surfaceContainer = Color(0xFFFFE5DC),
        surfaceContainerHigh = Color(0xFFFFD7CA),
        surfaceContainerHighest = Color(0xFFFFC9B8),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        scrim = Color.Black
    )
}

internal val RulmaDarkScheme: ColorScheme by lazy {
    darkColorScheme(
        primary = IconRust,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF8A2E12),
        onPrimaryContainer = Color(0xFFFFDAD0),
        inversePrimary = IconRust,
        secondary = Color(0xFFD98E6C),
        onSecondary = Color(0xFF3A0A00),
        secondaryContainer = Color(0xFF6B2B14),
        onSecondaryContainer = Color(0xFFFFDAD0),
        tertiary = Color(0xFFE3B25C),
        onTertiary = Color(0xFF3A2500),
        tertiaryContainer = Color(0xFF5A3D00),
        onTertiaryContainer = Color(0xFFFFE0A3),
        background = Color(0xFF050302),
        onBackground = Color(0xFFF7E9E3),
        surface = Color(0xFF050302),
        onSurface = Color(0xFFF7E9E3),
        surfaceVariant = Color(0xFF3E2C26),
        onSurfaceVariant = Color(0xFFE0C6BC),
        surfaceTint = IconRust,
        inverseSurface = Color(0xFFF7E9E3),
        inverseOnSurface = Color(0xFF2C2624),
        outline = Color(0xFFB89A8F),
        outlineVariant = Color(0xFF6B4F46),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0B0706),
        surfaceContainer = Color(0xFF130D0B),
        surfaceContainerHigh = Color(0xFF1C1411),
        surfaceContainerHighest = Color(0xFF271B17),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        scrim = Color.Black
    )
}
