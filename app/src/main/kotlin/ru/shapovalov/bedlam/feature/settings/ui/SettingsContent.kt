package ru.shapovalov.bedlam.feature.settings.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.predictiveBackAnimation
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.power.domain.PowerReliabilityRules
import ru.shapovalov.bedlam.core.power.domain.ReliabilityIssue
import ru.shapovalov.bedlam.core.power.domain.model.PowerReliabilitySnapshot
import ru.shapovalov.bedlam.core.power.domain.model.PowerRiskLevel
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.theme.AppearanceSettings
import ru.shapovalov.bedlam.core.theme.ThemeMode
import ru.shapovalov.bedlam.core.vpn.tile.BedlamTileService
import ru.shapovalov.bedlam.di.appComponent
import ru.shapovalov.bedlam.feature.appselection.ui.AppSelectionContent
import ru.shapovalov.bedlam.feature.routing.ui.RoutingContent
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsComponent
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsComponent.Child
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.AppFilterSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.RoutingSummary
import ru.shapovalov.bedlam.feature.settings.presentation.SettingsStore.State.UpdateCheck
import ru.shapovalov.bedlam.ui.shimmer.shimmer
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalDecomposeApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsContent(
    component: SettingsComponent,
    modifier: Modifier = Modifier,
    rootChrome: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appearancePrefs = remember(context) {
        runCatching { context.appComponent.appearancePreferences }.getOrNull()
    }
    val initialAppearance = remember(appearancePrefs) {
        appearancePrefs?.current ?: AppearanceSettings()
    }
    val appearance by (appearancePrefs?.settings ?: kotlinx.coroutines.flow.flowOf(initialAppearance))
        .collectAsStateWithLifecycle(initialValue = initialAppearance)

    Children(
        stack = component.childStack,
        modifier = modifier.fillMaxSize(),
        animation = predictiveBackAnimation(
            backHandler = component.backHandler,
            fallbackAnimation = stackAnimation(fade()),
            onBack = component::onBack,
        ),
    ) { created ->
        when (val child = created.instance) {
            Child.Root -> rootChrome {
                val state by component.state.collectAsStateWithLifecycle()
                SettingsRoot(
                    onOpenAppSelection = component::onOpenAppSelection,
                    onOpenRouting = component::onOpenRouting,
                    onOpenBatteryReliability = component::onOpenBatteryReliability,
                    onOpenAbout = component::onOpenAbout,
                    showQuickSettingsTile = state.quickSettingsTileLoaded && !state.quickSettingsTileAdded,
                    onQuickSettingsTileAdded = component::onSetQuickSettingsTileAdded,
                    reliabilitySnapshot = state.reliabilitySnapshot,
                    confirmedReliabilityFingerprint = state.confirmedReliabilityFingerprint,
                    availableVersion = state.availableVersion,
                    updateCheck = state.updateCheck,
                    onCheckForUpdates = component::onCheckForUpdates,
                    appFilterSummary = state.appFilterSummary,
                    routingSummary = state.routingSummary,
                    appearance = appearance,
                    onSetThemeMode = { mode ->
                        scope.launch { appearancePrefs?.setThemeMode(mode) }
                    },
                )
            }

            is Child.AppSelection -> SettingsSubScreenMaxWidth { AppSelectionContent(child.component) }
            is Child.Routing -> SettingsSubScreenMaxWidth { RoutingContent(child.component) }
            Child.BatteryReliability -> SettingsSubScreenMaxWidth {
                val state by component.state.collectAsStateWithLifecycle()
                BatteryReliabilityContent(
                    snapshot = state.reliabilitySnapshot,
                    confirmedFingerprint = state.confirmedReliabilityFingerprint,
                    onMarkConfirmed = component::onMarkReliabilityConfirmed,
                    onNotificationPermissionRequested = component::onNotificationPermissionRequested,
                    onBack = component::onBack,
                )
            }

            Child.About -> SettingsSubScreenMaxWidth { AboutContent(onBack = component::onBack) }
        }
    }
}

