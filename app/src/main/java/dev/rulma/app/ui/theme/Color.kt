package dev.rulma.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Rulma's blue header, matching the reference screen. */
val RulmaHeaderBlue = Color(0xFF0067A0)

/** Primary blue used in the light scheme and as the brand accent. */
val IconBlue = Color(0xFF0067A0)

/** Lighter blue for controls on dark surfaces. */
val DarkBlueAccent = Color(0xFF64B5F6)

/** Coloured stripes on the home-screen cards. */
val RulmaCardStripeBlue = Color(0xFF2979FF)
val RulmaCardStripeCyan = Color(0xFF29B6F6)
val RulmaCardStripeGreen = Color(0xFF43A047)
val RulmaCardStripeYellow = Color(0xFFF2C94C)
val RulmaCardStripeOrange = Color(0xFFF2994A)

internal val RulmaLightScheme: ColorScheme by lazy {
    lightColorScheme(
        primary = IconBlue,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCFE5FF),
        onPrimaryContainer = Color(0xFF001D33),
        inversePrimary = DarkBlueAccent,
        secondary = Color(0xFF006874),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFF97F0FF),
        onSecondaryContainer = Color(0xFF001F24),
        tertiary = Color(0xFF2E6A31),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFB4F0B2),
        onTertiaryContainer = Color(0xFF002105),
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF1A1A1A),
        surface = Color(0xFFFAFAFA),
        onSurface = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFFE8E8E8),
        onSurfaceVariant = Color(0xFF4A4A4A),
        surfaceTint = IconBlue,
        inverseSurface = Color(0xFF303030),
        inverseOnSurface = Color(0xFFF2F2F2),
        outline = Color(0xFF6E6E6E),
        outlineVariant = Color(0xFFD0D0D0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF3F3F3),
        surfaceContainer = Color(0xFFEDEDED),
        surfaceContainerHigh = Color(0xFFE6E6E6),
        surfaceContainerHighest = Color(0xFFDFDFDF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        scrim = Color.Black
    )
}

internal val RulmaDarkScheme: ColorScheme by lazy {
    darkColorScheme(
        primary = DarkBlueAccent,
        onPrimary = Color(0xFF002F4F),
        primaryContainer = Color(0xFF004A77),
        onPrimaryContainer = Color(0xFFCFE5FF),
        inversePrimary = IconBlue,
        secondary = Color(0xFF4DD0E1),
        onSecondary = Color(0xFF00363D),
        secondaryContainer = Color(0xFF00505A),
        onSecondaryContainer = Color(0xFFCDEFF4),
        tertiary = Color(0xFF81C784),
        onTertiary = Color(0xFF00391A),
        tertiaryContainer = Color(0xFF1B5E20),
        onTertiaryContainer = Color(0xFFC8E6C9),
        background = Color(0xFF121212),
        onBackground = Color(0xFFF2F2F2),
        surface = Color(0xFF121212),
        onSurface = Color(0xFFF2F2F2),
        surfaceVariant = Color(0xFF262626),
        onSurfaceVariant = Color(0xFFB3B3B3),
        surfaceTint = DarkBlueAccent,
        inverseSurface = Color(0xFFF2F2F2),
        inverseOnSurface = Color(0xFF262626),
        outline = Color(0xFF9E9E9E),
        outlineVariant = Color(0xFF3D3D3D),
        surfaceContainerLowest = Color(0xFF0D0D0D),
        surfaceContainerLow = Color(0xFF1C1C1C),
        surfaceContainer = Color(0xFF262626),
        surfaceContainerHigh = Color(0xFF303030),
        surfaceContainerHighest = Color(0xFF3A3A3A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        scrim = Color.Black
    )
}
