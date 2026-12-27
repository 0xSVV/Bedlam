package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.profile.domain.model.BatchImportEntry
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFailure
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportFormat
import ru.shapovalov.bedlam.core.profile.domain.model.ProfileImportPreview
import ru.shapovalov.bedlam.core.profile.domain.model.detectProfileImportFormat
import ru.shapovalov.bedlam.core.profile.domain.model.extractProfileImportName
import ru.shapovalov.bedlam.core.profile.domain.model.previewProfileImport
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardStore
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.config.HysteriaConfig

private val ImportProgressSize = 18.dp
private val ImportButtonMinHeight = 48.dp
private const val MaxPreviewEntries = 8

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportProfileSheet(
    seed: DashboardStore.ImportSheetSeed,
    isImporting: Boolean,
    error: String?,
    failures: List<ProfileImportFailure>,
    closing: Boolean,
    onDismiss: () -> Unit,
    validateConfig: (HysteriaConfig) -> Result<Unit>,
    existingProfiles: List<Profile> = emptyList(),
    importedCount: Int = 0,
    attemptedTotal: Int = 0,
    onImport: (ProfileImportFormat, String, String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current

    var format by rememberSaveable(seed) { mutableStateOf(seed.format) }
    var linkText by rememberSaveable(seed) {
        mutableStateOf(if (seed.format == ProfileImportFormat.Link) seed.text else "")
    }
    var jsonText by rememberSaveable(seed) {
        mutableStateOf(if (seed.format == ProfileImportFormat.Json) seed.text else "")
    }
    val text = if (format == ProfileImportFormat.Link) linkText else jsonText
    var name by rememberSaveable(seed) {
        mutableStateOf(extractProfileImportName(seed.text, seed.format).orEmpty())
    }
    var nameEdited by rememberSaveable(seed) { mutableStateOf(false) }
    var attemptedText by rememberSaveable(seed) { mutableStateOf<String?>(null) }
    var attemptedFormat by rememberSaveable(seed) { mutableStateOf<ProfileImportFormat?>(null) }
    // Keep following the text — including a system paste, which never reaches
    // the Paste button — until the user picks a format themselves.
    var formatPinned by rememberSaveable(seed) { mutableStateOf(value = false) }
    fun syncAutofilledName(targetFormat: ProfileImportFormat, targetText: String) {
        if (!nameEdited) {
            name = extractProfileImportName(targetText, targetFormat).orEmpty()
        }
    }
    fun updateText(value: String) {
        val target = if (formatPinned) format else detectProfileImportFormat(value)
        if (target == ProfileImportFormat.Link) linkText = value else jsonText = value
        format = target
        syncAutofilledName(target, value)
    }
    fun clearText() {
        if (format == ProfileImportFormat.Link) linkText = "" else jsonText = ""
        syncAutofilledName(format, "")
    }
    // Reset immediately when the source changes, before a new validation job starts.
    // The disabled pending state must never show readiness from the previous draft.
    val initialPreview = remember(text, format) { previewProfileImport(text, format) }
    var reviewed by remember(text, format, existingProfiles, validateConfig) {
        mutableStateOf(initialPreview)
    }
    if (initialPreview is ProfileImportPreview.Batch) {
        LaunchedEffect(text, existingProfiles, validateConfig) {
            reviewed = withContext(Dispatchers.Default) {
                previewProfileImport(text, ProfileImportFormat.Link, existingProfiles) { config ->
                    coroutineContext.ensureActive()
                    validateConfig(config)
                }
            }
        }
    }
    val preview = reviewed
    val batchPreview = preview as? ProfileImportPreview.Batch
    val isBatch = batchPreview != null
    val validBatchCount = batchPreview?.validEntries?.size ?: 0
    val canSubmit = text.isNotBlank() &&
        !isImporting &&
        !closing &&
        (!isBatch || validBatchCount > 0)
    fun submit() {
        attemptedText = text
        attemptedFormat = format
        onImport(format, text, if (isBatch) "" else name)
    }
    val retainedPartialImport = importedCount > 0 &&
        failures.isNotEmpty() &&
        format == seed.format &&
        text == seed.text
    val singleDuplicate = failures.singleOrNull() as? ProfileImportFailure.Duplicate
    val failuresText = when {
        failures.isEmpty() -> null
        retainedPartialImport ->
            stringResource(R.string.import_links_partial_retained, importedCount, attemptedTotal) +
                "\n" + importFailuresText(failures)

        singleDuplicate != null ->
            stringResource(R.string.dashboard_error_duplicate_profile, singleDuplicate.existingName)
        else -> stringResource(R.string.import_links_none) + "\n" + importFailuresText(failures)
    }
    val shownError = (failuresText ?: error?.ifEmpty { stringResource(R.string.import_error_failed) })
        ?.takeIf { retainedPartialImport || ((attemptedFormat == format) && (attemptedText == text)) }
    val previewSupportingText = when {
        shownError != null -> null
        preview is ProfileImportPreview.Single -> preview.serverAddress
        batchPreview != null ->
            pluralStringResource(R.plurals.import_links_detected, batchPreview.count, batchPreview.count)

        else -> null
    }
    val formats = remember { ProfileImportFormat.entries.toList() }
    val blockSheetDismissScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = Offset(x = 0f, y = available.y)

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                Velocity(x = 0f, y = available.y)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = !closing,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .animateContentSize()
                .padding(horizontal = MaterialTheme.spacing.large)
                .padding(bottom = MaterialTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
        ) {
            Text(
                text = stringResource(R.string.import_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                formats.forEachIndexed { index, entry ->
                    ToggleButton(
                        checked = format == entry,
                        onCheckedChange = {
                            if (it) {
                                format = entry
                                formatPinned = true
                                val nextText = if (entry == ProfileImportFormat.Link) linkText else jsonText
                                syncAutofilledName(entry, nextText)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .semantics { role = Role.RadioButton },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            formats.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                    ) {
                        Text(
                            text = entry.label(),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
            var sourceExpandedForSingle by rememberSaveable(seed) { mutableStateOf(true) }
            val singleValidPreview = preview as? ProfileImportPreview.Single
            val collapseSingleLink = format == ProfileImportFormat.Link &&
                singleValidPreview != null &&
                !sourceExpandedForSingle &&
                shownError == null

            if (collapseSingleLink) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name.ifBlank { singleValidPreview.name ?: singleValidPreview.serverAddress },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = singleValidPreview.serverAddress,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { sourceExpandedForSingle = true }) {
                            Text(stringResource(R.string.import_action_edit_source))
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = text,
                    onValueChange = { updated ->
                        sourceExpandedForSingle = true
                        updateText(updated)
                    },
                    label = { Text(format.fieldLabel()) },
                    placeholder = { Text(format.placeholder()) },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                    minLines = if (format == ProfileImportFormat.Json) 4 else 1,
                    maxLines = if (format == ProfileImportFormat.Json) 8 else 4,
                    isError = shownError != null && !retainedPartialImport,
                    supportingText = when {
                        shownError != null -> { { Text(shownError) } }
                        previewSupportingText != null -> {
                            {
                                Text(
                                    text = previewSupportingText,
                                    style = if (preview is ProfileImportPreview.Single) {
                                        MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                    } else {
                                        MaterialTheme.typography.bodySmall
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        else -> null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (format == ProfileImportFormat.Link) {
                            KeyboardType.Uri
                        } else {
                            KeyboardType.Text
                        },
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        if (text.isNotEmpty()) {
                            IconButton(onClick = ::clearText) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.import_action_clear),
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val pasted = clipboard.getClipEntry()
                                            ?.clipData
                                            ?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)
                                            ?.coerceToText(context)
                                            ?.toString()
                                            ?.trim()
                                            .orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            val target = if (formatPinned) format else detectProfileImportFormat(pasted)
                                            updateText(pasted)
                                            val pastedPreview = previewProfileImport(pasted, target)
                                            sourceExpandedForSingle = !(target == ProfileImportFormat.Link &&
                                                pastedPreview is ProfileImportPreview.Single)
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_content_paste),
                                    contentDescription = stringResource(R.string.import_action_paste),
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .nestedScroll(blockSheetDismissScroll),
                )
            }
            if (batchPreview != null && batchPreview.entries.isNotEmpty()) {
                BatchReviewCard(
                    batch = batchPreview,
                    onExcludeEntry = { position ->
                        val updated = excludeBatchImportEntry(batchPreview.entries, position)
                        updateText(updated)
                    },
                )
            }
            AnimatedVisibility(visible = !isBatch) {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameEdited = it.isNotEmpty()
                    },
                    label = { Text(stringResource(R.string.import_field_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canSubmit) submit()
                        },
                    ),
                    trailingIcon = if (name.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = {
                                    name = ""
                                    nameEdited = false
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.import_action_clear_name),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(
                onClick = ::submit,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ImportButtonMinHeight),
            ) {
                if (isImporting) {
                    val importingCd = stringResource(R.string.import_action_importing_cd)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(ImportProgressSize)
                            .semantics { contentDescription = importingCd },
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                } else {
                    Text(
                        text = when {
                            batchPreview == null -> stringResource(R.string.import_action_import)
                            batchPreview.entries.isEmpty() -> stringResource(R.string.import_batch_checking)
                            validBatchCount == 0 -> stringResource(R.string.import_action_import)
                            validBatchCount < batchPreview.count -> pluralStringResource(
                                R.plurals.import_action_import_valid_many,
                                validBatchCount,
                                validBatchCount,
                            )

                            else -> pluralStringResource(
                                R.plurals.import_action_import_many,
                                validBatchCount,
                                validBatchCount,
                            )
                        },
                    )
                }
            }
        }
    }

    LaunchedEffect(closing) {
        if (!closing) {
            if (sheetState.hasExpandedState) sheetState.show()
            return@LaunchedEffect
        }
        try {
            sheetState.hide()
        } finally {
            if (isActive) onDismiss()
        }
    }
}

@Composable
private fun BatchReviewCard(
    batch: ProfileImportPreview.Batch,
    onExcludeEntry: ((position: Int) -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors
    val validCount = batch.validEntries.size
    val duplicateCount = batch.duplicateEntries.size
    val malformedCount = batch.malformedEntries.size
    val issueCount = duplicateCount + malformedCount
    var showAllEntries by rememberSaveable { mutableStateOf(false) }

    val summaryText = if (issueCount > 0) {
        stringResource(R.string.import_batch_ready_attention, validCount, issueCount)
    } else {
        stringResource(R.string.import_batch_summary_valid, validCount)
    }

    // Surface malformed and duplicate rows first so issues past row 8 are immediately visible.
    val prioritizedEntries = remember(batch.entries) {
        batch.entries.sortedBy { entry ->
            when (entry) {
                is BatchImportEntry.Malformed -> 0
                is BatchImportEntry.Duplicate -> 1
                is BatchImportEntry.Valid -> 2
            }
        }
    }
    val visibleEntries = if (showAllEntries) {
        prioritizedEntries
    } else {
        prioritizedEntries.take(maxOf(MaxPreviewEntries, issueCount))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.labelLarge,
                color = if (issueCount > 0) extendedColors.statusWarning else colorScheme.onSurfaceVariant,
            )
            visibleEntries.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
                when (entry) {
                    is BatchImportEntry.Valid -> BatchReviewRow(
                        title = entry.name,
                        subtitle = entry.destination,
                        status = stringResource(R.string.import_batch_status_ready),
                        statusColor = extendedColors.statusGood,
                        monoSubtitle = true,
                        onExclude = onExcludeEntry?.let { cb -> { cb(entry.position) } },
                    )

                    is BatchImportEntry.Duplicate -> BatchReviewRow(
                        title = entry.name,
                        subtitle = entry.destination,
                        status = stringResource(R.string.import_batch_status_duplicate, entry.existingName),
                        statusColor = extendedColors.statusWarning,
                        monoSubtitle = true,
                        onExclude = onExcludeEntry?.let { cb -> { cb(entry.position) } },
                    )

                    is BatchImportEntry.Malformed -> BatchReviewRow(
                        title = stringResource(R.string.import_batch_entry_number, entry.position),
                        subtitle = entry.reason.ifBlank {
                            stringResource(R.string.import_link_failed_unknown, entry.position)
                        },
                        status = stringResource(R.string.import_batch_status_invalid),
                        statusColor = colorScheme.error,
                        monoSubtitle = false,
                        onExclude = onExcludeEntry?.let { cb -> { cb(entry.position) } },
                    )
                }
            }
            val hiddenCount = prioritizedEntries.size - visibleEntries.size
            if (hiddenCount > 0) {
                TextButton(
                    onClick = { showAllEntries = true },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(pluralStringResource(R.plurals.import_batch_more_entries, hiddenCount, hiddenCount))
                }
            }
        }
    }
}

@Composable
private fun BatchReviewRow(
    title: String,
    subtitle: String,
    status: String,
    statusColor: androidx.compose.ui.graphics.Color,
    monoSubtitle: Boolean,
    onExclude: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = if (monoSubtitle) {
                    MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onExclude != null) {
            IconButton(onClick = onExclude) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.import_batch_exclude_cd, title),
                    tint = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun excludeBatchImportEntry(entries: List<BatchImportEntry>, position: Int): String =
    entries.filter { it.position != position }.joinToString("\n") { it.raw }

@Composable
internal fun importFailuresText(failures: List<ProfileImportFailure>): String =
    buildString {
        failures.forEachIndexed { index, failure ->
            if (index > 0) append('\n')
            append(failure.describe())
        }
    }

@Composable
private fun ProfileImportFailure.describe(): String = when (this) {
    is ProfileImportFailure.Duplicate -> stringResource(R.string.import_link_duplicate, position, existingName)
    is ProfileImportFailure.Invalid ->
        if (message.isBlank()) {
            stringResource(R.string.import_link_failed_unknown, position)
        } else {
            stringResource(R.string.import_link_failed, position, message)
        }
}

@Composable
private fun ProfileImportFormat.label(): String = when (this) {
    ProfileImportFormat.Link -> stringResource(R.string.import_format_link)
    ProfileImportFormat.Json -> stringResource(R.string.import_format_json)
}

@Composable
private fun ProfileImportFormat.fieldLabel(): String = when (this) {
    ProfileImportFormat.Link -> stringResource(R.string.import_field_link)
    ProfileImportFormat.Json -> stringResource(R.string.import_field_json)
}

@Composable
private fun ProfileImportFormat.placeholder(): String = when (this) {
    ProfileImportFormat.Link -> stringResource(R.string.import_placeholder_link)
    ProfileImportFormat.Json -> stringResource(R.string.import_placeholder_json)
}
