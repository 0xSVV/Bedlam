package ru.shapovalov.bedlam.feature.profileconfig.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.isRealmAddress
import ru.shapovalov.bedlam.feature.profileconfig.presentation.ProfileConfigComponent
import ru.shapovalov.bedlam.feature.profileconfig.presentation.ProfileConfigStore
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.config.HysteriaConfig

private val SaveProgressSize = 18.dp

private val ProfileConfigStore.State.toolbarVisible: Boolean
    get() = (draft != null) && !editMode && !isLoading && !notFound && !isDeleting

private val ClipboardJson = Json {
    prettyPrint = true
    encodeDefaults = true
}

// Android's nullable getter/non-null setter cannot be used as a writable Kotlin property.
@Suppress("UsePropertyAccessSyntax")
@Composable
fun ProfileConfigContent(component: ProfileConfigComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = remember(context) {
        context.getSystemService(ClipboardManager::class.java)
    }
    val clipboardLabel = stringResource(R.string.profile_config_clip_label)
    val copiedMessage = stringResource(R.string.profile_config_copy_success)
    val linkClipLabel = stringResource(R.string.profile_config_link_clip_label)
    val linkCopiedMessage = stringResource(R.string.profile_config_link_copy_success)
    val linkShareTitle = stringResource(R.string.profile_config_action_share_link)
    val linkUnavailableMessage = stringResource(R.string.profile_config_link_unavailable)
    var pendingLink by remember { mutableStateOf<PendingLink?>(null) }

    fun deliverLink(action: LinkAction, uri: String) {
        when (action) {
            LinkAction.Share -> {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, uri)
                try {
                    context.startActivity(Intent.createChooser(send, linkShareTitle))
                } catch (_: Exception) {
                    // No share target available on device.
                }
            }

            LinkAction.Copy -> {
                val clip = ClipData.newPlainText(linkClipLabel, uri)
                clip.description.extras = sensitiveClipExtras()
                clipboardManager?.setPrimaryClip(clip)
                scope.launch { snackbarHostState.showSnackbar(linkCopiedMessage) }
            }
        }
    }

    fun exportLink(action: LinkAction) {
        val current = state.draft ?: return
        when (val export = planLinkExport(current, state.original?.name.orEmpty())) {
            is LinkExport.Ready -> deliverLink(action, export.uri)
            is LinkExport.NeedsConfirmation -> pendingLink = PendingLink(action, export)
            LinkExport.Unavailable -> scope.launch { snackbarHostState.showSnackbar(linkUnavailableMessage) }
        }
    }

    BackHandler(enabled = state.editMode) { component.onBackPressed() }

    val reconnectMessage = stringResource(R.string.profile_config_reconnect_hint)
    val reconnectAction = stringResource(R.string.action_reconnect)

    val saveErrorMessage = state.saveError?.let {
        stringResource(R.string.profile_config_save_error, it)
    }
    LaunchedEffect(saveErrorMessage) {
        val msg = saveErrorMessage ?: return@LaunchedEffect
        component.onDismissError()
        if (snackbarHostState.currentSnackbarData?.visuals?.message == msg) return@LaunchedEffect
        snackbarHostState.dismissShowing(reconnectMessage)
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    LaunchedEffect(state.offerReconnect) {
        if (!state.offerReconnect) return@LaunchedEffect
        component.onReconnectOfferShown()
        snackbarHostState.dismissShowing(reconnectMessage)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = reconnectMessage,
                actionLabel = reconnectAction,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) component.onReconnect()
        }
    }

    SideEffect(state.notFound) {
        if (state.notFound) component.onClose()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.original?.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.profile_config_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = component::onBackPressed,
                        enabled = !state.isSaving,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = { TopActions(state, component) },
            )
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                ProfileActionsToolbar(
                    visible = state.toolbarVisible,
                    onDelete = component::onRequestDelete,
                    onShareLink = { exportLink(LinkAction.Share) },
                    onCopyLink = { exportLink(LinkAction.Copy) },
                    onCopyConfig = {
                        val current = state.draft ?: return@ProfileActionsToolbar
                        val clip = ClipData.newPlainText(
                            clipboardLabel,
                            current.toClipboardText(state.original?.name.orEmpty()),
                        )
                        clip.description.extras = sensitiveClipExtras()
                        clipboardManager?.setPrimaryClip(clip)
                        scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                    },
                    onEdit = component::onEnterEditMode,
                    modifier = Modifier
                        .padding(vertical = FloatingToolbarDefaults.ScreenOffset),
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { Snackbar(snackbarData = it) }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            val draft = state.draft
            when {
                state.isLoading -> CenteredSpinner()
                state.notFound -> NotFoundMessage()
                draft != null -> ConfigBody(
                    draft = draft,
                    name = state.draftName.orEmpty(),
                    editMode = state.editMode,
                    onDraftChanged = component::onDraftChanged,
                    onNameChanged = component::onDraftNameChanged,
                    onNumericValidityChanged = component::onNumericFieldValidityChanged,
                    hasNumericErrors = state.invalidNumericFields.isNotEmpty(),
                )
            }

        }
    }

    if (state.pendingDeleteConfirmation) {
        DeleteConfirmationDialog(
            onConfirm = component::onConfirmDelete,
            onDismiss = component::onCancelDelete,
        )
    }

    if (state.pendingDiscardConfirmation) {
        DiscardConfirmationDialog(
            onConfirm = component::onDiscardChanges,
            onDismiss = component::onKeepEditing,
        )
    }

    pendingLink?.let { pending ->
        LinkWarningDialog(
            pending = pending,
            onConfirm = {
                pendingLink = null
                deliverLink(pending.action, pending.export.uri)
            },
        ) { pendingLink = null }
    }
}

