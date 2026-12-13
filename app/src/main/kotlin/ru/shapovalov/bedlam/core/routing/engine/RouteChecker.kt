package ru.shapovalov.bedlam.core.routing.engine

import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.domain.model.normalize
import ru.shapovalov.bedlam.core.routing.domain.model.parseIpToBytes
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy

enum class RouteCheckAppKind {
    /** Any typical app on the device (not Bedlam). */
    OtherApp,

    /** Bedlam itself (e.g., Session IP lookup). */
    Bedlam,

    /** An app explicitly checked in Apps to proxy. */
    SelectedApp,

    /** An app NOT checked in Apps to proxy. */
    UnselectedApp,
}

enum class RouteOutcome {
    Vpn,
    Direct,
    BlockedIpv6,
    MayBeBlockedLockdown,
    NeedsDnsResult,
    RuleDataUnavailable,
    Unknown,
}

enum class RouteRuleTarget {
    Apps,
    BypassLan,
    Ipv6,
    DirectRoutes,
    DefaultTunnel,
}

enum class RouteCheckPolicySource {
    /** VPN is active and the applied TUN policy matches the saved app filter. */
    AppliedActive,

    /** VPN is active with Bedlam-only fallback because all selected allowlist apps are missing/empty. */
    AppliedBedlamOnlyFallback,

    /** VPN is active, but the saved app filter differs from what is currently applied on the TUN. */
    AppliedDiffersFromSaved,

    /** VPN is not active; evaluating the saved app filter policy. */
    SavedOffline,
}

data class RouteCheckResult(
    val outcome: RouteOutcome,
    val ruleTarget: RouteRuleTarget,
    val detail: String,
    val hasUnresolvedAsnWarning: Boolean = false,
)

/**
 * Offline route policy evaluator sharing [RoutePlanner] inclusion/exclusion and budget rules,
 * [DirectRouteSource.Domain.normalizeOrNull] exact DNS policy rules, and [AppliedAppPolicy] /
 * [AppFilter] app-routing semantics. Never sends network traffic or stores query history.
 */
object RouteChecker {

    fun effectiveAppFilterMode(
        appFilter: AppFilter,
        appliedAppPolicy: AppliedAppPolicy?,
    ): AppFilterMode = when (appliedAppPolicy) {
        AppliedAppPolicy.All -> AppFilterMode.All
        is AppliedAppPolicy.Allowlist -> AppFilterMode.Allowlist
        is AppliedAppPolicy.Blocklist -> AppFilterMode.Blocklist
        null -> appFilter.mode
    }

    fun availableAppKinds(
        appFilter: AppFilter,
        appliedAppPolicy: AppliedAppPolicy?,
    ): List<RouteCheckAppKind> = when (effectiveAppFilterMode(appFilter, appliedAppPolicy)) {
        AppFilterMode.All -> listOf(RouteCheckAppKind.OtherApp, RouteCheckAppKind.Bedlam)
        AppFilterMode.Allowlist, AppFilterMode.Blocklist -> listOf(
            RouteCheckAppKind.SelectedApp,
            RouteCheckAppKind.UnselectedApp,
            RouteCheckAppKind.Bedlam,
        )
    }

    fun policySource(
        appFilter: AppFilter,
        appliedAppPolicy: AppliedAppPolicy?,
    ): RouteCheckPolicySource {
        if (appliedAppPolicy == null) return RouteCheckPolicySource.SavedOffline
        val savedMatchesApplied = when (appliedAppPolicy) {
            AppliedAppPolicy.All -> appFilter.mode == AppFilterMode.All
            is AppliedAppPolicy.Allowlist ->
                appFilter.mode == AppFilterMode.Allowlist &&
                    appliedAppPolicy.requestedCount == appFilter.packages.size
            is AppliedAppPolicy.Blocklist ->
                appFilter.mode == AppFilterMode.Blocklist &&
                    appliedAppPolicy.requestedCount == appFilter.packages.size
        }
        if (!savedMatchesApplied) return RouteCheckPolicySource.AppliedDiffersFromSaved
        if (appliedAppPolicy is AppliedAppPolicy.Allowlist && appliedAppPolicy.bedlamOnlyFallback) {
            return RouteCheckPolicySource.AppliedBedlamOnlyFallback
        }
        return RouteCheckPolicySource.AppliedActive
    }

