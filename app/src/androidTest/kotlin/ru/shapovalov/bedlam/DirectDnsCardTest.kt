package ru.shapovalov.bedlam

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.feature.routing.ui.DirectDnsCard
import ru.shapovalov.bedlam.feature.routing.ui.RemoteDnsCard
import ru.shapovalov.hysteria.api.DnsTransport

@RunWith(AndroidJUnit4::class)
class DirectDnsCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun customDnsIsAppliedOnlyWhenValidAndExplicitlySaved() {
        var saved: RoutingConfig? = null
        compose.setContent {
            MaterialTheme {
                DirectDnsCard(
                    config = RoutingConfig(),
                    onSave = { mode, transport, servers, bootstrap ->
                        saved = RoutingConfig(
                            directDnsMode = mode,
                            directDnsTransport = transport,
                            directCustomDns = servers,
                            directDnsBootstrap = bootstrap,
                        )
                    },
                )
            }
        }
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        assertNull(saved)
        compose.onNodeWithText("Transport").performClick()
        compose.onNodeWithText("DNS over HTTPS").performClick()
        compose.onNodeWithText("DNS servers").performTextInput("https://dns.fixture.test/dns-query")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Bootstrap IP addresses").performTextInput("dns.fixture.test=2001:db8::0000")
        compose.onNodeWithText("Save").assertIsEnabled()
        compose.onNodeWithText("Bootstrap IP addresses").performTextInput("1")
        compose.onNodeWithText("Invalid IP address for dns.fixture.test: 2001:db8::00001").assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Bootstrap IP addresses").performTextReplacement("dns.fixture.test=10.0.2.2")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(DnsMode.Custom, saved?.directDnsMode)
            assertEquals(DnsTransport.Https, saved?.directDnsTransport)
            assertEquals(mapOf("dns.fixture.test" to listOf("10.0.2.2")), saved?.directDnsBootstrap)
        }
    }

    @Test
    fun typingDigitLeadingHostnamePrefixStaysEditableAndDisablesSave() {
        compose.setContent {
            MaterialTheme {
                DirectDnsCard(
                    config = RoutingConfig(),
                    onSave = { _, _, _, _ -> },
                )
            }
        }
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("Transport").performClick()
        compose.onNodeWithText("DNS over TLS").performClick()
        compose.onNodeWithText("DNS servers").performTextInput("dns.1")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Bootstrap IP addresses").assertDoesNotExist()
        compose.onNodeWithText("DNS servers").performTextReplacement("dns.1.example")
        compose.onNodeWithText("Bootstrap IP addresses").assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun presetsStageChangesAndPreserveTlsUntilExplicitSave() {
        var savedMode: DnsMode? = null
        var savedTransport: DnsTransport? = null
        compose.setContent {
            MaterialTheme {
                DirectDnsCard(
                    config = RoutingConfig(directDnsMode = DnsMode.Cloudflare, directDnsTransport = DnsTransport.Tls),
                    onSave = { mode, transport, _, _ -> savedMode = mode; savedTransport = transport },
                )
            }
        }
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("OpenDNS").performClick()
        compose.onNodeWithText("DNS over TLS").assertExists()
        compose.onNodeWithText("Bootstrap IP addresses").assertDoesNotExist()
        compose.onNodeWithText("Using Cloudflare · Editing OpenDNS").assertExists()
        assertNull(savedMode)
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(DnsMode.OpenDns, savedMode)
            assertEquals(DnsTransport.Tls, savedTransport)
        }
    }

    @Test
    fun switchingCustomToPresetAndBackPreservesUnsavedServerDraft() {
        var saved: Triple<DnsMode, DnsTransport, List<String>>? = null
        compose.setContent {
            MaterialTheme {
                RemoteDnsCard(
                    dnsMode = DnsMode.Cloudflare,
                    dnsTransport = DnsTransport.Tcp,
                    customDns = emptyList(),
                    onSave = { mode, transport, servers -> saved = Triple(mode, transport, servers) },
                )
            }
        }
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("DNS servers").performTextInput("192.0.2.1")
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("Google").performClick()
        assertNull(saved)
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("192.0.2.1").assertExists()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(Triple(DnsMode.Custom, DnsTransport.Tcp, listOf("192.0.2.1:53")), saved)
        }
    }

    @Test
    fun switchingToPlainDnsIgnoresHiddenInvalidBootstrap() {
        var saved: DnsTransport? = null
        compose.setContent {
            MaterialTheme {
                DirectDnsCard(
                    config = RoutingConfig(
                        directDnsMode = DnsMode.Custom,
                        directDnsTransport = DnsTransport.Https,
                        directCustomDns = listOf("https://dns.example/dns-query"),
                    ),
                    onSave = { _, transport, _, _ -> saved = transport },
                )
            }
        }
        compose.onNodeWithText("Bootstrap IP addresses").performTextInput("unfinished bootstrap")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Transport").performClick()
        compose.onNodeWithText("UDP").performClick()
        compose.onNodeWithText("Bootstrap IP addresses").assertDoesNotExist()
        compose.onNodeWithText("DNS servers").performTextReplacement("9.9.9.9")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(DnsTransport.Udp, saved) }
    }

    @Test
    fun directTransportMenuExcludesQuicTransports() {
        compose.setContent {
            MaterialTheme {
                DirectDnsCard(
                    config = RoutingConfig(directDnsMode = DnsMode.Cloudflare),
                    onSave = { _, _, _, _ -> },
                )
            }
        }
        compose.onNodeWithText("Transport").performClick()
        compose.onNodeWithText("DNS over TLS").assertExists()
        compose.onNodeWithText("DNS over HTTPS").assertExists()
        compose.onNodeWithText("DNS over QUIC").assertDoesNotExist()
        compose.onNodeWithText("DNS over HTTP/3").assertDoesNotExist()
    }

    @Test
    fun remoteCustomDnsRequiresValidServerAndExplicitSave() {
        var saved: Triple<DnsMode, DnsTransport, List<String>>? = null
        compose.setContent {
            MaterialTheme {
                RemoteDnsCard(
                    dnsMode = DnsMode.Cloudflare,
                    dnsTransport = DnsTransport.Tcp,
                    customDns = emptyList(),
                    onSave = { mode, transport, servers -> saved = Triple(mode, transport, servers) },
                )
            }
        }
        compose.onNodeWithText("Provider").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        assertNull(saved)
        compose.onNodeWithText("DNS servers").performTextInput("192.168.1.1")
        compose.onNodeWithText("Tunnel DNS cannot reach local addresses", substring = true).assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("DNS servers").performTextReplacement("9.9.9.9")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(Triple(DnsMode.Custom, DnsTransport.Tcp, listOf("9.9.9.9:53")), saved)
        }
    }

    @Test
    fun savedLocalDohExplainsCloudflareFallbackAndHowToFixIt() {
        compose.setContent {
            MaterialTheme {
                RemoteDnsCard(
                    dnsMode = DnsMode.Custom,
                    dnsTransport = DnsTransport.Https,
                    customDns = listOf("https://192.168.1.1/dns-query"),
                    onSave = { _, _, _ -> },
                )
            }
        }
        compose.onNodeWithText("Using Cloudflare.", substring = true).assertExists()
        compose.onNodeWithText("Tunnel DNS cannot reach local addresses", substring = true).assertExists()
    }
}
