package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsPresets
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.feature.routing.presentation.RemoteDnsInput
import ru.shapovalov.bedlam.feature.routing.presentation.RemoteDnsValidation
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.DnsTransport

@Composable
internal fun RoutingCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoutingCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(vertical = MaterialTheme.spacing.small),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CardHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.large,
                end = if (trailing != null) spacing.small else spacing.large,
                top = spacing.small,
                bottom = spacing.medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(HeaderSubtitleGap),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(spacing.small))
            trailing()
        }
    }
}

@Composable
internal fun BypassLanCard(
    bypassLan: Boolean,
    onSetBypassLan: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    RoutingCard(modifier) {
        ToggleRow(
            title = stringResource(R.string.routing_bypass_lan_title),
            subtitle = stringResource(R.string.routing_bypass_lan_subtitle),
            checked = bypassLan,
            onCheckedChange = onSetBypassLan,
        )
    }
}

@Composable
internal fun Ipv6Card(
    ipv6Mode: Ipv6Mode,
    onSetIpv6Mode: (Ipv6Mode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = remember { Ipv6Mode.entries.toList() }
    val labels = options.map { it.label() }
    val spacing = MaterialTheme.spacing
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoutingCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            AdaptiveRadioGroup(
                title = stringResource(R.string.routing_ipv6_title),
                selected = ipv6Mode,
                options = options,
                labels = labels,
                onPick = onSetIpv6Mode,
            )
            Text(
                text = ipv6Mode.hint(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun MtuCard(
    mtu: Int,
    onSetMtu: (Int) -> Unit,
    modifier: Modifier = Modifier,
    draft: MtuDraftState = rememberMtuDraftState(mtu),
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoutingCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        MtuEditor(mtu = mtu, draft = draft, onChange = onSetMtu)
    }
}

internal class MtuDraftState(
    initialCustomSelected: Boolean,
    initialText: String,
    initialPersistedMtu: Int,
) {
    var persistedMtu by mutableIntStateOf(initialPersistedMtu)
        private set
    var customSelected by mutableStateOf(initialCustomSelected)
    var text by mutableStateOf(initialText)

    val isCustomPersisted: Boolean
        get() = persistedMtu != RoutingConfig.AUTO_MTU && persistedMtu !in MtuPresets

    val persistedText: String
        get() = if (persistedMtu == RoutingConfig.AUTO_MTU) "" else persistedMtu.toString()

    val isDirty: Boolean
        get() = customSelected && (!isCustomPersisted || text.trim() != persistedText)

    fun syncPersisted(mtu: Int) {
        if (mtu == persistedMtu) return
        val wasDirty = isDirty
        val matchesDraft = text.trim().toIntOrNull() == mtu
        persistedMtu = mtu
        if (!wasDirty || matchesDraft) {
            customSelected = isCustomPersisted
            text = persistedText
        }
    }

    fun selectPreset(preset: Int) {
        customSelected = false
        text = if (preset == RoutingConfig.AUTO_MTU) "" else preset.toString()
    }

    fun reset() {
        customSelected = isCustomPersisted
        text = persistedText
    }
}

@Composable
internal fun rememberMtuDraftState(mtu: Int): MtuDraftState {
    val state = rememberSaveable(
        saver = androidx.compose.runtime.saveable.listSaver(
            save = { listOf(it.customSelected, it.text, it.persistedMtu) },
            restore = { saved ->
                MtuDraftState(
                    initialCustomSelected = saved[0] as Boolean,
                    initialText = saved[1] as String,
                    initialPersistedMtu = saved[2] as Int,
                )
            },
        ),
    ) {
        val isCustom = mtu != RoutingConfig.AUTO_MTU && mtu !in MtuPresets
        MtuDraftState(
            initialCustomSelected = isCustom,
            initialText = if (mtu == RoutingConfig.AUTO_MTU) "" else mtu.toString(),
            initialPersistedMtu = mtu,
        )
    }
    SideEffect {
        state.syncPersisted(mtu)
    }
    return state
}

@Composable
internal fun RemoteDnsCard(
    dnsMode: DnsMode,
    dnsTransport: DnsTransport,
    customDns: List<String>,
    onSave: (DnsMode, DnsTransport, List<String>) -> Unit,
    modifier: Modifier = Modifier,
    draft: RemoteDnsDraftState = rememberRemoteDnsDraftState(dnsMode, dnsTransport, customDns),
) {
    val spacing = MaterialTheme.spacing
    val extendedColors = MaterialTheme.extendedColors
    val dnsOptions = remember { DnsMode.entries.toList() }
    val mode = draft.mode
    val transportOptions = remember(mode) { DnsPresets.supportedTransports(mode) }
    val effectiveTransport = DnsPresets.effectiveTransport(mode, draft.transport)
    val servers = draft.servers
    val validation = remember(mode, effectiveTransport, servers) {
        RemoteDnsInput.validate(mode, effectiveTransport, servers)
    }
    val changed = draft.isDirty
    val persistedFallbackActive = remember(dnsMode, dnsTransport, customDns) {
        RoutingConfig(
            dnsMode = dnsMode,
            dnsTransport = dnsTransport,
            customDns = customDns,
        ).isUsingRemoteDnsFallback
    }
    val focus = LocalFocusManager.current
    var serversTouched by rememberSaveable(draft.baselineMode) { mutableStateOf(false) }

    RoutingCard(modifier) {
        CardHeader(
            title = stringResource(R.string.routing_remote_dns_title),
            subtitle = stringResource(R.string.routing_remote_dns_subtitle),
        )
        AnimatedVisibility(visible = changed) {
            Text(
                text = dnsStagedStatusText(
                    baselineMode = draft.baselineMode,
                    baselineTransport = draft.baselineTransport,
                    currentMode = mode,
                    currentTransport = effectiveTransport,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.xSmall),
            )
        }
        DropdownRow(
            title = stringResource(R.string.routing_dns_provider_title),
            value = mode.shortLabel(),
            selected = mode,
            subtitle = when {
                mode == DnsMode.System -> stringResource(R.string.routing_dns_system_warning)
                persistedFallbackActive && !changed ->
                    stringResource(R.string.routing_dns_custom_none_usable)

                else -> null
            },
            subtitleIsWarning = mode == DnsMode.System || (persistedFallbackActive && !changed),
            options = dnsOptions,
            renderLabel = { it.label() },
            onPick = { picked ->
                val nextTransport = DnsPresets.effectiveTransport(picked, draft.transport)
                draft.mode = picked
                draft.transport = nextTransport
            },
        )
        DropdownRow(
            title = stringResource(R.string.routing_dns_transport_title),
            value = effectiveTransport.label(),
            selected = effectiveTransport,
            subtitle = if (mode == DnsMode.System) {
                stringResource(R.string.routing_dns_transport_system_hint)
            } else {
                null
            },
            options = transportOptions,
            renderLabel = { it.label() },
            onPick = { pickedTransport ->
                draft.transport = pickedTransport
            },
        )
        AnimatedVisibility(visible = mode == DnsMode.Custom) {
            Column(
                modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                if (persistedFallbackActive && changed) {
                    Text(
                        text = stringResource(R.string.routing_dns_custom_none_usable),
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.statusWarning,
                    )
                }
                val serverError = when (validation) {
                    RemoteDnsValidation.EmptyServers ->
                        if (serversTouched) stringResource(R.string.routing_direct_dns_error_empty) else null

                    is RemoteDnsValidation.InvalidServer ->
                        stringResource(R.string.routing_direct_dns_error_server, validation.raw)

                    is RemoteDnsValidation.Valid -> null
                }

                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = servers,
                    onValueChange = {
                        serversTouched = true
                        draft.servers = it
                    },
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(stringResource(R.string.routing_dns_custom_label)) },
                    placeholder = { Text(effectiveTransport.placeholder()) },
                    supportingText = { Text(serverError ?: effectiveTransport.hint()) },
                    isError = serverError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 4,
                )
            }
        }
        AnimatedVisibility(visible = changed) {
            val validServers = (validation as? RemoteDnsValidation.Valid)?.servers
            val canSave = mode != DnsMode.Custom || validServers != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.large, vertical = spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    enabled = canSave,
                    onClick = {
                        focus.clearFocus()
                        if (mode == DnsMode.Custom) {
                            val valid = validServers ?: return@Button
                            draft.markPendingSave(
                                canonicalMode = mode,
                                canonicalTransport = effectiveTransport,
                                canonicalServers = RemoteDnsDraftState.formatServers(valid),
                            )
                            onSave(mode, effectiveTransport, valid)
                        } else {
                            draft.markPendingSave(
                                canonicalMode = mode,
                                canonicalTransport = effectiveTransport,
                                canonicalServers = RemoteDnsDraftState.formatServers(customDns),
                            )
                            onSave(mode, effectiveTransport, customDns)
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
                Spacer(Modifier.width(spacing.small))
                TextButton(
                    onClick = {
                        focus.clearFocus()
                        serversTouched = false
                        draft.reset()
                    },
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}

@Composable
internal fun DnsCacheCard(
    enabled: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    RoutingCard(modifier) {
        ToggleRow(
            title = stringResource(R.string.routing_dns_cache_title),
            subtitle = stringResource(R.string.routing_dns_cache_hint),
            checked = enabled,
            onCheckedChange = onSetEnabled,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> AdaptiveRadioGroup(
    title: String,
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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = colorScheme.onSurface,
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = spacing.large, vertical = spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(HeaderSubtitleGap),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(spacing.medium))
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.minimumInteractiveComponentSize(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> DropdownRow(
    title: String,
    value: String,
    selected: T,
    options: List<T>,
    renderLabel: @Composable (T) -> String,
    onPick: (T) -> Unit,
    subtitle: String? = null,
    subtitleIsWarning: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors
    val fontScale = LocalDensity.current.fontScale
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        val stackValue = fontScale >= DropdownStackFontScale
        if (stackValue) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.DropdownList) { expanded = true }
                    .padding(horizontal = spacing.large, vertical = DropdownRowVerticalPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorScheme.onSurface,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (subtitleIsWarning) {
                            extendedColors.statusWarning
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = DropdownTriggerVerticalPadding),
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colorScheme.primary,
                    )
                    Spacer(Modifier.width(spacing.xSmall))
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(DropdownChevronSize),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.DropdownList) { expanded = true }
                    .padding(
                        start = spacing.large,
                        end = spacing.small,
                        top = DropdownRowVerticalPadding,
                        bottom = DropdownRowVerticalPadding,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(HeaderSubtitleGap),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colorScheme.onSurface,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (subtitleIsWarning) {
                                extendedColors.statusWarning
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                Spacer(Modifier.width(spacing.small))
                Row(
                    modifier = Modifier.padding(
                        horizontal = DropdownTriggerHorizontalPadding,
                        vertical = DropdownTriggerVerticalPadding,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(spacing.xSmall))
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(DropdownChevronSize),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .align(if (stackValue) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(horizontal = spacing.large),
        ) {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    val isSelected = option == selected
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = renderLabel(option),
                                color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(DropdownCheckSize),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            onPick(option)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MtuEditor(
    mtu: Int,
    draft: MtuDraftState,
    onChange: (Int) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val customSelected = draft.customSelected
    val text = draft.text
    val range = RoutingConfig.MIN_TUN_MTU..RoutingConfig.MAX_TUN_MTU
    val entered = remember(text) { text.trim().toIntOrNull() }
    val blank = remember(text) { text.isBlank() }
    val outOfRange = !blank && (entered == null || entered !in range)
    val canApplyCustom = entered != null && entered in range && entered != mtu
    val effectiveMtu = if (mtu == RoutingConfig.AUTO_MTU) RoutingConfig.AUTO_TUN_MTU else mtu
    val showActions = draft.isDirty

    fun applyCustomIfValid() {
        val valid = entered?.takeIf { it in range && it != mtu } ?: return
        focus.clearFocus()
        onChange(valid)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(spacing.large),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(HeaderSubtitleGap)) {
            Text(
                text = stringResource(R.string.routing_mtu_label),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.routing_mtu_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (mtu == RoutingConfig.AUTO_MTU) {
                    stringResource(R.string.routing_mtu_effective_auto, effectiveMtu)
                } else {
                    stringResource(R.string.routing_mtu_effective_custom, effectiveMtu)
                },
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = colorScheme.primary,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            FilterChip(
                selected = !customSelected && mtu == RoutingConfig.AUTO_MTU,
                onClick = {
                    draft.selectPreset(RoutingConfig.AUTO_MTU)
                    focus.clearFocus()
                    onChange(RoutingConfig.AUTO_MTU)
                },
                label = {
                    Text(
                        text = stringResource(R.string.routing_mtu_preset_auto),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
            )
            MtuPresets.forEach { preset ->
                FilterChip(
                    selected = !customSelected && mtu == preset,
                    onClick = {
                        draft.selectPreset(preset)
                        focus.clearFocus()
                        onChange(preset)
                    },
                    label = {
                        Text(
                            text = preset.toString(),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                )
            }
            FilterChip(
                selected = customSelected,
                onClick = {
                    draft.customSelected = true
                    if (draft.text.isBlank() && mtu != RoutingConfig.AUTO_MTU) {
                        draft.text = mtu.toString()
                    }
                },
                label = {
                    Text(
                        text = stringResource(R.string.routing_dns_custom),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
            )
        }
        AnimatedVisibility(visible = customSelected) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = text,
                    onValueChange = { input -> draft.text = input },
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(stringResource(R.string.routing_mtu_custom_field_label)) },
                    placeholder = {
                        Text(stringResource(R.string.routing_mtu_auto_placeholder, RoutingConfig.AUTO_TUN_MTU))
                    },
                    supportingText = if (outOfRange) {
                        {
                            Text(
                                text = stringResource(
                                    R.string.routing_mtu_range_error,
                                    RoutingConfig.MIN_TUN_MTU,
                                    RoutingConfig.MAX_TUN_MTU,
                                ),
                            )
                        }
                    } else {
                        null
                    },
                    isError = outOfRange,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { applyCustomIfValid() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                AnimatedVisibility(visible = showActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            enabled = canApplyCustom,
                            onClick = ::applyCustomIfValid,
                        ) {
                            Text(stringResource(R.string.action_apply))
                        }
                        Spacer(Modifier.width(spacing.small))
                        TextButton(
                            onClick = {
                                focus.clearFocus()
                                draft.reset()
                            },
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun dnsStagedStatusText(
    baselineMode: DnsMode,
    baselineTransport: DnsTransport,
    currentMode: DnsMode,
    currentTransport: DnsTransport,
): String = when {
    baselineMode != currentMode -> stringResource(
        R.string.routing_dns_staged_status,
        baselineMode.shortLabel(),
        currentMode.shortLabel(),
    )
    baselineTransport != currentTransport -> stringResource(
        R.string.routing_dns_staged_transport,
        baselineTransport.label(),
        currentTransport.label(),
    )
    else -> stringResource(R.string.routing_dns_staged_unsaved)
}

@Composable
private fun Ipv6Mode.label(): String = stringResource(
    when (this) {
        Ipv6Mode.Enabled -> R.string.routing_ipv6_enabled
        Ipv6Mode.Disabled -> R.string.routing_ipv6_disabled
        Ipv6Mode.BypassOnly -> R.string.routing_ipv6_bypass_only
    }
)

@Composable
private fun Ipv6Mode.hint(): String = stringResource(
    when (this) {
        Ipv6Mode.Enabled -> R.string.routing_ipv6_enabled_hint
        Ipv6Mode.Disabled -> R.string.routing_ipv6_disabled_hint
        Ipv6Mode.BypassOnly -> R.string.routing_ipv6_direct_dns_hint
    }
)

@Composable
internal fun DnsMode.label(): String = stringResource(
    when (this) {
        DnsMode.System -> R.string.routing_dns_system
        DnsMode.AdGuard -> R.string.routing_dns_adguard
        DnsMode.Cloudflare -> R.string.routing_dns_cloudflare
        DnsMode.CloudflareFamily -> R.string.routing_dns_cloudflare_family
        DnsMode.CloudflareSecurity -> R.string.routing_dns_cloudflare_security
        DnsMode.Google -> R.string.routing_dns_google
        DnsMode.OpenDns -> R.string.routing_dns_opendns
        DnsMode.Quad9 -> R.string.routing_dns_quad9
        DnsMode.Custom -> R.string.routing_dns_custom
    }
)

@Composable
internal fun DnsMode.shortLabel(): String = when (this) {
    DnsMode.AdGuard -> stringResource(R.string.routing_dns_adguard_short)
    else -> label()
}

@Composable
internal fun DnsTransport.label(): String = stringResource(
    when (this) {
        DnsTransport.Udp -> R.string.routing_dns_transport_udp
        DnsTransport.Tcp -> R.string.routing_dns_transport_tcp
        DnsTransport.Tls -> R.string.routing_dns_transport_tls
        DnsTransport.Doq -> R.string.routing_dns_transport_doq
        DnsTransport.Https -> R.string.routing_dns_transport_https
        DnsTransport.Http3 -> R.string.routing_dns_transport_http3
    }
)

@Composable
internal fun DnsTransport.placeholder(): String = stringResource(
    when (this) {
        DnsTransport.Udp, DnsTransport.Tcp -> R.string.routing_dns_custom_placeholder_ip
        DnsTransport.Tls -> R.string.routing_dns_custom_placeholder_tls
        DnsTransport.Doq -> R.string.routing_dns_custom_placeholder_doq
        DnsTransport.Https, DnsTransport.Http3 -> R.string.routing_dns_custom_placeholder_https
    }
)

@Composable
internal fun DnsTransport.hint(): String = stringResource(
    when (this) {
        DnsTransport.Udp, DnsTransport.Tcp -> R.string.routing_dns_custom_hint_ip
        DnsTransport.Tls -> R.string.routing_dns_custom_hint_tls
        DnsTransport.Doq -> R.string.routing_dns_custom_hint_doq
        DnsTransport.Https, DnsTransport.Http3 -> R.string.routing_dns_custom_hint_https
    }
)

internal val RoutingCardRadius = 20.dp
internal val RoutingCardShape = RoundedCornerShape(RoutingCardRadius)
private val HeaderSubtitleGap = 2.dp
private val DropdownRowVerticalPadding = 6.dp
private val DropdownTriggerHorizontalPadding = 8.dp
private val DropdownTriggerVerticalPadding = 6.dp
private val DropdownChevronSize = 18.dp
private val DropdownCheckSize = 18.dp
private val ToggleButtonHorizontalPadding = 16.dp
private const val DropdownStackFontScale = 1.4f
private val MtuPresets = listOf(1400, RoutingConfig.MIN_TUN_MTU)
