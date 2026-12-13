package ru.shapovalov.bedlam.feature.routing.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.routing.domain.model.Cidr
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.ResolvedSource
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanner
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.DnsTransport

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class RoutingPreviews

private const val HourMillis = 3_600_000L

private val asnSource = DirectRouteSource.Asn(
    id = "asn",
    asn = 64500,
    comment = "Example Networks",
    enabled = true,
    orderIndex = 0,
)

private val domainSource = DirectRouteSource.Domain(
    id = "domain",
    hostname = "intranet.example.com",
    comment = "",
    enabled = true,
    orderIndex = 1,
)

private val cidrSource = DirectRouteSource.Cidr(
    id = "cidr",
    cidr = Cidr.parse("192.0.2.0/24"),
    comment = "Printer subnet",
    enabled = false,
    orderIndex = 2,
)

private fun ipv4Networks(count: Int): List<Cidr> =
    List(count) { index -> Cidr.parse("10.${index / 256}.${index % 256}.0/24") }

@Composable
private fun RoutingPreview(content: @Composable () -> Unit) {
    BedlamTheme {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

@Composable
private fun SettingsCardsPreview(config: RoutingConfig) {
    RoutingPreview {
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium)) {
            BypassLanCard(bypassLan = config.bypassLan, onSetBypassLan = {})
            Ipv6Card(ipv6Mode = config.ipv6Mode, onSetIpv6Mode = {})
            MtuCard(mtu = config.mtu, onSetMtu = {})
            DirectDnsCard(config = config, onSave = { _, _, _, _ -> })
            RemoteDnsCard(
                dnsMode = config.dnsMode,
                dnsTransport = config.dnsTransport,
                customDns = config.customDns,
                onSave = { _, _, _ -> },
            )
            DnsCacheCard(enabled = config.dnsCacheEnabled, onSetEnabled = {})
        }
    }
}

@RoutingPreviews
@Composable
private fun SettingsCardsDefaultsPreview() {
    SettingsCardsPreview(RoutingConfig())
}

@RoutingPreviews
@Composable
private fun SettingsCardsCustomDnsPreview() {
    SettingsCardsPreview(
        RoutingConfig(
            bypassLan = false,
            ipv6Mode = Ipv6Mode.BypassOnly,
            dnsMode = DnsMode.Custom,
            dnsTransport = DnsTransport.Https,
            customDns = listOf("https://dns.example/dns-query"),
            dnsCacheEnabled = false,
            mtu = 1400,
        )
    )
}

@RoutingPreviews
@Composable
private fun RoutesTabEmptyPreview() {
    RoutingPreview {
        RoutesTabContent(
            config = RoutingConfig(),
            appFilter = AppFilter(),
            appliedAppPolicy = null,
            lockdownEnabled = false,
            routePlanner = RoutePlanner.offlineDefault(),
            isRefreshing = false,
            listState = rememberLazyListState(),
            onSetBypassLan = {},
            onAddSource = {},
            onOpenPresets = {},
            onToggleSource = { _, _ -> },
            onDeleteSource = {},
        )
    }
}

@RoutingPreviews
@Composable
private fun DnsTabDefaultsPreview() {
    RoutingPreview {
        DnsTabContent(
            config = RoutingConfig(),
            scrollState = rememberScrollState(),
            onSetRemoteDns = { _, _, _ -> },
            onSetDirectDns = { _, _, _, _ -> },
            onSetDnsCacheEnabled = {},
        )
    }
}

@RoutingPreviews
@Composable
private fun AdvancedTabPreview() {
    RoutingPreview {
        AdvancedTabContent(
            config = RoutingConfig(ipv6Mode = Ipv6Mode.BypassOnly, mtu = 1400),
            scrollState = rememberScrollState(),
            onSetIpv6Mode = {},
            onSetMtu = {},
        )
    }
}

@Composable
private fun SourceCardPreview(resolved: ResolvedSource, isRefreshing: Boolean = false) {
    RoutingPreview {
        SwipeableSourceCard(
            resolved = resolved,
            isRefreshing = isRefreshing,
            onToggle = { _, _ -> },
            onDelete = {},
        )
    }
}

@RoutingPreviews
@Composable
private fun SourceCardResolvedPreview() {
    SourceCardPreview(
        resolved = ResolvedSource(
            source = asnSource,
            cidrs = ipv4Networks(12),
            lastResolvedMillis = System.currentTimeMillis() - 2 * HourMillis,
            lastError = null,
        ),
    )
}

@RoutingPreviews
@Composable
private fun SourceCardFirstResolvePreview() {
    SourceCardPreview(
        resolved = ResolvedSource(
            source = domainSource,
            cidrs = emptyList(),
            lastResolvedMillis = null,
            lastError = null,
        ),
        isRefreshing = true,
    )
}

@RoutingPreviews
@Composable
private fun SourceCardFailedPreview() {
    SourceCardPreview(
        resolved = ResolvedSource(
            source = domainSource,
            cidrs = emptyList(),
            lastResolvedMillis = System.currentTimeMillis() - 30 * 24 * HourMillis,
            lastError = "no such host",
        ),
    )
}

@RoutingPreviews
@Composable
private fun SourceCardDisabledPreview() {
    SourceCardPreview(
        resolved = ResolvedSource(
            source = cidrSource,
            cidrs = listOf(cidrSource.cidr),
            lastResolvedMillis = null,
            lastError = null,
        ),
    )
}

@RoutingPreviews
@Composable
private fun SourceDetailsExpandedPreview() {
    RoutingPreview {
        SourceRowContent(
            resolved = ResolvedSource(
                source = asnSource,
                cidrs = ipv4Networks(201),
                lastResolvedMillis = System.currentTimeMillis() - 5 * 60_000L,
                lastError = "partial response from the registry",
            ),
            isRefreshing = false,
            expanded = true,
            onToggleExpanded = {},
            onToggleEnabled = {},
            onDelete = {},
        )
    }
}
