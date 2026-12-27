package ru.shapovalov.bedlam.feature.dashboard.ui

import android.os.SystemClock
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.util.formatDuration
import ru.shapovalov.bedlam.ui.theme.LocalAppearance
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionHero(
    connectionState: ConnectionState,
    connectedSinceMillis: Long?,
    hasActiveProfile: Boolean,
    hasProfiles: Boolean = hasActiveProfile,
    activeProfileName: String? = null,
    activeLatency: LatencyResult? = null,
    roseButton: Boolean = LocalAppearance.current.roseButton,
    seasonalDetails: Boolean = LocalAppearance.current.seasonalDetails,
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
    val textBacking = if (seasonalDetails) {
        val surface = colorScheme.surface
        remember(surface) { Modifier.softenSnowBehindText(surface) }
    } else Modifier
    val motionScheme = MaterialTheme.motionScheme
    val isConnected = connectionState is ConnectionState.Connected
    val isConnecting = connectionState is ConnectionState.Connecting ||
            connectionState is ConnectionState.Reconnecting
    val isError = connectionState is ConnectionState.Error
    val isConfirming = pendingSwitchName != null
    val isBlueprint = !hasProfiles && connectionState is ConnectionState.Disconnected && !isConfirming
    var showWhereToGetHelp by rememberSaveable { mutableStateOf(false) }
    val stage = when (connectionState) {
        is ConnectionState.Disconnected -> ConnectionButtonStage.Idle
        ConnectionState.Connecting -> if (roseButton) rememberDialStage() else ConnectionButtonStage.Connecting
        is ConnectionState.Connected -> ConnectionButtonStage.Connected
        is ConnectionState.Reconnecting -> ConnectionButtonStage.Reconnecting
        is ConnectionState.Error -> ConnectionButtonStage.Failed
    }

    val headlineColorState = animateColorAsState(
        targetValue = if (isBlueprint) colorScheme.onSurfaceVariant else colorScheme.onSurface,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "hero-headline-color",
    )
    val stateText = when {
        isBlueprint -> stringResource(R.string.dashboard_empty_title)
        stage == ConnectionButtonStage.Waiting -> stringResource(R.string.dashboard_state_still_connecting)
        else -> connectionState.displayText()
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
            modifier = textBacking,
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
                        latency = activeLatency,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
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
            modifier = textBacking,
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
        ConnectionButton(
            stage = stage,
            roseButton = roseButton,
            seasonalDetails = seasonalDetails,
            compactHeight = compactHeight,
            isBlueprint = isBlueprint,
            enabled = !isBlueprint || !isImporting,
            isConfirming = isConfirming,
            onCancelSwitch = onCancelSwitch,
            onActionButtonsVisibilityChanged = onActionButtonsVisibilityChanged,
            onClick = when {
                isConfirming -> onConfirmSwitch
                isBlueprint && onImport != null -> onImport
                else -> onToggle
            },
            modifier = Modifier.semantics {
                contentDescription = confirmCd ?: toggleCd
                if (!isBlueprint && !isConfirming) stateDescription = stateText
            },
        )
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
                    .then(textBacking)
                    .clearAndSetSemantics {},
            )
        }
        if (isBlueprint) {
            TextButton(onClick = { showWhereToGetHelp = true }) {
                Text(stringResource(R.string.dashboard_empty_help_link), modifier = textBacking)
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
                modifier = textBacking,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
        if (connectionState is ConnectionState.Error) {
            Spacer(Modifier.height(spacing.small))
            Text(
                text = connectionState.message,
                modifier = textBacking,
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
    latency: LatencyResult?,
    style: TextStyle,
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
    val check = latency.checkMessageRes()?.let { stringResource(it) }
    Text(
        text = if (check == null) durationText else "$durationText · $check",
        style = style,
        color = if (check == null || latency == LatencyResult.Measuring) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.extendedColors.statusWarning
        },
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics {
            contentDescription = durationCd
            if (check != null) stateDescription = check
        },
    )
}

@StringRes
private fun LatencyResult?.checkMessageRes(): Int? = when (this) {
    LatencyResult.Measuring -> R.string.dashboard_check_running
    LatencyResult.TimedOut -> R.string.dashboard_check_timeout
    LatencyResult.Unreachable -> R.string.dashboard_check_failed
    LatencyResult.NoNetwork, LatencyResult.ConnectionFailed -> R.string.dashboard_check_unavailable
    null, LatencyResult.Idle, is LatencyResult.Success -> null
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

private const val HeadlineTransitionScale = 0.92f
private const val HeadlineRankBlueprint = 0
private const val HeadlineRankIdle = 1
private const val HeadlineRankConnecting = 2
private const val HeadlineRankConnected = 3
private const val HeadlineRankConfirmSwitch = 4
private val ChipTrailingIconSize = 18.dp