@Composable
private fun SettingsSubScreenMaxWidth(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(modifier = Modifier.widthIn(max = SettingsSubScreenMaxWidthDp).fillMaxSize()) {
            content()
        }
    }
}

private val SettingsSubScreenMaxWidthDp = 840.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsRoot(
    onOpenAppSelection: () -> Unit,
    onOpenRouting: () -> Unit,
    onOpenBatteryReliability: () -> Unit,
    onOpenAbout: () -> Unit,
    showQuickSettingsTile: Boolean,
    onQuickSettingsTileAdded: (Boolean) -> Unit,
    reliabilitySnapshot: PowerReliabilitySnapshot?,
    confirmedReliabilityFingerprint: String?,
    availableVersion: String?,
    updateCheck: UpdateCheck,
    onCheckForUpdates: () -> Unit,
    appFilterSummary: AppFilterSummary? = null,
    routingSummary: RoutingSummary? = null,
    appearance: AppearanceSettings = AppearanceSettings(),
    onSetThemeMode: (ThemeMode) -> Unit = {},
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors
    val context = LocalContext.current
    val versionName = remember(context) { context.appVersionName() }
    val outstandingReliabilityRisk = reliabilitySnapshot?.let { snapshot ->
        PowerReliabilityRules.outstandingRiskLevel(
            snapshot = snapshot,
            confirmedFingerprint = confirmedReliabilityFingerprint,
        )
    }
    val needsReliabilityAttention = outstandingReliabilityRisk != null &&
        outstandingReliabilityRisk != PowerRiskLevel.Low
    val reliabilityTone = when (outstandingReliabilityRisk) {
        null -> SettingsTone.Neutral
        PowerRiskLevel.High -> SettingsTone.Error
        PowerRiskLevel.Medium -> SettingsTone.Warning
        PowerRiskLevel.Low -> SettingsTone.Good
    }
    val reliabilityBadge = when (outstandingReliabilityRisk) {
        PowerRiskLevel.High -> stringResource(R.string.settings_reliability_badge_action)
        PowerRiskLevel.Medium -> stringResource(R.string.settings_reliability_badge_check)
        PowerRiskLevel.Low, null -> null
    }

    val isUpdateChecking = updateCheck == UpdateCheck.Checking
    val hasAvailableUpdate = !isUpdateChecking && availableVersion != null
    val updateTone = when {
        isUpdateChecking -> SettingsTone.Accent
        updateCheck == UpdateCheck.Failed -> SettingsTone.Error
        hasAvailableUpdate -> SettingsTone.Accent
        updateCheck == UpdateCheck.UpToDate -> SettingsTone.Good
        else -> SettingsTone.Neutral
    }
    val updateEmphasizeSubtitle = updateCheck == UpdateCheck.Failed ||
        hasAvailableUpdate ||
        updateCheck == UpdateCheck.UpToDate

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)
            )
            .padding(horizontal = spacing.large)
            .padding(top = spacing.medium, bottom = spacing.xLarge),
    ) {
        SettingsSection(title = stringResource(R.string.settings_section_tunnel)) {
            SettingsSegmentedItem(
                icon = R.drawable.ic_grid_view,
                title = stringResource(R.string.settings_apps_title),
                subtitle = appFilterSummary?.let { appFilterSubtitle(it) },
                subtitlePlaceholder = { SubtitlePlaceholder() },
                isFirst = true,
                isLast = false,
                onClick = onOpenAppSelection,
            )
            Spacer(Modifier.height(SegmentedItemGap))
            SettingsSegmentedItem(
                icon = R.drawable.ic_lan,
                title = stringResource(R.string.settings_routing_title),
                subtitle = routingSummary?.let { routingSubtitle(it) },
                subtitlePlaceholder = { SubtitlePlaceholder() },
                isFirst = false,
                isLast = true,
                onClick = onOpenRouting,
            )
        }

        Spacer(Modifier.height(spacing.large))

        SettingsSection(title = stringResource(R.string.settings_section_system)) {
            SettingsSegmentedItem(
                icon = R.drawable.ic_bolt,
                title = stringResource(R.string.settings_reliability_title),
                subtitle = reliabilitySnapshot?.let { snapshot ->
                    reliabilityLeadSubtitle(
                        snapshot = snapshot,
                        confirmedFingerprint = confirmedReliabilityFingerprint,
                    )
                },
                subtitlePlaceholder = { SubtitlePlaceholder() },
                tone = reliabilityTone,
                emphasizeSubtitle = needsReliabilityAttention,
                badgeText = reliabilityBadge,
                isFirst = true,
                isLast = !showQuickSettingsTile,
                onClick = onOpenBatteryReliability,
            )
            AnimatedVisibility(
                visible = showQuickSettingsTile,
                enter = EnterTransition.None,
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Spacer(Modifier.height(SegmentedItemGap))
                    val supportsSystemRequest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    SettingsSegmentedItem(
                        icon = R.drawable.ic_dashboard_customize,
                        title = stringResource(R.string.settings_quick_tile_title),
                        subtitle = stringResource(
                            if (supportsSystemRequest) {
                                R.string.settings_quick_tile_subtitle_disabled
                            } else {
                                R.string.settings_quick_tile_subtitle_manual
                            },
                        ),
                        tone = SettingsTone.Accent,
                        emphasizeSubtitle = false,
                        isFirst = false,
                        isLast = true,
                        trailing = {
                            Icon(
                                painter = painterResource(
                                    if (supportsSystemRequest) {
                                        R.drawable.ic_add
                                    } else {
                                        R.drawable.ic_open_in_new
                                    },
                                ),
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(ActionTrailingIconSize),
                            )
                        },
                        onClick = { requestQuickSettingsTile(context, onQuickSettingsTileAdded) },
                    )
                }
            }
        }

        Spacer(Modifier.height(spacing.large))

        SettingsSection(title = stringResource(R.string.settings_section_appearance)) {
            AppearanceCard(
                appearance = appearance,
                onSetThemeMode = onSetThemeMode,
            )
        }

        Spacer(Modifier.height(spacing.large))

        SettingsSection(title = stringResource(R.string.settings_section_app)) {
            SettingsSegmentedItem(
                icon = R.drawable.ic_update,
                title = stringResource(R.string.settings_updates_title),
                subtitle = updatesSubtitle(updateCheck, availableVersion),
                tone = updateTone,
                emphasizeSubtitle = updateEmphasizeSubtitle,
                badgeText = if (hasAvailableUpdate) {
                    stringResource(R.string.settings_updates_badge, availableVersion.removePrefix("v"))
                } else {
                    null
                },
                enabled = !isUpdateChecking,
                isFirst = true,
                isLast = false,
                trailing = {
                    UpdateTrailingAffordance(
                        updateCheck = updateCheck,
                        hasAvailableUpdate = hasAvailableUpdate,
                        goodColor = extendedColors.statusGood,
                    )
                },
                onClick = onCheckForUpdates,
            )
            Spacer(Modifier.height(SegmentedItemGap))
            SettingsSegmentedItem(
                icon = R.drawable.ic_info_i,
                title = stringResource(R.string.settings_about_title),
                subtitle = stringResource(R.string.settings_about_subtitle, versionName),
                isFirst = false,
                isLast = true,
                onClick = onOpenAbout,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = spacing.xSmall, bottom = spacing.small)
                .semantics { heading() },
        )
        content()
    }
}

