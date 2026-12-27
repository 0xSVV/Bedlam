package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardComponent
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardStore
import ru.shapovalov.bedlam.ui.layout.windowHeight
import ru.shapovalov.bedlam.ui.theme.LocalAppearance
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardContent(component: DashboardComponent, modifier: Modifier = Modifier) {
    val state = component.state.collectAsStateWithLifecycle().value
    val resumed by component.isResumed.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val spacing = MaterialTheme.spacing

    val errorText = state.error?.resolve()
    val switchFailure = state.error as? DashboardStore.ErrorReason.SwitchFailed
    val connectionFailure = state.error is DashboardStore.ErrorReason.ConnectionFailed
    val listsFailures = (state.error as? DashboardStore.ErrorReason.ProfilesImported)?.failures?.isNotEmpty() == true
    val retryLabel = stringResource(R.string.session_action_retry)
    val sheetOpen = state.importSheet != null
    val connectionSnackbar = remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(errorText, switchFailure, sheetOpen, resumed) {
        val msg = errorText ?: return@LaunchedEffect
        if (sheetOpen || !resumed) return@LaunchedEffect
        component.onDismissError()
        if (snackbarHostState.currentSnackbarData?.visuals?.message == msg) return@LaunchedEffect
        val snackbar = scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (switchFailure != null) retryLabel else null,
                withDismissAction = listsFailures || switchFailure != null,
                duration = if (listsFailures || switchFailure != null) {
                    SnackbarDuration.Long
                } else {
                    SnackbarDuration.Short
                },
            )
            if (result == SnackbarResult.ActionPerformed && switchFailure != null) {
                component.onRetrySwitch(switchFailure.targetId)
            }
        }
        if (connectionFailure) connectionSnackbar.value = snackbar
    }
    val inErrorState = state.connectionState is ConnectionState.Error
    SideEffect(inErrorState) {
        if (!inErrorState) connectionSnackbar.value?.cancel()
    }
    BackHandler(enabled = state.pendingSwitchProfileId != null) { component.onCancelSwitch() }

    val onImport: () -> Unit = {
        scope.launch {
            val pasted = clipboard.getClipEntry()?.clipData
                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                ?.coerceToText(context)?.toString().orEmpty()
            component.onOpenImport(pasted)
        }
    }
    val height = windowHeight()
    val isCompactHeight = height < CompactHeightBreakpoint
    val bottomBarInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom)
    val narrowListState = rememberLazyListState()
    var heroButtonsVisible by remember { mutableStateOf(true) }
    val pendingSwitchTarget = state.pendingSwitchProfileId?.let { state.pendingSwitchProfile }
    val showStickySwitchBar = pendingSwitchTarget != null && !heroButtonsVisible
    val extraBottomForStickyBar = if (showStickySwitchBar) StickySwitchBarReserveHeight else 0.dp
    val showTopImportAction = state.profilesLoaded && state.profiles.isNotEmpty()
    val seasonalDetails = LocalAppearance.current.seasonalDetails
    val hero: @Composable () -> Unit = {
        val activeProfile = state.activeProfile
        ConnectionHero(
            connectionState = state.displayedConnectionState,
            connectedSinceMillis = state.connectedSinceMillis,
            hasActiveProfile = activeProfile != null,
            hasProfiles = state.profiles.isNotEmpty(),
            seasonalDetails = seasonalDetails,
            activeProfileName = activeProfile?.name,
            activeLatency = state.displayedProfileId?.let { state.latencies[it] },
            pendingSwitchName = pendingSwitchTarget?.name,
            onToggle = component::onToggleConnection,
            onConfirmSwitch = component::onConfirmSwitch,
            onCancelSwitch = component::onCancelSwitch,
            onOpenSession = component::onOpenSession,
            onImport = onImport,
            isImporting = state.isImporting,
            compactHeight = isCompactHeight,
            onActionButtonsVisibilityChanged = { heroButtonsVisible = it },
        )
    }
    DashboardSurface(
        modifier = modifier,
        seasonalDetails = seasonalDetails,
        fireworks = state.showFireworks,
    ) {
        val expanded = maxWidth >= ExpandedWidthBreakpoint ||
            (maxWidth >= LandscapeTwoColumnMinWidth && isCompactHeight)
        if (expanded) {
            Column(modifier = Modifier.fillMaxSize()) {
                DashboardTopBar(
                    showImportAction = showTopImportAction,
                    onImport = onImport,
                    isImporting = state.isImporting,
                    compactHeight = isCompactHeight,
                )
                if (state.profilesLoaded) {
                    val columnTopPadding = if (isCompactHeight) spacing.small else spacing.large
                    val columnBottomPadding = (if (isCompactHeight) spacing.medium else spacing.large) +
                        extraBottomForStickyBar
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = spacing.large),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xLarge),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(top = columnTopPadding, bottom = columnBottomPadding)
                                .windowInsetsPadding(bottomBarInsets),
                        ) { hero() }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(top = columnTopPadding, bottom = columnBottomPadding),
                        ) {
                            profilesCardItems(
                                profiles = state.profiles,
                                activeProfileId = state.displayedProfileId,
                                selectionEnabled = !state.isSwitching,
                                pendingSwitchProfileId = state.pendingSwitchProfileId,
                                latencies = state.latencies,
                                latencyMeasuredAt = state.latencyMeasuredAt,
                                onSelect = component::onSelectProfile,
                                onOpenConfig = component::onOpenProfileConfig,
                                onPingAll = component::onPingAllProfiles,
                                onPingProfile = component::onPingProfile,
                                onImport = onImport,
                                isImporting = state.isImporting,
                            )
                            item(key = "dashboard-bottom-inset", contentType = "bottom-inset") {
                                Spacer(Modifier.windowInsetsPadding(bottomBarInsets))
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = narrowListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = spacing.large + extraBottomForStickyBar),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "dashboard-top-bar", contentType = "top-bar") {
                    DashboardTopBar(
                        showImportAction = showTopImportAction,
                        onImport = onImport,
                        isImporting = state.isImporting,
                        compactHeight = isCompactHeight,
                    )
                }
                if (state.profilesLoaded) {
                    item(key = "dashboard-hero", contentType = "hero") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            hero()
                            Spacer(Modifier.height(if (isCompactHeight) spacing.medium else spacing.xLarge))
                        }
                    }
                    profilesCardItems(
                        profiles = state.profiles,
                        activeProfileId = state.displayedProfileId,
                        selectionEnabled = !state.isSwitching,
                        pendingSwitchProfileId = state.pendingSwitchProfileId,
                        latencies = state.latencies,
                        latencyMeasuredAt = state.latencyMeasuredAt,
                        onSelect = component::onSelectProfile,
                        onOpenConfig = component::onOpenProfileConfig,
                        onPingAll = component::onPingAllProfiles,
                        onPingProfile = component::onPingProfile,
                        horizontalPadding = spacing.large,
                        onImport = onImport,
                        isImporting = state.isImporting,
                    )
                    item(key = "dashboard-bottom-inset", contentType = "bottom-inset") {
                        Spacer(Modifier.windowInsetsPadding(bottomBarInsets))
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(bottomBarInsets),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SnackbarHost(hostState = snackbarHostState) { data -> Snackbar(snackbarData = data) }
            AnimatedVisibility(
                visible = showStickySwitchBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.medium),
            ) {
                pendingSwitchTarget?.let { target ->
                    StickySwitchConfirmationBar(
                        targetName = target.name,
                        onConfirm = component::onConfirmSwitch,
                        onCancel = component::onCancelSwitch,
                    )
                }
            }
        }
    }
}

