package ru.shapovalov.bedlam.feature.dashboard.ui

import android.graphics.Matrix
import android.graphics.Path.Direction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The outermost petals loosen before the three at the center. Rounded shoulders
 * overlap like folded paper. Only the turned edge gets a second, lighter tone.
 * Paths and washes are reused in local petal coordinates.
 */
internal class RoseRenderer(private val palette: RosePalette, private val lightSurface: Boolean = true) {
    private val face = Path()
    private val fold = Path()
    private val petalMatrix = Matrix()
    val outline = Path()
    private var frame: RoseFrame? = null
    private val ink = palette.ink
    private val frost by lazy(LazyThreadSafetyMode.NONE) { Frost(ink, palette.rimClosed) }
    private val wash = Brush.radialGradient(
        0f to ink.copy(alpha = 0.86f),
        0.51f to ink.copy(alpha = 0.9f),
        0.77f to ink.copy(alpha = 0.14f),
        1f to palette.rimClosed.copy(alpha = 0.40f),
        center = Offset(14f, -9f),
        radius = 105f,
    )
    private val heart = Brush.radialGradient(
        0f to ink, 0.61f to ink.copy(alpha = 0.84f), 1f to ink.copy(alpha = 0f),
        center = Offset.Zero,
        radius = 45f,
    )
    private val scroll = Path().apply {
        moveTo(-31f, 4f)
        cubicTo(-33f, -23f, -7f, -36f, 15f, -25f)
        cubicTo(30f, -17f, 35f, 2f, 23f, 17f)
        cubicTo(11f, 27f, -23f, 23f, -31f, 4f)
        close()
    }
    private val scrollLip = Path().apply {
        moveTo(-31f, 4f)
        cubicTo(-33f, -23f, -7f, -36f, 15f, -25f)
        cubicTo(23f, -21f, 29f, -15f, 30f, -7f)
        cubicTo(13f, -23f, -16f, -20f, -31f, 4f)
        close()
    }

    fun DrawScope.drawRose(
        openness: Float,
        phase: Float,
        reveal: Float,
        accent: Color,
        icon: Float,
        ice: ButtonIce?,
    ) {
        if (ice == null) {
            drawPetals(openness, phase, reveal, accent, icon, ice = null)
            return
        }
        // Flatten the overlapping clips and gradients into one button-sized texture. A moving
        // background can then replay the settled flower without repainting every petal.
        val target = frame?.takeIf { it.size == size } ?: RoseFrame(size).also { frame = it }
        target.image.asAndroidBitmap().eraseColor(android.graphics.Color.TRANSPARENT)
        target.scope.draw(this, layoutDirection, target.canvas, size) {
            drawPetals(openness, phase, reveal, accent, icon, ice)
        }
        drawImage(target.image)
    }

    private class RoseFrame(val size: Size) {
        val image = ImageBitmap(size.width.toInt(), size.height.toInt())
        val canvas = Canvas(image)
        val scope = CanvasDrawScope()
    }