    fun evaluate(
        rawDestination: String,
        appKind: RouteCheckAppKind,
        config: RoutingConfig,
        appFilter: AppFilter,
        appliedAppPolicy: AppliedAppPolicy?,
        lockdownEnabled: Boolean,
        routePlanner: RoutePlanner,
    ): RouteCheckResult {
        val destination = rawDestination.trim()
        if (destination.isEmpty()) {
            return RouteCheckResult(
                outcome = RouteOutcome.Unknown,
                ruleTarget = RouteRuleTarget.DefaultTunnel,
                detail = "Enter an IP address or domain",
            )
        }

        // 1. Evaluate app filter policy first (matching RoutePlanApplier semantics, including
        // applied missing-package Bedlam-only fallback).
        val appDecision = evaluateAppPolicy(appKind, appFilter, appliedAppPolicy)
        if (!appDecision.usesVpn) {
            return if (lockdownEnabled) {
                RouteCheckResult(
                    outcome = RouteOutcome.MayBeBlockedLockdown,
                    ruleTarget = RouteRuleTarget.Apps,
                    detail = "${appDecision.reason}; Android lockdown may block traffic outside the VPN",
                )
            } else {
                RouteCheckResult(
                    outcome = RouteOutcome.Direct,
                    ruleTarget = RouteRuleTarget.Apps,
                    detail = appDecision.reason,
                )
            }
        }

        // 2. Try parsing as literal IPv4 / IPv6 and evaluate against the real RoutePlanner plan.
        val strippedIp = destination.removePrefix("[").removeSuffix("]")
        val ipBytes = runCatching { parseIpToBytes(strippedIp) }.getOrNull()
        if (ipBytes != null) {
            return evaluateIp(ipBytes, config, appFilter, routePlanner)
        }

        // 3. Otherwise treat as a hostname and check enabled domain rules with exact normalized
        // matching (matching Go dns_policy.go: no parent-to-subdomain suffix matching).
        val normalizedHost = DirectRouteSource.Domain.normalizeOrNull(destination)
            ?: return RouteCheckResult(
                outcome = RouteOutcome.Unknown,
                ruleTarget = RouteRuleTarget.DefaultTunnel,
                detail = "Not a recognized IP address or domain",
            )

        val matchedDomain = config.sources
            .asSequence()
            .filter { it.source.enabled }
            .mapNotNull { it.source as? DirectRouteSource.Domain }
            .firstOrNull { domain ->
                val normalizedRule = DirectRouteSource.Domain.normalizeOrNull(domain.hostname)
                    ?: domain.hostname.trim().removeSuffix(".").lowercase()
                normalizedHost == normalizedRule
            }

        if (matchedDomain != null) {
            return RouteCheckResult(
                outcome = RouteOutcome.Direct,
                ruleTarget = RouteRuleTarget.DirectRoutes,
                detail = "Direct domain (exact match): ${matchedDomain.hostname}",
            )
        }

        return RouteCheckResult(
            outcome = RouteOutcome.NeedsDnsResult,
            ruleTarget = RouteRuleTarget.DirectRoutes,
            detail = "No exact domain rule matched; IP-based rules require a DNS answer",
        )
    }

    private data class AppPolicyDecision(
        val usesVpn: Boolean,
        val reason: String,
    )

