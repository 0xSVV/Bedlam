package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.ui.theme.rememberSeasonalPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** A single non-interactive layer behind the dashboard or the entire preview area. */
@Composable
internal fun WinterParticles(fireworks: Boolean, modifier: Modifier = Modifier) {
    val phase = rememberSeasonalPhase(turnMillis = LoopSeconds * 1_000)
    // Start bursts on connection without rebuilding the snowfield or its sprites.
    val burstPhase by rememberUpdatedState(
        if (fireworks) rememberSeasonalPhase(BurstSlots * FireworkMillis) else null
    )
    val colors = MaterialTheme.colorScheme
    Spacer(modifier.graphicsLayer { clip = true }.drawWithCache {
        val pixelsPerDp = density
        val width = size.width / density
        val height = size.height / density
        if (width <= 0f || height <= 0f) return@drawWithCache onDrawBehind {}
        val dark = colors.surface.luminance() < 0.5f
        val snow = lerp(colors.primary, if (dark) Color.White else Color(0xFF4272A6), 0.54f)
        val highlight = if (dark) Color.White else colors.primary
        val star = ParticleSprite(this, 12) {
            val path = Path().apply {
                moveTo(0f, -5f)
                quadraticTo(0.5f, -0.5f, 4f, 0f)
                quadraticTo(0.5f, 0.5f, 0f, 5f)
                quadraticTo(-0.5f, 0.5f, -4f, 0f)
                quadraticTo(-0.5f, -0.5f, 0f, -5f)
            }
            drawPath(path, highlight)
        }
        val flake = ParticleSprite(this, 24) {
            drawPath(snowflakePath(), snow, style = Stroke(width = 1.35f, cap = StrokeCap.Round))
        }
        // Stable seeds keep the field in place across button, latency, palette and connection changes.
        val random = Random(0)
        val count = (width * height / 1_080f).roundToInt().coerceIn(1, 420)
        // Give each large flake its own vertical band. The bands travel together so
        // flakes never pile up, while the finer snow passes them at different speeds.
        val bands = IntArray((count + FlakeInterval - 1) / FlakeInterval) { it }.apply { shuffle(random) }
        val particles = Array(count) { i ->
            val depth = random.nextFloat()
            val kind = when {
                i % FlakeInterval == 0 -> Kind.Flake
                i % 5 == 0 -> Kind.Star
                else -> Kind.Snow
            }
            val speed = if (kind == Kind.Flake) 22f else 16f + 32f * depth
            val start = if (kind == Kind.Flake) {
                (bands[i / FlakeInterval] + 0.3f + 0.4f * random.nextFloat()) / bands.size
            } else {
                random.nextFloat()
            }
            Particle(
                // A golden-ratio step spreads even a short preview's first few flakes across its width.
                x = (0.09f + i * 0.618034f) % 1f * width,
                start = start,
                depth = depth,
                phase = random.nextFloat() * Turn,
                // Whole traversals keep the loop seamless and fall speeds comparable on short previews.
                laps = (speed * LoopSeconds / height).roundToInt().coerceAtLeast(1),
                kind = kind,
            )
        }
        // Draw dots, stars and flakes in batches so the renderer can reuse the same texture.
        // Paint their bright centers together in a final pass.
        particles.sortBy { it.kind }
        val sparkles = Array(particles.count { it.kind != Kind.Snow }) { Sparkle() }
        val locations = if (width >= 600f) 4 else if (height >= 480f) 3 else 2
        val pearl = if (dark) Color(0xFFFFDDA8) else Color(0xFFAD5B25)
        val burstRadius = minOf(27f, width * 0.105f, height * 0.2f)
        onDrawBehind {
            val angle = phase.value
            val cycle = angle / Turn
            val swaySin = sin(angle * 4f)
            val swayCos = cos(angle * 4f)
            val twinkleSin = sin(angle * 9f)
            val twinkleCos = cos(angle * 9f)
            val timeline = (burstPhase?.value ?: 0f) / Turn * BurstSlots
            val slot = timeline.toInt()
            val age = timeline - slot
            val origin = when (slot % locations) {
                0 -> Offset(width * 0.15f, height * 0.32f)
                1 -> Offset(width * 0.85f, height * 0.56f)
                2 -> Offset(width * 0.42f, height * 0.12f)
                else -> Offset(width * 0.67f, height * 0.24f)
            }
            // Clear the entire flight path before ignition. Restore snow only after the last tip fades.
            val clearance = minOf(age / 0.09f, (1f - age) / 0.12f, 1f)
            withTransform({ scale(pixelsPerDp, pixelsPerDp, Offset.Zero) }) {
                var sparkleCount = 0
                for (p in particles) {
                    val y = (p.start + cycle * p.laps) % 1f * height
                    val sway = p.shiftedSine(swaySin, swayCos)
                    val x = p.x + (4f + p.depth * 7f) * sway
                    val light = 0.5f + 0.5f * p.shiftedSine(twinkleSin, twinkleCos)
                    val edge = (minOf(minOf(x, width - x), minOf(y, height - y)) / 12f).coerceIn(0f, 1f)
                    var alpha = edge * (0.18f + 0.34f * p.depth + 0.23f * light)
                    if (clearance > 0f) {
                        val dx = x - origin.x
                        val dy = y - origin.y
                        val buffer = burstRadius + p.kind.radius + 2f
                        val distance = dx * dx + dy * dy
                        val fade = (1f - (distance - buffer * buffer) / (20f * buffer)).coerceIn(0f, 1f)
                        alpha *= 1f - clearance * fade
                    }
                    if (alpha <= 0f) continue
                    if (p.kind == Kind.Snow) {
                        drawCircle(snow, 0.55f + p.depth + 0.3f * light, Offset(x, y), alpha = alpha)
                        continue
                    }
                    val isFlake = p.kind == Kind.Flake
                    val radius = if (isFlake) 0.49f + 0.52f * p.depth else 0.32f + 0.35f * p.depth + 0.48f * light
                    withTransform({
                        translate(x, y)
                        if (isFlake) rotate(24f * sway + p.phase * 10f, Offset.Zero)
                        scale(radius, radius, Offset.Zero)
                    }) {
                        (if (isFlake) flake else star).draw(this, alpha)
                    }
                    val sparkle = sparkles[sparkleCount++]
                    sparkle.center = Offset(x, y)
                    sparkle.radius = radius * if (isFlake) 1.7f else 1.2f
                    sparkle.alpha = light * alpha
                }
                for (i in 0 until sparkleCount) {
                    val sparkle = sparkles[i]
                    drawCircle(highlight, sparkle.radius, sparkle.center, alpha = sparkle.alpha)
                }
                if (age >= 0.09f && age <= 0.88f) {
                    val progress = (age - 0.09f) / 0.79f
                    firework(origin, progress, slot, burstRadius, colors.primary, colors.tertiary, pearl)
                }
            }
        }
    })
}

