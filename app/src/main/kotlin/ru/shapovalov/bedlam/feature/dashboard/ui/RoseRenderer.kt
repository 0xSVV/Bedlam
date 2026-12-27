package ru.shapovalov.bedlam.feature.dashboard.ui

import android.graphics.Matrix
import android.graphics.Path.Direction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The outermost petals loosen before the three at the center. Rounded shoulders
 * overlap like folded paper. Only the turned edge gets a second, lighter tone.
 * Paths and the two washes are reused in local petal coordinates.
 */
internal class RoseRenderer(private val palette: RosePalette) {
    private val face = Path()
    private val fold = Path()
    private val petalMatrix = Matrix()
    val outline = Path()
    private val ink = palette.ink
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
    ) {
        val waveStrength = 4f * openness * (1f - openness)
        val bloom = smooth(0.06f, 0.94f, openness)
        val origin = center
        // A 218-unit box leaves room for the shoulders and their motion within the touch target.
        val unit = size.minDimension / 218f * reveal * (1f + 0.036f * waveStrength * sin(phase))
        val petalColor = lerp(palette.pigment, accent, 0.95f)
        val rim = lerp(petalColor, lerp(palette.rimClosed, palette.rimOpen, bloom), 0.79f)
        withTransform({
            translate(origin.x, origin.y)
            scale(unit, unit, Offset.Zero)
        }) {
            val radius = 51f + 16f * openness
            outline.rewind()
            outline.asAndroidPath().addCircle(0f, 0f, radius, Direction.CW)
            drawCircle(petalColor, radius = radius, center = Offset.Zero)
            for (ring in whorls) {
                drawRing(ring, openness, phase, waveStrength, petalColor, rim)
            }
            if (icon < 1f) {
                val presence = 1f - icon
                val core = lerp(ink, petalColor, 0.52f)
                drawHeart(openness, phase, waveStrength, core, rim, presence)
            }
            if (icon > 0f) drawCircle(heart, radius = 45f, center = Offset.Zero, alpha = icon * 0.61f)
        }
        petalMatrix.setScale(unit, unit)
        petalMatrix.postTranslate(origin.x, origin.y)
        outline.asAndroidPath().transform(petalMatrix)
    }

    private fun DrawScope.drawRing(
        ring: Whorl,
        openness: Float,
        phase: Float,
        waveStrength: Float,
        color: Color,
        rim: Color,
    ) {
        val count = ring.petals.size
        // Complete the weave by tucking just the leading half of the first petal
        // over the last. The clip ends inside the area already painted by itself.
        for (i in 0..count) {
            val petal = ring.petals[if (i == count) 0 else i]
            val localPhase = phase - petal.azimuth * Degrees - ring.delay * 4f
            val wave = waveStrength * sin(localPhase)
            val opening = smooth(ring.delay + petal.lag, ring.finish + petal.lag, openness)
            val unfold = opening + 0.1f * wave
            val edgeLight = waveStrength * (0.5f + 0.5f * cos(localPhase - 0.6f))
            val spread = (ring.closed + (ring.open - ring.closed) * unfold) *
                petal.length * (1f + 0.025f * wave) / 100f
            val angle = petal.azimuth + ring.turn * (1f - opening) + 5f * wave
            val width = ring.width * (1.11f - 0.11f * unfold)
            withTransform({
                rotate(angle, Offset.Zero)
                scale(width * spread, spread, Offset.Zero)
            }) {
                if (i == count) {
                    clipRect(-135f, -120f, 0f, 10f) { drawPetal(petal, unfold, color, rim, edgeLight) }
                } else {
                    drawPetal(petal, unfold, color, rim, edgeLight)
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
        drawPath(face, wash)
        if (petal.shade > 0f) drawPath(face, ink, alpha = petal.shade)
        drawPath(fold, rim, alpha = 0.56f + 0.3f * edgeLight)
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
