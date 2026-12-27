package ru.shapovalov.bedlam.feature.dashboard.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFormat
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportPreview
import ru.shapovalov.bedlam.core.profile.domain.model.previewProfileImport

class ImportProfileSheetTest {

    @Test
    fun `excludeBatchImportEntry drops only the matching entry even with leading comments`() {
        val raw = """
            # Provider export header
            hysteria2://pw@a.example.com:443/#Alpha
            hysteria2://pw@b.example.com:443/#Beta
            hysteria2://pw@c.example.com:443/#Gamma
        """.trimIndent()
        val batch = previewProfileImport(raw, ProfileImportFormat.Link) {
            Result.success(Unit)
        } as ProfileImportPreview.Batch
        val betaPosition = batch.entries.first { it.raw.contains("b.example.com") }.position

        val remaining = excludeBatchImportEntry(batch.entries, betaPosition)

        assertEquals(
            "hysteria2://pw@a.example.com:443/#Alpha\nhysteria2://pw@c.example.com:443/#Gamma",
            remaining,
        )
    }

    @Test
    fun `excludeBatchImportEntry handles multiple links pasted on a single line`() {
        val raw = "hysteria2://pw@a.example.com:443/#Alpha hysteria2://pw@b.example.com:443/#Beta"
        val batch = previewProfileImport(raw, ProfileImportFormat.Link) {
            Result.success(Unit)
        } as ProfileImportPreview.Batch

        val remaining = excludeBatchImportEntry(batch.entries, position = 1)

        assertEquals("hysteria2://pw@b.example.com:443/#Beta", remaining)
    }
}