    private fun DrawScope.drawPetals(
        openness: Float,
        phase: Float,
        reveal: Float,
        accent: Color,
        icon: Float,
        ice: ButtonIce?,
    ) {
        val frosted = ice != null
        val waveStrength = 4f * openness * (1f - openness)
        // Let all three rings draw in and unfurl together. The envelope vanishes at
        // the resting poses, so settling or interrupting a connection stays continuous.
        val breath = waveStrength * sin(phase)
        val opening = openness + 0.08f * breath
        val bloom = smooth(0.06f, 0.94f, opening)
        val origin = center
        // A slightly deeper contraction leaves room for the shoulders at full inhale.
        val petalScale = reveal * (1f + breath * (0.04f - 0.014f * breath))
        val unit = size.minDimension / 218f * petalScale
        val petalColor = lerp(palette.pigment, accent, 0.95f)
        val rim = lerp(petalColor, lerp(palette.rimClosed, palette.rimOpen, bloom), 0.79f)
        withTransform({
            translate(origin.x, origin.y)
            scale(unit, unit, Offset.Zero)
        }) {
            val radius = 51f + 16f * opening
            outline.rewind()
            outline.asAndroidPath().addCircle(0f, 0f, radius, Direction.CW)
            drawCircle(petalColor, radius = radius, center = Offset.Zero)
            for (ring in whorls) {
                drawRing(ring, opening, phase, waveStrength, petalColor, rim, frosted)
            }
            if (icon < 1f) {
                val presence = 1f - icon
                val core = lerp(ink, petalColor, 0.52f)
                // The center petals are only exposed while the action glyph recedes.
                // Give their turns the same icy reflections as the opening outer rings.
                drawHeart(
                    opening, phase, waveStrength,
                    if (frosted) lerp(core, frost.shadow, 0.58f) else core,
                    if (frosted) lerp(rim, Color(0xFFE4F9FF), 0.85f) else rim,
                    presence,
                )
            }
            if (icon > 0f) drawCircle(heart, radius = 45f, center = Offset.Zero, alpha = icon * 0.61f)
        }
        petalMatrix.setScale(unit, unit)
        petalMatrix.postTranslate(origin.x, origin.y)
        outline.asAndroidPath().transform(petalMatrix)
        if (ice != null) {
            clipPath(outline) {
                scale(petalScale) { with(ice) { drawIce() } }
            }
        }
    }

    private fun DrawScope.drawRing(
        ring: Whorl,
        openness: Float,
        phase: Float,
        waveStrength: Float,
        color: Color,
        rim: Color,
        frosted: Boolean,
    ) {
        val count = ring.petals.size
        // Complete the weave by tucking just the leading half of the first petal
        // over the last. The clip ends inside the area already painted by itself.
        for (i in 0..count) {
            val index = if (i == count) 0 else i
            val petal = ring.petals[index]
            val localPhase = phase - petal.azimuth * Degrees - ring.delay * 4f
            // A smaller traveling ripple keeps adjacent petals from cancelling the breath.
            val wave = 0.6f * waveStrength * sin(localPhase)
            val opening = smooth(ring.delay + petal.lag, ring.finish + petal.lag, openness)
            val unfold = opening + 0.1f * wave
            val edgeLight = waveStrength * (0.5f + 0.5f * cos(localPhase - 0.6f))
            val spread = (ring.closed + (ring.open - ring.closed) * unfold) *
                petal.length * (1f + 0.025f * wave) / 100f
            val angle = petal.azimuth + ring.turn * (1f - opening) + 5f * wave
            // Upward-facing shoulders collect the deepest snow. The sheltered
            // inner whorls only pick up a dusting as the flower opens.
            val depth = if (frosted) smooth(-0.15f, 0.95f, cos(angle * Degrees)) * ring.open / 100f else 0f
            val width = ring.width * (1.11f - 0.11f * unfold)
            withTransform({
                rotate(angle, Offset.Zero)
                scale(width * spread, spread, Offset.Zero)
            }) {
                if (i == count) {
                    clipRect(-135f, -120f, 0f, 10f) { drawPetal(petal, unfold, color, rim, edgeLight, frosted, depth) }
                } else {
                    drawPetal(petal, unfold, color, rim, edgeLight, frosted, depth)
                    // The disk and petal faces all wind clockwise. Their overlapping
                    // contours form one solid ripple mask without path union operations.
                    petalMatrix.setScale(width * spread, spread)
                    petalMatrix.postRotate(angle)
                    outline.asAndroidPath().addPath(face.asAndroidPath(), petalMatrix)
                }
            }
        }
    }

