package ru.shapovalov.bedlam.feature.settings.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.layoutBounds
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.theme.AppearanceSettings
import ru.shapovalov.bedlam.core.theme.ThemeMode
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionButton
import ru.shapovalov.bedlam.feature.dashboard.ui.ConnectionButtonStage
import ru.shapovalov.bedlam.feature.dashboard.ui.FireworkMillis
import ru.shapovalov.bedlam.feature.dashboard.ui.WinterParticles
import ru.shapovalov.bedlam.ui.layout.AdaptiveRadioGroup
import ru.shapovalov.bedlam.ui.layout.windowHeight
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppearanceContent(
    appearance: AppearanceSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetRoseButton: (Boolean) -> Unit,
    onSetSeasonalDetails: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colors = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_section_appearance),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        val viewport = remember { LayoutBoundsHolder() }
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .layoutBounds(viewport)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.large, vertical = spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.large),
        ) {
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow) {
                Column {
                    Row(
                        modifier = Modifier.padding(start = spacing.large, end = spacing.large, top = spacing.large),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.settings_appearance_theme_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            for (color in listOf(colors.primary, colors.secondary, colors.tertiary, colors.primaryContainer)) {
                                Box(
                                    Modifier.size(24.dp).background(color, CircleShape)
                                        .border(2.dp, colors.surfaceContainerLow, CircleShape)
                                )
                            }
                        }
                    }
                    AdaptiveRadioGroup(
                        selected = appearance.themeMode,
                        options = ThemeMode.entries,
                        labels = ThemeMode.entries.map { it.label() },
                        onPick = onSetThemeMode,
                        modifier = Modifier.padding(start = spacing.large, end = spacing.large, top = spacing.medium),
                    )
                    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    AppearanceSwitch(
                        title = stringResource(R.string.settings_appearance_dynamic_colors),
                        summary = stringResource(
                            if (supportsDynamicColor) R.string.settings_appearance_dynamic_summary
                            else R.string.settings_appearance_dynamic_unavailable
                        ),
                        checked = supportsDynamicColor && appearance.dynamicColor,
                        enabled = supportsDynamicColor,
                        onChange = onSetDynamicColor,
                    )
                }
            }
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow) {
                ConnectionButtonSettings(appearance, viewport, onSetRoseButton, onSetSeasonalDetails)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionButtonSettings(
    appearance: AppearanceSettings,
    viewport: LayoutBoundsHolder,
    onSetRoseButton: (Boolean) -> Unit,
    onSetSeasonalDetails: (Boolean) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= 560.dp
        val compact = sideBySide && windowHeight() < 500.dp
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.settings_appearance_connection_button),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.padding(start = spacing.large, end = spacing.large, top = spacing.large)
                        .semantics { heading() },
                )
                if (!sideBySide) ButtonPreview(appearance, viewport)
                AdaptiveRadioGroup(
                    selected = appearance.roseButton,
                    options = listOf(false, true),
                    labels = listOf(
                        stringResource(R.string.settings_appearance_classic),
                        stringResource(R.string.settings_appearance_rose),
                    ),
                    onPick = onSetRoseButton,
                    modifier = Modifier.padding(start = spacing.large, end = spacing.large, top = spacing.medium),
                )
                AppearanceSwitch(
                    title = stringResource(R.string.settings_appearance_seasonal_details),
                    summary = stringResource(R.string.settings_appearance_seasonal_summary),
                    checked = appearance.seasonalDetails,
                    onChange = onSetSeasonalDetails,
                )
            }
            if (sideBySide) {
                ButtonPreview(
                    appearance = appearance,
                    viewport = viewport,
                    modifier = Modifier.weight(1f).padding(bottom = spacing.medium),
                    compact = compact,
                )
            }
        }
    }
}

@Composable
private fun AppearanceSwitch(
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(start = spacing.large, end = spacing.large, top = spacing.medium, bottom = spacing.large),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun ButtonPreview(
    appearance: AppearanceSettings,
    viewport: LayoutBoundsHolder,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val roseButton = appearance.roseButton
    val seasonalDetails = appearance.seasonalDetails
    var previewVisible by remember { mutableStateOf(false) }
    // Keep the button available for accessibility scrolling, but cancel any demo when it leaves view.
    var stage by remember(roseButton, seasonalDetails, previewVisible) { mutableStateOf(ConnectionButtonStage.Idle) }
    if (stage != ConnectionButtonStage.Idle) {
        LaunchedEffect(stage) {
            // Match the system animation speed, keeping each caption readable when motion is disabled.
            val durationScale = coroutineContext[MotionDurationScale]?.scaleFactor?.takeIf { it > 0f } ?: 1f
            if (stage == ConnectionButtonStage.Connecting) {
                // Let the petals complete one breath before opening the heart.
                val duration = if (roseButton) ConnectionButtonStage.Connecting.waveMillis + 200 else 1_400
                delay((duration * durationScale).toLong())
                stage = ConnectionButtonStage.Connected
            } else {
                val duration = if (seasonalDetails) 2 * FireworkMillis else 1_800
                delay((duration * durationScale).toLong())
                stage = ConnectionButtonStage.Idle
            }
        }
    }
    val description = stringResource(R.string.settings_appearance_preview_cd)
    val caption = stringResource(
        when (stage) {
            ConnectionButtonStage.Connecting -> R.string.dashboard_state_connecting
            ConnectionButtonStage.Connected -> R.string.dashboard_state_connected
            else -> R.string.settings_appearance_preview
        }
    )
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth().padding(top = spacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(if (compact) 152.dp else 192.dp)
                .onVisibilityChanged(minFractionVisible = 0f, viewportBounds = viewport) { previewVisible = it },
            contentAlignment = Alignment.Center,
        ) {
            if (seasonalDetails && previewVisible) {
                WinterParticles(stage == ConnectionButtonStage.Connected, Modifier.matchParentSize())
            }
            ConnectionButton(
                stage = stage,
                roseButton = roseButton,
                seasonalDetails = seasonalDetails,
                compactHeight = compact,
                onClick = {
                    stage = if (stage == ConnectionButtonStage.Idle) {
                        ConnectionButtonStage.Connecting
                    } else {
                        ConnectionButtonStage.Idle
                    }
                },
                modifier = Modifier.semantics {
                    contentDescription = description
                    stateDescription = caption
                },
            )
        }
        Text(caption, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
