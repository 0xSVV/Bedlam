package ru.shapovalov.bedlam.feature.session.ui

import android.graphics.Matrix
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.ui.shimmer.ShimmerEffect
import ru.shapovalov.bedlam.ui.shimmer.defaultShimmerTheme
import ru.shapovalov.bedlam.ui.shimmer.rememberShimmerEffect
import ru.shapovalov.bedlam.ui.theme.spacing

internal sealed interface CardState {
    data object Loading : CardState
    data object Disconnected : CardState
    data class Error(val message: String) : CardState
    data class Success(val info: SessionInfo) : CardState
}

private val SkeletonBlockHeight = 20.dp

private val SkeletonLabelWidths = listOf(
    32.dp, 32.dp, 28.dp, 112.dp, 52.dp, 28.dp, 44.dp, 52.dp, 60.dp,
)

private val SkeletonValueWidths = listOf(
    88.dp, 196.dp, 52.dp, 140.dp, 100.dp, 88.dp, 80.dp, 64.dp, 72.dp,
)

private val SkeletonShimmerColors = listOf(
    Color.Gray.copy(alpha = 0.14f),
    Color.Gray.copy(alpha = 0.34f),
    Color.Gray.copy(alpha = 0.14f),
)

@Composable
internal fun SkeletonInfoCard() {
    val spacing = MaterialTheme.spacing
    val effect = rememberShimmerEffect(defaultShimmerTheme)
    val shimmerWidthPx = with(LocalDensity.current) { defaultShimmerTheme.shimmerWidth.toPx() }
    val cardState = remember(shimmerWidthPx) { SkeletonShimmerState(shimmerWidthPx) }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                cardState.cardLeft = pos.x
                cardState.cardTop = pos.y
                cardState.cardWidth = coords.size.width.toFloat()
            },
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier
                .padding(vertical = spacing.small)
                .drawWithContent {
                    cardState.updateMatrix(effect.progress)
                    drawContent()
                },
        ) {
            SkeletonLabelWidths.zip(SkeletonValueWidths)
                .forEachIndexed { index, (labelWidth, valueWidth) ->
                    SkeletonRow(
                        labelWidth = labelWidth,
                        valueWidth = valueWidth,
                        effect = effect,
                        cardState = cardState,
                    )
                    if (index != SkeletonLabelWidths.lastIndex) DividerRow()
                }
        }
    }
}

/**
 * Direct-fill shimmer state that renders all 18 skeleton pills with a single shared
 * [LinearGradientShader] updated once per frame and zero offscreen GPU `saveLayer` allocations.
 */
@Stable
private class SkeletonShimmerState(val bandWidth: Float) {
    var cardLeft: Float = 0f
    var cardTop: Float = 0f
    var cardWidth: Float = 0f
    val shader = LinearGradientShader(
        from = Offset(-bandWidth / 2f, 0f),
        to = Offset(bandWidth / 2f, 0f),
        colors = SkeletonShimmerColors,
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
private fun SkeletonRow(
    labelWidth: Dp,
    valueWidth: Dp,
    effect: ShimmerEffect,
    cardState: SkeletonShimmerState,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ShimmerBlock(width = labelWidth, height = SkeletonBlockHeight, effect = effect, cardState = cardState)
        ShimmerBlock(width = valueWidth, height = SkeletonBlockHeight, effect = effect, cardState = cardState)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ErrorCard(message: String, onRetry: () -> Unit) {
    val spacing = MaterialTheme.spacing
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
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

@Composable
internal fun InfoCard(info: SessionInfo) {
    val spacing = MaterialTheme.spacing
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(modifier = Modifier.padding(vertical = spacing.small)) {
            InfoRow(
                label = stringResource(R.string.session_field_ipv4),
                value = info.ipv4,
                monoValue = true,
            )
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_ipv6),
                value = info.ipv6,
                emptyValue = stringResource(R.string.session_value_unavailable),
                monoValue = true,
            )
            DividerRow()
            InfoRow(label = stringResource(R.string.session_field_asn), value = info.asn)
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_as_org),
                value = info.asOrganization,
            )
            DividerRow()
            InfoRow(label = stringResource(R.string.session_field_country), value = info.country)
            DividerRow()
            InfoRow(label = stringResource(R.string.session_field_city), value = info.city)
            DividerRow()
            InfoRow(label = stringResource(R.string.session_field_region), value = info.region)
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_latitude),
                value = info.latitude?.toString(),
            )
            DividerRow()
            InfoRow(
                label = stringResource(R.string.session_field_longitude),
                value = info.longitude?.toString(),
            )
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String?,
    emptyValue: String = stringResource(R.string.session_value_unknown),
    monoValue: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    val hasValue = !value.isNullOrBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(spacing.medium))
        Text(
            text = value?.takeIf { it.isNotBlank() } ?: emptyValue,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (monoValue) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium,
            ),
            color = if (hasValue) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun DividerRow() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpeedTestCard(onOpen: () -> Unit) {
    val spacing = MaterialTheme.spacing
    ElevatedCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.large, vertical = spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            Text(
                text = stringResource(R.string.session_speed_test_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.session_speed_test_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DisconnectedCard() {
    val spacing = MaterialTheme.spacing
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Text(
                text = stringResource(R.string.session_disconnected_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.session_disconnected_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
