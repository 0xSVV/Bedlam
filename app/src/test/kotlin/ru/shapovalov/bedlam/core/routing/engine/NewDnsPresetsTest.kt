package ru.shapovalov.bedlam.core.routing.engine

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.*
import ru.shapovalov.hysteria.api.DnsTransport

class NewDnsPresetsTest {
    @Test fun `OpenDNS supports TLS and keeps separate TLS and HTTPS bootstrap addresses`() {
        val mode = DnsMode.valueOf("OpenDns")
        assertEquals(listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https), DnsPresets.supportedTransports(mode))
        assertEquals(DnsTransport.Tls, DnsPresets.effectiveTransport(mode, DnsTransport.Tls))
        val plain = DirectDnsPlanner.plan(RoutingConfig(directDnsMode = mode), emptyList())
        assertTrue("208.67.222.222:53" in plain.servers)
        val secure = DirectDnsPlanner.plan(RoutingConfig(directDnsMode = mode, directDnsTransport = DnsTransport.Https), emptyList())
        assertEquals(listOf("https://doh.sse.cisco.com/dns-query"), secure.servers)
        assertTrue("146.112.41.2" in secure.bootstrap.getValue("doh.sse.cisco.com"))
        val tls = DirectDnsPlanner.plan(RoutingConfig(directDnsMode = mode, directDnsTransport = DnsTransport.Tls), emptyList())
        assertEquals(DnsTransport.Tls, tls.transport)
        assertEquals(listOf("dns.sse.cisco.com:853"), tls.servers)
        assertEquals(
            mapOf("dns.sse.cisco.com" to listOf("208.67.222.222", "208.67.220.220", "2620:119:35::35", "2620:119:53::53")),
            tls.bootstrap,
        )
    }

    @Test fun `AdGuard uses filtering service with bootstrap for both encrypted transports`() {
        val mode = DnsMode.valueOf("AdGuard")
        assertEquals(listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https), DnsPresets.supportedTransports(mode))
        for (transport in DnsPresets.supportedTransports(mode)) {
            val plan = DirectDnsPlanner.plan(RoutingConfig(directDnsMode = mode, directDnsTransport = transport), emptyList())
            assertTrue(plan.servers.all { DnsServer.normalizeOrNull(it, transport) == it })
            if (transport in listOf(DnsTransport.Tls, DnsTransport.Https)) {
                assertEquals(listOf("94.140.14.14", "94.140.15.15", "2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff"), plan.bootstrap.getValue("dns.adguard-dns.com"))
            } else assertTrue("94.140.14.14:53" in plan.servers)
        }
    }

    @Test fun `Cloudflare Security and Family presets plan direct DNS with matching bootstrap addresses`() {
        val cases = listOf(
            Triple(
                DnsMode.CloudflareSecurity,
                "security.cloudflare-dns.com",
                listOf("1.1.1.2", "1.0.0.2", "2606:4700:4700::1112", "2606:4700:4700::1002"),
            ),
            Triple(
                DnsMode.CloudflareFamily,
                "family.cloudflare-dns.com",
                listOf("1.1.1.3", "1.0.0.3", "2606:4700:4700::1113", "2606:4700:4700::1003"),
            ),
        )
        for ((mode, host, addresses) in cases) {
            assertEquals(listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https), DnsPresets.supportedTransports(mode))
            for (transport in DnsPresets.supportedTransports(mode)) {
                val plan = DirectDnsPlanner.plan(RoutingConfig(directDnsMode = mode, directDnsTransport = transport), emptyList())
                assertTrue(plan.servers.all { DnsServer.normalizeOrNull(it, transport) == it })
                when (transport) {
                    DnsTransport.Tls -> {
                        assertEquals(listOf("$host:853"), plan.servers)
                        assertEquals(addresses, plan.bootstrap.getValue(host))
                    }
                    DnsTransport.Https -> {
                        assertEquals(listOf("https://$host/dns-query"), plan.servers)
                        assertEquals(addresses, plan.bootstrap.getValue(host))
                    }
                    else -> assertTrue("${addresses.first()}:53" in plan.servers)
                }
            }
        }
    }

    @Test fun `Quad9 preset plans direct DNS with bootstrap for both encrypted transports`() {
        val mode = DnsMode.Quad9
        val addresses = listOf("9.9.9.9", "149.112.112.112", "2620:fe::9", "2620:fe::fe")
        assertEquals(listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https), DnsPresets.supportedTransports(mode))
        for (transport in DnsPresets.supportedTransports(mode)) {
            val plan = DirectDnsPlanner.plan(RoutingConfig(directDnsMode = mode, directDnsTransport = transport), emptyList())
            assertTrue(plan.servers.all { DnsServer.normalizeOrNull(it, transport) == it })
            when (transport) {
                DnsTransport.Tls -> {
                    assertEquals(listOf("dns.quad9.net:853"), plan.servers)
                    assertEquals(addresses, plan.bootstrap.getValue("dns.quad9.net"))
                }
                DnsTransport.Https -> {
                    assertEquals(listOf("https://dns.quad9.net/dns-query"), plan.servers)
                    assertEquals(addresses, plan.bootstrap.getValue("dns.quad9.net"))
                }
                else -> assertTrue("9.9.9.9:53" in plan.servers)
            }
        }
    }
}
