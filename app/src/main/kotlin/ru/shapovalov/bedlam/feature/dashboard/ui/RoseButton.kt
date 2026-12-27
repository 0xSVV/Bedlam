package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.Morph
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ru.shapovalov.bedlam.ui.theme.LocalAppearance
import ru.shapovalov.bedlam.ui.theme.dynamicColorsActive

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RoseButton(
    stage: ConnectionButtonStage,
    ice: ButtonIce?,
    isConfirming: Boolean,
    morph: ConnectionButtonMorph,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier,
    expandedSize: Dp,
    enabled: Boolean,
) {
    val motion = remember { RoseMotion(stage) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(motion, lifecycle, stage, isConfirming) {
        if (!isConfirming) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { motion.moveTo(stage) }
        }
    }

    val colors = MaterialTheme.colorScheme
    val scheme = MaterialTheme.motionScheme
    val dynamicColor = LocalAppearance.current.dynamicColorsActive
    val palette = remember(colors, dynamicColor) { RosePalette(colors, dynamicColor) }
    val renderer = remember(palette) { RoseRenderer(palette, lightSurface = colors.surface.luminance() >= 0.5f) }
    val fade = remember { ButtonFaceFade() }
    val accent = animateColorAsState(palette.accent(stage), scheme.slowEffectsSpec(), label = "rose-color")
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val pressScale = animateFloatAsState(if (pressed) 0.92f else 1f, scheme.fastSpatialSpec(), label = "rose-press")
    val showIcon = isConfirming || stage != ConnectionButtonStage.Connecting || motion.motionDisabled
    val shade = animateFloatAsState(if (showIcon) 1f else 0f, scheme.defaultEffectsSpec(), label = "rose-heart")
    val confirmFace = if (ice != null) colors.primaryContainer else colors.primary
    val confirmTint = if (ice != null) colors.onPrimaryContainer else colors.onPrimary
    val tint = if (isConfirming) confirmTint else Color.White
    val shape = morph.button
    val polygon = remember(shape.fromShape, shape.toShape) { Morph(shape.fromShape, shape.toShape) }
    val geometry = remember { MorphGeometry() }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
            }
            .drawWithContent {
                // The hit box switches immediately. Draw the flower at its interpolated size
                // until it has folded into the same confirmation shape as the classic button.
                val split = morph.split.coerceIn(0f, 1f)
                val diameter = expandedSize.toPx() * (1f - split) + ConnectionFabContainerSize.toPx() * split
                if (size.minDimension == 0f) return@drawWithContent
                val containerScale = diameter / size.minDimension
                scale(containerScale) {
                    val reveal = 1f - split * 0.5f
                    if (split < 1f) {
                        with(renderer) {
                            drawRose(
                                openness = motion.openness * (1f - split),
                                phase = motion.phase,
                                reveal = reveal,
                                accent = accent.value,
                                icon = shade.value.coerceIn(0f, 1f),
                                ice = ice,
                            )
                        }
                    }
                    val outline = if (split > 0f) {
                        val path = geometry.path(polygon, shape.progress, size)
                        if (ice == null) {
                            drawPath(path, confirmFace, alpha = split)
                        } else with(fade) {
                            drawFaceAtOpacity(split) {
                                drawPath(path, confirmFace)
                                clipPath(path) { with(ice) { drawIce(path) } }
                            }
                        }
                        path
                    } else {
                        renderer.outline
                    }
                    clipPath(outline) {
                        // Only the outline changes size. Keep the icon and the touch origin
                        // in the coordinates of the clickable target during a profile switch.
                        scale(1f / containerScale) { this@drawWithContent.drawContent() }
                    }
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactions,
                indication = ripple(color = tint),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        ConnectionButtonIcon(
            visible = showIcon,
            iconRes = iconRes,
            tint = {
                if (ice == null) tint else if (morph.split > 0.4f) confirmTint else Color.White
            },
            motionScheme = scheme,
        )
    }
}
