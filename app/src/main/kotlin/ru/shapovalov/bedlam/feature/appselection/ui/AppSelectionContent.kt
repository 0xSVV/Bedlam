package ru.shapovalov.bedlam.feature.appselection.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilterMode
import ru.shapovalov.bedlam.core.appfilter.domain.model.InstalledApp
import ru.shapovalov.bedlam.feature.appselection.presentation.AppIconCache
import ru.shapovalov.bedlam.feature.appselection.presentation.AppSelectionComponent
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppSelectionContent(component: AppSelectionComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val spacing = MaterialTheme.spacing
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var showUnavailableDialog by rememberSaveable { mutableStateOf(false) }
    var showSearchInfo by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val isAllMode = state.mode == AppFilterMode.All
    val unavailablePackages = remember(state.selectedPackages, state.apps, state.isLoading) {
        state.unavailableSelectedPackages
    }
    val appliedSelectedCount = state.appliedSelectedCount
    val iconSizePx = with(LocalDensity.current) { AppIconSize.roundToPx() }
    val undoLabel = stringResource(R.string.action_undo)

    LaunchedEffect(state.clearedPackages) {
        val cleared = state.clearedPackages ?: return@LaunchedEffect
        val message = resources.getQuantityString(
            R.plurals.app_selection_cleared_snackbar,
            cleared.size,
            cleared.size,
        )
        snackbarHostState.currentSnackbarData?.dismiss()
        val result = snackbarHostState.showSnackbar(
            message = message,
            actionLabel = undoLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> component.onUndoClearSelection()
            SnackbarResult.Dismissed -> component.onDismissClearedSelection()
        }
    }

    fun hideSearch() {
        searchVisible = false
        component.onQueryChanged("")
    }

    SideEffect(isAllMode) {
        if (isAllMode) hideSearch()
    }
    LaunchedEffect(searchVisible) {
        if (searchVisible) {
            delay(100)
            focusRequester.requestFocus()
        }
    }

    BackHandler(enabled = searchVisible) { hideSearch() }

    val layoutDirection = LocalLayoutDirection.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing.union(WindowInsets.ime),
        topBar = {
            AppSelectionTopBar(
                searchVisible = searchVisible,
                query = state.query,
                onQueryChange = component::onQueryChanged,
                onToggleSearch = { searchVisible = true },
                onCloseSearch = ::hideSearch,
                onBack = component::onBackPressed,
                showSearchButton = !isAllMode,
                focusRequester = focusRequester,
            )
        },
    ) { padding ->
        val topAndHorizontalPadding = PaddingValues(
            start = padding.calculateStartPadding(layoutDirection),
            top = padding.calculateTopPadding(),
            end = padding.calculateEndPadding(layoutDirection),
            bottom = 0.dp,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(topAndHorizontalPadding)
                .consumeWindowInsets(topAndHorizontalPadding),
            contentPadding = PaddingValues(bottom = spacing.xLarge + padding.calculateBottomPadding()),
        ) {
            if (!searchVisible) {
                item(key = "mode", contentType = "mode") {
                    ModeChoices(
                        selected = state.mode.takeIf { state.isFilterLoaded },
                        onSelect = component::onModeSelected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = spacing.large,
                                vertical = spacing.small,
                            ),
                    )
                }
            } else if (state.isFilterLoaded) {
                item(key = "active-mode-banner", contentType = "active-mode-banner") {
                    CompactSearchModeStrip(
                        mode = state.mode,
                        selectedCount = state.selectedPackages.size,
                        appliedCount = appliedSelectedCount,
                        expanded = showSearchInfo,
                        onToggleExpand = { showSearchInfo = !showSearchInfo },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = spacing.large,
                                vertical = spacing.xSmall,
                            ),
                    )
                }
            }
            when {
                state.isFilterLoaded && isAllMode -> Unit
                state.isLoading -> item(key = "loading", contentType = "loading") {
                    LoadingBox(Modifier.fillParentMaxWidth().heightIn(min = 160.dp))
                }

                else -> {
                    if (!searchVisible && unavailablePackages.isNotEmpty()) {
                        item(key = "unavailable-apps", contentType = "unavailable-apps") {
                            UnavailableAppsBanner(
                                unavailableCount = unavailablePackages.size,
                                savedCount = state.selectedPackages.size,
                                appliedCount = appliedSelectedCount,
                                onReview = { showUnavailableDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = spacing.large,
                                        vertical = spacing.xSmall,
                                    ),
                            )
                        }
                    }
                    if (state.apps.isNotEmpty()) {
                        item(key = "apps-header", contentType = "apps-header") {
                            AppsSectionHeader(
                                selectedCount = state.selectedPackages.size,
                                appliedCount = appliedSelectedCount,
                                selectedOnly = state.selectedOnly,
                                onToggleSelectedOnly = component::onToggleSelectedOnly,
                                onClear = component::onClearSelection,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = spacing.large,
                                        end = spacing.large,
                                        top = if (searchVisible) 0.dp else spacing.small,
                                        bottom = spacing.xSmall,
                                    ),
                            )
                        }
                    }
                    if (state.filteredApps.isEmpty()) {
                        item(key = "no-results", contentType = "no-results") {
                            Column(
                                modifier = Modifier
                                    .fillParentMaxWidth()
                                    .padding(horizontal = spacing.large, vertical = spacing.xLarge),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.medium),
                            ) {
                                Text(
                                    text = when {
                                        state.query.isNotBlank() ->
                                            stringResource(R.string.app_selection_no_results, state.query)
                                        state.selectedOnly ->
                                            stringResource(R.string.app_selection_no_selected)
                                        else ->
                                            stringResource(R.string.app_selection_no_apps)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                if (state.selectedOnly) {
                                    OutlinedButton(onClick = component::onToggleSelectedOnly) {
                                        Text(stringResource(R.string.app_selection_show_all_apps))
                                    }
                                }
                            }
                        }
                    } else {
                        items(
                            items = state.filteredApps,
                            key = InstalledApp::packageName,
                            contentType = { "app" },
                        ) { app ->
                            AppRow(
                                app = app,
                                isSelected = app.packageName in state.selectedPackages,
                                iconCache = component.iconCache,
                                iconSizePx = iconSizePx,
                                onToggle = { component.onTogglePackage(app.packageName) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }
    if (showUnavailableDialog && unavailablePackages.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showUnavailableDialog = false },
            title = { Text(stringResource(R.string.app_selection_unavailable_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    Text(
                        text = stringResource(
                            R.string.app_selection_unavailable_body,
                            state.selectedPackages.size,
                            appliedSelectedCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    unavailablePackages.forEach { pkg ->
                        Text(
                            text = pkg,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnavailableDialog = false
                        component.onRemoveUnavailablePackages()
                    },
                ) {
                    Text(stringResource(R.string.app_selection_unavailable_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnavailableDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun CompactSearchModeStrip(
    mode: AppFilterMode,
    selectedCount: Int,
    appliedCount: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "search-mode-strip-chevron",
    )
    val stateDesc = stringResource(
        if (expanded) R.string.routing_state_expanded else R.string.routing_state_collapsed
    )
    val modeLabel = stringResource(mode.labelRes())
    val summaryText = if (appliedCount != selectedCount) {
        stringResource(
            R.string.app_selection_search_compact_strip_applied,
            modeLabel,
            selectedCount,
            appliedCount,
        )
    } else {
        stringResource(
            R.string.app_selection_search_compact_strip,
            modeLabel,
            selectedCount,
        )
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggleExpand)
                    .semantics { stateDescription = stateDesc }
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = stringResource(
                        if (expanded) {
                            R.string.routing_source_details_collapse_cd
                        } else {
                            R.string.routing_source_details_expand_cd
                        },
                    ),
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                )
            }
            AnimatedVisibility(visible = expanded) {
                Text(
                    text = stringResource(mode.descriptionRes()),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(
                        start = spacing.medium,
                        end = spacing.medium,
                        bottom = spacing.small,
                    ),
                )
            }
        }
    }
}

@Composable
private fun UnavailableAppsBanner(
    unavailableCount: Int,
    savedCount: Int,
    appliedCount: Int,
    onReview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val stackAction = LocalDensity.current.fontScale >= BannerStackFontScale
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        if (stackAction) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.app_selection_unavailable_summary,
                        unavailableCount,
                        unavailableCount,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.app_selection_saved_vs_applied,
                        savedCount,
                        appliedCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AssistChip(
                    onClick = onReview,
                    label = { Text(stringResource(R.string.app_selection_review_unavailable)) },
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.medium, vertical = spacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.app_selection_unavailable_summary,
                            unavailableCount,
                            unavailableCount,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.app_selection_saved_vs_applied,
                            savedCount,
                            appliedCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AssistChip(
                    onClick = onReview,
                    label = { Text(stringResource(R.string.app_selection_review_unavailable)) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppSelectionTopBar(
    searchVisible: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onBack: () -> Unit,
    showSearchButton: Boolean,
    focusRequester: FocusRequester,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    TopAppBar(
        windowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        navigationIcon = {
            IconButton(onClick = if (searchVisible) onCloseSearch else onBack) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.action_back),
                )
            }
        },
        title = {
            AnimatedContent(
                targetState = searchVisible,
                transitionSpec = {
                    if (targetState) {
                        (fadeIn() + slideInHorizontally { it / 3 }) togetherWith
                            (fadeOut() + slideOutHorizontally { -it / 3 })
                    } else {
                        (fadeIn() + slideInHorizontally { -it / 3 }) togetherWith
                            (fadeOut() + slideOutHorizontally { it / 3 })
                    }
                },
                label = "search-toggle",
            ) { isSearching ->
                if (isSearching) {
                    val searchState = rememberTextFieldState(initialText = query)
                    val latestQuery by rememberUpdatedState(query)
                    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
                    LaunchedEffect(searchState) {
                        snapshotFlow { searchState.text.toString() }
                            .collect { text ->
                                if (text != latestQuery) latestOnQueryChange(text)
                            }
                    }
                    LaunchedEffect(query) {
                        if (searchState.text.toString() != query) {
                            searchState.setTextAndPlaceCursorAtEnd(query)
                        }
                    }
                    BasicTextField(
                        state = searchState,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Search,
                            autoCorrectEnabled = false,
                        ),
                        onKeyboardAction = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        decorator = { innerTextField ->
                            if (searchState.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.app_selection_search_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        },
                    )
                } else {
                    Text(
                        text = stringResource(R.string.app_selection_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                }
            }
        },
        actions = {
            AnimatedVisibility(
                visible = !searchVisible && showSearchButton,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                IconButton(onClick = onToggleSearch) {
                    Icon(
                        painterResource(R.drawable.ic_search),
                        contentDescription = stringResource(R.string.app_selection_search_cd),
                    )
                }
            }
            AnimatedVisibility(
                visible = searchVisible && query.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.app_selection_clear_search_cd),
                    )
                }
            }
        },
    )
}

@Composable
internal fun ModeChoices(
    selected: AppFilterMode?,
    onSelect: (AppFilterMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val entries = AppFilterMode.entries
    Column(
        modifier = modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(ModeChoiceGap),
    ) {
        entries.forEachIndexed { index, mode ->
            val isSelected = selected == mode
            val topRadius = if (index == 0) ModeCardOuterRadius else ModeCardInnerRadius
            val bottomRadius = if (index == entries.lastIndex) ModeCardOuterRadius else ModeCardInnerRadius
            val shape = RoundedCornerShape(
                topStart = topRadius,
                topEnd = topRadius,
                bottomStart = bottomRadius,
                bottomEnd = bottomRadius,
            )
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) colorScheme.secondaryContainer else colorScheme.surfaceContainerLow,
                label = "app-filter-mode-container",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) colorScheme.onSecondaryContainer else colorScheme.onSurface,
                label = "app-filter-mode-content",
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                color = containerColor,
                contentColor = contentColor,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = isSelected,
                            enabled = selected != null,
                            role = Role.RadioButton,
                            onClick = { onSelect(mode) },
                        )
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = isSelected, onClick = null)
                    Spacer(Modifier.width(spacing.medium))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(mode.labelRes()), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(mode.descriptionRes()),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) {
                                contentColor.copy(alpha = 0.86f)
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AppsSectionHeader(
    selectedCount: Int,
    selectedOnly: Boolean,
    onToggleSelectedOnly: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    appliedCount: Int = selectedCount,
) {
    val spacing = MaterialTheme.spacing
    val label = when {
        selectedCount == 0 -> stringResource(R.string.app_selection_apps_section)
        appliedCount != selectedCount -> stringResource(
            R.string.app_selection_saved_vs_applied,
            selectedCount,
            appliedCount,
        )
        else -> pluralStringResource(
            R.plurals.app_selection_apps_section_selected,
            selectedCount,
            selectedCount,
        )
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = SectionHeaderMinHeight),
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .align(Alignment.CenterVertically),
            )
            if (selectedCount > 0) {
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = spacing.small, vertical = spacing.xSmall),
                ) {
                    Text(
                        text = stringResource(R.string.app_selection_action_clear_all, selectedCount),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            FilterChip(
                selected = selectedOnly,
                onClick = onToggleSelectedOnly,
                label = { Text(stringResource(R.string.app_selection_filter_selected_only)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator()
    }
}

@Composable
private fun AppRow(
    app: InstalledApp,
    isSelected: Boolean,
    iconCache: AppIconCache,
    iconSizePx: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon by produceState(
        initialValue = iconCache.cached(app.packageName, iconSizePx),
        app.packageName,
        iconSizePx,
    ) {
        value = iconCache.load(app.packageName, iconSizePx)
    }

    AppListRow(
        app = app,
        icon = icon,
        isSelected = isSelected,
        onToggle = onToggle,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppListRow(
    app: InstalledApp,
    icon: Bitmap?,
    isSelected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = isSelected,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(
                start = spacing.large,
                end = spacing.large,
                top = spacing.medium,
                bottom = spacing.medium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(AppIconSize),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Image(
                    bitmap = remember(icon) { icon.asImageBitmap() },
                    contentDescription = null,
                    modifier = Modifier.size(AppIconSize),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(AppIconSize)
                        .clip(CircleShape)
                        .background(colorScheme.surfaceContainerHighest),
                )
            }
        }
        Spacer(Modifier.width(spacing.large))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SubtitleSpacing),
        ) {
            Text(
                text = app.label,
                style = if (isSelected) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(spacing.small))
        Checkbox(checked = isSelected, onCheckedChange = null)
    }
}

private val AppIconSize = 40.dp
private val SubtitleSpacing = 2.dp
private val SectionHeaderMinHeight = 36.dp
private val ModeChoiceGap = 2.dp
private val ModeCardOuterRadius = 20.dp
private val ModeCardInnerRadius = 4.dp
private const val BannerStackFontScale = 1.3f

private fun AppFilterMode.labelRes(): Int = when (this) {
    AppFilterMode.All -> R.string.app_filter_mode_all
    AppFilterMode.Allowlist -> R.string.app_filter_mode_allowlist
    AppFilterMode.Blocklist -> R.string.app_filter_mode_blocklist
}

private fun AppFilterMode.descriptionRes(): Int = when (this) {
    AppFilterMode.All -> R.string.app_filter_all_description
    AppFilterMode.Allowlist -> R.string.app_filter_allowlist_description
    AppFilterMode.Blocklist -> R.string.app_filter_blocklist_description
}
