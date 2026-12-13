package ru.shapovalov.bedlam.feature.dashboard.ui

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.graphics.shapes.Morph
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.formatDuration
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionHero(
    connectionState: ConnectionState,
    connectedSinceMillis: Long?,
    hasActiveProfile: Boolean,
    hasProfiles: Boolean = hasActiveProfile,
    activeProfileName: String? = null,
    pendingSwitchName: String?,
    onToggle: () -> Unit,
    onConfirmSwitch: () -> Unit,
    onCancelSwitch: () -> Unit,
    onOpenSession: () -> Unit,
    onImport: (() -> Unit)? = null,
    isImporting: Boolean = false,
    compactHeight: Boolean = false,
    onActionButtonsVisibilityChanged: ((Boolean) -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val isConnected = connectionState is ConnectionState.Connected
    val isConnecting = connectionState is ConnectionState.Connecting ||
            connectionState is ConnectionState.Reconnecting
    val isError = connectionState is ConnectionState.Error
    val isConfirming = pendingSwitchName != null
    val isBlueprint = !hasProfiles && connectionState is ConnectionState.Disconnected && !isConfirming
    var showWhereToGetHelp by rememberSaveable { mutableStateOf(false) }
    val buttonMode = when {
        isConfirming -> ConnectionButtonMode.ConfirmSwitch
        isConnecting -> ConnectionButtonMode.Loading
        else -> ConnectionButtonMode.Resting
    }

    val buttonMorph = remember {
        ConnectionButtonMorph(
            restingShape = MaterialShapes.Square,
            loadingShapes = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons,
            confirmShape = MaterialShapes.Cookie9Sided,
            cancelShape = MaterialShapes.Circle,
            connecting = isConnecting,
            confirming = isConfirming,
        )
    }

    LaunchedEffect(buttonMode) {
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

    val headlineColorState = animateColorAsState(
        targetValue = if (isBlueprint) colorScheme.onSurfaceVariant else colorScheme.onSurface,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "hero-headline-color",
    )
    val connectionButtonColorState = animateColorAsState(
        targetValue = when {
            isBlueprint -> colorScheme.surfaceContainerLow.copy(alpha = BlueprintFillAlpha)
            isConfirming || isConnecting -> colorScheme.primary
            isError -> colorScheme.errorContainer
            isConnected -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHigh
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "connection-button-color",
    )
    val connectionButtonContentColorState = animateColorAsState(
        targetValue = when {
            isBlueprint -> colorScheme.primary
            isConfirming || isConnecting -> colorScheme.onPrimary
            isError -> colorScheme.onErrorContainer
            isConnected -> colorScheme.onPrimaryContainer
            else -> colorScheme.onSurface
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "connection-button-content-color",
    )
    val cancelButtonColor = colorScheme.surfaceContainerHigh

    val stateText = if (isBlueprint) {
        stringResource(R.string.dashboard_empty_title)
    } else {
        connectionState.displayText()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val targetHeadline = when {
            isConfirming -> HeroHeadline.Text(
                value = stringResource(R.string.dashboard_confirm_switch_title),
                rank = HeadlineRankConfirmSwitch,
            )

            isConnected -> HeroHeadline.ConnectedState
            isConnecting -> HeroHeadline.Text(value = stateText, rank = HeadlineRankConnecting)
            isBlueprint -> HeroHeadline.Text(
                value = stringResource(R.string.dashboard_empty_title),
                rank = HeadlineRankBlueprint,
            )
            else -> HeroHeadline.Text(value = stateText, rank = HeadlineRankIdle)
        }
        AnimatedContent(
            targetState = targetHeadline,
            transitionSpec = {
                heroTextTransition(
                    motionScheme = motionScheme,
                    forward = targetState.rank >= initialState.rank,
                )
            },
            contentAlignment = Alignment.Center,
            label = "hero-headline",
        ) { headline ->
            val style = MaterialTheme.typography.headlineLargeEmphasized.copy(
                fontFeatureSettings = "tnum",
            )
            when (headline) {
                is HeroHeadline.Text -> Text(
                    text = headline.value,
                    style = style,
                    color = headlineColorState.value,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )

                HeroHeadline.ConnectedState -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.dashboard_state_connected),
                        style = style,
                        color = headlineColorState.value,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    ConnectedDurationHeadline(
                        connectedSinceMillis = connectedSinceMillis,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = colorScheme.primary,
                    )
                }
            }
        }
        val profileName = pendingSwitchName ?: activeProfileName
        val subtitle = when {
            profileName != null -> HeroSubtitle(text = profileName, isHint = false)
            isBlueprint -> HeroSubtitle(
                text = stringResource(R.string.dashboard_empty_import_prompt),
                isHint = true,
            )

            else -> null
        }
        AnimatedContent(
            targetState = subtitle,
            transitionSpec = {
                val enter = fadeIn(motionScheme.defaultEffectsSpec())
                val exit = fadeOut(motionScheme.fastEffectsSpec())
                ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
            },
            contentAlignment = Alignment.Center,
            label = "hero-subtitle",
        ) { current ->
            if (current != null) {
                Text(
                    text = current.text,
                    style = if (current.isHint) {
                        MaterialTheme.typography.bodyMedium
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = if (current.isHint) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = spacing.small),
                )
            }
        }
        Spacer(Modifier.height(if (compactHeight) spacing.medium else spacing.large))

        val toggleCd = stringResource(
            when {
                isBlueprint -> R.string.dashboard_action_import_cd
                isConnected -> R.string.action_disconnect
                isConnecting -> R.string.action_cancel
                isError -> R.string.action_reconnect
                else -> R.string.action_connect
            }
        )
        val confirmCd = pendingSwitchName?.let { stringResource(R.string.dashboard_confirm_switch_cd, it) }
        val cancelCd = stringResource(R.string.dashboard_cancel_switch_cd)
        val iconRes = when {
            isConfirming -> R.drawable.ic_check
            isBlueprint -> R.drawable.ic_add
            isConnecting -> R.drawable.ic_close
            isConnected -> R.drawable.ic_pause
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
                    height = ConnectionFabContainerSize,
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
                    containerColor = {
                        lerp(connectionButtonColorState.value, cancelButtonColor, buttonMorph.split.coerceIn(0f, 1f))
                    },
                    contentColor = colorScheme.onSurface,
                    alpha = { (buttonMorph.split * CancelButtonFadeSpeed).coerceIn(0f, 1f) },
                    onClick = onCancelSwitch,
                    modifier = Modifier
                        .offset { IntOffset(-(ConnectionFabSplitOffset.toPx() * buttonMorph.split).roundToInt(), 0) }
                        .size(ConnectionFabContainerSize)
                        .semantics { contentDescription = cancelCd },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
                        tint = colorScheme.onSurface,
                    )
                }
            }
            val heroClick = when {
                isConfirming -> onConfirmSwitch
                isBlueprint && onImport != null -> onImport
                else -> onToggle
            }
            val heroEnabled = !isBlueprint || !isImporting
            ConnectionFab(
                shape = buttonMorph.button,
                containerColor = { connectionButtonColorState.value },
                contentColor = connectionButtonContentColorState.value,
                alpha = { 1f },
                dashedBorderColor = if (isBlueprint) {
                    { colorScheme.outline.copy(alpha = blueprintPulseAlpha?.value ?: BlueprintDashMaxAlpha) }
                } else {
                    null
                },
                enabled = heroEnabled,
                onClick = heroClick,
                modifier = Modifier
                    .zIndex(1f)
                    .offset { IntOffset((ConnectionFabSplitOffset.toPx() * buttonMorph.split).roundToInt(), 0) }
                    .size(ConnectionFabContainerSize)
                    .semantics {
                        contentDescription = confirmCd ?: toggleCd
                        if (!isBlueprint) stateDescription = stateText
                    },
            ) {
                ConnectionButtonIcon(
                    visible = buttonMorph.showIcon,
                    iconRes = iconRes,
                    tint = { connectionButtonContentColorState.value },
                    motionScheme = motionScheme,
                )
            }
        }
        val actionHintLabel = when {
            isConfirming -> null
            isBlueprint -> stringResource(R.string.dashboard_action_import_cd)
            isConnected -> stringResource(R.string.action_disconnect)
            isConnecting -> stringResource(R.string.action_cancel)
            isError -> stringResource(R.string.action_reconnect)
            hasActiveProfile -> stringResource(R.string.action_connect)
            else -> null
        }
        if (actionHintLabel != null) {
            Text(
                text = actionHintLabel,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = if (isConnected || isBlueprint) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = spacing.small)
                    .clearAndSetSemantics {},
            )
        }
        if (isBlueprint) {
            TextButton(onClick = { showWhereToGetHelp = true }) {
                Text(stringResource(R.string.dashboard_empty_help_link))
            }
        }
        Spacer(Modifier.height(if (compactHeight) spacing.small else spacing.medium))
        val chipLabelColor = when (connectionState) {
            is ConnectionState.Connected -> colorScheme.primary
            is ConnectionState.Error -> colorScheme.error
            else -> colorScheme.onSurfaceVariant
        }
        val sessionChipLabel = stringResource(
            when (connectionState) {
                is ConnectionState.Connected -> R.string.dashboard_session_vpn
                ConnectionState.Connecting -> R.string.dashboard_session_connecting
                is ConnectionState.Reconnecting -> R.string.dashboard_session_reconnecting
                is ConnectionState.Error -> R.string.session_title
                is ConnectionState.Disconnected -> R.string.dashboard_session_direct
            }
        )
        val openSessionCd = stringResource(R.string.dashboard_open_session_cd)
        ElevatedAssistChip(
            onClick = onOpenSession,
            enabled = true,
            label = {
                Text(
                    text = sessionChipLabel,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            },
            trailingIcon = {
                Icon(
                    painterResource(R.drawable.ic_keyboard_arrow_right),
                    contentDescription = null,
                    modifier = Modifier.size(ChipTrailingIconSize),
                )
            },
            colors = AssistChipDefaults.elevatedAssistChipColors(
                labelColor = chipLabelColor,
                trailingIconContentColor = chipLabelColor,
            ),
            modifier = Modifier.semantics {
                onClick(label = openSessionCd) {
                    onOpenSession()
                    true
                }
            },
        )
        if (hasProfiles && !hasActiveProfile && connectionState is ConnectionState.Disconnected) {
            Spacer(Modifier.height(spacing.small))
            Text(
                text = stringResource(R.string.dashboard_select_profile_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
        if (connectionState is ConnectionState.Error) {
            Spacer(Modifier.height(spacing.small))
            Text(
                text = connectionState.message,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.error,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (showWhereToGetHelp) {
        AlertDialog(
            onDismissRequest = { showWhereToGetHelp = false },
            title = { Text(stringResource(R.string.dashboard_empty_help_link)) },
            text = { Text(stringResource(R.string.dashboard_empty_help_body)) },
            confirmButton = {
                TextButton(onClick = { showWhereToGetHelp = false }) {
                    Text(stringResource(R.string.action_done))
                }
            },
        )
    }
}

private enum class ConnectionButtonMode { Resting, Loading, ConfirmSwitch }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionButtonIcon(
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
            enter.togetherWith(exit)
        },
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
private fun heroTextTransition(
    motionScheme: MotionScheme,
    forward: Boolean,
): ContentTransform {
    val direction = if (forward) 1 else -1
    val enter = fadeIn(motionScheme.defaultEffectsSpec()) +
        scaleIn(motionScheme.defaultSpatialSpec(), initialScale = HeadlineTransitionScale) +
        slideInVertically(motionScheme.defaultSpatialSpec()) { direction * it / 2 }
    val exit = fadeOut(motionScheme.fastEffectsSpec()) +
        scaleOut(motionScheme.fastEffectsSpec(), targetScale = HeadlineTransitionScale) +
        slideOutVertically(motionScheme.defaultSpatialSpec()) { -direction * it / 2 }
    return ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
}

private sealed interface HeroHeadline {
    val rank: Int

    data class Text(val value: String, override val rank: Int) : HeroHeadline

    data object ConnectedState : HeroHeadline {
        override val rank: Int = HeadlineRankConnected
    }
}

private data class HeroSubtitle(val text: String, val isHint: Boolean)

@Composable
private fun ConnectedDurationHeadline(
    connectedSinceMillis: Long?,
    style: TextStyle,
    color: Color,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val elapsedSeconds = remember {
        mutableLongStateOf(connectedSinceMillis?.let(::secondsSince) ?: 0L)
    }
    LaunchedEffect(connectedSinceMillis, lifecycleOwner) {
        val since = connectedSinceMillis ?: return@LaunchedEffect
        elapsedSeconds.longValue = secondsSince(since)
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                elapsedSeconds.longValue = secondsSince(since)
                delay(1000)
            }
        }
    }
    val durationText = formatDuration(elapsedSeconds.longValue)
    val durationCd = stringResource(R.string.dashboard_connected_for, durationText)
    Text(
        text = durationText,
        style = style,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { contentDescription = durationCd },
    )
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
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val morph = remember(shape.fromShape, shape.toShape) { Morph(shape.fromShape, shape.toShape) }
    val geometry = remember { MorphGeometry() }
    val drawShadow = MaterialTheme.colorScheme.surface.luminance() >= 0.5f && dashedBorderColor == null
    val contentPaint = remember { Paint() }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .drawWithContent {
                    val opacity = alpha()
                    val path = geometry.path(morph, shape.progress, size)
                    // Fast GPU radial shadow halo in light theme; avoids per-frame CPU/GPU BlurMaskFilter
                    // rasterization and skips shadow entirely in dark theme where it is invisible.
                    if (drawShadow && opacity > 0f) {
                        val shadowRadius = size.minDimension * 0.62f
                        val shadowCenter = Offset(
                            x = size.width / 2f,
                            y = size.height / 2f + ConnectionFabShadowOffset.toPx(),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to ConnectionFabShadowColor.copy(alpha = ConnectionFabShadowColor.alpha * opacity),
                                    0.65f to ConnectionFabShadowColor.copy(alpha = ConnectionFabShadowColor.alpha * 0.45f * opacity),
                                    1.0f to Color.Transparent,
                                ),
                                center = shadowCenter,
                                radius = shadowRadius,
                            ),
                            radius = shadowRadius,
                            center = shadowCenter,
                        )
                    }
                    drawPath(path, color = containerColor(), alpha = opacity)
                    if (dashedBorderColor != null) {
                        val strokePx = BlueprintDashStrokeWidth.toPx()
                        val insetScale = ((size.minDimension - strokePx) / size.minDimension).coerceIn(0f, 1f)
                        val dashEffect = PathEffect.dashPathEffect(
                            floatArrayOf(BlueprintDashLength.toPx(), BlueprintDashGap.toPx()),
                            0f,
                        )
                        scale(scale = insetScale, pivot = center) {
                            drawPath(
                                path = path,
                                color = dashedBorderColor(),
                                alpha = opacity,
                                style = Stroke(
                                    width = strokePx,
                                    cap = StrokeCap.Round,
                                    pathEffect = dashEffect,
                                ),
                            )
                        }
                    }
                    clipPath(path) {
                        if (opacity < 1f) {
                            contentPaint.alpha = opacity
                            drawIntoCanvas { canvas ->
                                canvas.withSaveLayer(size.toRect(), contentPaint) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                        } else {
                            this@drawWithContent.drawContent()
                        }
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

@Composable
private fun ConnectionState.displayText(): String = when (this) {
    is ConnectionState.Disconnected -> stringResource(R.string.dashboard_state_disconnected)
    ConnectionState.Connecting -> stringResource(R.string.dashboard_state_connecting)
    is ConnectionState.Connected -> stringResource(R.string.dashboard_state_connected)
    is ConnectionState.Reconnecting -> stringResource(
        R.string.dashboard_state_reconnecting,
        attempt
    )

    is ConnectionState.Error -> stringResource(R.string.dashboard_state_error)
}

private fun secondsSince(elapsedRealtimeMillis: Long): Long =
    (SystemClock.elapsedRealtime() - elapsedRealtimeMillis) / 1000

private const val CancelButtonFadeSpeed = 3f
private const val HeadlineTransitionScale = 0.92f
private const val HeadlineRankBlueprint = 0
private const val HeadlineRankIdle = 1
private const val HeadlineRankConnecting = 2
private const val HeadlineRankConnected = 3
private const val HeadlineRankConfirmSwitch = 4
private const val BlueprintFillAlpha = 0.6f
private const val BlueprintDashMinAlpha = 0.55f
private const val BlueprintDashMaxAlpha = 0.95f
private const val BlueprintDashPulseMs = 2400
private val BlueprintDashStrokeWidth = 2.dp
private val BlueprintDashLength = 9.dp
private val BlueprintDashGap = 7.dp
private val ConnectionFabContainerSize = 96.dp
private val ConnectionFabSplitGap = 16.dp
private val ConnectionFabSplitOffset = (ConnectionFabContainerSize + ConnectionFabSplitGap) / 2
private val ConnectionFabShadowOffset = 3.dp
private val ConnectionFabShadowColor = Color.Black.copy(alpha = 0.22f)
private val ChipTrailingIconSize = 18.dp
