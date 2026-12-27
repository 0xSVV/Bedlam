package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.graphics.shapes.Morph
import ru.shapovalov.bedlam.R
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionButton(
    stage: ConnectionButtonStage,
    roseButton: Boolean,
    seasonalDetails: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false,
    isBlueprint: Boolean = false,
    enabled: Boolean = true,
    isConfirming: Boolean = false,
    onCancelSwitch: () -> Unit = {},
    onActionButtonsVisibilityChanged: ((Boolean) -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val isConnected = stage == ConnectionButtonStage.Connected
    val isConnecting = stage.isLoading
    val isError = stage == ConnectionButtonStage.Failed
    val useRose = roseButton && !isBlueprint
    val buttonSize = when {
        !useRose -> ConnectionFabContainerSize
        compactHeight -> 120.dp
        else -> 152.dp
    }
    val buttonMode = when {
        isConfirming -> ConnectionButtonMode.ConfirmSwitch
        isConnecting && !useRose -> ConnectionButtonMode.Loading
        else -> ConnectionButtonMode.Resting
    }

    val buttonMorph = remember(useRose) {
        ConnectionButtonMorph(
            restingShape = MaterialShapes.Square,
            loadingShapes = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons,
            confirmShape = MaterialShapes.Cookie9Sided,
            cancelShape = MaterialShapes.Circle,
            connecting = isConnecting && !useRose,
            confirming = isConfirming,
        )
    }

    LaunchedEffect(buttonMorph, buttonMode) {
        when (buttonMode) {
            ConnectionButtonMode.Loading -> buttonMorph.animateLoading()
            ConnectionButtonMode.Resting -> buttonMorph.settle()
            ConnectionButtonMode.ConfirmSwitch -> buttonMorph.split()
        }
    }

    val blueprintPulseAlpha = if (isBlueprint) {
        rememberInfiniteTransition(label = "blueprint-dash-pulse").animateFloat(
            initialValue = BlueprintDashMinAlpha,
            targetValue = BlueprintDashMaxAlpha,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = BlueprintDashPulseMs, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "blueprint-dash-alpha",
        )
    } else {
        null
    }

    // Keep the ice attached to the morph, independent of the ambient particle effect.
    // The dashed import target and the failure palette retain their own styling.
    val ice = if (seasonalDetails && !isBlueprint && (!isError || isConfirming || buttonMorph.isSplit)) {
        val dark = colorScheme.surface.luminance() < 0.5f
        val density = LocalDensity.current.density
        remember(dark, density) { ButtonIce(dark, density) }
    } else null
    // The ice face is pale in the light theme and dark in the dark theme. Use
    // container tones for the changing polygons so the action glyph stays legible.
    val solidPrimary = (isConfirming || isConnecting) && ice == null
    val connectionButtonColorState = animateColorAsState(
        targetValue = when {
            isBlueprint -> {
                val fill = colorScheme.surfaceContainerLow.copy(alpha = BlueprintFillAlpha)
                // Preserve the translucent appearance while hiding snow behind the import target.
                if (seasonalDetails) fill.compositeOver(colorScheme.surface) else fill
            }
            solidPrimary -> colorScheme.primary
            isConfirming || isConnecting || isConnected -> colorScheme.primaryContainer
            isError -> colorScheme.errorContainer
            else -> colorScheme.surfaceContainerHigh
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "connection-button-color",
    )
    val contentColor = when {
        isBlueprint -> colorScheme.primary
        solidPrimary -> colorScheme.onPrimary
        isConfirming || isConnecting || isConnected -> colorScheme.onPrimaryContainer
        isError -> colorScheme.onErrorContainer
        else -> colorScheme.onSurface
    }
    val connectionButtonContentColorState = animateColorAsState(
        targetValue = contentColor,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "connection-button-content-color",
    )
    val cancelButtonColor = colorScheme.surfaceContainerHigh

    val cancelCd = stringResource(R.string.dashboard_cancel_switch_cd)
    val iconRes = when {
        isConfirming -> R.drawable.ic_check
        isBlueprint -> R.drawable.ic_add
        isConnecting -> R.drawable.ic_close
        isConnected -> R.drawable.ic_pause
        useRose && isError -> R.drawable.ic_refresh
        else -> R.drawable.ic_power_settings_new
    }
    if (onActionButtonsVisibilityChanged != null) {
        DisposableEffect(onActionButtonsVisibilityChanged) {
            onDispose { onActionButtonsVisibilityChanged(false) }
        }
    }
    Box(
        modifier = Modifier
            .size(
                width = ConnectionFabContainerSize * 2 + ConnectionFabSplitGap,
                height = buttonSize,
            )
            .then(
                if (onActionButtonsVisibilityChanged != null) {
                    Modifier.onGloballyPositioned { coords ->
                        val bounds = coords.boundsInWindow()
                        onActionButtonsVisibilityChanged(
                            coords.isAttached && bounds.height >= coords.size.height * 0.5f
                        )
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (buttonMorph.isSplit) {
            ConnectionFab(
                shape = buttonMorph.cancelButton,
                ice = ice,
                containerColor = {
                    lerp(connectionButtonColorState.value, cancelButtonColor, buttonMorph.split.coerceIn(0f, 1f))
                },
                contentColor = colorScheme.onSurface,
                alpha = { (buttonMorph.split * CancelButtonFadeSpeed).coerceIn(0f, 1f) },
                onClick = onCancelSwitch,
                enabled = enabled && isConfirming,
                modifier = Modifier
                    .offset { IntOffset(-(ConnectionFabSplitOffset.toPx() * buttonMorph.split).roundToInt(), 0) }
                    .size(ConnectionFabContainerSize)
                    // Finish the visual merge without leaving a stale accessibility action.
                    .then(
                        if (isConfirming) Modifier.semantics { contentDescription = cancelCd }
                        else Modifier.clearAndSetSemantics {}
                    ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
                    tint = colorScheme.onSurface,
                )
            }
        }
        val buttonModifier = Modifier
            .zIndex(1f)
            .offset { IntOffset((ConnectionFabSplitOffset.toPx() * buttonMorph.split).roundToInt(), 0) }
            .then(modifier)
        if (useRose) {
            RoseButton(
                stage = stage,
                ice = ice,
                isConfirming = isConfirming,
                morph = buttonMorph,
                iconRes = iconRes,
                onClick = onClick,
                modifier = buttonModifier.size(if (isConfirming) ConnectionFabContainerSize else buttonSize),
                expandedSize = buttonSize,
                enabled = enabled,
            )
        } else {
            ConnectionFab(
                shape = buttonMorph.button,
                ice = ice,
                containerColor = { connectionButtonColorState.value },
                contentColor = contentColor,
                alpha = { 1f },
                dashedBorderColor = if (isBlueprint) {
                    { colorScheme.outline.copy(alpha = blueprintPulseAlpha?.value ?: BlueprintDashMaxAlpha) }
                } else {
                    null
                },
                enabled = enabled,
                onClick = onClick,
                modifier = buttonModifier.size(ConnectionFabContainerSize),
            ) {
                ConnectionButtonIcon(
                    visible = buttonMorph.showIcon,
                    iconRes = iconRes,
                    tint = { connectionButtonContentColorState.value },
                    motionScheme = motionScheme,
                )
            }
        }
    }
}

private enum class ConnectionButtonMode { Resting, Loading, ConfirmSwitch }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionButtonIcon(
    visible: Boolean,
    @DrawableRes iconRes: Int,
    tint: () -> Color,
    motionScheme: MotionScheme,
) {
    AnimatedContent(
        targetState = iconRes.takeIf { visible },
        transitionSpec = {
            val enter = fadeIn(motionScheme.defaultEffectsSpec()) +
                    scaleIn(motionScheme.defaultSpatialSpec(), initialScale = 0.6f)
            val exit = fadeOut(motionScheme.fastEffectsSpec()) +
                    scaleOut(motionScheme.defaultSpatialSpec(), targetScale = 0.6f)
            enter.togetherWith(exit).using(null)
        },
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
        label = "connection-icon",
    ) { icon ->
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
                tint = ColorProducer { tint() },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionFab(
    shape: MorphingShape,
    containerColor: () -> Color,
    contentColor: Color,
    alpha: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dashedBorderColor: (() -> Color)? = null,
    ice: ButtonIce? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val morph = remember(shape.fromShape, shape.toShape) { Morph(shape.fromShape, shape.toShape) }
    val geometry = remember { MorphGeometry() }
    val drawShadow = MaterialTheme.colorScheme.surface.luminance() >= 0.5f && dashedBorderColor == null
    val fade = remember { ButtonFaceFade() }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .drawWithCache {
                    // The brush and dash geometry stay fixed while the polygon morphs or pulses.
                    val shadowRadius = size.minDimension * 0.62f
                    val shadowCenter = Offset(size.width / 2f, size.height / 2f + ConnectionFabShadowOffset.toPx())
                    val shadow = if (drawShadow && shadowRadius > 0f) {
                        Brush.radialGradient(
                            0f to ConnectionFabShadowColor,
                            0.65f to ConnectionFabShadowColor.copy(alpha = ConnectionFabShadowColor.alpha * 0.45f),
                            1f to Color.Transparent,
                            center = shadowCenter,
                            radius = shadowRadius,
                        )
                    } else null
                    val strokePx = BlueprintDashStrokeWidth.toPx()
                    val insetScale = (1f - strokePx / size.minDimension.coerceAtLeast(1f)).coerceAtLeast(0f)
                    val dashes = if (dashedBorderColor != null) {
                        Stroke(
                            width = strokePx,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(BlueprintDashLength.toPx(), BlueprintDashGap.toPx()),
                            ),
                        )
                    } else null

                    fun ContentDrawScope.drawFace(path: Path) {
                        drawPath(path, color = containerColor())
                        if (dashes != null && dashedBorderColor != null) {
                            scale(insetScale) { drawPath(path, dashedBorderColor(), style = dashes) }
                        }
                        clipPath(path) {
                            if (ice != null) with(ice) { drawIce(path) }
                            this@drawFace.drawContent()
                        }
                    }

                    onDrawWithContent {
                        val opacity = alpha()
                        if (opacity <= 0f || size.minDimension == 0f) return@onDrawWithContent
                        val path = geometry.path(morph, shape.progress, size)
                        if (shadow != null) {
                            drawCircle(shadow, radius = shadowRadius, center = shadowCenter, alpha = opacity)
                        }
                        with(fade) { drawFaceAtOpacity(opacity) { drawFace(path) } }
                    }
                }
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = contentColor),
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

// Only the brief split/merge needs a layer. Fading the overlapping ice, fill and
// crystals separately makes a nearly transparent button look almost opaque.
internal class ButtonFaceFade {
    private val paint by lazy(LazyThreadSafetyMode.NONE) { Paint() }
    private var bounds = Rect.Zero

    inline fun DrawScope.drawFaceAtOpacity(opacity: Float, draw: () -> Unit) {
        if (opacity >= 1f) {
            draw()
        } else if (opacity > 0f) {
            if (bounds.size != size) bounds = size.toRect()
            paint.alpha = opacity
            drawIntoCanvas { it.withSaveLayer(bounds, paint) { draw() } }
        }
    }
}

private const val CancelButtonFadeSpeed = 3f
private const val BlueprintFillAlpha = 0.6f
private const val BlueprintDashMinAlpha = 0.55f
private const val BlueprintDashMaxAlpha = 0.95f
private const val BlueprintDashPulseMs = 2400
private val BlueprintDashStrokeWidth = 2.dp
private val BlueprintDashLength = 9.dp
private val BlueprintDashGap = 7.dp
internal val ConnectionFabContainerSize = 96.dp
private val ConnectionFabSplitGap = 16.dp
private val ConnectionFabSplitOffset = (ConnectionFabContainerSize + ConnectionFabSplitGap) / 2
private val ConnectionFabShadowOffset = 3.dp
private val ConnectionFabShadowColor = Color.Black.copy(alpha = 0.22f)
