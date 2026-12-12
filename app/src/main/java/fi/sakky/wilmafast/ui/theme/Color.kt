package fi.sakky.wilmafast.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// Brand anchor
// ---------------------------------------------------------------------------
// The launcher icon background is #D34516. Every theme below is built around
// either that exact hue or another fully saturated, high-energy accent, with
// crisp neutral surfaces rather than washed-out pastel containers.
val IconRust = Color(0xFFD34516)

// ---------------------------------------------------------------------------
// Theme metadata
// ---------------------------------------------------------------------------

/**
 * Selectable app color themes. [storageKey] is written to SharedPreferences and
 * must stay stable so existing user choices keep working across upgrades.
 */
enum class AppColorTheme(
    val storageKey: String,
    val label: String,
    val description: String
) {
    ICON_VIBRANT(
        "icon_vibrant",
        "Icon Vibrant",
        "Exact Rulma icon rust with rich warm accents"
    ),
    EMERALD(
        "emerald",
        "Emerald",
        "Vivid green with deep, clean contrast"
    ),
    CRIMSON(
        "crimson",
        "Crimson Coral",
        "Hot coral red with an electric violet kick"
    ),
    MONOCHROME(
        "monochrome",
        "Monochrome",
        "Maximum-contrast black and white"
    );

    companion object {
        val DEFAULT = ICON_VIBRANT

        fun fromStorageKey(value: String?): AppColorTheme =
            entries.firstOrNull { it.storageKey == value } ?: DEFAULT
    }
}

// ---------------------------------------------------------------------------
// Palette building blocks
// ---------------------------------------------------------------------------

@Immutable
internal data class AccentPalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val inversePrimary: Color
)

@Immutable
internal data class SurfacePalette(
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color
)

@Immutable
internal data class ThemePalette(
    val accent: AccentPalette,
    val surface: SurfacePalette
)

// ---------------------------------------------------------------------------
// 1. Icon Vibrant (default) – the launcher icon's ember orange
// ---------------------------------------------------------------------------

private val IconVibrantLight = ThemePalette(
    accent = AccentPalette(
        primary = IconRust,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD8C9),
        onPrimaryContainer = Color(0xFF3B0A00),
        secondary = Color(0xFF8E3B1F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9C9),
        onSecondaryContainer = Color(0xFF3A0E00),
        tertiary = Color(0xFF7A5200),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD166),
        onTertiaryContainer = Color(0xFF2A1A00),
        inversePrimary = Color(0xFFFFB59B)
    ),
    surface = SurfacePalette(
        background = Color(0xFFFFF8F6),
        surface = Color(0xFFFFF8F6),
        onSurface = Color(0xFF21110C),
        onSurfaceVariant = Color(0xFF5B3F36),
        surfaceVariant = Color(0xFFF6DCD2),
        outline = Color(0xFF8E6757),
        outlineVariant = Color(0xFFD0A795),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF1EB),
        surfaceContainer = Color(0xFFFFE5DC),
        surfaceContainerHigh = Color(0xFFFFD7CA),
        surfaceContainerHighest = Color(0xFFFFC9B8),
        inverseSurface = Color(0xFF3A2A24),
        inverseOnSurface = Color(0xFFFFEDE6)
    )
)

private val IconVibrantDark = ThemePalette(
    accent = AccentPalette(
        primary = IconRust,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF8A2E12),
        onPrimaryContainer = Color(0xFFFFDAD0),
        secondary = Color(0xFFD98E6C),
        onSecondary = Color(0xFF3A0A00),
        secondaryContainer = Color(0xFF6B2B14),
        onSecondaryContainer = Color(0xFFFFDAD0),
        tertiary = Color(0xFFE3B25C),
        onTertiary = Color(0xFF3A2500),
        tertiaryContainer = Color(0xFF5A3D00),
        onTertiaryContainer = Color(0xFFFFE0A3),
        inversePrimary = IconRust
    ),
    surface = SurfacePalette(
        background = Color(0xFF050302),
        surface = Color(0xFF050302),
        onSurface = Color(0xFFF7E9E3),
        onSurfaceVariant = Color(0xFFE0C6BC),
        surfaceVariant = Color(0xFF3E2C26),
        outline = Color(0xFFB89A8F),
        outlineVariant = Color(0xFF6B4F46),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0B0706),
        surfaceContainer = Color(0xFF130D0B),
        surfaceContainerHigh = Color(0xFF1C1411),
        surfaceContainerHighest = Color(0xFF271B17),
        inverseSurface = Color(0xFFF7E9E3),
        inverseOnSurface = Color(0xFF2C2624)
    )
)

// ---------------------------------------------------------------------------
// 2. Emerald – vivid green
// ---------------------------------------------------------------------------

