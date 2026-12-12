package fi.sakky.wilmafast.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemePaletteTest {

    @Test
    fun unknownColorThemeKeyFallsBackToIconVibrant() {
        assertEquals(AppColorTheme.ICON_VIBRANT, AppColorTheme.fromStorageKey(null))
        assertEquals(AppColorTheme.ICON_VIBRANT, AppColorTheme.fromStorageKey("does_not_exist"))
    }

    @Test
    fun everyColorThemeKeyRoundTrips() {
        AppColorTheme.entries.forEach { theme ->
            assertEquals(theme, AppColorTheme.fromStorageKey(theme.storageKey))
        }
        assertEquals(
            AppColorTheme.entries.size,
            AppColorTheme.entries.map { it.storageKey }.distinct().size
        )
    }

    @Test
    fun unknownAppearanceModeFallsBackToSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageKey("NOPE"))
        ThemeMode.entries.forEach { mode ->
            assertEquals(mode, ThemeMode.fromStorageKey(mode.name))
        }
    }

    @Test
    fun defaultThemeUsesExactIconRustInBothModes() {
        listOf(false, true).forEach { dark ->
            val scheme = AppColorTheme.DEFAULT.colorScheme(darkTheme = dark)
            assertEquals(
                "Default ${if (dark) "dark" else "light"} primary must be the icon rust",
                IconRust,
                scheme.primary
            )
        }
    }

    @Test
    fun electricBlueThemeIsGoneAndFallsBackToDefault() {
        assertTrue(AppColorTheme.entries.none { it.storageKey.contains("blue") })
        assertEquals(
            AppColorTheme.DEFAULT,
            AppColorTheme.fromStorageKey("electric_blue")
        )
    }

    @Test
    fun everyThemePassesCoreContrastTargets() {
        AppColorTheme.entries.forEach { theme ->
            listOf(false, true).forEach { dark ->
                val scheme = theme.colorScheme(darkTheme = dark)
                val mode = if (dark) "dark" else "light"

                assertContrast("$mode primary", 4.5, scheme.primary, scheme.onPrimary)
                assertContrast(
                    "$mode primary container",
                    4.5,
                    scheme.primaryContainer,
                    scheme.onPrimaryContainer
                )
                assertContrast("$mode secondary", 4.5, scheme.secondary, scheme.onSecondary)
                assertContrast(
                    "$mode secondary container",
                    4.5,
                    scheme.secondaryContainer,
                    scheme.onSecondaryContainer
                )
                assertContrast("$mode tertiary", 4.5, scheme.tertiary, scheme.onTertiary)
                assertContrast(
                    "$mode tertiary container",
                    4.5,
                    scheme.tertiaryContainer,
                    scheme.onTertiaryContainer
                )
                assertContrast("$mode body text", 7.0, scheme.surface, scheme.onSurface)
                assertContrast("$mode muted text", 4.5, scheme.surface, scheme.onSurfaceVariant)
                assertContrast("$mode outline", 3.0, scheme.surface, scheme.outline)
                assertContrast("$mode error", 4.5, scheme.error, scheme.onError)
            }
        }
    }

    private fun assertContrast(
        label: String,
        minimum: Double,
        foreground: Color,
        background: Color
    ) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(
            "$label contrast ${"%.2f".format(ratio)} is below $minimum",
            ratio >= minimum
        )
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val first = relativeLuminance(a)
        val second = relativeLuminance(b)
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) {
                value / 12.92
            } else {
                ((value + 0.055) / 1.055).pow(2.4)
            }
        }

        return 0.2126 * linear(color.red) +
            0.7152 * linear(color.green) +
            0.0722 * linear(color.blue)
    }
}
