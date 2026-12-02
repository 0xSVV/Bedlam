package ru.shapovalov.bedlam.core.routing.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.engine.DirectDnsPlanner
import ru.shapovalov.hysteria.api.DnsTransport

class DirectRouteValidationTest {

    @Test
    fun `domain normalization accepts valid hostnames and strips trailing dot`() {
        assertEquals("example.com", DirectRouteSource.Domain.normalizeOrNull("Example.COM."))
        assertEquals("sub.example.org", DirectRouteSource.Domain.normalizeOrNull("  sub.example.org  "))
        assertEquals(
            DirectRouteSource.Domain("1", "example.com", "", true, 0).dedupeKey(),
            DirectRouteSource.Domain("2", "EXAMPLE.COM.", "", true, 0).dedupeKey(),
        )
    }

    @Test
    fun `domain normalization rejects urls wildcards ips and malformed labels`() {
        assertNull(DirectRouteSource.Domain.normalizeOrNull("https://example.com"))
        assertNull(DirectRouteSource.Domain.normalizeOrNull("*.example.com"))
        assertNull(DirectRouteSource.Domain.normalizeOrNull("foo..bar"))
        assertNull(DirectRouteSource.Domain.normalizeOrNull("-bad.example.com"))
        assertNull(DirectRouteSource.Domain.normalizeOrNull("1.2.3.4"))
        assertNull(DirectRouteSource.Domain.normalizeOrNull("localhost"))
    }

    @Test
    fun `direct dns planner rejects non-ip bootstrap entries`() {
        val config = RoutingConfig(
            directDnsMode = DnsMode.Custom,
            directDnsTransport = DnsTransport.Https,
            directCustomDns = listOf("https://dns.example/dns-query"),
            directDnsBootstrap = mapOf("dns.example" to listOf("not-an-ip")),
        )
        assertThrows(IllegalArgumentException::class.java) {
            DirectDnsPlanner.plan(config, systemServers = emptyList())
        }
    }
}
