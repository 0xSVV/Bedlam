package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.latency.LatencyResult
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.ui.theme.spacing

/**
 * Emits the Profiles card header and profile rows lazily into a [LazyListScope]
 * so large profile lists only compose visible rows while preserving the single-card look.
 */
internal fun LazyListScope.profilesCardItems(
    profiles: List<Profile>,
    activeProfileId: String?,
    latencies: Map<String, LatencyResult>,
    onSelect: (String) -> Unit,
    onOpenConfig: (String) -> Unit,
    onPingAll: () -> Unit,
    horizontalPadding: Dp = 0.dp,
) {
    if (profiles.isEmpty()) return

    item(key = "profiles-card-header", contentType = "profiles-header") {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            shape = ProfilesCardTopShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = ProfilesCardElevation,
            shadowElevation = ProfilesCardElevation,
        ) {
            ProfilesCardHeader(onPingAll = onPingAll)
        }
    }

    itemsIndexed(
        items = profiles,
        key = { _, profile -> profile.id },
        contentType = { _, _ -> "profile-row" },
    ) { index, profile ->
        val isLast = index == profiles.lastIndex
        val spacing = MaterialTheme.spacing
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            shape = if (isLast) ProfilesCardBottomShape else RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = ProfilesCardElevation,
            shadowElevation = ProfilesCardElevation,
        ) {
            Column(
                modifier = if (isLast) Modifier.padding(bottom = spacing.small) else Modifier,
            ) {
                ProfileRow(
                    profile = profile,
                    isActive = profile.id == activeProfileId,
                    latency = latencies[profile.id] ?: LatencyResult.Idle,
                    onClick = { onSelect(profile.id) },
                    onOpenConfig = { onOpenConfig(profile.id) },
                )
                if (!isLast) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = spacing.large),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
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
) {
    if (profiles.isEmpty()) return
    val spacing = MaterialTheme.spacing

    ElevatedCard(modifier = modifier) {
        Column(modifier = Modifier.padding(vertical = spacing.small)) {
            ProfilesCardHeader(onPingAll = onPingAll, includeTopPadding = false)
            Column(modifier = Modifier.selectableGroup()) {
                profiles.forEachIndexed { index, profile ->
                    ProfileRow(
                        profile = profile,
                        isActive = profile.id == activeProfileId,
                        latency = latencies[profile.id] ?: LatencyResult.Idle,
                        onClick = { onSelect(profile.id) },
                        onOpenConfig = { onOpenConfig(profile.id) },
                    )
                    if (index < profiles.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = spacing.large),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilesCardHeader(
    onPingAll: () -> Unit,
    includeTopPadding: Boolean = true,
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (includeTopPadding) spacing.small else 0.dp),
    ) {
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onPingAll) {
                Icon(
                    painterResource(R.drawable.ic_refresh),
                    contentDescription = stringResource(R.string.dashboard_ping_all_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(SmallIconSize),
                )
            }
        }
        Text(
            text = stringResource(R.string.dashboard_latency_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = spacing.large),
        )
    }
}

@Composable
private fun ProfileRow(
    profile: Profile,
    isActive: Boolean,
    latency: LatencyResult,
    onClick: () -> Unit,
    onOpenConfig: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val indicatorScale = animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        label = "profile-selection-indicator",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isActive, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(ProfileDotSize)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(ProfileDotSize)
                    .graphicsLayer {
                        val scale = indicatorScale.value
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Spacer(Modifier.width(spacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    textAlign = TextAlign.Center,
                    text = profile.name,
                    style = if (isActive) {
                        MaterialTheme.typography.titleMediumEmphasized
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Text(
                text = profile.config.server.address,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LatencyLabel(latency = latency)
        }
        IconButton(onClick = onOpenConfig) {
            Icon(
                painterResource(R.drawable.ic_keyboard_arrow_right),
                contentDescription = stringResource(R.string.profile_config_open_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LatencyLabel(latency: LatencyResult) {
    val (text, description) = when (latency) {
        LatencyResult.Idle -> stringResource(R.string.dashboard_latency_idle) to null
        LatencyResult.TimedOut -> stringResource(R.string.dashboard_latency_timeout) to null
        LatencyResult.NoNetwork -> stringResource(R.string.dashboard_latency_no_network) to null
        LatencyResult.ConnectionFailed -> stringResource(R.string.dashboard_latency_connection_failed) to null
        LatencyResult.Measuring -> stringResource(R.string.dashboard_latency_measuring) to
            stringResource(R.string.dashboard_latency_measuring_cd)
        is LatencyResult.Success -> stringResource(R.string.dashboard_latency_ms, latency.ms) to null
        LatencyResult.Unreachable -> stringResource(R.string.dashboard_latency_unreachable) to
            stringResource(R.string.dashboard_latency_unreachable_cd)
    }
    val color = when (latency) {
        is LatencyResult.Success -> when {
            latency.ms < 100 -> MaterialTheme.colorScheme.primary
            latency.ms < 300 -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }

        LatencyResult.Unreachable -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        color = color,
        modifier = if (description != null) {
            Modifier.semantics { contentDescription = description }
        } else {
            Modifier
        },
    )
}

private val SmallIconSize = 20.dp
private val ProfileDotSize = 10.dp
private val ProfilesCardElevation = 1.dp
private val ProfilesCardTopShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
private val ProfilesCardBottomShape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
