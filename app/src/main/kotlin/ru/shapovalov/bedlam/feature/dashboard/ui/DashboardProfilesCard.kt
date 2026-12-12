package ru.shapovalov.bedlam.feature.dashboard.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing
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
    onImport: (() -> Unit)? = null,
    isImporting: Boolean = false,
    latencyMeasuredAt: Map<String, Long> = emptyMap(),
) {
    if (profiles.isEmpty()) {
        if (onImport != null) {
            item(key = "profiles-card-empty", contentType = "profiles-empty") {
                EmptyProfilesBlueprintCard(
                    onImport = onImport,
                    isImporting = isImporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding),
                )
            }
        }
        return
    }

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
            latency = latencies[profile.id] ?: LatencyResult.Idle,
            measuredAtMillis = latencyMeasuredAt[profile.id],
            onClick = { onSelect(profile.id) },
            onOpenConfig = { onOpenConfig(profile.id) },
            onPing = onPingProfile?.let { ping -> { ping(profile.id) } },
            modifier = Modifier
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
    onImport: (() -> Unit)? = null,
    isImporting: Boolean = false,
    latencyMeasuredAt: Map<String, Long> = emptyMap(),
) {
    if (profiles.isEmpty()) {
        if (onImport != null) {
            EmptyProfilesBlueprintCard(
                onImport = onImport,
                isImporting = isImporting,
                modifier = modifier,
            )
        }
        return
    }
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

@Composable
private fun ProfilesSectionHeader(
    profileCount: Int,
    isMeasuring: Boolean,
    onPingAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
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
        when {
            isMeasuring -> R.string.dashboard_latency_measuring
            profileCount == 1 -> R.string.dashboard_ping_single
            else -> R.string.dashboard_ping_all
        }
    )
    val actionColor = if (isMeasuring) colorScheme.primary else colorScheme.onSurfaceVariant

    Row(
        modifier = modifier.padding(start = spacing.xSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.dashboard_profiles_section_count, profileCount),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = onPingAll,
            enabled = !isMeasuring,
            contentPadding = PaddingValues(horizontal = spacing.small, vertical = spacing.xSmall),
            colors = ButtonDefaults.textButtonColors(
                contentColor = actionColor,
                disabledContentColor = actionColor,
            ),
            modifier = Modifier.semantics { contentDescription = pingAllCd },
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
            )
        }
    }
}

@Composable
private fun ProfileSegmentedItem(
    profile: Profile,
    isFirst: Boolean,
    isLast: Boolean,
    isActive: Boolean,
    latency: LatencyResult,
    measuredAtMillis: Long?,
    onClick: () -> Unit,
    onOpenConfig: () -> Unit,
    onPing: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme

    val containerColor by animateColorAsState(
        targetValue = if (isActive) colorScheme.secondaryContainer else colorScheme.surfaceContainerLow,
        label = "profile-container-color",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isActive) colorScheme.onSecondaryContainer else colorScheme.onSurface,
        label = "profile-title-color",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (isActive) {
            colorScheme.onSecondaryContainer.copy(alpha = ActiveSubtitleAlpha)
        } else {
            colorScheme.onSurfaceVariant
        },
        label = "profile-subtitle-color",
    )

    val topRadius = if (isFirst) ProfilesCardOuterRadius else ProfilesCardInnerRadius
    val bottomRadius = if (isLast) ProfilesCardOuterRadius else ProfilesCardInnerRadius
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
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isActive, role = Role.RadioButton, onClick = onClick)
                .padding(
                    start = spacing.large,
                    end = spacing.xSmall,
                    top = spacing.medium,
                    bottom = spacing.medium,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall / 2),
            ) {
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
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    Text(
                        text = profile.config.server.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (onPing != null || latency !is LatencyResult.Idle) {
                        LatencyText(
                            profileName = profile.name,
                            latency = latency,
                            measuredAtMillis = measuredAtMillis,
                            onPing = onPing,
                        )
                    }
                }
            }
            IconButton(onClick = onOpenConfig) {
                Icon(
                    painterResource(R.drawable.ic_keyboard_arrow_right),
                    contentDescription = stringResource(R.string.profile_config_open_cd),
                    tint = subtitleColor,
                )
            }
        }
    }
}

