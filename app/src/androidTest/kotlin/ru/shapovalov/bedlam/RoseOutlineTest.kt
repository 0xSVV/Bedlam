package ru.shapovalov.bedlam

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.feature.dashboard.ui.ButtonIce
import ru.shapovalov.bedlam.feature.dashboard.ui.RosePalette
import ru.shapovalov.bedlam.feature.dashboard.ui.RoseRenderer

@RunWith(AndroidJUnit4::class)
class RoseOutlineTest {
    @Test
    fun rippleCoversThePaintedPetalsAndLeavesTheBackgroundClear() = checkOutline(frosted = false)

    @Test
    fun snowAndIceStayInsideTheRoseOutline() = checkOutline(frosted = true)

    private fun checkOutline(frosted: Boolean) {
        val renderer = RoseRenderer(RosePalette(lightColorScheme(), dynamicColor = true))
        val ice = if (frosted) ButtonIce(dark = false, density = 1f) else null
        val side = 304
        val scope = CanvasDrawScope()
        val size = Size(side.toFloat(), side.toFloat())
        for ((openness, phase) in listOf(0f to 0f, 0.27f to 1f, 0.56f to 3f, 0.56f to 5f, 1f to 6f)) {
            val flower = ImageBitmap(side, side)
            val ripple = ImageBitmap(side, side)
            scope.draw(Density(1f), LayoutDirection.Ltr, Canvas(flower), size) {
                with(renderer) { drawRose(openness, phase, reveal = 1f, accent = Color.Red, icon = 1f, ice = ice) }
            }
            scope.draw(Density(1f), LayoutDirection.Ltr, Canvas(ripple), size) {
                clipPath(renderer.outline) { drawRect(Color.White) }
            }
            val petals = flower.toPixelMap()
            val mask = ripple.toPixelMap()
            // Ignore antialiased edge pixels. The mask should cover every solid pixel
            // and leave every transparent pixel clear, including the gaps between petals.
            var misses = 0
            var leaks = 0
            for (y in 0 until side) {
                for (x in 0 until side) {
                    if (petals[x, y].alpha == 1f && mask[x, y].alpha == 0f) misses++
                    if (petals[x, y].alpha == 0f && mask[x, y].alpha == 1f) leaks++
                }
            }
            assertTrue("openness=$openness, phase=$phase, misses=$misses, leaks=$leaks", misses == 0 && leaks == 0)
        }
    }
}
