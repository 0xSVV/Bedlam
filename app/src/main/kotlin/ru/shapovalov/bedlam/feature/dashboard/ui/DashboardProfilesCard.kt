package ru.shapovalov.bedlam.feature.dashboard.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.ui.theme.LocalAppearance
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.serverDisplayAddress
import java.util.Date

/**
 * Emits the Profiles section header and segmented profile cards lazily into a [LazyListScope]
 * so large profile lists only compose visible rows.
 */
internal fun LazyListScope.profilesCardItems(
    profiles: List<Profile>,
    activeProfileId: String?,
    latencies: Map<String, LatencyResult>,
    onSelect: (String) -> Unit,
    onOpenConfig: (String) -> Unit,
    onPingAll: () -> Unit,
    onPingProfile: ((String) -> Unit)? = null,
    horizontalPadding: Dp = 0.dp,
    @Suppress("UNUSED_PARAMETER") onImport: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") isImporting: Boolean = false,
    latencyMeasuredAt: Map<String, Long> = emptyMap(),
    pendingSwitchProfileId: String? = null,
    selectionEnabled: Boolean = true,
) {
    if (profiles.isEmpty()) return

    val isAnyMeasuring = profiles.any { latencies[it.id] == LatencyResult.Measuring }

    item(key = "profiles-section-header", contentType = "profiles-header") {
        ProfilesSectionHeader(
            profileCount = profiles.size,
            isMeasuring = isAnyMeasuring,
            onPingAll = onPingAll,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .padding(bottom = MaterialTheme.spacing.xSmall),
        )
    }

    itemsIndexed(
        items = profiles,
        key = { _, profile -> profile.id },
        contentType = { _, _ -> "profile-row" },
    ) { index, profile ->
        val isFirst = index == 0
        val isLast = index == profiles.lastIndex
        ProfileSegmentedItem(
            profile = profile,
            isFirst = isFirst,
            isLast = isLast,
            isActive = profile.id == activeProfileId,
            selectionEnabled = selectionEnabled,
            isPendingSwitch = profile.id == pendingSwitchProfileId && profile.id != activeProfileId,
            latency = latencies[profile.id] ?: LatencyResult.Idle,
            measuredAtMillis = latencyMeasuredAt[profile.id],
            onClick = { onSelect(profile.id) },
            onOpenConfig = { onOpenConfig(profile.id) },
            onPing = onPingProfile?.let { ping -> { ping(profile.id) } },
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .padding(bottom = if (isLast) 0.dp else SegmentedItemGap),
        )
    }
}

