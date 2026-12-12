package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsPresets
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.feature.routing.presentation.DirectDnsInput
import ru.shapovalov.bedlam.feature.routing.presentation.DirectDnsValidation
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.DnsTransport

@Composable
internal fun DirectDnsCard(
    config: RoutingConfig,
    onSave: (DnsMode, DnsTransport, List<String>, Map<String, List<String>>) -> Unit,
    modifier: Modifier = Modifier,
    draft: DirectDnsDraftState = rememberDirectDnsDraftState(config),
) {
    val spacing = MaterialTheme.spacing
    val mode = draft.mode
    val transport = draft.transport
    val servers = draft.servers
    val bootstrap = draft.bootstrap
    val transports = directTransports(mode)
    val requiredBootstrapHosts = remember(mode, transport, servers) {
        DirectDnsInput.requiredBootstrapHosts(mode, transport, servers)
    }
    val validation = remember(mode, transport, servers, bootstrap) {
        DirectDnsInput.validate(mode, transport, servers, bootstrap)
    }
    val changed = draft.isDirty
    val focus = LocalFocusManager.current

    RoutingCard(modifier) {
        CardHeader(
            title = stringResource(R.string.routing_direct_dns_title),
            subtitle = stringResource(R.string.routing_direct_dns_hint),
        )
        DropdownRow(
            title = stringResource(R.string.routing_dns_provider_title),
            value = mode.shortLabel(),
            selected = mode,
            options = DnsMode.entries,
            renderLabel = { it.label() },
            onPick = { picked ->
                val nextTransport = if (transport in directTransports(picked)) {
                    transport
                } else if (picked == DnsMode.System) {
                    DnsTransport.Tcp
                } else {
                    directTransports(picked).last()
                }
                if (picked != DnsMode.Custom) {
                    focus.clearFocus()
                    draft.commit(picked, nextTransport, config.directCustomDns, config.directDnsBootstrap)
                    onSave(picked, nextTransport, config.directCustomDns, config.directDnsBootstrap)
                } else {
                    draft.mode = picked
                    draft.transport = nextTransport
                }
            },
        )
        DropdownRow(
            title = stringResource(R.string.routing_dns_transport_title),
            value = transport.label(),
            selected = transport,
            subtitle = if (mode == DnsMode.System) {
                stringResource(R.string.routing_dns_transport_system_hint)
            } else {
                null
            },
            options = transports,
            renderLabel = { it.label() },
            onPick = { pickedTransport ->
                if (mode != DnsMode.Custom) {
                    focus.clearFocus()
                    draft.commit(mode, pickedTransport, config.directCustomDns, config.directDnsBootstrap)
                    onSave(mode, pickedTransport, config.directCustomDns, config.directDnsBootstrap)
                } else {
                    draft.transport = pickedTransport
                }
            },
        )
        AnimatedVisibility(visible = mode == DnsMode.Custom) {
            Column(
                modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                val showErrors = changed || validation !is DirectDnsValidation.Valid
                val serverError = if (showErrors) {
                    when (validation) {
                        DirectDnsValidation.EmptyServers ->
                            stringResource(R.string.routing_direct_dns_error_empty)

                        is DirectDnsValidation.InvalidServer ->
                            stringResource(R.string.routing_direct_dns_error_server, validation.raw)

                        else -> null
                    }
                } else {
                    null
                }

                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = servers,
                    onValueChange = { draft.servers = it },
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(stringResource(R.string.routing_dns_custom_label)) },
                    placeholder = { Text(transport.placeholder()) },
                    supportingText = { Text(serverError ?: transport.hint()) },
                    isError = serverError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 4,
                )

                AnimatedVisibility(visible = requiredBootstrapHosts.isNotEmpty()) {
                    val bootstrapError = if (showErrors) {
                        when (validation) {
                            DirectDnsValidation.InvalidBootstrapFormat ->
                                stringResource(R.string.routing_direct_dns_error_bootstrap_format)

                            is DirectDnsValidation.DuplicateBootstrapHost ->
                                stringResource(
                                    R.string.routing_direct_dns_error_bootstrap_duplicate,
                                    validation.host,
                                )

                            is DirectDnsValidation.MissingBootstrap ->
                                stringResource(
                                    R.string.routing_direct_dns_error_bootstrap_missing,
                                    validation.host,
                                )

                            is DirectDnsValidation.InvalidBootstrapIp ->
                                stringResource(
                                    R.string.routing_direct_dns_error_bootstrap_ip,
                                    validation.host,
                                    validation.rawIp,
                                )

                            else -> null
                        }
                    } else {
                        null
                    }
                    val placeholderHost = requiredBootstrapHosts.firstOrNull() ?: "dns.example"
                    @Suppress("DEPRECATION")
                    OutlinedTextField(
                        value = bootstrap,
                        onValueChange = { draft.bootstrap = it },
                        shape = MaterialTheme.shapes.medium,
                        label = { Text(stringResource(R.string.routing_direct_dns_bootstrap_label)) },
                        placeholder = { Text("$placeholderHost=192.0.2.1") },
                        supportingText = {
                            Text(
                                bootstrapError ?: stringResource(
                                    R.string.routing_direct_dns_bootstrap_needed,
                                    requiredBootstrapHosts.joinToString(", "),
                                ),
                            )
                        },
                        isError = bootstrapError != null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            autoCorrectEnabled = false,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 1,
                        maxLines = 4,
                    )
                }

                AnimatedVisibility(visible = changed) {
                    val validConfig = (validation as? DirectDnsValidation.Valid)?.config
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            enabled = validConfig != null,
                            onClick = {
                                val valid = validConfig ?: return@Button
                                focus.clearFocus()
                                draft.commit(mode, transport, valid.servers, valid.bootstrap)
                                onSave(mode, transport, valid.servers, valid.bootstrap)
                            },
                        ) {
                            Text(stringResource(R.string.action_save))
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

private fun directTransports(mode: DnsMode): List<DnsTransport> =
    DnsPresets.supportedTransports(mode).filter {
        when (it) {
            DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https -> true
            else -> false
        }
    }
