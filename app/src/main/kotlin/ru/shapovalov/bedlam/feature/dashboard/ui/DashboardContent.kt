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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardComponent
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardStore
import ru.shapovalov.bedlam.ui.layout.windowHeight
import ru.shapovalov.bedlam.ui.layout.windowWidth
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardContent(component: DashboardComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val resumed by component.isResumed.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val spacing = MaterialTheme.spacing

    val errorText = state.error?.resolve()
    val connectionFailure = state.error is DashboardStore.ErrorReason.ConnectionFailed
    val listsFailures = (state.error as? DashboardStore.ErrorReason.ProfilesImported)?.failures?.isNotEmpty() == true
    val sheetOpen = state.importSheet != null
    val connectionSnackbar = remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(errorText, sheetOpen, resumed) {
        val msg = errorText ?: return@LaunchedEffect
        if (sheetOpen || !resumed) return@LaunchedEffect
        component.onDismissError()
        if (snackbarHostState.currentSnackbarData?.visuals?.message == msg) return@LaunchedEffect
        val snackbar = scope.launch {
            snackbarHostState.showSnackbar(
                message = msg,
                withDismissAction = listsFailures,
                duration = if (listsFailures) SnackbarDuration.Long else SnackbarDuration.Short,
            )
        }
        if (connectionFailure) connectionSnackbar.value = snackbar
    }
    val inErrorState = state.connectionState is ConnectionState.Error
    LaunchedEffect(inErrorState) {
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
    val width = windowWidth()
    val height = windowHeight()
    val isCompactHeight = height < CompactHeightBreakpoint
    val expanded = width >= ExpandedWidthBreakpoint ||
        (width >= LandscapeTwoColumnMinWidth && isCompactHeight)
    val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()
    val narrowListState = rememberLazyListState()
    val heroVisible by remember(narrowListState) {
        derivedStateOf {
            narrowListState.layoutInfo.visibleItemsInfo.any { it.key == "dashboard-hero" }
        }
    }
    val pendingSwitchTarget = state.pendingSwitchProfile
    val showStickySwitchBar = !expanded && pendingSwitchTarget != null && !heroVisible
    val showTopImportAction = state.profilesLoaded && state.profiles.isNotEmpty()
    val hero: @Composable () -> Unit = {
        ConnectionHero(
            connectionState = state.displayedConnectionState,
            connectedSinceMillis = state.connectedSinceMillis,
            hasActiveProfile = state.activeProfile != null,
            hasProfiles = state.profiles.isNotEmpty(),
            activeProfileName = state.activeProfile?.name,
            pendingSwitchName = state.pendingSwitchProfile?.name,
            onToggle = component::onToggleConnection,
            onConfirmSwitch = component::onConfirmSwitch,
            onCancelSwitch = component::onCancelSwitch,
            onOpenSession = component::onOpenSession,
            onImport = onImport,
            isImporting = state.isImporting,
            compactHeight = isCompactHeight,
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            ),
    ) {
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
                    val columnBottomPadding = (if (isCompactHeight) spacing.medium else spacing.large) + bottomInset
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
                                .padding(top = columnTopPadding, bottom = columnBottomPadding),
                        ) { hero() }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(top = columnTopPadding, bottom = columnBottomPadding),
                        ) {
                            profilesCardItems(
                                profiles = state.profiles,
                                activeProfileId = state.activeProfileId,
                                latencies = state.latencies,
                                latencyMeasuredAt = state.latencyMeasuredAt,
                                onSelect = component::onSelectProfile,
                                onOpenConfig = component::onOpenProfileConfig,
                                onPingAll = component::onPingAllProfiles,
                                onPingProfile = component::onPingProfile,
                                onImport = onImport,
                                isImporting = state.isImporting,
                            )
                        }
                    }
                }
            }
        } else {
            val extraBottomForStickyBar = if (showStickySwitchBar) StickySwitchBarReserveHeight else 0.dp
            LazyColumn(
                state = narrowListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = spacing.large + bottomInset + extraBottomForStickyBar),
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
                        activeProfileId = state.activeProfileId,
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
                }
            }
        }
        AnimatedVisibility(
            visible = showStickySwitchBar,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = spacing.large, vertical = spacing.medium)
                .padding(bottom = bottomInset),
        ) {
            pendingSwitchTarget?.let { target ->
                StickySwitchConfirmationBar(
                    targetName = target.name,
                    onConfirm = component::onConfirmSwitch,
                    onCancel = component::onCancelSwitch,
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset),
        ) { data -> Snackbar(snackbarData = data) }
    }

    state.importSheet?.let { seed ->
        ImportProfileSheet(
            seed = seed,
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
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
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
                Text(stringResource(R.string.action_cancel))
            }
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.dashboard_action_switch))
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
                    CircularProgressIndicator(
                        modifier = Modifier.size(SmallIconSize),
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

private val ExpandedWidthBreakpoint = 840.dp
private val LandscapeTwoColumnMinWidth = 600.dp
private val CompactHeightBreakpoint = 500.dp
private val StickySwitchBarReserveHeight = 84.dp
private val SmallIconSize = 20.dp
private val TopBarActionMinHeight = 48.dp
private val TopBarCompactMinHeight = 40.dp
private const val TopBarActionInitialScale = 0.85f