    private fun evaluateAppPolicy(
        appKind: RouteCheckAppKind,
        appFilter: AppFilter,
        appliedAppPolicy: AppliedAppPolicy?,
    ): AppPolicyDecision = when (appliedAppPolicy) {
        AppliedAppPolicy.All -> AppPolicyDecision(true, "All apps use the VPN")

        is AppliedAppPolicy.Allowlist -> when {
            appliedAppPolicy.bedlamOnlyFallback -> when (appKind) {
                RouteCheckAppKind.Bedlam -> AppPolicyDecision(
                    true,
                    "Bedlam-only fallback active",
                )
                RouteCheckAppKind.SelectedApp -> AppPolicyDecision(
                    false,
                    if (appliedAppPolicy.missingPackages.isNotEmpty()) {
                        "No selected apps are installed; only Bedlam uses the VPN"
                    } else {
                        "No apps selected; only Bedlam uses the VPN"
                    },
                )
                RouteCheckAppKind.UnselectedApp,
                RouteCheckAppKind.OtherApp -> AppPolicyDecision(
                    false,
                    "Not in allowed apps list (Bedlam-only fallback active)",
                )
            }

            else -> when (appKind) {
                RouteCheckAppKind.SelectedApp -> AppPolicyDecision(true, "Selected in allowed apps")
                RouteCheckAppKind.Bedlam -> AppPolicyDecision(
                    false,
                    "Bedlam is outside the allowed apps list",
                )
                RouteCheckAppKind.UnselectedApp,
                RouteCheckAppKind.OtherApp -> AppPolicyDecision(
                    false,
                    "Not in allowed apps list",
                )
            }
        }

        is AppliedAppPolicy.Blocklist -> when (appKind) {
            RouteCheckAppKind.SelectedApp -> AppPolicyDecision(
                false,
                "Excluded by Apps to proxy",
            )
            RouteCheckAppKind.Bedlam,
            RouteCheckAppKind.UnselectedApp,
            RouteCheckAppKind.OtherApp -> AppPolicyDecision(true, "Not excluded by Apps to proxy")
        }

        null -> when (appFilter.mode) {
            AppFilterMode.All -> AppPolicyDecision(true, "All apps use the VPN")
            AppFilterMode.Allowlist -> if (appFilter.packages.isEmpty()) {
                when (appKind) {
                    RouteCheckAppKind.Bedlam -> AppPolicyDecision(
                        true,
                        "Empty allowlist falls back to Bedlam only",
                    )
                    RouteCheckAppKind.SelectedApp,
                    RouteCheckAppKind.UnselectedApp,
                    RouteCheckAppKind.OtherApp -> AppPolicyDecision(
                        false,
                        "No apps selected; only Bedlam would use the VPN",
                    )
                }
            } else {
                when (appKind) {
                    RouteCheckAppKind.SelectedApp -> AppPolicyDecision(true, "Selected in allowed apps")
                    RouteCheckAppKind.Bedlam -> AppPolicyDecision(
                        false,
                        "Bedlam is outside the allowed apps list",
                    )
                    RouteCheckAppKind.UnselectedApp,
                    RouteCheckAppKind.OtherApp -> AppPolicyDecision(
                        false,
                        "Not in allowed apps list",
                    )
                }
            }

            AppFilterMode.Blocklist -> when (appKind) {
                RouteCheckAppKind.SelectedApp -> AppPolicyDecision(
                    false,
                    "Excluded by Apps to proxy",
                )
                RouteCheckAppKind.Bedlam,
                RouteCheckAppKind.UnselectedApp,
                RouteCheckAppKind.OtherApp -> AppPolicyDecision(true, "Not excluded by Apps to proxy")
            }
        }
    }

