package ru.shapovalov.bedlam.feature.session.ui

import android.graphics.Matrix
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.bedlam.core.vpn.BedlamLookupPolicy
import ru.shapovalov.bedlam.core.vpn.StopActor
import ru.shapovalov.bedlam.core.vpn.resolveBedlamLookupPolicy
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.ui.shimmer.ShimmerEffect
import ru.shapovalov.bedlam.ui.shimmer.defaultShimmerTheme
import ru.shapovalov.bedlam.ui.shimmer.rememberShimmerEffect
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState

internal sealed interface CardState {
    data object Loading : CardState
    data class InFlux(val connectionState: ConnectionState) : CardState
    data class Error(val message: String) : CardState
    data class Success(val info: SessionInfo) : CardState
}

private val SessionCardShape = RoundedCornerShape(20.dp)
private val SessionCardTopShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

@Composable
private fun SessionSurface(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SessionCardShape,
        color = color,
        content = content,
    )
}

@Composable
internal fun MaskedSessionCard() {
    SessionSurface {
        Text(
            text = stringResource(R.string.session_details_hidden),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(MaterialTheme.spacing.large),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionDetailsCard(
    connectionState: ConnectionState,
    activeProfileName: String?,
    hideErrorDetails: Boolean,
    appFilterMode: AppFilterMode,
    appFilterSelectedCount: Int,
    appliedPolicy: AppliedAppPolicy?,
    lockdownEnabled: Boolean,
    lastStopActor: StopActor?,
    lastCheckedText: String?,
    onOpenAppSelection: () -> Unit,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme

    val lookupPolicy = resolveBedlamLookupPolicy(
        appliedPolicy = appliedPolicy,
        configuredMode = appFilterMode,
        configuredSelectedCount = appFilterSelectedCount,
    )
    val isBedlamOnlyFallback = connectionState is ConnectionState.Connected &&
        lookupPolicy == BedlamLookupPolicy.IncludedBedlamOnlyFallback
    val isTunnelError = connectionState is ConnectionState.Error
    val autoExpand = isBedlamOnlyFallback || isTunnelError
    var expanded by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(autoExpand) {
        if (autoExpand) expanded = true
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "session-details-chevron",
    )

    val vpnPhaseText = when (connectionState) {
        is ConnectionState.Connected -> stringResource(R.string.dashboard_state_connected)
        ConnectionState.Connecting -> stringResource(R.string.dashboard_state_connecting)
        is ConnectionState.Reconnecting ->
            stringResource(R.string.vpn_phase_reconnecting_attempt, connectionState.attempt)
        is ConnectionState.Error -> stringResource(R.string.vpn_phase_failed)
        is ConnectionState.Disconnected -> stringResource(R.string.session_vpn_off)
    }

    val appsUsingVpnText = when (val applied = appliedPolicy) {
        AppliedAppPolicy.All -> stringResource(R.string.session_apps_all)
        is AppliedAppPolicy.Allowlist -> when {
            applied.bedlamOnlyFallback -> stringResource(R.string.session_apps_bedlam_only)
            else -> pluralStringResource(
                R.plurals.session_apps_selected_count,
                applied.appliedCount,
                applied.appliedCount,
            )
        }
        is AppliedAppPolicy.Blocklist -> if (applied.appliedCount == 0) {
            stringResource(R.string.session_apps_all)
        } else {
            pluralStringResource(
                R.plurals.session_apps_excluding_count,
                applied.appliedCount,
                applied.appliedCount,
            )
        }
        null -> when (appFilterMode) {
            AppFilterMode.All -> stringResource(R.string.session_apps_all)
            AppFilterMode.Allowlist -> if (appFilterSelectedCount == 0) {
                stringResource(R.string.session_apps_bedlam_only)
            } else {
                pluralStringResource(
                    R.plurals.session_apps_selected_count,
                    appFilterSelectedCount,
                    appFilterSelectedCount,
                )
            }
            AppFilterMode.Blocklist -> if (appFilterSelectedCount == 0) {
                stringResource(R.string.session_apps_all)
            } else {
                pluralStringResource(
                    R.plurals.session_apps_excluding_count,
                    appFilterSelectedCount,
                    appFilterSelectedCount,
                )
            }
        }
    }

    val lookupPathText = when (connectionState) {
        is ConnectionState.Connected -> when (lookupPolicy) {
            BedlamLookupPolicy.IncludedAllApps -> stringResource(R.string.session_lookup_in_vpn_all)
            BedlamLookupPolicy.IncludedBlocklist -> stringResource(R.string.session_lookup_in_vpn_blocklist)
            BedlamLookupPolicy.IncludedBedlamOnlyFallback -> stringResource(R.string.session_lookup_in_vpn_bedlam_only)
            BedlamLookupPolicy.ExcludedByAllowlist -> stringResource(R.string.session_lookup_outside_allowlist)
        }
        ConnectionState.Connecting, is ConnectionState.Reconnecting ->
            stringResource(R.string.session_lookup_unconfirmed)
        is ConnectionState.Error -> stringResource(R.string.session_lookup_tunnel_failed)
        is ConnectionState.Disconnected -> stringResource(R.string.session_lookup_direct_vpn_off)
    }

    val compactHeadline = when (connectionState) {
        is ConnectionState.Connected -> when (lookupPolicy) {
            BedlamLookupPolicy.IncludedAllApps -> vpnPhaseText
            BedlamLookupPolicy.IncludedBedlamOnlyFallback ->
                stringResource(R.string.session_compact_pair, vpnPhaseText, appsUsingVpnText)
            BedlamLookupPolicy.ExcludedByAllowlist,
            BedlamLookupPolicy.IncludedBlocklist ->
                stringResource(R.string.session_compact_pair, vpnPhaseText, appsUsingVpnText)
        }
        else -> vpnPhaseText
    }

    val displayedProfile = activeProfileName?.takeIf { it.isNotBlank() }

    SessionSurface(modifier = modifier) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(if (expanded) SessionCardTopShape else SessionCardShape)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = spacing.large, vertical = spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = compactHeadline,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = colorScheme.onSurface,
                    )
                    if (lastCheckedText != null) {
                        Text(
                            text = stringResource(R.string.session_last_checked_inline, lastCheckedText),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = stringResource(
                        if (expanded) {
                            R.string.session_details_collapse_cd
                        } else {
                            R.string.session_details_expand_cd
                        },
                    ),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(bottom = spacing.small)) {
                    DividerRow()
                    val vpnRowValue = if (displayedProfile != null) {
                        stringResource(R.string.session_compact_pair, vpnPhaseText, displayedProfile)
                    } else {
                        vpnPhaseText
                    }
                    InfoRow(
                        label = stringResource(R.string.session_field_vpn_state),
                        value = vpnRowValue,
                    )

                    if (connectionState is ConnectionState.Disconnected && lastStopActor != null) {
                        val stopReason = when (lastStopActor) {
                            StopActor.User -> stringResource(R.string.vpn_stop_actor_user)
                            StopActor.Revoked -> stringResource(R.string.vpn_stop_actor_revoked)
                            StopActor.Error -> stringResource(R.string.vpn_stop_actor_error)
                            StopActor.System -> stringResource(R.string.vpn_stop_actor_system)
                        }
                        DividerRow()
                        InfoRow(
                            label = stringResource(R.string.session_field_last_stop),
                            value = stopReason,
                        )
                    }

                    DividerRow()
                    val appsValueWithLockdown = if (lockdownEnabled) {
                        stringResource(
                            R.string.session_compact_pair,
                            appsUsingVpnText,
                            stringResource(R.string.settings_reliability_status_lockdown),
                        )
                    } else {
                        appsUsingVpnText
                    }
                    InfoRow(
                        label = stringResource(R.string.session_field_apps_using_vpn),
                        value = appsValueWithLockdown,
                    )
                    if (isBedlamOnlyFallback) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.large, vertical = spacing.xSmall),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.session_bedlam_only_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onOpenAppSelection) {
                                Text(stringResource(R.string.session_action_choose_apps))
                            }
                        }
                    }

                    DividerRow()
                    InfoRow(
                        label = stringResource(R.string.session_field_this_lookup),
                        value = lookupPathText,
                    )

                    if (connectionState is ConnectionState.Error) {
                        DividerRow()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.large, vertical = spacing.small),
                            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                        ) {
                            Text(
                                text = connectionState.message.takeUnless { hideErrorDetails || it.isBlank() }
                                    ?: stringResource(R.string.vpn_phase_failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.error,
                            )
                            OutlinedButton(onClick = onOpenLogs) {
                                Text(stringResource(R.string.session_action_view_logs))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RouteInFluxCard(connectionState: ConnectionState) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val title = when (connectionState) {
        ConnectionState.Connecting -> stringResource(R.string.session_influx_connecting_title)
        is ConnectionState.Reconnecting ->
            stringResource(R.string.vpn_phase_reconnecting_attempt, connectionState.attempt)
        else -> stringResource(R.string.session_influx_connecting_title)
    }
    val body = when (connectionState) {
        ConnectionState.Connecting -> stringResource(R.string.session_influx_connecting_body)
        is ConnectionState.Reconnecting -> stringResource(R.string.session_influx_reconnecting_body)
        else -> stringResource(R.string.session_influx_connecting_body)
    }
    SessionSurface {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.large),
            horizontalArrangement = Arrangement.spacedBy(spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingIndicator(modifier = Modifier.size(32.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// region Skeleton

private val SkeletonRowLabelWidths = listOf(36.dp, 64.dp, 84.dp)
private val SkeletonRowValueWidths = listOf(168.dp, 152.dp, 112.dp)
private val SkeletonRowHeight = 16.dp

@Composable
internal fun SkeletonInfoCard() {
    val spacing = MaterialTheme.spacing
    val effect = rememberShimmerEffect(defaultShimmerTheme)
    val shimmerWidthPx = with(LocalDensity.current) { defaultShimmerTheme.shimmerWidth.toPx() }
    val base = MaterialTheme.colorScheme.onSurface
    val shimmerColors = remember(base) {
        listOf(
            base.copy(alpha = SkeletonDimAlpha),
            base.copy(alpha = SkeletonBrightAlpha),
            base.copy(alpha = SkeletonDimAlpha),
        )
    }
    val cardState = remember(shimmerWidthPx, shimmerColors) {
        SkeletonShimmerState(shimmerWidthPx, shimmerColors)
    }

    val loadingCd = stringResource(R.string.session_loading_cd)
    SessionSurface(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = loadingCd }
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                cardState.cardLeft = pos.x
                cardState.cardTop = pos.y
                cardState.cardWidth = coords.size.width.toFloat()
            },
    ) {
        Column(
            modifier = Modifier.drawWithContent {
                cardState.updateMatrix(effect.progress)
                drawContent()
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SessionLocationMapHeight)
                    .drawBehind {
                        @Suppress("UNUSED_EXPRESSION")
                        effect.progress
                        drawRect(brush = cardState.brush)
                    },
            )
            Column(
                modifier = Modifier.padding(
                    start = spacing.large,
                    end = spacing.large,
                    top = spacing.large,
                    bottom = spacing.medium,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                ShimmerBlock(width = 48.dp, height = 12.dp, effect = effect, cardState = cardState)
                ShimmerBlock(width = 168.dp, height = 28.dp, effect = effect, cardState = cardState)
                ShimmerBlock(width = 184.dp, height = 14.dp, effect = effect, cardState = cardState)
            }
            SkeletonRowLabelWidths.zip(SkeletonRowValueWidths).forEach { (labelWidth, valueWidth) ->
                DividerRow()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.large, vertical = InfoRowVerticalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ShimmerBlock(labelWidth, SkeletonRowHeight, effect, cardState)
                    ShimmerBlock(valueWidth, SkeletonRowHeight, effect, cardState)
                }
            }
            Spacer(Modifier.height(spacing.xSmall))
        }
    }
}

/**
 * Direct-fill shimmer state that renders every skeleton pill with a single shared
 * [LinearGradientShader] updated once per frame and zero offscreen GPU `saveLayer` allocations.
 */
@Stable
private class SkeletonShimmerState(val bandWidth: Float, colors: List<Color>) {
    var cardLeft: Float = 0f
    var cardTop: Float = 0f
    var cardWidth: Float = 0f
    val shader = LinearGradientShader(
        from = Offset(-bandWidth / 2f, 0f),
        to = Offset(bandWidth / 2f, 0f),
        colors = colors,
    )
    private val matrix = Matrix()
    val brush = object : ShaderBrush() {
        override fun createShader(size: androidx.compose.ui.geometry.Size) = shader
    }

    fun updateMatrix(progress: Float) {
        val span = cardWidth + bandWidth
        val traversal = -bandWidth / 2f + span * progress
        matrix.setTranslate(traversal, 0f)
        matrix.postRotate(defaultShimmerTheme.rotation, traversal, 0f)
        shader.setLocalMatrix(matrix)
    }
}

@Composable
private fun ShimmerBlock(
    width: Dp,
    height: Dp,
    effect: ShimmerEffect,
    cardState: SkeletonShimmerState,
) {
    val offset = remember { FloatArray(2) }
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                offset[0] = pos.x - cardState.cardLeft
                offset[1] = pos.y - cardState.cardTop
            }
            .drawBehind {
                @Suppress("UNUSED_EXPRESSION")
                effect.progress
                val ox = offset[0]
                val oy = offset[1]
                val radius = size.height / 2f
                translate(left = -ox, top = -oy) {
                    drawRoundRect(
                        brush = cardState.brush,
                        topLeft = Offset(ox, oy),
                        size = size,
                        cornerRadius = CornerRadius(radius, radius),
                    )
                }
            },
    )
}

// endregion

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ErrorCard(
    message: String,
    onRetry: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    SessionSurface(color = MaterialTheme.colorScheme.errorContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Text(
                text = stringResource(R.string.session_error_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(spacing.xSmall))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(R.string.session_action_retry))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InfoCard(
    info: SessionInfo,
    mapData: WorldMapData? = null,
    sharedRosePhase: State<Float>? = null,
    onMapBoundsInRootChanged: ((Rect) -> Unit)? = null,
    onCopy: (label: String, value: String) -> Unit = { _, _ -> },
    onOpenMap: (() -> Unit)? = null,
    mapLauncherFocusRequester: FocusRequester? = null,
    refreshErrorMessage: String? = null,
    lastCheckedText: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val ipv4 = info.ipv4?.trim()?.takeIf { it.isNotEmpty() }
    val ipv6 = info.ipv6?.trim()?.takeIf { it.isNotEmpty() }
    val ipv4Label = stringResource(R.string.session_field_ipv4)
    val copyLabel = stringResource(R.string.session_action_copy)
    val location = info.locationLine()
    val lat = info.latitude
    val lon = info.longitude
    val hasMap = lat != null && lon != null && lat.isFinite() && lon.isFinite()

    SessionSurface {
        Column {
            if (hasMap) {
                val launcherMod = Modifier
                    .then(
                        if (mapLauncherFocusRequester != null) {
                            Modifier.focusRequester(mapLauncherFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .then(
                        if (onMapBoundsInRootChanged != null) {
                            Modifier.onGloballyPositioned { coords ->
                                onMapBoundsInRootChanged(Rect(coords.positionInRoot(), coords.size.toSize()))
                            }
                        } else {
                            Modifier
                        }
                    )
                SessionLocationMap(
                    latitude = lat,
                    longitude = lon,
                    locationLabel = location,
                    mapData = mapData,
                    modifier = launcherMod,
                    sharedRosePhase = sharedRosePhase,
                    onClick = onOpenMap,
                )
            }
            if (refreshErrorMessage != null) {
                StaleRefreshBanner(
                    errorMessage = refreshErrorMessage,
                    lastCheckedText = lastCheckedText,
                    onRetry = onRetry,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (ipv4 != null) {
                            Modifier.clickable(
                                onClickLabel = copyLabel,
                                role = Role.Button,
                            ) { onCopy(ipv4Label, ipv4) }
                        } else {
                            Modifier
                        }
                    )
                    .padding(
                        horizontal = spacing.large,
                        vertical = spacing.medium,
                    ),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = ipv4Label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (ipv4 != null) {
                        Icon(
                            painter = painterResource(R.drawable.ic_content_copy),
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CopyIconSize),
                        )
                    }
                }
                Text(
                    text = ipv4 ?: stringResource(R.string.session_value_unknown),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (ipv4 != null) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (location != null) {
                    Text(
                        text = location,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                val geoIp = info.geoIp?.trim()?.takeIf { it.isNotEmpty() }
                if (geoIp != null) {
                    val geoMatchesShown = geoIp == ipv4 || geoIp == ipv6
                    val geoNote = if (geoMatchesShown && (ipv4 == null || ipv6 == null)) {
                        stringResource(R.string.session_geo_source_ip, geoIp)
                    } else if (geoMatchesShown) {
                        stringResource(R.string.session_geo_source_ip_dual, geoIp)
                    } else {
                        stringResource(R.string.session_geo_source_ip_mismatch, geoIp)
                    }
                    Text(
                        text = geoNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_ipv6),
                value = ipv6,
                emptyValue = stringResource(R.string.session_value_unavailable),
                monoValue = true,
                onCopy = onCopy,
            )
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_network),
                value = info.networkLine(),
                onCopy = onCopy,
            )
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_coordinates),
                value = info.coordinatesLine(),
                monoValue = true,
                onCopy = onCopy,
            )
            Spacer(Modifier.height(spacing.xSmall))
        }
    }
}

@Composable
private fun StaleRefreshBanner(
    errorMessage: String,
    lastCheckedText: String?,
    onRetry: (() -> Unit)?,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large, vertical = spacing.small),
        shape = MaterialTheme.shapes.medium,
        color = colorScheme.errorContainer,
        contentColor = colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.medium, vertical = spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (lastCheckedText != null) {
                    Text(
                        text = stringResource(R.string.session_last_checked_inline, lastCheckedText),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = colorScheme.onErrorContainer,
                        ),
                    ) {
                        Text(stringResource(R.string.session_action_retry))
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String?,
    emptyValue: String = stringResource(R.string.session_value_unknown),
    monoValue: Boolean = false,
    onCopy: ((label: String, value: String) -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val shownValue = value?.trim()?.takeIf { it.isNotEmpty() }
    val copyLabel = stringResource(R.string.session_action_copy)
    val canCopy = shownValue != null && onCopy != null
    val stackRow = LocalDensity.current.fontScale >= InfoRowStackFontScale ||
        (monoValue && (shownValue?.length ?: 0) >= InfoRowStackMonoMinChars)
    val rowModifier = Modifier
        .fillMaxWidth()
        .then(
            if (canCopy) {
                Modifier.clickable(onClickLabel = copyLabel, role = Role.Button) {
                    onCopy(label, shownValue)
                }
            } else {
                Modifier
            }
        )
        .padding(horizontal = spacing.large, vertical = InfoRowVerticalPadding)
    val valueStyle = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = if (monoValue && shownValue != null) FontFamily.Monospace else FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )
    val valueColor = if (shownValue != null) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    if (stackRow) {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (canCopy) {
                    Icon(
                        painter = painterResource(R.drawable.ic_content_copy),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(InfoRowCopyIconSize),
                    )
                }
            }
            Text(
                text = shownValue ?: emptyValue,
                style = valueStyle,
                color = valueColor,
            )
        }
    } else {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.width(spacing.medium))
            Text(
                text = shownValue ?: emptyValue,
                style = valueStyle,
                color = valueColor,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
            if (canCopy) {
                Spacer(Modifier.width(spacing.small))
                Icon(
                    painter = painterResource(R.drawable.ic_content_copy),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(InfoRowCopyIconSize),
                )
            }
        }
    }
}

@Composable
private fun DividerRow() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DividerAlpha),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpeedTestCard(onOpen: () -> Unit) {
    val spacing = MaterialTheme.spacing
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = SessionCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.large, end = spacing.medium, top = spacing.large, bottom = spacing.large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = stringResource(R.string.session_speed_test_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.session_speed_test_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_keyboard_arrow_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val InfoRowStackFontScale = 1.2f
private const val InfoRowStackMonoMinChars = 24
private val InfoRowVerticalPadding = 14.dp
private val CopyIconSize = 18.dp
private val InfoRowCopyIconSize = 16.dp
private const val DividerAlpha = 0.6f
private const val SkeletonDimAlpha = 0.06f
private const val SkeletonBrightAlpha = 0.16f
