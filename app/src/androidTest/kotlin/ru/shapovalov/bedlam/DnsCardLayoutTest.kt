package ru.shapovalov.bedlam

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.feature.routing.ui.Ipv6Card
import ru.shapovalov.bedlam.feature.routing.ui.RemoteDnsCard
import ru.shapovalov.hysteria.api.DnsTransport

@RunWith(AndroidJUnit4::class)
class DnsCardLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tunnelDnsSubtitleProviderAndTransportHaveCleanVerticalSpacing() {
        compose.setContent {
            MaterialTheme {
                RemoteDnsCard(
                    dnsMode = DnsMode.Cloudflare,
                    dnsTransport = DnsTransport.Tcp,
                    customDns = emptyList(),
                    onSave = { _, _, _ -> },
                )
            }
        }
        val titleBounds = compose.onNodeWithText("Tunnel DNS", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val subtitleBounds = compose.onNodeWithText(
            "Resolves domains inside the VPN tunnel",
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        val providerBounds = compose.onNodeWithText("Provider", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val transportBounds = compose.onNodeWithText("Transport", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        assertTrue("Subtitle should sit below title", subtitleBounds.top >= titleBounds.bottom)
        assertTrue("Provider should sit below subtitle", providerBounds.top >= subtitleBounds.bottom)
        assertTrue("Transport should sit below Provider", transportBounds.top > providerBounds.bottom)
        assertEquals(
            "Header-to-Provider and Provider-to-Transport gaps should stay balanced",
            providerBounds.top - subtitleBounds.bottom,
            transportBounds.top - providerBounds.bottom,
            12f,
        )
    }

    @Test
    fun ipv6BypassExplainsDirectDnsVisibility() {
        compose.setContent {
            MaterialTheme { Ipv6Card(Ipv6Mode.BypassOnly, onSetIpv6Mode = {}) }
        }
        compose.onNodeWithText(
            "IPv6 skips the tunnel and uses Direct DNS. Choose DNS over TLS or HTTPS on the DNS tab to encrypt these queries",
        ).assertExists()
    }
}