private enum class SettingsTone {
    Neutral,
    Accent,
    Good,
    Warning,
    Error,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSegmentedItem(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String?,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: SettingsTone = SettingsTone.Neutral,
    emphasizeSubtitle: Boolean = false,
    badgeText: String? = null,
    enabled: Boolean = true,
    subtitlePlaceholder: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = { DefaultChevronTrailing() },
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors

    val topRadius by animateDpAsState(
        targetValue = if (isFirst) SettingsCardOuterRadius else SettingsCardInnerRadius,
        label = "settings-card-top-radius",
    )
    val bottomRadius by animateDpAsState(
        targetValue = if (isLast) SettingsCardOuterRadius else SettingsCardInnerRadius,
        label = "settings-card-bottom-radius",
    )
    val shape = RoundedCornerShape(
        topStart = topRadius,
        topEnd = topRadius,
        bottomStart = bottomRadius,
        bottomEnd = bottomRadius,
    )

    val iconContainerColor by animateColorAsState(
        targetValue = when (tone) {
            SettingsTone.Neutral -> colorScheme.secondaryContainer
            SettingsTone.Accent -> colorScheme.primaryContainer
            SettingsTone.Good -> extendedColors.statusGood.copy(alpha = StatusTintAlpha)
            SettingsTone.Warning -> extendedColors.statusWarning.copy(alpha = WarningTintAlpha)
            SettingsTone.Error -> colorScheme.errorContainer
        },
        label = "settings-icon-container",
    )
    val iconContentColor by animateColorAsState(
        targetValue = when (tone) {
            SettingsTone.Neutral -> colorScheme.onSecondaryContainer
            SettingsTone.Accent -> colorScheme.onPrimaryContainer
            SettingsTone.Good -> extendedColors.statusGood
            SettingsTone.Warning -> extendedColors.statusWarning
            SettingsTone.Error -> colorScheme.onErrorContainer
        },
        label = "settings-icon-content",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (emphasizeSubtitle) {
            when (tone) {
                SettingsTone.Neutral -> colorScheme.onSurfaceVariant
                SettingsTone.Accent -> colorScheme.primary
                SettingsTone.Good -> extendedColors.statusGood
                SettingsTone.Warning -> extendedColors.statusWarning
                SettingsTone.Error -> colorScheme.error
            }
        } else {
            colorScheme.onSurfaceVariant
        },
        label = "settings-subtitle-color",
    )

    val fontScale = LocalDensity.current.fontScale

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stackBadge = badgeText != null &&
                (maxWidth < StackBadgeMaxWidth || fontScale >= StackBadgeFontScale)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SettingsSegmentedItemMinHeight)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .padding(horizontal = spacing.large, vertical = spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(LeadingIconContainerSize)
                        .clip(CircleShape)
                        .background(iconContainerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                        tint = iconContentColor,
                        modifier = Modifier.size(LeadingIconSize),
                    )
                }
                Spacer(Modifier.width(spacing.large))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(SubtitleSpacing),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = colorScheme.onSurface,
                    )
                    if (stackBadge) {
                        SettingsStatusPill(
                            text = badgeText,
                            containerColor = iconContainerColor,
                            contentColor = iconContentColor,
                            modifier = Modifier.padding(vertical = StackedBadgeVerticalPadding),
                        )
                    }
                    when {
                        subtitle != null -> Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
                        )

                        subtitlePlaceholder != null -> subtitlePlaceholder()
                    }
                }
                if (badgeText != null && !stackBadge) {
                    Spacer(Modifier.width(spacing.small))
                    SettingsStatusPill(
                        text = badgeText,
                        containerColor = iconContainerColor,
                        contentColor = iconContentColor,
                    )
                }
                Spacer(Modifier.width(spacing.small))
                trailing()
            }
        }
    }
}

