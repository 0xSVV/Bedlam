package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsPresets
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.hysteria.api.DnsTransport

@Stable
internal class RemoteDnsDraftState(
    initialMode: DnsMode,
    initialTransport: DnsTransport,
    initialServers: String,
    persistedMode: DnsMode = initialMode,
    persistedTransport: DnsTransport = initialTransport,
    persistedServers: String = initialServers,
) {
    private data class PendingSave(
        val submittedMode: DnsMode,
        val submittedTransport: DnsTransport,
        val submittedServers: String,
        val canonicalMode: DnsMode,
        val canonicalTransport: DnsTransport,
        val canonicalServers: String,
    )

    var mode: DnsMode by mutableStateOf(initialMode)
    var transport: DnsTransport by mutableStateOf(initialTransport)
    var servers: String by mutableStateOf(initialServers)

    internal var baselineMode: DnsMode by mutableStateOf(persistedMode)
        private set
    internal var baselineTransport: DnsTransport by mutableStateOf(persistedTransport)
        private set
    internal var baselineServers: String by mutableStateOf(persistedServers)
        private set

    private var pendingSave: PendingSave? = null
    private var lastSaveRevision: Long = 0L

    val isDirty: Boolean
        get() = mode != baselineMode ||
            DnsPresets.effectiveTransport(mode, transport) !=
            DnsPresets.effectiveTransport(baselineMode, baselineTransport) ||
            (mode == DnsMode.Custom && servers != baselineServers)

    fun markPendingSave(
        canonicalMode: DnsMode,
        canonicalTransport: DnsTransport,
        canonicalServers: String,
    ) {
        pendingSave = PendingSave(
            submittedMode = mode,
            submittedTransport = DnsPresets.effectiveTransport(mode, transport),
            submittedServers = servers,
            canonicalMode = canonicalMode,
            canonicalTransport = DnsPresets.effectiveTransport(canonicalMode, canonicalTransport),
            canonicalServers = canonicalServers,
        )
    }

    fun syncWithPersisted(
        persistedMode: DnsMode,
        persistedTransport: DnsTransport,
        persistedServers: String,
        saveRevision: Long = lastSaveRevision,
    ) {
        val effectivePersistedTransport = DnsPresets.effectiveTransport(persistedMode, persistedTransport)
        val persistedChanged = persistedMode != baselineMode ||
            effectivePersistedTransport != DnsPresets.effectiveTransport(baselineMode, baselineTransport) ||
            persistedServers != baselineServers
        val revisionChanged = saveRevision != lastSaveRevision
        if (!persistedChanged && !revisionChanged) {
            return
        }
        lastSaveRevision = saveRevision

        val pending = pendingSave
        val acknowledgedPending = pending != null &&
            persistedMode == pending.canonicalMode &&
            effectivePersistedTransport == pending.canonicalTransport &&
            (persistedMode != DnsMode.Custom || persistedServers == pending.canonicalServers)

        val wasClean = !isDirty
        val matchesDraftExactly = persistedMode == mode &&
            effectivePersistedTransport == DnsPresets.effectiveTransport(mode, transport) &&
            (mode != DnsMode.Custom || persistedServers == servers)

        baselineMode = persistedMode
        baselineTransport = effectivePersistedTransport
        baselineServers = persistedServers

        if (acknowledgedPending) {
            pendingSave = null
            val draftStillMatchesSubmission = mode == pending.submittedMode &&
                DnsPresets.effectiveTransport(mode, transport) == pending.submittedTransport &&
                servers == pending.submittedServers
            if (draftStillMatchesSubmission) {
                mode = persistedMode
                transport = effectivePersistedTransport
                if (persistedMode == DnsMode.Custom) {
                    servers = persistedServers
                }
            }
            return
        }

        if (wasClean || matchesDraftExactly) {
            mode = persistedMode
            transport = effectivePersistedTransport
            if (mode == DnsMode.Custom || wasClean) {
                servers = persistedServers
            }
        }
    }

    fun reset() {
        pendingSave = null
        mode = baselineMode
        transport = baselineTransport
        servers = baselineServers
    }

    companion object {
        fun formatServers(servers: List<String>): String = servers.joinToString("\n")

        val Saver = listSaver<RemoteDnsDraftState, String>(
            save = {
                listOf(
                    it.mode.name,
                    it.transport.name,
                    it.servers,
                    it.baselineMode.name,
                    it.baselineTransport.name,
                    it.baselineServers,
                )
            },
            restore = { saved ->
                RemoteDnsDraftState(
                    initialMode = DnsMode.valueOf(saved[0]),
                    initialTransport = DnsTransport.valueOf(saved[1]),
                    initialServers = saved[2],
                    persistedMode = DnsMode.valueOf(saved[3]),
                    persistedTransport = DnsTransport.valueOf(saved[4]),
                    persistedServers = saved[5],
                )
            },
        )
    }
}

