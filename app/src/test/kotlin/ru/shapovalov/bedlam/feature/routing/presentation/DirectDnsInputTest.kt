package ru.shapovalov.bedlam.feature.routing.presentation

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.hysteria.api.DnsTransport

class DirectDnsInputTest {
    @Test
    fun `custom encrypted hostname matching ignores case without changing URL path`() {
        for (transport in listOf(DnsTransport.Tls, DnsTransport.Https)) {
            val endpoint = if (transport == DnsTransport.Tls) "DNS.Example:853"
                else "https://DNS.Example/DNS-query?Token=AbC"
            DirectDnsInput.parse(
                DnsMode.Custom, transport, endpoint, "Dns.Example=192.0.2.53",
            ).apply {
                assertEquals(listOf(endpoint), servers)
                assertEquals(mapOf("dns.example" to listOf("192.0.2.53")), bootstrap)
            }
        }
    }

    @Test
    fun `plain DNS ignores hidden malformed bootstrap drafts`() {
        for (transport in listOf(DnsTransport.Udp, DnsTransport.Tcp)) {
            DirectDnsInput.parse(
                DnsMode.Custom, transport, "9.9.9.9", "unfinished bootstrap",
            ).apply {
                assertEquals(listOf("9.9.9.9:53"), servers)
                assertTrue(bootstrap.isEmpty())
            }
        }
    }

    @Test
    fun `encrypted custom endpoint preserves hostname and validates bootstrap addresses`() {
        DirectDnsInput.parse(
            DnsMode.Custom, DnsTransport.Https,
            "https://dns.example/dns-query",
            "dns.example=192.0.2.1, 2001:db8::53",
        ).apply {
            assertEquals(listOf("https://dns.example/dns-query"), servers)
            assertEquals(mapOf("dns.example" to listOf("192.0.2.1", "2001:db8::53")), bootstrap)
        }
    }

