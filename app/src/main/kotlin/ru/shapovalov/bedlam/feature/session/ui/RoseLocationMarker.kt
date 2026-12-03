package ru.shapovalov.bedlam.feature.session.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val OuterPetalCount = 5
private const val InnerFoldCount = 3
private const val InnerCoreScale = 0.70f
private const val FullCircleDegrees = 360f
private const val TwoPi = (2.0 * PI).toFloat()
private const val BreathCyclesPerRotation = 4f
private const val OuterBreathBaseScale = 1.04f
private const val OuterBreathAmplitude = 0.07f
private const val MiddleBreathBaseScale = 1.00f
private const val MiddleBreathAmplitude = 0.06f
private const val MiddleBreathPhaseLagRad = 0.45f

/**
 * Pre-built vector geometry for Bedlam's simplified geometric rose map marker.
 *
 * Splits the rose into three concentric paths around `(0, 0)`:
 * - [outerPetalsPath]: 5-fold outer rose petals (spins clockwise and gently blooms).
 * - [middlePetalsPath]: 3-fold second-layer crescent swirls (spins counter-clockwise and blooms
 *   with a subtle phase lag behind the outer layer).
 * - [innerCorePath]: compact curved center core rotating counter-clockwise in lockstep with the
 *   middle layer so it stays aligned with the second-layer gaps.
 *
 * Constructed once inside `drawWithCache` so animation frames perform zero allocations and zero
 * offscreen `saveLayer` calls.
 */
internal class RoseMarkerResources(
    outerRadiusPx: Float,
) {
    val outerPetalsPath: Path = buildOuterPetalsPath(outerRadiusPx)
    val middlePetalsPath: Path = buildMiddlePetalsPath(outerRadiusPx)
    val innerCorePath: Path = buildInnerCorePath(outerRadiusPx)
}

/**
 * Draws the geometric rose marker centered directly on [center].
 *
 * When [phase] is non-null (`0f..1f`), the outer 5-petal layer rotates clockwise while the second
 * 3-swirl layer and inner center core rotate together counter-clockwise, and both petal layers
 * smoothly expand and contract in a calm breathing rhythm. When [phase] is `null` (reduced motion
 * or preview), a static resting rose is rendered.
 */
internal fun DrawScope.drawRoseLocationMarker(
    center: Offset,
    resources: RoseMarkerResources,
    color: Color,
    phase: Float?,
) {
    val outerRotation: Float
    val innerRotation: Float
    val outerScale: Float
    val middleScale: Float
    if (phase != null) {
        outerRotation = phase * FullCircleDegrees
        innerRotation = -phase * FullCircleDegrees
        val breathAngle = phase * BreathCyclesPerRotation * TwoPi
        outerScale = OuterBreathBaseScale - OuterBreathAmplitude * cos(breathAngle)
        middleScale = MiddleBreathBaseScale - MiddleBreathAmplitude * cos(breathAngle - MiddleBreathPhaseLagRad)
    } else {
        outerRotation = 0f
        innerRotation = 0f
        outerScale = 1f
        middleScale = 1f
    }

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = outerRotation, pivot = Offset.Zero)
        scale(scaleX = outerScale, scaleY = outerScale, pivot = Offset.Zero)
    }) {
        drawPath(path = resources.outerPetalsPath, color = color)
    }

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = innerRotation, pivot = Offset.Zero)
        scale(scaleX = middleScale, scaleY = middleScale, pivot = Offset.Zero)
    }) {
        drawPath(path = resources.middlePetalsPath, color = color)
    }

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = innerRotation, pivot = Offset.Zero)
    }) {
        drawPath(path = resources.innerCorePath, color = color)
    }
}

private fun buildOuterPetalsPath(radius: Float): Path = Path().apply {
    addRotatedShape(radius = radius, count = OuterPetalCount, cubics = OuterPetalCubics)
}

private fun buildMiddlePetalsPath(radius: Float): Path = Path().apply {
    addRotatedShape(radius = radius, count = InnerFoldCount, cubics = MiddleSwirlCubics)
}

