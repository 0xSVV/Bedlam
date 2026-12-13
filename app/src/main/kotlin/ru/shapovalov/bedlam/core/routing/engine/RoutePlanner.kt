package ru.shapovalov.bedlam.core.routing.engine

import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.DnsPresets
import ru.shapovalov.bedlam.core.routing.domain.model.DnsServer
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutePlan
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.hysteria.api.DnsTransport
import ru.shapovalov.hysteria.api.DnsUpstream
import ru.shapovalov.hysteria.api.TunConfig

data class DetailedRoutePlan(
    val plan: RoutePlan,
    val tunPrefixV4: Cidr.V4,
    val tunPrefixV6: Cidr.V6,
    val resolverRoutesV4: List<Cidr.V4>,
    val resolverRoutesV6: List<Cidr.V6>,
    val acceptedSourceIds: Set<String>,
    val droppedOverBudgetSourceIds: Set<String>,
)

class RoutePlanner(
    private val supportsExcludeRoute: Boolean,
    private val tunPrefixV4: Cidr.V4,
    private val tunPrefixV6: Cidr.V6,
    private val resolverV4: String,
    private val resolverV6: String,
    private val maxTotalRoutes: Int = DEFAULT_MAX_TOTAL_ROUTES,
    private val systemDnsServers: () -> List<String> = { emptyList() },
) {

    fun plan(
        config: RoutingConfig,
        appFilter: AppFilter,
        directSystemDnsServers: List<String> = emptyList(),
    ): RoutePlan = planDetailed(config, appFilter, directSystemDnsServers).plan

    fun planDetailed(
        config: RoutingConfig,
        appFilter: AppFilter,
        directSystemDnsServers: List<String> = emptyList(),
    ): DetailedRoutePlan {
        val directDns = DirectDnsPlanner.plan(config, directSystemDnsServers)
        val ipv6Enabled = config.ipv6Mode == Ipv6Mode.Enabled
        val baseV4 = listOf(IPV4_DEFAULT)
        // Disabled still claims ::/0 so v6 sinks into the TUN (where the native
        // layer rejects it) instead of leaking around the VPN. Only BypassOnly
        // deliberately lets v6 take the underlying network.
        val baseV6 =
            if (config.ipv6Mode == Ipv6Mode.BypassOnly) emptyList() else listOf(IPV6_DEFAULT)

        val systemExclusionsV4 = listOf<Cidr.V4>(tunPrefixV4)
        val systemExclusionsV6 = listOf<Cidr.V6>(tunPrefixV6)

        val lanExclusionsV4 = if (config.bypassLan) LanRanges.IPV4 else emptyList()
        val lanExclusionsV6 = if (config.bypassLan && config.ipv6Mode != Ipv6Mode.Disabled) {
            LanRanges.IPV6
        } else {
            emptyList()
        }

        val transport = DnsPresets.effectiveTransport(config.dnsMode, config.dnsTransport)
        // A resolver on the user's own network is unreachable from the Hysteria
        // server, so it stays a direct resolver: advertised to Android as-is
        // and left to the LAN bypass, exactly as before the tunnel took over.
        val lanDns = lanDnsServers(config, transport)
        val upstream = resolveDnsUpstream(config, transport, lanDns)

        val dnsServers = listOf(resolverV4) +
                (if (ipv6Enabled) listOf(resolverV6) else emptyList()) +
                lanDns.filter { ipv6Enabled || ':' !in it }

        // The on-TUN resolver sits inside the excluded TUN prefix; a host route
        // beats the exclusion (longest prefix wins) so the OS keeps sending DNS
        // to it. Upstream resolvers are claimed too: an app with a hard-coded
        // resolver must still reach the TUN even when a direct-route source
        // covers that address, or its DNS would leave in plaintext.
        val upstreamRoutes = upstreamHostRoutes(upstream.routeAddresses)
        val resolverRoutesV4 = listOf(Cidr.parseV4("$resolverV4/32")) +
                upstreamRoutes.filterIsInstance<Cidr.V4>()
        val resolverRoutesV6 = if (ipv6Enabled) {
            listOf(Cidr.parseV6("$resolverV6/128")) + upstreamRoutes.filterIsInstance<Cidr.V6>()
        } else {
            emptyList()
        }

        val enabledSources = config.sources
            .filter {
                it.source.enabled &&
                    it.source !is ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource.Domain &&
                    it.cidrs.isNotEmpty()
            }
            .sortedBy { it.cidrs.size }

        val acceptedSourceIds = linkedSetOf<String>()
        val droppedOverBudgetSourceIds = linkedSetOf<String>()

        val plan = if (supportsExcludeRoute) {
            val fixedClaimed = baseV4.size + baseV6.size + resolverRoutesV4.size + resolverRoutesV6.size
            var excludedV4 = CidrMath.PrefixSet.EMPTY_V4
                .addAll(systemExclusionsV4)
                .addAll(lanExclusionsV4)
            var excludedV6 = CidrMath.PrefixSet.EMPTY_V6
                .addAll(systemExclusionsV6)
                .addAll(lanExclusionsV6)
            for (resolved in enabledSources) {
                val sourceV4 = resolved.cidrs.filterIsInstance<Cidr.V4>()
                val sourceV6 = if (config.ipv6Mode == Ipv6Mode.Disabled) {
                    emptyList()
                } else {
                    resolved.cidrs.filterIsInstance<Cidr.V6>()
                }
                val candidateV4 = excludedV4.addAll(sourceV4)
                val candidateV6 = excludedV6.addAll(sourceV6)
                val projectedTotal = fixedClaimed + candidateV4.size + candidateV6.size
                if (projectedTotal > maxTotalRoutes) {
                    android.util.Log.w(
                        TAG,
                        "Source dropped (over budget): ${resolved.source.label()} " +
                            "(would require $projectedTotal routes, limit $maxTotalRoutes)",
                    )
                    droppedOverBudgetSourceIds += resolved.source.id
                    continue
                }
                acceptedSourceIds += resolved.source.id
                excludedV4 = candidateV4
                excludedV6 = candidateV6
            }
            RoutePlan(
                claimedV4 = baseV4 + resolverRoutesV4,
                claimedV6 = baseV6 + resolverRoutesV6,
                excludedV4 = excludedV4.toListV4(),
                excludedV6 = excludedV6.toListV6(),
                dnsServers = dnsServers,
                dnsUpstream = upstream.dnsUpstream,
                appFilter = appFilter,
                ipv6Enabled = ipv6Enabled,
                ipv6Mode = config.ipv6Mode,
                dnsCacheEnabled = config.dnsCacheEnabled,
                directDns = directDns,
                mtu = RoutingConfig.resolveMtu(config.mtu),
            )
        } else {
            // Pre-API 33 lacks VpnService.Builder.excludeRoute(), so exclusions expand into
            // claimed route fragments. Enforce maxTotalRoutes against the exact post-subtraction
            // claimed route count so Binder establish() and netd never overflow.
            var claimedV4 = CidrMath.PrefixSet.EMPTY_V4
                .addAll(baseV4)
                .removeAll(systemExclusionsV4)
                .removeAll(lanExclusionsV4)
            var claimedV6 = CidrMath.PrefixSet.EMPTY_V6
                .addAll(baseV6)
                .removeAll(systemExclusionsV6)
                .removeAll(lanExclusionsV6)
            for (resolved in enabledSources) {
                val sourceV4 = resolved.cidrs.filterIsInstance<Cidr.V4>()
                val sourceV6 = if (config.ipv6Mode == Ipv6Mode.Disabled) {
                    emptyList()
                } else {
                    resolved.cidrs.filterIsInstance<Cidr.V6>()
                }
                val candidateV4 = claimedV4.removeAll(sourceV4)
                val candidateV6 = claimedV6.removeAll(sourceV6)
                val projectedTotal =
                    candidateV4.addAll(resolverRoutesV4).size + candidateV6.addAll(resolverRoutesV6).size
                if (projectedTotal > maxTotalRoutes) {
                    android.util.Log.w(
                        TAG,
                        "Source dropped (post-subtraction over budget): ${resolved.source.label()} " +
                            "(would produce $projectedTotal routes, limit $maxTotalRoutes)",
                    )
                    droppedOverBudgetSourceIds += resolved.source.id
                    continue
                }
                acceptedSourceIds += resolved.source.id
                claimedV4 = candidateV4
                claimedV6 = candidateV6
            }
            RoutePlan(
                claimedV4 = claimedV4.addAll(resolverRoutesV4).toListV4(),
                claimedV6 = claimedV6.addAll(resolverRoutesV6).toListV6(),
                excludedV4 = emptyList(),
                excludedV6 = emptyList(),
                dnsServers = dnsServers,
                dnsUpstream = upstream.dnsUpstream,
                appFilter = appFilter,
                ipv6Enabled = ipv6Enabled,
                ipv6Mode = config.ipv6Mode,
                dnsCacheEnabled = config.dnsCacheEnabled,
                directDns = directDns,
                mtu = RoutingConfig.resolveMtu(config.mtu),
            )
        }

        return DetailedRoutePlan(
            plan = plan,
            tunPrefixV4 = tunPrefixV4,
            tunPrefixV6 = tunPrefixV6,
            resolverRoutesV4 = resolverRoutesV4,
            resolverRoutesV6 = resolverRoutesV6,
            acceptedSourceIds = acceptedSourceIds,
            droppedOverBudgetSourceIds = droppedOverBudgetSourceIds,
        )
    }

    private fun resolveDnsUpstream(
        config: RoutingConfig,
        transport: DnsTransport,
        lanDns: List<String>,
    ): ResolvedUpstream = when (config.dnsMode) {
        DnsMode.System -> serverListUpstream(
            transport,
            systemDnsServers()
                .sortedBy { ':' in it }
                .mapNotNull { DnsServer.normalizeOrNull(it, transport) },
        )

        DnsMode.AdGuard -> ResolvedUpstream(
            dnsUpstream = DnsUpstream(transport, DnsPresets.adGuard(transport)),
            routeAddresses = DnsPresets.adGuardAddresses(),
        )
        DnsMode.Cloudflare -> cloudflareUpstream(transport)
        DnsMode.CloudflareFamily -> ResolvedUpstream(
            dnsUpstream = DnsUpstream(transport, DnsPresets.cloudflareFamily(transport)),
            routeAddresses = DnsPresets.cloudflareFamilyAddresses(),
        )
        DnsMode.CloudflareSecurity -> ResolvedUpstream(
            dnsUpstream = DnsUpstream(transport, DnsPresets.cloudflareSecurity(transport)),
            routeAddresses = DnsPresets.cloudflareSecurityAddresses(),
        )
        DnsMode.Google -> googleUpstream(transport)
        DnsMode.OpenDns -> ResolvedUpstream(
            dnsUpstream = DnsUpstream(transport, DnsPresets.openDns(transport)),
            routeAddresses = DnsPresets.openDnsAddresses() + DnsPresets.openDnsHttpsAddresses(),
        )
        DnsMode.Quad9 -> ResolvedUpstream(
            dnsUpstream = DnsUpstream(transport, DnsPresets.quad9(transport)),
            routeAddresses = DnsPresets.quad9Addresses(),
        )
        DnsMode.Custom -> serverListUpstream(
            transport,
            config.customDns
                .mapNotNull { DnsServer.normalizeOrNull(it, transport) }
                .filterNot { normalized ->
                    DnsServer.literalHostOf(normalized)?.let { it in lanDns } == true
                },
        )
    }

    private fun serverListUpstream(transport: DnsTransport, servers: List<String>): ResolvedUpstream {
        if (servers.isNotEmpty()) {
            return ResolvedUpstream(
                dnsUpstream = DnsUpstream(transport, servers),
                routeAddresses = servers.mapNotNull { DnsServer.literalHostOf(it) },
            )
        }
        // No usable server. Fall back to Cloudflare using the closest transport the preset supports.
        return cloudflareUpstream(DnsPresets.effectiveTransport(DnsMode.Cloudflare, transport))
    }

    private fun cloudflareUpstream(transport: DnsTransport): ResolvedUpstream = ResolvedUpstream(
        dnsUpstream = DnsUpstream(transport, DnsPresets.cloudflare(transport)),
        routeAddresses = DnsPresets.cloudflareAddresses(),
    )

    private fun googleUpstream(transport: DnsTransport): ResolvedUpstream = ResolvedUpstream(
        dnsUpstream = DnsUpstream(transport, DnsPresets.google(transport)),
        routeAddresses = DnsPresets.googleAddresses(),
    )

    private fun lanDnsServers(config: RoutingConfig, transport: DnsTransport): List<String> {
        if (config.dnsMode != DnsMode.Custom) return emptyList()
        return config.customDns
            .mapNotNull { DnsServer.normalizeOrNull(it, transport) }
            .mapNotNull { DnsServer.literalHostOf(it) }
            .filter { host -> Cidr.parseOrNull(hostRoute(host))?.let(::isLanAddress) == true }
            .distinct()
    }

    private fun upstreamHostRoutes(addresses: List<String>): List<Cidr> =
        addresses
            .distinct()
            .mapNotNull { Cidr.parseOrNull(hostRoute(it)) }
            .filterNot(::isLanAddress)

    private fun hostRoute(host: String): String = "$host/${if (':' in host) 128 else 32}"

    private fun isLanAddress(c: Cidr): Boolean = when (c) {
        is Cidr.V4 -> LanRanges.IPV4.any { CidrMath.contains(it, c) }
        is Cidr.V6 -> LanRanges.IPV6.any { CidrMath.contains(it, c) }
    }

    private class ResolvedUpstream(
        val dnsUpstream: DnsUpstream,
        val routeAddresses: List<String>,
    )

    companion object {
        private const val TAG = "RoutePlanner"
        const val DEFAULT_MAX_TOTAL_ROUTES: Int = 8192

        val IPV4_DEFAULT: Cidr.V4 = Cidr.parseV4("0.0.0.0/0")
        val IPV6_DEFAULT: Cidr.V6 = Cidr.parseV6("::/0")

        fun offlineDefault(
            supportsExcludeRoute: Boolean = true,
            maxTotalRoutes: Int = DEFAULT_MAX_TOTAL_ROUTES,
            systemDnsServers: () -> List<String> = { emptyList() },
        ): RoutePlanner = RoutePlanner(
            supportsExcludeRoute = supportsExcludeRoute,
            tunPrefixV4 = Cidr.parseV4(TunConfig.IPV4_CIDR),
            tunPrefixV6 = Cidr.parseV6(TunConfig.IPV6_CIDR),
            resolverV4 = TunConfig.IPV4_DNS_ADDRESS,
            resolverV6 = TunConfig.IPV6_DNS_ADDRESS,
            maxTotalRoutes = maxTotalRoutes,
            systemDnsServers = systemDnsServers,
        )
    }
}