// Route tests update latency independently of the tunnel. They must never change its decoration.
internal val DashboardStore.State.showFireworks: Boolean
    get() = displayedConnectionState is ConnectionState.Connected && !isSwitching && pendingSwitchProfileId == null

@Composable
private fun DashboardSurface(
    modifier: Modifier,
    seasonalDetails: Boolean,
    fireworks: Boolean,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // The background spans the window. Only the scrolling content observes the width cap and insets.
        if (seasonalDetails) {
            WinterParticles(fireworks, Modifier.matchParentSize())
        }
        BoxWithConstraints(
            modifier = Modifier.widthIn(max = DashboardMaxWidth)
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                ),
            content = content,
        )
    }
}

@Composable
internal fun DashboardImportSheet(component: DashboardComponent) {
    val state by component.state.collectAsStateWithLifecycle()
    state.importSheet?.let { seed ->
        ImportProfileSheet(
            seed = seed,
            validateConfig = component.validateImportConfig,
            existingProfiles = state.profiles,
            isImporting = state.isImporting,
            error = state.importError,
            failures = state.importFailures,
            importedCount = state.importImportedCount,
            attemptedTotal = state.importAttemptedTotal,
            closing = state.importSheetClosing,
            onDismiss = component::onCloseImport,
            onImport = component::onImportProfile,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StickySwitchConfirmationBar(
    targetName: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val stackActions = LocalDensity.current.fontScale >= StickySwitchStackFontScale
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (stackActions) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.large, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = stringResource(R.string.dashboard_sticky_switch_prompt, targetName),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(spacing.xSmall))
                    Button(onClick = onConfirm) {
                        Text(stringResource(R.string.dashboard_action_switch), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.large, end = spacing.small, top = spacing.small, bottom = spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dashboard_sticky_switch_prompt, targetName),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(spacing.small))
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1)
                }
                Button(onClick = onConfirm) {
                    Text(stringResource(R.string.dashboard_action_switch), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DashboardTopBar(
    showImportAction: Boolean,
    onImport: () -> Unit,
    isImporting: Boolean,
    compactHeight: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = spacing.large,
                vertical = if (compactHeight) spacing.xSmall else spacing.medium,
            )
            .defaultMinSize(minHeight = if (compactHeight) TopBarCompactMinHeight else TopBarActionMinHeight),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = showImportAction,
            enter = fadeIn() + scaleIn(initialScale = TopBarActionInitialScale),
            exit = fadeOut() + scaleOut(targetScale = TopBarActionInitialScale),
        ) {
            IconButton(
                onClick = onImport,
                enabled = !isImporting,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                if (isImporting) {
                    val importingCd = stringResource(R.string.import_action_importing_cd)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(SmallIconSize)
                            .semantics { contentDescription = importingCd },
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        painterResource(R.drawable.ic_add),
                        contentDescription = stringResource(R.string.dashboard_action_import_cd),
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardStore.ErrorReason.resolve(): String = when (this) {
    DashboardStore.ErrorReason.NoActiveProfile -> stringResource(R.string.dashboard_error_no_profile)
    is DashboardStore.ErrorReason.DuplicateProfile ->
        stringResource(R.string.dashboard_error_duplicate_profile, name)
    is DashboardStore.ErrorReason.ConnectionFailed ->
        stringResource(R.string.dashboard_connection_error, message)
    is DashboardStore.ErrorReason.SwitchFailed ->
        if (!currentName.isNullOrBlank()) {
            stringResource(R.string.dashboard_switch_failed_still_using, targetName, currentName)
        } else {
            stringResource(R.string.dashboard_switch_failed, targetName)
        }
    is DashboardStore.ErrorReason.ImportFailed ->
        if (message.isBlank()) {
            stringResource(R.string.import_error_failed)
        } else {
            stringResource(R.string.dashboard_error_import_failed, message)
        }

    is DashboardStore.ErrorReason.ProfilesImported -> when {
        failures.isEmpty() -> pluralStringResource(R.plurals.import_links_done, imported, imported)
        imported == 0 -> stringResource(R.string.import_links_none) + "\n" + importFailuresText(failures)
        else -> stringResource(R.string.import_links_partial, imported, total) + "\n" + importFailuresText(failures)
    }
}

private val DashboardMaxWidth = 1200.dp
private val ExpandedWidthBreakpoint = 840.dp
private val LandscapeTwoColumnMinWidth = 600.dp
private val CompactHeightBreakpoint = 500.dp
private val StickySwitchBarReserveHeight = 84.dp
private const val StickySwitchStackFontScale = 1.3f
private val SmallIconSize = 20.dp
private val TopBarActionMinHeight = 48.dp
private val TopBarCompactMinHeight = 40.dp
private const val TopBarActionInitialScale = 0.85f
