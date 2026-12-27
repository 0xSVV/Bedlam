package ru.shapovalov.bedlam.feature.profileconfig.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.isRealmAddress
import ru.shapovalov.hysteria.config.BandwidthOptions
import ru.shapovalov.hysteria.config.BehaviorOptions
import ru.shapovalov.hysteria.config.CongestionOptions
import ru.shapovalov.hysteria.config.ObfuscationOptions
import ru.shapovalov.hysteria.config.QuicOptions
import ru.shapovalov.hysteria.config.QuicTimerDefaults
import ru.shapovalov.hysteria.config.RealmOptions
import ru.shapovalov.hysteria.config.ServerCredentials
import ru.shapovalov.hysteria.config.TlsOptions
import ru.shapovalov.hysteria.config.TransportOptions
import ru.shapovalov.hysteria.config.defaultBandwidthOptions
import ru.shapovalov.hysteria.config.defaultBehaviorOptions
import ru.shapovalov.hysteria.config.defaultCongestionOptions
import ru.shapovalov.hysteria.config.defaultQuicOptions
import ru.shapovalov.hysteria.config.defaultTransportOptions

@Composable
internal fun ProfileSection(
    name: String,
    editMode: Boolean,
    onNameChanged: (String) -> Unit,
) {
    val nameMissing = editMode && name.isBlank()
    SectionCard(title = stringResource(R.string.profile_config_section_profile)) {
        TextFieldRow(
            label = "name",
            value = name,
            editMode = editMode,
            showDivider = false,
            isError = nameMissing,
            errorMessage = if (nameMissing) stringResource(R.string.profile_config_name_required) else null,
            autoCorrectEnabled = true,
            onChange = onNameChanged,
        )
    }
}

@Composable
internal fun ServerSection(
    server: ServerCredentials,
    editMode: Boolean,
    onServerChanged: (ServerCredentials) -> Unit,
) {
    // Keep the same editor while typing a new scheme so the IME retains focus.
    val secretAddress = remember(
        editMode,
        LocalProfileEditorResetGeneration.current,
        server.address.takeUnless { editMode },
    ) {
        isRealmAddress(server.address.trim().lowercase())
    }
    SectionCard(title = stringResource(R.string.profile_config_section_server)) {
        TextFieldRow(
            label = "address",
            value = server.address,
            secret = secretAddress,
            editMode = editMode,
            onChange = { onServerChanged(server.copy(address = it)) },
        )
        TextFieldRow(
            label = "auth",
            value = server.auth,
            editMode = editMode,
            caution = stringResource(R.string.profile_config_caution_auth),
            showDivider = false,
            secret = true,
            onChange = { onServerChanged(server.copy(auth = it)) },
        )
    }
}

@Composable
internal fun TlsSection(
    tls: TlsOptions,
    editMode: Boolean,
    onTlsChanged: (TlsOptions) -> Unit,
) {
    SectionCard(title = stringResource(R.string.profile_config_section_tls)) {
        TextFieldRow(
            label = "tlsSni",
            value = tls.tlsSni,
            editMode = editMode,
            onChange = { onTlsChanged(tls.copy(tlsSni = it)) },
        )
        SwitchRow(
            label = "tlsInsecure",
            value = tls.tlsInsecure,
            editMode = editMode,
            caution = stringResource(R.string.profile_config_caution_tls_insecure),
            onChange = { onTlsChanged(tls.copy(tlsInsecure = it)) },
        )
        TextFieldRow(
            label = "tlsPinSHA256",
            value = tls.tlsPinSHA256,
            editMode = editMode,
            caution = stringResource(R.string.profile_config_caution_tls_pin),
            onChange = { onTlsChanged(tls.copy(tlsPinSHA256 = it)) },
        )
        TextFieldRow(
            label = "tlsCa",
            value = tls.tlsCa,
            editMode = editMode,
            singleLine = false,
            caution = stringResource(R.string.profile_config_caution_tls_ca),
            onChange = { onTlsChanged(tls.copy(tlsCa = it)) },
        )
        TextFieldRow(
            label = "tlsClientCert",
            value = tls.tlsClientCert,
            editMode = editMode,
            singleLine = false,
            caution = stringResource(R.string.profile_config_caution_tls_client),
            onChange = { onTlsChanged(tls.copy(tlsClientCert = it)) },
        )
        TextFieldRow(
            label = "tlsClientKey",
            value = tls.tlsClientKey,
            editMode = editMode,
            singleLine = false,
            caution = stringResource(R.string.profile_config_caution_tls_client),
            secret = true,
            onChange = { onTlsChanged(tls.copy(tlsClientKey = it)) },
        )
        TextFieldRow(
            label = "ech",
            value = tls.ech,
            editMode = editMode,
            singleLine = false,
            caution = stringResource(R.string.profile_config_caution_tls_ech),
            showDivider = false,
            onChange = { onTlsChanged(tls.copy(ech = it)) },
        )
    }
}

