package ru.shapovalov.hysteria

import ru.shapovalov.hysteria.api.ConnectionInfo
import ru.shapovalov.hysteria.api.DisconnectReason

/**
 * Lifecycle state of a Hysteria tunnel. Emitted on the [HysteriaClient.state]
 * StateFlow. Transitions are linear: `Disconnected → Connecting → Connected
 * ↔ Reconnecting`, with `Error` reachable from any state on a fatal startup
 * failure and `Disconnected(USER|REVOKED)` reachable from any state on an
 * orderly stop.
 */
sealed interface ConnectionState {
    /** No active tunnel. Carries the reason if a previous session ended. */
    data class Disconnected(val reason: DisconnectReason = DisconnectReason.NEVER_STARTED) :
        ConnectionState

    /** Initial dial in progress. */
    data object Connecting : ConnectionState

    /**
     * The server has authenticated the client and the TUN is ready.
     * Individual destinations and DNS resolvers may still be unreachable.
     *
     * Measure a displayed duration against [connectedSinceElapsedRealtime];
     * [connectedSinceMillis] is for what must survive the process or be handed
     * to the system, and moves under NTP and manual clock changes.
     */
    data class Connected(
        val info: ConnectionInfo,
        val connectedSinceMillis: Long,
        val connectedSinceElapsedRealtime: Long,
    ) : ConnectionState

    /** A live connection was lost; reconnect is in progress. */
    data class Reconnecting(val attempt: Int, val reason: String) : ConnectionState

    /** Initial startup failed irrecoverably. The session is gone. */
    data class Error(val message: String) : ConnectionState
}

val ConnectionState.isActiveTunnel: Boolean
    get() = this is ConnectionState.Connecting ||
            this is ConnectionState.Connected ||
            this is ConnectionState.Reconnecting
