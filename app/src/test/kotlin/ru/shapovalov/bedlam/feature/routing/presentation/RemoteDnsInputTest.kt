package ru.shapovalov.bedlam.feature.routing.presentation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.hysteria.api.DnsTransport

class RemoteDnsInputTest {

    @Test
    fun `validates custom remote DNS servers across transports`() {
        assertEquals(
            RemoteDnsValidation.EmptyServers,
            RemoteDnsInput.validate(DnsMode.Custom, DnsTransport.Tcp, "  "),
        )
        assertEquals(
            RemoteDnsValidation.InvalidServer("dns.1"),
            RemoteDnsInput.validate(DnsMode.Custom, DnsTransport.Tls, "dns.1"),
        )
        assertEquals(
            RemoteDnsValidation.Valid(listOf("9.9.9.9:53")),
            RemoteDnsInput.validate(DnsMode.Custom, DnsTransport.Tcp, "9.9.9.9"),
        )
        assertEquals(
            RemoteDnsValidation.Valid(listOf("https://1dot1dot1dot1.cloudflare-dns.com/dns-query")),
            RemoteDnsInput.validate(DnsMode.Custom, DnsTransport.Https, "1dot1dot1dot1.cloudflare-dns.com"),
        )
    }

    @Test
    fun `empty or unusable custom remote DNS reports Cloudflare as effective mode`() {
        val emptyCustom = RoutingConfig(dnsMode = DnsMode.Custom, customDns = emptyList())
        assertTrue(emptyCustom.isUsingRemoteDnsFallback)
        assertEquals(DnsMode.Cloudflare, emptyCustom.effectiveRemoteDnsMode)

        val mismatchedTransport = RoutingConfig(
            dnsMode = DnsMode.Custom,
            dnsTransport = DnsTransport.Udp,
            customDns = listOf("dns.quad9.net"),
        )
        assertTrue(mismatchedTransport.isUsingRemoteDnsFallback)
        assertEquals(DnsMode.Cloudflare, mismatchedTransport.effectiveRemoteDnsMode)

        val validCustom = RoutingConfig(
            dnsMode = DnsMode.Custom,
            dnsTransport = DnsTransport.Tls,
            customDns = listOf("dns.quad9.net"),
        )
        assertFalse(validCustom.isUsingRemoteDnsFallback)
        assertEquals(DnsMode.Custom, validCustom.effectiveRemoteDnsMode)
    }

    @Test
    fun tunnelDnsRejectsLocalResolversEvenInMixedLists() {
        for ((transport, servers) in listOf(
            DnsTransport.Https to "https://192.168.1.1/dns-query",
            DnsTransport.Tls to "dns.example.org,[fd00::1]:853",
            DnsTransport.Tcp to "9.9.9.9,192.168.1.1:5353",
            DnsTransport.Udp to "10.0.0.1",
        )) {
            assertEquals(RemoteDnsValidation.LanServer, RemoteDnsInput.validate(DnsMode.Custom, transport, servers))
        }
    }

    @Test
    fun mappedResolverAddressesFailInlineForTunnelAndDirectDns() {
        for (server in listOf("[::ffff:c0a8:101]:53", "[::ffff:101:101]:53")) {
            assertEquals(
                RemoteDnsValidation.InvalidServer(server),
                RemoteDnsInput.validate(DnsMode.Custom, DnsTransport.Tcp, "9.9.9.9,$server"),
            )
            assertEquals(
                DirectDnsValidation.InvalidServer(server),
                DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Tcp, server, ""),
            )
        }
    }
}
