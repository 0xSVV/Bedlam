package ru.shapovalov.bedlam.feature.routing.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.model.AppFilter
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.engine.RouteCheckAppKind
import ru.shapovalov.bedlam.core.routing.engine.RouteCheckPolicySource
import ru.shapovalov.bedlam.core.routing.engine.RouteChecker
import ru.shapovalov.bedlam.core.routing.engine.RouteOutcome
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanner
import ru.shapovalov.bedlam.core.vpn.AppliedAppPolicy
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing

internal class RouteCheckerState(
    expanded: Boolean = false,
    destination: String = "",
    appKind: RouteCheckAppKind = RouteCheckAppKind.OtherApp,
) {
    var expanded by mutableStateOf(expanded)
    var destination by mutableStateOf(destination)
    var appKind by mutableStateOf(appKind)
}

@Composable
internal fun rememberRouteCheckerState(): RouteCheckerState = rememberSaveable(
    saver = listSaver(
        save = { listOf(it.expanded, it.destination, it.appKind.name) },
        restore = { RouteCheckerState(it[0] as Boolean, it[1] as String, RouteCheckAppKind.valueOf(it[2] as String)) },
    ),
) { RouteCheckerState() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun RouteCheckerCard(
    state: RouteCheckerState,
    config: RoutingConfig,
    appFilter: AppFilter,
    appliedAppPolicy: AppliedAppPolicy?,
    lockdownEnabled: Boolean,
    routePlanner: RoutePlanner,
    modifier: Modifier = Modifier,
    hasUnsavedChanges: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val extendedColors = MaterialTheme.extendedColors
    val expanded = state.expanded
    val destination = state.destination
    val appKind = state.appKind

    val availableApps = remember(appFilter, appliedAppPolicy) {
        RouteChecker.availableAppKinds(appFilter, appliedAppPolicy)
    }
    val policySource = remember(appFilter, appliedAppPolicy) {
        RouteChecker.policySource(appFilter, appliedAppPolicy)
    }
    val effectiveAppKind = if (appKind in availableApps) appKind else availableApps.first()
    val result = remember(
        destination,
        effectiveAppKind,
        config,
        appFilter,
        appliedAppPolicy,
        lockdownEnabled,
        routePlanner,
    ) {
        if (destination.isBlank()) {
            null
        } else {
            RouteChecker.evaluate(
                rawDestination = destination,
                appKind = effectiveAppKind,
                config = config,
                appFilter = appFilter,
                appliedAppPolicy = appliedAppPolicy,
                lockdownEnabled = lockdownEnabled,
                routePlanner = routePlanner,
            )
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "route-checker-chevron",
    )
    val stateDesc = stringResource(
        if (expanded) R.string.routing_state_expanded else R.string.routing_state_collapsed
    )

    RoutingCard(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { state.expanded = !expanded }
                .semantics { stateDescription = stateDesc }
                .padding(horizontal = spacing.large, vertical = spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.routing_checker_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.routing_checker_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                contentDescription = stringResource(
                    if (expanded) {
                        R.string.routing_source_details_collapse_cd
                    } else {
                        R.string.routing_source_details_expand_cd
                    }
                ),
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.large, end = spacing.large, bottom = spacing.large),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                Text(
                    text = stringResource(
                        if (hasUnsavedChanges) {
                            R.string.routing_checker_config_unsaved
                        } else {
                            R.string.routing_checker_config_active
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasUnsavedChanges) {
                        extendedColors.statusWarning
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                )

                val policyCaption = when (policySource) {
                    RouteCheckPolicySource.AppliedActive ->
                        stringResource(R.string.routing_checker_policy_applied)
                    RouteCheckPolicySource.AppliedBedlamOnlyFallback ->
                        stringResource(R.string.routing_checker_policy_bedlam_fallback)
                    RouteCheckPolicySource.AppliedDiffersFromSaved ->
                        stringResource(R.string.routing_checker_policy_pending_reapply)
                    RouteCheckPolicySource.SavedOffline ->
                        stringResource(R.string.routing_checker_policy_saved_offline)
                }
                Text(
                    text = policyCaption,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (
                        policySource == RouteCheckPolicySource.AppliedBedlamOnlyFallback ||
                        policySource == RouteCheckPolicySource.AppliedDiffersFromSaved
                    ) {
                        extendedColors.statusWarning
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                )

                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                ) {
                    availableApps.forEach { kind ->
                        FilterChip(
                            selected = effectiveAppKind == kind,
                            onClick = { state.appKind = kind },
                            modifier = Modifier.semantics { role = Role.RadioButton },
                            label = { Text(kind.label()) },
                        )
                    }
                }

                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = destination,
                    onValueChange = { state.destination = it },
                    shape = MaterialTheme.shapes.medium,
                    label = { Text(stringResource(R.string.routing_checker_input_label)) },
                    placeholder = { Text(stringResource(R.string.routing_checker_input_placeholder)) },
                    trailingIcon = if (destination.isNotEmpty()) {
                        {
                            IconButton(onClick = { state.destination = "" }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.import_action_clear),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (result != null) {
                    val outcomeLabel = when (result.outcome) {
                        RouteOutcome.Vpn -> stringResource(R.string.routing_checker_outcome_vpn)
                        RouteOutcome.Direct -> stringResource(R.string.routing_checker_outcome_direct)
                        RouteOutcome.BlockedIpv6 -> stringResource(R.string.routing_checker_outcome_blocked_ipv6)
                        RouteOutcome.MayBeBlockedLockdown -> stringResource(R.string.routing_checker_outcome_lockdown)
                        RouteOutcome.NeedsDnsResult -> stringResource(R.string.routing_checker_outcome_needs_dns)
                        RouteOutcome.RuleDataUnavailable -> stringResource(R.string.routing_checker_outcome_unavailable)
                        RouteOutcome.Unknown -> stringResource(R.string.routing_checker_outcome_unknown)
                    }
                    val badgeColor = when (result.outcome) {
                        RouteOutcome.Vpn -> colorScheme.primaryContainer
                        RouteOutcome.Direct -> colorScheme.secondaryContainer
                        RouteOutcome.BlockedIpv6,
                        RouteOutcome.MayBeBlockedLockdown -> colorScheme.errorContainer
                        RouteOutcome.NeedsDnsResult,
                        RouteOutcome.RuleDataUnavailable,
                        RouteOutcome.Unknown -> colorScheme.surfaceContainerHighest
                    }
                    val badgeTextColor = when (result.outcome) {
                        RouteOutcome.Vpn -> colorScheme.onPrimaryContainer
                        RouteOutcome.Direct -> colorScheme.onSecondaryContainer
                        RouteOutcome.BlockedIpv6,
                        RouteOutcome.MayBeBlockedLockdown -> colorScheme.onErrorContainer
                        RouteOutcome.NeedsDnsResult,
                        RouteOutcome.RuleDataUnavailable,
                        RouteOutcome.Unknown -> colorScheme.onSurface
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = badgeColor,
                        contentColor = badgeTextColor,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.medium),
                            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                        ) {
                            Text(
                                text = stringResource(R.string.routing_checker_expected_path, outcomeLabel),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                            Text(
                                text = result.detail,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteCheckAppKind.label(): String = stringResource(
    when (this) {
        RouteCheckAppKind.OtherApp -> R.string.routing_checker_app_any
        RouteCheckAppKind.Bedlam -> R.string.routing_checker_app_bedlam
        RouteCheckAppKind.SelectedApp -> R.string.routing_checker_app_selected
        RouteCheckAppKind.UnselectedApp -> R.string.routing_checker_app_unselected
    }
)
