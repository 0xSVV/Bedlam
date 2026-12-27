package ru.shapovalov.bedlam.ui.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> AdaptiveRadioGroup(
    selected: T,
    options: List<T>,
    labels: List<String>,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val totalGapsPx = with(density) {
            (ButtonGroupDefaults.ConnectedSpaceBetween * (options.size - 1)).roundToPx()
        }
        val buttonHorizontalPaddingPx = with(density) { (ToggleButtonHorizontalPadding * 2).roundToPx() }
        val slotWidthPx = ((constraints.maxWidth - totalGapsPx) / options.size.coerceAtLeast(1))
            .coerceAtLeast(0)
        val fitsHorizontally = labels.all { label ->
            val measured = textMeasurer.measure(text = label, style = labelStyle, maxLines = 1)
            measured.size.width + buttonHorizontalPaddingPx <= slotWidthPx && !measured.didOverflowWidth
        }

        if (fitsHorizontally) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                options.forEachIndexed { index, option ->
                    ToggleButton(
                        checked = selected == option,
                        contentPadding = PaddingValues(horizontal = ToggleButtonHorizontalPadding, vertical = 10.dp),
                        onCheckedChange = { if (it) onPick(option) },
                        colors = ToggleButtonDefaults.colors(
                            containerColor = colorScheme.surfaceContainerHighest,
                            contentColor = colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                    ) {
                        Text(
                            text = labels[index],
                            style = labelStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                options.forEachIndexed { index, option ->
                    val isSelected = selected == option
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { onPick(option) },
                            ),
                        shape = MaterialTheme.shapes.medium,
                        color = if (isSelected) {
                            colorScheme.secondaryContainer
                        } else {
                            colorScheme.surfaceContainerHighest
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.medium, vertical = spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                            Text(
                                text = labels[index],
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isSelected) {
                                    colorScheme.onSecondaryContainer
                                } else {
                                    colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private val ToggleButtonHorizontalPadding = 12.dp
