package ru.shapovalov.bedlam.feature.update.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.formatBytes
import ru.shapovalov.bedlam.core.util.openUrl
import ru.shapovalov.bedlam.feature.update.presentation.UpdateComponent
import ru.shapovalov.bedlam.feature.update.presentation.UpdateStore
import ru.shapovalov.bedlam.ui.layout.windowHeight
import ru.shapovalov.bedlam.ui.layout.windowWidth
import ru.shapovalov.bedlam.ui.markdown.MarkdownBlockContent
import ru.shapovalov.bedlam.ui.markdown.markdownBlockSpacing
import ru.shapovalov.bedlam.ui.theme.spacing

@Composable
fun UpdateContent(component: UpdateComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    UpdateScreen(
        state = state,
        onInstall = component::onInstall,
        onSkip = component::onSkip,
        onBack = component::onBack,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateScreen(
    state: UpdateStore.State,
    onInstall: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val width = windowWidth()
    val height = windowHeight()
    val fontScale = LocalDensity.current.fontScale
    val isShortAndWide = width >= TwoPaneMinWidth && height < CompactHeightBreakpoint
    val isConstrainedSingleColumn = !isShortAndWide && (height < CompactHeightBreakpoint || fontScale >= LargeTextScrollThreshold)
    val openUrl = remember(context) { { url: String -> context.openUrl(url) } }

    BackHandler { onBack() }

    if (isShortAndWide) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = spacing.large, vertical = spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(spacing.large),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.medium),
            ) {
                CompactUpdateHeader(
                    currentVersion = state.currentVersion,
                    targetVersion = state.update.versionName,
                    sizeBytes = state.update.sizeBytes,
                )
                UpdatePhaseActions(
                    state = state,
                    onInstall = onInstall,
                    onSkip = onSkip,
                    onCancelDownload = onBack,
                    onOpenReleases = { openUrl(GITHUB_RELEASES_URL) },
                )
            }
            ReleaseNotesCard(
                notes = state.update.releaseNotes,
                onOpenUrl = openUrl,
                scrollable = true,
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight(),
            )
        }
    } else if (isConstrainedSingleColumn) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            CompactUpdateHeader(
                currentVersion = state.currentVersion,
                targetVersion = state.update.versionName,
                sizeBytes = state.update.sizeBytes,
            )
            ReleaseNotesCard(
                notes = state.update.releaseNotes,
                onOpenUrl = openUrl,
                scrollable = false,
                modifier = Modifier.fillMaxWidth(),
            )
            UpdatePhaseActions(
                state = state,
                onInstall = onInstall,
                onSkip = onSkip,
                onCancelDownload = onBack,
                onOpenReleases = { openUrl(GITHUB_RELEASES_URL) },
            )
            Spacer(Modifier.height(spacing.small))
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(spacing.xLarge))
            Box(
                modifier = Modifier
                    .size(UpdateBadgeSize)
                    .clip(MaterialShapes.Cookie12Sided.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier.size(UpdateBadgeIconSize),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(spacing.large))
            Text(
                text = stringResource(R.string.update_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(spacing.xSmall))
            Text(
                text = stringResource(
                    R.string.update_version_change,
                    state.currentVersion,
                    state.update.versionName,
                ),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            if (state.update.sizeBytes > 0L) {
                Spacer(Modifier.height(spacing.xSmall))
                Text(
                    text = stringResource(
                        R.string.update_download_size,
                        context.formatBytes(state.update.sizeBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(spacing.large))
            ReleaseNotesCard(
                notes = state.update.releaseNotes,
                onOpenUrl = openUrl,
                scrollable = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            Spacer(Modifier.height(spacing.large))
            UpdatePhaseActions(
                state = state,
                onInstall = onInstall,
                onSkip = onSkip,
                onCancelDownload = onBack,
                onOpenReleases = { openUrl(GITHUB_RELEASES_URL) },
            )
            Spacer(Modifier.height(spacing.large))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CompactUpdateHeader(
    currentVersion: String,
    targetVersion: String,
    sizeBytes: Long,
) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Box(
            modifier = Modifier
                .size(CompactUpdateBadgeSize)
                .clip(MaterialShapes.Cookie12Sided.toShape())
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = null,
                modifier = Modifier.size(CompactUpdateBadgeIconSize),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.update_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    R.string.update_version_change,
                    currentVersion,
                    targetVersion,
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (sizeBytes > 0L) {
                Text(
                    text = stringResource(
                        R.string.update_download_size,
                        context.formatBytes(sizeBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UpdatePhaseActions(
    state: UpdateStore.State,
    onInstall: () -> Unit,
    onSkip: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenReleases: () -> Unit,
) {
    AnimatedContent(
        targetState = state.phase,
        contentKey = { it::class },
        label = "update-phase",
        modifier = Modifier.fillMaxWidth(),
    ) { phase ->
        when (phase) {
            UpdateStore.State.Phase.Idle -> IdleActions(
                onInstall = onInstall,
                onSkip = onSkip,
                lastReminder = state.lastReminder,
            )

            is UpdateStore.State.Phase.Downloading -> DownloadProgress(
                phase = phase,
                onCancel = onCancelDownload,
            )

            UpdateStore.State.Phase.Installing -> InstallingIndicator()

            UpdateStore.State.Phase.NeedsInstallPermission -> InstallPermissionActions(
                onRetry = onInstall,
                onSkip = onSkip,
            )

            UpdateStore.State.Phase.SignatureMismatch -> BlockedActions(
                message = stringResource(R.string.update_error_signature),
                onOpenReleases = onOpenReleases,
                onSkip = onSkip,
            )

            is UpdateStore.State.Phase.Failed -> FailedActions(
                message = phase.message,
                onRetry = onInstall,
                onSkip = onSkip,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReleaseNotesCard(
    notes: String,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
) {
    val spacing = MaterialTheme.spacing
    val blocks = remember(notes) { releaseNotesBlocks(notes) }
    ElevatedCard(modifier = modifier, shape = MaterialTheme.shapes.extraLarge) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(spacing.large),
        ) {
            Text(
                text = stringResource(R.string.update_whats_new),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            if (blocks.isEmpty()) {
                Spacer(Modifier.height(spacing.small))
                Text(
                    text = stringResource(R.string.update_notes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            blocks.forEachIndexed { index, block ->
                MarkdownBlockContent(
                    block = block,
                    onOpenUrl = onOpenUrl,
                    modifier = Modifier.padding(
                        top = if (index == 0) spacing.small else markdownBlockSpacing(block),
                    ),
                )
            }
        }
    }
}

@Composable
internal fun IdleActions(
    onInstall: () -> Unit,
    onSkip: () -> Unit,
    lastReminder: Boolean,
) {
    val spacing = MaterialTheme.spacing
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.update_action_install))
        }
        Spacer(Modifier.height(spacing.xSmall))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.update_action_skip))
        }
        if (lastReminder) {
            Spacer(Modifier.height(spacing.xSmall))
            Text(
                text = stringResource(R.string.update_last_reminder),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadProgress(
    phase: UpdateStore.State.Phase.Downloading,
    onCancel: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (phase.totalBytes > 0L) {
            LinearWavyProgressIndicator(
                progress = {
                    (phase.downloadedBytes.toFloat() / phase.totalBytes).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(spacing.medium))
        Text(
            text = if (phase.totalBytes > 0L) {
                stringResource(
                    R.string.update_downloading,
                    context.formatBytes(phase.downloadedBytes),
                    context.formatBytes(phase.totalBytes),
                )
            } else {
                stringResource(
                    R.string.update_downloading_unknown_total,
                    context.formatBytes(phase.downloadedBytes),
                )
            },
            style = MaterialTheme.typography.labelLargeEmphasized.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onCancel != null) {
            Spacer(Modifier.height(spacing.xSmall))
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InstallingIndicator() {
    val spacing = MaterialTheme.spacing
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LoadingIndicator(modifier = Modifier.size(UpdateLoadingIndicatorSize))
        Spacer(Modifier.height(spacing.xSmall))
        Text(
            text = stringResource(R.string.update_installing),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun FailedActions(message: String, onRetry: () -> Unit, onSkip: () -> Unit) {
    val spacing = MaterialTheme.spacing
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.update_failed, message),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.medium))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.update_action_retry))
        }
        Spacer(Modifier.height(spacing.xSmall))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.update_action_skip))
        }
    }
}

@Composable
internal fun InstallPermissionActions(onRetry: () -> Unit, onSkip: () -> Unit) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (context.packageManager.canRequestPackageInstalls()) {
            onRetry()
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.update_error_install_permission),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.medium))
        Button(
            onClick = {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${context.packageName}".toUri(),
                )
                try {
                    settingsLauncher.launch(intent)
                } catch (_: Exception) {
                    // Settings activity unavailable on device.
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.update_action_allow_installs))
        }
        Spacer(Modifier.height(spacing.xSmall))
        TextButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.update_action_retry))
        }
        Spacer(Modifier.height(spacing.xSmall))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.update_action_skip))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BlockedActions(
    message: String,
    onOpenReleases: () -> Unit = {},
    onSkip: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colorScheme.errorContainer,
        contentColor = colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Text(
                text = stringResource(R.string.update_error_signature_title),
                style = MaterialTheme.typography.titleSmallEmphasized,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onOpenReleases,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.error,
                    contentColor = colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.native_load_error_open_releases))
            }
            OutlinedButton(
                onClick = onSkip,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colorScheme.onErrorContainer,
                ),
                border = BorderStroke(1.dp, colorScheme.onErrorContainer.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.update_action_skip))
            }
        }
    }
}

private const val GITHUB_RELEASES_URL = "https://github.com/0xSVV/Bedlam/releases"
private val TwoPaneMinWidth = 600.dp
private val CompactHeightBreakpoint = 640.dp
private const val LargeTextScrollThreshold = 1.2f
private val UpdateBadgeSize = 96.dp
private val UpdateBadgeIconSize = 40.dp
private val CompactUpdateBadgeSize = 48.dp
private val CompactUpdateBadgeIconSize = 24.dp
private val UpdateLoadingIndicatorSize = 48.dp
