package ru.shapovalov.bedlam.feature.routing.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.routing.data.RoutePresets
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.model.DnsMode
import ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanner
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.bedlam.feature.routing.presentation.RoutingComponent
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.DnsTransport

internal enum class RoutingTab {
    Routes,
    Dns,
    Advanced,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RoutingContent(component: RoutingComponent, modifier: Modifier = Modifier) {
    val state by component.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val removedMessage = stringResource(R.string.routing_source_removed)
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(state.removedSource) {
        val removed = state.removedSource ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = removedMessage,
            actionLabel = undoLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> component.onUndoRemoveSource(removed.source.id)
            SnackbarResult.Dismissed -> component.onDismissRemoval(removed.source.id)
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(RoutingTab.Routes) }
    var showAddSource by rememberSaveable { mutableStateOf(false) }
    var showPresets by rememberSaveable { mutableStateOf(false) }
    var showDiscardDnsDialog by rememberSaveable { mutableStateOf(false) }
    val routesListState = rememberLazyListState()
    val checkerState = rememberRouteCheckerState()
    val dnsScrollState = rememberScrollState()
    val advancedScrollState = rememberScrollState()
    val remoteDnsDraft = rememberRemoteDnsDraftState(
        dnsMode = state.config.dnsMode,
        dnsTransport = state.config.dnsTransport,
        customDns = state.config.customDns,
        saveRevision = state.remoteDnsSaveRevision,
    )
    val directDnsDraft = rememberDirectDnsDraftState(
        config = state.config,
        saveRevision = state.directDnsSaveRevision,
    )
    val mtuDraft = rememberMtuDraftState(state.config.mtu)
    val hasUnsavedDnsChanges = remoteDnsDraft.isDirty || directDnsDraft.isDirty
    val hasUnsavedAdvancedChanges = mtuDraft.isDirty
    val hasUnsavedChanges = hasUnsavedDnsChanges || hasUnsavedAdvancedChanges

    val handleBack = {
        if (hasUnsavedChanges) {
            showDiscardDnsDialog = true
        } else {
            component.onBackPressed()
        }
    }

    BackHandler(enabled = hasUnsavedChanges) {
        showDiscardDnsDialog = true
    }

    val presetStatuses = remember(state.config.sources) {
        val existingAsns = state.config.sources
            .mapNotNull { (it.source as? DirectRouteSource.Asn)?.asn }
            .toSet()
        RoutePresets.ALL.associate { preset ->
            val present = preset.asns.count { it.asn in existingAsns }
            preset.id to PresetStatus(present = present, total = preset.asns.size)
        }
    }

    val showRefreshAction = selectedTab == RoutingTab.Routes && state.config.sources.isNotEmpty()
    val refreshSpin = if (showRefreshAction && state.isRefreshing) {
        rememberInfiniteTransition(label = "routing-refresh-spin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = RefreshSpinDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "routing-refresh-rotation",
        )
    } else {
        null
    }

    val layoutDirection = LocalLayoutDirection.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing.union(WindowInsets.ime),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.routing_title),
                            style = MaterialTheme.typography.titleLargeEmphasized,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = handleBack) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        AnimatedVisibility(
                            visible = showRefreshAction,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut(),
                        ) {
                            IconButton(
                                onClick = component::onRefreshAll,
                                enabled = !state.isRefreshing,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = stringResource(R.string.routing_refresh_cd),
                                    modifier = Modifier.graphicsLayer {
                                        rotationZ = refreshSpin?.value ?: 0f
                                    },
                                )
                            }
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    ),
                )
                RoutingTabBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    hasUnsavedDns = hasUnsavedDnsChanges,
                    hasUnsavedAdvanced = hasUnsavedAdvancedChanges,
                    modifier = Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    ),
                )
            }
        },
    ) { padding ->
        val bottomInset = padding.calculateBottomPadding()
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
            label = "routing-tab-content",
        ) { tab ->
            when (tab) {
                RoutingTab.Routes -> RoutesTabContent(
                    config = state.config,
                    appFilter = state.appFilter,
                    appliedAppPolicy = state.appliedAppPolicy,
                    lockdownEnabled = state.lockdownEnabled,
                    routePlanner = component.routePlanner,
                    isRefreshing = state.isRefreshing,
                    hasUnsavedChanges = hasUnsavedChanges,
                    listState = routesListState,
                    checkerState = checkerState,
                    onSetBypassLan = component::onSetBypassLan,
                    onAddSource = { showAddSource = true },
                    onOpenPresets = { showPresets = true },
                    onToggleSource = component::onSetSourceEnabled,
                    onDeleteSource = component::onRemoveSource,
                    extraBottomPadding = bottomInset,
                )

                RoutingTab.Dns -> DnsTabContent(
                    config = state.config,
                    scrollState = dnsScrollState,
                    onSetRemoteDns = component::onSetRemoteDns,
                    onSetDirectDns = component::onSetDirectDns,
                    onSetDnsCacheEnabled = component::onSetDnsCacheEnabled,
                    remoteDnsDraft = remoteDnsDraft,
                    directDnsDraft = directDnsDraft,
                    extraBottomPadding = bottomInset,
                )

                RoutingTab.Advanced -> AdvancedTabContent(
                    config = state.config,
                    scrollState = advancedScrollState,
                    onSetIpv6Mode = component::onSetIpv6Mode,
                    onSetMtu = component::onSetMtu,
                    mtuDraft = mtuDraft,
                    extraBottomPadding = bottomInset,
                )
            }
        }
    }

    if (showAddSource) {
        AddSourceDialog(
            existingKeys = remember(state.config.sources) {
                state.config.sources.map { it.source.dedupeKey() }.toSet()
            },
            onDismiss = { showAddSource = false },
            onSave = { source ->
                component.onAddSource(source)
                showAddSource = false
            },
        )
    }

    if (showPresets) {
        PresetsDialog(
            statuses = presetStatuses,
            onDismiss = { showPresets = false },
            onPick = {
                component.onAddPreset(it)
                showPresets = false
            },
        )
    }

    if (showDiscardDnsDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDnsDialog = false },
            title = { Text(stringResource(R.string.routing_dns_discard_title)) },
            text = { Text(stringResource(R.string.routing_dns_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDnsDialog = false
                        remoteDnsDraft.reset()
                        directDnsDraft.reset()
                        mtuDraft.reset()
                        component.onBackPressed()
                    },
                ) {
                    Text(stringResource(R.string.profile_config_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDiscardDnsDialog = false
                        if (hasUnsavedDnsChanges) {
                            selectedTab = RoutingTab.Dns
                        } else if (hasUnsavedAdvancedChanges) {
                            selectedTab = RoutingTab.Advanced
                        }
                    },
                ) {
                    Text(stringResource(R.string.profile_config_discard_keep))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RoutingTabBar(
    selectedTab: RoutingTab,
    onSelectTab: (RoutingTab) -> Unit,
    modifier: Modifier = Modifier,
    hasUnsavedDns: Boolean = false,
    hasUnsavedAdvanced: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val tabs = RoutingTab.entries
    val labels = tabs.map { it.label() }
    val selectedStyle = MaterialTheme.typography.labelLargeEmphasized
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val unsavedStateDesc = stringResource(R.string.routing_tab_unsaved_cd)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large, vertical = spacing.small),
        shape = CircleShape,
        color = colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(TabBarInnerPadding),
        ) {
            val gapPx = with(density) { TabBarInnerPadding.roundToPx() }
            val equalHorizontalPadPx = with(density) { (TabPillEqualHorizontalPadding * 2).roundToPx() }
            val dotExtraPx = with(density) { (TabUnsavedDotSize + TabUnsavedDotGap).roundToPx() }
            val neededWidthsPx = tabs.indices.map { index ->
                val tab = tabs[index]
                val hasDot = (tab == RoutingTab.Dns && hasUnsavedDns) ||
                    (tab == RoutingTab.Advanced && hasUnsavedAdvanced)
                val measured = textMeasurer.measure(text = labels[index], style = selectedStyle, maxLines = 1)
                val extra = if (hasDot) dotExtraPx else 0
                measured.size.width + equalHorizontalPadPx + extra
            }
            val availableWidthPx = constraints.maxWidth
            val tabLayout = resolveRoutingTabBarLayout(
                availableWidthPx = availableWidthPx,
                gapPx = gapPx,
                neededWidthsPx = neededWidthsPx,
            )
            val isScrollable = tabLayout is RoutingTabBarLayout.Scrollable
            val pillHorizontalPadding = if (isScrollable) {
                TabPillHorizontalPadding
            } else {
                TabPillEqualHorizontalPadding
            }
            val rowModifier = if (isScrollable) {
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
            } else {
                Modifier
                    .fillMaxWidth()
                    .selectableGroup()
            }
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(TabBarInnerPadding),
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = selectedTab == tab
                    val hasDot = (tab == RoutingTab.Dns && hasUnsavedDns) ||
                        (tab == RoutingTab.Advanced && hasUnsavedAdvanced)
                    val containerColor by animateColorAsState(
                        targetValue = if (selected) colorScheme.secondaryContainer else Color.Transparent,
                        label = "routing-tab-container",
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) {
                            colorScheme.onSecondaryContainer
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        label = "routing-tab-content-color",
                    )
                    val itemModifier = when (tabLayout) {
                        RoutingTabBarLayout.Equal -> Modifier.weight(1f)
                        is RoutingTabBarLayout.Weighted -> Modifier.weight(tabLayout.weights[index])
                        RoutingTabBarLayout.Scrollable -> Modifier
                    }
                    val requester = remember(tab) { BringIntoViewRequester() }
                    if (isScrollable && selected) {
                        LaunchedEffect(availableWidthPx, neededWidthsPx) {
                            requester.bringIntoView()
                        }
                    }
                    Surface(
                        modifier = itemModifier
                            .bringIntoViewRequester(requester)
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) },
                            )
                            .then(
                                if (hasDot) {
                                    Modifier.semantics { stateDescription = unsavedStateDesc }
                                } else {
                                    Modifier
                                }
                            ),
                        shape = CircleShape,
                        color = containerColor,
                        contentColor = contentColor,
                    ) {
                        Box(
                            modifier = Modifier.padding(
                                horizontal = pillHorizontalPadding,
                                vertical = TabPillVerticalPadding,
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(TabUnsavedDotGap),
                            ) {
                                Text(
                                    text = labels[index],
                                    style = if (selected) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                if (hasDot) {
                                    Box(
                                        modifier = Modifier
                                            .size(TabUnsavedDotSize)
                                            .clip(CircleShape)
                                            .background(colorScheme.primary),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RoutesTabContent(
    config: RoutingConfig,
    appFilter: AppFilter,
    appliedAppPolicy: AppliedAppPolicy?,
    lockdownEnabled: Boolean,
    routePlanner: RoutePlanner,
    isRefreshing: Boolean,
    listState: LazyListState,
    onSetBypassLan: (Boolean) -> Unit,
    onAddSource: () -> Unit,
    onOpenPresets: () -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onDeleteSource: (String) -> Unit,
    modifier: Modifier = Modifier,
    hasUnsavedChanges: Boolean = false,
    checkerState: RouteCheckerState = rememberRouteCheckerState(),
    extraBottomPadding: Dp = 0.dp,
) {
    val spacing = MaterialTheme.spacing
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = spacing.large,
            end = spacing.large,
            top = spacing.small,
            bottom = spacing.small + extraBottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        item(key = "bypass-lan", contentType = "bypass-lan") {
            BypassLanCard(
                bypassLan = config.bypassLan,
                onSetBypassLan = onSetBypassLan,
                modifier = Modifier.animateItem(),
            )
        }

        item(key = "route-checker", contentType = "route-checker") {
            RouteCheckerCard(
                state = checkerState,
                config = config,
                appFilter = appFilter,
                appliedAppPolicy = appliedAppPolicy,
                lockdownEnabled = lockdownEnabled,
                routePlanner = routePlanner,
                hasUnsavedChanges = hasUnsavedChanges,
                modifier = Modifier.animateItem(),
            )
        }

        item(key = "sources-header", contentType = "sources-header") {
            DirectRoutesSectionHeader(
                count = config.sources.size,
                showActions = config.sources.isNotEmpty(),
                onAdd = onAddSource,
                onPresets = onOpenPresets,
                modifier = Modifier.animateItem(),
            )
        }

        if (config.sources.isEmpty()) {
            item(key = "sources-empty", contentType = "sources-empty") {
                EmptySourcesCard(
                    onAdd = onAddSource,
                    onPresets = onOpenPresets,
                    modifier = Modifier.animateItem(),
                )
            }
        } else {
            items(
                items = config.sources,
                key = { it.source.id },
                contentType = { "route-source" },
            ) { resolved ->
                SwipeableSourceCard(
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(220),
                        fadeOutSpec = tween(180),
                        placementSpec = tween(220),
                    ),
                    resolved = resolved,
                    isRefreshing = isRefreshing,
                    onToggle = onToggleSource,
                    onDelete = onDeleteSource,
                )
            }
        }

        item(key = "trailing-space", contentType = "trailing-space") {
            Spacer(Modifier.height(spacing.large))
        }
    }
}

@Composable
internal fun DnsTabContent(
    config: RoutingConfig,
    scrollState: ScrollState,
    onSetRemoteDns: (DnsMode, DnsTransport, List<String>) -> Unit,
    onSetDirectDns: (DnsMode, DnsTransport, List<String>, Map<String, List<String>>) -> Unit,
    onSetDnsCacheEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    remoteDnsDraft: RemoteDnsDraftState = rememberRemoteDnsDraftState(
        dnsMode = config.dnsMode,
        dnsTransport = config.dnsTransport,
        customDns = config.customDns,
    ),
    directDnsDraft: DirectDnsDraftState = rememberDirectDnsDraftState(config),
    extraBottomPadding: Dp = 0.dp,
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = spacing.large,
                end = spacing.large,
                top = spacing.small,
                bottom = spacing.small + extraBottomPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        RemoteDnsCard(
            dnsMode = config.dnsMode,
            dnsTransport = config.dnsTransport,
            customDns = config.customDns,
            onSave = onSetRemoteDns,
            draft = remoteDnsDraft,
        )
        DirectDnsCard(
            config = config,
            onSave = onSetDirectDns,
            draft = directDnsDraft,
        )
        DnsCacheCard(
            enabled = config.dnsCacheEnabled,
            onSetEnabled = onSetDnsCacheEnabled,
        )
        Spacer(Modifier.height(spacing.large))
    }
}

@Composable
internal fun AdvancedTabContent(
    config: RoutingConfig,
    scrollState: ScrollState,
    onSetIpv6Mode: (Ipv6Mode) -> Unit,
    onSetMtu: (Int) -> Unit,
    modifier: Modifier = Modifier,
    mtuDraft: MtuDraftState = rememberMtuDraftState(config.mtu),
    extraBottomPadding: Dp = 0.dp,
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = spacing.large,
                end = spacing.large,
                top = spacing.small,
                bottom = spacing.small + extraBottomPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        Ipv6Card(
            ipv6Mode = config.ipv6Mode,
            onSetIpv6Mode = onSetIpv6Mode,
        )
        MtuCard(
            mtu = config.mtu,
            onSetMtu = onSetMtu,
            draft = mtuDraft,
        )
        Spacer(Modifier.height(spacing.large))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DirectRoutesSectionHeader(
    count: Int,
    showActions: Boolean,
    onAdd: () -> Unit,
    onPresets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = spacing.xSmall, top = spacing.small),
        verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (count > 0) {
                    stringResource(R.string.routing_sources_title_count, count)
                } else {
                    stringResource(R.string.routing_sources_title)
                },
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (showActions) {
                TextButton(
                    onClick = onPresets,
                    contentPadding = PaddingValues(horizontal = spacing.small, vertical = spacing.xSmall),
                ) {
                    Text(
                        text = stringResource(R.string.routing_presets_chip),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                IconButton(onClick = onAdd) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = stringResource(R.string.routing_sources_add_cd),
                    )
                }
            }
        }
        if (showActions) {
            Text(
                text = stringResource(R.string.routing_sources_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EmptySourcesCard(
    onAdd: () -> Unit,
    onPresets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val borderColor = colorScheme.outlineVariant
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                val strokePx = BlueprintBorderWidth.toPx()
                val halfStroke = strokePx / 2f
                val cornerPx = (RoutingCardRadius.toPx() - halfStroke).coerceAtLeast(0f)
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(BlueprintDashLength.toPx(), BlueprintDashGap.toPx()),
                            0f,
                        ),
                    ),
                )
            },
        shape = RoutingCardShape,
        color = colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.large, vertical = spacing.xLarge),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Box(
                modifier = Modifier
                    .size(EmptyIconContainerSize)
                    .clip(CircleShape)
                    .background(colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lan),
                    contentDescription = null,
                    tint = colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(EmptyIconSize),
                )
            }
            Spacer(Modifier.height(spacing.xSmall))
            Text(
                text = stringResource(R.string.routing_sources_empty_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.routing_sources_empty),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(spacing.small))
            val stackButtons = LocalDensity.current.fontScale >= EmptyActionsStackFontScale
            if (stackButtons) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    Button(
                        onClick = onAdd,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(EmptyActionIconSize),
                        )
                        Spacer(Modifier.width(spacing.xSmall))
                        Text(stringResource(R.string.routing_sources_add_action))
                    }
                    FilledTonalButton(
                        onClick = onPresets,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.routing_presets_chip))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    Button(
                        onClick = onAdd,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(EmptyActionIconSize),
                        )
                        Spacer(Modifier.width(spacing.xSmall))
                        Text(stringResource(R.string.routing_sources_add_action))
                    }
                    FilledTonalButton(
                        onClick = onPresets,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.routing_presets_chip))
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutingTab.label(): String = stringResource(
    when (this) {
        RoutingTab.Routes -> R.string.routing_tab_routes
        RoutingTab.Dns -> R.string.routing_tab_dns
        RoutingTab.Advanced -> R.string.routing_tab_advanced
    }
)

