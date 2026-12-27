package ru.shapovalov.bedlam.feature.session.ui

import android.content.ClipData
import android.content.ClipDescription
import android.os.Build
import android.os.PersistableBundle
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.vpn.BedlamLookupPolicy
import ru.shapovalov.bedlam.core.vpn.resolveBedlamLookupPolicy
import ru.shapovalov.bedlam.feature.session.data.WorldMapAssetLoader
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData
import ru.shapovalov.bedlam.feature.session.presentation.SessionComponent
import ru.shapovalov.bedlam.feature.session.presentation.SessionStore
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.ConnectionState
import java.util.Date

private const val RefreshSpinDurationMs = 1000
private const val SharedRoseCycleDurationMs = 14_000

@Composable
fun SessionContent(
    component: SessionComponent,
    masked: Boolean,
    onMaskedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by component.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val worldMapData by produceState<WorldMapData?>(initialValue = null, context) {
        value = WorldMapAssetLoader.load(context.assets)
    }
    SessionScreen(
        state = state,
        masked = masked,
        onMaskedChange = onMaskedChange,
        worldMapData = worldMapData,
        onRefresh = component::onRefresh,
        onBack = component::onBackPressed,
        onOpenSpeedTest = component::onOpenSpeedTest,
        onOpenAppSelection = component::onOpenAppSelection,
        onOpenLogs = component::onOpenLogs,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SessionScreen(
    state: SessionStore.State,
    masked: Boolean,
    onMaskedChange: (Boolean) -> Unit,
    worldMapData: WorldMapData?,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenSpeedTest: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppSelection: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
) {
    val spacing = MaterialTheme.spacing
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var isMapOpen by rememberSaveable { mutableStateOf(false) }
    var isMapMounted by rememberSaveable { mutableStateOf(isMapOpen) }
    val explorerAssets = rememberSessionMapExplorerAssets(worldMapData)
    val mapLauncherFocusRequester = remember { FocusRequester() }
    var restoreFocusAfterMapClose by remember { mutableStateOf(false) }

    var rootPosInRoot by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var mapBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    val isPreview = LocalInspectionMode.current
    var motionEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val motionScale = currentCoroutineContext()[MotionDurationScale] ?: return@LaunchedEffect
        snapshotFlow { motionScale.scaleFactor > 0f }.collect { motionEnabled = it }
    }
    LaunchedEffect(isMapMounted) {
        if (!isMapMounted && restoreFocusAfterMapClose) {
            restoreFocusAfterMapClose = false
            try {
                mapLauncherFocusRequester.requestFocus()
            } catch (_: Exception) {
                // Launcher not currently attached.
            }
        }
    }

    val infoLat = state.info?.latitude
    val infoLon = state.info?.longitude
    val hasVisibleMarker = !masked && infoLat != null && infoLon != null && infoLat.isFinite() && infoLon.isFinite()
    // Single shared rose phase active only when a marker is visible (stopped on empty/error).
    val sharedRosePhase = if (motionEnabled && !isPreview && hasVisibleMarker) {
        rememberInfiniteTransition(label = "session-shared-rose").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = SharedRoseCycleDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "session-shared-rose-phase",
        )
    } else {
        null
    }

    BackHandler(enabled = isMapOpen) {
        restoreFocusAfterMapClose = true
        isMapOpen = false
    }

    val lastCheckedText = remember(state.lastCheckedAtMillis, context) {
        state.lastCheckedAtMillis?.let { millis ->
            DateFormat.getTimeFormat(context).format(Date(millis))
        }
    }

    val onCopy: (String, String) -> Unit = { label, value ->
        scope.launch {
            val clipData = ClipData.newPlainText(label, value).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    description.extras = PersistableBundle().apply {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
            }
            clipboard.setClipEntry(ClipEntry(clipData))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.session_value_copied, label),
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    val onOpenMap: () -> Unit = remember {
        {
            isMapMounted = true
            isMapOpen = true
        }
    }

    val spinRotation = if (!isMapOpen && state.isLoading && motionEnabled) {
        rememberInfiniteTransition(label = "session-refresh-spin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = RefreshSpinDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "session-refresh-rotation",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootPosInRoot = coords.positionInRoot()
                rootSize = coords.size
            },
    ) {
        val scaffoldIsolation = if (isMapOpen) {
            Modifier
                .focusProperties { canFocus = false }
                .semantics { hideFromAccessibility() }
                .clearAndSetSemantics {}
        } else {
            Modifier
        }

        val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
        val layoutDirection = LocalLayoutDirection.current
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .then(scaffoldIsolation),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data -> Snackbar(snackbarData = data) }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.session_title),
                            style = MaterialTheme.typography.titleLargeEmphasized,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, enabled = !isMapOpen) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                isMapMounted = false
                                restoreFocusAfterMapClose = false
                                onMaskedChange(!masked)
                            },
                            enabled = !isMapOpen,
                        ) {
                            Icon(
                                painterResource(if (masked) R.drawable.ic_visibility else R.drawable.ic_visibility_off),
                                contentDescription = stringResource(
                                    if (masked) R.string.session_show_details else R.string.session_hide_details,
                                ),
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            enabled = !isMapOpen && !state.isLoading && !state.isRouteInFlux,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.session_action_refresh_cd),
                                modifier = Modifier.graphicsLayer {
                                    rotationZ = spinRotation?.value ?: 0f
                                },
                            )
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    ),
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = padding.calculateStartPadding(layoutDirection),
                        top = padding.calculateTopPadding(),
                        end = padding.calculateEndPadding(layoutDirection),
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = spacing.large,
                        end = spacing.large,
                        top = spacing.medium,
                        bottom = spacing.medium + padding.calculateBottomPadding(),
                    ),
                verticalArrangement = Arrangement.spacedBy(spacing.medium),
            ) {
                // Remove the previous card and its semantics immediately, including during a crossfade.
                if (masked) {
                    MaskedSessionCard()
                } else {
                    val errorMessage = state.errorMessage
                    val info = state.info
                    val unknownErrorText = stringResource(R.string.session_error_unknown)
                    val resolvedError = errorMessage?.let { it.takeIf(String::isNotBlank) ?: unknownErrorText }
                    val isInFlux = state.isRouteInFlux
                    val cardState: CardState = when {
                        isInFlux && info == null -> CardState.InFlux(state.connectionState)
                        state.isLoading && info == null -> CardState.Loading
                        resolvedError != null && info == null -> CardState.Error(resolvedError)
                        info != null -> CardState.Success(info)
                        else -> CardState.Loading
                    }

                    AnimatedContent(
                        targetState = cardState,
                        modifier = Modifier.fillMaxWidth(),
                        transitionSpec = {
                            if (initialState is CardState.Loading || targetState is CardState.Loading) {
                                fadeIn(tween(durationMillis = 220)) togetherWith fadeOut(tween(durationMillis = 120))
                            } else {
                                (fadeIn(tween(durationMillis = 220, delayMillis = 90)) +
                                        scaleIn(
                                            tween(durationMillis = 220, delayMillis = 90),
                                            initialScale = 0.96f,
                                        ))
                                    .togetherWith(
                                        fadeOut(tween(durationMillis = 90)) +
                                                scaleOut(tween(durationMillis = 90), targetScale = 0.96f),
                                    )
                            }
                        },
                        contentKey = { it::class },
                        label = "session-card",
                    ) { target ->
                        SessionCardContent(
                            target = target,
                            worldMapData = worldMapData,
                            sharedRosePhase = sharedRosePhase,
                            onMapBoundsInRootChanged = { bounds ->
                                if (mapBoundsInRoot != bounds) mapBoundsInRoot = bounds
                            },
                            onCopy = onCopy,
                            onOpenMap = onOpenMap,
                            mapLauncherFocusRequester = mapLauncherFocusRequester,
                            refreshErrorMessage = resolvedError,
                            lastCheckedText = lastCheckedText,
                            onRetry = onRefresh,
                        )
                    }
                }

                ConnectionDetailsCard(
                    connectionState = state.connectionState,
                    activeProfileName = state.activeProfileName.takeUnless { masked },
                    hideErrorDetails = masked,
                    appFilterMode = state.appFilterMode,
                    appFilterSelectedCount = state.appFilterSelectedCount,
                    appliedPolicy = state.appliedPolicy,
                    lockdownEnabled = state.lockdownEnabled,
                    lastStopActor = state.lastStopActor,
                    lastCheckedText = lastCheckedText,
                    onOpenAppSelection = onOpenAppSelection,
                    onOpenLogs = onOpenLogs,
                )

                val lookupPolicy = resolveBedlamLookupPolicy(
                    appliedPolicy = state.appliedPolicy,
                    configuredMode = state.appFilterMode,
                    configuredSelectedCount = state.appFilterSelectedCount,
                )
                val explainerRes = when (state.connectionState) {
                    is ConnectionState.Connected -> when (lookupPolicy) {
                        BedlamLookupPolicy.ExcludedByAllowlist ->
                            R.string.session_ip_explainer_excluded_allowlist
                        BedlamLookupPolicy.IncludedBedlamOnlyFallback ->
                            R.string.session_ip_explainer_bedlam_only
                        BedlamLookupPolicy.IncludedBlocklist ->
                            R.string.session_ip_explainer_split_tunnel
                        BedlamLookupPolicy.IncludedAllApps ->
                            R.string.session_ip_explainer
                    }
                    ConnectionState.Connecting, is ConnectionState.Reconnecting ->
                        R.string.session_ip_explainer_influx
                    is ConnectionState.Error ->
                        R.string.session_ip_explainer_error
                    is ConnectionState.Disconnected ->
                        R.string.session_ip_explainer_direct
                }
                Text(
                    text = stringResource(explainerRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.small),
                )

                SpeedTestCard(onOpen = onOpenSpeedTest)

                Spacer(Modifier.height(spacing.large))
            }
        }

        if (isMapMounted && !masked) {
            val currentInfo = state.info
            val sourceBoundsInParent = if (hasVisibleMarker) {
                mapBoundsInRoot?.translate(-rootPosInRoot.x, -rootPosInRoot.y)
            } else {
                null
            }
            SessionMapExplorer(
                mapData = worldMapData,
                markerLatitude = currentInfo?.latitude,
                markerLongitude = currentInfo?.longitude,
                isOpen = isMapOpen,
                sourceBoundsInParent = sourceBoundsInParent,
                parentSize = rootSize,
                onRequestClose = {
                    restoreFocusAfterMapClose = true
                    isMapOpen = false
                },
                onDismissed = { isMapMounted = false },
                precomputedRingPaths = explorerAssets.ringPaths,
                precomputedLabelBoundsPx = explorerAssets.labelBoundsPx,
                sharedRosePhase = sharedRosePhase,
                locationLabel = currentInfo?.locationLine(),
                lastCheckedText = lastCheckedText,
                onRetry = onRefresh,
                retryEnabled = !state.isRouteInFlux && !state.isLoading,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SessionCardContent(
    target: CardState,
    worldMapData: WorldMapData?,
    sharedRosePhase: androidx.compose.runtime.State<Float>?,
    onMapBoundsInRootChanged: (Rect) -> Unit,
    onCopy: (String, String) -> Unit,
    onOpenMap: () -> Unit,
    mapLauncherFocusRequester: FocusRequester,
    refreshErrorMessage: String?,
    lastCheckedText: String?,
    onRetry: () -> Unit,
) {
    when (target) {
        CardState.Loading -> SkeletonInfoCard()
        is CardState.InFlux -> RouteInFluxCard(connectionState = target.connectionState)
        is CardState.Error -> ErrorCard(
            message = target.message,
            onRetry = onRetry,
        )
        is CardState.Success -> InfoCard(
            info = target.info,
            mapData = worldMapData,
            sharedRosePhase = sharedRosePhase,
            onMapBoundsInRootChanged = onMapBoundsInRootChanged,
            onCopy = onCopy,
            onOpenMap = onOpenMap,
            mapLauncherFocusRequester = mapLauncherFocusRequester,
            refreshErrorMessage = refreshErrorMessage,
            lastCheckedText = lastCheckedText,
            onRetry = onRetry,
        )
    }
}