@Composable
private fun LatencyText(
    profileName: String,
    latency: LatencyResult,
    measuredAtMillis: Long?,
    onPing: (() -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors
    val context = LocalContext.current
    val isMeasuring = latency is LatencyResult.Measuring
    val isIdle = latency is LatencyResult.Idle
    val contentColor = when (latency) {
        is LatencyResult.Success -> latencyGradientColor(
            ms = latency.ms,
            good = extendedColors.statusGood,
            moderate = extendedColors.statusWarning,
            poor = colorScheme.error,
        )

        LatencyResult.Measuring -> colorScheme.primary
        LatencyResult.Unreachable,
        LatencyResult.TimedOut,
        LatencyResult.NoNetwork,
        LatencyResult.ConnectionFailed -> colorScheme.error

        LatencyResult.Idle -> colorScheme.primary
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
        "$baseLabel · $measuredTime"
    } else {
        baseLabel
    }
    val description = when (latency) {
        LatencyResult.Measuring -> stringResource(R.string.dashboard_latency_measuring_cd)
        LatencyResult.Unreachable -> stringResource(R.string.dashboard_latency_unreachable_cd)
        LatencyResult.ConnectionFailed -> stringResource(R.string.dashboard_latency_connection_failed_cd)
        else -> null
    }
    val pingActionLabel = stringResource(R.string.dashboard_ping_profile_cd, profileName)

    val clickableModifier = if (onPing != null) {
        Modifier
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
        modifier = clickableModifier
            .padding(horizontal = LatencyTapHorizontalPadding, vertical = LatencyTapVerticalPadding)
            .then(
                if (description != null) {
                    Modifier.semantics { contentDescription = description }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.CenterEnd,
    ) {
        AnimatedContent(
            targetState = isMeasuring,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            contentAlignment = Alignment.CenterEnd,
            label = "latency-text-content",
        ) { measuring ->
            if (measuring) {
                CircularProgressIndicator(
                    modifier = Modifier.size(LatencySpinnerSize),
                    strokeWidth = 1.75.dp,
                    color = contentColor,
                )
            } else {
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
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EmptyProfilesBlueprintCard(
    onImport: () -> Unit,
    isImporting: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val borderColor = colorScheme.outlineVariant

    Surface(
        modifier = modifier.drawWithContent {
            drawContent()
            val strokePx = BlueprintCardBorderWidth.toPx()
            val halfStroke = strokePx / 2f
            val cornerPx = (ProfilesCardOuterRadius.toPx() - halfStroke).coerceAtLeast(0f)
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(halfStroke, halfStroke),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(BlueprintCardDashLength.toPx(), BlueprintCardDashGap.toPx()),
                        0f,
                    ),
                ),
            )
        },
        shape = ProfilesCardBlueprintShape,
        color = colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(top = spacing.small)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.large, end = spacing.small),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dashboard_profiles_section),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = colorScheme.onSurfaceVariant.copy(alpha = BlueprintHeaderAlpha),
                )
                IconButton(
                    onClick = {},
                    enabled = false,
                    colors = IconButtonDefaults.iconButtonColors(
                        disabledContentColor = colorScheme.onSurfaceVariant.copy(alpha = BlueprintDisabledIconAlpha),
                    ),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_refresh),
                        contentDescription = null,
                        modifier = Modifier.size(SmallIconSize),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = !isImporting,
                        role = Role.Button,
                        onClick = onImport,
                    )
                    .padding(start = spacing.large, end = spacing.xSmall, top = spacing.small, bottom = spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(ImportBadgeSize)
                        .clip(CircleShape)
                        .background(colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(ImportSpinnerSize),
                            strokeWidth = 2.dp,
                            color = colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            tint = colorScheme.onPrimary,
                            modifier = Modifier.size(ImportBadgeIconSize),
                        )
                    }
                }
                Spacer(Modifier.width(spacing.medium))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dashboard_empty_import_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dashboard_empty_import_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier.size(TrailingIconBoxSize),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_keyboard_arrow_right),
                        contentDescription = null,
                        tint = colorScheme.primary,
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = spacing.large),
                color = colorScheme.outlineVariant.copy(alpha = BlueprintDividerAlpha),
            )
            GhostProfileRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = spacing.large,
                        end = spacing.large,
                        top = spacing.medium,
                        bottom = spacing.large,
                    ),
            )
        }
    }
}

@Composable
private fun GhostProfileRow(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val barColor = colorScheme.surfaceContainerHighest.copy(alpha = BlueprintGhostAlpha)
    Column(
        modifier = modifier.clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(spacing.small),
    ) {
        Box(
            modifier = Modifier
                .width(GhostTitleWidth)
                .height(GhostTitleHeight)
                .clip(CircleShape)
                .background(barColor),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(GhostSubtitleWidth)
                    .height(GhostSubtitleHeight)
                    .clip(CircleShape)
                    .background(barColor.copy(alpha = barColor.alpha * 0.75f)),
            )
            Box(
                modifier = Modifier
                    .width(GhostLatencyWidth)
                    .height(GhostSubtitleHeight)
                    .clip(CircleShape)
                    .background(barColor.copy(alpha = barColor.alpha * 0.6f)),
            )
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
private val SmallIconSize = 20.dp
private val PingAllIconSize = 15.dp
private const val PingSpinDurationMs = 1000
private val SegmentedItemGap = 2.dp
private val ProfilesCardOuterRadius = 20.dp
private val ProfilesCardInnerRadius = 4.dp
private val ProfilesCardBlueprintShape = RoundedCornerShape(ProfilesCardOuterRadius)
private const val ActiveSubtitleAlpha = 0.78f
private val LatencyTapCornerRadius = 6.dp
private val LatencyTapHorizontalPadding = 4.dp
private val LatencyTapVerticalPadding = 2.dp
private val LatencySpinnerSize = 12.dp
private val ImportBadgeSize = 32.dp
private val ImportBadgeIconSize = 18.dp
private val ImportSpinnerSize = 16.dp
private val TrailingIconBoxSize = 48.dp
private val BlueprintCardBorderWidth = 1.dp
private val BlueprintCardDashLength = 6.dp
private val BlueprintCardDashGap = 5.dp
private const val BlueprintHeaderAlpha = 0.6f
private const val BlueprintDisabledIconAlpha = 0.3f
private const val BlueprintDividerAlpha = 0.45f
private const val BlueprintGhostAlpha = 0.55f
private val GhostTitleWidth = 112.dp
private val GhostTitleHeight = 10.dp
private val GhostSubtitleWidth = 160.dp
private val GhostSubtitleHeight = 8.dp
private val GhostLatencyWidth = 36.dp
