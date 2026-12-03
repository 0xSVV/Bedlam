package ru.shapovalov.bedlam.feature.session.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo

class SessionInfoFormattingTest {

    private fun emptyInfo() = SessionInfo(
        ipv4 = null,
        ipv6 = null,
        asn = null,
        asOrganization = null,
        country = null,
        city = null,
        region = null,
        latitude = null,
        longitude = null,
    )

    @Test
    fun `locationLine joins city region country skipping blanks and duplicates`() {
        assertEquals(
            "Amsterdam, North Holland, Netherlands",
            emptyInfo().copy(city = "Amsterdam", region = "North Holland", country = "Netherlands").locationLine(),
        )
        assertEquals(
            "Singapore",
            emptyInfo().copy(city = "Singapore", region = "singapore", country = "Singapore").locationLine(),
        )
        assertNull(emptyInfo().locationLine())
    }

    @Test
    fun `networkLine prefixes numeric ASN and joins with organization`() {
        assertEquals(
            "AS13335 · Cloudflare, Inc.",
            emptyInfo().copy(asn = "13335", asOrganization = "Cloudflare, Inc.").networkLine(),
        )
        assertEquals(
            "AS64500 · Example",
            emptyInfo().copy(asn = "AS64500", asOrganization = "Example").networkLine(),
        )
        assertEquals("Cloudflare", emptyInfo().copy(asOrganization = "Cloudflare").networkLine())
        assertNull(emptyInfo().networkLine())
    }

    @Test
    fun `coordinatesLine formats to 4 decimal places when both coordinates exist`() {
        assertEquals(
            "52.3676, 4.9041",
            emptyInfo().copy(latitude = 52.367612, longitude = 4.904138).coordinatesLine(),
        )
        assertNull(emptyInfo().copy(latitude = 52.3676).coordinatesLine())
    }
}
