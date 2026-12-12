package ru.shapovalov.bedlam.feature.appselection.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
    val focusRequester = remember { FocusRequester() }
    val isAllMode = state.mode == AppFilterMode.All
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
            contentPadding = PaddingValues(bottom = spacing.xLarge),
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
                    ActiveModeBanner(
                        mode = state.mode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = spacing.large,
                                vertical = spacing.small,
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
                    if (state.mode == AppFilterMode.Allowlist && state.selectedPackages.isEmpty()) {
                        item(key = "empty-allowlist-warning", contentType = "empty-allowlist-warning") {
                            EmptyAllowlistWarning(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = spacing.large,
                                        vertical = spacing.small,
                                    ),
                            )
                        }
                    }
                    if (state.apps.isNotEmpty()) {
                        item(key = "apps-header", contentType = "apps-header") {
                            AppsSectionHeader(
                                selectedCount = state.selectedPackages.size,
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
                            Box(
                                modifier = Modifier
                                    .fillParentMaxWidth()
                                    .padding(horizontal = spacing.large, vertical = spacing.xLarge),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (state.query.isBlank() && state.selectedOnly) {
                                        stringResource(R.string.app_selection_no_selected)
                                    } else {
                                        stringResource(R.string.app_selection_no_results, state.query)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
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
}

@Composable
private fun ActiveModeBanner(
    mode: AppFilterMode,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = stringResource(
                R.string.app_selection_search_mode_banner,
                stringResource(mode.labelRes()),
            ),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
        )
    }
}

@Composable
private fun EmptyAllowlistWarning(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    val warningColor = MaterialTheme.extendedColors.statusWarning
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = warningColor.copy(alpha = WarningBannerAlpha),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.medium, vertical = spacing.small),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_priority_high),
                contentDescription = null,
                tint = warningColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(WarningIconSize),
            )
            Text(
                text = stringResource(R.string.app_selection_empty_allowlist_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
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
    TopAppBar(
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
    Column(modifier = modifier.selectableGroup()) {
        AppFilterMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected == mode,
                        role = Role.RadioButton,
                        onClick = { onSelect(mode) },
                    )
                    .padding(horizontal = MaterialTheme.spacing.small, vertical = MaterialTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected == mode, onClick = null)
                Spacer(Modifier.width(MaterialTheme.spacing.medium))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(mode.labelRes()), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(mode.descriptionRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
) {
    val spacing = MaterialTheme.spacing
    val label = if (selectedCount > 0) {
        pluralStringResource(R.plurals.app_selection_apps_section_selected, selectedCount, selectedCount)
    } else {
        stringResource(R.string.app_selection_apps_section)
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = SectionHeaderMinHeight),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            AnimatedVisibility(
                visible = selectedCount > 0,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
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
                end = spacing.medium,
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
private val WarningIconSize = 18.dp
private const val WarningBannerAlpha = 0.14f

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