private enum class LinkAction { Share, Copy }

private data class PendingLink(val action: LinkAction, val export: LinkExport.NeedsConfirmation)

@Composable
private fun LinkWarningDialog(
    pending: PendingLink,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val warnings = pending.export.warnings
    val gaps = warnings - LinkWarning.InsecureWithoutPinElsewhere
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_config_link_warning_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                if (LinkWarning.InsecureWithoutPinElsewhere in warnings) {
                    Text(stringResource(R.string.profile_config_link_warning_insecure_pin))
                }
                if (gaps.isNotEmpty()) {
                    Text(stringResource(R.string.profile_config_link_warning_intro))
                    gaps.forEach { Text("• ${it.label()}") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(
                        when (pending.action) {
                            LinkAction.Share -> R.string.profile_config_action_share_link
                            LinkAction.Copy -> R.string.profile_config_action_copy_link
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun LinkWarning.label(): String = stringResource(
    when (this) {
        LinkWarning.InsecureWithoutPinElsewhere -> R.string.profile_config_link_warning_insecure_pin
        LinkWarning.CustomCa -> R.string.profile_config_link_gap_ca
        LinkWarning.ClientCertificate -> R.string.profile_config_link_gap_client_certificate
        LinkWarning.Quic -> R.string.profile_config_link_gap_quic
        LinkWarning.Congestion -> R.string.profile_config_link_gap_congestion
        LinkWarning.Bandwidth -> R.string.profile_config_link_gap_bandwidth
        LinkWarning.HopInterval -> R.string.profile_config_link_gap_hop_interval
        LinkWarning.ObfuscationPacketSize -> R.string.profile_config_link_gap_packet_size
    },
)

private fun SnackbarHostState.dismissShowing(message: String) {
    currentSnackbarData?.takeIf { it.visuals.message == message }?.dismiss()
}

@SuppressLint("InlinedApi")
private fun sensitiveClipExtras() = PersistableBundle().apply {
    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
}

@Composable
private fun TopActions(
    state: ProfileConfigStore.State,
    component: ProfileConfigComponent,
) {
    val ready = (state.draft != null) && !state.isLoading && !state.notFound
    if (!ready) return

    AnimatedContent(
        targetState = state.editMode,
        transitionSpec = {
            fadeIn(tween(durationMillis = 180, delayMillis = 60)) togetherWith
                    fadeOut(tween(durationMillis = 90))
        },
        label = "profile-config-top-actions",
    ) { editMode ->
        if (!editMode) {
            Spacer(Modifier.size(0.dp))
        } else {
            Row {
                TextButton(onClick = component::onCancelEdit, enabled = !state.isSaving) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(
                    onClick = component::onSave,
                    enabled = !state.isSaving && state.canSave,
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(SaveProgressSize),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProfileActionsToolbar(
    visible: Boolean,
    onDelete: () -> Unit,
    onShareLink: () -> Unit,
    onCopyLink: () -> Unit,
    onCopyConfig: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var copyMenuOpen by remember { mutableStateOf(value = false) }
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(motion.defaultSpatialSpec()) { it * 2 } +
                fadeIn(motion.defaultEffectsSpec()),
        exit = slideOutVertically(motion.defaultSpatialSpec()) { it * 2 } +
                fadeOut(motion.defaultEffectsSpec()),
        modifier = modifier,
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = onEdit) {
                    Icon(
                        painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.profile_config_action_edit),
                    )
                }
            },
        ) {
            IconButton(onClick = onDelete) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.profile_config_action_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            IconButton(onClick = onShareLink) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = stringResource(R.string.profile_config_action_share_link),
                )
            }
            Box {
                IconButton(onClick = { copyMenuOpen = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_content_copy),
                        contentDescription = stringResource(R.string.profile_config_action_copy_menu),
                    )
                }
                DropdownMenu(expanded = copyMenuOpen, onDismissRequest = { copyMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.profile_config_action_copy_link)) },
                        onClick = {
                            copyMenuOpen = false
                            onCopyLink()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.profile_config_action_copy)) },
                        onClick = {
                            copyMenuOpen = false
                            onCopyConfig()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_config_delete_title)) },
        text = { Text(stringResource(R.string.profile_config_delete_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.profile_config_delete_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun DiscardConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_config_discard_title)) },
        text = { Text(stringResource(R.string.profile_config_discard_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.profile_config_discard_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.profile_config_discard_keep))
            }
        },
    )
}

