package ru.shapovalov.bedlam.core.vpn

import android.content.Context
import ru.shapovalov.bedlam.R
import ru.shapovalov.hysteria.ConnectionState

/**
 * Single source of truth for tunnel phase wording shared across Home, Session,
 * Quick Settings tile, and VPN notification.
 */
object VpnPhaseDescriptions {

    fun phaseLabel(
        context: Context,
        state: ConnectionState,
        isStopping: Boolean = false,
    ): String = when {
        isStopping -> context.getString(R.string.vpn_phase_stopping)
        state is ConnectionState.Connected -> context.getString(R.string.dashboard_state_connected)
        state is ConnectionState.Connecting -> context.getString(R.string.dashboard_state_connecting)
        state is ConnectionState.Reconnecting ->
            context.getString(R.string.vpn_phase_reconnecting_attempt, state.attempt)
        state is ConnectionState.Error -> context.getString(R.string.vpn_phase_failed)
        else -> context.getString(R.string.dashboard_state_disconnected)
    }

    fun stopActorLabel(context: Context, actor: StopActor): String = when (actor) {
        StopActor.User -> context.getString(R.string.vpn_stop_actor_user)
        StopActor.Revoked -> context.getString(R.string.vpn_stop_actor_revoked)
        StopActor.Error -> context.getString(R.string.vpn_stop_actor_error)
        StopActor.System -> context.getString(R.string.vpn_stop_actor_system)
    }
}
