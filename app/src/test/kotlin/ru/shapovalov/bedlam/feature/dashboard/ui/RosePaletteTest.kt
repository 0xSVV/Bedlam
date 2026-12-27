package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class RosePaletteTest {
    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `a monochrome palette stays neutral except for the scheme's error color`(dark: Boolean) {
        val colors = scheme(dark, Color.Gray).copy(error = Color.Green, errorContainer = Color(0xFF004D00))
        val rose = RosePalette(colors, dynamicColor = true)
        val accents = ConnectionButtonStage.entries.filterNot { it == ConnectionButtonStage.Failed }.map(rose::accent)
        for (color in accents + listOf(rose.ink, rose.rimClosed, rose.rimOpen)) {
            val spread = maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)
            assertTrue(spread <= 2f / 255f, "Unexpected tint in $color")
        }
        val failure = rose.accent(ConnectionButtonStage.Failed)
        assertTrue(failure.green > maxOf(failure.red, failure.blue))
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `the open flower follows cool and warm accents and keeps the white icon legible`(dark: Boolean) {
        for (seed in listOf(Color(0xFF1565C0), Color(0xFFD56718))) {
            val rose = RosePalette(scheme(dark, seed), dynamicColor = true)
            val bloom = rose.accent(ConnectionButtonStage.Connected)
            assertEquals(seed.blue > seed.red, bloom.blue > bloom.red)
            val whiteContrast = 1.05f / (rose.ink.luminance() + 0.05f)
            assertTrue(whiteContrast >= 4.5f, "Insufficient contrast against ${rose.ink}")
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `turning off dynamic colors preserves the Bedlam bloom`(dark: Boolean) {
        val colors = if (dark) darkColorScheme() else lightColorScheme()
        val bloom = Color(0xFFDE4373)
        val plum = lerp(if (dark) colors.inversePrimary else colors.primary, bloom, 0.26f)
        val rose = RosePalette(colors, dynamicColor = false)
        assertEquals(lerp(plum, bloom, 0.83f), rose.accent(ConnectionButtonStage.Connected))
    }

    private fun scheme(dark: Boolean, seed: Color): ColorScheme {
        val colors = if (dark) darkColorScheme() else lightColorScheme()
        val shade = lerp(seed, Color.Black, 0.55f)
        val highlight = lerp(seed, Color.White, 0.65f)
        val accent = if (dark) highlight else seed
        val container = if (dark) shade else highlight
        val onContainer = if (dark) highlight else shade
        return colors.copy(
            primary = accent, onPrimary = if (dark) shade else Color.White,
            inversePrimary = if (dark) seed else highlight,
            primaryContainer = container, onPrimaryContainer = onContainer,
            secondary = accent, secondaryContainer = container, onSecondaryContainer = onContainer,
            tertiary = accent, tertiaryContainer = container, onTertiaryContainer = onContainer,
            surface = if (dark) Color.Black else Color.White,
            onSurface = if (dark) Color.White else Color.Black,
        )
    }
}
