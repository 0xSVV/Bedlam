package ru.shapovalov.bedlam.core.routing.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.hysteria.api.DnsTransport

class RouteCheckerTest {

    private fun planner(
        supportsExcludeRoute: Boolean = true,
        maxTotalRoutes: Int = RoutePlanner.DEFAULT_MAX_TOTAL_ROUTES,
    ): RoutePlanner = RoutePlanner.offlineDefault(
        supportsExcludeRoute = supportsExcludeRoute,
        maxTotalRoutes = maxTotalRoutes,
    )

    private fun eval(
        dest: String,
        appKind: RouteCheckAppKind = RouteCheckAppKind.OtherApp,
        config: RoutingConfig = RoutingConfig(),
        appFilter: AppFilter = AppFilter(),
        appliedAppPolicy: AppliedAppPolicy? = null,
        lockdownEnabled: Boolean = false,
        routePlanner: RoutePlanner = planner(),
    ): RouteCheckResult = RouteChecker.evaluate(
        rawDestination = dest,
        appKind = appKind,
        config = config,
        appFilter = appFilter,
        appliedAppPolicy = appliedAppPolicy,
        lockdownEnabled = lockdownEnabled,
        routePlanner = routePlanner,
    )

    @Test
    fun `public IPv4 routes through VPN by default`() {
        val result = eval("1.1.1.1")
        assertEquals(RouteOutcome.Vpn, result.outcome)
    }

    @Test
    fun `LAN address bypasses VPN when bypassLan is enabled`() {
        val result = eval("192.168.1.1", config = RoutingConfig(bypassLan = true))
        assertEquals(RouteOutcome.Direct, result.outcome)
        assertEquals(RouteRuleTarget.BypassLan, result.ruleTarget)
    }

    @Test
    fun `allowlist excludes Bedlam and unselected apps, and respects lockdown`() {
        val filter = AppFilter(AppFilterMode.Allowlist, setOf("com.example.browser"))
        val applied = AppliedAppPolicy.Allowlist(
            appliedCount = 1,
            requestedCount = 1,
            bedlamOnlyFallback = false,
        )

        assertEquals(
            RouteOutcome.Vpn,
            eval("203.0.113.8", RouteCheckAppKind.SelectedApp, appFilter = filter, appliedAppPolicy = applied).outcome,
        )
        assertEquals(
            RouteOutcome.Direct,
            eval("203.0.113.8", RouteCheckAppKind.Bedlam, appFilter = filter, appliedAppPolicy = applied).outcome,
        )
        assertEquals(
            RouteOutcome.Direct,
            eval("203.0.113.8", RouteCheckAppKind.UnselectedApp, appFilter = filter, appliedAppPolicy = applied).outcome,
        )
        assertEquals(
            RouteOutcome.MayBeBlockedLockdown,
            eval(
                "203.0.113.8",
                RouteCheckAppKind.Bedlam,
                appFilter = filter,
                appliedAppPolicy = applied,
                lockdownEnabled = true,
            ).outcome,
        )
    }

    @Test
    fun `empty allowlist and all-missing allowlist fall back to Bedlam only`() {
        val emptyAllowlist = AppFilter(AppFilterMode.Allowlist, emptySet())
        assertEquals(
            RouteOutcome.Vpn,
            eval("203.0.113.8", RouteCheckAppKind.Bedlam, appFilter = emptyAllowlist).outcome,
        )
        assertEquals(
            RouteOutcome.Direct,
            eval("203.0.113.8", RouteCheckAppKind.SelectedApp, appFilter = emptyAllowlist).outcome,
        )

        val missingSaved = AppFilter(AppFilterMode.Allowlist, setOf("com.missing.app"))
        val missingApplied = AppliedAppPolicy.Allowlist(
            appliedCount = 0,
            requestedCount = 1,
            missingPackages = setOf("com.missing.app"),
            bedlamOnlyFallback = true,
        )
        assertEquals(
            RouteCheckPolicySource.AppliedBedlamOnlyFallback,
            RouteChecker.policySource(missingSaved, missingApplied),
        )
        assertEquals(
            RouteOutcome.Vpn,
            eval("203.0.113.8", RouteCheckAppKind.Bedlam, appFilter = missingSaved, appliedAppPolicy = missingApplied).outcome,
        )
        assertEquals(
            RouteOutcome.Direct,
            eval("203.0.113.8", RouteCheckAppKind.SelectedApp, appFilter = missingSaved, appliedAppPolicy = missingApplied).outcome,
        )
        assertEquals(
            RouteOutcome.MayBeBlockedLockdown,
            eval(
                "203.0.113.8",
                RouteCheckAppKind.SelectedApp,
                appFilter = missingSaved,
                appliedAppPolicy = missingApplied,
                lockdownEnabled = true,
            ).outcome,
        )
    }