/** Rasterize each padded glyph once. Its scale, rotation and central sparkle stay independent. */
private class ParticleSprite(cache: CacheDrawScope, side: Int, drawGlyph: DrawScope.() -> Unit) {
    private val image: ImageBitmap
    private val topLeft = IntOffset(-side / 2, -side / 2)
    private val size = IntSize(side, side)

    init {
        val pixels = (side * cache.density).roundToInt().coerceAtLeast(side)
        val factor = pixels.toFloat() / side
        image = ImageBitmap(pixels, pixels)
        CanvasDrawScope().draw(
            density = cache,
            layoutDirection = cache.layoutDirection,
            canvas = Canvas(image),
            size = Size(pixels.toFloat(), pixels.toFloat()),
        ) {
            withTransform({
                translate(pixels / 2f, pixels / 2f)
                scale(factor, factor, Offset.Zero)
            }, drawGlyph)
        }
    }

    fun draw(scope: DrawScope, alpha: Float) {
        scope.drawImage(image, dstOffset = topLeft, dstSize = size, alpha = alpha, filterQuality = FilterQuality.Low)
    }
}

/** Let the field drift behind labels without a bright speck cutting through a letter. */
internal fun Modifier.softenSnowBehindText(surface: Color): Modifier = drawBehind {
    if (size.isEmpty()) return@drawBehind
    val corner = CornerRadius(8.dp.toPx())
    inset(-5.dp.toPx(), -2.dp.toPx()) { drawRoundRect(surface, cornerRadius = corner, alpha = 0.45f) }
    drawRoundRect(surface, cornerRadius = corner, alpha = 0.76f)
}