@Composable
internal fun ConfigBody(
    draft: HysteriaConfig,
    name: String,
    editMode: Boolean,
    onDraftChanged: (HysteriaConfig) -> Unit,
    onNameChanged: (String) -> Unit,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
    hasNumericErrors: Boolean = false,
) {
    var advancedExpanded by rememberSaveable { mutableStateOf(value = false) }
    val latestDraft by rememberUpdatedState(draft)
    val onServerChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.ServerCredentials ->
            onDraftChanged(latestDraft.copy(server = value))
        }
    }
    val onRealmChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.RealmOptions ->
            onDraftChanged(latestDraft.copy(realm = value))
        }
    }
    val onTlsChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.TlsOptions ->
            onDraftChanged(latestDraft.copy(tls = value))
        }
    }
    val onObfuscationChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.ObfuscationOptions ->
            onDraftChanged(latestDraft.copy(obfuscation = value))
        }
    }
    val onQuicChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.QuicOptions ->
            onDraftChanged(latestDraft.copy(quic = value))
        }
    }
    val onCongestionChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.CongestionOptions ->
            onDraftChanged(latestDraft.copy(congestion = value))
        }
    }
    val onBandwidthChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.BandwidthOptions ->
            onDraftChanged(latestDraft.copy(bandwidth = value))
        }
    }
    val onTransportChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.TransportOptions ->
            onDraftChanged(latestDraft.copy(transport = value))
        }
    }
    val onBehaviorChanged = remember(onDraftChanged) {
        { value: ru.shapovalov.hysteria.config.BehaviorOptions ->
            onDraftChanged(latestDraft.copy(behavior = value))
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = MaterialTheme.spacing.large,
            end = MaterialTheme.spacing.large,
            top = MaterialTheme.spacing.medium,
            bottom = MaterialTheme.spacing.medium,
        ),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        item(key = "profile", contentType = "profile") { ProfileSection(name, editMode, onNameChanged) }
        item(key = "server", contentType = "server") { ServerSection(draft.server, editMode, onServerChanged) }
        if (isRealmAddress(draft.server.address) || (draft.realm != null)) {
            item(key = "realm", contentType = "realm") {
                RealmSection(draft.realm, editMode, onRealmChanged, onNumericValidityChanged)
            }
        }
        item(key = "tls", contentType = "tls") { TlsSection(draft.tls, editMode, onTlsChanged) }
        val showAdvanced = advancedExpanded || hasNumericErrors
        item(key = "advanced-toggle", contentType = "advanced-toggle") {
            TextButton(
                onClick = { advancedExpanded = !advancedExpanded },
                enabled = !hasNumericErrors,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (showAdvanced) {
                            R.string.profile_config_hide_advanced
                        } else {
                            R.string.profile_config_show_advanced
                        },
                    ),
                )
            }
        }
        if (showAdvanced) {
            item(key = "obfuscation", contentType = "obfuscation") {
                ObfuscationSection(draft.obfuscation, editMode, onObfuscationChanged, onNumericValidityChanged)
            }
            item(key = "quic", contentType = "quic") {
                QuicSection(draft.quic, editMode, onQuicChanged, onNumericValidityChanged)
            }
            item(key = "congestion", contentType = "congestion") {
                CongestionSection(draft.congestion, editMode, onCongestionChanged)
            }
            item(key = "bandwidth", contentType = "bandwidth") {
                BandwidthSection(draft.bandwidth, editMode, onBandwidthChanged, onNumericValidityChanged)
            }
            item(key = "transport", contentType = "transport") {
                TransportSection(draft.transport, editMode, onTransportChanged, onNumericValidityChanged)
            }
            item(key = "behavior", contentType = "behavior") {
                BehaviorSection(draft.behavior, editMode, onBehaviorChanged)
            }
        }
        item(key = "docs", contentType = "docs") { DocsFooter() }
    }
}

@Composable
private fun DocsFooter() {
    val uriHandler = LocalUriHandler.current
    val url = stringResource(R.string.profile_config_docs_url)
    ElevatedButton(
        onClick = {
            try {
                uriHandler.openUri(url)
            } catch (_: Exception) {
                // No browser available on device.
            }
        },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = ButtonDefaults.elevatedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        contentPadding = PaddingValues(MaterialTheme.spacing.large),
    ) {
        Text(
            text = stringResource(R.string.profile_config_docs_link),
            style = MaterialTheme.typography.titleSmallEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        Icon(
            painterResource(R.drawable.ic_keyboard_arrow_right),
            contentDescription = null,
        )
    }
}

@Composable
internal fun CenteredSpinner() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator()
    }
}

@Composable
internal fun NotFoundMessage() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(MaterialTheme.spacing.large),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.profile_config_not_found),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun HysteriaConfig.toClipboardText(name: String): String {
    val config = ClipboardJson.encodeToJsonElement(this).jsonObject
    val named = if (name.isBlank()) config else JsonObject(mapOf("name" to JsonPrimitive(name)) + config)
    return ClipboardJson.encodeToString(named)
}
