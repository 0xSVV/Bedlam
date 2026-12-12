package ru.shapovalov.bedlam.feature.session.ui

import android.content.ClipData
import android.os.Build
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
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
fun SessionContent(component: SessionComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val worldMapData by produceState<WorldMapData?>(initialValue = null, context) {
        value = WorldMapAssetLoader.load(context.assets)
    }
    SessionScreen(
        state = state,
        worldMapData = worldMapData,
        onRefresh = component::onRefresh,
        onTogglePrivacyMask = component::onTogglePrivacyMask,
        onBack = component::onBackPressed,
        onOpenSpeedTest = component::onOpenSpeedTest,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SessionScreen(
    state: SessionStore.State,
    worldMapData: WorldMapData?,
    onRefresh: () -> Unit,
    onTogglePrivacyMask: () -> Unit,
    onBack: () -> Unit,
    onOpenSpeedTest: () -> Unit,
    modifier: Modifier = Modifier,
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

    var rootPosInRoot by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var mapBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    val isPreview = LocalInspectionMode.current
    var motionEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val motionScale = currentCoroutineContext()[MotionDurationScale] ?: return@LaunchedEffect
        snapshotFlow { motionScale.scaleFactor > 0f }.collect { motionEnabled = it }
    }
    LaunchedEffect(state.privacyMasked) {
        if (state.privacyMasked && isMapOpen) {
            isMapOpen = false
        }
    }
    // Single shared rose phase passed without reading .value here so the card and fullscreen map
    // stay rotationally locked across transitions with zero recomposition of SessionScreen.
    val sharedRosePhase = if (motionEnabled && !isPreview) {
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
        isMapOpen = false
    }

    val lastCheckedText = remember(state.lastCheckedAtMillis, context) {
        state.lastCheckedAtMillis?.let { millis ->
            DateFormat.getTimeFormat(context).format(Date(millis))
        }
    }

    val onCopy: (String, String) -> Unit = { label, value ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, value)))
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

    val spinRotation = if (!isMapOpen && state.isLoading) {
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
        Scaffold(
            modifier = Modifier.fillMaxSize(),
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
                        IconButton(onClick = onBack) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.session_action_refresh_cd),
                                modifier = Modifier.graphicsLayer {
                                    rotationZ = spinRotation?.value ?: 0f
                                },
                            )
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.large, vertical = spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.medium),
            ) {
                ConnectionDetailsCard(
                    connectionState = state.connectionState,
                    activeProfileName = state.activeProfileName,
                    appFilterMode = state.appFilterMode,
                    lastCheckedText = lastCheckedText,
                    privacyMasked = state.privacyMasked,
                    onTogglePrivacyMask = onTogglePrivacyMask,
                )

                val errorMessage = state.errorMessage
                val info = state.info
                val unknownErrorText = stringResource(R.string.session_error_unknown)
                val resolvedError = errorMessage?.let { it.takeIf(String::isNotBlank) ?: unknownErrorText }
                val cardState: CardState = when {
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
                    when (target) {
                        CardState.Loading -> SkeletonInfoCard()
                        is CardState.Error -> ErrorCard(
                            message = target.message,
                            onRetry = onRefresh,
                        )

                        is CardState.Success -> InfoCard(
                            info = target.info,
                            mapData = worldMapData,
                            sharedRosePhase = sharedRosePhase,
                            onMapBoundsInRootChanged = { bounds ->
                                if (mapBoundsInRoot != bounds) mapBoundsInRoot = bounds
                            },
                            onCopy = onCopy,
                            onOpenMap = onOpenMap,
                            privacyMasked = state.privacyMasked,
                            refreshErrorMessage = resolvedError,
                            lastCheckedText = lastCheckedText,
                            onRetry = onRefresh,
                        )
                    }
                }

                val explainerRes = when {
                    state.connectionState is ConnectionState.Connected &&
                        state.appFilterMode != AppFilterMode.All ->
                        R.string.session_ip_explainer_split_tunnel

                    state.connectionState !is ConnectionState.Connected ->
                        R.string.session_ip_explainer_direct

                    else -> R.string.session_ip_explainer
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

        if (isMapMounted) {
            val currentInfo = state.info.takeUnless { state.privacyMasked }
            val sourceBoundsInParent = mapBoundsInRoot?.translate(-rootPosInRoot.x, -rootPosInRoot.y)
            SessionMapExplorer(
                mapData = worldMapData,
                markerLatitude = currentInfo?.latitude,
                markerLongitude = currentInfo?.longitude,
                isOpen = isMapOpen,
                sourceBoundsInParent = sourceBoundsInParent,
                parentSize = rootSize,
                onRequestClose = { isMapOpen = false },
                onDismissed = { isMapMounted = false },
                precomputedRingPaths = explorerAssets.ringPaths,
                precomputedLabelBoundsPx = explorerAssets.labelBoundsPx,
                sharedRosePhase = sharedRosePhase,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
