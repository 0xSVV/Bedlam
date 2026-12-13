package ru.shapovalov.bedlam.feature.routing.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.feature.routing.presentation.DirectDnsInput
import ru.shapovalov.bedlam.feature.routing.presentation.DirectDnsValidation
import ru.shapovalov.bedlam.feature.routing.presentation.RemoteDnsInput
import ru.shapovalov.bedlam.feature.routing.presentation.RemoteDnsValidation
import ru.shapovalov.hysteria.api.DnsTransport

class DnsDraftStateTest {

    @Test
    fun `remote DNS save reconciles comma-separated input and implicit ports`() {
        val draft = RemoteDnsDraftState(
            initialMode = DnsMode.Cloudflare,
            initialTransport = DnsTransport.Https,
            initialServers = "",
        )
        draft.mode = DnsMode.Custom
        draft.transport = DnsTransport.Tcp
        draft.servers = "192.0.2.1,192.0.2.2"
        assertTrue(draft.isDirty)

        val valid = RemoteDnsInput.validate(draft.mode, draft.transport, draft.servers) as RemoteDnsValidation.Valid
        val canonical = RemoteDnsDraftState.formatServers(valid.servers)
        assertEquals("192.0.2.1:53\n192.0.2.2:53", canonical)

        draft.markPendingSave(DnsMode.Custom, DnsTransport.Tcp, canonical)
        draft.syncWithPersisted(DnsMode.Custom, DnsTransport.Tcp, canonical, saveRevision = 1L)

        assertFalse(draft.isDirty)
        assertEquals(canonical, draft.servers)
    }

    @Test
    fun `remote DNS save reconciles unchanged canonical value on save acknowledgement`() {
        val canonical = "192.0.2.1:53\n192.0.2.2:53"
        val draft = RemoteDnsDraftState(
            initialMode = DnsMode.Custom,
            initialTransport = DnsTransport.Tcp,
            initialServers = canonical,
        )
        // User reformats with commas and drops implicit ports; canonical result is identical.
        draft.servers = "192.0.2.1, 192.0.2.2"
        assertTrue(draft.isDirty)

        val valid = RemoteDnsInput.validate(draft.mode, draft.transport, draft.servers) as RemoteDnsValidation.Valid
        val normalized = RemoteDnsDraftState.formatServers(valid.servers)
        assertEquals(canonical, normalized)

        draft.markPendingSave(DnsMode.Custom, DnsTransport.Tcp, normalized)
        draft.syncWithPersisted(DnsMode.Custom, DnsTransport.Tcp, canonical, saveRevision = 1L)

        assertFalse(draft.isDirty)
        assertEquals(canonical, draft.servers)
    }

    @Test
    fun `remote DNS edit before save acknowledgement is preserved and stays dirty`() {
        val draft = RemoteDnsDraftState(
            initialMode = DnsMode.Cloudflare,
            initialTransport = DnsTransport.Https,
            initialServers = "",
        )
        draft.mode = DnsMode.Custom
        draft.transport = DnsTransport.Tcp
        draft.servers = "192.0.2.1,192.0.2.2"

        val valid = RemoteDnsInput.validate(draft.mode, draft.transport, draft.servers) as RemoteDnsValidation.Valid
        val canonical = RemoteDnsDraftState.formatServers(valid.servers)
        draft.markPendingSave(DnsMode.Custom, DnsTransport.Tcp, canonical)

        // User edits again before persistence completes.
        draft.servers = "192.0.2.1,192.0.2.2,192.0.2.3"
        draft.syncWithPersisted(DnsMode.Custom, DnsTransport.Tcp, canonical, saveRevision = 1L)

        assertTrue(draft.isDirty)
        assertEquals("192.0.2.1,192.0.2.2,192.0.2.3", draft.servers)
        assertEquals(canonical, draft.baselineServers)
    }

    @Test
    fun `direct DNS save reconciles implicit ports, newline separators, and bootstrap formatting`() {
        val draft = DirectDnsDraftState(
            initialMode = DnsMode.System,
            initialTransport = DnsTransport.Tcp,
            initialServers = "",
            initialBootstrap = "",
        )
        draft.mode = DnsMode.Custom
        draft.transport = DnsTransport.Tls
        draft.servers = "dns.example, 9.9.9.9"
        draft.bootstrap = "  DNS.EXAMPLE = 192.0.2.1   192.0.2.2  "
        assertTrue(draft.isDirty)

        val valid = DirectDnsInput.validate(
            draft.mode,
            draft.transport,
            draft.servers,
            draft.bootstrap,
        ) as DirectDnsValidation.Valid
        val canonicalServers = DirectDnsDraftState.formatServers(valid.config.servers)
        val canonicalBootstrap = DirectDnsDraftState.formatBootstrap(valid.config.bootstrap)

        draft.markPendingSave(DnsMode.Custom, DnsTransport.Tls, canonicalServers, canonicalBootstrap)
        draft.syncWithPersisted(
            persistedMode = DnsMode.Custom,
            persistedTransport = DnsTransport.Tls,
            persistedServers = canonicalServers,
            persistedBootstrap = canonicalBootstrap,
            saveRevision = 1L,
        )

        assertFalse(draft.isDirty)
        assertEquals(canonicalServers, draft.servers)
        assertEquals(canonicalBootstrap, draft.bootstrap)
    }

    @Test
    fun `direct DNS edit before acknowledgement preserves new bootstrap edit`() {
        val draft = DirectDnsDraftState(
            initialMode = DnsMode.System,
            initialTransport = DnsTransport.Tcp,
            initialServers = "",
            initialBootstrap = "",
        )
        draft.mode = DnsMode.Custom
        draft.transport = DnsTransport.Tls
        draft.servers = "dns.example"
        draft.bootstrap = "dns.example=192.0.2.1"

        val valid = DirectDnsInput.validate(
            draft.mode,
            draft.transport,
            draft.servers,
            draft.bootstrap,
        ) as DirectDnsValidation.Valid
        val canonicalServers = DirectDnsDraftState.formatServers(valid.config.servers)
        val canonicalBootstrap = DirectDnsDraftState.formatBootstrap(valid.config.bootstrap)

        draft.markPendingSave(DnsMode.Custom, DnsTransport.Tls, canonicalServers, canonicalBootstrap)
        draft.bootstrap = "dns.example=192.0.2.1, 192.0.2.2"

        draft.syncWithPersisted(
            persistedMode = DnsMode.Custom,
            persistedTransport = DnsTransport.Tls,
            persistedServers = canonicalServers,
            persistedBootstrap = canonicalBootstrap,
            saveRevision = 1L,
        )

        assertTrue(draft.isDirty)
        assertEquals("dns.example=192.0.2.1, 192.0.2.2", draft.bootstrap)
    }
}
