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
    fun `previewProfileImport reports single server address and batch link count`() {
        assertEquals(
            ProfileImportPreview.Single("example.com:443", "Home"),
            previewProfileImport("hysteria2://pw@example.com:443/#Home", ProfileImportFormat.Link),
        )
        assertEquals(
            ProfileImportPreview.Batch(2),
            previewProfileImport(
                "hysteria2://pw@a.example.com:443/#A\nhysteria2://pw@b.example.com:443/#B",
                ProfileImportFormat.Link,
            ),
        )
        assertEquals(
            ProfileImportPreview.None,
            previewProfileImport("random text", ProfileImportFormat.Link),
        )
    }
}