@Composable
internal fun ObfuscationSection(
    obfuscation: ObfuscationOptions?,
    editMode: Boolean,
    onObfuscationChanged: (ObfuscationOptions) -> Unit,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    val obfs = obfuscation ?: ObfuscationOptions("", "")
    val caution = stringResource(R.string.profile_config_caution_obfs)
    val isGecko = obfs.obfuscationType.equals("gecko", ignoreCase = true)
    SectionCard(
        title = stringResource(R.string.profile_config_section_obfuscation),
        caution = caution.takeIf { editMode },
    ) {
        TextFieldRow(
            label = "obfuscationType",
            value = obfs.obfuscationType,
            editMode = editMode,
            onChange = { onObfuscationChanged(obfs.copy(obfuscationType = it)) },
        )
        TextFieldRow(
            label = "obfuscationPassword",
            value = obfs.obfuscationPassword,
            editMode = editMode,
            showDivider = isGecko,
            secret = true,
            onChange = { onObfuscationChanged(obfs.copy(obfuscationPassword = it)) },
        )
        AnimatedVisibility(visible = isGecko) {
            Column {
                IntFieldRow(
                    label = "geckoMinPacketSize",
                    value = obfs.geckoMinPacketSize,
                    editMode = editMode,
                    onChange = { onObfuscationChanged(obfs.copy(geckoMinPacketSize = it)) },
                    onValidityChanged = onNumericValidityChanged,
                )
                IntFieldRow(
                    label = "geckoMaxPacketSize",
                    value = obfs.geckoMaxPacketSize,
                    editMode = editMode,
                    showDivider = false,
                    onChange = { onObfuscationChanged(obfs.copy(geckoMaxPacketSize = it)) },
                    onValidityChanged = onNumericValidityChanged,
                )
            }
        }
    }
}

