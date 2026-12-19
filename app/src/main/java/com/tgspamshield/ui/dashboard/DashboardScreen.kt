package com.tgspamshield.ui.dashboard

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.service.BatteryOptimizationHelper
import com.tgspamshield.sms.DefaultSmsRoleHelper

private val TELEGRAM_BADGE_BG = Color(0xFF38BDF8)
private val TELEGRAM_BADGE_TEXT = Color(0xFF0F172A)
private val SMS_BADGE_BG = Color(0xFF10B981)
private val SMS_BADGE_TEXT = Color(0xFF052E16)

@Composable
fun DashboardRoute(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
    isBatteryExemptOverride: Boolean? = null,
    onFixBatteryOptimizationOverride: (() -> Unit)? = null,
    isDefaultSmsAppOverride: Boolean? = null,
    onRequestDefaultSmsAppOverride: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var measuredBatteryExempt by remember(context) {
        mutableStateOf(
            isBatteryExemptOverride
                ?: BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context),
        )
    }

    if (isBatteryExemptOverride == null) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            measuredBatteryExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
        }
    }

    val isBatteryExempt = isBatteryExemptOverride ?: measuredBatteryExempt
    val onFixBatteryOptimization: () -> Unit = onFixBatteryOptimizationOverride ?: {
        BatteryOptimizationHelper.requestExemption(context)
    }

    var measuredDefaultSmsApp by remember(context) {
        mutableStateOf(
            isDefaultSmsAppOverride ?: DefaultSmsRoleHelper.isDefaultSmsApp(context),
        )
    }

    if (isDefaultSmsAppOverride == null) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            measuredDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
        }
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        measuredDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
    }

    val isDefaultSmsApp = isDefaultSmsAppOverride ?: measuredDefaultSmsApp
    val onRequestDefaultSmsApp: () -> Unit = onRequestDefaultSmsAppOverride ?: {
        val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
        if (intent != null) {
            runCatching { defaultSmsLauncher.launch(intent) }
        } else {
            measuredDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
        }
    }

    DashboardContent(
        uiState = uiState,
        isBatteryExempt = isBatteryExempt,
        onFixBatteryOptimization = onFixBatteryOptimization,
        onProtectionEnabledChange = viewModel::setProtectionEnabled,
        onEnforcementModeSelect = viewModel::setEnforcementMode,
        modifier = modifier,
        isDefaultSmsApp = isDefaultSmsApp,
        onRequestDefaultSmsApp = onRequestDefaultSmsApp,
        onSmsProtectionEnabledChange = viewModel::setSmsProtectionEnabled,
    )
}

