package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.routing.data.RoutePresets
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutePreset
import ru.shapovalov.bedlam.ui.theme.spacing
import java.util.UUID

private enum class SourceKind { CIDR, ASN, DOMAIN }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AddSourceDialog(
    existingKeys: Set<String>,
    onDismiss: () -> Unit,
    onSave: (DirectRouteSource) -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(SourceKind.CIDR) }
    var value by rememberSaveable { mutableStateOf("") }
    var comment by rememberSaveable { mutableStateOf("") }
    val parsed: DirectRouteSource? = remember(kind, value, comment) {
        val v = value.trim()
        if (v.isEmpty()) null else when (kind) {
            SourceKind.CIDR -> Cidr.parseOrNull(v)?.let {
                DirectRouteSource.Cidr(UUID.randomUUID().toString(), it, comment, true, 0)
            }

            SourceKind.ASN -> parseAsnNumber(v)
                ?.let {
                    DirectRouteSource.Asn(UUID.randomUUID().toString(), it, comment, true, 0)
                }

            SourceKind.DOMAIN -> DirectRouteSource.Domain.normalizeOrNull(v)?.let { normalized ->
                DirectRouteSource.Domain(UUID.randomUUID().toString(), normalized, comment, true, 0)
            }
        }
    }
    val isDuplicate = parsed?.dedupeKey()?.let { it in existingKeys } == true
    val kinds = remember { SourceKind.entries.toList() }
    val focusManager = LocalFocusManager.current
    val canSave = parsed != null && !isDuplicate

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.routing_sources_add_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    kinds.forEachIndexed { index, entry ->
                        ToggleButton(
                            checked = kind == entry,
                            onCheckedChange = { if (it) kind = entry },
                            modifier = Modifier
                                .weight(1f)
                                .semantics { role = Role.RadioButton },
                            shapes = when (index) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                kinds.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                        ) {
                            Text(
                                text = entry.label(),
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(R.string.routing_sources_add_value_label)) },
                    placeholder = { Text(kind.placeholder()) },
                    singleLine = true,
                    isError = (value.isNotEmpty() && parsed == null) || isDuplicate,
                    supportingText = when {
                        isDuplicate -> {
                            { Text(stringResource(R.string.routing_sources_add_duplicate)) }
                        }

                        value.isNotEmpty() && parsed == null -> {
                            { Text(kind.invalidHint()) }
                        }

                        else -> null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text(stringResource(R.string.routing_sources_add_comment_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canSave) {
                                onSave(parsed)
                            } else {
                                focusManager.clearFocus()
                            }
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = { parsed?.let(onSave) },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

internal data class PresetStatus(val present: Int, val total: Int) {
    val isFullyAdded: Boolean get() = present == total
    val isPartial: Boolean get() = present in 1 until total
    val isNew: Boolean get() = present == 0
}

@Composable
internal fun PresetsDialog(
    statuses: Map<String, PresetStatus>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.routing_presets_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                RoutePresets.ALL.forEach { preset ->
                    val status = statuses[preset.id] ?: PresetStatus(0, preset.asns.size)
                    PresetRow(preset = preset, status = status, onPick = { onPick(preset.id) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PresetRow(
    preset: RoutePreset,
    status: PresetStatus,
    onPick: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val enabled = !status.isFullyAdded
    val (dotColor, statusLabel) = when {
        status.isFullyAdded -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f) to
                stringResource(R.string.routing_preset_added)

        status.isPartial -> MaterialTheme.colorScheme.tertiary to
                stringResource(R.string.routing_preset_partial, status.present, status.total)

        else -> MaterialTheme.colorScheme.primary to
                pluralStringResource(R.plurals.routing_preset_asn_count, status.total, status.total)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .let { if (enabled) it.clickable(onClick = onPick) else it }
            .padding(spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status.isFullyAdded) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(PresetCheckIconSize),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(PresetDotSize)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Spacer(Modifier.width(spacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = preset.name,
                style = if (enabled) MaterialTheme.typography.titleSmallEmphasized
                else MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.xSmall))
            Text(
                text = preset.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (preset.asns.isNotEmpty()) {
                val asnPreview = remember(preset.asns) {
                    val shown = preset.asns.take(4).joinToString(" · ") { "AS${it.asn}" }
                    if (preset.asns.size > 4) "$shown +${preset.asns.size - 4}" else shown
                }
                Spacer(Modifier.height(spacing.xSmall))
                Text(
                    text = asnPreview,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(spacing.xSmall))
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = dotColor,
            )
        }
    }
}

@Composable
private fun SourceKind.label(): String = stringResource(
    when (this) {
        SourceKind.CIDR -> R.string.routing_kind_cidr
        SourceKind.ASN -> R.string.routing_kind_asn
        SourceKind.DOMAIN -> R.string.routing_kind_domain
    }
)

private fun SourceKind.placeholder(): String = when (this) {
    SourceKind.CIDR -> "10.0.0.0/8"
    SourceKind.ASN -> "AS13335"
    SourceKind.DOMAIN -> "example.com"
}

@Composable
private fun SourceKind.invalidHint(): String = stringResource(
    when (this) {
        SourceKind.CIDR -> R.string.routing_sources_add_invalid_cidr
        SourceKind.ASN -> R.string.routing_sources_add_invalid_asn
        SourceKind.DOMAIN -> R.string.routing_sources_add_invalid_domain
    }
)

internal fun parseAsnNumber(raw: String): Int? =
    raw.trim()
        .replaceFirst(ASN_PREFIX_REGEX, "")
        .trim()
        .toIntOrNull()
        ?.takeIf { it > 0 }

private val ASN_PREFIX_REGEX = Regex("^as", RegexOption.IGNORE_CASE)
private val PresetDotSize = 8.dp
private val PresetCheckIconSize = 16.dp
