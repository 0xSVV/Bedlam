package ru.shapovalov.hysteria

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import golib.EventHandler
import golib.Golib
import golib.LogHandler
import golib.Session
import golib.TestResult
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import ru.shapovalov.hysteria.api.DirectDnsConfig
import ru.shapovalov.hysteria.api.ConnectionInfo
import ru.shapovalov.hysteria.api.DiagnosticResult
import ru.shapovalov.hysteria.api.DisconnectReason
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.api.HysteriaClient.LogEntry
import ru.shapovalov.hysteria.api.HysteriaClient.LogLevel
import ru.shapovalov.hysteria.api.TunConfig
import ru.shapovalov.hysteria.api.toWireJson
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.toJson
import ru.shapovalov.hysteria.config.toWireJson
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class HysteriaClientImpl : HysteriaClient {

    init {
        LogSink.attach()
    }

    private val _state = MutableStateFlow<ConnectionState>(
        ConnectionState.Disconnected(DisconnectReason.NEVER_STARTED)
    )
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    @Volatile
    private var session: Session? = null
    private var sessionConfig: HysteriaConfig? = null
    private val sessionLock = Mutex()
    private val lifecycleLock = Any()
    private val liveGeneration = AtomicLong(0)
    private val connectionSequence = AtomicLong(0)

    @Volatile
    private var serverAddress: String = ""
    @Volatile
    private var tunReady: Boolean = false
    @Volatile
    private var sessionStartMillis: Long = 0L
    @Volatile
    private var sessionStartElapsedRealtime: Long = 0L

    private val pendingConnect = AtomicReference<ConnectionInfo?>(null)
    private val lastConnectInfo = AtomicReference<ConnectionInfo?>(null)
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override suspend fun start(
        config: HysteriaConfig,
        tunConfig: TunConfig,
        protector: HysteriaClient.SocketProtector,
        tun: HysteriaClient.TunFactory,
        flowFilter: HysteriaClient.TcpFlowFilter?,
    ) {
        val generation = sessionLock.withLock {
            requireNotStarted()
            beginConnecting(config)
            liveGeneration.incrementAndGet()
        }
        var openedSession: Session? = null
        try {
            // Keep openSession() outside sessionLock so stop()/shutdown() are never
            // blocked waiting on DNS resolution or QUIC/STUN handshakes.
            val s = withContext(Dispatchers.IO) {
                openSession(config, tunConfig, protector, generation)
            }
            openedSession = s
            coroutineContext.ensureActive()
            sessionLock.withLock {
                coroutineContext.ensureActive()
                if (liveGeneration.get() != generation) {
                    throw CancellationException("client shut down during start")
                }
                withContext(Dispatchers.IO) {
                    if (flowFilter != null) {
                        s.setTCPFlowFilter { source, sourcePort, destination, destinationPort ->
                            flowFilter.allow(source, sourcePort, destination, destinationPort)
                        }
                    }
                    val published = synchronized(lifecycleLock) {
                        if (liveGeneration.get() == generation) {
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
                    openedSession = null
                    coroutineContext.ensureActive()
                    attachTun(s, tunConfig, tun)
                }
                markTunReady(generation)
            }
        } catch (e: Exception) {
            openedSession?.let { orphan ->
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { orphan.close() }.onFailure {
                        Log.w(TAG, "Cancelled session cleanup failed", it)
                    }
                }
            }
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
        if (session != null) throw IllegalStateException("session already exists")
    }

    private fun beginConnecting(config: HysteriaConfig) {
        _state.value = ConnectionState.Connecting
        serverAddress = config.server.address
        tunReady = false
        sessionStartMillis = 0L
        sessionStartElapsedRealtime = 0L
        pendingConnect.set(null)
    }

    private fun openSession(
        config: HysteriaConfig,
        tunConfig: TunConfig,
        protector: HysteriaClient.SocketProtector,
        generation: Long,
    ): Session = Golib.newSession(
        config.toJson(),
        tunConfig.directDns.toWireJson(),
        object : golib.FdProtector {
            override fun protect(fd: Int): Boolean = protector.protect(fd)
            override fun bindAndProtect(fd: Int): Boolean = protector.bindAndProtect(fd)
        },
        sessionEventHandler(generation),
    )

    private fun sessionEventHandler(generation: Long): EventHandler = object : EventHandler {
        override fun onConnected(udpEnabled: Boolean, attempt: Int) {
            synchronized(lifecycleLock) {
                if (liveGeneration.get() != generation) return
                val info = ConnectionInfo(
                    serverAddress,
                    udpEnabled,
                    attempt,
                    connectionSequence.incrementAndGet(),
                )
                lastConnectInfo.set(info)
                if (tunReady) {
                    if (sessionStartMillis == 0L) {
                        sessionStartMillis = System.currentTimeMillis()
                        sessionStartElapsedRealtime = SystemClock.elapsedRealtime()
                    }
                    _state.value = ConnectionState.Connected(
                        info,
                        sessionStartMillis,
                        sessionStartElapsedRealtime,
                    )
                } else {
                    pendingConnect.set(info)
                }
            }
        }

        override fun onReconnecting(attempt: Int, reason: String) {
            synchronized(lifecycleLock) {
                if (liveGeneration.get() != generation) return
                _state.value = ConnectionState.Reconnecting(attempt, reason)
            }
        }

        override fun onDisconnected(reason: String) {
            synchronized(lifecycleLock) {
                if (liveGeneration.get() != generation) return
                _state.value = ConnectionState.Error(reason)
            }
        }
    }

    override suspend fun updateTun(
        tunConfig: TunConfig,
        tun: HysteriaClient.TunFactory,
    ): Unit = sessionLock.withLock {
        val s = session ?: throw IllegalStateException("no active session")
        withContext(Dispatchers.IO) {
            attachTun(s, tunConfig, tun, replaceExisting = true)
        }
    }

    private fun attachTun(
        session: Session,
        tunConfig: TunConfig,
        factory: HysteriaClient.TunFactory,
        replaceExisting: Boolean = false,
    ) {
        val pfd = factory.create(tunConfig)
        val fd = try {
            pfd.detachFd()
        } catch (t: Throwable) {
            runCatching { pfd.close() }.onFailure { Log.w(TAG, "TUN descriptor cleanup failed", it) }
            throw t
        }
        try {
            if (replaceExisting) {
                runCatching { session.stopTUN() }.onFailure {
                    Log.w(TAG, "Stopping previous TUN failed", it)
                }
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
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
                .onFailure { Log.w(TAG, "Borrowed TUN descriptor cleanup failed", it) }
        }
    }

    private fun markTunReady(generation: Long) {
        synchronized(lifecycleLock) {
            if (liveGeneration.get() != generation) return
            tunReady = true
            pendingConnect.getAndSet(null)?.let {
                if (sessionStartMillis == 0L) {
                    sessionStartMillis = System.currentTimeMillis()
                    sessionStartElapsedRealtime = SystemClock.elapsedRealtime()
                }
                _state.value = ConnectionState.Connected(
                    it,
                    sessionStartMillis,
                    sessionStartElapsedRealtime,
                )
            }
        }
    }

    private suspend fun abortStart(generation: Long, cause: Exception) {
        val superseded = liveGeneration.get() != generation
        if (!superseded) {
            withContext(NonCancellable + Dispatchers.IO) { closeSessionLocked() }
        }
        if (cause is CancellationException || superseded) return
        _state.value = ConnectionState.Error(cause.message ?: "Start failed")
    }

    override suspend fun stop(reason: DisconnectReason) {
        sessionLock.withLock {
            withContext(NonCancellable + Dispatchers.IO) { closeSessionLocked() }
            tunReady = false
            sessionStartMillis = 0L
            sessionStartElapsedRealtime = 0L
            pendingConnect.set(null)
            lastConnectInfo.set(null)
            _state.value = ConnectionState.Disconnected(reason)
            LogSink.clearReplay()
        }
    }

    override suspend fun closeSession() = sessionLock.withLock {
        withContext(NonCancellable + Dispatchers.IO) { closeSessionLocked() }
        tunReady = false
        sessionStartMillis = 0L
        sessionStartElapsedRealtime = 0L
        pendingConnect.set(null)
        lastConnectInfo.set(null)
        _state.value = ConnectionState.Disconnected(DisconnectReason.USER)
    }

    override fun shutdown(reason: DisconnectReason) {
        val s = invalidateSession()
        tunReady = false
        sessionStartMillis = 0L
        sessionStartElapsedRealtime = 0L
        pendingConnect.set(null)
        lastConnectInfo.set(null)
        _state.value = ConnectionState.Disconnected(reason)
        if (s != null) {
            // Go Session.Close() can block up to ~3s stopping TUN & sockets; never block Main in onDestroy().
            cleanupScope.launch {
                runCatching { s.close() }.onFailure { Log.w(TAG, "Session close on shutdown failed", it) }
            }
        }
        LogSink.clearReplay()
    }

    override suspend fun resetConnections() {
        val s = session ?: return
        withContext(Dispatchers.IO) { runCatching { s.resetConnections() } }
    }

    override suspend fun resetConnectionsKeepingDnsCache() {
        val s = session ?: return
        withContext(Dispatchers.IO) { runCatching { s.resetConnectionsKeepingDNSCache() } }
    }

    override suspend fun setDnsCacheEnabled(enabled: Boolean) {
        val s = session ?: return
        withContext(Dispatchers.IO) { s.setDNSCacheEnabled(enabled) }
    }

    override suspend fun checkConnection() {
        val s = session ?: return
        withContext(Dispatchers.IO) { runCatching { s.checkConnection() } }
    }

    override fun stats(): HysteriaClient.TrafficStats? {
        val s = session ?: return null
        return HysteriaClient.TrafficStats(txBytes = s.txBytes, rxBytes = s.rxBytes)
    }

    override fun validateConfig(config: HysteriaConfig): Result<Unit> = runCatching {
        val json = config.toJson()
        Golib.validateConfig(json)
    }

    override suspend fun testUdp(): DiagnosticResult =
        withContext(Dispatchers.IO) {
            val s = session ?: return@withContext DiagnosticResult.Error("client not connected")
            s.testUDP().toDiagnosticResult()
        }

    override suspend fun testDnsOverTcp(): DiagnosticResult =
        withContext(Dispatchers.IO) {
            val s = session ?: return@withContext DiagnosticResult.Error("client not connected")
            s.testDNSOverTCP().toDiagnosticResult()
        }

    override suspend fun measureLatency(
        config: HysteriaConfig,
        directDns: DirectDnsConfig,
        protector: HysteriaClient.SocketProtector,
        endpoint: String,
    ): DiagnosticResult = withContext(Dispatchers.IO) {
        val probe = synchronized(lifecycleLock) {
            session?.takeIf { sessionConfig == config && _state.value is ConnectionState.Connected }
                ?.newLatencyProbe()
        } ?: Golib.newProfileLatencyProbe(
            config.toJson(),
            directDns.toWireJson(),
            object : golib.FdProtector {
                override fun protect(fd: Int): Boolean = protector.protect(fd)
                override fun bindAndProtect(fd: Int): Boolean = protector.bindAndProtect(fd)
            },
        )
        try {
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { probe.cancel() }
                // Native Run returns on cancellation. When Fast Open is off,
                // newLatencyProbe returns null and the fallback owns a separate
                // session, which cancellation closes to unblock the TCP handshake.
                Dispatchers.IO.dispatch(continuation.context) {
                    try {
                        val result = probe.run(endpoint, 12_000).toDiagnosticResult()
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

    override fun logs(minLevel: LogLevel): Flow<LogEntry> = LogSink.flow
        .filter { it.level.ordinal >= minLevel.ordinal }
        .onStart { LogSink.register(minLevel) }
        .onCompletion { LogSink.unregister(minLevel) }

    private fun invalidateSession(): Session? = synchronized(lifecycleLock) {
        liveGeneration.incrementAndGet()
        val current = session
        session = null
        sessionConfig = null
        current
    }

    private fun closeSessionLocked() {
        val s = invalidateSession() ?: return
        runCatching { s.close() }.onFailure {
            Log.w(TAG, "Session close failed", it)
        }
    }

    companion object {
        private const val TAG = "HysteriaClient"
    }
}

private fun TestResult.toDiagnosticResult(): DiagnosticResult =
    if (ok) {
        DiagnosticResult.Ok(bytes = bytes, rttMillis = elapsedMs, target = detail)
    } else {
        DiagnosticResult.Error(error)
    }

private object LogSink {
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
        Golib.setLogHandler(LogHandler { level, source, message ->
            flow.tryEmit(
                LogEntry(
                    level = parseLevel(level),
                    source = source ?: "",
                    message = message,
                    timestampMillis = System.currentTimeMillis(),
                    seq = nextSeq.incrementAndGet(),
                )
            )
        })
        Golib.setMinLogLevel(LogLevel.INFO.name)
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
        Golib.setMinLogLevel(floor.name)
    }

    private fun parseLevel(s: String): LogLevel = when (s) {
        "DEBUG" -> LogLevel.DEBUG
        "WARN" -> LogLevel.WARN
        "ERROR" -> LogLevel.ERROR
        "INFO" -> LogLevel.INFO
        else -> {
            Log.w("HysteriaLog", "Unknown native log level '$s' — coercing to INFO")
            LogLevel.INFO
        }
    }
}
