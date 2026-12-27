package ru.shapovalov.bedlam.core.profile.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ProfileImportFormatTest {

    @Test
    fun `extracts percent-decoded fragment name from single link`() {
        val link = "hysteria2://pw@example.com:443/?sni=example.com#Frankfurt%20NL"
        assertEquals("Frankfurt NL", extractProfileImportName(link, ProfileImportFormat.Link))
    }

    @Test
    fun `returns null for link without fragment`() {
        val link = "hysteria2://pw@example.com:443/?sni=example.com"
        assertNull(extractProfileImportName(link, ProfileImportFormat.Link))
    }

    @Test
    fun `returns null when multiple links are pasted`() {
        val links = """
            hysteria2://pw@a.example.com:443/#First
            hysteria2://pw@b.example.com:443/#Second
        """.trimIndent()
        assertNull(extractProfileImportName(links, ProfileImportFormat.Link))
    }

    @Test
    fun `extracts name from valid Bedlam profile JSON`() {
        val json = """
            {
              "name": "Office Relay",
              "server": { "address": "relay.example.com:443", "auth": "secret" },
              "tls": { "tlsSni": "relay.example.com" }
            }
        """.trimIndent()
        assertEquals("Office Relay", extractProfileImportName(json, ProfileImportFormat.Json))
    }

    @Test
    fun `returns null for Bedlam profile JSON without name`() {
        val json = """
            {
              "server": { "address": "relay.example.com:443", "auth": "secret" },
              "tls": { "tlsSni": "relay.example.com" }
            }
        """.trimIndent()
        assertNull(extractProfileImportName(json, ProfileImportFormat.Json))
    }

    @Test
    fun `returns null for invalid link or official Hysteria client JSON`() {
        assertNull(extractProfileImportName("not a link", ProfileImportFormat.Link))
        val officialJson = """{"server":"example.com:443","auth":"pw","name":"Ignored"}"""
        assertNull(extractProfileImportName(officialJson, ProfileImportFormat.Json))
    }

    @Test
    fun `filterImportPrefill keeps hysteria links and JSON objects and drops unrelated text`() {
        assertEquals(
            "hysteria2://pw@example.com:443/#Home",
            filterImportPrefill("  hysteria2://pw@example.com:443/#Home\n"),
        )
        assertEquals(
            "hy2://pw@example.com:443/",
            filterImportPrefill("hy2://pw@example.com:443/"),
        )
        assertEquals(
            """{"server":{}}""",
            filterImportPrefill("""  {"server":{}}  """),
        )
        assertEquals("", filterImportPrefill("https://example.com"))
        assertEquals("", filterImportPrefill("hello world 123456"))
    }

    @Test
    fun `previewProfileImport reports single server address and detailed batch entries without credentials`() {
        assertEquals(
            ProfileImportPreview.Single("example.com:443", "Home"),
            previewProfileImport("hysteria2://pw@example.com:443/#Home", ProfileImportFormat.Link),
        )
        val batch = previewProfileImport(
            "hysteria2://topsecret1@a.example.com:443/#A\nhysteria2://topsecret2@b.example.com:443/#B",
            ProfileImportFormat.Link,
            validateConfig = { Result.success(Unit) },
        ) as ProfileImportPreview.Batch
        assertEquals(2, batch.count)
        assertEquals(
            listOf(
                BatchImportEntry.Valid(1, "hysteria2://topsecret1@a.example.com:443/#A", "A", "a.example.com:443"),
                BatchImportEntry.Valid(2, "hysteria2://topsecret2@b.example.com:443/#B", "B", "b.example.com:443"),
            ),
            batch.entries,
        )
        assertEquals(
            ProfileImportPreview.None,
            previewProfileImport("random text", ProfileImportFormat.Link),
        )
    }

    @Test
    fun `batch preview classifies duplicates and malformed entries without leaking credentials`() {
        val secret = "super-secret-password"
        val existingLink = "hysteria2://$secret@a.example.com:443/#Saved"
        val existing = Profile(
            id = "1",
            name = "Saved",
            config = ru.shapovalov.hysteria.parseHysteriaUri(existingLink).config,
            createdAt = 1L,
            updatedAt = 1L,
        )
        val input = """
            $existingLink
            hysteria2://$secret@b.example.com:443/#NewServer
            hysteria2://$secret@bad.example:0/#BadPort
        """.trimIndent()

        val batch = previewProfileImport(input, ProfileImportFormat.Link, listOf(existing)) {
            Result.success(Unit)
        } as ProfileImportPreview.Batch
        assertEquals(3, batch.count)
        assertEquals(1, batch.validEntries.size)
        assertEquals("NewServer", batch.validEntries.single().name)
        assertEquals("b.example.com:443", batch.validEntries.single().destination)
        assertEquals(1, batch.duplicateEntries.size)
        assertEquals("Saved", batch.duplicateEntries.single().existingName)
        assertEquals(1, batch.malformedEntries.size)
        assertEquals(false, batch.malformedEntries.single().reason.contains(secret))
        assertEquals(false, batch.validEntries.single().destination.contains(secret))
        assertEquals(false, batch.validEntries.single().name.contains(secret))
    }

    @Test
    fun `review requires native validation before calling rows ready or duplicate`() {
        val pin = "hy2://pw@pin.example:443/?pinSHA256=aa"
        val obfs = "hy2://pw@obfs.example:443/?obfs=salamander"
        val text = listOf(pin, pin, obfs, "hy2://pw@ok.example:443/").joinToString("\n")
        val pending = previewProfileImport(text, ProfileImportFormat.Link) as ProfileImportPreview.Batch
        assertEquals(4, pending.count)
        assertEquals(emptyList<BatchImportEntry>(), pending.entries)
        val reviewed = previewProfileImport(text, ProfileImportFormat.Link) { config ->
            when (config.server.address) {
                "pin.example:443" -> Result.failure(IllegalArgumentException("Invalid pin"))
                "obfs.example:443" -> Result.failure(IllegalArgumentException("Missing password"))
                else -> Result.success(Unit)
            }
        } as ProfileImportPreview.Batch
        assertEquals(listOf(4), reviewed.validEntries.map { it.position })
        assertEquals(
            listOf("Invalid pin", "Invalid pin", "Missing password"),
            reviewed.malformedEntries.map { it.reason },
        )
    }

    @Test
    fun `realm JSON preview contains neither the token nor the room`() {
        val raw = """{"server":{"server":"realm://demo-token@127.0.0.1:19801/alpha","auth":"fixture"},"tls":{}}"""
        assertEquals(
            ProfileImportPreview.Single("realm://127.0.0.1:19801", null),
            previewProfileImport(raw, ProfileImportFormat.Json),
        )
    }
}