@Composable
fun DashboardContent(
    uiState: DashboardUiState,
    isBatteryExempt: Boolean,
    onFixBatteryOptimization: () -> Unit,
    onProtectionEnabledChange: (Boolean) -> Unit,
    onEnforcementModeSelect: (EnforcementMode) -> Unit,
    modifier: Modifier = Modifier,
    isDefaultSmsApp: Boolean = false,
    onRequestDefaultSmsApp: () -> Unit = {},
    onSmsProtectionEnabledChange: (Boolean) -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "SignalGuard",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        if (!isBatteryExempt) {
            BatteryOptimizationWarningBanner(
                onFixClick = onFixBatteryOptimization,
            )
        }

        TelegramProtectionCard(
            uiState = uiState,
            onProtectionEnabledChange = onProtectionEnabledChange,
            onEnforcementModeSelect = onEnforcementModeSelect,
        )

        SmsProtectionCard(
            uiState = uiState,
            isDefaultSmsApp = isDefaultSmsApp,
            onRequestDefaultSmsApp = onRequestDefaultSmsApp,
            onSmsProtectionEnabledChange = onSmsProtectionEnabledChange,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramProtectionCard(
    uiState: DashboardUiState,
    onProtectionEnabledChange: (Boolean) -> Unit,
    onEnforcementModeSelect: (EnforcementMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_telegram_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Telegram Protection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ChannelBadge(
                        label = "Telegram",
                        containerColor = TELEGRAM_BADGE_BG,
                        contentColor = TELEGRAM_BADGE_TEXT,
                    )
                }
                ConnectionStatusPill(
                    status = uiState.status,
                    statusLabel = uiState.statusLabel,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Text(
                        text = "Spam Protection",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (uiState.protectionEnabled) {
                            "Actively filtering stranger DMs and group invites."
                        } else {
                            "Filtering is paused until turned back on."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = uiState.protectionEnabled,
                    onCheckedChange = onProtectionEnabledChange,
                    modifier = Modifier.testTag("dashboard_master_switch"),
                )
            }

            HorizontalDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Enforcement Mode",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )

                enforcementModeOptions.forEach { option ->
                    val isSelected = uiState.enforcementMode == option.mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(option.testTag)
                            .selectable(
                                selected = isSelected,
                                onClick = { onEnforcementModeSelect(option.mode) },
                                role = Role.RadioButton,
                            )
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = option.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatTile(
                    label = "This week",
                    count = uiState.telegramBlockedThisWeek,
                    countTag = "stats_weekly_count",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Total blocked",
                    count = uiState.telegramBlockedTotal,
                    countTag = "stats_total_count",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsProtectionCard(
    uiState: DashboardUiState,
    isDefaultSmsApp: Boolean,
    onRequestDefaultSmsApp: () -> Unit,
    onSmsProtectionEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_sms_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "SMS Protection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ChannelBadge(
                        label = "SMS",
                        containerColor = SMS_BADGE_BG,
                        contentColor = SMS_BADGE_TEXT,
                    )
                }
                DefaultSmsStatusPill(
                    isDefaultSmsApp = isDefaultSmsApp,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }

            if (!isDefaultSmsApp) {
                Button(
                    onClick = onRequestDefaultSmsApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_set_default_sms_button"),
                ) {
                    Text(text = "Set as Default SMS App")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Text(
                        text = "SMS Spam Filtering",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (uiState.smsProtectionEnabled) {
                            "Filtering incoming texts with your rules and blocklist."
                        } else {
                            "SMS filtering is paused until turned back on."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = uiState.smsProtectionEnabled,
                    onCheckedChange = onSmsProtectionEnabledChange,
                    modifier = Modifier.testTag("dashboard_sms_switch"),
                )
            }

            Text(
                text = "${uiState.activeSmsRuleCount} active rules",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("dashboard_sms_rule_count"),
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatTile(
                    label = "This week",
                    count = uiState.smsBlockedThisWeek,
                    countTag = "stats_sms_weekly_count",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Total blocked",
                    count = uiState.smsBlockedTotal,
                    countTag = "stats_sms_total_count",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChannelBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ConnectionStatusPill(
    status: DashboardProtectionStatus,
    statusLabel: String,
    modifier: Modifier = Modifier,
) {
    val (containerColor, contentColor) = when (status) {
        DashboardProtectionStatus.CONNECTED_PROTECTING ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        DashboardProtectionStatus.SHADOW_MODE_ACTIVE ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        DashboardProtectionStatus.RECONNECTING ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        DashboardProtectionStatus.PAUSED ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        modifier = modifier.testTag("dashboard_status_pill"),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color = contentColor, shape = CircleShape),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun DefaultSmsStatusPill(
    isDefaultSmsApp: Boolean,
    modifier: Modifier = Modifier,
) {
    val (containerColor, contentColor) = if (isDefaultSmsApp) {
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        modifier = modifier.testTag("dashboard_sms_status_pill"),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color = contentColor, shape = CircleShape),
            )
            Text(
                text = if (isDefaultSmsApp) "Active Default SMS" else "Not Default SMS",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun BatteryOptimizationWarningBanner(
    onFixClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_battery_banner"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Battery optimization warning",
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Background protection at risk",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Android battery optimization may pause spam protection in the background.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = onFixClick,
                modifier = Modifier.testTag("dashboard_battery_fix_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("Fix")
            }
        }
    }
}

private data class EnforcementModeOption(
    val mode: EnforcementMode,
    val title: String,
    val description: String,
    val testTag: String,
)

private val enforcementModeOptions = listOf(
    EnforcementModeOption(
        mode = EnforcementMode.BLOCK_AND_DELETE,
        title = "Block & Delete",
        description = "Blocks the sender and deletes the chat locally.",
        testTag = "mode_block_and_delete",
    ),
    EnforcementModeOption(
        mode = EnforcementMode.ARCHIVE_AND_MUTE,
        title = "Archive & Mute",
        description = "Silently mutes notifications and moves chat to Archive.",
        testTag = "mode_archive_and_mute",
    ),
    EnforcementModeOption(
        mode = EnforcementMode.SHADOW,
        title = "Shadow Mode",
        description = "Dry-run only: logs caught messages without taking action.",
        testTag = "mode_shadow",
    ),
)

@Composable
private fun StatTile(
    label: String,
    count: Int,
    countTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag(countTag),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
