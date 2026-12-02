package ru.shapovalov.bedlam.feature.dashboard.ui

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val isConnected = connectionState is ConnectionState.Connected
    val isConnecting = connectionState is ConnectionState.Connecting ||
            connectionState is ConnectionState.Reconnecting
    val isError = connectionState is ConnectionState.Error
    val isConfirming = pendingSwitchName != null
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

    val connectionButtonColorState = animateColorAsState(
        targetValue = when {
            isConfirming || isConnecting -> colorScheme.primary
            isError -> colorScheme.errorContainer
            isConnected -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHigh
        },
        label = "connection-button-color",
    )
    val connectionButtonContentColorState = animateColorAsState(
        targetValue = when {
            isConfirming -> colorScheme.onPrimary
            isError -> colorScheme.onErrorContainer
            else -> colorScheme.onSurface
        },
        label = "connection-button-content-color",
    )
    val cancelButtonColor = colorScheme.surfaceContainerHigh

    val stateText = connectionState.displayText()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            targetState = HeroHeadline(
                text = if (isConfirming) stringResource(R.string.dashboard_confirm_switch_title) else stateText,
                confirming = isConfirming,
            ),
            transitionSpec = {
                heroTextTransition(
                    motionScheme,
                    slide = initialState.confirming != targetState.confirming,
                    forward = targetState.confirming,
                )
            },
            contentAlignment = Alignment.Center,
            label = "hero-headline",
        ) { headline ->
            val style = MaterialTheme.typography.headlineLargeEmphasized.copy(
                fontFeatureSettings = "tnum",
            )
            Text(
                text = headline.text,
                style = style,
                color = colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val profileName = pendingSwitchName ?: activeProfileName
        if (profileName != null) {
            Spacer(Modifier.height(spacing.small))
            Text(profileName, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        if (isConnected && !isConfirming) {
            Spacer(Modifier.height(spacing.small))
            ConnectedDurationText(
                connectedSinceMillis = connectedSinceMillis,
                color = colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(spacing.large))

        val toggleCd = stringResource(
            when {
                isConnected || isConnecting -> R.string.action_disconnect
                isError -> R.string.action_reconnect
                else -> R.string.action_connect
            }
        )
        val confirmCd = pendingSwitchName?.let { stringResource(R.string.dashboard_confirm_switch_cd, it) }
        val cancelCd = stringResource(R.string.dashboard_cancel_switch_cd)
        val iconRes = when {
            isConfirming -> R.drawable.ic_check
            isConnected -> R.drawable.ic_pause
            else -> R.drawable.ic_power_settings_new
        }
        Box(
            modifier = Modifier.size(
                width = ConnectionFabContainerSize * 2 + ConnectionFabSplitGap,
                height = ConnectionFabContainerSize,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (buttonMorph.isSplit) {
                ConnectionFab(
                    shape = buttonMorph.cancelButton,
                    containerColor = {
                        lerp(connectionButtonColorState.value, cancelButtonColor, buttonMorph.split.coerceIn(0f, 1f))
                    },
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
            ConnectionFab(
                shape = buttonMorph.button,
                containerColor = { connectionButtonColorState.value },
                alpha = { 1f },
                onClick = if (isConfirming) onConfirmSwitch else onToggle,
                modifier = Modifier
                    .zIndex(1f)
                    .offset { IntOffset((ConnectionFabSplitOffset.toPx() * buttonMorph.split).roundToInt(), 0) }
                    .size(ConnectionFabContainerSize)
                    .semantics {
                        contentDescription = confirmCd ?: toggleCd
                        stateDescription = stateText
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
        Spacer(Modifier.height(spacing.large))
        val chipLabelColor = when (connectionState) {
            is ConnectionState.Connected -> colorScheme.primary
            is ConnectionState.Error -> colorScheme.error
            else -> colorScheme.onSurfaceVariant
        }
        val openSessionCd = stringResource(R.string.dashboard_open_session_cd)
        ElevatedAssistChip(
            onClick = onOpenSession,
            label = {
                Text(
                    text = stringResource(R.string.session_title),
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
                liveRegion = LiveRegionMode.Polite
            },
        )
        if (!hasActiveProfile && connectionState is ConnectionState.Disconnected) {
            Spacer(Modifier.height(spacing.small))
            Text(
                text = stringResource(if (hasProfiles) R.string.dashboard_select_profile_hint else R.string.dashboard_empty_hint),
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
    slide: Boolean,
    forward: Boolean,
): ContentTransform {
    val fadeIn = fadeIn(motionScheme.defaultEffectsSpec())
    val fadeOut = fadeOut(motionScheme.fastEffectsSpec())
    if (!slide) return ContentTransform(fadeIn, fadeOut, sizeTransform = SizeTransform(clip = false))
    val direction = if (forward) 1 else -1
    val enter = fadeIn + slideInVertically(motionScheme.defaultSpatialSpec()) { direction * it / 2 }
    val exit = fadeOut + slideOutVertically(motionScheme.defaultSpatialSpec()) { -direction * it / 2 }
    return ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
}

private data class HeroHeadline(val text: String, val confirming: Boolean)

@Composable
private fun ConnectedDurationText(
    connectedSinceMillis: Long?,
    color: Color,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val elapsedSeconds = remember(connectedSinceMillis) {
        mutableLongStateOf(connectedSinceMillis?.let(::secondsSince) ?: 0L)
    }
    LaunchedEffect(connectedSinceMillis, lifecycleOwner) {
        if (connectedSinceMillis == null) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                elapsedSeconds.longValue = secondsSince(connectedSinceMillis)
                delay(1000)
            }
        }
    }
    Text(
        text = stringResource(R.string.dashboard_connected_for, formatDuration(elapsedSeconds.longValue)),
        style = MaterialTheme.typography.bodyLarge,
        color = color,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionFab(
    shape: MorphingShape,
    containerColor: () -> Color,
    alpha: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val morph = remember(shape.fromShape, shape.toShape) { Morph(shape.fromShape, shape.toShape) }
    val geometry = remember { MorphGeometry() }
    val drawShadow = MaterialTheme.colorScheme.surface.luminance() >= 0.5f
    val contentPaint = remember { Paint() }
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
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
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
private val ConnectionFabContainerSize = 96.dp
private val ConnectionFabSplitGap = 16.dp
private val ConnectionFabSplitOffset = (ConnectionFabContainerSize + ConnectionFabSplitGap) / 2
private val ConnectionFabShadowOffset = 3.dp
private val ConnectionFabShadowColor = Color.Black.copy(alpha = 0.22f)
private val ChipTrailingIconSize = 18.dp