    @Test
    fun `blocklist excludes selected apps and keeps Bedlam and unselected apps on VPN`() {
        val filter = AppFilter(AppFilterMode.Blocklist, setOf("com.example.bank"))
        val applied = AppliedAppPolicy.Blocklist(appliedCount = 1, requestedCount = 1)
        assertEquals(
            RouteOutcome.Direct,
            eval("203.0.113.8", RouteCheckAppKind.SelectedApp, appFilter = filter, appliedAppPolicy = applied).outcome,
        )
        assertEquals(
            RouteOutcome.MayBeBlockedLockdown,
            eval(
                "203.0.113.8",
                RouteCheckAppKind.SelectedApp,
                appFilter = filter,
                appliedAppPolicy = applied,
                lockdownEnabled = true,
            ).outcome,
        )
        assertEquals(
            RouteOutcome.Vpn,
            eval("203.0.113.8", RouteCheckAppKind.Bedlam, appFilter = filter, appliedAppPolicy = applied).outcome,
        )
        assertEquals(
            RouteOutcome.Vpn,
            eval("203.0.113.8", RouteCheckAppKind.UnselectedApp, appFilter = filter, appliedAppPolicy = applied).outcome,
        )
    }

    @Test
    fun `IPv6 honors disabled and direct modes`() {
        assertEquals(
            RouteOutcome.BlockedIpv6,
            eval("2606:4700:4700::1111", config = RoutingConfig(ipv6Mode = Ipv6Mode.Disabled)).outcome,
        )
        assertEquals(
            RouteOutcome.Direct,
            eval("2606:4700:4700::1111", config = RoutingConfig(ipv6Mode = Ipv6Mode.BypassOnly)).outcome,
        )
    }

    @Test
    fun `domain matching is exact and normalizes case, trailing dot, and IDNA like Go dns_policy`() {
        val exactRule = ResolvedSource(
            source = DirectRouteSource.Domain("1", "Example.COM.", "", true, 0),
            cidrs = emptyList(),
            lastResolvedMillis = 1L,
            lastError = null,
        )
        val idnRule = ResolvedSource(
            source = DirectRouteSource.Domain("2", "bücher.example", "", true, 1),
            cidrs = emptyList(),
            lastResolvedMillis = 1L,
            lastError = null,
        )
        val config = RoutingConfig(sources = listOf(exactRule, idnRule))

        // Exact matches (case, trailing dot, IDN unicode & punycode)
        assertEquals(RouteOutcome.Direct, eval("example.com", config = config).outcome)
        assertEquals(RouteOutcome.Direct, eval("Example.COM.", config = config).outcome)
        assertEquals(RouteOutcome.Direct, eval("bücher.example", config = config).outcome)
        assertEquals(RouteOutcome.Direct, eval("xn--bcher-kva.example", config = config).outcome)
        assertEquals(RouteOutcome.Direct, eval("XN--BCHER-KVA.EXAMPLE.", config = config).outcome)

        // Subdomains and unrelated names must NOT match parent domain rule
        assertEquals(RouteOutcome.NeedsDnsResult, eval("www.example.com", config = config).outcome)
        assertEquals(RouteOutcome.NeedsDnsResult, eval("sub.bücher.example", config = config).outcome)
        assertEquals(RouteOutcome.NeedsDnsResult, eval("notexample.com", config = config).outcome)
    }

    @Test
    fun `tunnel DNS resolver host route beats overlapping direct CIDR on both planning paths`() {
        val directSubnet = ResolvedSource(
            source = DirectRouteSource.Cidr("subnet", Cidr.parse("192.0.2.0/24"), "", true, 0),
            cidrs = listOf(Cidr.parse("192.0.2.0/24")),
            lastResolvedMillis = 1L,
            lastError = null,
        )
        val config = RoutingConfig(
            dnsMode = DnsMode.Custom,
            dnsTransport = DnsTransport.Tcp,
            customDns = listOf("192.0.2.1:53", "192.0.2.2:53"),
            sources = listOf(directSubnet),
        )

        for (supportsExclude in listOf(true, false)) {
            val routePlanner = planner(supportsExcludeRoute = supportsExclude)
            val resolverResult = eval("192.0.2.1", config = config, routePlanner = routePlanner)
            assertEquals(RouteOutcome.Vpn, resolverResult.outcome, "supportsExclude=$supportsExclude")
            assertTrue(resolverResult.detail.contains("192.0.2.1/32"), "supportsExclude=$supportsExclude")

            val siblingResult = eval("192.0.2.99", config = config, routePlanner = routePlanner)
            assertEquals(RouteOutcome.Direct, siblingResult.outcome, "supportsExclude=$supportsExclude")
            assertEquals(RouteRuleTarget.DirectRoutes, siblingResult.ruleTarget, "supportsExclude=$supportsExclude")
        }
    }

