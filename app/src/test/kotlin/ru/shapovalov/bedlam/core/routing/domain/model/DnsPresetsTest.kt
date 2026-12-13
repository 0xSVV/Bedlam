package ru.shapovalov.bedlam.core.routing.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.hysteria.api.DnsTransport

class DnsPresetsTest {

    @Test
    fun `every preset entry re-parses to itself under its supported transport`() {
        val presets = mapOf(
            DnsMode.AdGuard to DnsPresets::adGuard,
            DnsMode.Cloudflare to DnsPresets::cloudflare,
            DnsMode.CloudflareFamily to DnsPresets::cloudflareFamily,
            DnsMode.CloudflareSecurity to DnsPresets::cloudflareSecurity,
            DnsMode.Google to DnsPresets::google,
            DnsMode.OpenDns to DnsPresets::openDns,
            DnsMode.Quad9 to DnsPresets::quad9,
        )
        for ((mode, lookup) in presets) {
            for (transport in DnsPresets.supportedTransports(mode)) {
                for (server in lookup(transport)) {
                    assertEquals(
                        DnsServerParse.Valid(server),
                        DnsServer.parse(server, transport),
                        "$mode $transport $server",
                    )
                }
            }
        }
    }

    @Test
    fun `providers are ordered with System first, presets alphabetically, and Custom last`() {
        assertEquals(
            listOf(
                DnsMode.System,
                DnsMode.AdGuard,
                DnsMode.Cloudflare,
                DnsMode.CloudflareFamily,
                DnsMode.CloudflareSecurity,
                DnsMode.Google,
                DnsMode.OpenDns,
                DnsMode.Quad9,
                DnsMode.Custom,
            ),
            DnsMode.entries.toList(),
        )
    }

    @Test
    fun `plain presets keep four numeric endpoints on port 53`() {
        assertEquals(
            listOf("1.1.1.1:53", "1.0.0.1:53", "[2606:4700:4700::1111]:53", "[2606:4700:4700::1001]:53"),
            DnsPresets.cloudflare(DnsTransport.Udp),
        )
        assertEquals(
            listOf("1.1.1.2:53", "1.0.0.2:53", "[2606:4700:4700::1112]:53", "[2606:4700:4700::1002]:53"),
            DnsPresets.cloudflareSecurity(DnsTransport.Udp),
        )
        assertEquals(
            listOf("1.1.1.3:53", "1.0.0.3:53", "[2606:4700:4700::1113]:53", "[2606:4700:4700::1003]:53"),
            DnsPresets.cloudflareFamily(DnsTransport.Udp),
        )
        assertEquals(
            listOf("8.8.8.8:53", "8.8.4.4:53", "[2001:4860:4860::8888]:53", "[2001:4860:4860::8844]:53"),
            DnsPresets.google(DnsTransport.Tcp),
        )
        assertEquals(
            listOf("9.9.9.9:53", "149.112.112.112:53", "[2620:fe::9]:53", "[2620:fe::fe]:53"),
            DnsPresets.quad9(DnsTransport.Tcp),
        )
        assertEquals(DnsPresets.cloudflare(DnsTransport.Udp), DnsPresets.cloudflare(DnsTransport.Tcp))
        assertEquals(DnsPresets.cloudflareSecurity(DnsTransport.Udp), DnsPresets.cloudflareSecurity(DnsTransport.Tcp))
        assertEquals(DnsPresets.cloudflareFamily(DnsTransport.Udp), DnsPresets.cloudflareFamily(DnsTransport.Tcp))
        assertEquals(DnsPresets.google(DnsTransport.Udp), DnsPresets.google(DnsTransport.Tcp))
        assertEquals(DnsPresets.quad9(DnsTransport.Udp), DnsPresets.quad9(DnsTransport.Tcp))
    }

    @Test
    fun `dns over tls and https presets contain only provider hostnames`() {
        assertEquals(listOf("one.one.one.one:853"), DnsPresets.cloudflare(DnsTransport.Tls))
        assertEquals(listOf("https://one.one.one.one/dns-query"), DnsPresets.cloudflare(DnsTransport.Https))
        assertEquals(listOf("security.cloudflare-dns.com:853"), DnsPresets.cloudflareSecurity(DnsTransport.Tls))
        assertEquals(
            listOf("https://security.cloudflare-dns.com/dns-query"),
            DnsPresets.cloudflareSecurity(DnsTransport.Https),
        )
        assertEquals(listOf("family.cloudflare-dns.com:853"), DnsPresets.cloudflareFamily(DnsTransport.Tls))
        assertEquals(
            listOf("https://family.cloudflare-dns.com/dns-query"),
            DnsPresets.cloudflareFamily(DnsTransport.Https),
        )
        assertEquals(listOf("dns.google:853"), DnsPresets.google(DnsTransport.Tls))
        assertEquals(listOf("https://dns.google/dns-query"), DnsPresets.google(DnsTransport.Https))
        assertEquals(listOf("dns.sse.cisco.com:853"), DnsPresets.openDns(DnsTransport.Tls))
        assertEquals(listOf("https://doh.sse.cisco.com/dns-query"), DnsPresets.openDns(DnsTransport.Https))
        assertEquals(listOf("dns.quad9.net:853"), DnsPresets.quad9(DnsTransport.Tls))
        assertEquals(listOf("https://dns.quad9.net/dns-query"), DnsPresets.quad9(DnsTransport.Https))
        assertNull(DnsServer.literalHostOf(DnsPresets.cloudflare(DnsTransport.Tls).single()))
        assertNull(DnsServer.literalHostOf(DnsPresets.cloudflare(DnsTransport.Https).single()))
    }

