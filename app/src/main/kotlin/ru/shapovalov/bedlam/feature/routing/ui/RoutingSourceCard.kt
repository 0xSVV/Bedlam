package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.util.RelativeAge
import ru.shapovalov.bedlam.core.util.relativeAge
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableSourceCard(
    modifier: Modifier = Modifier,
    resolved: ResolvedSource,
    isRefreshing: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
) {
    val latestResolved by rememberUpdatedState(resolved)
    val latestOnToggle by rememberUpdatedState(onToggle)
    val latestOnDelete by rememberUpdatedState(onDelete)

    var armed by remember { mutableStateOf(true) }
    var latchedSwipeEnabled by remember { mutableStateOf(resolved.source.enabled) }

    @Suppress("DEPRECATION")
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    if (armed) {
                        armed = false
                        latestOnDelete(latestResolved.source.id)
                    }
                    // The repository removes the row; a dismissed swipe state would survive Undo.
                    false
                }

                SwipeToDismissBoxValue.StartToEnd -> {
                    if (armed) {
                        armed = false
                        latestOnToggle(latestResolved.source.id, !latestResolved.source.enabled)
                    }
                    false
                }

                SwipeToDismissBoxValue.Settled -> false
            }
        },
        positionalThreshold = { totalDistance -> totalDistance * 0.45f },
    )

    LaunchedEffect(state) {
        snapshotFlow { runCatching { state.requireOffset() }.getOrNull() ?: 0f }
            .collect { offset ->
                if (offset == 0f) {
                    armed = true
                    latchedSwipeEnabled = latestResolved.source.enabled
                }
            }
    }
    LaunchedEffect(resolved.source.enabled) {
        if (armed) latchedSwipeEnabled = resolved.source.enabled
    }

    var expanded by rememberSaveable(resolved.source.id) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SourceCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        SwipeToDismissBox(
            state = state,
            backgroundContent = {
                SwipeBackground(
                    state.dismissDirection,
                    latchedSwipeEnabled,
                )
            },
            gesturesEnabled = !expanded,
            content = {
                SourceRowContent(
                    resolved = resolved,
                    isRefreshing = isRefreshing,
                    expanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    onToggleEnabled = {
                        latestOnToggle(latestResolved.source.id, !latestResolved.source.enabled)
                    },
                    onDelete = { latestOnDelete(latestResolved.source.id) },
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue, currentlyEnabled: Boolean) {
    val spacing = MaterialTheme.spacing
    val spec: SwipeBgSpec = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> SwipeBgSpec(
            bg = MaterialTheme.colorScheme.tertiaryContainer,
            fg = MaterialTheme.colorScheme.onTertiaryContainer,
            iconRes = if (currentlyEnabled) R.drawable.ic_close else R.drawable.ic_check,
            label = stringResource(
                if (currentlyEnabled) R.string.routing_swipe_disable else R.string.routing_swipe_enable
            ),
            align = Alignment.CenterStart,
        )

        SwipeToDismissBoxValue.EndToStart -> SwipeBgSpec(
            bg = MaterialTheme.colorScheme.errorContainer,
            fg = MaterialTheme.colorScheme.onErrorContainer,
            iconRes = R.drawable.ic_delete,
            label = stringResource(R.string.routing_sources_delete_cd),
            align = Alignment.CenterEnd,
        )

        SwipeToDismissBoxValue.Settled -> return
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(spec.bg)
            .padding(horizontal = spacing.large),
        contentAlignment = spec.align,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(spec.iconRes), contentDescription = null, tint = spec.fg)
            Spacer(Modifier.width(spacing.small))
            Text(spec.label, style = MaterialTheme.typography.labelLarge, color = spec.fg)
        }
    }
}

private data class SwipeBgSpec(
    val bg: Color,
    val fg: Color,
    val iconRes: Int,
    val label: String,
    val align: Alignment,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SourceRowContent(
    resolved: ResolvedSource,
    isRefreshing: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    var actionsExpanded by remember { mutableStateOf(false) }
    val dimmed = !resolved.source.enabled
    val canExpand = resolved.source !is DirectRouteSource.Domain || resolved.lastError != null
    val effectiveExpanded = expanded && canExpand
    val toggleActionLabel = stringResource(
        if (dimmed) R.string.routing_swipe_enable else R.string.routing_swipe_disable
    )
    val deleteActionLabel = stringResource(R.string.routing_sources_delete_cd)
    val disabledStateText = stringResource(R.string.routing_source_state_disabled)
    val expandStateText = stringResource(
        if (effectiveExpanded) R.string.routing_state_expanded else R.string.routing_state_collapsed
    )
    val rowStateDescription = when {
        dimmed && canExpand -> "$disabledStateText, $expandStateText"
        dimmed -> disabledStateText
        canExpand -> expandStateText
        else -> null
    }
    val baseColor = MaterialTheme.colorScheme.surfaceContainerLow
    val chevronRotation = animateFloatAsState(
        targetValue = if (effectiveExpanded) 180f else 0f,
        animationSpec = tween(220),
        label = "chevron-rotation",
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (resolved.source.enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        },
        label = "source-indicator-color",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(baseColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (canExpand) {
                        Modifier.clickable(role = Role.Button, onClick = onToggleExpanded)
                    } else {
                        Modifier
                    }
                )
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(toggleActionLabel) {
                            onToggleEnabled()
                            true
                        },
                        CustomAccessibilityAction(deleteActionLabel) {
                            onDelete()
                            true
                        },
                    )
                    if (rowStateDescription != null) stateDescription = rowStateDescription
                }
                .padding(
                    start = spacing.large,
                    end = if (canExpand) spacing.medium else spacing.xSmall,
                    top = spacing.medium,
                    bottom = spacing.medium,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(SourceIndicatorSize)
                    .clip(CircleShape)
                    .background(indicatorColor),
            )
            Spacer(Modifier.width(spacing.medium))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = resolved.source.label(),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                    color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (resolved.source.comment.isNotBlank()) {
                    Text(
                        text = resolved.source.comment,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    KindChip(resolved.source)
                    Text(
                        text = resolutionSummary(resolved, isRefreshing),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (resolved.lastError != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Box {
                IconButton(onClick = { actionsExpanded = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.routing_source_actions))
                }
                DropdownMenu(expanded = actionsExpanded, onDismissRequest = { actionsExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(toggleActionLabel) },
                        onClick = {
                            actionsExpanded = false
                            onToggleEnabled()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(deleteActionLabel) },
                        onClick = {
                            actionsExpanded = false
                            onDelete()
                        },
                    )
                }
            }
            if (canExpand) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = stringResource(
                        if (effectiveExpanded) R.string.routing_source_details_collapse_cd
                        else R.string.routing_source_details_expand_cd
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation.value },
                )
            }
        }
        AnimatedVisibility(
            visible = effectiveExpanded,
            enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
            exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(180)),
        ) {
            SourceDetails(resolved)
        }
    }
}