@Composable
internal fun rememberRemoteDnsDraftState(
    dnsMode: DnsMode,
    dnsTransport: DnsTransport,
    customDns: List<String>,
    saveRevision: Long = 0L,
): RemoteDnsDraftState {
    val effectiveTransport = DnsPresets.effectiveTransport(dnsMode, dnsTransport)
    val persistedServers = RemoteDnsDraftState.formatServers(customDns)
    val state = rememberSaveable(saver = RemoteDnsDraftState.Saver) {
        RemoteDnsDraftState(
            initialMode = dnsMode,
            initialTransport = effectiveTransport,
            initialServers = persistedServers,
        )
    }
    SideEffect {
        state.syncWithPersisted(dnsMode, effectiveTransport, persistedServers, saveRevision)
    }
    return state
}

@Stable
internal class DirectDnsDraftState(
    initialMode: DnsMode,
    initialTransport: DnsTransport,
    initialServers: String,
    initialBootstrap: String,
    persistedMode: DnsMode = initialMode,
    persistedTransport: DnsTransport = initialTransport,
    persistedServers: String = initialServers,
    persistedBootstrap: String = initialBootstrap,
) {
    private data class PendingSave(
        val submittedMode: DnsMode,
        val submittedTransport: DnsTransport,
        val submittedServers: String,
        val submittedBootstrap: String,
        val canonicalMode: DnsMode,
        val canonicalTransport: DnsTransport,
        val canonicalServers: String,
        val canonicalBootstrap: String,
    )

    var mode: DnsMode by mutableStateOf(initialMode)
    var transport: DnsTransport by mutableStateOf(initialTransport)
    var servers: String by mutableStateOf(initialServers)
    var bootstrap: String by mutableStateOf(initialBootstrap)

    internal var baselineMode: DnsMode by mutableStateOf(persistedMode)
        private set
    internal var baselineTransport: DnsTransport by mutableStateOf(persistedTransport)
        private set
    internal var baselineServers: String by mutableStateOf(persistedServers)
        private set
    internal var baselineBootstrap: String by mutableStateOf(persistedBootstrap)
        private set

    private var pendingSave: PendingSave? = null
    private var lastSaveRevision: Long = 0L

    val isDirty: Boolean
        get() = mode != baselineMode ||
            transport != baselineTransport ||
            (mode == DnsMode.Custom && (servers != baselineServers || bootstrap != baselineBootstrap))

    fun markPendingSave(
        canonicalMode: DnsMode,
        canonicalTransport: DnsTransport,
        canonicalServers: String,
        canonicalBootstrap: String,
    ) {
        pendingSave = PendingSave(
            submittedMode = mode,
            submittedTransport = transport,
            submittedServers = servers,
            submittedBootstrap = bootstrap,
            canonicalMode = canonicalMode,
            canonicalTransport = canonicalTransport,
            canonicalServers = canonicalServers,
            canonicalBootstrap = canonicalBootstrap,
        )
    }

    fun syncWithPersisted(
        persistedMode: DnsMode,
        persistedTransport: DnsTransport,
        persistedServers: String,
        persistedBootstrap: String,
        saveRevision: Long = lastSaveRevision,
    ) {
        val persistedChanged = persistedMode != baselineMode ||
            persistedTransport != baselineTransport ||
            persistedServers != baselineServers ||
            persistedBootstrap != baselineBootstrap
        val revisionChanged = saveRevision != lastSaveRevision
        if (!persistedChanged && !revisionChanged) {
            return
        }
        lastSaveRevision = saveRevision

        val pending = pendingSave
        val acknowledgedPending = pending != null &&
            persistedMode == pending.canonicalMode &&
            persistedTransport == pending.canonicalTransport &&
            (persistedMode != DnsMode.Custom ||
                (persistedServers == pending.canonicalServers &&
                    persistedBootstrap == pending.canonicalBootstrap))

        val wasClean = !isDirty
        val matchesDraftExactly = persistedMode == mode &&
            persistedTransport == transport &&
            (mode != DnsMode.Custom || (persistedServers == servers && persistedBootstrap == bootstrap))

        baselineMode = persistedMode
        baselineTransport = persistedTransport
        baselineServers = persistedServers
        baselineBootstrap = persistedBootstrap

        if (acknowledgedPending) {
            pendingSave = null
            val draftStillMatchesSubmission = mode == pending.submittedMode &&
                transport == pending.submittedTransport &&
                servers == pending.submittedServers &&
                bootstrap == pending.submittedBootstrap
            if (draftStillMatchesSubmission) {
                mode = persistedMode
                transport = persistedTransport
                if (persistedMode == DnsMode.Custom) {
                    servers = persistedServers
                    bootstrap = persistedBootstrap
                }
            }
            return
        }

        if (wasClean || matchesDraftExactly) {
            mode = persistedMode
            transport = persistedTransport
            if (mode == DnsMode.Custom || wasClean) {
                servers = persistedServers
                bootstrap = persistedBootstrap
            }
        }
    }

    fun reset() {
        pendingSave = null
        mode = baselineMode
        transport = baselineTransport
        servers = baselineServers
        bootstrap = baselineBootstrap
    }

    companion object {
        fun formatServers(servers: List<String>): String = servers.joinToString("\n")

        fun formatBootstrap(bootstrap: Map<String, List<String>>): String =
            bootstrap.entries.joinToString("\n") { (host, ips) ->
                "$host=${ips.joinToString(", ")}"
            }

        val Saver = listSaver<DirectDnsDraftState, String>(
            save = {
                listOf(
                    it.mode.name,
                    it.transport.name,
                    it.servers,
                    it.bootstrap,
                    it.baselineMode.name,
                    it.baselineTransport.name,
                    it.baselineServers,
                    it.baselineBootstrap,
                )
            },
            restore = { saved ->
                DirectDnsDraftState(
                    initialMode = DnsMode.valueOf(saved[0]),
                    initialTransport = DnsTransport.valueOf(saved[1]),
                    initialServers = saved[2],
                    initialBootstrap = saved[3],
                    persistedMode = DnsMode.valueOf(saved[4]),
                    persistedTransport = DnsTransport.valueOf(saved[5]),
                    persistedServers = saved[6],
                    persistedBootstrap = saved[7],
                )
            },
        )
    }
}

@Composable
internal fun rememberDirectDnsDraftState(
    config: RoutingConfig,
    saveRevision: Long = 0L,
): DirectDnsDraftState {
    val persistedServers = DirectDnsDraftState.formatServers(config.directCustomDns)
    val persistedBootstrap = DirectDnsDraftState.formatBootstrap(config.directDnsBootstrap)
    val state = rememberSaveable(saver = DirectDnsDraftState.Saver) {
        DirectDnsDraftState(
            initialMode = config.directDnsMode,
            initialTransport = config.directDnsTransport,
            initialServers = persistedServers,
            initialBootstrap = persistedBootstrap,
        )
    }
    SideEffect {
        state.syncWithPersisted(
            persistedMode = config.directDnsMode,
            persistedTransport = config.directDnsTransport,
            persistedServers = persistedServers,
            persistedBootstrap = persistedBootstrap,
            saveRevision = saveRevision,
        )
    }
    return state
}
