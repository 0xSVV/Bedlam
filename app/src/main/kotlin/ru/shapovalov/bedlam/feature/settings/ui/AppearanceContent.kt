package ru.shapovalov.bedlam.feature.settings.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import ru.shapovalov.bedlam.ui.layout.AdaptiveRadioGroup
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppearanceContent(
    appearance: AppearanceSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetRoseButton: (Boolean) -> Unit,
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
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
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
                    DynamicColorSetting(appearance.dynamicColor, onSetDynamicColor)
                }
            }
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow) {
                Column(
                    Modifier.padding(spacing.large),
                    verticalArrangement = Arrangement.spacedBy(spacing.medium),
                ) {
                    Text(
                        stringResource(R.string.settings_appearance_connection_button),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        modifier = Modifier.semantics { heading() },
                    )
                    ButtonPreview(appearance.roseButton)
                    AdaptiveRadioGroup(
                        selected = appearance.roseButton,
                        options = listOf(false, true),
                        labels = listOf(
                            stringResource(R.string.settings_appearance_classic),
                            stringResource(R.string.settings_appearance_rose),
                        ),
                        onPick = onSetRoseButton,
                    )
                }
            }
        }
    }
}

@Composable
private fun DynamicColorSetting(value: Boolean, onChange: (Boolean) -> Unit) {
    val spacing = MaterialTheme.spacing
    val available = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val checked = available && value
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = checked, enabled = available, role = Role.Switch, onValueChange = onChange)
            .padding(start = spacing.large, end = spacing.large, top = spacing.medium, bottom = spacing.large),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_appearance_dynamic_colors), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(
                    if (available) R.string.settings_appearance_dynamic_summary
                    else R.string.settings_appearance_dynamic_unavailable
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, enabled = available, onCheckedChange = null)
    }
}

@Composable
private fun ButtonPreview(roseButton: Boolean) {
    // All transitions are local to the preview. Changing styles also cancels a running demo.
    var stage by remember(roseButton) { mutableStateOf(ConnectionButtonStage.Idle) }
    LaunchedEffect(stage) {
        if (stage == ConnectionButtonStage.Connecting) {
            delay(1_400)
            stage = ConnectionButtonStage.Connected
        } else if (stage == ConnectionButtonStage.Connected) {
            delay(1_800)
            stage = ConnectionButtonStage.Idle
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
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(164.dp), contentAlignment = Alignment.Center) {
            ConnectionButton(
                stage = stage,
                roseButton = roseButton,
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