@Composable
private fun SourceDetails(resolved: ResolvedSource) {
    val spacing = MaterialTheme.spacing
    val networks = remember(resolved.cidrs) { summarizeNetworks(resolved.cidrs) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.large,
                end = spacing.large,
                bottom = spacing.medium,
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.small),
    ) {
        resolved.lastError?.let {
            DetailRow(
                label = stringResource(R.string.routing_source_details_error_label),
                value = it,
                valueColor = MaterialTheme.colorScheme.error,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.routing_source_details_networks_header),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (resolved.cidrs.isNotEmpty()) {
                val v4 = networks.ipv4Count
                val v6 = networks.ipv6Count
                Text(
                    text = stringResource(
                        R.string.routing_source_details_networks_breakdown,
                        v4,
                        v6
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (resolved.source is DirectRouteSource.Domain) {
            Text(
                text = stringResource(R.string.routing_source_domain_policy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (resolved.cidrs.isEmpty()) {
            Text(
                text = stringResource(R.string.routing_source_details_no_networks),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xSmall)) {
                val networksLabel = stringResource(R.string.routing_source_details_networks_header)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)
                        .semantics { contentDescription = networksLabel },
                    verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                ) {
                    items(networks.visibleCidrs, contentType = { "cidr" }) { cidr ->
                        Text(
                            text = cidr,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                val overflow = networks.overflowCount
                if (overflow > 0) {
                    Text(
                        text = if (overflow == 1) {
                            stringResource(R.string.routing_source_details_more_networks_one)
                        } else {
                            stringResource(R.string.routing_source_details_more_networks, overflow)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(DetailLabelWidth),
        )
        Text(
            text = value,
            style = if (monospace) MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            else MaterialTheme.typography.bodyMedium,
            color = valueColor,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun KindChip(source: DirectRouteSource) {
    val (labelRes, color) = when (source) {
        is DirectRouteSource.Cidr -> R.string.routing_source_kind_cidr to MaterialTheme.colorScheme.primary
        is DirectRouteSource.Asn -> R.string.routing_source_kind_asn to MaterialTheme.colorScheme.tertiary
        is DirectRouteSource.Domain -> R.string.routing_source_kind_domain to MaterialTheme.colorScheme.secondary
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = KindChipHPad, vertical = KindChipVPad),
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = color,
        )
    }
}

@Composable
private fun resolutionSummary(resolved: ResolvedSource, isRefreshing: Boolean): String {
    if (resolved.source is DirectRouteSource.Domain) {
        return stringResource(R.string.routing_source_domain_policy)
    }
    val count = resolved.cidrs.size
    if (isRefreshing && resolved.source !is DirectRouteSource.Cidr) {
        return stringResource(R.string.routing_source_resolving)
    }
    resolved.lastError?.let { return stringResource(R.string.routing_source_error, it) }
    if (count == 0 && resolved.source !is DirectRouteSource.Cidr) {
        return stringResource(R.string.routing_source_pending)
    }
    val updated = resolved.lastResolvedMillis?.let { formatRelative(it) }
    return if (updated != null) {
        pluralStringResource(R.plurals.routing_source_count_with_time, count, count, updated)
    } else {
        pluralStringResource(R.plurals.routing_source_count, count, count)
    }
}

@Composable
private fun formatRelative(millis: Long): String =
    when (val age = relativeAge(System.currentTimeMillis() - millis)) {
        RelativeAge.JustNow -> stringResource(R.string.routing_source_updated_just_now)
        is RelativeAge.Minutes ->
            pluralStringResource(R.plurals.routing_source_updated_minutes, age.value, age.value)
        is RelativeAge.Hours ->
            pluralStringResource(R.plurals.routing_source_updated_hours, age.value, age.value)
        is RelativeAge.Days ->
            pluralStringResource(R.plurals.routing_source_updated_days, age.value, age.value)
    }

private val SourceCardShape = RoundedCornerShape(20.dp)
private val DetailLabelWidth = 96.dp
private val SourceIndicatorSize = 10.dp
private val KindChipHPad = 8.dp
private val KindChipVPad = 2.dp