@Composable
private fun DefaultChevronTrailing() {
    Icon(
        painter = painterResource(R.drawable.ic_keyboard_arrow_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsStatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = StatusPillHorizontalPadding,
                vertical = StatusPillVerticalPadding,
            ),
        )
    }
}

@Composable
private fun SubtitlePlaceholder() {
    Box(
        modifier = Modifier
            .padding(top = PlaceholderTopPadding, bottom = PlaceholderBottomPadding)
            .width(ReliabilityPlaceholderWidth)
            .height(ReliabilityPlaceholderHeight)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .shimmer(),
    )
}

private enum class UpdateTrailingState { Checking, Available, UpToDate, Failed, Idle }

@Composable
private fun UpdateTrailingAffordance(
    updateCheck: UpdateCheck,
    hasAvailableUpdate: Boolean,
    goodColor: Color,
) {
    val target = when {
        updateCheck == UpdateCheck.Checking -> UpdateTrailingState.Checking
        hasAvailableUpdate -> UpdateTrailingState.Available
        updateCheck == UpdateCheck.UpToDate -> UpdateTrailingState.UpToDate
        updateCheck == UpdateCheck.Failed -> UpdateTrailingState.Failed
        else -> UpdateTrailingState.Idle
    }
    AnimatedContent(
        targetState = target,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentAlignment = Alignment.Center,
        label = "settings-update-trailing",
    ) { state ->
        when (state) {
            UpdateTrailingState.Checking -> CircularProgressIndicator(
                modifier = Modifier.size(UpdateSpinnerSize),
                strokeWidth = UpdateSpinnerStroke,
                color = MaterialTheme.colorScheme.primary,
            )

            UpdateTrailingState.Available -> DefaultChevronTrailing()

            UpdateTrailingState.UpToDate -> Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = goodColor,
                modifier = Modifier.size(ActionTrailingIconSize),
            )

            UpdateTrailingState.Failed -> Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(ActionTrailingIconSize),
            )

            UpdateTrailingState.Idle -> Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ActionTrailingIconSize),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppearanceCard(
    appearance: AppearanceSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val modes = remember { ThemeMode.entries }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SettingsCardOuterRadius),
        color = colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.medium),
            ) {
                Box(
                    modifier = Modifier
                        .size(MiniPreviewButtonSize)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_power_settings_new),
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(LeadingIconSize),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_appearance_theme_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.settings_appearance_theme_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                modes.forEachIndexed { index, mode ->
                    ToggleButton(
                        checked = appearance.themeMode == mode,
                        onCheckedChange = { if (it) onSetThemeMode(mode) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                    ) {
                        Text(
                            text = stringResource(
                                when (mode) {
                                    ThemeMode.System -> R.string.settings_appearance_system
                                    ThemeMode.Light -> R.string.settings_appearance_light
                                    ThemeMode.Dark -> R.string.settings_appearance_dark
                                }
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun reliabilityLeadSubtitle(
    snapshot: PowerReliabilitySnapshot,
    confirmedFingerprint: String?,
): String {
    val issues = PowerReliabilityRules.outstandingIssues(snapshot, confirmedFingerprint)
    if (issues.isEmpty()) {
        return stringResource(R.string.settings_reliability_subtitle_ok, snapshot.vendor.displayName)
    }
    val top = when (issues.first()) {
        ReliabilityIssue.BackgroundRestricted ->
            stringResource(R.string.settings_reliability_lead_background)
        ReliabilityIssue.BatteryOptimization ->
            stringResource(R.string.settings_reliability_lead_battery)
        ReliabilityIssue.VendorPolicy ->
            stringResource(R.string.settings_reliability_lead_vendor, snapshot.vendor.displayName)
        ReliabilityIssue.NotificationsDisabled ->
            stringResource(R.string.settings_reliability_lead_notifications)
    }
    val remaining = issues.size - 1
    return if (remaining > 0) {
        val more = pluralStringResource(
            R.plurals.settings_reliability_lead_more,
            remaining,
            remaining,
        )
        "$top$SUMMARY_SEPARATOR$more"
    } else {
        top
    }
}

@Composable
private fun appFilterSubtitle(summary: AppFilterSummary): String = when (summary.mode) {
    AppFilterMode.All -> stringResource(R.string.app_filter_mode_all)
    AppFilterMode.Allowlist -> if (summary.selectedCount == 0) {
        stringResource(R.string.settings_apps_summary_allowlist_empty)
    } else {
        pluralStringResource(
            R.plurals.settings_apps_summary_allowlist,
            summary.selectedCount,
            summary.selectedCount,
        )
    }

    AppFilterMode.Blocklist -> if (summary.selectedCount == 0) {
        stringResource(R.string.settings_apps_summary_blocklist_empty)
    } else {
        pluralStringResource(
            R.plurals.settings_apps_summary_blocklist,
            summary.selectedCount,
            summary.selectedCount,
        )
    }
}

@Composable
private fun routingSubtitle(summary: RoutingSummary): String {
    val parts = buildList {
        if (summary.bypassLan) {
            add(stringResource(R.string.settings_routing_summary_lan_bypass))
        }
        add(summary.dnsMode.summaryLabel())
        if (summary.activeDirectRulesCount > 0) {
            add(
                pluralStringResource(
                    R.plurals.settings_routing_summary_direct_rules,
                    summary.activeDirectRulesCount,
                    summary.activeDirectRulesCount,
                )
            )
        }
    }
    return parts.joinToString(SUMMARY_SEPARATOR)
}

@Composable
private fun DnsMode.summaryLabel(): String = when (this) {
    DnsMode.OpenDns -> stringResource(R.string.routing_dns_opendns)
    DnsMode.System -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_system),
    )

    DnsMode.AdGuard -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.settings_routing_dns_adguard),
    )

    DnsMode.Cloudflare -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_cloudflare),
    )

    DnsMode.CloudflareFamily -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_cloudflare_family),
    )

    DnsMode.CloudflareSecurity -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_cloudflare_security),
    )

    DnsMode.Google -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_google),
    )

    DnsMode.Quad9 -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_quad9),
    )

    DnsMode.Custom -> stringResource(
        R.string.settings_routing_summary_dns,
        stringResource(R.string.routing_dns_custom),
    )
}

