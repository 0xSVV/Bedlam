package ru.shapovalov.bedlam.feature.session.ui

import android.graphics.Matrix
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.ui.shimmer.ShimmerEffect
import ru.shapovalov.bedlam.ui.shimmer.defaultShimmerTheme
import ru.shapovalov.bedlam.ui.shimmer.rememberShimmerEffect
import ru.shapovalov.bedlam.ui.theme.spacing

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
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val ipv4 = info.ipv4?.trim()?.takeIf { it.isNotEmpty() }
    val ipv4Label = stringResource(R.string.session_field_ipv4)
    val copyLabel = stringResource(R.string.session_action_copy)
    val location = info.locationLine()
    val lat = info.latitude
    val lon = info.longitude

    SessionSurface {
        Column {
            if (lat != null && lon != null && lat.isFinite() && lon.isFinite()) {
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
            Row(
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
                        start = spacing.large,
                        end = spacing.xSmall,
                        top = spacing.large,
                        bottom = spacing.medium,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                ) {
                    Text(
                        text = ipv4Label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = ipv4 ?: stringResource(R.string.session_value_unknown),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (ipv4 != null) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (location != null) {
                        Text(
                            text = location,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (ipv4 != null) {
                    Box(
                        modifier = Modifier.size(CopyIconTouchSize),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_content_copy),
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CopyIconSize),
                        )
                    }
                }
            }
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_ipv6),
                value = info.ipv6,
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
    Row(
        modifier = Modifier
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
            .padding(horizontal = spacing.large, vertical = InfoRowVerticalPadding),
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
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (monoValue && shownValue != null) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = if (shownValue != null) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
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

private val InfoRowVerticalPadding = 14.dp
private val CopyIconTouchSize = 48.dp
private val CopyIconSize = 18.dp
private const val DividerAlpha = 0.6f
private const val SkeletonDimAlpha = 0.06f
private const val SkeletonBrightAlpha = 0.16f
