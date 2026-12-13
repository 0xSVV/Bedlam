package ru.shapovalov.bedlam.feature.logs.ui

import android.content.ClipData
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.suspendRunCatching
import ru.shapovalov.bedlam.feature.logs.data.FrozenLogExportSnapshot
import ru.shapovalov.bedlam.feature.logs.data.LogExportScope
import ru.shapovalov.bedlam.feature.logs.presentation.LogsComponent
import ru.shapovalov.bedlam.feature.logs.presentation.filterBy
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.HysteriaClient.LogEntry
import ru.shapovalov.hysteria.api.HysteriaClient.LogLevel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private sealed interface ShareSheetState {
    data object Closed : ShareSheetState
    data object Loading : ShareSheetState
    data class Error(val message: String?) : ShareSheetState
    data class Ready(
        val snapshot: FrozenLogExportSnapshot,
        val isRefreshing: Boolean = false,
    ) : ShareSheetState
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogsContent(component: LogsComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchVisible by rememberSaveable { mutableStateOf(state.query.isNotEmpty()) }
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var inspectedEntry by remember { mutableStateOf<LogEntry?>(null) }
    var shareSheetState by remember { mutableStateOf<ShareSheetState>(ShareSheetState.Closed) }
    var shareCaptureJob by remember { mutableStateOf<Job?>(null) }
    var shareRequestGeneration by remember { mutableLongStateOf(0L) }
    val searchFocusRequester = remember { FocusRequester() }

    val activeBaseEntries = state.pausedSnapshot ?: state.liveEntries
    val availableSources = remember(activeBaseEntries) {
        activeBaseEntries.asSequence()
            .map { it.source.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .toList()
    }
    val levelCounts = remember(activeBaseEntries, state.query, state.selectedSource) {
        val base = activeBaseEntries.filterBy(LogLevel.DEBUG, state.query, state.selectedSource)
        LogLevel.entries.associateWith { level ->
            if (level == LogLevel.DEBUG) base.size else base.count { it.level >= level }
        }
    }

    LaunchedEffect(searchVisible) {
        if (searchVisible) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
                // Search field not yet attached.
            }
        }
    }

    BackHandler(enabled = searchVisible && !fabExpanded) {
        searchVisible = false
        if (state.query.isNotEmpty()) component.onChangeQuery("")
    }

    fun dismissShareSheet() {
        shareRequestGeneration++
        shareCaptureJob?.cancel()
        shareCaptureJob = null
        shareSheetState = ShareSheetState.Closed
    }

    fun captureShareSnapshot() {
        val generation = ++shareRequestGeneration
        shareCaptureJob?.cancel()
        val existingReady = shareSheetState as? ShareSheetState.Ready
        shareSheetState = if (existingReady != null) {
            existingReady.copy(isRefreshing = true)
        } else {
            ShareSheetState.Loading
        }
        shareCaptureJob = scope.launch {
            val result = suspendRunCatching {
                component.captureExportSnapshot(
                    device = context.exportDevice(),
                    exportedAt = ZonedDateTime.now(),
                )
            }
            if (generation != shareRequestGeneration) return@launch
            shareSheetState = result.fold(
                onSuccess = { ShareSheetState.Ready(it, isRefreshing = false) },
                onFailure = { ShareSheetState.Error(it.message) },
            )
        }
    }

    fun copyEntry(entry: LogEntry) {
        val formatted = formatSingleEntryForCopy(entry)
        scope.launch {
            clipboard.setClipEntry(
                ClipEntry(
                    ClipData.newPlainText(
                        resources.getString(R.string.logs_entry_detail_title),
                        formatted,
                    )
                )
            )
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.logs_entry_copied),
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    val bottomBarInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = spacing.large,
                        end = spacing.small,
                        top = spacing.small,
                        bottom = spacing.xSmall,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                LevelFilterRow(
                    selected = state.minLevel,
                    onSelect = component::onChangeMinLevel,
                    counts = levelCounts,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        if (searchVisible) {
                            searchVisible = false
                            if (state.query.isNotEmpty()) component.onChangeQuery("")
                        } else {
                            searchVisible = true
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(if (searchVisible) R.drawable.ic_close else R.drawable.ic_search),
                        contentDescription = stringResource(
                            if (searchVisible) R.string.logs_search_close_cd else R.string.logs_search_open_cd
                        ),
                    )
                }
            }

            AnimatedVisibility(visible = searchVisible) {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = state.query,
                    onValueChange = component::onChangeQuery,
                    placeholder = { Text(stringResource(R.string.logs_search_hint)) },
                    leadingIcon = {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { component.onChangeQuery("") }) {
                                Icon(
                                    painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.logs_search_clear_cd),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester)
                        .padding(horizontal = spacing.large, vertical = spacing.xSmall),
                )
            }

            if (availableSources.size >= 2 || state.selectedSource != null) {
                SourceFilterRow(
                    sources = availableSources,
                    selected = state.selectedSource,
                    onSelect = component::onSelectSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.large, vertical = spacing.xSmall),
                )
            }

            if (state.isPaused) {
                PausedBanner(
                    entryCount = state.visibleEntries.size,
                    newArrivalCount = state.pausedNewCount,
                    onResume = component::onTogglePause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.large, vertical = spacing.xSmall),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val emptyReason = state.emptyReason()
                if (emptyReason != null) {
                    val emptyText = when (emptyReason) {
                        LogsEmptyReason.Filtered -> if (state.query.isNotBlank() || state.selectedSource != null) {
                            stringResource(R.string.logs_empty_filtered_query)
                        } else {
                            stringResource(
                                R.string.logs_empty_filtered,
                                state.minLevel.filterChipLabel(),
                            )
                        }
                        LogsEmptyReason.Paused -> stringResource(R.string.logs_empty_paused)
                        LogsEmptyReason.Idle -> stringResource(R.string.logs_empty_idle)
                    }
                    EmptyState(
                        text = emptyText,
                        actionLabel = if (emptyReason == LogsEmptyReason.Filtered) {
                            stringResource(R.string.logs_action_reset_filters)
                        } else {
                            null
                        },
                        onAction = if (emptyReason == LogsEmptyReason.Filtered) {
                            {
                                searchVisible = false
                                component.onResetFilters()
                            }
                        } else {
                            null
                        },
                    )
                } else {
                    LogList(
                        entries = state.visibleEntries,
                        droppedCount = state.droppedCount,
                        isPaused = state.isPaused,
                        bottomBarInsets = bottomBarInsets,
                        onEntryClick = { inspectedEntry = it },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = fabExpanded,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = FabScrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { fabExpanded = false },
                    ),
            )
        }

        LogsActionsMenu(
            expanded = fabExpanded,
            onExpandedChange = { fabExpanded = it },
            isPaused = state.isPaused,
            hasEntries = state.hasAnyEntries,
            onTogglePause = component::onTogglePause,
            onClear = { showClearConfirm = true },
            onShare = ::captureShareSnapshot,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(bottomBarInsets),
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(bottomBarInsets)
                .padding(bottom = LogsSnackbarFabClearance),
        ) { data ->
            Snackbar(snackbarData = data)
        }

        if (showClearConfirm) {
            val totalCount = activeBaseEntries.size.coerceAtLeast(state.liveEntries.size)
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                title = { Text(stringResource(R.string.logs_clear_confirm_title)) },
                text = {
                    Text(
                        pluralStringResource(
                            R.plurals.logs_clear_confirm_body,
                            totalCount,
                            totalCount,
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearConfirm = false
                            component.onClear()
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.logs_action_clear_confirm),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearConfirm = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }

        val detailEntry = inspectedEntry
        if (detailEntry != null) {
            LogEntryDetailSheet(
                entry = detailEntry,
                onCopy = {
                    copyEntry(detailEntry)
                    inspectedEntry = null
                },
                onDismiss = { inspectedEntry = null },
            )
        }

        when (val sheet = shareSheetState) {
            ShareSheetState.Closed -> Unit
            ShareSheetState.Loading -> ShareLogPreparingDialog(onDismiss = ::dismissShareSheet)
            is ShareSheetState.Error -> ShareLogErrorDialog(
                message = sheet.message,
                onRetry = ::captureShareSnapshot,
                onDismiss = ::dismissShareSheet,
            )
            is ShareSheetState.Ready -> ShareLogDialog(
                snapshot = sheet.snapshot,
                isRefreshing = sheet.isRefreshing,
                onRefreshSnapshot = ::captureShareSnapshot,
                onShare = { exportText ->
                    dismissShareSheet()
                    scope.launch {
                        val ok = context.shareLogText { exportText }
                        if (!ok) {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(
                                message = resources.getString(R.string.logs_share_failed),
                                duration = SnackbarDuration.Short,
                            )
                        }
                    }
                },
                onDismiss = ::dismissShareSheet,
            )
        }
    }
}