    @Test
    fun `provider addresses back every numeric preset`() {
        val cloudflare = listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")
        val cloudflareSecurity = listOf("1.1.1.2", "1.0.0.2", "2606:4700:4700::1112", "2606:4700:4700::1002")
        val cloudflareFamily = listOf("1.1.1.3", "1.0.0.3", "2606:4700:4700::1113", "2606:4700:4700::1003")
        val google = listOf("8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844")
        val quad9 = listOf("9.9.9.9", "149.112.112.112", "2620:fe::9", "2620:fe::fe")
        assertEquals(cloudflare, DnsPresets.cloudflareAddresses())
        assertEquals(cloudflareSecurity, DnsPresets.cloudflareSecurityAddresses())
        assertEquals(cloudflareFamily, DnsPresets.cloudflareFamilyAddresses())
        assertEquals(google, DnsPresets.googleAddresses())
        assertEquals(quad9, DnsPresets.quad9Addresses())
        for (transport in listOf(DnsTransport.Udp, DnsTransport.Tcp)) {
            assertEquals(cloudflare, DnsPresets.cloudflare(transport).map { DnsServer.literalHostOf(it) }, "$transport")
            assertEquals(
                cloudflareSecurity,
                DnsPresets.cloudflareSecurity(transport).map { DnsServer.literalHostOf(it) },
                "$transport",
            )
            assertEquals(
                cloudflareFamily,
                DnsPresets.cloudflareFamily(transport).map { DnsServer.literalHostOf(it) },
                "$transport",
            )
            assertEquals(google, DnsPresets.google(transport).map { DnsServer.literalHostOf(it) }, "$transport")
            assertEquals(quad9, DnsPresets.quad9(transport).map { DnsServer.literalHostOf(it) }, "$transport")
        }
    }

    @Test
    fun `system resolvers only speak plain dns`() {
        assertEquals(listOf(DnsTransport.Udp, DnsTransport.Tcp), DnsPresets.supportedTransports(DnsMode.System))
        assertEquals(DnsTransport.entries.toList(), DnsPresets.supportedTransports(DnsMode.Custom))
        assertEquals(DnsTransport.Tcp, DnsPresets.effectiveTransport(DnsMode.System, DnsTransport.Https))
        assertEquals(DnsTransport.Udp, DnsPresets.effectiveTransport(DnsMode.System, DnsTransport.Udp))
        assertEquals(DnsTransport.Https, DnsPresets.effectiveTransport(DnsMode.Google, DnsTransport.Https))
    }

    @Test
    fun `dns over quic and http3 are custom-mode choices only`() {
        val presetModes = DnsMode.entries - listOf(DnsMode.System, DnsMode.Custom)
        for (mode in presetModes) {
            assertEquals(
                listOf(DnsTransport.Udp, DnsTransport.Tcp, DnsTransport.Tls, DnsTransport.Https),
                DnsPresets.supportedTransports(mode),
                "$mode",
            )
            assertTrue(DnsTransport.Doq !in DnsPresets.supportedTransports(mode), "$mode")
            assertTrue(DnsTransport.Http3 !in DnsPresets.supportedTransports(mode), "$mode")
            val expectedDoqFallback = if (mode == DnsMode.OpenDns) DnsTransport.Https else DnsTransport.Tls
            assertEquals(expectedDoqFallback, DnsPresets.effectiveTransport(mode, DnsTransport.Doq), "$mode")
            assertEquals(DnsTransport.Https, DnsPresets.effectiveTransport(mode, DnsTransport.Http3), "$mode")
        }
        assertTrue(DnsTransport.Doq in DnsPresets.supportedTransports(DnsMode.Custom))
        assertTrue(DnsTransport.Http3 in DnsPresets.supportedTransports(DnsMode.Custom))
        assertEquals(DnsTransport.Doq, DnsPresets.effectiveTransport(DnsMode.Custom, DnsTransport.Doq))
        assertEquals(DnsTransport.Http3, DnsPresets.effectiveTransport(DnsMode.Custom, DnsTransport.Http3))
        assertEquals(DnsTransport.Tcp, DnsPresets.effectiveTransport(DnsMode.System, DnsTransport.Doq))
        assertEquals(DnsTransport.Tcp, DnsPresets.effectiveTransport(DnsMode.System, DnsTransport.Http3))
    }
}