private val EmeraldLight = ThemePalette(
    accent = AccentPalette(
        primary = Color(0xFF007A4F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFA6F5CE),
        onPrimaryContainer = Color(0xFF00210F),
        secondary = Color(0xFF00696E),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFF9CF1F2),
        onSecondaryContainer = Color(0xFF002022),
        tertiary = Color(0xFF7C5800),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDEA8),
        onTertiaryContainer = Color(0xFF2A1C00),
        inversePrimary = Color(0xFF72E0A8)
    ),
    surface = SurfacePalette(
        background = Color(0xFFF6FBF7),
        surface = Color(0xFFF6FBF7),
        onSurface = Color(0xFF0E1F16),
        onSurfaceVariant = Color(0xFF3F4F45),
        surfaceVariant = Color(0xFFD9E6DC),
        outline = Color(0xFF5F7A6A),
        outlineVariant = Color(0xFFB4C9BC),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEDF6F0),
        surfaceContainer = Color(0xFFE1EFE6),
        surfaceContainerHigh = Color(0xFFD2E5DA),
        surfaceContainerHighest = Color(0xFFC3DBCE),
        inverseSurface = Color(0xFF26332B),
        inverseOnSurface = Color(0xFFE7F2EA)
    )
)

private val EmeraldDark = ThemePalette(
    accent = AccentPalette(
        primary = Color(0xFF72E0A8),
        onPrimary = Color(0xFF00391F),
        primaryContainer = Color(0xFF005230),
        onPrimaryContainer = Color(0xFFA6F5CE),
        secondary = Color(0xFF80D4D8),
        onSecondary = Color(0xFF003638),
        secondaryContainer = Color(0xFF004F52),
        onSecondaryContainer = Color(0xFF9CF1F2),
        tertiary = Color(0xFFE6C06A),
        onTertiary = Color(0xFF412D00),
        tertiaryContainer = Color(0xFF5E4200),
        onTertiaryContainer = Color(0xFFFFDEA8),
        inversePrimary = Color(0xFF007A4F)
    ),
    surface = SurfacePalette(
        background = Color(0xFF060D09),
        surface = Color(0xFF060D09),
        onSurface = Color(0xFFDBEADF),
        onSurfaceVariant = Color(0xFFB6CBBE),
        surfaceVariant = Color(0xFF2A3B31),
        outline = Color(0xFF829A8B),
        outlineVariant = Color(0xFF3B5145),
        surfaceContainerLowest = Color(0xFF020604),
        surfaceContainerLow = Color(0xFF0E1A13),
        surfaceContainer = Color(0xFF14231A),
        surfaceContainerHigh = Color(0xFF1C3024),
        surfaceContainerHighest = Color(0xFF263E2F),
        inverseSurface = Color(0xFFDBEADF),
        inverseOnSurface = Color(0xFF18261C)
    )
)

// ---------------------------------------------------------------------------
// 3. Crimson Coral – hot coral red + electric violet
// ---------------------------------------------------------------------------

private val CrimsonLight = ThemePalette(
    accent = AccentPalette(
        primary = Color(0xFFD31E45),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9DF),
        onPrimaryContainer = Color(0xFF400013),
        secondary = Color(0xFF6A3DE8),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE8DEFF),
        onSecondaryContainer = Color(0xFF22005E),
        tertiary = Color(0xFF9A4600),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDCC4),
        onTertiaryContainer = Color(0xFF321200),
        inversePrimary = Color(0xFFFFB2BF)
    ),
    surface = SurfacePalette(
        background = Color(0xFFFFF8F8),
        surface = Color(0xFFFFF8F8),
        onSurface = Color(0xFF231017),
        onSurfaceVariant = Color(0xFF5D3B44),
        surfaceVariant = Color(0xFFF5D9DE),
        outline = Color(0xFF926F76),
        outlineVariant = Color(0xFFD6B3B9),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF0F1),
        surfaceContainer = Color(0xFFFFE4E7),
        surfaceContainerHigh = Color(0xFFFFD5DA),
        surfaceContainerHighest = Color(0xFFFFC6CD),
        inverseSurface = Color(0xFF3A2429),
        inverseOnSurface = Color(0xFFFFEDEF)
    )
)

