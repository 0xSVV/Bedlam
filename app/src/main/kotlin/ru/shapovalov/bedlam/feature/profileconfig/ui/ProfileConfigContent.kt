package ru.shapovalov.bedlam.feature.profileconfig.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.os.Build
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import ru.shapovalov.bedlam.ui.layout.windowHeight
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.config.HysteriaConfig

private val SaveProgressSize = 18.dp
private val SaveActionMinWidth = 64.dp
private val FloatingToolbarReserveHeight = 96.dp
private val RealmNumericFields = setOf("stunTimeoutMs", "punchTimeoutMs")

private val ProfileConfigStore.State.toolbarVisible: Boolean
    get() = (draft != null) && !editMode && !isLoading && !notFound && !isDeleting

private val ClipboardJson = Json {
    prettyPrint = true
    encodeDefaults = true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileConfigContent(component: ProfileConfigComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val clipboardLabel = stringResource(R.string.profile_config_clip_label)
    val copiedMessage = stringResource(R.string.profile_config_copy_success)
    val linkClipLabel = stringResource(R.string.profile_config_link_clip_label)
    val linkCopiedMessage = stringResource(R.string.profile_config_link_copy_success)
    val linkShareTitle = stringResource(R.string.profile_config_action_share_link)
    val jsonShareTitle = stringResource(R.string.profile_config_action_share_json)
    var showExportDialog by rememberSaveable { mutableStateOf(false) }

    fun deliverExport(
        text: String,
        clipLabel: String,
        copiedToast: String,
        shareTitle: String,
        share: Boolean,
    ) {
        if (share) {
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text)
            try {
                context.startActivity(Intent.createChooser(send, shareTitle))
            } catch (_: Exception) {
                // No share target available on device.
            }
        } else {
            scope.launch {
                val clip = ClipData.newPlainText(clipLabel, text).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        description.extras = PersistableBundle().apply {
                            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                        }
                    }
                }
                clipboard.setClipEntry(ClipEntry(clip))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = copiedToast,
                        duration = SnackbarDuration.Short,
                    )
                }
            }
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

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val toolbarReserve = if (state.toolbarVisible) FloatingToolbarReserveHeight else 0.dp
    val compactEditor = state.editMode && windowHeight() < 480.dp && WindowInsets.isImeVisible
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (!compactEditor) TopAppBar(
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
                            painterResource(
                                if (state.editMode) R.drawable.ic_close else R.drawable.ic_arrow_back
                            ),
                            contentDescription = stringResource(
                                if (state.editMode) R.string.action_cancel else R.string.action_back
                            ),
                        )
                    }
                },
                actions = { TopActions(state, component) },
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = toolbarReserve),
            ) { Snackbar(snackbarData = it) }
        },
    ) { padding ->
        val contentPadding = PaddingValues(
            start = padding.calculateStartPadding(layoutDirection),
            top = padding.calculateTopPadding(),
            end = padding.calculateEndPadding(layoutDirection),
            bottom = 0.dp,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding)
                .imePadding(),
        ) {
            val draft = state.draft
            val hasAdvancedNumericErrors = state.invalidNumericFields.any { it !in RealmNumericFields }
            when {
                state.isLoading -> CenteredSpinner()
                state.notFound -> NotFoundMessage()
                draft != null -> ConfigBody(
                    draft = draft,
                    original = state.original?.config,
                    name = state.draftName.orEmpty(),
                    originalName = state.original?.name.orEmpty(),
                    editMode = state.editMode,
                    onDraftChanged = component::onDraftChanged,
                    onNameChanged = component::onDraftNameChanged,
                    onNumericValidityChanged = component::onNumericFieldValidityChanged,
                    onResetChanges = component::onResetChanges,
                    hasNumericErrors = state.invalidNumericFields.isNotEmpty(),
                    hasAdvancedNumericErrors = hasAdvancedNumericErrors,
                    resetGeneration = state.resetGeneration,
                    inlineLabels = compactEditor,
                    extraBottomPadding = padding.calculateBottomPadding() + toolbarReserve,
                )
            }

            ProfileActionsToolbar(
                visible = state.toolbarVisible,
                onDelete = component::onRequestDelete,
                onExport = { showExportDialog = true },
                onEdit = component::onEnterEditMode,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(vertical = FloatingToolbarDefaults.ScreenOffset),
            )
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

    if (showExportDialog) {
        val current = state.draft
        val currentName = state.original?.name.orEmpty()
        if (current != null) {
            ProfileExportDialog(
                config = current,
                profileName = currentName,
                onDeliver = { text, isLink, share ->
                    showExportDialog = false
                    deliverExport(
                        text = text,
                        clipLabel = if (isLink) linkClipLabel else clipboardLabel,
                        copiedToast = if (isLink) linkCopiedMessage else copiedMessage,
                        shareTitle = if (isLink) linkShareTitle else jsonShareTitle,
                        share = share,
                    )
                },
                onDismiss = { showExportDialog = false },
            )
        }
    }
}