    private fun DrawScope.drawPetal(
        petal: Petal,
        open: Float,
        color: Color,
        rim: Color,
        edgeLight: Float,
        frosted: Boolean,
        depth: Float,
    ) {
        // The tall shoulder relaxes sideways while the trailing edge rolls outward.
        val shoulder = 57f + 15f * open
        val wing = 62f + 18f * open
        val lip = (9f + 10f * open) * petal.curl
        val cleft = 98f - petal.notch * (1.5f + 5.5f * open)
        val tip = petal.tip + 13f * (1f - open)
        val low = 8f + 22f * open

        face.rewind()
        face.moveTo(-5f, 4f)
        face.cubicTo(-38f, 3f, -shoulder, -low, -shoulder, -59f)
        face.crest(shoulder, wing, tip, cleft)
        face.cubicTo(wing - 7f, -21f, 43f, 5f, -5f, 4f)
        face.close()

        fold.rewind()
        fold.moveTo(-shoulder, -59f)
        fold.crest(shoulder, wing, tip, cleft)
        fold.cubicTo(wing - 7f, -83f + lip, 52f, -100f + lip, tip + 14f, -cleft + lip * 0.7f)
        fold.cubicTo(tip - 21f, -cleft + lip, -shoulder + 6f, -91f + lip, -shoulder, -59f)
        fold.close()

        drawPath(face, color)
        drawPath(face, if (frosted) frost.glaze else wash)
        if (petal.shade > 0f) drawPath(face, ink, alpha = petal.shade)
        drawPath(fold, rim, alpha = 0.56f + 0.3f * edgeLight)
        if (frosted) {
            val ice = frost
            // Hold the reflected ridge and the snow inside the petal's ripple outline.
            clipPath(face) {
                drawPath(fold, ice.lip, alpha = 0.78f)
                drawPath(fold, ice.reflection, style = ice.ridge)
                if (depth > 0.06f) {
                    val coverage = smooth(0.06f, 0.22f, depth)
                    withTransform({
                        translate(tip * 0.55f, -24f * (1f - depth))
                        if (petal.curl > 1f) scale(-1f, 1f, Offset.Zero)
                    }) {
                        drawPath(ice.drift, ice.snow, alpha = coverage)
                        drawCircle(Color.White, 1.8f, Offset(28f, -69f), alpha = 0.88f * coverage)
                        drawCircle(Color.White, 1.1f, Offset(33f, -72f), alpha = coverage)
                        drawCircle(Color.White, 1.4f, Offset(-24f, -80f), alpha = 0.86f * coverage)
                    }
                    // Stroke each crest here, before the next petal overlaps it.
                    // Stroking the combined ripple mask would also outline hidden folds.
                    if (lightSurface) drawPath(face, ice.crest, alpha = coverage, style = ice.contour)
                }
            }
        }
    }

    private fun Path.crest(shoulder: Float, wing: Float, tip: Float, cleft: Float) {
        cubicTo(-shoulder, -90f, -42f, -105f, tip - 13f, -cleft - 1f)
        cubicTo(tip, -cleft + 1.5f, tip + 5f, -cleft, tip + 13f, -cleft - 2f)
        cubicTo(51f, -110f, wing, -79f, wing - 4f, -53f)
    }

    private fun DrawScope.drawHeart(
        open: Float,
        phase: Float,
        waveStrength: Float,
        core: Color,
        rim: Color,
        presence: Float,
    ) {
        // The small petals wrap around a shared center. Their staggered tips trace
        // a single curl when the power glyph gives way to the opening flower.
        rotate(52f * open + 13f * waveStrength * sin(phase), Offset.Zero) {
            for (i in 0 until 5) {
                val r = 1.12f - i * 0.21f + 0.055f * sin(phase - i) * waveStrength
                withTransform({
                    rotate(124f * i, Offset.Zero)
                    scale(r, r, Offset.Zero)
                }) {
                    drawPath(scroll, core, alpha = presence)
                    drawPath(scrollLip, rim, alpha = 0.72f * presence)
                }
            }
        }
    }

