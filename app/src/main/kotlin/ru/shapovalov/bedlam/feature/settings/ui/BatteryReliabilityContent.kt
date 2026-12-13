package ru.shapovalov.bedlam.feature.settings.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.power.PowerSettingsLauncher
import ru.shapovalov.bedlam.core.power.domain.PowerReliabilityRules
import ru.shapovalov.bedlam.core.power.domain.model.AlwaysOnVpnState
import ru.shapovalov.bedlam.core.power.domain.model.NotificationPermissionState
import ru.shapovalov.bedlam.core.power.domain.model.PowerReliabilitySnapshot
import ru.shapovalov.bedlam.core.power.domain.model.PowerRiskLevel
import ru.shapovalov.bedlam.core.power.domain.model.StandbyBucket
import ru.shapovalov.bedlam.ui.theme.extendedColors
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BatteryReliabilityContent(
    snapshot: PowerReliabilitySnapshot?,
    confirmedFingerprint: String?,
    onMarkConfirmed: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNotificationPermissionRequested: () -> Unit = {},
) {
    val context = LocalContext.current
    val confirmed = snapshot != null && confirmedFingerprint == snapshot.buildFingerprint
    val spacing = MaterialTheme.spacing
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        onNotificationPermissionRequested()
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_reliability_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        if (snapshot == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularWavyProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
            contentPadding = PaddingValues(
                start = spacing.large,
                end = spacing.large,
                top = spacing.small,
                bottom = spacing.small + padding.calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.large),
        ) {
            item(key = "hero", contentType = "hero") {
                ReliabilityHero(
                    snapshot = snapshot,
                    confirmedFingerprint = confirmedFingerprint,
                    modifier = Modifier.animateItem(),
                )
            }

            item(key = "checklist", contentType = "checklist") {
                ChecklistSection(
                    snapshot = snapshot,
                    confirmed = confirmed,
                    onOpenBatteryOptimization = {
                        PowerSettingsLauncher.openBatteryOptimization(context)
                    },
                    onOpenAppInfo = { PowerSettingsLauncher.openAppInfo(context) },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            PowerSettingsLauncher.openNotificationSettings(context)
                        }
                    },
                    onOpenNotifications = {
                        PowerSettingsLauncher.openNotificationSettings(context)
                    },
                    onOpenVpnSettings = { PowerSettingsLauncher.openVpnSettings(context) },
                    modifier = Modifier.animateItem(),
                )
            }

            item(key = "vendor", contentType = "vendor") {
                VendorGuideCard(
                    snapshot = snapshot,
                    confirmed = confirmed,
                    onOpenAppInfo = { PowerSettingsLauncher.openAppInfo(context) },
                    onOpenVendorManager = {
                        PowerSettingsLauncher.openVendorPowerManager(context, snapshot.vendor)
                    },
                    onConfirm = {
                        onMarkConfirmed(snapshot.buildFingerprint)
                    },
                    modifier = Modifier.animateItem(),
                )
            }

            item(key = "explain", contentType = "explain") {
                ExplanationNote(modifier = Modifier.animateItem())
            }

            item(key = "trailing-space", contentType = "trailing-space") {
                Spacer(Modifier.height(spacing.small))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReliabilityHero(
    snapshot: PowerReliabilitySnapshot,
    confirmedFingerprint: String?,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val outstandingRisk = PowerReliabilityRules.outstandingRiskLevel(snapshot, confirmedFingerprint)
    val vendorConfirmed = confirmedFingerprint == snapshot.buildFingerprint &&
        snapshot.vendor.needsManualBackgroundAccess
    val backgroundRestricted = snapshot.isBackgroundRestricted()
    val title = when (outstandingRisk) {
        PowerRiskLevel.High -> if (backgroundRestricted) {
            stringResource(R.string.settings_reliability_hero_restricted_title)
        } else {
            stringResource(R.string.settings_reliability_hero_high_title, snapshot.vendor.displayName)
        }

        PowerRiskLevel.Medium -> stringResource(R.string.settings_reliability_hero_medium_title)
        PowerRiskLevel.Low -> stringResource(R.string.settings_reliability_hero_low_title)
    }
    val body = when (outstandingRisk) {
        PowerRiskLevel.High -> if (backgroundRestricted) {
            stringResource(R.string.settings_reliability_hero_restricted_body)
        } else {
            stringResource(R.string.settings_reliability_hero_high_body)
        }

        PowerRiskLevel.Medium ->
            stringResource(R.string.settings_reliability_hero_medium_body, snapshot.vendor.displayName)

        PowerRiskLevel.Low -> if (vendorConfirmed) {
            stringResource(R.string.settings_reliability_hero_confirmed_body, snapshot.vendor.displayName)
        } else {
            stringResource(R.string.settings_reliability_hero_low_body, snapshot.vendor.displayName)
        }
    }
    val heroTone = when (outstandingRisk) {
        PowerRiskLevel.High -> CheckTone.Error
        PowerRiskLevel.Medium -> CheckTone.Warning
        PowerRiskLevel.Low -> CheckTone.Good
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ReliabilityCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.large),
            horizontalArrangement = Arrangement.spacedBy(spacing.medium),
            verticalAlignment = Alignment.Top,
        ) {
            ToneIconBadge(
                tone = heroTone,
                containerSize = HeroBadgeSize,
                iconSize = HeroBadgeIconSize,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class CheckItemData(
    val title: String,
    val status: String,
    val detail: String,
    val tone: CheckTone,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val externalAction: Boolean = true,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChecklistSection(
    snapshot: PowerReliabilitySnapshot,
    confirmed: Boolean,
    onOpenBatteryOptimization: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenVpnSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val items = listOf(
        CheckItemData(
            title = stringResource(R.string.settings_reliability_check_battery_title),
            status = stringResource(
                if (snapshot.batteryUnrestricted) {
                    R.string.settings_reliability_status_unrestricted
                } else {
                    R.string.settings_reliability_status_needs_action
                },
            ),
            detail = stringResource(R.string.settings_reliability_check_battery_body),
            tone = if (snapshot.batteryUnrestricted) CheckTone.Good else CheckTone.Warning,
            actionLabel = if (snapshot.batteryUnrestricted) {
                null
            } else {
                stringResource(R.string.settings_reliability_action_allow)
            },
            onAction = if (snapshot.batteryUnrestricted) null else onOpenBatteryOptimization,
        ),
        CheckItemData(
            title = stringResource(R.string.settings_reliability_check_vendor_title),
            status = stringResource(
                when {
                    !snapshot.vendor.needsManualBackgroundAccess ->
                        R.string.settings_reliability_status_not_needed

                    confirmed -> R.string.settings_reliability_status_marked_done
                    else -> R.string.settings_reliability_status_review
                },
            ),
            detail = stringResource(
                if (snapshot.vendor.needsManualBackgroundAccess) {
                    R.string.settings_reliability_check_vendor_body_risky
                } else {
                    R.string.settings_reliability_check_vendor_body_normal
                },
                snapshot.vendor.displayName,
            ),
            tone = when {
                !snapshot.vendor.needsManualBackgroundAccess || confirmed -> CheckTone.Good
                snapshot.vendor.defaultRisk == PowerRiskLevel.High -> CheckTone.Error
                else -> CheckTone.Warning
            },
            actionLabel = if (snapshot.vendor.needsManualBackgroundAccess) {
                stringResource(R.string.settings_reliability_action_app_info)
            } else {
                null
            },
            onAction = if (snapshot.vendor.needsManualBackgroundAccess) onOpenAppInfo else null,
        ),
        CheckItemData(
            title = stringResource(R.string.settings_reliability_check_restricted_title),
            status = stringResource(
                if (snapshot.isBackgroundRestricted()) {
                    R.string.settings_reliability_status_restricted
                } else {
                    R.string.settings_reliability_status_allowed
                },
            ),
            detail = stringResource(
                R.string.settings_reliability_check_restricted_body,
                stringResource(snapshot.standbyBucket.labelRes()),
            ),
            tone = if (snapshot.isBackgroundRestricted()) CheckTone.Error else CheckTone.Good,
            actionLabel = if (snapshot.isBackgroundRestricted()) {
                stringResource(R.string.settings_reliability_action_app_info)
            } else {
                null
            },
            onAction = if (snapshot.isBackgroundRestricted()) onOpenAppInfo else null,
        ),
        CheckItemData(
            title = stringResource(R.string.settings_reliability_check_notifications_title),
            status = stringResource(
                when (snapshot.notificationPermissionState) {
                    NotificationPermissionState.Allowed -> R.string.settings_reliability_status_allowed
                    NotificationPermissionState.NotRequested ->
                        R.string.settings_reliability_status_not_requested

                    NotificationPermissionState.Denied -> R.string.settings_reliability_status_denied
                },
            ),
            detail = stringResource(R.string.settings_reliability_check_notifications_body),
            tone = when (snapshot.notificationPermissionState) {
                NotificationPermissionState.Allowed -> CheckTone.Good
                NotificationPermissionState.NotRequested -> CheckTone.Warning
                NotificationPermissionState.Denied -> CheckTone.Warning
            },
            actionLabel = when (snapshot.notificationPermissionState) {
                NotificationPermissionState.Allowed -> null
                NotificationPermissionState.NotRequested ->
                    stringResource(R.string.settings_reliability_action_request_notifications)

                NotificationPermissionState.Denied ->
                    stringResource(R.string.settings_reliability_action_notifications)
            },
            onAction = when (snapshot.notificationPermissionState) {
                NotificationPermissionState.Allowed -> null
                NotificationPermissionState.NotRequested -> onRequestNotifications
                NotificationPermissionState.Denied -> onOpenNotifications
            },
            externalAction = snapshot.notificationPermissionState != NotificationPermissionState.NotRequested ||
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU,
        ),
        CheckItemData(
            title = stringResource(R.string.settings_reliability_check_always_on_title),
            status = stringResource(snapshot.alwaysOnVpnState.labelRes()),
            detail = stringResource(R.string.settings_reliability_check_always_on_body),
            tone = when (snapshot.alwaysOnVpnState) {
                AlwaysOnVpnState.Enabled,
                AlwaysOnVpnState.EnabledWithLockdown -> CheckTone.Good

                AlwaysOnVpnState.OtherVpn -> CheckTone.Warning
                AlwaysOnVpnState.Disabled,
                AlwaysOnVpnState.Unknown -> CheckTone.Info
            },
            actionLabel = stringResource(R.string.settings_reliability_action_vpn_settings),
            onAction = onOpenVpnSettings,
        ),
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_reliability_checklist_title),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = spacing.xSmall, bottom = spacing.small)
                .semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedItemGap)) {
            items.forEachIndexed { index, item ->
                CheckRow(
                    item = item,
                    isFirst = index == 0,
                    isLast = index == items.lastIndex,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckRow(
    item: CheckItemData,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val topRadius = if (isFirst) ReliabilityCardRadius else SegmentedInnerRadius
    val bottomRadius = if (isLast) ReliabilityCardRadius else SegmentedInnerRadius
    val statusColor = item.tone.textColor()
    val trailingColor = when (item.tone) {
        CheckTone.Warning, CheckTone.Error -> statusColor
        CheckTone.Good, CheckTone.Info -> colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            topStart = topRadius,
            topEnd = topRadius,
            bottomStart = bottomRadius,
            bottomEnd = bottomRadius,
        ),
        color = colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (item.onAction != null) {
                        Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = item.actionLabel,
                            onClick = item.onAction,
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToneIconBadge(
                tone = item.tone,
                containerSize = CheckBadgeSize,
                iconSize = CheckBadgeIconSize,
            )
            Spacer(Modifier.width(spacing.large))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(RowSubtitleGap),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                color = statusColor,
                                fontWeight = FontWeight.Medium,
                            )
                        ) {
                            append(item.status)
                        }
                        append(STATUS_DETAIL_SEPARATOR)
                        append(item.detail)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            if (item.onAction != null) {
                Spacer(Modifier.width(spacing.small))
                Icon(
                    painter = painterResource(
                        if (item.externalAction) {
                            R.drawable.ic_open_in_new
                        } else {
                            R.drawable.ic_keyboard_arrow_right
                        }
                    ),
                    contentDescription = null,
                    tint = trailingColor,
                    modifier = Modifier.size(TrailingOpenIconSize),
                )
            }
        }
    }
}

@Composable
private fun ToneIconBadge(
    tone: CheckTone,
    containerSize: Dp,
    iconSize: Dp,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MaterialTheme.extendedColors
    val container: Color
    val content: Color
    val iconRes: Int
    when (tone) {
        CheckTone.Good -> {
            container = extended.statusGood.copy(alpha = StatusGoodAlpha)
            content = extended.statusGood
            iconRes = R.drawable.ic_check
        }

        CheckTone.Info -> {
            container = colors.surfaceContainerHighest
            content = colors.onSurfaceVariant
            iconRes = R.drawable.ic_remove
        }

        CheckTone.Warning -> {
            container = extended.statusWarning.copy(alpha = StatusWarningAlpha)
            content = extended.statusWarning
            iconRes = R.drawable.ic_priority_high
        }

        CheckTone.Error -> {
            container = colors.errorContainer
            content = colors.onErrorContainer
            iconRes = R.drawable.ic_priority_high
        }
    }
    Box(
        modifier = Modifier
            .size(containerSize)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun CheckTone.textColor(): Color = when (this) {
    CheckTone.Good -> MaterialTheme.extendedColors.statusGood
    CheckTone.Info -> MaterialTheme.colorScheme.onSurfaceVariant
    CheckTone.Warning -> MaterialTheme.extendedColors.statusWarning
    CheckTone.Error -> MaterialTheme.colorScheme.error
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VendorGuideCard(
    snapshot: PowerReliabilitySnapshot,
    confirmed: Boolean,
    onOpenAppInfo: () -> Unit,
    onOpenVendorManager: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val guide = snapshot.vendor.guide()
    val steps = stringArrayResource(guide.stepsArrayRes)
    val requiresManualAction = snapshot.vendor.needsManualBackgroundAccess

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ReliabilityCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(spacing.large)) {
            Text(
                text = stringResource(guide.titleRes, snapshot.vendor.displayName),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.xSmall))
            Text(
                text = stringResource(guide.bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.large))
            steps.forEachIndexed { index, step ->
                StepRow(index = index + 1, text = step)
                if (index != steps.lastIndex) Spacer(Modifier.height(spacing.medium))
            }
            Spacer(Modifier.height(spacing.large))
            if (requiresManualAction && !confirmed) {
                Button(onClick = onOpenAppInfo, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_reliability_action_app_info))
                    Spacer(Modifier.width(spacing.small))
                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_new),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonIconSize),
                    )
                }
            } else {
                FilledTonalButton(onClick = onOpenAppInfo, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_reliability_action_app_info))
                    Spacer(Modifier.width(spacing.small))
                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_new),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonIconSize),
                    )
                }
            }
            if (snapshot.vendor.needsAutostart) {
                Spacer(Modifier.height(spacing.small))
                FilledTonalButton(
                    onClick = onOpenVendorManager,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_reliability_action_vendor_manager))
                    Spacer(Modifier.width(spacing.small))
                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_new),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonIconSize),
                    )
                }
            }
            if (requiresManualAction) {
                Spacer(Modifier.height(spacing.small))
                OutlinedButton(
                    onClick = onConfirm,
                    enabled = !confirmed,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (confirmed) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonIconSize),
                        )
                        Spacer(Modifier.width(spacing.small))
                    }
                    Text(
                        stringResource(
                            if (confirmed) {
                                R.string.settings_reliability_action_marked_done
                            } else {
                                R.string.settings_reliability_action_mark_done
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ExplanationNote(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.xSmall),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_info_i),
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = ExplanationIconTopPadding)
                .size(ExplanationIconSize),
        )
        Spacer(Modifier.width(spacing.small))
        Column(verticalArrangement = Arrangement.spacedBy(ExplanationGap)) {
            Text(
                text = stringResource(R.string.settings_reliability_explain_title),
                style = MaterialTheme.typography.labelLarge,
                color = colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.settings_reliability_explain_body),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepRow(index: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            modifier = Modifier.defaultMinSize(minWidth = StepBadgeSize, minHeight = StepBadgeSize),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.width(MaterialTheme.spacing.medium))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun PowerReliabilitySnapshot.isBackgroundRestricted(): Boolean =
    backgroundRestricted || standbyBucket == StandbyBucket.Restricted

private const val STATUS_DETAIL_SEPARATOR = " · "
private val ReliabilityCardRadius = 20.dp
private val ReliabilityCardShape = RoundedCornerShape(ReliabilityCardRadius)
private val SegmentedInnerRadius = 4.dp
private val SegmentedItemGap = 2.dp
private val CheckBadgeSize = 36.dp
private val CheckBadgeIconSize = 18.dp
private val HeroBadgeSize = 40.dp
private val HeroBadgeIconSize = 22.dp
private val TrailingOpenIconSize = 18.dp
private val RowSubtitleGap = 2.dp
private val StepBadgeSize = 26.dp
private val ButtonIconSize = 18.dp
private val ExplanationIconSize = 16.dp
private val ExplanationIconTopPadding = 2.dp
private val ExplanationGap = 2.dp
private const val StatusGoodAlpha = 0.14f
private const val StatusWarningAlpha = 0.16f
