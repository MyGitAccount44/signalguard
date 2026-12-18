package com.tgspamshield.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsFilterDecision
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType

@Composable
fun SmsRulesRoute(
    viewModel: SmsRulesViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SmsRulesContent(
        uiState = uiState,
        validatePattern = viewModel::validatePattern,
        onBack = onBack,
        onSaveRule = viewModel::saveRule,
        onSetRuleEnabled = viewModel::setRuleEnabled,
        onDeleteRule = viewModel::deleteRule,
        onSampleMessageChange = viewModel::onSampleMessageChange,
        onDismissError = viewModel::dismissError,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsRulesContent(
    uiState: SmsRulesUiState,
    validatePattern: (String, SmsMatchType) -> String?,
    onBack: () -> Unit,
    onSaveRule: (
        existingId: Long,
        pattern: String,
        matchType: SmsMatchType,
        action: SmsAction,
        enabled: Boolean,
    ) -> Unit,
    onSetRuleEnabled: (Long, Boolean) -> Unit,
    onDeleteRule: (Long) -> Unit,
    onSampleMessageChange: (String) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRuleDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<SmsFilterRule?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "SMS Filter Rules") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("btn_sms_rules_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingRule = null
                    showRuleDialog = true
                },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Rule",
                    )
                },
                text = { Text(text = "Add Rule") },
                modifier = Modifier.testTag("btn_add_sms_rule"),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!uiState.errorMessage.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissError) {
                            Text(text = "Dismiss")
                        }
                    }
                }
            }

            SampleMessageTesterCard(
                sampleMessage = uiState.sampleMessage,
                sampleDecision = uiState.sampleDecision,
                onSampleMessageChange = onSampleMessageChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (uiState.rules.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No SMS filter rules yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap Add Rule to filter unwanted SMS texts by keyword or regex.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = uiState.rules,
                        key = { it.id },
                    ) { rule ->
                        SmsFilterRuleCard(
                            rule = rule,
                            onToggleEnabled = { enabled -> onSetRuleEnabled(rule.id, enabled) },
                            onEdit = {
                                editingRule = rule
                                showRuleDialog = true
                            },
                            onDelete = { onDeleteRule(rule.id) },
                        )
                    }
                }
            }
        }
    }

    if (showRuleDialog) {
        SmsRuleEditorDialog(
            existingRule = editingRule,
            validatePattern = validatePattern,
            onDismiss = {
                showRuleDialog = false
                editingRule = null
            },
            onSave = { pattern, matchType, action ->
                val target = editingRule
                onSaveRule(
                    target?.id ?: 0L,
                    pattern,
                    matchType,
                    action,
                    target?.enabled ?: true,
                )
                showRuleDialog = false
                editingRule = null
            },
        )
    }
}