    @Test
    fun `incomplete or malformed encrypted configuration is never accepted`() {
        listOf("", "dns.example=other.example", "dns.example=", "dns.example=192.0.2.1\ndns.example=192.0.2.2").forEach { bootstrap ->
            assertThrows(IllegalArgumentException::class.java) {
                DirectDnsInput.parse(DnsMode.Custom, DnsTransport.Tls, "dns.example", bootstrap)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            DirectDnsInput.parse(DnsMode.Custom, DnsTransport.Tcp, "", "")
        }
    }

    @Test
    fun `preset supplies bootstrap and system does not require editable endpoints`() {
        assertTrue(DirectDnsInput.parse(DnsMode.Cloudflare, DnsTransport.Https, "", "").bootstrap.isNotEmpty())
        assertTrue(DirectDnsInput.parse(DnsMode.System, DnsTransport.Tcp, "", "").servers.isEmpty())
    }

    @Test
    fun `requiredBootstrapHosts only returns non-IP hostnames for encrypted custom direct DNS`() {
        assertEquals(
            emptyList<String>(),
            DirectDnsInput.requiredBootstrapHosts(DnsMode.Custom, DnsTransport.Https, "9.9.9.9, 1.1.1.1"),
        )
        assertEquals(
            listOf("dns.quad9.net"),
            DirectDnsInput.requiredBootstrapHosts(
                DnsMode.Custom,
                DnsTransport.Https,
                "https://dns.quad9.net/dns-query, 9.9.9.9",
            ),
        )
        assertEquals(
            emptyList<String>(),
            DirectDnsInput.requiredBootstrapHosts(DnsMode.Custom, DnsTransport.Tcp, "9.9.9.9"),
        )
    }

    @Test
    fun `validate returns specific errors for custom direct DNS drafts`() {
        assertEquals(
            DirectDnsValidation.EmptyServers,
            DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Tls, "", ""),
        )
        assertEquals(
            DirectDnsValidation.MissingBootstrap("dns.example"),
            DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Tls, "dns.example", ""),
        )
        assertEquals(
            DirectDnsValidation.InvalidBootstrapFormat,
            DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Tls, "dns.example", "not-a-mapping"),
        )
        assertEquals(
            DirectDnsValidation.DuplicateBootstrapHost("dns.example"),
            DirectDnsInput.validate(
                DnsMode.Custom,
                DnsTransport.Tls,
                "dns.example",
                "dns.example=192.0.2.1\ndns.example=192.0.2.2",
            ),
        )
        assertEquals(
            DirectDnsValidation.InvalidBootstrapIp("dns.example", "bad-ip"),
            DirectDnsInput.validate(
                DnsMode.Custom,
                DnsTransport.Tls,
                "dns.example",
                "dns.example=bad-ip",
            ),
        )
        assertTrue(
            DirectDnsInput.validate(
                DnsMode.Custom,
                DnsTransport.Https,
                "9.9.9.9",
                "ignored stale text",
            ) is DirectDnsValidation.Valid,
        )
    }

    @Test
    fun `every prefix of digit-leading hostnames validates safely and complete hostnames request bootstrap`() {
        val tlsSamples = listOf("dns.1.example", "1dot1dot1dot1.cloudflare-dns.com")
        for (fullHost in tlsSamples) {
            for (len in 1..fullHost.length) {
                val prefix = fullHost.substring(0, len)
                val validation = DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Tls, prefix, "")
                val required = DirectDnsInput.requiredBootstrapHosts(DnsMode.Custom, DnsTransport.Tls, prefix)
                assertFalse(validation is DirectDnsValidation.Valid, "TLS prefix '$prefix' without bootstrap must not be valid")
                if (prefix == "dns.1" || prefix == "1dot1dot1dot1") {
                    assertEquals(DirectDnsValidation.InvalidServer(prefix), validation)
                    assertEquals(emptyList<String>(), required)
                }
            }
            assertEquals(
                listOf(fullHost),
                DirectDnsInput.requiredBootstrapHosts(DnsMode.Custom, DnsTransport.Tls, fullHost),
            )
            assertEquals(
                DirectDnsValidation.MissingBootstrap(fullHost),
                DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Tls, fullHost, ""),
            )
            assertTrue(
                DirectDnsInput.validate(
                    DnsMode.Custom,
                    DnsTransport.Tls,
                    fullHost,
                    "$fullHost=1.1.1.1",
                ) is DirectDnsValidation.Valid,
            )
        }

        val httpsSamples = listOf(
            "dns.1.example" to "dns.1.example",
            "1dot1dot1dot1.cloudflare-dns.com" to "1dot1dot1dot1.cloudflare-dns.com",
            "https://dns.1.example/dns-query" to "dns.1.example",
            "https://1dot1dot1dot1.cloudflare-dns.com/dns-query" to "1dot1dot1dot1.cloudflare-dns.com",
        )
        for ((input, expectedHost) in httpsSamples) {
            for (len in 1..input.length) {
                val prefix = input.substring(0, len)
                val validation = DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Https, prefix, "")
                assertFalse(validation is DirectDnsValidation.Valid, "HTTPS prefix '$prefix' without bootstrap must not be valid")
                if (prefix == "dns.1" || prefix == "https://dns.1") {
                    assertEquals(DirectDnsValidation.InvalidServer(prefix), validation)
                }
            }
            assertEquals(
                listOf(expectedHost),
                DirectDnsInput.requiredBootstrapHosts(DnsMode.Custom, DnsTransport.Https, input),
            )
            assertEquals(
                DirectDnsValidation.MissingBootstrap(expectedHost),
                DirectDnsInput.validate(DnsMode.Custom, DnsTransport.Https, input, ""),
            )
            assertTrue(
                DirectDnsInput.validate(
                    DnsMode.Custom,
                    DnsTransport.Https,
                    input,
                    "$expectedHost=1.1.1.1",
                ) is DirectDnsValidation.Valid,
            )
        }
    }

    @Test
    fun invalidBootstrapLiteralsFailInlineAtEveryEdit() {
        val host = "dns.example.com"
        fun validate(value: String) = DirectDnsInput.validate(
            DnsMode.Custom, DnsTransport.Tls, host, "$host=$value",
        )

        for (invalid in listOf(
            "2001:db8::00001", "192.0.2.0001", "192.0.2.001", "1:2:3:4:5:6:7::8",
            "::ffff:c0a8:101", "[::ffff:101:101]", "0:0:0:0:0:FFFF:0101:0101",
            "2001:::1", "192.0.2.+1", "192.0.2.１", "[2001:db8::1", "2001:db8::1]",
        )) {
            for (length in 0..invalid.length) validate(invalid.take(length))
            assertEquals(DirectDnsValidation.InvalidBootstrapIp(host, invalid), validate(invalid))
        }
        assertTrue(validate("[2001:db8::0001],192.0.2.1") is DirectDnsValidation.Valid)
        assertEquals(
            DirectDnsValidation.InvalidConfig,
            DirectDnsInput.validate(DnsMode.System, DnsTransport.Https, "", ""),
        )
    }
}
