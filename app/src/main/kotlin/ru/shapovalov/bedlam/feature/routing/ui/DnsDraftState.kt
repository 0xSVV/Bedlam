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
    var mode: DnsMode by mutableStateOf(initialMode)
    var transport: DnsTransport by mutableStateOf(initialTransport)
    var servers: String by mutableStateOf(initialServers)

    internal var baselineMode: DnsMode by mutableStateOf(persistedMode)
        private set
    internal var baselineTransport: DnsTransport by mutableStateOf(persistedTransport)
        private set
    internal var baselineServers: String by mutableStateOf(persistedServers)
        private set

    val isDirty: Boolean
        get() = mode != baselineMode || transport != baselineTransport || servers != baselineServers

    fun syncWithPersisted(
        persistedMode: DnsMode,
        persistedTransport: DnsTransport,
        persistedServers: String,
    ) {
        if (persistedMode == baselineMode &&
            persistedTransport == baselineTransport &&
            persistedServers == baselineServers
        ) {
            return
        }
        val wasClean = !isDirty
        baselineMode = persistedMode
        baselineTransport = persistedTransport
        baselineServers = persistedServers
        if (wasClean) {
            mode = persistedMode
            transport = persistedTransport
            servers = persistedServers
        }
    }

    fun commit(
        savedMode: DnsMode,
        savedTransport: DnsTransport,
        savedServers: List<String>,
    ) {
        val text = formatServers(savedServers)
        baselineMode = savedMode
        baselineTransport = savedTransport
        baselineServers = text
        mode = savedMode
        transport = savedTransport
        servers = text
    }

    fun reset() {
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
        state.syncWithPersisted(dnsMode, effectiveTransport, persistedServers)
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

    val isDirty: Boolean
        get() = mode != baselineMode ||
            transport != baselineTransport ||
            servers != baselineServers ||
            bootstrap != baselineBootstrap

    fun syncWithPersisted(
        persistedMode: DnsMode,
        persistedTransport: DnsTransport,
        persistedServers: String,
        persistedBootstrap: String,
    ) {
        if (persistedMode == baselineMode &&
            persistedTransport == baselineTransport &&
            persistedServers == baselineServers &&
            persistedBootstrap == baselineBootstrap
        ) {
            return
        }
        val wasClean = !isDirty
        baselineMode = persistedMode
        baselineTransport = persistedTransport
        baselineServers = persistedServers
        baselineBootstrap = persistedBootstrap
        if (wasClean) {
            mode = persistedMode
            transport = persistedTransport
            servers = persistedServers
            bootstrap = persistedBootstrap
        }
    }

    fun commit(
        savedMode: DnsMode,
        savedTransport: DnsTransport,
        savedServers: List<String>,
        savedBootstrap: Map<String, List<String>>,
    ) {
        val serversText = formatServers(savedServers)
        val bootstrapText = formatBootstrap(savedBootstrap)
        baselineMode = savedMode
        baselineTransport = savedTransport
        baselineServers = serversText
        baselineBootstrap = bootstrapText
        mode = savedMode
        transport = savedTransport
        servers = serversText
        bootstrap = bootstrapText
    }

    fun reset() {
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
internal fun rememberDirectDnsDraftState(config: RoutingConfig): DirectDnsDraftState {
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
        )
    }
    return state
}
