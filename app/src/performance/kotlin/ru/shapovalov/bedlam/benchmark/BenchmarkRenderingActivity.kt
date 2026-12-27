package ru.shapovalov.bedlam.benchmark

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionHero
import ru.shapovalov.bedlam.feature.dashboard.ui.WinterParticles
import ru.shapovalov.bedlam.feature.session.ui.SkeletonInfoCard
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.ConnectionInfo

class BenchmarkRenderingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scenario = intent.getStringExtra("scenario")
        val midnight = scenario == "winterConnected"
        val winter = scenario == "winterConnecting" || scenario == "winterClassic" || midnight
        val rose = scenario == "roseConnecting" || scenario == "winterConnecting" || midnight
        val state = if (midnight) {
            ConnectionState.Connected(ConnectionInfo("example.com:443", true, 0), 0L, 0L)
        } else {
            ConnectionState.Connecting
        }
        setContent {
            BedlamTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (winter) WinterParticles(fireworks = midnight, modifier = Modifier.fillMaxSize())
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 72.dp)) {
                        when (scenario) {
                            "shimmer" -> SkeletonInfoCard()
                            else -> ConnectionHero(
                                connectionState = state,
                                roseButton = rose,
                                seasonalDetails = winter,
                                connectedSinceMillis = null,
                                hasActiveProfile = true,
                                activeProfileName = "Local performance lab",
                                pendingSwitchName = null,
                                onToggle = {}, onConfirmSwitch = {}, onCancelSwitch = {}, onOpenSession = {},
                            )
                        }
                    }
                }
            }
        }
    }
}