private enum class ExportFormat { Link, Json }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileExportDialog(
    config: HysteriaConfig,
    profileName: String,
    onDeliver: (text: String, isLink: Boolean, share: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val linkPlan = remember(config, profileName) { planLinkExport(config, profileName) }
    val defaultFormat = if (linkPlan is LinkExport.Unavailable) ExportFormat.Json else ExportFormat.Link
    var format by rememberSaveable { mutableStateOf(defaultFormat) }

    val linkUri = when (linkPlan) {
        is LinkExport.Ready -> linkPlan.uri
        is LinkExport.NeedsConfirmation -> linkPlan.uri
        LinkExport.Unavailable -> null
    }
    val linkWarnings = (linkPlan as? LinkExport.NeedsConfirmation)?.warnings.orEmpty()
    val gaps = linkWarnings - LinkWarning.InsecureWithoutPinElsewhere
    val jsonText = remember(config, profileName) { config.toClipboardText(profileName) }
    val activePayload = if (format == ExportFormat.Link) linkUri else jsonText
    val canDeliver = activePayload != null

    // Keep the title, warning and actions in one viewport, even with large text in landscape.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.padding(spacing.medium).widthIn(max = 560.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(spacing.large),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                Text(
                    text = stringResource(R.string.profile_config_export_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    ToggleButton(
                        checked = format == ExportFormat.Link,
                        onCheckedChange = { if (it) format = ExportFormat.Link },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton },
                    ) {
                        Text(
                            text = stringResource(R.string.import_format_link),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    ToggleButton(
                        checked = format == ExportFormat.Json,
                        onCheckedChange = { if (it) format = ExportFormat.Json },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton },
                    ) {
                        Text(
                            text = stringResource(R.string.profile_config_export_format_json),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.profile_config_export_credentials_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )

                if (format == ExportFormat.Link) {
                    if (linkUri == null) {
                        Text(
                            text = stringResource(R.string.profile_config_link_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.profile_config_export_link_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (LinkWarning.InsecureWithoutPinElsewhere in linkWarnings) {
                            Text(
                                text = stringResource(R.string.profile_config_link_warning_insecure_pin),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (gaps.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.profile_config_link_warning_intro),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            gaps.forEach {
                                Text(
                                    text = "• ${it.label()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.profile_config_export_json_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xSmall, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(
                        enabled = canDeliver,
                        onClick = {
                            activePayload?.let { onDeliver(it, format == ExportFormat.Link, false) }
                        },
                    ) {
                        Text(stringResource(R.string.profile_config_action_copy_menu))
                    }
                    TextButton(
                        enabled = canDeliver,
                        onClick = {
                            activePayload?.let { onDeliver(it, format == ExportFormat.Link, true) }
                        },
                    ) {
                        Text(stringResource(R.string.session_action_share))
                    }
                }
            }
        }
    }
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
            TextButton(
                onClick = component::onSave,
                enabled = !state.isSaving && state.canSave,
                modifier = Modifier.defaultMinSize(minWidth = SaveActionMinWidth),
            ) {
                if (state.isSaving) {
                    val savingCd = stringResource(R.string.profile_config_saving_cd)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(SaveProgressSize)
                            .semantics { contentDescription = savingCd },
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
internal fun ProfileActionsToolbar(
    visible: Boolean,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var overflowOpen by remember { mutableStateOf(value = false) }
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
            IconButton(onClick = onExport) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = stringResource(R.string.profile_config_export_title),
                )
            }
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.profile_config_action_more_cd),
                    )
                }
                DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.profile_config_action_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            overflowOpen = false
                            onDelete()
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
    original: HysteriaConfig? = null,
    originalName: String = name,
    onNumericValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
    onResetChanges: () -> Unit = {
        if (original != null) {
            onDraftChanged(original)
            onNameChanged(originalName)
        }
    },
    hasNumericErrors: Boolean = false,
    hasAdvancedNumericErrors: Boolean = hasNumericErrors,
    resetGeneration: Long = 0L,
    extraBottomPadding: Dp = 0.dp,
    inlineLabels: Boolean = false,
) {
    var advancedExpanded by rememberSaveable { mutableStateOf(value = false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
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

    val changedSectionsCount = remember(draft, original, name, originalName) {
        if (original == null) {
            0
        } else {
            var count = 0
            if (name != originalName) count++
            if (draft.server != original.server) count++
            if (draft.realm != original.realm) count++
            if (draft.tls != original.tls) count++
            if (draft.obfuscation != original.obfuscation) count++
            if (draft.quic != original.quic) count++
            if (draft.congestion != original.congestion) count++
            if (draft.bandwidth != original.bandwidth) count++
            if (draft.transport != original.transport) count++
            if (draft.behavior != original.behavior) count++
            count
        }
    }
    val showChangedSummary = editMode && original != null && (changedSectionsCount > 0 || hasNumericErrors)
    val effectiveChangedCount = maxOf(changedSectionsCount, if (hasNumericErrors) 1 else 0)
    val hasRealm = isRealmAddress(draft.server.address) || (draft.realm != null)
    val serverIndex = if (showChangedSummary) 3 else 2
    val tlsIndex = serverIndex + if (hasRealm) 2 else 1
    val advancedIndex = tlsIndex + 1

    CompositionLocalProvider(
        LocalProfileEditorResetGeneration provides resetGeneration,
        LocalInlineProfileLabels provides inlineLabels,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = MaterialTheme.spacing.large,
                end = MaterialTheme.spacing.large,
                top = MaterialTheme.spacing.medium,
                bottom = MaterialTheme.spacing.medium + extraBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
        ) {
            item(key = "section-nav", contentType = "section-nav") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                ) {
                    AssistChip(
                        onClick = { scope.launch { listState.animateScrollToItem(serverIndex) } },
                        label = { Text(stringResource(R.string.profile_config_section_server)) },
                    )
                    AssistChip(
                        onClick = { scope.launch { listState.animateScrollToItem(tlsIndex) } },
                        label = { Text(stringResource(R.string.profile_config_section_tls)) },
                    )
                    AssistChip(
                        onClick = {
                            advancedExpanded = true
                            scope.launch { listState.animateScrollToItem(advancedIndex) }
                        },
                        label = { Text(stringResource(R.string.routing_tab_advanced)) },
                    )
                }
            }
            if (showChangedSummary) {
                item(key = "changed-summary", contentType = "changed-summary") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = MaterialTheme.spacing.medium,
                                    end = MaterialTheme.spacing.xSmall,
                                    top = MaterialTheme.spacing.xSmall,
                                    bottom = MaterialTheme.spacing.xSmall,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.profile_config_changed_sections,
                                    effectiveChangedCount,
                                    effectiveChangedCount,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onResetChanges) {
                                Text(stringResource(R.string.profile_config_action_reset_changes))
                            }
                        }
                    }
                }
            }
        item(key = "profile", contentType = "profile") { ProfileSection(name, editMode, onNameChanged) }
        item(key = "server", contentType = "server") { ServerSection(draft.server, editMode, onServerChanged) }
        if (hasRealm) {
            item(key = "realm", contentType = "realm") {
                RealmSection(draft.realm, editMode, onRealmChanged, onNumericValidityChanged)
            }
        }
        item(key = "tls", contentType = "tls") { TlsSection(draft.tls, editMode, onTlsChanged) }
        val showAdvanced = advancedExpanded || hasAdvancedNumericErrors
        item(key = "advanced-toggle", contentType = "advanced-toggle") {
            TextButton(
                onClick = { advancedExpanded = !advancedExpanded },
                enabled = !hasAdvancedNumericErrors,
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
            modifier = Modifier.weight(1f),
        )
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