private fun snowflakePath() = Path().apply {
    repeat(6) { i ->
        val angle = Turn * i / 6f
        val x = cos(angle)
        val y = sin(angle)
        moveTo(0f, 0f)
        lineTo(x * 9.5f, y * 9.5f)
        moveTo(x * 7.3f - y * 2.2f, y * 7.3f + x * 2.2f)
        lineTo(x * 5.3f, y * 5.3f)
        lineTo(x * 7.3f + y * 2.2f, y * 7.3f - x * 2.2f)
        moveTo(x * 3.45f, y * 3.45f)
        lineTo(x * 1.725f - y * 2.99f, y * 1.725f + x * 2.99f)
    }
}

// Individual embers have different reaches and lifetimes. No shared central glyph or falling group.
private class Ember(index: Int) {
    private val angle = Turn * (index + 0.085f * sin(index * 3.7f)) / EmberCount
    val direction = Offset(cos(angle), sin(angle))
    val reach = 0.85f + 0.15f * sin(1.7f * index)
    val life = 0.9f + 0.1f * cos(2.4f * index)
}

private const val EmberCount = 13
private val embers = Array(EmberCount, ::Ember)

private fun DrawScope.firework(
    at: Offset, progress: Float, slot: Int, radius: Float, primary: Color, accent: Color, pearl: Color,
) {
    withTransform({
        translate(at.x, at.y)
        rotate(slot * 37f, Offset.Zero)
        scale(radius / 27f, radius / 27f, Offset.Zero)
    }) {
        for (i in embers.indices) {
            val ember = embers[i]
            val t = progress / ember.life
            if (t >= 1f) continue
            // Start with separated sparks. The trails catch up to the tips and extinguish first.
            val opacity = minOf(t * 10f, (1f - t) * 2.2f, 1f)
            val flight = (1f - t) * (1f - t) * (1f - t)
            val distance = 6f + 19.5f * ember.reach * (1f - flight)
            val trail = (distance - 6f) * 0.68f * (1f - t)
            val tint = when ((i + slot) % 5) {
                0, 3 -> primary
                1, 4 -> accent
                else -> pearl
            }
            if (trail > 1f) {
                drawLine(
                    tint,
                    start = ember.direction * (distance - trail - 1.8f),
                    end = ember.direction * (distance - 1.8f),
                    strokeWidth = 1.15f, cap = StrokeCap.Round,
                    alpha = opacity * 0.72f * (trail - 1f).coerceAtMost(1f),
                )
            }
            drawCircle(tint, 0.7f + 0.65f * opacity, ember.direction * distance, alpha = opacity)
        }
    }
}

private enum class Kind(val radius: Float) { Snow(2f), Star(6f), Flake(11f) }

private class Sparkle {
    var center = Offset.Zero
    var radius = 0f
    var alpha = 0f
}

private class Particle(
    val x: Float,
    val start: Float,
    val depth: Float,
    val phase: Float,
    val laps: Int,
    val kind: Kind,
) {
    private val phaseSin = sin(phase)
    private val phaseCos = cos(phase)

    // sin(angle + phase), sharing each wave's trigonometry across the field.
    fun shiftedSine(waveSin: Float, waveCos: Float): Float = waveSin * phaseCos + waveCos * phaseSin
}

private const val LoopSeconds = 24
internal const val FireworkMillis = 1_200
private const val BurstSlots = 12 // A seamless loop on compact, portrait, and wide fields (2, 3, 4 sites).
private const val FlakeInterval = 15
private const val Turn = (2 * PI).toFloat()
