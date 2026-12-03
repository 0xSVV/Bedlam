package ru.shapovalov.bedlam.feature.session.ui

import android.content.ClipData
import android.os.Build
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.session.presentation.SessionComponent
import ru.shapovalov.bedlam.ui.theme.spacing

private const val RefreshSpinDurationMs = 1000

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SessionContent(component: SessionComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val spacing = MaterialTheme.spacing
    val clipboard = LocalClipboard.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSpeedTest by rememberSaveable { mutableStateOf(false) }
    var speedTestReloadToken by remember { mutableIntStateOf(0) }

    BackHandler(enabled = showSpeedTest) { showSpeedTest = false }

    val unknownErrorText = stringResource(R.string.session_error_unknown)
    val refreshError = state.errorMessage?.takeIf { state.info != null && !showSpeedTest }
    LaunchedEffect(refreshError, unknownErrorText) {
        val msg = refreshError ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(
            message = msg.ifBlank { unknownErrorText },
            duration = SnackbarDuration.Short,
        )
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

    val spinRotation = if (!showSpeedTest && state.isLoading) {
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data -> Snackbar(snackbarData = data) }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(if (showSpeedTest) R.string.session_speed_test_title else R.string.session_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (showSpeedTest) showSpeedTest = false else component.onBackPressed()
                        },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (showSpeedTest) {
                        IconButton(onClick = { speedTestReloadToken++ }) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.session_action_refresh_cd),
                            )
                        }
                    } else {
                        IconButton(onClick = component::onRefresh, enabled = !state.isLoading) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.session_action_refresh_cd),
                                modifier = Modifier.graphicsLayer {
                                    rotationZ = spinRotation?.value ?: 0f
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (showSpeedTest) {
            SpeedTestWebView(
                reloadToken = speedTestReloadToken,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            val errorMessage = state.errorMessage
            val info = state.info
            val cardState: CardState = when {
                state.isLoading && info == null -> CardState.Loading
                errorMessage != null && info == null -> CardState.Error(
                    errorMessage.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.session_error_unknown)
                )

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
                        onRetry = component::onRefresh,
                    )

                    is CardState.Success -> InfoCard(info = target.info, onCopy = onCopy)
                }
            }

            Text(
                text = stringResource(R.string.session_ip_explainer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = spacing.small),
            )

            SpeedTestCard(onOpen = { showSpeedTest = true })

            Spacer(Modifier.height(spacing.large))
        }
    }
}
