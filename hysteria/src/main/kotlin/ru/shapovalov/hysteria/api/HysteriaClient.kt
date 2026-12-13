package ru.shapovalov.hysteria.api

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.config.HysteriaConfig

/**
 * Kotlin-native API for driving a Hysteria 2 tunnel.
 *
 * Consumers do not interact with the native layer directly — every Go call
 * is confined to the hysteria module, and this interface is the only seam.
 * Android-specific concerns (socket protection, TUN device creation) are
 * injected as callbacks via [SocketProtector] and [TunFactory], keeping
 * this surface transport-agnostic.
 *
 * All suspending methods dispatch their blocking work internally; they may
 * be called from any coroutine context, including [kotlinx.coroutines.Dispatchers.Main].
 */
interface HysteriaClient {

    /**
     * Observable connection state. Hot flow, starts at [ConnectionState.Disconnected]
     * with [DisconnectReason.NEVER_STARTED]. StateFlow deduplicates by equality, so
     * the same value is never emitted twice in a row.
     */
    val state: StateFlow<ConnectionState>

    /**
     * Brings the tunnel up.
     *
     * Suspends until the TUN is wired to the core. Observe [state] for an
     * authenticated connection. Lazy startup waits for captured traffic, and a
     * transient handshake failure enters reconnect. Concurrent starts are rejected.
     *
     * @param config tunnel configuration.
     * @param protector invoked for every UDP socket the native layer opens, on a
     *   native worker thread, before the socket is bound. Typically delegated to
     *   [`VpnService.protect`](https://developer.android.com/reference/android/net/VpnService#protect(int)).
     *   A protection failure closes the socket and fails that connection attempt.
     * @param tun invoked once the native session can accept an interface. It returns a
     *   [ParcelFileDescriptor] for an established Android TUN device. The
     *   client owns the descriptor returned by the factory. It detaches the fd,
     *   borrows it for the synchronous native call, and closes the original
     *   descriptor when that call returns. Native code duplicates it before
     *   transferring the duplicate to sing-tun.
     *
     * @throws IllegalStateException if a tunnel is already running or starting.
     * @throws Exception for invalid configuration, a terminal handshake failure, or TUN setup failure.
     */
    suspend fun start(
        config: HysteriaConfig,
        tunConfig: TunConfig = TunConfig.Default,
        protector: SocketProtector,
        tun: TunFactory,
        flowFilter: TcpFlowFilter? = null,
    )

    /**
     * Replaces the TUN device of a running session without tearing down the
     * QUIC connection. [tun] establishes the new Android interface before the
     * core attaches it. In-flight TUN flows are reset. The client can report
     * [ConnectionState.Connecting] while the replacement attaches. If native
     * attachment fails after Android replaces the interface, the caller must
     * retry or stop the session. Android propagates routes asynchronously.
     *
     * @throws IllegalStateException if no session is active.
     */
    suspend fun updateTun(
        tunConfig: TunConfig = TunConfig.Default,
        tun: TunFactory,
    )

    /**
     * Tears the tunnel down. Idempotent and safe to call from any dispatcher.
     * The native teardown has a three-second cleanup budget.
     *
     * @param reason recorded in the [ConnectionState.Disconnected] emission that
     *   follows. Defaults to [DisconnectReason.USER]; pass [DisconnectReason.REVOKED]
     *   from a `VpnService.onRevoke()` handler.
     */
    suspend fun stop(reason: DisconnectReason = DisconnectReason.USER)

    fun shutdown(reason: DisconnectReason = DisconnectReason.USER)

    suspend fun closeSession()

    /**
     * Forces live upstream sockets to close so the core re-dials on the
     * current default network. Re-dial runs asynchronously.
     */
    suspend fun resetConnections()

    suspend fun resetConnectionsKeepingDnsCache()

    /** Changes response caching without replacing TUNs or DNS transports. */
    suspend fun setDnsCacheEnabled(enabled: Boolean)

    /**
     * Runs an immediate liveness probe and reconnects if the tunnel is dead.
     * A cheap no-op when it is healthy. Call on screen-on so a tunnel that
     * died while the process was frozen recovers on wake rather than waiting
     * for the next watchdog tick. No-op if the tunnel isn't running.
     */
    suspend fun checkConnection()

    /**
     * Cumulative byte counters for the current session, or `null` if no
     * session is active. Counters reset on every successful [start]; they
     * survive QUIC reconnects.
     */
    fun stats(): TrafficStats?

    /**
     * Cold flow of log events from the native layer at or above [minLevel].
     *
     * Subscribers are reference-counted: while at least one collector wants
     * a more verbose level, the JNI floor follows the most permissive
     * subscriber. When the last subscriber at that level cancels, the floor
     * rises automatically.
     *
     * The underlying buffer replays the most recent 256 events to every new
     * collector, so a late-attached log viewer immediately sees recent
     * context.
     */
    fun logs(minLevel: LogLevel = LogLevel.INFO): Flow<LogEntry>