private fun buildInnerCorePath(radius: Float): Path = Path().apply {
    addInnerCore(radius * InnerCoreScale)
}

private fun Path.addInnerCore(radius: Float) {
    val stepRad = Math.toRadians(FullCircleDegrees.toDouble() / InnerFoldCount)
    val p0x = InnerCoreSide[0] * radius
    val p0y = InnerCoreSide[1] * radius
    val c1x = InnerCoreSide[2] * radius
    val c1y = InnerCoreSide[3] * radius
    val c2x = InnerCoreSide[4] * radius
    val c2y = InnerCoreSide[5] * radius
    val p3x = InnerCoreSide[6] * radius
    val p3y = InnerCoreSide[7] * radius

    moveTo(p0x, p0y)
    for (i in 0 until InnerFoldCount) {
        val angle = i * stepRad
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()
        cubicTo(
            c1x * cosA - c1y * sinA, c1x * sinA + c1y * cosA,
            c2x * cosA - c2y * sinA, c2x * sinA + c2y * cosA,
            p3x * cosA - p3y * sinA, p3x * sinA + p3y * cosA,
        )
    }
    close()
}

private fun Path.addRotatedShape(
    radius: Float,
    count: Int,
    cubics: FloatArray,
) {
    // Each cubic entry stores 6 floats: (c1x, c1y, c2x, c2y, x, y); first 2 floats are start (x0, y0).
    val stepRad = Math.toRadians(FullCircleDegrees.toDouble() / count)
    val x0 = cubics[0] * radius
    val y0 = cubics[1] * radius

    for (i in 0 until count) {
        val angle = i * stepRad
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()

        moveTo(x0 * cosA - y0 * sinA, x0 * sinA + y0 * cosA)
        var offset = 2
        while (offset < cubics.size) {
            val c1x = cubics[offset] * radius
            val c1y = cubics[offset + 1] * radius
            val c2x = cubics[offset + 2] * radius
            val c2y = cubics[offset + 3] * radius
            val ex = cubics[offset + 4] * radius
            val ey = cubics[offset + 5] * radius
            cubicTo(
                c1x * cosA - c1y * sinA, c1x * sinA + c1y * cosA,
                c2x * cosA - c2y * sinA, c2x * sinA + c2y * cosA,
                ex * cosA - ey * sinA, ex * sinA + ey * cosA,
            )
            offset += 6
        }
        close()
    }
}

// Normalized cubic Bézier contours in unit-radius space: [x0, y0, (c1x, c1y, c2x, c2y, x, y)...].
private val OuterPetalCubics = floatArrayOf(
    +0.6840f, -0.7151f,
    +0.7558f, -0.5702f, +0.7910f, -0.4039f, +0.7759f, -0.2273f,
    +0.6808f, -0.2931f, +0.5741f, -0.3311f, +0.4560f, -0.3413f,
    +0.3222f, -0.5106f, +0.1247f, -0.5926f, -0.0889f, -0.5631f,
    +0.0483f, -0.8524f, +0.4414f, -0.8260f, +0.6840f, -0.7151f,
)

private val MiddleSwirlCubics = floatArrayOf(
    +0.4678f, -0.1732f,
    +0.2622f, -0.3773f, -0.0969f, -0.3671f, -0.3052f, -0.1922f,
    -0.2988f, -0.2777f, -0.2936f, -0.3636f, -0.2482f, -0.4329f,
    -0.0038f, -0.6069f, +0.3983f, -0.4720f, +0.4678f, -0.1732f,
)

// One curved side of the 3-fold Reuleaux center core: [p0x, p0y, c1x, c1y, c2x, c2y, p3x, p3y].
private val InnerCoreSide = floatArrayOf(
    +0.2207f, -0.1954f,
    +0.2925f, -0.0207f,
    +0.2213f, +0.1924f,
    +0.0589f, +0.2888f,
)