@Composable
private fun updatesSubtitle(updateCheck: UpdateCheck, availableVersion: String?): String = when {
    updateCheck == UpdateCheck.Checking -> stringResource(R.string.settings_updates_subtitle_checking)
    updateCheck == UpdateCheck.Failed -> stringResource(R.string.settings_updates_subtitle_failed)
    availableVersion != null ->
        stringResource(R.string.settings_updates_subtitle_available, availableVersion)

    updateCheck == UpdateCheck.UpToDate ->
        stringResource(R.string.settings_updates_subtitle_up_to_date)

    else -> stringResource(R.string.settings_updates_subtitle_idle)
}

private fun requestQuickSettingsTile(context: Context, onAddedChanged: (Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val manager = context.getSystemService(StatusBarManager::class.java) ?: return
        manager.requestAddTileService(
            ComponentName(context, BedlamTileService::class.java),
            context.getString(R.string.qs_tile_label),
            Icon.createWithResource(context, R.drawable.ic_power_settings_new),
            context.mainExecutor,
        ) { result ->
            val added = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            if (added) {
                onAddedChanged(true)
            }
        }
    } else {
        Toast.makeText(
            context,
            R.string.settings_quick_tile_manual_hint,
            Toast.LENGTH_LONG,
        ).show()
        val intent = Intent(ACTION_QUICK_SETTINGS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
    }
}

private const val ACTION_QUICK_SETTINGS_SETTINGS = "android.settings.QUICK_SETTINGS_SETTINGS"
private const val SUMMARY_SEPARATOR = " · "

private val SettingsSegmentedItemMinHeight = 72.dp
private val SegmentedItemGap = 2.dp
private val SettingsCardOuterRadius = 20.dp
private val SettingsCardInnerRadius = 4.dp
private val LeadingIconContainerSize = 40.dp
private val MiniPreviewButtonSize = 44.dp
private val LeadingIconSize = 22.dp
private val ActionTrailingIconSize = 20.dp
private val UpdateSpinnerSize = 18.dp
private val UpdateSpinnerStroke = 2.dp
private val SubtitleSpacing = 2.dp
private val StatusPillHorizontalPadding = 10.dp
private val StatusPillVerticalPadding = 4.dp
private val StackedBadgeVerticalPadding = 2.dp
private val StackBadgeMaxWidth = 340.dp
private const val StackBadgeFontScale = 1.25f
private val ReliabilityPlaceholderWidth = 144.dp
private val ReliabilityPlaceholderHeight = 11.dp
private val PlaceholderTopPadding = 3.dp
private val PlaceholderBottomPadding = 2.dp
private const val StatusTintAlpha = 0.14f
private const val WarningTintAlpha = 0.16f
