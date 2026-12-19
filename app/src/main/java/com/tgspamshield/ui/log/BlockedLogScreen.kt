package com.tgspamshield.ui.log

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EVENT_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm", Locale.getDefault())

@Composable
fun BlockedLogRoute(
    viewModel: BlockedLogViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BlockedLogContent(
        uiState = uiState,
        onRequestClearLog = viewModel::requestClearLog,
        onDismissClearLogDialog = viewModel::dismissClearLogDialog,
        onConfirmClearLog = viewModel::confirmClearLog,
        onUnblockAndAllow = viewModel::unblockAndAllow,
        onDismissError = viewModel::dismissError,
        onSelectFilter = viewModel::selectFilter,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedLogContent(
    uiState: BlockedLogUiState,
    onRequestClearLog: () -> Unit,
    onDismissClearLogDialog: () -> Unit,
    onConfirmClearLog: () -> Unit,
    onUnblockAndAllow: (BlockedEvent) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectFilter: (BlockedLogFilter) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Blocked Log") },
            actions = {
                TextButton(
                    onClick = onRequestClearLog,
                    enabled = uiState.events.isNotEmpty(),
                    modifier = Modifier.testTag("clear_log_button"),
                ) {
                    Text("Clear Log")
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BlockedLogFilter.entries.forEach { filter ->
                val (label, tag) = when (filter) {
                    BlockedLogFilter.ALL -> "All" to "chip_blocked_filter_all"
                    BlockedLogFilter.TELEGRAM -> "Telegram" to "chip_blocked_filter_telegram"
                    BlockedLogFilter.SMS -> "SMS" to "chip_blocked_filter_sms"
                }
                FilterChip(
                    selected = uiState.selectedFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(label) },
                    modifier = Modifier.testTag(tag),
                )
            }
        }

        if (uiState.errorMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissError) {
                        Text("Dismiss")
                    }
                }
            }
        }

        if (uiState.filteredEvents.isEmpty()) {
            BlockedLogEmptyState(
                hasAnyEvents = uiState.events.isNotEmpty(),
                selectedFilter = uiState.selectedFilter,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = uiState.filteredEvents,
                    key = { it.id },
                ) { event ->
                    BlockedEventCard(
                        event = event,
                        isUnblocking = event.id in uiState.unblockingEventIds,
                        onUnblockAndAllow = { onUnblockAndAllow(event) },
                    )
                }
            }
        }
    }

    if (uiState.showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissClearLogDialog,
            title = { Text("Clear Blocked Log?") },
            text = {
                Text("This will permanently remove all logged entries from this device.")
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmClearLog,
                    modifier = Modifier.testTag("confirm_clear_log_button"),
                ) {
                    Text("Confirm Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissClearLogDialog) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun BlockedLogEmptyState(
    hasAnyEvents: Boolean,
    selectedFilter: BlockedLogFilter,
    modifier: Modifier = Modifier,
) {
    val (title, subtitle) = if (!hasAnyEvents) {
        "No blocked messages yet" to
            "Caught spam DMs and stranger group invites will appear here."
    } else {
        when (selectedFilter) {
            BlockedLogFilter.ALL -> {
                "No blocked messages yet" to
                    "Caught spam DMs and stranger group invites will appear here."
            }
            BlockedLogFilter.TELEGRAM -> {
                "No blocked Telegram messages" to
                    "Caught Telegram spam DMs and stranger group invites will appear here."
            }
            BlockedLogFilter.SMS -> {
                "No blocked SMS messages" to
                    "Caught spam SMS messages will appear here."
            }
        }
    }

    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BlockedEventCard(
    event: BlockedEvent,
    isUnblocking: Boolean,
    onUnblockAndAllow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formattedTime = formatEventTimestamp(event.createdAtEpochMs)
    val contentLine = when (event.eventType) {
        EventType.STRANGER_DM -> event.messageSnippet.ifBlank { "[Media]" }
        EventType.STRANGER_GROUP -> "Group: ${event.chatTitle?.takeIf { it.isNotBlank() } ?: "Unknown Group"}"
        EventType.SMS_SPAM -> event.messageSnippet.ifBlank { "[Empty SMS]" }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = event.senderDisplayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!event.senderUsername.isNullOrBlank()) {
                        Text(
                            text = "@${event.senderUsername.removePrefix("@")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SourceBadge(
                        eventType = event.eventType,
                        modifier = Modifier.testTag("source_badge_${event.id}"),
                    )
                    ActionBadge(actionTaken = event.actionTaken)
                }
            }

            Text(
                text = contentLine,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (event.unblocked) {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.testTag("unblock_button_${event.id}"),
                    ) {
                        Text("Allowed")
                    }
                } else {
                    OutlinedButton(
                        onClick = onUnblockAndAllow,
                        enabled = !isUnblocking,
                        modifier = Modifier.testTag("unblock_button_${event.id}"),
                    ) {
                        if (isUnblocking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Unblock & Allow")
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceBadge(
    eventType: EventType,
    modifier: Modifier = Modifier,
) {
    val (label, containerColor, contentColor) = when (eventType) {
        EventType.STRANGER_DM,
        EventType.STRANGER_GROUP -> Triple(
            "Telegram",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        EventType.SMS_SPAM -> Triple(
            "SMS",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ActionBadge(
    actionTaken: ActionTaken,
    modifier: Modifier = Modifier,
) {
    val (label, containerColor, contentColor) = when (actionTaken) {
        ActionTaken.BLOCKED_AND_DELETED -> Triple(
            "Blocked & Deleted",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        ActionTaken.ARCHIVED_AND_MUTED -> Triple(
            "Archived & Muted",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        ActionTaken.LEFT_GROUP -> Triple(
            "Left Group",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        ActionTaken.SHADOW_WOULD_BLOCK -> Triple(
            "Shadow: Would Block",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        ActionTaken.SHADOW_WOULD_LEAVE_GROUP -> Triple(
            "Shadow: Would Leave",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        ActionTaken.SMS_DELETED -> Triple(
            "SMS Deleted",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        ActionTaken.SMS_MUTED -> Triple(
            "SMS Muted",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        ActionTaken.SMS_DELETED_AND_MUTED -> Triple(
            "SMS Deleted & Muted",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun formatEventTimestamp(epochMs: Long): String {
    return EVENT_TIMESTAMP_FORMATTER
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMs))
}