internal sealed interface RoutingTabBarLayout {
    data object Equal : RoutingTabBarLayout
    data class Weighted(val weights: List<Float>) : RoutingTabBarLayout
    data object Scrollable : RoutingTabBarLayout
}

internal fun resolveRoutingTabBarLayout(
    availableWidthPx: Int,
    gapPx: Int,
    neededWidthsPx: List<Int>,
): RoutingTabBarLayout {
    val count = neededWidthsPx.size
    if (count == 0 || availableWidthPx <= 0) return RoutingTabBarLayout.Equal
    val totalGaps = gapPx * (count - 1).coerceAtLeast(0)
    val contentBudget = (availableWidthPx - totalGaps).coerceAtLeast(0)
    val equalSlotWidth = contentBudget / count
    if (neededWidthsPx.all { it <= equalSlotWidth }) {
        return RoutingTabBarLayout.Equal
    }
    val totalNeeded = neededWidthsPx.sum()
    if (totalNeeded <= contentBudget) {
        val extraPerTab = (contentBudget - totalNeeded).toFloat() / count
        return RoutingTabBarLayout.Weighted(
            neededWidthsPx.map { (it + extraPerTab).coerceAtLeast(1f) },
        )
    }
    return RoutingTabBarLayout.Scrollable
}

private const val RefreshSpinDurationMs = 1000
private val TabBarInnerPadding = 4.dp
private val TabPillEqualHorizontalPadding = 8.dp
private val TabPillHorizontalPadding = 14.dp
private val TabPillVerticalPadding = 10.dp
private val TabUnsavedDotSize = 6.dp
private val TabUnsavedDotGap = 6.dp
private const val EmptyActionsStackFontScale = 1.3f
private val EmptyIconContainerSize = 44.dp
private val EmptyIconSize = 22.dp
private val EmptyActionIconSize = 18.dp
private val BlueprintBorderWidth = 1.dp
private val BlueprintDashLength = 6.dp
private val BlueprintDashGap = 5.dp
