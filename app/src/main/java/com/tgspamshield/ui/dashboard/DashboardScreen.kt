package com.tgspamshield.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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

@Composable
fun DashboardRoute(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
    isBatteryExemptOverride: Boolean? = null,
    onFixBatteryOptimizationOverride: (() -> Unit)? = null,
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

    DashboardContent(
        uiState = uiState,
        isBatteryExempt = isBatteryExempt,
        onFixBatteryOptimization = onFixBatteryOptimization,
        onProtectionEnabledChange = viewModel::setProtectionEnabled,
        onEnforcementModeSelect = viewModel::setEnforcementMode,
        modifier = modifier,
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
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "TG Spam Shield",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        ConnectionStatusPill(
            status = uiState.status,
            statusLabel = uiState.statusLabel,
        )

        if (!isBatteryExempt) {
            BatteryOptimizationWarningBanner(
                onFixClick = onFixBatteryOptimization,
            )
        }

        MasterProtectionCard(
            protectionEnabled = uiState.protectionEnabled,
            onProtectionEnabledChange = onProtectionEnabledChange,
        )

        EnforcementModeCard(
            selectedMode = uiState.enforcementMode,
            onModeSelected = onEnforcementModeSelect,
        )

        QuickStatsCard(
            weeklyBlockedCount = uiState.weeklyBlockedCount,
            totalBlockedCount = uiState.totalBlockedCount,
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
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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
                style = MaterialTheme.typography.labelLarge,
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

@Composable
private fun MasterProtectionCard(
    protectionEnabled: Boolean,
    onProtectionEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (protectionEnabled) {
                        "Actively filtering stranger DMs and group invites."
                    } else {
                        "Filtering is paused until turned back on."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = protectionEnabled,
                onCheckedChange = onProtectionEnabledChange,
                modifier = Modifier.testTag("dashboard_master_switch"),
            )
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
private fun EnforcementModeCard(
    selectedMode: EnforcementMode,
    onModeSelected: (EnforcementMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Enforcement Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            enforcementModeOptions.forEach { option ->
                val isSelected = selectedMode == option.mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(option.testTag)
                        .selectable(
                            selected = isSelected,
                            onClick = { onModeSelected(option.mode) },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 8.dp, horizontal = 4.dp),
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
    }
}

@Composable
private fun QuickStatsCard(
    weeklyBlockedCount: Int,
    totalBlockedCount: Int,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Protection Summary",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatTile(
                    label = "Blocked this week",
                    count = weeklyBlockedCount,
                    countTag = "stats_weekly_count",
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Total blocked",
                    count = totalBlockedCount,
                    countTag = "stats_total_count",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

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
