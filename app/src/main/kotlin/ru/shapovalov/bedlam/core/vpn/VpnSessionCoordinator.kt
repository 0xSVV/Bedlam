package ru.shapovalov.bedlam.core.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.di.AppScope

/**
 * The per-app VPN policy that was actually accepted by `VpnService.Builder` on the active TUN.
 */
sealed interface AppliedAppPolicy {
    data object All : AppliedAppPolicy

    data class Allowlist(
        val appliedCount: Int,
        val requestedCount: Int,
        val missingPackages: Set<String> = emptySet(),
        val bedlamOnlyFallback: Boolean = false,
    ) : AppliedAppPolicy

    data class Blocklist(
        val appliedCount: Int,
        val requestedCount: Int,
        val missingPackages: Set<String> = emptySet(),
    ) : AppliedAppPolicy
}

/**
 * Live state published by [BedlamVpnService] about the applied TUN policy, system lockdown,
 * and route-invalidating revisions (TUN reapplication or settled underlying network change).
 */
data class VpnAppliedState(
    val policy: AppliedAppPolicy? = null,
    val lockdownEnabled: Boolean = false,
    val policyRevision: Long = 0L,
    val networkRevision: Long = 0L,
    val lastStopActor: StopActor? = null,
    val pendingSwitchId: String? = null,
)

enum class StopActor {
    User,
    Revoked,
    Error,
    System,
}

/**
 * Resolves whether Bedlam's own traffic (Session IP lookup / Speed Test) is included in the
 * active VPN tunnel under the applied or configured app filter policy.
 */
enum class BedlamLookupPolicy {
    IncludedAllApps,
    IncludedBlocklist,
    IncludedBedlamOnlyFallback,
    ExcludedByAllowlist,
}

fun resolveBedlamLookupPolicy(
    appliedPolicy: AppliedAppPolicy?,
    configuredMode: AppFilterMode,
    configuredSelectedCount: Int,
): BedlamLookupPolicy = when (appliedPolicy) {
    AppliedAppPolicy.All -> BedlamLookupPolicy.IncludedAllApps
    is AppliedAppPolicy.Allowlist -> if (appliedPolicy.bedlamOnlyFallback) {
        BedlamLookupPolicy.IncludedBedlamOnlyFallback
    } else {
        BedlamLookupPolicy.ExcludedByAllowlist
    }
    is AppliedAppPolicy.Blocklist -> BedlamLookupPolicy.IncludedBlocklist
    null -> when (configuredMode) {
        AppFilterMode.All -> BedlamLookupPolicy.IncludedAllApps
        AppFilterMode.Allowlist -> if (configuredSelectedCount == 0) {
            BedlamLookupPolicy.IncludedBedlamOnlyFallback
        } else {
            BedlamLookupPolicy.ExcludedByAllowlist
        }
        AppFilterMode.Blocklist -> BedlamLookupPolicy.IncludedBlocklist
    }
}

/**
 * Process-scoped holder bridging [BedlamVpnService], Session, Routing, and Home for:
 * - applied per-app TUN policy & lockdown state,
 * - route-invalidation revisions (TUN reapplication, underlying network switches).
 */
@AppScope
@Inject
class VpnSessionCoordinator() {

    private val _appliedState = MutableStateFlow(VpnAppliedState())
    val appliedState: StateFlow<VpnAppliedState> = _appliedState.asStateFlow()

    internal fun beginProfileSwitch(id: String) {
        _appliedState.update { it.copy(pendingSwitchId = id) }
    }

    internal fun finishProfileSwitch(id: String) {
        _appliedState.update { if (it.pendingSwitchId == id) it.copy(pendingSwitchId = null) else it }
    }

    fun recordPolicyApplied(policy: AppliedAppPolicy) {
        _appliedState.update { current ->
            current.copy(
                policy = policy,
                policyRevision = current.policyRevision + 1L,
                lastStopActor = null,
            )
        }
    }

    fun recordNetworkChanged() {
        _appliedState.update { current ->
            current.copy(networkRevision = current.networkRevision + 1L)
        }
    }

    fun recordLockdown(enabled: Boolean) {
        _appliedState.update { current ->
            if (current.lockdownEnabled == enabled) {
                current
            } else {
                current.copy(
                    lockdownEnabled = enabled,
                    policyRevision = current.policyRevision + 1L,
                )
            }
        }
    }

    fun recordStopped(actor: StopActor) {
        _appliedState.update { current ->
            current.copy(
                policy = null,
                policyRevision = current.policyRevision + 1L,
                lastStopActor = actor,
            )
        }
    }
}