private val CrimsonDark = ThemePalette(
    accent = AccentPalette(
        primary = Color(0xFFFFB2BF),
        onPrimary = Color(0xFF65001C),
        primaryContainer = Color(0xFF90002A),
        onPrimaryContainer = Color(0xFFFFD9DF),
        secondary = Color(0xFFCDBDFF),
        onSecondary = Color(0xFF290067),
        secondaryContainer = Color(0xFF3F009B),
        onSecondaryContainer = Color(0xFFE8DEFF),
        tertiary = Color(0xFFFFB786),
        onTertiary = Color(0xFF522300),
        tertiaryContainer = Color(0xFF743300),
        onTertiaryContainer = Color(0xFFFFDCC4),
        inversePrimary = Color(0xFFD31E45)
    ),
    surface = SurfacePalette(
        background = Color(0xFF0E0709),
        surface = Color(0xFF0E0709),
        onSurface = Color(0xFFF7DEE3),
        onSurfaceVariant = Color(0xFFDDC0C6),
        surfaceVariant = Color(0xFF453036),
        outline = Color(0xFFAE8B92),
        outlineVariant = Color(0xFF583F45),
        surfaceContainerLowest = Color(0xFF070304),
        surfaceContainerLow = Color(0xFF1B1114),
        surfaceContainer = Color(0xFF24161A),
        surfaceContainerHigh = Color(0xFF301E23),
        surfaceContainerHighest = Color(0xFF3D272D),
        inverseSurface = Color(0xFFF7DEE3),
        inverseOnSurface = Color(0xFF2A171C)
    )
)

// ---------------------------------------------------------------------------
// 4. Monochrome – maximum contrast black and white
// ---------------------------------------------------------------------------

private val MonochromeLight = ThemePalette(
    accent = AccentPalette(
        primary = Color(0xFF0A0A0A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE6E6E6),
        onPrimaryContainer = Color(0xFF000000),
        secondary = Color(0xFF3D3D3D),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCDCDC),
        onSecondaryContainer = Color(0xFF101010),
        tertiary = Color(0xFF575757),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE8E8E8),
        onTertiaryContainer = Color(0xFF0A0A0A),
        inversePrimary = Color(0xFFFFFFFF)
    ),
    surface = SurfacePalette(
        background = Color(0xFFFFFFFF),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF000000),
        onSurfaceVariant = Color(0xFF3A3A3A),
        surfaceVariant = Color(0xFFE9E9E9),
        outline = Color(0xFF5A5A5A),
        outlineVariant = Color(0xFFB5B5B5),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F4F4),
        surfaceContainer = Color(0xFFEAEAEA),
        surfaceContainerHigh = Color(0xFFDEDEDE),
        surfaceContainerHighest = Color(0xFFD1D1D1),
        inverseSurface = Color(0xFF171717),
        inverseOnSurface = Color(0xFFFFFFFF)
    )
)

private val MonochromeDark = ThemePalette(
    accent = AccentPalette(
        primary = Color(0xFFFFFFFF),
        onPrimary = Color(0xFF000000),
        primaryContainer = Color(0xFF303030),
        onPrimaryContainer = Color(0xFFFFFFFF),
        secondary = Color(0xFFD6D6D6),
        onSecondary = Color(0xFF000000),
        secondaryContainer = Color(0xFF444444),
        onSecondaryContainer = Color(0xFFFFFFFF),
        tertiary = Color(0xFFBDBDBD),
        onTertiary = Color(0xFF000000),
        tertiaryContainer = Color(0xFF4F4F4F),
        onTertiaryContainer = Color(0xFFFFFFFF),
        inversePrimary = Color(0xFF000000)
    ),
    surface = SurfacePalette(
        background = Color(0xFF050505),
        surface = Color(0xFF050505),
        onSurface = Color(0xFFFFFFFF),
        onSurfaceVariant = Color(0xFFD0D0D0),
        surfaceVariant = Color(0xFF2A2A2A),
        outline = Color(0xFFA0A0A0),
        outlineVariant = Color(0xFF474747),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF161616),
        surfaceContainer = Color(0xFF1E1E1E),
        surfaceContainerHigh = Color(0xFF2A2A2A),
        surfaceContainerHighest = Color(0xFF363636),
        inverseSurface = Color(0xFFFFFFFF),
        inverseOnSurface = Color(0xFF111111)
    )
)

internal fun AppColorTheme.palette(dark: Boolean): ThemePalette = when (this) {
    AppColorTheme.ICON_VIBRANT -> if (dark) IconVibrantDark else IconVibrantLight
    AppColorTheme.EMERALD -> if (dark) EmeraldDark else EmeraldLight
    AppColorTheme.CRIMSON -> if (dark) CrimsonDark else CrimsonLight
    AppColorTheme.MONOCHROME -> if (dark) MonochromeDark else MonochromeLight
}

// ---------------------------------------------------------------------------
// Shared error roles (Material 3 defaults, tuned for each mode)
// ---------------------------------------------------------------------------

internal val LightError = Color(0xFFB3261E)
internal val LightOnError = Color(0xFFFFFFFF)
internal val LightErrorContainer = Color(0xFFFFDAD6)
internal val LightOnErrorContainer = Color(0xFF410002)

internal val DarkError = Color(0xFFFFB4AB)
internal val DarkOnError = Color(0xFF690005)
internal val DarkErrorContainer = Color(0xFF93000A)
internal val DarkOnErrorContainer = Color(0xFFFFDAD6)
