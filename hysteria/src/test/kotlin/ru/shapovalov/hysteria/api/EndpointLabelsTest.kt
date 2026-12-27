package ru.shapovalov.hysteria.api

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class EndpointLabelsTest {

    @Test
    fun `serverDisplayAddress keeps plain servers and strips URL credentials, path, and query`() {
        assertEquals("vpn.example:443", serverDisplayAddress("vpn.example:443"))
        assertEquals("[2001:db8::1]:443", serverDisplayAddress("[2001:db8::1]:443"))
        assertEquals("vpn.example:20000-30000,443", serverDisplayAddress("vpn.example:20000-30000,443"))
        assertEquals(
            "realm://realm.example:443",
            serverDisplayAddress("realm://secret-token@realm.example:443/private-room?stun=1.2.3.4"),
        )
        assertEquals(
            "realm+http://realm.example:8080",
            serverDisplayAddress("realm+http://secret-token@realm.example:8080/room"),
        )
        assertEquals(
            "https://dns.example:8443",
            serverDisplayAddress("https://dns.example:8443/private-id?token=xyz"),
        )
    }

    @Test
    fun `malformed URLs return a constant label without echoing credentials`() {
        val secret = "malformed-secret-token"
        val label = serverDisplayAddress("realm://$secret%zz@realm.example/room")
        assertEquals("[endpoint]", label)
        assertFalse(secret in label)
    }

    @Test
    fun `sanitizing a TUN startup log preserves every resolver and its separators on repeated passes`() {
        val line = "TUN started (fd=148, mtu=1500, stack=gvisor, ipv6=disabled, " +
            "direct-dns=https|https://dns.google, remote-dns=https|https://one.one.one.one, https://[2001:db8::1]:8443)"
        val sanitized = sanitizeEndpointLabels(line)
        assertEquals(line, sanitized)
        assertEquals(line, sanitizeEndpointLabels(sanitized))
    }

    @Test
    fun `only trailing log separators survive secrets with embedded punctuation`() {
        val line = "DoH https://dns.example:8443/a,b)c;d?token=secret: failed; " +
            "using https://dns.google; (realm://bad%zz,token@relay.example/private)"
        assertEquals(
            "DoH https://dns.example:8443: failed; using https://dns.google; ([endpoint])",
            sanitizeEndpointLabels(line),
        )
    }

    @Test
    fun `sanitizeEndpointLabels strips all embedded credentialed URLs and leaves plain text intact`() {
        val secret = "realm-token-123"
        val dohPath = "private-doh-id"
        val input = "Connecting realm://$secret@relay.example:443/room with https://dns.example/$dohPath?k=v and hy2://pw@host.example:443/"
        val output = sanitizeEndpointLabels(input)

        assertFalse(secret in output, output)
        assertFalse(dohPath in output, output)
        assertFalse("pw@" in output, output)
        assertEquals(
            "Connecting realm://relay.example:443 with https://dns.example and hy2://host.example:443",
            output,
        )
        assertEquals("My Custom Profile", sanitizeEndpointLabels("My Custom Profile"))
    }
}
