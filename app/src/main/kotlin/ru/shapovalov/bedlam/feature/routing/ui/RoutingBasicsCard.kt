package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsPresets
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServer
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServerParse
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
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
            ToggleGroupRow(
                title = stringResource(R.string.routing_ipv6_title),
                selected = ipv6Mode,
                options = options,
                onPick = onSetIpv6Mode,
            ) { mode ->
                Text(
                    text = mode.label(),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoutingCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        MtuEditor(mtu = mtu, onChange = onSetMtu)
    }
}

@Composable
internal fun RemoteDnsCard(
    dnsMode: DnsMode,
    dnsTransport: DnsTransport,
    customDns: List<String>,
    onSetDnsMode: (DnsMode) -> Unit,
    onSetDnsTransport: (DnsTransport) -> Unit,
    onSetCustomDns: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dnsOptions = remember { DnsMode.entries.toList() }
    val transportOptions = remember(dnsMode) { DnsPresets.supportedTransports(dnsMode) }
    val effectiveTransport = DnsPresets.effectiveTransport(dnsMode, dnsTransport)
    RoutingCard(modifier) {
        CardHeader(
            title = stringResource(R.string.routing_remote_dns_title),
            subtitle = stringResource(R.string.routing_remote_dns_subtitle),
        )
        DropdownRow(
            title = stringResource(R.string.routing_dns_provider_title),
            value = dnsMode.shortLabel(),
            selected = dnsMode,
            subtitle = if (dnsMode == DnsMode.System) stringResource(R.string.routing_dns_system_warning) else null,
            subtitleIsWarning = dnsMode == DnsMode.System,
            options = dnsOptions,
            renderLabel = { it.label() },
            onPick = onSetDnsMode,
        )
        DropdownRow(
            title = stringResource(R.string.routing_dns_transport_title),
            value = effectiveTransport.label(),
            selected = effectiveTransport,
            subtitle = if (dnsMode == DnsMode.System) {
                stringResource(R.string.routing_dns_transport_system_hint)
            } else {
                null
            },
            options = transportOptions,
            renderLabel = { it.label() },
            onPick = onSetDnsTransport,
        )
        AnimatedVisibility(visible = dnsMode == DnsMode.Custom) {
            CustomDnsEditor(
                initial = customDns,
                transport = effectiveTransport,
                onChange = onSetCustomDns,
            )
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
private fun <T> ToggleGroupRow(
    title: String,
    selected: T,
    options: List<T>,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = colorScheme.onSurface,
        )
        Row(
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
                    content(option)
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
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
        Box {
            Row(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.DropdownList) { expanded = true }
                    .padding(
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MtuEditor(
    mtu: Int,
    onChange: (Int) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    var text by remember { mutableStateOf(if (mtu == RoutingConfig.AUTO_MTU) "" else mtu.toString()) }
    var focused by remember { mutableStateOf(false) }
    val range = RoutingConfig.MIN_TUN_MTU..RoutingConfig.MAX_TUN_MTU
    val entered = remember(text) { text.trim().toIntOrNull() }
    val blank = remember(text) { text.isBlank() }
    val outOfRange = !blank && (entered == null || entered !in range)

    // The store loads the saved config after first composition, and later
    // writes echo back through Room; sync only while the user is not typing.
    SideEffect(mtu, focused, outOfRange) {
        if (!focused && !outOfRange &&
            mtu != (text.trim().toIntOrNull() ?: RoutingConfig.AUTO_MTU)
        ) {
            text = if (mtu == RoutingConfig.AUTO_MTU) "" else mtu.toString()
        }
    }

    val showingAuto = !focused && blank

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
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            FilterChip(
                selected = mtu == RoutingConfig.AUTO_MTU && blank,
                onClick = {
                    text = ""
                    onChange(RoutingConfig.AUTO_MTU)
                },
                label = { Text(stringResource(R.string.routing_mtu_preset_auto)) },
            )
            MtuPresets.forEach { preset ->
                FilterChip(
                    selected = mtu == preset && entered == preset,
                    onClick = {
                        text = preset.toString()
                        onChange(preset)
                    },
                    label = { Text(preset.toString()) },
                )
            }
        }
        @Suppress("DEPRECATION")
        OutlinedTextField(
            value = if (showingAuto) RoutingConfig.AUTO_TUN_MTU.toString() else text,
            onValueChange = { input ->
                text = input
                val parsed = input.trim().toIntOrNull()
                when {
                    input.isBlank() -> onChange(RoutingConfig.AUTO_MTU)
                    parsed == null || parsed !in range -> Unit
                    else -> onChange(parsed)
                }
            },
            shape = MaterialTheme.shapes.medium,
            suffix = if (showingAuto) {
                { Text(stringResource(R.string.routing_mtu_auto_suffix)) }
            } else {
                null
            },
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
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            singleLine = true,
        )
    }
}

@Composable
private fun CustomDnsEditor(
    initial: List<String>,
    transport: DnsTransport,
    onChange: (List<String>) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    var text by remember { mutableStateOf(initial.joinToString(", ")) }
    var focused by remember { mutableStateOf(false) }
    val entries = remember(text) { text.split(',', '\n').map(String::trim).filter(String::isNotEmpty) }
    val invalid = remember(entries, transport) {
        entries.filter { DnsServer.parse(it, transport) is DnsServerParse.Invalid }
    }

    SideEffect(initial, focused) {
        if (!focused && initial != entries) {
            text = initial.joinToString(", ")
        }
    }
    Column(modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.small)) {
        @Suppress("DEPRECATION")
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                onChange(it.split(',', '\n').map(String::trim).filter(String::isNotEmpty))
            },
            shape = MaterialTheme.shapes.medium,
            label = { Text(stringResource(R.string.routing_dns_custom_label)) },
            placeholder = { Text(transport.placeholder()) },
            supportingText = {
                Text(
                    text = when {
                        invalid.isEmpty() -> transport.hint()
                        invalid.size == entries.size ->
                            stringResource(R.string.routing_dns_custom_none_usable)

                        else -> stringResource(
                            R.string.routing_dns_custom_invalid,
                            invalid.joinToString(", "),
                        )
                    },
                )
            },
            isError = invalid.isNotEmpty(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            singleLine = false,
        )
    }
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
        DnsMode.Cloudflare -> R.string.routing_dns_cloudflare
        DnsMode.Google -> R.string.routing_dns_google
        DnsMode.OpenDns -> R.string.routing_dns_opendns
        DnsMode.AdGuard -> R.string.routing_dns_adguard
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
private val MtuPresets = listOf(1400, RoutingConfig.MIN_TUN_MTU)
