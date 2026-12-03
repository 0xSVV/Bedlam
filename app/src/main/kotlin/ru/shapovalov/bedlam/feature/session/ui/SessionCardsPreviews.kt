package ru.shapovalov.bedlam.feature.session.ui

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import ru.shapovalov.bedlam.feature.session.data.decodeWorldMap
import ru.shapovalov.bedlam.feature.session.domain.model.SessionInfo
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.ui.theme.BedlamTheme

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
private annotation class SessionCardPreviews

@Composable
private fun rememberPreviewMapData(): WorldMapData? {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            context.assets.open("world_map.bin").use(::decodeWorldMap)
        }.getOrNull()
    }
}

@Composable
private fun SessionCardPreview(content: @Composable () -> Unit) {
    BedlamTheme {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

@SessionCardPreviews
@Composable
private fun SkeletonInfoCardPreview() {
    SessionCardPreview { SkeletonInfoCard() }
}

@SessionCardPreviews
@Composable
private fun ErrorCardPreview() {
    SessionCardPreview {
        ErrorCard(message = "Lookup timed out after 10 seconds", onRetry = {})
    }
}

@SessionCardPreviews
@Composable
private fun InfoCardPreview() {
    SessionCardPreview {
        InfoCard(
            info = SessionInfo(
                ipv4 = "203.0.113.7",
                ipv6 = "2001:db8:85a3::8a2e:370:7334",
                asn = "AS64500",
                asOrganization = "Example Networks",
                country = "Netherlands",
                city = "Amsterdam",
                region = "North Holland",
                latitude = 52.3676,
                longitude = 4.9041,
            ),
            mapData = rememberPreviewMapData(),
        )
    }
}

@SessionCardPreviews
@Composable
private fun InfoCardDatelinePreview() {
    SessionCardPreview {
        InfoCard(
            info = SessionInfo(
                ipv4 = "198.51.100.42",
                ipv6 = null,
                asn = "AS64510",
                asOrganization = "Pacific Transit",
                country = "New Zealand",
                city = "Auckland",
                region = "Auckland",
                latitude = -36.8485,
                longitude = 174.7633,
            ),
            mapData = rememberPreviewMapData(),
        )
    }
}

@SessionCardPreviews
@Composable
private fun InfoCardPartialPreview() {
    SessionCardPreview {
        InfoCard(
            info = SessionInfo(
                ipv4 = "203.0.113.7",
                ipv6 = null,
                asn = null,
                asOrganization = null,
                country = null,
                city = null,
                region = null,
                latitude = null,
                longitude = null,
            ),
            mapData = rememberPreviewMapData(),
        )
    }
}

@SessionCardPreviews
@Composable
private fun SpeedTestCardPreview() {
    SessionCardPreview { SpeedTestCard(onOpen = {}) }
}

@SessionCardPreviews
@Composable
private fun SpeedTestErrorPreview() {
    SessionCardPreview { SpeedTestError(onRetry = {}) }
}

@SessionCardPreviews
@Composable
private fun SessionMapExplorerPreview() {
    SessionCardPreview {
        SessionMapExplorer(
            mapData = rememberPreviewMapData(),
            markerLatitude = 52.3676,
            markerLongitude = 4.9041,
            isOpen = true,
            sourceBoundsInParent = null,
            parentSize = IntSize.Zero,
            onRequestClose = {},
            onDismissed = {},
        )
    }
}
