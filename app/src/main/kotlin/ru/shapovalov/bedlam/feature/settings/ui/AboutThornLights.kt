package ru.shapovalov.bedlam.feature.settings.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import ru.shapovalov.bedlam.ui.theme.LocalAppearance
import ru.shapovalov.bedlam.ui.theme.rememberSeasonalPhase
import kotlin.math.sin

@Composable
internal fun AboutThornLights(modifier: Modifier) {
    if (!LocalAppearance.current.seasonalDetails) return

    // The artwork stays dark in both themes. Use the lighter tones of the active palette.
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val plum = if (dark) colors.primary else colors.inversePrimary
    val blush = if (dark) colors.tertiary else colors.tertiaryContainer
    val phase = rememberSeasonalPhase()
    // Keep the animated display list separate from the decoded header and version labels.
    Spacer(modifier.graphicsLayer().drawWithCache {
        // Match the centered ContentScale.Crop on about_header.webp. These coordinates
        // belong to the original artwork, independent of bitmap sampling and layout direction.
        val artwork = Size(1774f, 887f)
        val artworkScale = maxOf(size.width / artwork.width, size.height / artwork.height)
        val left = (size.width - artwork.width * artworkScale) / 2f
        val top = (size.height - artwork.height * artworkScale) / 2f
        val gold = lerp(Color(0xFFFFCA77), blush, 0.25f)
        val champagne = lerp(gold, Color.White, 0.55f)
        val rim = Stroke(width = 3f)
        val facets = Path().apply {
            moveTo(-32f, -24f)
            lineTo(9f, -38f)
            lineTo(-8f, 1f)
            close()
            moveTo(-8f, 1f)
            lineTo(38f, -11f)
            lineTo(19f, 34f)
            close()
            moveTo(-8f, 1f)
            lineTo(-32f, 24f)
            lineTo(-2f, 39f)
            close()
        }
        val glint = Path().apply {
            moveTo(0f, -16f)
            quadraticTo(1f, -2f, 12f, 0f)
            quadraticTo(1f, 2f, 0f, 16f)
            quadraticTo(-1f, 2f, -12f, 0f)
            quadraticTo(-1f, -2f, 0f, -16f)
        }
        val glass = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.75f),
            0.4f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.72f),
            center = Offset(-15f, -16f),
            radius = 62f,
        )
        val halo = Brush.radialGradient(
            0f to Color.White,
            0.16f to gold.copy(alpha = 0.78f),
            0.48f to gold.copy(alpha = 0.24f),
            1f to gold.copy(alpha = 0f),
            center = Offset.Zero,
            radius = HaloRadius,
        )

        fun DrawScope.light(x: Float, y: Float, factor: Float, intensity: Float) {
            val shine = factor * (0.72f + 0.56f * intensity)
            withTransform({
                translate(x, y)
                scale(shine, shine, Offset.Zero)
            }) {
                drawCircle(halo, HaloRadius, Offset.Zero, alpha = 0.34f + 0.48f * intensity)
                drawCircle(champagne, 5f, Offset.Zero)
                drawPath(glint, Color.White, alpha = 0.45f + 0.55f * intensity)
            }
        }

        fun DrawScope.ornament(x: Float, y: Float, branchY: Float, factor: Float, tint: Color, pulse: Float) {
            drawLine(champagne, Offset(x, branchY), Offset(x, y - 45f * factor), strokeWidth = 3f)
            withTransform({
                translate(x, y)
                scale(factor, factor, Offset.Zero)
            }) {
                drawRect(champagne, Offset(-10f, -49f), Size(20f, 12f))
                drawCircle(tint, 40f, Offset.Zero)
                drawCircle(glass, 40f, Offset.Zero)
                drawPath(facets, Color.White, alpha = 0.22f + 0.24f * pulse)
                drawCircle(tint, 40f, Offset.Zero, style = rim)
                light(-21f + 12f * pulse, -16f, 1.1f, pulse)
            }
        }

        onDrawBehind {
            // Read only during drawing. A full cycle passes along each vine twice.
            val angle = phase.value * 2f
            withTransform({
                translate(left, top)
                scale(artworkScale, artworkScale, Offset.Zero)
            }) {
                // Follow the two thorn branches, leaving the version labels clear below.
                ornament(743f, 330f, 250f, 0.53f, gold, twinkle(angle))
                ornament(813f, 407f, 319f, 1.1f, plum, twinkle(angle - 1.4f))
                ornament(936f, 382f, 329f, 0.78f, blush, twinkle(angle - 2.8f))
                ornament(904f, 524f, 464f, 0.64f, gold, twinkle(angle - 4.2f))
                light(781f, 294f, 0.69f, twinkle(angle - 0.6f))
                light(858f, 290f, 0.88f, twinkle(angle - 1.9f))
                light(907f, 265f, 1.05f, twinkle(angle - 2.3f))
                light(985f, 320f, 0.68f, twinkle(angle - 3.6f))
                light(957f, 445f, 0.9f, twinkle(angle - 4f))
                light(843f, 520f, 0.73f, twinkle(angle - 5f))

                // A second trail picks out the top edge of the B and the outer rose.
                ornament(1557f, 293f, 214f, 0.59f, gold, twinkle(angle - 3.6f))
                ornament(1525f, 607f, 515f, 0.84f, plum, twinkle(angle - 5.2f))
                light(1079f, 131f, 1.12f, twinkle(angle))
                light(1185f, 131f, 0.66f, twinkle(angle - 0.6f))
                light(1296f, 141f, 0.75f, twinkle(angle - 1.3f))
                light(1359f, 81f, 1.12f, twinkle(angle - 1.9f))
                light(1459f, 96f, 0.74f, twinkle(angle - 2.5f))
                light(1549f, 152f, 0.9f, twinkle(angle - 3.1f))
                light(1499f, 369f, 0.72f, twinkle(angle - 4f))
                light(1543f, 456f, 0.92f, twinkle(angle - 4.6f))
                light(1458f, 649f, 1.05f, twinkle(angle - 5.8f))
            }
        }
    })
}

private const val HaloRadius = 45f

private fun twinkle(angle: Float): Float = 0.5f + 0.5f * sin(angle)