    private class Frost(ink: Color, rim: Color) {
        val shadow = lerp(ink, Color(0xFF16345C), 0.58f)
        val glaze = Brush.radialGradient(
            0f to shadow.copy(alpha = 0.92f),
            0.48f to shadow.copy(alpha = 0.88f),
            0.74f to Color(0x806398CE),
            0.91f to Color(0xACBCE7FF),
            1f to lerp(rim, Color(0xFFECFCFF), 0.8f).copy(alpha = 0.82f),
            center = Offset(14f, -9f),
            radius = 105f,
        )
        val lip = Brush.linearGradient(
            0f to Color(0xFF7396C4),
            0.22f to Color(0xFFF4FFFF),
            0.48f to Color(0xFF94C5E6),
            0.78f to Color(0xFFE4F9FF),
            1f to Color(0xFF6386B5),
            start = Offset(-60f, -90f),
            end = Offset(65f, -65f),
        )
        val ridge = Stroke(width = 1.7f)
        val contour = Stroke(width = 3.2f)
        val crest = Brush.verticalGradient(
            0f to Color(0x92648AB1),
            1f to Color.Transparent,
            startY = -98f,
            endY = -78f,
        )
        val reflection = Brush.linearGradient(
            0f to Color.Transparent,
            0.18f to Color.White,
            0.32f to Color(0x55D4F5FF),
            0.64f to Color(0x99E3FBFF),
            0.71f to Color.White,
            1f to Color.Transparent,
            start = Offset(-65f, 0f),
            end = Offset(72f, 0f),
        )
        val snow = Brush.verticalGradient(
            0f to Color.White,
            0.6f to Color(0xFFF6FDFF),
            1f to Color(0xFFC1E1F7),
            startY = -99f,
            endY = -73f,
        )
        val drift = Path().apply {
            moveTo(-85f, -112f)
            lineTo(85f, -112f)
            lineTo(85f, -85f)
            cubicTo(66f, -93f, 56f, -87f, 49f, -86f)
            cubicTo(44f, -86f, 44f, -78f, 37f, -80f)
            cubicTo(29f, -83f, 33f, -73f, 27f, -74f)
            cubicTo(24f, -74f, 25f, -81f, 19f, -80f)
            cubicTo(7f, -76f, 8f, -89f, -5f, -88f)
            cubicTo(-14f, -86f, -16f, -95f, -23f, -87f)
            cubicTo(-27f, -82f, -30f, -87f, -33f, -84f)
            cubicTo(-44f, -76f, -47f, -90f, -55f, -88f)
            lineTo(-85f, -91f)
            close()
        }
    }

    private class Petal(
        val azimuth: Float,
        val length: Float,
        val lag: Float,
        val tip: Float,
        val curl: Float,
        val notch: Float,
    ) {
        val shade = (0.10f - 0.14f * cos((azimuth + 35f) * Degrees)).coerceAtLeast(0f)
    }

    private class Whorl(
        val closed: Float,
        val open: Float,
        val width: Float,
        val turn: Float,
        val delay: Float,
        val finish: Float,
        vararg val petals: Petal,
    )

    private companion object {
        const val Degrees = (PI / 180).toFloat()

        // Uneven spacing and asymmetric shoulders keep the flower out of radial symmetry.
        val whorls = arrayOf(
            Whorl(82f, 100f, 1.01f, -32f, 0f, 0.83f,
                Petal(-7f, 1f, 0.02f, -12f, 0.84f, 0.55f),
                Petal(61f, 0.97f, 0.14f, 9f, 1.16f, 1f),
                Petal(135f, 1.01f, 0.07f, -7f, 0.76f, 0.93f),
                Petal(208f, 1f, 0f, 4f, 1.13f, 0.4f),
                Petal(282f, 0.96f, 0.1f, -18f, 0.9f, 0.81f),
            ),
            Whorl(61f, 74f, 1.09f, -44f, 0.17f, 0.84f,
                Petal(27f, 1f, 0.09f, -2f, 1.12f, 0.71f),
                Petal(100f, 0.95f, 0f, 12f, 0.66f, 0.48f),
                Petal(172f, 1.02f, 0.07f, -20f, 1.1f, 0.92f),
                Petal(244f, 0.98f, 0.04f, -5f, 0.9f, 0.36f),
                Petal(319f, 0.94f, 0.12f, 11f, 1.18f, 0.6f),
            ),
            Whorl(45f, 51f, 1.29f, 32f, 0.44f, 0.96f,
                Petal(31f, 1.06f, 0.04f, -10f, 0.62f, 0.25f),
                Petal(147f, 1f, 0f, -6f, 0.91f, 0.12f),
                Petal(267f, 0.99f, 0.02f, -16f, 0.84f, 0.35f),
            ),
        )

        fun smooth(from: Float, to: Float, value: Float): Float {
            val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
