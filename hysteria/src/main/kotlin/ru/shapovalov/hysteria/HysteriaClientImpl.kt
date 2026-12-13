package ru.shapovalov.hysteria

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.shapovalov.hysteria.api.ConnectionInfo
import ru.shapovalov.hysteria.api.DiagnosticResult
import ru.shapovalov.hysteria.api.DirectDnsConfig
import ru.shapovalov.hysteria.api.DisconnectReason
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.api.HysteriaClient.LogEntry
import ru.shapovalov.hysteria.api.HysteriaClient.LogLevel
import ru.shapovalov.hysteria.api.TunConfig
import ru.shapovalov.hysteria.api.sanitizeEndpointLabels
import ru.shapovalov.hysteria.api.serverDisplayAddress
import ru.shapovalov.hysteria.api.toWireJson
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.toJson
import ru.shapovalov.hysteria.config.toWireJson
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HysteriaClientImpl internal constructor(
    private val bridge: NativeHysteriaBridge,
    private val logSink: NativeLogSink,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : HysteriaClient {

    constructor() : this(GolibNativeBridge, DefaultLogSink, Dispatchers.IO)

    init {
        logSink.attach()
    }

    private val _state = MutableStateFlow<ConnectionState>(
        ConnectionState.Disconnected(DisconnectReason.NEVER_STARTED)
    )
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    @Volatile
    private var session: NativeSession? = null
    private var openingSession: NativeSession? = null
    private var sessionConfig: HysteriaConfig? = null
    private val sessionLock = Mutex()
    private val lifecycleLock = Any()
    private val liveGeneration = AtomicLong(0)
    private val connectionSequence = AtomicLong(0)

    private var serverAddress: String = ""
    private var tunReady: Boolean = false
    private var sessionStartMillis: Long = 0L
    private var sessionStartElapsedRealtime: Long = 0L

    private var pendingConnect: ConnectionInfo? = null
    private val cleanupScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    override suspend fun start(
        config: HysteriaConfig,
        tunConfig: TunConfig,
        protector: HysteriaClient.SocketProtector,
        tun: HysteriaClient.TunFactory,
        flowFilter: HysteriaClient.TcpFlowFilter?,
    ) {
        val generation = sessionLock.withLock {
            synchronized(lifecycleLock) {
                requireNotStarted()
                beginConnecting(config)
                liveGeneration.incrementAndGet()
            }
        }
        try {
            val s = withContext(ioDispatcher) {
                val prepared = prepareSession(config, tunConfig, protector, generation)
                val retained = synchronized(lifecycleLock) {
                    if (liveGeneration.get() != generation) {
                        false
                    } else {
                        openingSession = prepared
                        true
                    }
                }
                if (!retained) {
                    closeNativeSession(prepared)
                    throw CancellationException("client shut down during start")
                }
                prepared
            }
            s.connectCancellable()
            sessionLock.withLock {
                coroutineContext.ensureActive()
                if (liveGeneration.get() != generation) {
                    throw CancellationException("client shut down during start")
                }
                withContext(ioDispatcher) {
                    if (flowFilter != null) {
                        s.setTCPFlowFilter { source, sourcePort, destination, destinationPort ->
                            flowFilter.allow(source, sourcePort, destination, destinationPort)
                        }
                    }
                    val published = synchronized(lifecycleLock) {
                        if (liveGeneration.get() == generation) {
                            openingSession = null
                            session = s
                            sessionConfig = config
                            true
                        } else {
                            false
                        }
                    }
                    if (!published) {
                        throw CancellationException("client shut down during start")
                    }
                    coroutineContext.ensureActive()
                    s.setDNSCacheEnabled(tunConfig.dnsCacheEnabled)
                    attachTun(s, tunConfig, tun, generation = generation, replacing = false)
                }
                markTunReady(generation)
            }
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                sessionLock.withLock {
                    abortStart(generation, e)
                }
            }
            throw e
        }
    }

    private fun requireNotStarted() {
        when (val current = _state.value) {
            is ConnectionState.Connecting,
            is ConnectionState.Connected,
            is ConnectionState.Reconnecting -> throw IllegalStateException("client already $current")

            is ConnectionState.Disconnected, is ConnectionState.Error -> Unit
        }
        if (session != null || openingSession != null) throw IllegalStateException("session already exists")
    }

    private fun beginConnecting(config: HysteriaConfig) {
        _state.value = ConnectionState.Connecting
        serverAddress = serverDisplayAddress(config.server.address)
        tunReady = false
        sessionStartMillis = 0L
        sessionStartElapsedRealtime = 0L
        pendingConnect = null
    }

    private fun prepareSession(
        config: HysteriaConfig,
        tunConfig: TunConfig,
        protector: HysteriaClient.SocketProtector,
        generation: Long,
    ): NativeSession = bridge.prepareSession(
        config.toJson(),
        tunConfig.directDns.toWireJson(),
        protector,
        sessionEventHandler(generation),
    )

    private suspend fun NativeSession.connectCancellable(): Unit = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        ioDispatcher.dispatch(continuation.context) {
            try {
                connect()
                continuation.resume(Unit)
            } catch (e: Exception) {
                continuation.resumeWithException(e)
            }
        }
    }

    private fun sessionEventHandler(generation: Long): NativeEventHandler = object : NativeEventHandler {
        override fun onConnected(udpEnabled: Boolean, attempt: Int) {
            synchronized(lifecycleLock) {
                if (liveGeneration.get() != generation) return
                val info = ConnectionInfo(
                    serverAddress,
                    udpEnabled,
                    attempt,
                    connectionSequence.incrementAndGet(),
                )
                if (tunReady) {
                    if (sessionStartMillis == 0L) {
                        sessionStartMillis = bridge.currentTimeMillis()
                        sessionStartElapsedRealtime = bridge.elapsedRealtime()
                    }
                    _state.value = ConnectionState.Connected(
                        info,
                        sessionStartMillis,
                        sessionStartElapsedRealtime,
                    )
                } else {
                    pendingConnect = info
                }
            }
        }

        override fun onReconnecting(attempt: Int, reason: String) {
            synchronized(lifecycleLock) {
                if (liveGeneration.get() != generation) return
                pendingConnect = null
                _state.value = ConnectionState.Reconnecting(attempt, sanitizeEndpointLabels(reason))
            }
        }

        override fun onDisconnected(reason: String) {
            synchronized(lifecycleLock) {
                if (liveGeneration.get() != generation) return
                pendingConnect = null
                _state.value = ConnectionState.Error(sanitizeEndpointLabels(reason))
            }
        }
    }

    override suspend fun updateTun(
        tunConfig: TunConfig,
        tun: HysteriaClient.TunFactory,
    ): Unit = sessionLock.withLock {
        val (generation, s) = synchronized(lifecycleLock) {
            liveGeneration.get() to (session ?: throw IllegalStateException("no active session"))
        }
        withContext(ioDispatcher) {
            attachTun(s, tunConfig, tun, generation = generation, replacing = true)
        }
        markTunReady(generation)
    }

    private fun attachTun(
        session: NativeSession,
        tunConfig: TunConfig,
        factory: HysteriaClient.TunFactory,
        generation: Long,
        replacing: Boolean,
    ) {
        val borrowed = bridge.openTun(tunConfig, factory)
        val fd = try {
            if (replacing) {
                markTunReplacing(generation)
            } else {
                ensureGenerationActive(generation, "client shut down during TUN setup")
            }
            borrowed.detachFd()
        } catch (t: Throwable) {
            runCatching { borrowed.closeOriginal() }.onFailure { bridge.warn(TAG, "TUN descriptor cleanup failed", it) }
            throw t
        }
        try {
            if (replacing) {
                runCatching { session.stopTUN() }.onFailure {
                    bridge.warn(TAG, "Stopping previous TUN failed", it)
                }
                session.setDNSCacheEnabled(tunConfig.dnsCacheEnabled)
            }
            session.startTUN(
                fd,
                tunConfig.mtu,
                TunConfig.IPV4_CIDR,
                TunConfig.IPV6_CIDR,
                tunConfig.ipv6Mode.wire,
                tunConfig.dns.toWireJson(),
                tunConfig.directDns.toWireJson(),
            )
        } finally {
            // Go duplicates this borrowed descriptor before giving it to
            // sing-tun. Kotlin remains the owner of the detached original.
            runCatching { borrowed.closeDetached(fd) }
                .onFailure { bridge.warn(TAG, "Borrowed TUN descriptor cleanup failed", it) }
        }
    }

    private fun ensureGenerationActive(generation: Long, message: String) {
        synchronized(lifecycleLock) {
            if (liveGeneration.get() != generation) {
                throw CancellationException(message)
            }
        }
    }

    private fun markTunReplacing(generation: Long) {
        synchronized(lifecycleLock) {
            if (liveGeneration.get() != generation) {
                throw CancellationException("client shut down during TUN replacement")
            }
            tunReady = false
            (_state.value as? ConnectionState.Connected)?.let {
                pendingConnect = it.info
                _state.value = ConnectionState.Connecting
            }
        }
    }

    private fun markTunReady(generation: Long) {
        synchronized(lifecycleLock) {
            if (liveGeneration.get() != generation) return
            tunReady = true
            val connected = pendingConnect
            pendingConnect = null
            connected?.let {
                if (sessionStartMillis == 0L) {
                    sessionStartMillis = bridge.currentTimeMillis()
                    sessionStartElapsedRealtime = bridge.elapsedRealtime()
                }
                _state.value = ConnectionState.Connected(
                    it,
                    sessionStartMillis,
                    sessionStartElapsedRealtime,
                )
            }
        }
    }

    private suspend fun abortStart(generation: Long, cause: Throwable) {
        val state = if (cause is CancellationException) {
            ConnectionState.Disconnected(DisconnectReason.USER)
        } else {
            ConnectionState.Error(sanitizeEndpointLabels(cause.message ?: "Start failed"))
        }
        val s = invalidateSession(state, generation) ?: return
        withContext(ioDispatcher) { closeNativeSession(s) }
    }

    override suspend fun stop(reason: DisconnectReason) {
        sessionLock.withLock {
            closeSessionLocked(reason)
            logSink.clearReplay()
        }
    }

    override suspend fun closeSession(): Unit = sessionLock.withLock {
        closeSessionLocked(DisconnectReason.USER)
    }

    override fun shutdown(reason: DisconnectReason) {
        val s = invalidateSession(ConnectionState.Disconnected(reason))
        if (s != null) {
            s.cancel()
            cleanupScope.launch {
                closeNativeSession(s)
            }
        }
        logSink.clearReplay()
    }

    override suspend fun resetConnections() {
        val s = session ?: return
        withContext(ioDispatcher) { runCatching { s.resetConnections() } }
    }

    override suspend fun resetConnectionsKeepingDnsCache() {
        val s = session ?: return
        withContext(ioDispatcher) { runCatching { s.resetConnectionsKeepingDNSCache() } }
    }

    override suspend fun setDnsCacheEnabled(enabled: Boolean) {
        val s = session ?: return
        withContext(ioDispatcher) { s.setDNSCacheEnabled(enabled) }
    }

    override suspend fun checkConnection() {
        val s = session ?: return
        withContext(ioDispatcher) { runCatching { s.checkConnection() } }
    }

    override fun stats(): HysteriaClient.TrafficStats? {
        val s = session ?: return null
        return HysteriaClient.TrafficStats(txBytes = s.txBytes, rxBytes = s.rxBytes)
    }

    override fun validateConfig(config: HysteriaConfig): Result<Unit> = runCatching {
        val json = config.toJson()
        bridge.validateConfig(json)
    }

    override suspend fun testUdp(): DiagnosticResult =
        withContext(ioDispatcher) {
            val s = session ?: return@withContext DiagnosticResult.Error("client not connected")
            s.testUDP()
        }

    override suspend fun testDnsOverTcp(): DiagnosticResult =
        withContext(ioDispatcher) {
            val s = session ?: return@withContext DiagnosticResult.Error("client not connected")
            s.testDNSOverTCP()
        }

    override suspend fun measureLatency(
        config: HysteriaConfig,
        directDns: DirectDnsConfig,
        protector: HysteriaClient.SocketProtector,
        endpoint: String,
    ): DiagnosticResult = withContext(ioDispatcher) {
        val probe = synchronized(lifecycleLock) {
            session?.takeIf { sessionConfig == config && _state.value is ConnectionState.Connected }
                ?.newLatencyProbe()
        } ?: bridge.newProfileLatencyProbe(
            config.toJson(),
            directDns.toWireJson(),
            protector,
        )
        try {
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { probe.cancel() }
                // Native Run returns on cancellation. When Fast Open is off,
                // newLatencyProbe returns null and the fallback owns a separate
                // session, which cancellation closes to unblock the TCP handshake.
                ioDispatcher.dispatch(continuation.context) {
                    try {
                        val result = probe.run(endpoint, 12_000)
                        continuation.resume(result)
                    } catch (e: Exception) {
                        continuation.resumeWithException(e)
                    }
                }
            }
        } finally {
            probe.cancel()
        }
    }

    override fun logs(minLevel: LogLevel): Flow<LogEntry> = logSink.flow
        .filter { it.level.ordinal >= minLevel.ordinal }
        .onStart { logSink.register(minLevel) }
        .onCompletion { logSink.unregister(minLevel) }

    private fun invalidateSession(state: ConnectionState, generation: Long? = null): NativeSession? =
        synchronized(lifecycleLock) {
            if (generation != null && liveGeneration.get() != generation) return null
            liveGeneration.incrementAndGet()
            val current = session ?: openingSession
            session = null
            openingSession = null
            sessionConfig = null
            tunReady = false
            sessionStartMillis = 0L
            sessionStartElapsedRealtime = 0L
            pendingConnect = null
            _state.value = state
            current
        }

    private suspend fun closeSessionLocked(reason: DisconnectReason) {
        val s = invalidateSession(ConnectionState.Disconnected(reason)) ?: return
        withContext(NonCancellable + ioDispatcher) { closeNativeSession(s) }
    }

    private fun closeNativeSession(s: NativeSession) {
        runCatching { s.close() }.onFailure {
            bridge.warn(TAG, "Session close failed", it)
        }
    }

    companion object {
        private const val TAG = "HysteriaClient"
        private val DefaultLogSink = NativeLogSink(GolibNativeBridge)
    }
}

