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
}