    @Test
    fun `over-budget direct source is skipped on both planning paths and checker reports VPN`() {
        // Use non-contiguous /24 blocks so PrefixSet cannot coalesce them below the 10-route budget.
        val largeCidrs = List(20) { index -> Cidr.parse("198.51.${index * 2}.0/24") }
        val overBudget = ResolvedSource(
            source = DirectRouteSource.Asn("big", 64501, "", true, 0),
            cidrs = largeCidrs,
            lastResolvedMillis = 1L,
            lastError = null,
        )
        val config = RoutingConfig(
            bypassLan = false,
            ipv6Mode = Ipv6Mode.Disabled,
            sources = listOf(overBudget),
        )

        for (supportsExclude in listOf(true, false)) {
            // Budget tight enough to reject the 20 non-contiguous CIDRs on both planning paths.
            val tightPlanner = planner(supportsExcludeRoute = supportsExclude, maxTotalRoutes = 10)
            val result = eval("198.51.0.42", config = config, routePlanner = tightPlanner)
            assertEquals(RouteOutcome.Vpn, result.outcome, "supportsExclude=$supportsExclude")
            assertTrue(
                result.detail.contains("budget", ignoreCase = true),
                "Expected budget explanation for supportsExclude=$supportsExclude, got: ${result.detail}",
            )
        }
    }

    @Test
    fun `unresolved ASN reports RuleDataUnavailable and unbuildable plan reports Unknown`() {
        val unresolvedAsn = ResolvedSource(
            source = DirectRouteSource.Asn("3", 64500, "", true, 0),
            cidrs = emptyList(),
            lastResolvedMillis = 0L,
            lastError = null,
        )
        assertEquals(
            RouteOutcome.RuleDataUnavailable,
            eval("8.8.8.8", config = RoutingConfig(sources = listOf(unresolvedAsn))).outcome,
        )

        val brokenDirectDnsConfig = RoutingConfig(
            directDnsMode = DnsMode.Custom,
            directDnsTransport = DnsTransport.Tls,
            directCustomDns = listOf("dns.example"),
            directDnsBootstrap = emptyMap(),
        )
        val uncertain = eval("203.0.113.8", config = brokenDirectDnsConfig)
        assertEquals(RouteOutcome.Unknown, uncertain.outcome)
    }

    @Test
    fun invalidIpLiteralsAreNotReportedAsRouted() {
        listOf("2001:db8::00001", "192.0.2.001", "1:2:3:4:5:6:7::8", "[2001:db8::1").forEach {
            assertEquals(RouteOutcome.Unknown, eval(it).outcome, it)
            val outsideVpn = AppFilter(AppFilterMode.Allowlist, emptySet())
            assertEquals(RouteOutcome.Unknown, eval(it, appFilter = outsideVpn).outcome, it)
        }
    }

    @Test
    fun protectedResolverHostWinsOverExactDirectRulesOnBothPlatforms() {
        val cidrs = listOf(
            "1.1.1.1/32", "1.1.1.2/32",
            "2606:4700:4700::1111/128", "2606:4700:4700::1112/128",
        ).map(Cidr::parse)
        val source = ResolvedSource(
            DirectRouteSource.Asn("test", 64500, "", true, 0), cidrs, 1L, null,
        )
        val config = RoutingConfig(sources = listOf(source))
        for (supportsExclude in listOf(true, false)) {
            val routePlanner = planner(supportsExclude)
            val plan = routePlanner.plan(config, AppFilter())
            assertTrue(plan.claimedV4.intersect(plan.excludedV4.toSet()).isEmpty())
            assertTrue(plan.claimedV6.intersect(plan.excludedV6.toSet()).isEmpty())
            fun outcome(ip: String) = eval(ip, config = config, routePlanner = routePlanner).outcome
            assertEquals(RouteOutcome.Vpn, outcome("1.1.1.1"))
            assertEquals(RouteOutcome.Vpn, outcome("2606:4700:4700::1111"))
            assertEquals(RouteOutcome.Direct, outcome("1.1.1.2"))
            assertEquals(RouteOutcome.Direct, outcome("2606:4700:4700::1112"))
        }
    }
}