@Composable
private fun SampleMessageTesterCard(
    sampleMessage: String,
    sampleDecision: SmsFilterDecision?,
    onSampleMessageChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Test a sample message",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = sampleMessage,
                onValueChange = onSampleMessageChange,
                placeholder = { Text(text = "Paste a sample SMS to test...") },
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_sms_sample_message"),
            )
            if (sampleDecision != null) {
                val (resultText, containerColor, contentColor) = when (sampleDecision) {
                    is SmsFilterDecision.Allow -> Triple(
                        "Allowed",
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    is SmsFilterDecision.Match -> Triple(
                        "Matched -> ${actionLabel(sampleDecision.action)}" +
                            sampleDecision.matchedPattern?.let { " (Rule: $it)" }.orEmpty(),
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = containerColor,
                    contentColor = contentColor,
                ) {
                    Text(
                        text = resultText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("txt_sms_sample_result"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsFilterRuleCard(
    rule: SmsFilterRule,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sms_rule_card_${rule.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = rule.pattern,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("switch_sms_rule_${rule.id}"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RuleBadge(
                        text = matchTypeLabel(rule.matchType),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    RuleBadge(
                        text = actionLabel(rule.action),
                        containerColor = when (rule.action) {
                            SmsAction.DELETE -> MaterialTheme.colorScheme.errorContainer
                            SmsAction.MUTE -> MaterialTheme.colorScheme.tertiaryContainer
                            SmsAction.DELETE_AND_MUTE -> MaterialTheme.colorScheme.errorContainer
                        },
                        contentColor = when (rule.action) {
                            SmsAction.DELETE -> MaterialTheme.colorScheme.onErrorContainer
                            SmsAction.MUTE -> MaterialTheme.colorScheme.onTertiaryContainer
                            SmsAction.DELETE_AND_MUTE -> MaterialTheme.colorScheme.onErrorContainer
                        },
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit rule",
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("btn_delete_sms_rule_${rule.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete rule",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsRuleEditorDialog(
    existingRule: SmsFilterRule?,
    validatePattern: (String, SmsMatchType) -> String?,
    onDismiss: () -> Unit,
    onSave: (pattern: String, matchType: SmsMatchType, action: SmsAction) -> Unit,
) {
    var pattern by remember(existingRule) { mutableStateOf(existingRule?.pattern.orEmpty()) }
    var matchType by remember(existingRule) {
        mutableStateOf(existingRule?.matchType ?: SmsMatchType.CONTAINS)
    }
    var action by remember(existingRule) {
        mutableStateOf(existingRule?.action ?: SmsAction.DELETE)
    }

    val validationError = validatePattern(pattern, matchType)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingRule == null) "Add SMS Filter Rule" else "Edit SMS Filter Rule",
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text(text = "Pattern") },
                    placeholder = { Text(text = "e.g. 123 Oak St or cash offer") },
                    isError = validationError != null && pattern.isNotEmpty(),
                    supportingText = if (validationError != null) {
                        {
                            Text(
                                text = validationError,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("txt_sms_rule_error"),
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_sms_rule_pattern"),
                )

                Text(
                    text = "Match Type",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = matchType == SmsMatchType.CONTAINS,
                        onClick = { matchType = SmsMatchType.CONTAINS },
                        label = { Text(text = "Contains text") },
                        modifier = Modifier.testTag("chip_match_contains"),
                    )
                    FilterChip(
                        selected = matchType == SmsMatchType.REGEX,
                        onClick = { matchType = SmsMatchType.REGEX },
                        label = { Text(text = "Regex") },
                        modifier = Modifier.testTag("chip_match_regex"),
                    )
                }

                Text(
                    text = "Action",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = action == SmsAction.DELETE,
                        onClick = { action = SmsAction.DELETE },
                        label = { Text(text = "Delete") },
                        modifier = Modifier.testTag("chip_action_delete"),
                    )
                    FilterChip(
                        selected = action == SmsAction.MUTE,
                        onClick = { action = SmsAction.MUTE },
                        label = { Text(text = "Mute") },
                        modifier = Modifier.testTag("chip_action_mute"),
                    )
                    FilterChip(
                        selected = action == SmsAction.DELETE_AND_MUTE,
                        onClick = { action = SmsAction.DELETE_AND_MUTE },
                        label = { Text(text = "Delete & Mute") },
                        modifier = Modifier.testTag("chip_action_delete_mute"),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Delete: Drop the text without notifying.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Mute: Keep silently marked as read without notifying.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Delete & Mute: Drop the text and block future messages from this sender.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(pattern, matchType, action) },
                enabled = validationError == null,
                modifier = Modifier.testTag("btn_save_sms_rule"),
            ) {
                Text(text = "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

private fun matchTypeLabel(matchType: SmsMatchType): String =
    when (matchType) {
        SmsMatchType.CONTAINS -> "Contains"
        SmsMatchType.REGEX -> "Regex"
    }

private fun actionLabel(action: SmsAction): String =
    when (action) {
        SmsAction.DELETE -> "Delete"
        SmsAction.MUTE -> "Mute"
        SmsAction.DELETE_AND_MUTE -> "Delete & Mute"
    }