internal class NativeLogSink(private val bridge: NativeHysteriaBridge) {
    val flow: MutableSharedFlow<LogEntry> = MutableSharedFlow(
        replay = 256,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val subscriberFloors = mutableMapOf<LogLevel, Int>()
    private val lock = Any()
    private val attached = AtomicBoolean(false)
    private val nextSeq = AtomicLong(0L)

    fun attach() {
        if (!attached.compareAndSet(false, true)) return
        bridge.attachLogHandler { level, source, message ->
            flow.tryEmit(
                LogEntry(
                    level = parseLevel(level),
                    source = source ?: "",
                    message = sanitizeEndpointLabels(message),
                    timestampMillis = bridge.currentTimeMillis(),
                    seq = nextSeq.incrementAndGet(),
                )
            )
        }
        bridge.setMinLogLevel(LogLevel.INFO.name)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun clearReplay() {
        flow.resetReplayCache()
    }

    fun register(level: LogLevel) {
        synchronized(lock) {
            subscriberFloors[level] = (subscriberFloors[level] ?: 0) + 1
            applyNativeFloor()
        }
    }

    fun unregister(level: LogLevel) {
        synchronized(lock) {
            val count = (subscriberFloors[level] ?: 0) - 1
            if (count <= 0) subscriberFloors.remove(level) else subscriberFloors[level] = count
            applyNativeFloor()
        }
    }

    private fun applyNativeFloor() {
        val floor = subscriberFloors.keys.minByOrNull { it.ordinal } ?: LogLevel.INFO
        bridge.setMinLogLevel(floor.name)
    }

    private fun parseLevel(s: String): LogLevel = when (s) {
        "DEBUG" -> LogLevel.DEBUG
        "WARN" -> LogLevel.WARN
        "ERROR" -> LogLevel.ERROR
        "INFO" -> LogLevel.INFO
        else -> {
            bridge.warn("HysteriaLog", "Unknown native log level '$s' — coercing to INFO")
            LogLevel.INFO
        }
    }
}
