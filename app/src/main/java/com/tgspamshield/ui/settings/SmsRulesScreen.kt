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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.tgspamshield.domain.sms.normalizeSmsSenderKey
import com.tgspamshield.domain.sms.validateRegexPattern

private enum class SenderListDialogMode {
    ALLOW,
    BLOCK,
}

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
        onSampleSenderChange = viewModel::onSampleSenderChange,
        onAddAllowedSender = viewModel::addAllowedSender,
        onRemoveAllowedSender = viewModel::removeAllowedSender,
        onAddBlockedSender = viewModel::addBlockedSender,
        onRemoveBlockedSender = viewModel::removeBlockedSender,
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
    onSampleSenderChange: (String) -> Unit = {},
    onAddAllowedSender: (String) -> Unit = {},
    onRemoveAllowedSender: (String) -> Unit = {},
    onAddBlockedSender: (String) -> Unit = {},
    onRemoveBlockedSender: (String) -> Unit = {},
) {
    var showRuleDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<SmsFilterRule?>(null) }
    var senderDialogMode by remember { mutableStateOf<SenderListDialogMode?>(null) }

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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("sms_rules_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.errorMessage.isNullOrBlank()) {
                item(key = "error_banner") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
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
            }

            item(key = "rule_tester_card") {
                LiveRuleTesterCard(
                    sampleSender = uiState.sampleSender,
                    sampleMessage = uiState.sampleMessage,
                    sampleDecision = uiState.sampleDecision,
                    onSampleSenderChange = onSampleSenderChange,
                    onSampleMessageChange = onSampleMessageChange,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "sender_lists_section") {
                SmsSenderListsSection(
                    allowedSenders = uiState.smsAllowedSenders,
                    blockedSenders = uiState.smsBlockedSenders,
                    onAddAllowedClick = { senderDialogMode = SenderListDialogMode.ALLOW },
                    onRemoveAllowed = onRemoveAllowedSender,
                    onAddBlockedClick = { senderDialogMode = SenderListDialogMode.BLOCK },
                    onRemoveBlocked = onRemoveBlockedSender,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (uiState.rules.isEmpty()) {
                item(key = "empty_rules_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp, horizontal = 16.dp),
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
                }
            } else {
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

    val activeDialogMode = senderDialogMode
    if (activeDialogMode != null) {
        AddSmsSenderDialog(
            mode = activeDialogMode,
            onDismiss = { senderDialogMode = null },
            onConfirm = { entry ->
                when (activeDialogMode) {
                    SenderListDialogMode.ALLOW -> onAddAllowedSender(entry)
                    SenderListDialogMode.BLOCK -> onAddBlockedSender(entry)
                }
                senderDialogMode = null
            },
        )
    }
}

@Composable
private fun LiveRuleTesterCard(
    sampleSender: String,
    sampleMessage: String,
    sampleDecision: SmsFilterDecision?,
    onSampleSenderChange: (String) -> Unit,
    onSampleMessageChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(
        modifier = modifier.testTag("card_sms_rule_tester"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Live Rule & Regex Tester",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = sampleSender,
                onValueChange = onSampleSenderChange,
                label = { Text(text = "Sample Sender (optional)") },
                placeholder = { Text(text = "e.g. +15551234567 or MyBank") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_sms_test_sender"),
            )
            OutlinedTextField(
                value = sampleMessage,
                onValueChange = onSampleMessageChange,
                label = { Text(text = "Sample Message Body") },
                placeholder = { Text(text = "Paste a sample SMS to test...") },
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_sms_test_body"),
            )
            if (sampleDecision != null) {
                val (resultText, containerColor, contentColor) = formatTestVerdict(sampleDecision)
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
                            .testTag("text_sms_test_verdict"),
                    )
                }
            }
        }
    }
}

@Composable
private fun formatTestVerdict(
    decision: SmsFilterDecision,
): Triple<String, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> =
    when (decision) {
        is SmsFilterDecision.Allow -> {
            val label = if (decision.reason == "allowed_sender") {
                "Allowed (Always Allow)"
            } else {
                "Allowed"
            }
            Triple(
                label,
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        is SmsFilterDecision.Match -> {
            val prefix = when (decision.action) {
                SmsAction.DELETE -> "Would Delete"
                SmsAction.MUTE -> "Would Mute"
                SmsAction.DELETE_AND_MUTE -> "Would Delete & Mute"
            }
            val detail = decision.matchedPattern?.let { " (Rule: $it)" }
                ?: decision.reason.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            val containerColor = if (decision.action == SmsAction.MUTE) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
            val contentColor = if (decision.action == SmsAction.MUTE) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            }
            Triple("$prefix$detail", containerColor, contentColor)
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsSenderListsSection(
    allowedSenders: Set<String>,
    blockedSenders: Set<String>,
    onAddAllowedClick: () -> Unit,
    onRemoveAllowed: (String) -> Unit,
    onAddBlockedClick: () -> Unit,
    onRemoveBlocked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sortedAllowed = remember(allowedSenders) { allowedSenders.sorted() }
    val sortedBlocked = remember(blockedSenders) { blockedSenders.sorted() }

    OutlinedCard(
        modifier = modifier.testTag("section_sms_sender_lists"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Sender Allowlist & Blocklist",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Always Allow",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                OutlinedButton(
                    onClick = onAddAllowedClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("btn_add_allowed_sender"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Add")
                }
            }

            if (sortedAllowed.isEmpty()) {
                Text(
                    text = "No always-allowed senders",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    sortedAllowed.forEach { entry ->
                        InputChip(
                            selected = true,
                            onClick = { onRemoveAllowed(entry) },
                            label = { Text(text = entry) },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove $entry",
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("chip_allowed_sender_$entry"),
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Always Block",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                OutlinedButton(
                    onClick = onAddBlockedClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("btn_add_blocked_sender"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Add")
                }
            }

            if (sortedBlocked.isEmpty()) {
                Text(
                    text = "No always-blocked senders",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    sortedBlocked.forEach { entry ->
                        InputChip(
                            selected = false,
                            onClick = { onRemoveBlocked(entry) },
                            label = { Text(text = entry) },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove $entry",
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("chip_blocked_sender_$entry"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddSmsSenderDialog(
    mode: SenderListDialogMode,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(mode) { mutableStateOf("") }
    val normalized = normalizeSmsSenderKey(input)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when (mode) {
                    SenderListDialogMode.ALLOW -> "Always Allow Sender"
                    SenderListDialogMode.BLOCK -> "Always Block Sender"
                },
            )
        },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(text = "Phone number or sender ID") },
                placeholder = { Text(text = "e.g. +15551234567 or MyBank") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_sms_sender_entry"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(input) },
                enabled = normalized.isNotEmpty(),
                modifier = Modifier.testTag("btn_confirm_sms_sender"),
            ) {
                Text(text = "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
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

    val validationError = if (matchType == SmsMatchType.REGEX) {
        validateRegexPattern(pattern)
    } else {
        validatePattern(pattern, matchType)
    }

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
                    supportingText = if (validationError != null && pattern.isNotEmpty()) {
                        {
                            Text(
                                text = validationError,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag(
                                    if (matchType == SmsMatchType.REGEX) {
                                        "text_regex_error"
                                    } else {
                                        "txt_sms_rule_error"
                                    },
                                ),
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

