package ru.shapovalov.bedlam.feature.session.ui

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SpeedTestCssColorParserTest {

    @Test
    fun `parses quoted and unquoted css rgb strings`() {
        assertEquals(Color(18, 18, 18), parseCssRgbColor("\"rgb(18, 18, 18)\""))
        assertEquals(Color(255, 255, 255), parseCssRgbColor("rgb(255, 255, 255)"))
        assertEquals(Color(0, 128, 64), parseCssRgbColor("  \"rgba(0, 128, 64, 1)\"  "))
        assertEquals(Color(10, 20, 30), parseCssRgbColor("rgba(10, 20, 30, 1.0)"))
        assertEquals(Color(14, 14, 14), parseCssRgbColor("\"rgb(14 14 14 / 1)\""))
    }

    @Test
    fun `rejects transparent, translucent, empty, and malformed values`() {
        assertNull(parseCssRgbColor(null))
        assertNull(parseCssRgbColor(""))
        assertNull(parseCssRgbColor("\"\""))
        assertNull(parseCssRgbColor("null"))
        assertNull(parseCssRgbColor("\"rgba(0, 0, 0, 0)\""))
        assertNull(parseCssRgbColor("\"rgba(18, 18, 18, 0.5)\""))
        assertNull(parseCssRgbColor("\"rgb(256, 0, 0)\""))
        assertNull(parseCssRgbColor("\"#121212\""))
    }
}