@Composable
internal fun RealmSection(
    realmOptions: RealmOptions?,
    editMode: Boolean,
    onRealmChanged: (RealmOptions) -> Unit,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    val realm = realmOptions ?: RealmOptions()
    val caution = stringResource(R.string.profile_config_caution_realm)
    SectionCard(
        title = stringResource(R.string.profile_config_section_realm),
        caution = caution.takeIf { editMode },
    ) {
        ListFieldRow(
            label = "stunServers",
            values = realm.stunServers,
            editMode = editMode,
            onChange = { servers -> onRealmChanged(realm.copy(stunServers = servers)) },
        )
        IntFieldRow(
            label = "stunTimeoutMs",
            value = realm.stunTimeoutMs,
            editMode = editMode,
            onChange = { onRealmChanged(realm.copy(stunTimeoutMs = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        IntFieldRow(
            label = "punchTimeoutMs",
            value = realm.punchTimeoutMs,
            editMode = editMode,
            onChange = { onRealmChanged(realm.copy(punchTimeoutMs = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        SwitchRow(
            label = "insecure",
            value = realm.insecure,
            editMode = editMode,
            showDivider = false,
            onChange = { onRealmChanged(realm.copy(insecure = it)) },
        )
    }
}

@Composable
internal fun QuicSection(
    quicOptions: QuicOptions?,
    editMode: Boolean,
    onQuicChanged: (QuicOptions) -> Unit,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    val quic = quicOptions ?: defaultQuicOptions
    val caution = stringResource(R.string.profile_config_caution_quic)
    SectionCard(
        title = stringResource(R.string.profile_config_section_quic),
        caution = caution.takeIf { editMode },
    ) {
        LongFieldRow(
            label = "initStreamReceiveWindow",
            value = quic.initStreamReceiveWindow,
            editMode = editMode,
            onChange = { onQuicChanged(quic.copy(initStreamReceiveWindow = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        LongFieldRow(
            label = "maxStreamReceiveWindow",
            value = quic.maxStreamReceiveWindow,
            editMode = editMode,
            onChange = { onQuicChanged(quic.copy(maxStreamReceiveWindow = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        LongFieldRow(
            label = "initConnReceiveWindow",
            value = quic.initConnReceiveWindow,
            editMode = editMode,
            onChange = { onQuicChanged(quic.copy(initConnReceiveWindow = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        LongFieldRow(
            label = "maxConnReceiveWindow",
            value = quic.maxConnReceiveWindow,
            editMode = editMode,
            onChange = { onQuicChanged(quic.copy(maxConnReceiveWindow = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        IntFieldRow(
            label = "maxIdleTimeoutSec",
            value = quic.maxIdleTimeoutSec,
            editMode = editMode,
            caution = stringResource(
                R.string.profile_config_hint_quic_idle,
                QuicTimerDefaults.MAX_IDLE_TIMEOUT_SEC,
            ),
            zeroLabel = stringResource(
                R.string.profile_config_value_default_seconds,
                QuicTimerDefaults.MAX_IDLE_TIMEOUT_SEC,
            ),
            onChange = { onQuicChanged(quic.copy(maxIdleTimeoutSec = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        IntFieldRow(
            label = "keepAlivePeriodSec",
            value = quic.keepAlivePeriodSec,
            editMode = editMode,
            caution = stringResource(
                R.string.profile_config_hint_quic_keepalive,
                QuicTimerDefaults.KEEP_ALIVE_PERIOD_SEC,
            ),
            zeroLabel = stringResource(
                R.string.profile_config_value_default_seconds,
                QuicTimerDefaults.KEEP_ALIVE_PERIOD_SEC,
            ),
            onChange = { onQuicChanged(quic.copy(keepAlivePeriodSec = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        SwitchRow(
            label = "disablePathMTUDiscovery",
            value = quic.disablePathMTUDiscovery,
            editMode = editMode,
            onChange = { onQuicChanged(quic.copy(disablePathMTUDiscovery = it)) },
        )
        SwitchRow(
            label = "disableChromeParrot",
            value = quic.disableChromeParrot,
            editMode = editMode,
            onChange = { onQuicChanged(quic.copy(disableChromeParrot = it)) },
        )
        SwitchRow(
            label = "disableGso",
            value = quic.disableGso,
            editMode = editMode,
            showDivider = false,
            onChange = { onQuicChanged(quic.copy(disableGso = it)) },
        )
    }
}

@Composable
internal fun CongestionSection(
    congestionOptions: CongestionOptions?,
    editMode: Boolean,
    onCongestionChanged: (CongestionOptions) -> Unit,
) {
    val congestion = congestionOptions ?: defaultCongestionOptions
    val caution = stringResource(R.string.profile_config_caution_congestion)
    SectionCard(
        title = stringResource(R.string.profile_config_section_congestion),
        caution = caution.takeIf { editMode },
    ) {
        TextFieldRow(
            label = "congestionType",
            value = congestion.congestionType,
            editMode = editMode,
            onChange = { onCongestionChanged(congestion.copy(congestionType = it)) },
        )
        TextFieldRow(
            label = "bbrProfile",
            value = congestion.bbrProfile,
            editMode = editMode,
            showDivider = false,
            onChange = { onCongestionChanged(congestion.copy(bbrProfile = it)) },
        )
    }
}

@Composable
internal fun BandwidthSection(
    bandwidthOptions: BandwidthOptions?,
    editMode: Boolean,
    onBandwidthChanged: (BandwidthOptions) -> Unit,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    val bandwidth = bandwidthOptions ?: defaultBandwidthOptions
    val caution = stringResource(R.string.profile_config_caution_bandwidth)
    SectionCard(
        title = stringResource(R.string.profile_config_section_bandwidth),
        caution = caution.takeIf { editMode },
    ) {
        IntFieldRow(
            label = "maxTxMbps",
            value = bandwidth.maxTxMbps,
            editMode = editMode,
            onChange = { onBandwidthChanged(bandwidth.copy(maxTxMbps = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        IntFieldRow(
            label = "maxRxMbps",
            value = bandwidth.maxRxMbps,
            editMode = editMode,
            onChange = { onBandwidthChanged(bandwidth.copy(maxRxMbps = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        SwitchRow(
            label = "disableLossCompensation",
            value = bandwidth.disableLossCompensation,
            editMode = editMode,
            showDivider = false,
            onChange = { onBandwidthChanged(bandwidth.copy(disableLossCompensation = it)) },
        )
    }
}

@Composable
internal fun TransportSection(
    transportOptions: TransportOptions?,
    editMode: Boolean,
    onTransportChanged: (TransportOptions) -> Unit,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    val transport = transportOptions ?: defaultTransportOptions
    val caution = stringResource(R.string.profile_config_caution_hop)
    SectionCard(
        title = stringResource(R.string.profile_config_section_transport),
        caution = caution.takeIf { editMode },
    ) {
        IntFieldRow(
            label = "hopIntervalSec",
            value = transport.hopIntervalSec,
            editMode = editMode,
            onChange = { onTransportChanged(transport.copy(hopIntervalSec = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        IntFieldRow(
            label = "minHopIntervalSec",
            value = transport.minHopIntervalSec,
            editMode = editMode,
            onChange = { onTransportChanged(transport.copy(minHopIntervalSec = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
        IntFieldRow(
            label = "maxHopIntervalSec",
            value = transport.maxHopIntervalSec,
            editMode = editMode,
            showDivider = false,
            onChange = { onTransportChanged(transport.copy(maxHopIntervalSec = it)) },
            onValidityChanged = onNumericValidityChanged,
        )
    }
}

@Composable
internal fun BehaviorSection(
    behaviorOptions: BehaviorOptions?,
    editMode: Boolean,
    onBehaviorChanged: (BehaviorOptions) -> Unit,
) {
    val behavior = behaviorOptions ?: defaultBehaviorOptions
    SectionCard(title = stringResource(R.string.profile_config_section_behavior)) {
        SwitchRow(
            label = "fastOpen",
            value = behavior.fastOpen,
            editMode = editMode,
            onChange = { onBehaviorChanged(behavior.copy(fastOpen = it)) },
        )
        SwitchRow(
            label = "lazy",
            value = behavior.lazy,
            editMode = editMode,
            showDivider = false,
            onChange = { onBehaviorChanged(behavior.copy(lazy = it)) },
        )
    }
}