    /**
     * Validates [config] without dialing or doing DNS. Returns success if the
     * configuration is structurally sound (well-formed server address, parseable
     * TLS material, supported obfuscation type, etc.). Cheap to call from a
     * config editor on every keystroke.
     */
    fun validateConfig(config: HysteriaConfig): Result<Unit>

    /**
     * Diagnostic: send a DNS query through the QUIC-datagram UDP relay and
     * wait for the response. Distinguishes "UDP forwarding broken at the
     * server" from "tunnel works overall".
     */
    suspend fun testUdp(): DiagnosticResult

    /** Diagnostic: send a DNS query through a hysteria TCP stream. */
    suspend fun testDnsOverTcp(): DiagnosticResult

    /**
     * Measures a fresh HTTPS 204 response through an authenticated Hysteria client.
     * Reuses the live session only when its complete configuration matches.
     * Other profiles use an isolated, cancellable session with no local listener.
     * Authentication time is excluded; remote TCP/TLS setup is included.
     */
    suspend fun measureLatency(
        config: HysteriaConfig,
        directDns: DirectDnsConfig,
        protector: SocketProtector,
        endpoint: String = "https://cp.cloudflare.com/generate_204",
    ): DiagnosticResult

    /** Cumulative TX/RX byte counters for the current session. */
    data class TrafficStats(val txBytes: Long, val rxBytes: Long)

    /** A single log event delivered from the native layer. */
    data class LogEntry(
        val level: LogLevel,
        val source: String,
        val message: String,
        val timestampMillis: Long,
        val seq: Long = 0L,
    )

    /**
     * Severity levels, ordered from most verbose ([DEBUG]) to most severe
     * ([ERROR]). Comparison uses [Enum.ordinal] — do not reorder.
     */
    enum class LogLevel { DEBUG, INFO, WARN, ERROR }

    /** Decides whether a captured TCP flow may be forwarded. */
    fun interface TcpFlowFilter {
        /** Called before forwarding, using the flow's original numeric addresses. */
        fun allow(
            sourceAddress: String,
            sourcePort: Int,
            destinationAddress: String,
            destinationPort: Int,
        ): Boolean
    }

    /**
     * Binds native sockets to the underlying network so they don't route
     * through the VPN. Called from a native goroutine, before the socket
     * is bound. Typically delegated to `VpnService.protect()`.
     *
     * @return `true` if the socket was successfully protected.
     */
    interface SocketProtector {
        fun protect(fd: Int): Boolean
        fun bindAndProtect(fd: Int): Boolean
    }

    /**
     * Establishes the Android VPN interface with the requested [TunConfig] and
     * returns the resulting TUN device. Ownership passes to the client; do
     * not close the returned descriptor yourself. The caller must wire the
     * Builder's `addAddress`/MTU using the values in [TunConfig] so the kernel
     * TUN matches the gVisor stack the client will attach to it, and must
     * advertise [TunConfig.IPV4_DNS_ADDRESS] (and [TunConfig.IPV6_DNS_ADDRESS]
     * when IPv6 is enabled) via `addDnsServer` — the native layer answers DNS
     * on those addresses according to [TunConfig.dns].
     */
    fun interface TunFactory {
        fun create(config: TunConfig): ParcelFileDescriptor
    }
}

/** Snapshot of negotiated connection parameters, exposed in [ConnectionState.Connected]. */
data class ConnectionInfo(
    /** Configured server label with any URL credentials and path removed. */
    val serverAddress: String,
    /** Whether the server advertised UDP-relay support in the handshake. */
    val udpEnabled: Boolean,
    /** Number of failed attempts that preceded this successful connect (0 on first connect). */
    val attempt: Int,
    /** Increases after every successful handshake, including fast reconnects. */
    val connectionSequence: Long = 0L,
)

/** Why a session ended. Recorded in [ConnectionState.Disconnected]. */
enum class DisconnectReason {
    /** No session has been started yet in this process. */
    NEVER_STARTED,

    /** User invoked [HysteriaClient.stop]. */
    USER,

    /** Android revoked the VPN permission. */
    REVOKED,
}

/** Outcome of a connectivity diagnostic ([HysteriaClient.testUdp] / [HysteriaClient.testDnsOverTcp]). */
sealed interface DiagnosticResult {
    data class Ok(
        val bytes: Int,
        val rttMillis: Long,
        val target: String,
    ) : DiagnosticResult

    data class Error(val reason: String) : DiagnosticResult
}
