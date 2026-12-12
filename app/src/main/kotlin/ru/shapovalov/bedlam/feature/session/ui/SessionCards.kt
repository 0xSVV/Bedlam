package ru.shapovalov.bedlam.feature.session.ui

import android.graphics.Matrix
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.ui.shimmer.ShimmerEffect
import ru.shapovalov.bedlam.ui.shimmer.defaultShimmerTheme
import ru.shapovalov.bedlam.ui.shimmer.rememberShimmerEffect
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState

internal sealed interface CardState {
    data object Loading : CardState
    data class Error(val message: String) : CardState
    data class Success(val info: SessionInfo) : CardState
}

private val SessionCardShape = RoundedCornerShape(20.dp)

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ConnectionDetailsCard(
    connectionState: ConnectionState,
    activeProfileName: String?,
    appFilterMode: AppFilterMode,
    lastCheckedText: String?,
    privacyMasked: Boolean,
    onTogglePrivacyMask: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val statusLabel = when (connectionState) {
        is ConnectionState.Connected -> stringResource(R.string.dashboard_state_connected)
        ConnectionState.Connecting -> stringResource(R.string.dashboard_state_connecting)
        is ConnectionState.Reconnecting ->
            stringResource(R.string.dashboard_state_reconnecting, connectionState.attempt)
        is ConnectionState.Error -> stringResource(R.string.dashboard_state_error)
        is ConnectionState.Disconnected -> stringResource(R.string.dashboard_state_disconnected)
    }
    val routeLabel = if (connectionState is ConnectionState.Connected) {
        when (appFilterMode) {
            AppFilterMode.All -> stringResource(R.string.session_route_vpn_all)
            AppFilterMode.Allowlist -> stringResource(R.string.session_route_vpn_allowlist)
            AppFilterMode.Blocklist -> stringResource(R.string.session_route_vpn_blocklist)
        }
    } else {
        stringResource(R.string.session_route_direct)
    }

    SessionSurface(modifier = modifier) {
        Column(modifier = Modifier.padding(vertical = spacing.small)) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.large, vertical = spacing.small),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = stringResource(R.string.session_connection_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                FilterChip(
                    selected = privacyMasked,
                    onClick = onTogglePrivacyMask,
                    label = {
                        Text(
                            text = stringResource(
                                if (privacyMasked) {
                                    R.string.session_privacy_masked
                                } else {
                                    R.string.session_privacy_hide
                                },
                            ),
                        )
                    },
                )
            }
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_vpn_state),
                value = statusLabel,
            )
            if (!activeProfileName.isNullOrBlank()) {
                DividerRow()
                InfoRow(
                    label = stringResource(R.string.session_field_profile),
                    value = activeProfileName,
                )
            }
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_route),
                value = routeLabel,
            )
            if (lastCheckedText != null) {
                DividerRow()
                InfoRow(
                    label = stringResource(R.string.session_field_last_checked),
                    value = lastCheckedText,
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

    SessionSurface(
        modifier = Modifier.onGloballyPositioned { coords ->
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
                // Subscribe this draw scope to shimmer progress so each pill redraws with the
                // card-level shader matrix updated once per frame in the parent Column.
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
internal fun ErrorCard(message: String, onRetry: () -> Unit) {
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
    privacyMasked: Boolean = false,
    refreshErrorMessage: String? = null,
    lastCheckedText: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val ipv4 = info.ipv4?.trim()?.takeIf { it.isNotEmpty() }
    val ipv4Label = stringResource(R.string.session_field_ipv4)
    val copyLabel = stringResource(R.string.session_action_copy)
    val location = info.locationLine()
    val lat = info.latitude
    val lon = info.longitude
    val hasMap = lat != null && lon != null && lat.isFinite() && lon.isFinite()

    SessionSurface {
        Column {
            if (hasMap) {
                if (privacyMasked) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(MaskedMapHeight)
                            .background(colorScheme.surfaceContainerHighest)
                            .padding(horizontal = spacing.large),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.session_privacy_map_hidden),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    SessionLocationMap(
                        latitude = lat,
                        longitude = lon,
                        locationLabel = location,
                        mapData = mapData,
                        modifier = if (onMapBoundsInRootChanged != null) {
                            Modifier.onGloballyPositioned { coords ->
                                onMapBoundsInRootChanged(Rect(coords.positionInRoot(), coords.size.toSize()))
                            }
                        } else {
                            Modifier
                        },
                        sharedRosePhase = sharedRosePhase,
                        onClick = onOpenMap,
                    )
                }
            }
            if (refreshErrorMessage != null) {
                StaleRefreshBanner(
                    errorMessage = refreshErrorMessage,
                    lastCheckedText = lastCheckedText,
                    onRetry = onRetry,
                )
            }
            val displayedIpv4 = when {
                ipv4 == null -> null
                privacyMasked -> MASKED_IPV4
                else -> ipv4
            }
            val canCopyIpv4 = ipv4 != null && !privacyMasked
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (canCopyIpv4) {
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
                    if (canCopyIpv4) {
                        Icon(
                            painter = painterResource(R.drawable.ic_content_copy),
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CopyIconSize),
                        )
                    }
                }
                Text(
                    text = displayedIpv4 ?: stringResource(R.string.session_value_unknown),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (displayedIpv4 != null) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (location != null) {
                    Text(
                        text = if (privacyMasked) {
                            stringResource(R.string.session_privacy_hidden_value)
                        } else {
                            location
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_ipv6),
                value = if (privacyMasked && !info.ipv6.isNullOrBlank()) MASKED_IPV6 else info.ipv6,
                emptyValue = stringResource(R.string.session_value_unavailable),
                monoValue = true,
                onCopy = if (privacyMasked) null else onCopy,
            )
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_network),
                value = info.networkLine(),
                onCopy = onCopy,
            )
            DividerRow()
            val rawCoordinates = info.coordinatesLine()
            InfoRow(
                label = stringResource(R.string.session_field_coordinates),
                value = if (privacyMasked && rawCoordinates != null) MASKED_COORDINATES else rawCoordinates,
                monoValue = true,
                onCopy = if (privacyMasked) null else onCopy,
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
    val stackRow = LocalDensity.current.fontScale >= InfoRowStackFontScale
    val rowModifier = Modifier
        .fillMaxWidth()
        .then(
            if (shownValue != null && onCopy != null) {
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
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

private const val MASKED_IPV4 = "•••.•••.•••.•••"
private const val MASKED_IPV6 = "••••:••••:••••"
private const val MASKED_COORDINATES = "••.••••, ••.••••"
private const val InfoRowStackFontScale = 1.4f
private val MaskedMapHeight = 84.dp
private val InfoRowVerticalPadding = 14.dp
private val CopyIconSize = 18.dp
private const val DividerAlpha = 0.6f
private const val SkeletonDimAlpha = 0.06f
private const val SkeletonBrightAlpha = 0.16f