@Composable
internal fun ProfilesCard(
    profiles: List<Profile>,
    activeProfileId: String?,
    latencies: Map<String, LatencyResult>,
    onSelect: (String) -> Unit,
    onOpenConfig: (String) -> Unit,
    onPingAll: () -> Unit,
    modifier: Modifier = Modifier,
    onPingProfile: ((String) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onImport: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") isImporting: Boolean = false,
    latencyMeasuredAt: Map<String, Long> = emptyMap(),
    pendingSwitchProfileId: String? = null,
    selectionEnabled: Boolean = true,
) {
    if (profiles.isEmpty()) return
    val spacing = MaterialTheme.spacing
    val isAnyMeasuring = profiles.any { latencies[it.id] == LatencyResult.Measuring }

    Column(modifier = modifier.fillMaxWidth()) {
        ProfilesSectionHeader(
            profileCount = profiles.size,
            isMeasuring = isAnyMeasuring,
            onPingAll = onPingAll,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = spacing.xSmall),
        )
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(SegmentedItemGap),
        ) {
            profiles.forEachIndexed { index, profile ->
                ProfileSegmentedItem(
                    profile = profile,
                    isFirst = index == 0,
                    isLast = index == profiles.lastIndex,
                    isActive = profile.id == activeProfileId,
                    selectionEnabled = selectionEnabled,
                    isPendingSwitch = profile.id == pendingSwitchProfileId && profile.id != activeProfileId,
                    latency = latencies[profile.id] ?: LatencyResult.Idle,
                    measuredAtMillis = latencyMeasuredAt[profile.id],
                    onClick = { onSelect(profile.id) },
                    onOpenConfig = { onOpenConfig(profile.id) },
                    onPing = onPingProfile?.let { ping -> { ping(profile.id) } },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfilesSectionHeader(
    profileCount: Int,
    isMeasuring: Boolean,
    onPingAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val textBacking = if (LocalAppearance.current.seasonalDetails) {
        val surface = colorScheme.surface
        remember(surface) { Modifier.softenSnowBehindText(surface) }
    } else Modifier
    val spinRotation = if (isMeasuring) {
        rememberInfiniteTransition(label = "ping-all-spin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = PingSpinDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ping-all-rotation",
        )
    } else {
        null
    }
    val pingAllCd = stringResource(R.string.dashboard_ping_all_cd)
    val actionLabel = stringResource(
        if (isMeasuring) R.string.dashboard_latency_measuring else R.string.dashboard_ping_all
    )
    val actionColor = if (isMeasuring) colorScheme.primary else colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = SectionHeaderMinHeight)
            .padding(start = spacing.xSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.dashboard_profiles_section_count, profileCount),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = colorScheme.onSurfaceVariant,
            modifier = textBacking.semantics { heading() },
        )
        if (profileCount >= 2) {
            TextButton(
                onClick = onPingAll,
                enabled = !isMeasuring,
                contentPadding = PaddingValues(horizontal = spacing.small, vertical = spacing.xSmall),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = actionColor,
                    disabledContentColor = actionColor,
                ),
                modifier = textBacking.semantics {
                    contentDescription = if (isMeasuring) actionLabel else pingAllCd
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier
                        .size(PingAllIconSize)
                        .graphicsLayer {
                            rotationZ = spinRotation?.value ?: 0f
                        },
                )
                Spacer(Modifier.width(spacing.xSmall))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileSegmentedItem(
    profile: Profile,
    isFirst: Boolean,
    isLast: Boolean,
    isActive: Boolean,
    isPendingSwitch: Boolean,
    selectionEnabled: Boolean,
    latency: LatencyResult,
    measuredAtMillis: Long?,
    onClick: () -> Unit,
    onOpenConfig: () -> Unit,
    onPing: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val fontScale = LocalDensity.current.fontScale

    val containerColor by animateColorAsState(
        targetValue = when {
            isActive -> colorScheme.secondaryContainer
            isPendingSwitch -> colorScheme.primaryContainer.copy(alpha = PendingSwitchContainerAlpha)
            else -> colorScheme.surfaceContainerLow
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "profile-container-color",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isActive) colorScheme.onSecondaryContainer else colorScheme.onSurface,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "profile-title-color",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (isActive) {
            colorScheme.onSecondaryContainer.copy(alpha = ActiveSubtitleAlpha)
        } else {
            colorScheme.onSurfaceVariant
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "profile-subtitle-color",
    )

    val topRadius by animateDpAsState(
        targetValue = if (isFirst) ProfilesCardOuterRadius else ProfilesCardInnerRadius,
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "profile-top-radius",
    )
    val bottomRadius by animateDpAsState(
        targetValue = if (isLast) ProfilesCardOuterRadius else ProfilesCardInnerRadius,
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "profile-bottom-radius",
    )
    val shape = RoundedCornerShape(
        topStart = topRadius,
        topEnd = topRadius,
        bottomStart = bottomRadius,
        bottomEnd = bottomRadius,
    )

    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = if (isPendingSwitch) BorderStroke(1.5.dp, colorScheme.primary) else null,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stackLatency = fontScale >= ProfileRowStackLatencyFontScale ||
                maxWidth < ProfileRowStackLatencyMinWidth
            val showLatency = onPing != null || latency !is LatencyResult.Idle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = spacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = isActive,
                                enabled = selectionEnabled,
                                role = Role.RadioButton,
                                onClick = onClick,
                            )
                            .padding(
                                start = spacing.large,
                                end = spacing.small,
                                top = spacing.medium,
                                bottom = if (stackLatency && showLatency) spacing.xSmall else spacing.medium,
                            ),
                        verticalArrangement = Arrangement.spacedBy(spacing.xSmall / 2),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
                        ) {
                            if (isActive) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = titleColor,
                                    modifier = Modifier.size(ActiveCheckIconSize),
                                )
                            }
                            Text(
                                text = profile.name,
                                style = if (isActive) {
                                    MaterialTheme.typography.titleMediumEmphasized
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                                color = titleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = serverDisplayAddress(profile.config.server.address),
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (stackLatency && showLatency) {
                        LatencyButton(
                            profileName = profile.name,
                            latency = latency,
                            measuredAtMillis = measuredAtMillis,
                            textColor = titleColor,
                            onPing = onPing,
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.padding(start = spacing.small, bottom = spacing.xSmall),
                        )
                    }
                }
                if (!stackLatency && showLatency) {
                    LatencyButton(
                        profileName = profile.name,
                        latency = latency,
                        measuredAtMillis = measuredAtMillis,
                        textColor = titleColor,
                        onPing = onPing,
                    )
                }
                IconButton(onClick = onOpenConfig) {
                    Icon(
                        painterResource(R.drawable.ic_keyboard_arrow_right),
                        contentDescription = stringResource(R.string.profile_config_open_cd, profile.name),
                        tint = subtitleColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun LatencyButton(
    profileName: String,
    latency: LatencyResult,
    measuredAtMillis: Long?,
    textColor: Color,
    onPing: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.CenterEnd,
) {
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors
    val context = LocalContext.current
    val isMeasuring = latency is LatencyResult.Measuring
    val isIdle = latency is LatencyResult.Idle
    val dotColor: Color? = when (latency) {
        is LatencyResult.Success -> latencyGradientColor(
            ms = latency.ms,
            good = extendedColors.statusGood,
            moderate = extendedColors.statusWarning,
            poor = colorScheme.error,
        )

        LatencyResult.Unreachable,
        LatencyResult.TimedOut,
        LatencyResult.NoNetwork,
        LatencyResult.ConnectionFailed -> colorScheme.error

        LatencyResult.Measuring,
        LatencyResult.Idle -> null
    }

    val measuredTime = remember(measuredAtMillis, context) {
        measuredAtMillis?.let { DateFormat.getTimeFormat(context).format(Date(it)) }
    }
    val baseLabel = when (latency) {
        LatencyResult.Idle -> stringResource(R.string.dashboard_ping_single)
        LatencyResult.TimedOut -> stringResource(R.string.dashboard_latency_timeout)
        LatencyResult.NoNetwork -> stringResource(R.string.dashboard_latency_no_network)
        LatencyResult.ConnectionFailed -> stringResource(R.string.dashboard_latency_connection_failed)
        LatencyResult.Measuring -> null
        is LatencyResult.Success -> stringResource(R.string.dashboard_latency_ms, latency.ms)
        LatencyResult.Unreachable -> stringResource(R.string.dashboard_latency_unreachable)
    }
    val label = if (!isIdle && baseLabel != null && measuredTime != null) {
        if (contentAlignment == Alignment.CenterStart) "$baseLabel\n$measuredTime" else "$baseLabel · $measuredTime"
    } else {
        baseLabel
    }
    val description = when (latency) {
        LatencyResult.Measuring -> stringResource(R.string.dashboard_latency_measuring_cd)
        LatencyResult.Unreachable -> stringResource(R.string.dashboard_latency_unreachable_cd)
        LatencyResult.ConnectionFailed -> stringResource(R.string.dashboard_latency_connection_failed_cd)
        else -> null
    }?.let { status ->
        if (!isMeasuring && measuredTime != null) "$status · $measuredTime" else status
    }
    val pingActionLabel = stringResource(R.string.dashboard_ping_profile_cd, profileName)

    val clickableModifier = if (onPing != null) {
        Modifier
            .defaultMinSize(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
            .clip(RoundedCornerShape(LatencyTapCornerRadius))
            .clickable(
                enabled = !isMeasuring,
                onClickLabel = pingActionLabel,
                role = Role.Button,
                onClick = onPing,
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(clickableModifier)
            .padding(horizontal = LatencyTapHorizontalPadding, vertical = LatencyTapVerticalPadding),
        contentAlignment = contentAlignment,
    ) {
        AnimatedContent(
            targetState = isMeasuring,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            contentAlignment = contentAlignment,
            modifier = if (description != null) {
                Modifier.clearAndSetSemantics { contentDescription = description }
            } else {
                Modifier
            },
            label = "latency-text-content",
        ) { measuring ->
            if (measuring) {
                CircularProgressIndicator(
                    modifier = Modifier.size(LatencySpinnerSize),
                    strokeWidth = 1.75.dp,
                    color = colorScheme.primary,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LatencyDotGap),
                ) {
                    if (dotColor != null) {
                        Box(
                            modifier = Modifier
                                .size(LatencyDotSize)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                    Text(
                        text = label.orEmpty(),
                        style = if (isIdle) {
                            MaterialTheme.typography.labelMedium
                        } else {
                            MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            )
                        },
                        color = if (isIdle) colorScheme.primary else textColor,
                    )
                }
            }
        }
    }
}

private fun latencyGradientColor(
    ms: Long,
    good: Color,
    moderate: Color,
    poor: Color,
): Color = when {
    ms <= LatencyGoodMaxMs -> good
    ms <= LatencyModerateMaxMs -> lerp(
        good,
        moderate,
        (ms - LatencyGoodMaxMs).toFloat() / (LatencyModerateMaxMs - LatencyGoodMaxMs),
    )

    ms < LatencyPoorMinMs -> lerp(
        moderate,
        poor,
        (ms - LatencyModerateMaxMs).toFloat() / (LatencyPoorMinMs - LatencyModerateMaxMs),
    )

    else -> poor
}

private const val LatencyGoodMaxMs = 120L
private const val LatencyModerateMaxMs = 300L
private const val LatencyPoorMinMs = 600L
private val PingAllIconSize = 15.dp
private const val PingSpinDurationMs = 1000
private val SegmentedItemGap = 2.dp
private val ProfilesCardOuterRadius = 20.dp
private val ProfilesCardInnerRadius = 4.dp
private val SectionHeaderMinHeight = 40.dp
private val ActiveCheckIconSize = 18.dp
private const val ActiveSubtitleAlpha = 0.86f
private const val PendingSwitchContainerAlpha = 0.28f
private const val ProfileRowStackLatencyFontScale = 1.3f
private val ProfileRowStackLatencyMinWidth = 300.dp
private val MinTouchTargetSize = 48.dp
private val LatencyTapCornerRadius = 8.dp
private val LatencyTapHorizontalPadding = 8.dp
private val LatencyTapVerticalPadding = 4.dp
private val LatencySpinnerSize = 14.dp
private val LatencyDotSize = 7.dp
private val LatencyDotGap = 6.dp