@Composable
private fun SourceFilterRow(
    sources: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xSmall),
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(R.string.logs_source_all)) },
        )
        sources.forEach { source ->
            FilterChip(
                selected = selected.equals(source, ignoreCase = true),
                onClick = { onSelect(if (selected.equals(source, ignoreCase = true)) null else source) },
                label = {
                    Text(
                        text = source,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                },
            )
        }
    }
}

@Composable
private fun PausedBanner(
    entryCount: Int,
    newArrivalCount: Int,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val baseLabel = pluralStringResource(
        R.plurals.logs_paused_banner,
        entryCount,
        entryCount,
    )
    val bannerText = if (newArrivalCount > 0) {
        stringResource(R.string.logs_paused_banner_with_new, baseLabel, newArrivalCount)
    } else {
        baseLabel
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = colorScheme.secondaryContainer,
        contentColor = colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.medium, end = spacing.xSmall, top = spacing.xSmall, bottom = spacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = bannerText,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onResume) {
                Text(stringResource(R.string.logs_action_resume_short))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun LogEntryDetailSheet(
    entry: LogEntry,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val fullTimestamp = remember(entry.timestampMillis) {
        DETAIL_TIMESTAMP_FORMATTER.format(
            Instant.ofEpochMilli(entry.timestampMillis).atZone(ZoneId.systemDefault())
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.large)
                .padding(bottom = spacing.large)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            val detailMetaStyle = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                LevelChip(level = entry.level, style = detailMetaStyle)
                if (entry.source.isNotBlank()) {
                    Text(
                        text = entry.source,
                        style = detailMetaStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = fullTimestamp,
                    style = detailMetaStyle.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(spacing.medium),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                Spacer(Modifier.width(spacing.small))
                Button(onClick = onCopy) {
                    Icon(
                        painterResource(R.drawable.ic_content_copy),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(spacing.xSmall))
                    Text(stringResource(R.string.logs_action_copy_entry))
                }
            }
        }
    }
}

@Composable
private fun ShareLogPreparingDialog(onDismiss: () -> Unit) {
    val spacing = MaterialTheme.spacing
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.logs_action_share_cd)) },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.medium),
            ) {
                CircularProgressIndicator(strokeWidth = 3.dp)
                Text(
                    text = stringResource(R.string.logs_share_preparing),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ShareLogErrorDialog(
    message: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.logs_action_share_cd)) },
        text = {
            Text(
                text = message?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.logs_share_prepare_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        },
        confirmButton = {
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.session_action_retry))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShareLogDialog(
    snapshot: FrozenLogExportSnapshot,
    onRefreshSnapshot: () -> Unit,
    onShare: (exportText: String) -> Unit,
    onDismiss: () -> Unit,
    isRefreshing: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val defaultScope = if (snapshot.visibleEntries.isEmpty() && snapshot.fullEntries.isNotEmpty()) {
        LogExportScope.Full
    } else {
        LogExportScope.Visible
    }
    var selectedScope by rememberSaveable { mutableStateOf(defaultScope) }
    var hideAddresses by rememberSaveable { mutableStateOf(true) }

    val activeEntries = snapshot.entriesFor(selectedScope)
    val previewText = snapshot.textFor(selectedScope, hideAddresses)
    val previewLines = remember(previewText) { previewText.lines() }
    val previewListState = rememberLazyListState()
    val timeRange = remember(activeEntries) { formatEntryTimeRange(activeEntries) }

    LaunchedEffect(selectedScope, hideAddresses, snapshot) {
        previewListState.scrollToItem(0)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.large)
                .padding(bottom = spacing.large)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                Text(
                    text = stringResource(R.string.logs_action_share_cd),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onRefreshSnapshot,
                    enabled = !isRefreshing,
                ) {
                    Text(
                        stringResource(
                            if (isRefreshing) R.string.logs_share_preparing else R.string.logs_share_refresh_snapshot
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val visibleLabel = stringResource(
                    R.string.logs_share_scope_visible,
                    snapshot.visibleEntries.size,
                )
                val fullLabel = stringResource(
                    R.string.logs_share_scope_full,
                    snapshot.fullEntries.size,
                )
                ToggleButton(
                    checked = selectedScope == LogExportScope.Visible,
                    onCheckedChange = { if (it) selectedScope = LogExportScope.Visible },
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.RadioButton },
                ) {
                    Text(visibleLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ToggleButton(
                    checked = selectedScope == LogExportScope.Full,
                    onCheckedChange = { if (it) selectedScope = LogExportScope.Full },
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.RadioButton },
                ) {
                    Text(fullLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (timeRange != null) {
                Text(
                    text = stringResource(R.string.logs_share_time_range, timeRange),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .toggleable(
                        value = hideAddresses,
                        role = Role.Switch,
                        onValueChange = { hideAddresses = it },
                    )
                    .padding(vertical = spacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.logs_share_hide_addresses),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = hideAddresses,
                    onCheckedChange = null,
                )
            }

            Text(
                text = stringResource(R.string.logs_share_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.logs_share_preview_lines,
                        previewLines.size,
                        previewLines.size,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val atBottom by remember(previewLines) {
                    derivedStateOf {
                        val lastVisible = previewListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        lastVisible >= previewLines.lastIndex
                    }
                }
                if (previewLines.size > 1) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                previewListState.scrollToItem(
                                    if (atBottom) 0 else previewLines.lastIndex
                                )
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                if (atBottom) R.string.logs_share_jump_top else R.string.logs_share_jump_end
                            )
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SharePreviewMinHeight, max = SharePreviewMaxHeight),
            ) {
                LazyColumn(
                    state = previewListState,
                    contentPadding = PaddingValues(spacing.small),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(
                        items = previewLines,
                        key = { index, _ -> index },
                    ) { _, line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xSmall),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                Spacer(Modifier.width(spacing.small))
                Button(
                    onClick = { onShare(previewText) },
                    enabled = !isRefreshing && activeEntries.isNotEmpty(),
                ) {
                    Text(
                        pluralStringResource(
                            R.plurals.logs_share_confirm_count,
                            activeEntries.size,
                            activeEntries.size,
                        )
                    )
                }
            }
        }
    }
}

private fun formatEntryTimeRange(entries: List<LogEntry>): String? {
    val first = entries.firstOrNull() ?: return null
    val last = entries.lastOrNull() ?: return null
    val zone = ZoneId.systemDefault()
    val start = RANGE_FORMATTER.format(Instant.ofEpochMilli(first.timestampMillis).atZone(zone))
    val end = RANGE_FORMATTER.format(Instant.ofEpochMilli(last.timestampMillis).atZone(zone))
    return if (start == end) start else "$start – $end"
}

private fun formatSingleEntryForCopy(entry: LogEntry): String {
    val ts = DETAIL_TIMESTAMP_FORMATTER.format(
        Instant.ofEpochMilli(entry.timestampMillis).atZone(ZoneId.systemDefault())
    )
    return buildString {
        append(ts)
        append(' ')
        append(entry.level.name)
        if (entry.source.isNotBlank()) {
            append(' ')
            append(entry.source)
        }
        append(' ')
        append(entry.message)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LogsActionsMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    isPaused: Boolean,
    hasEntries: Boolean,
    onTogglePause: () -> Unit,
    onClear: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pauseLabel = stringResource(
        if (isPaused) R.string.logs_action_resume_cd else R.string.logs_action_pause_cd
    )
    val openLabel = stringResource(R.string.logs_action_menu_open_cd)
    val closeLabel = stringResource(R.string.logs_action_menu_close_cd)

    BackHandler(expanded) { onExpandedChange(false) }

    FloatingActionButtonMenu(
        modifier = modifier,
        expanded = expanded,
        button = {
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = onExpandedChange,
                modifier = Modifier.semantics {
                    traversalIndex = -1f
                },
            ) {
                val icon by remember {
                    derivedStateOf {
                        if (checkedProgress > 0.5f) R.drawable.ic_close else R.drawable.ic_more_vert
                    }
                }
                Icon(
                    painter = painterResource(icon),
                    contentDescription = if (expanded) closeLabel else openLabel,
                    modifier = Modifier.animateIcon({ checkedProgress }),
                )
            }
        },
    ) {
        FloatingActionButtonMenuItem(
            onClick = {
                onExpandedChange(false)
                onTogglePause()
            },
            icon = {
                Icon(
                    painterResource(if (isPaused) R.drawable.ic_play_arrow else R.drawable.ic_pause),
                    contentDescription = null,
                )
            },
            text = { Text(pauseLabel) },
        )
        if (hasEntries) {
            FloatingActionButtonMenuItem(
                onClick = {
                    onExpandedChange(false)
                    onShare()
                },
                icon = { Icon(painterResource(R.drawable.ic_share), contentDescription = null) },
                text = { Text(stringResource(R.string.logs_action_share_cd)) },
            )
            FloatingActionButtonMenuItem(
                onClick = {
                    onExpandedChange(false)
                    onClear()
                },
                icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                text = { Text(stringResource(R.string.logs_action_clear_cd)) },
            )
        }
    }
}

@Composable
internal fun LevelFilterRow(
    selected: LogLevel,
    onSelect: (LogLevel) -> Unit,
    modifier: Modifier = Modifier,
    counts: Map<LogLevel, Int> = emptyMap(),
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xSmall),
    ) {
        LogLevel.entries.forEach { level ->
            val accessibleName = level.filterAccessibleLabel()
            val count = counts[level]
            val baseLabel = level.filterChipLabel()
            val showCount = count != null && count > 0 && (level == LogLevel.WARN || level == LogLevel.ERROR)
            val chipText = if (showCount) {
                stringResource(R.string.logs_filter_chip_count, baseLabel, count)
            } else {
                baseLabel
            }
            val accessibleDescription = if (showCount) "$accessibleName, $count" else accessibleName
            val (selectedContainer, selectedLabel) = when (level) {
                LogLevel.DEBUG -> colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
                LogLevel.INFO -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
                LogLevel.WARN -> colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
                LogLevel.ERROR -> colorScheme.errorContainer to colorScheme.onErrorContainer
            }
            FilterChip(
                selected = selected == level,
                onClick = { onSelect(level) },
                modifier = Modifier.semantics {
                    role = Role.RadioButton
                    contentDescription = accessibleDescription
                },
                label = {
                    Text(
                        text = chipText,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = selectedContainer,
                    selectedLabelColor = selectedLabel,
                ),
            )
        }
    }
}

@Composable
internal fun EmptyState(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.large),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

internal sealed interface LogListItem {
    data class DayHeader(val date: LocalDate, val keySeq: Long) : LogListItem
    data class Entry(val entry: LogEntry) : LogListItem
}

internal fun buildLogListItems(
    entries: List<LogEntry>,
    zone: ZoneId = ZoneId.systemDefault(),
): Pair<List<LogListItem>, Int> {
    if (entries.isEmpty()) return emptyList<LogListItem>() to 0
    val firstDay = Instant.ofEpochMilli(entries.first().timestampMillis).atZone(zone).toLocalDate()
    val lastDay = Instant.ofEpochMilli(entries.last().timestampMillis).atZone(zone).toLocalDate()
    val spansMultipleDays = firstDay != lastDay ||
        entries.any { Instant.ofEpochMilli(it.timestampMillis).atZone(zone).toLocalDate() != firstDay }
    if (!spansMultipleDays) {
        return entries.map { LogListItem.Entry(it) } to 0
    }
    val items = ArrayList<LogListItem>(entries.size + 2)
    var currentDay: LocalDate? = null
    var headerCount = 0
    entries.forEach { entry ->
        val day = Instant.ofEpochMilli(entry.timestampMillis).atZone(zone).toLocalDate()
        if (day != currentDay) {
            items += LogListItem.DayHeader(day, keySeq = entry.seq)
            currentDay = day
            headerCount++
        }
        items += LogListItem.Entry(entry)
    }
    return items to headerCount
}

@Composable
internal fun LogList(
    entries: List<LogEntry>,
    droppedCount: Long,
    isPaused: Boolean = false,
    bottomBarInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
    onEntryClick: (LogEntry) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var followTail by rememberSaveable { mutableStateOf(true) }
    var lastSeenTailSeq by rememberSaveable { mutableLongStateOf(0L) }
    val (listItems, dayHeaderCount) = remember(entries) { buildLogListItems(entries) }
    val tailIndex = logTailIndex(entries.size, droppedCount, extraItems = dayHeaderCount)
    val tailSeq = entries.lastOrNull()?.seq ?: 0L
    val currentTailIndex by rememberUpdatedState(tailIndex)
    val currentTailSeq by rememberUpdatedState(tailSeq)
    val tailSlopPx by rememberUpdatedState(
        with(LocalDensity.current) { FollowTailSlop.roundToPx() },
    )

    LaunchedEffect(listState) {
        coroutineScope {
            launch {
                listState.interactionSource.interactions
                    .filterIsInstance<DragInteraction.Start>()
                    .collect {
                        if (followTail) {
                            lastSeenTailSeq = currentTailSeq
                        }
                        followTail = false
                    }
            }
            launch {
                snapshotFlow { listState.isScrollInProgress }
                    .filter { inProgress -> !inProgress }
                    .collect {
                        if (!followTail) {
                            val atTail = !listState.canScrollForward ||
                                listState.layoutInfo.isAtTail(currentTailIndex, tailSlopPx)
                            if (atTail) {
                                followTail = true
                                lastSeenTailSeq = currentTailSeq
                            }
                        }
                    }
            }
        }
    }
    LaunchedEffect(tailSeq, tailIndex, followTail) {
        if (!followTail || tailIndex < 0) return@LaunchedEffect
        lastSeenTailSeq = tailSeq
        if (listState.layoutInfo.shouldSnapTo(tailIndex)) {
            listState.scrollToItem(tailIndex)
        } else {
            listState.animateScrollToItem(tailIndex)
        }
    }

    val newMatchingCount = if (!isPaused && !followTail && lastSeenTailSeq > 0L) {
        entries.count { it.seq > lastSeenTailSeq }
    } else {
        0
    }
    val showJumpPill by remember {
        derivedStateOf { !followTail && listState.canScrollForward }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = MaterialTheme.spacing.large,
                top = MaterialTheme.spacing.small,
                end = MaterialTheme.spacing.large,
                bottom = LogListBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(LogRowSpacing),
        ) {
            if (droppedCount > 0L) {
                item(key = DroppedNoticeKey, contentType = "dropped-notice") { DroppedNotice(droppedCount) }
            }
            items(
                items = listItems,
                key = { item ->
                    when (item) {
                        is LogListItem.DayHeader -> "day-${item.date}-${item.keySeq}"
                        is LogListItem.Entry -> item.entry.seq
                    }
                },
                contentType = { item ->
                    when (item) {
                        is LogListItem.DayHeader -> "day-header"
                        is LogListItem.Entry -> "log"
                    }
                },
            ) { item ->
                when (item) {
                    is LogListItem.DayHeader -> DayDivider(item.date)
                    is LogListItem.Entry -> LogRow(
                        entry = item.entry,
                        onClick = { onEntryClick(item.entry) },
                    )
                }
            }
            item(key = "logs-bottom-inset", contentType = "bottom-inset") {
                Spacer(Modifier.windowInsetsPadding(bottomBarInsets))
            }
        }

        AnimatedVisibility(
            visible = showJumpPill,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(bottomBarInsets)
                .padding(
                    start = MaterialTheme.spacing.large,
                    end = LogsJumpPillFabClearance,
                    bottom = MaterialTheme.spacing.large,
                ),
        ) {
            val containerColor = if (newMatchingCount > 0) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
            val contentColor = if (newMatchingCount > 0) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
            Surface(
                onClick = {
                    followTail = true
                    lastSeenTailSeq = tailSeq
                    if (tailIndex >= 0) {
                        scope.launch { listState.animateScrollToItem(tailIndex) }
                    }
                },
                shape = RoundedCornerShape(999.dp),
                color = containerColor,
                contentColor = contentColor,
                shadowElevation = 3.dp,
            ) {
                Text(
                    text = if (newMatchingCount > 0) {
                        stringResource(R.string.logs_new_entries_pill, newMatchingCount)
                    } else {
                        stringResource(R.string.logs_jump_latest_pill)
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun DayDivider(date: LocalDate) {
    val label = remember(date) { DAY_HEADER_FORMATTER.format(date) }
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

private val FollowTailSlop = 8.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogRow(
    entry: LogEntry,
    onClick: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val accent = entry.level.accentColor()
    val rowBackground = when (entry.level) {
        LogLevel.ERROR -> colorScheme.errorContainer.copy(alpha = LogErrorRowTintAlpha)
        LogLevel.WARN -> colorScheme.tertiaryContainer.copy(alpha = LogWarnRowTintAlpha)
        LogLevel.INFO, LogLevel.DEBUG -> Color.Transparent
    }
    val timestamp = remember(entry.timestampMillis) {
        TIMESTAMP_FORMATTER.format(
            Instant.ofEpochMilli(entry.timestampMillis).atZone(ZoneId.systemDefault()),
        )
    }
    val monoSmall = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LogRowCornerRadius))
            .background(rowBackground)
            .clickable(role = Role.Button, onClick = onClick)
            .drawBehind {
                val barWidth = LogAccentBarWidth.toPx()
                val verticalInset = LogAccentBarVerticalInset.toPx()
                val barHeight = (size.height - verticalInset * 2f).coerceAtLeast(0f)
                val corner = LogAccentBarCorner.toPx()
                val barLeft = if (layoutDirection == LayoutDirection.Rtl) size.width - barWidth else 0f
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(barLeft, verticalInset),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(corner, corner),
                )
            }
            .padding(
                start = LogAccentBarWidth + spacing.small,
                end = spacing.small,
                top = LogRowVerticalPadding,
                bottom = LogRowVerticalPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = timestamp,
                style = monoSmall.copy(fontFeatureSettings = "tnum"),
                color = colorScheme.onSurfaceVariant,
            )
            LevelChip(level = entry.level, style = monoSmall)
            if (entry.source.isNotBlank()) {
                Text(
                    text = entry.source,
                    style = monoSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = entry.message,
            style = monoSmall,
            color = colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LevelChip(
    level: LogLevel,
    style: TextStyle = MaterialTheme.typography.labelSmall,
) {
    val color = level.accentColor()
    Text(
        text = level.label(),
        style = style.copy(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        ),
        color = color,
    )
}

@Composable
private fun LogLevel.accentColor(): Color = when (this) {
    LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
    LogLevel.INFO -> MaterialTheme.colorScheme.primary
    LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
    LogLevel.ERROR -> MaterialTheme.colorScheme.error
}

@Composable
private fun LogLevel.label(): String = stringResource(
    when (this) {
        LogLevel.DEBUG -> R.string.logs_level_debug
        LogLevel.INFO -> R.string.logs_level_info
        LogLevel.WARN -> R.string.logs_level_warn
        LogLevel.ERROR -> R.string.logs_level_error
    }
)

@Composable
private fun LogLevel.filterChipLabel(): String = stringResource(
    when (this) {
        LogLevel.DEBUG -> R.string.logs_filter_all
        LogLevel.INFO -> R.string.logs_filter_info_plus
        LogLevel.WARN -> R.string.logs_filter_warn_plus
        LogLevel.ERROR -> R.string.logs_filter_error
    }
)

@Composable
private fun LogLevel.filterAccessibleLabel(): String = stringResource(
    when (this) {
        LogLevel.DEBUG -> R.string.logs_filter_all_cd
        LogLevel.INFO -> R.string.logs_filter_info_plus_cd
        LogLevel.WARN -> R.string.logs_filter_warn_plus_cd
        LogLevel.ERROR -> R.string.logs_filter_error_cd
    }
)

private val TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)
private val DETAIL_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
private val DAY_HEADER_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
private val RANGE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

private val SharePreviewMinHeight = 110.dp
private val SharePreviewMaxHeight = 220.dp
private val LogListBottomPadding = 88.dp
private val LogsSnackbarFabClearance = 80.dp
private val LogsJumpPillFabClearance = 88.dp
private val LogRowSpacing = 4.dp
private val LogRowVerticalPadding = 4.dp
private val LogRowCornerRadius = 8.dp
private val LogAccentBarWidth = 3.dp
private val LogAccentBarVerticalInset = 4.dp
private val LogAccentBarCorner = 2.dp
private const val LogErrorRowTintAlpha = 0.28f
private const val LogWarnRowTintAlpha = 0.22f
private const val FabScrimAlpha = 0.24f

private const val DroppedNoticeKey = "dropped-notice"

@Composable
private fun DroppedNotice(droppedCount: Long) {
    Text(
        text = if (droppedCount == 1L) {
            stringResource(R.string.logs_dropped_notice_one)
        } else {
            stringResource(R.string.logs_dropped_notice, droppedCount)
        },
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    )
}