    private fun evaluateIp(
        ipBytes: ByteArray,
        config: RoutingConfig,
        appFilter: AppFilter,
        routePlanner: RoutePlanner,
    ): RouteCheckResult {
        val isV6 = ipBytes.size == 16

        if (isV6) {
            when (config.ipv6Mode) {
                Ipv6Mode.Disabled -> return RouteCheckResult(
                    outcome = RouteOutcome.BlockedIpv6,
                    ruleTarget = RouteRuleTarget.Ipv6,
                    detail = "IPv6 is disabled in Advanced settings",
                )
                Ipv6Mode.BypassOnly -> return RouteCheckResult(
                    outcome = RouteOutcome.Direct,
                    ruleTarget = RouteRuleTarget.Ipv6,
                    detail = "IPv6 mode is set to Direct",
                )
                Ipv6Mode.Enabled -> Unit
            }
        }

        val detailed = try {
            routePlanner.planDetailed(config, appFilter)
        } catch (e: Exception) {
            return RouteCheckResult(
                outcome = RouteOutcome.Unknown,
                ruleTarget = RouteRuleTarget.DefaultTunnel,
                detail = "Route plan could not be built (${e.message ?: "invalid configuration"})",
            )
        }

        val claimed = if (isV6) detailed.plan.claimedV6 else detailed.plan.claimedV4
        val excluded = if (isV6) detailed.plan.excludedV6 else detailed.plan.excludedV4
        val bestClaimed = claimed.filter { it.containsIp(ipBytes) }.maxByOrNull { it.prefixLength }
        val bestExcluded = excluded.filter { it.containsIp(ipBytes) }.maxByOrNull { it.prefixLength }

        val routedViaVpn = when {
            bestClaimed == null -> false
            bestExcluded == null -> true
            else -> bestClaimed.prefixLength > bestExcluded.prefixLength
        }

        if (routedViaVpn) {
            val resolverRoutes = if (isV6) detailed.resolverRoutesV6 else detailed.resolverRoutesV4
            val matchedResolver = resolverRoutes.firstOrNull { it.containsIp(ipBytes) }
            if (matchedResolver != null) {
                return RouteCheckResult(
                    outcome = RouteOutcome.Vpn,
                    ruleTarget = RouteRuleTarget.DefaultTunnel,
                    detail = "Tunnel DNS resolver host route (${matchedResolver.asString()})",
                )
            }

            val droppedSource = findMatchingSource(
                ipBytes = ipBytes,
                config = config,
                sourceIds = detailed.droppedOverBudgetSourceIds,
            )
            if (droppedSource != null) {
                return RouteCheckResult(
                    outcome = RouteOutcome.Vpn,
                    ruleTarget = RouteRuleTarget.DirectRoutes,
                    detail = "Default VPN tunnel (${droppedSource.source.label()} skipped: over platform route budget)",
                )
            }

            val hasUnresolvedAsn = config.sources.any { resolved ->
                resolved.source.enabled &&
                    resolved.source is DirectRouteSource.Asn &&
                    resolved.cidrs.isEmpty()
            }
            if (hasUnresolvedAsn) {
                return RouteCheckResult(
                    outcome = RouteOutcome.RuleDataUnavailable,
                    ruleTarget = RouteRuleTarget.DirectRoutes,
                    detail = "Some enabled ASN rules have not resolved yet",
                    hasUnresolvedAsnWarning = true,
                )
            }

            return RouteCheckResult(
                outcome = RouteOutcome.Vpn,
                ruleTarget = RouteRuleTarget.DefaultTunnel,
                detail = "Default VPN tunnel route",
            )
        }

        // Routed Direct: attribute to the most specific effective exclusion.
        val tunPrefix = if (isV6) detailed.tunPrefixV6 else detailed.tunPrefixV4
        if (tunPrefix.containsIp(ipBytes)) {
            return RouteCheckResult(
                outcome = RouteOutcome.Direct,
                ruleTarget = RouteRuleTarget.DefaultTunnel,
                detail = "VPN interface subnet (${tunPrefix.asString()})",
            )
        }

        if (config.bypassLan) {
            val lanList = if (isV6) LanRanges.IPV6 else LanRanges.IPV4
            val matchedLan = lanList.filter { it.containsIp(ipBytes) }.maxByOrNull { it.prefixLength }
            if (matchedLan != null) {
                return RouteCheckResult(
                    outcome = RouteOutcome.Direct,
                    ruleTarget = RouteRuleTarget.BypassLan,
                    detail = "Bypass LAN (${matchedLan.asString()})",
                )
            }
        }

        val acceptedHit = findMatchingSource(
            ipBytes = ipBytes,
            config = config,
            sourceIds = detailed.acceptedSourceIds,
        )
        if (acceptedHit != null) {
            val detail = when (val src = acceptedHit.source) {
                is DirectRouteSource.Cidr -> "Direct CIDR: ${src.cidr.asString()}"
                is DirectRouteSource.Asn -> "Direct ASN AS${src.asn} (${acceptedHit.matchedCidr.asString()})"
                is DirectRouteSource.Domain -> "Direct domain: ${src.hostname}"
            }
            return RouteCheckResult(
                outcome = RouteOutcome.Direct,
                ruleTarget = RouteRuleTarget.DirectRoutes,
                detail = detail,
            )
        }

        return RouteCheckResult(
            outcome = RouteOutcome.Direct,
            ruleTarget = RouteRuleTarget.DirectRoutes,
            detail = "Excluded from VPN route plan",
        )
    }

    private data class SourceHit(
        val source: DirectRouteSource,
        val matchedCidr: Cidr,
    )

    private fun findMatchingSource(
        ipBytes: ByteArray,
        config: RoutingConfig,
        sourceIds: Set<String>,
    ): SourceHit? {
        if (sourceIds.isEmpty()) return null
        var best: SourceHit? = null
        for (resolved in config.sources) {
            if (!resolved.source.enabled || resolved.source.id !in sourceIds) continue
            val hit = resolved.cidrs
                .filter { it.containsIp(ipBytes) }
                .maxByOrNull { it.prefixLength }
                ?: continue
            if (best == null || hit.prefixLength > best.matchedCidr.prefixLength) {
                best = SourceHit(resolved.source, hit)
            }
        }
        return best
    }

    private fun Cidr.containsIp(ipBytes: ByteArray): Boolean =
        byteCount == ipBytes.size && normalize(ipBytes, prefixLength).contentEquals(networkBytes)
}
