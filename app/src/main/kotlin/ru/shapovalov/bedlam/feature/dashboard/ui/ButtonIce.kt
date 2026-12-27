package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Drawn inside the real outline and below the action glyph. The ice grows in from the edges
 * of a 96-unit square. Both halves of a profile switch share the same crystal pattern.
 */
internal class ButtonIce(dark: Boolean, density: Float) {
    private val frost = Path()
    private val crystals = Path()
    private val flecks = Path()
    private val hairline = Stroke(width = 0.48f)
    private val glaze by lazy(LazyThreadSafetyMode.NONE) { ClassicGlaze(dark, density) }

    init {
        val random = Random(82)
        // A central spine with alternating tapered ice needles on either side.
        fun fern(x: Float, y: Float, angle: Float, length: Float) {
            val base = Offset(x, y)
            val axis = Offset(cos(angle), sin(angle))
            val normal = Offset(-axis.y, axis.x)
            val tip = base + axis * length
            frost.moveTo(x, y)
            frost.lineTo(tip.x, tip.y)
            repeat(17) { i ->
                val position = i / 18f
                val reach = length * (1f - position) * (0.25f + random.nextFloat() * 0.38f)
                val side = if (i % 2 == 0) 1f else -1f
                val start = base + axis * (length * position)
                val end = start + (axis + normal * (side * 0.72f)) * reach
                val edge = start + axis * (reach * 0.26f)
                crystals.moveTo(start.x, start.y)
                crystals.lineTo(end.x, end.y)
                crystals.lineTo(edge.x, edge.y)
                crystals.close()
                frost.moveTo(start.x, start.y)
                frost.lineTo(end.x, end.y)
            }
        }
        fern(2f, 19f, 0.26f, 26f)
        fern(8f, 12f, 1.29f, 26f)
        fern(85f, 7f, 2.26f, 23f)
        fern(93f, 55f, 3.52f, 15f)
        fern(86f, 85f, 4.30f, 28f)
        fern(94f, 79f, 3.48f, 24f)
        fern(17f, 94f, 5.19f, 19f)
        fern(6f, 75f, 5.94f, 16f)
        // A dusting of smaller crystals between the thicker growths. Keep the center clear.
        repeat(210) {
            val x = random.nextFloat() * 96f
            val y = random.nextFloat() * 96f
            if ((x - 48f) * (x - 48f) + (y - 48f) * (y - 48f) > 25f * 25f) {
                val r = 0.22f + random.nextFloat() * 0.68f
                flecks.moveTo(x, y - r)
                flecks.lineTo(x + r, y)
                flecks.lineTo(x, y + r)
                flecks.lineTo(x - r, y)
                flecks.close()
            }
        }
    }

    // The flower supplies its own contours, since its outline includes overlapping petals.
    fun DrawScope.drawIce(outline: Path? = null) {
        val petals = outline == null
        scale(size.minDimension / 96f, pivot = Offset.Zero) {
            if (!petals) with(glaze) { drawGlaze() }
            drawPath(crystals, Color.White, alpha = if (petals) 0.24f else 0.5f)
            drawPath(frost, Color.White, alpha = if (petals) 0.42f else 0.87f, style = hairline)
            drawPath(flecks, Color.White, alpha = 0.68f)
            if (!petals) with(glaze) { drawSnow() }
        }
        if (outline != null) with(glaze) { drawEdge(outline) }
    }
}

/** The rose has its own petal shading. Give Classic a glassy face under an uneven snow cap. */
private class ClassicGlaze(dark: Boolean, density: Float) {
    private val face = Size(96f, 96f)
    // Strokes are clipped to the actual polygon, so only their inner halves are visible.
    private val crest = Stroke(width = 8f * density, join = StrokeJoin.Round)
    private val snowLine = Brush.verticalGradient(
        0f to Color.White,
        0.13f to Color(0xE6F3FCFF),
        0.27f to Color.Transparent,
    )
    private val edge = if (dark) null else Stroke(width = 2.2f * density, join = StrokeJoin.Round)
    private val wash = Brush.linearGradient(
        0f to Color(0xCCE1FAFF),
        0.28f to Color(0xA388C4E9),
        0.52f to if (dark) Color(0x8C214363) else Color(0x66D5F2FF),
        0.84f to Color(0xB26AABDD),
        1f to Color(0xFFE0F8FF),
        start = Offset(8f, 0f),
        end = Offset(78f, 96f),
    )
    private val rim = Brush.radialGradient(
        0.43f to Color.Transparent,
        0.76f to Color(0x4D9BD8F8),
        1f to Color(0xE6F3FDFF),
        center = Offset(48f, 48f),
        radius = 56f,
    )
    private val sheen = Brush.linearGradient(
        0f to Color.Transparent,
        0.24f to Color(0x52FFFFFF),
        0.25f to Color.Transparent,
        0.64f to Color.Transparent,
        0.65f to Color(0x38FFFFFF),
        0.75f to Color.Transparent,
        start = Offset(0f, 0f),
        end = Offset(96f, 53f),
    )
    private val cap = Path().apply {
        moveTo(0f, 0f)
        lineTo(96f, 0f)
        lineTo(96f, 16f)
        cubicTo(90f, 18f, 89f, 10f, 82f, 12f)
        cubicTo(77f, 13f, 78f, 9f, 73f, 10f)
        cubicTo(61f, 15f, 66f, 7f, 51f, 10f)
        cubicTo(44f, 12f, 44f, 9f, 37f, 12f)
        cubicTo(34f, 14f, 32f, 17f, 24f, 15f)
        cubicTo(18f, 12f, 18f, 19f, 12f, 18f)
        cubicTo(6f, 17f, 7f, 23f, 0f, 25f)
        close()
    }
    private val snow = Brush.verticalGradient(
        0f to Color.White,
        0.58f to Color(0xFFF2FBFF),
        1f to Color(0xFFC9EDFA),
        endY = 22f,
    )
    private val icicles = Path().apply {
        moveTo(15f, 12f)
        lineTo(18f, 30f)
        lineTo(20f, 11f)
        lineTo(23f, 21f)
        lineTo(25f, 10f)
        close()
        moveTo(66f, 7f)
        lineTo(68f, 16f)
        lineTo(70f, 8f)
        lineTo(74f, 26f)
        lineTo(76f, 8f)
        close()
        moveTo(84f, 11f)
        lineTo(88f, 20f)
        lineTo(89f, 10f)
        close()
    }

    fun DrawScope.drawGlaze() {
        drawRect(wash, size = face)
        drawRect(rim, size = face)
        drawRect(sheen, size = face)
    }

    fun DrawScope.drawSnow() {
        translate(top = 1.6f) { drawPath(cap, Color(0x706086BC)) }
        translate(left = 1.1f, top = 1.5f) { drawPath(icicles, Color(0xAC548ABB)) }
        drawPath(icicles, Color(0xDCF5FCFF))
        drawPath(cap, snow)
    }

    fun DrawScope.drawEdge(outline: Path) {
        // A cap alone misses the valleys between the moving polygon's peaks.
        drawPath(outline, snowLine, style = crest)
        if (edge != null) drawPath(outline, Color(0x88507EA6), style = edge)
    }
}
