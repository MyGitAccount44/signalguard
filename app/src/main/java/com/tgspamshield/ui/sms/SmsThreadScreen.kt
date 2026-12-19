package com.tgspamshield.ui.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.sms.DefaultSmsRoleHelper
import com.tgspamshield.ui.common.ChatDateDivider
import com.tgspamshield.ui.common.FloatingComposerBar
import com.tgspamshield.ui.common.formatChatDateDivider
import com.tgspamshield.ui.common.modernBubbleShape
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MESSAGE_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

@Composable
fun SmsThreadRoute(
    viewModel: SmsThreadViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isDefaultSmsApp by remember(context) {
        mutableStateOf(DefaultSmsRoleHelper.isDefaultSmsApp(context))
    }
    var hasSendPermission by remember(context) {
        mutableStateOf(hasSendSmsPermission(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
                hasSendPermission = hasSendSmsPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    SmsThreadContent(
        uiState = uiState,
        isDefaultSmsApp = isDefaultSmsApp,
        hasSendPermission = hasSendPermission,
        onBack = onBack,
        onDraftChange = viewModel::onDraftChange,
        onSend = {
            viewModel.sendMessage(
                isDefaultSmsApp = isDefaultSmsApp,
                hasSendPermission = hasSendPermission,
            )
        },
        onDeleteThread = { viewModel.deleteThread(onDeleted = onBack) },
        onDismissError = viewModel::dismissError,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsThreadContent(
    uiState: SmsThreadUiState,
    isDefaultSmsApp: Boolean,
    hasSendPermission: Boolean,
    onBack: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onDeleteThread: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val hasDisplayName = !uiState.displayName.isNullOrBlank()
    val headerTitle = uiState.displayName?.takeIf { it.isNotBlank() }
        ?: uiState.address.ifBlank { "New Message" }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = headerTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (hasDisplayName && uiState.address.isNotBlank()) {
                            Text(
                                text = uiState.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("btn_sms_thread_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showDeleteConfirmDialog = true },
                        modifier = Modifier.testTag("btn_delete_sms_thread"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete thread",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val modeNotice = buildString {
                    append("SMS (including long multipart texts) is supported. MMS/RCS attachments are not supported.")
                    if (!hasSendPermission) {
                        append(" Grant SEND_SMS permission to send.")
                    } else if (!isDefaultSmsApp) {
                        append(" Set as Default SMS App to save sent texts.")
                    }
                }
                Text(
                    text = modeNotice,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            if (uiState.errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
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

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    uiState.isLoading && uiState.messages.isEmpty() -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }

                    uiState.messages.isEmpty() -> {
                        Text(
                            text = "No messages in this conversation yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                        )
                    }

                    else -> {
                        val zoneId = ZoneId.systemDefault()
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            itemsIndexed(
                                items = uiState.messages,
                                key = { index, message -> "${message.id}_$index" },
                            ) { index, message ->
                                val currentDate = if (message.dateEpochMs > 0L) {
                                    Instant.ofEpochMilli(message.dateEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val previousMessage = if (index > 0) uiState.messages[index - 1] else null
                                val previousDate = if (previousMessage != null && previousMessage.dateEpochMs > 0L) {
                                    Instant.ofEpochMilli(previousMessage.dateEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val showDateDivider = currentDate != null && (index == 0 || currentDate != previousDate)
                                val isGroupedWithPrevious = !showDateDivider &&
                                    previousMessage != null &&
                                    previousMessage.isIncoming == message.isIncoming

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (showDateDivider) {
                                        ChatDateDivider(
                                            label = formatChatDateDivider(message.dateEpochMs),
                                            modifier = Modifier.padding(vertical = 8.dp),
                                        )
                                    }
                                    SmsMessageBubble(
                                        message = message,
                                        modifier = Modifier.padding(
                                            top = if (isGroupedWithPrevious) 2.dp else 8.dp,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            FloatingComposerBar(
                draft = uiState.draft,
                onDraftChange = onDraftChange,
                placeholder = "Text message",
                sendEnabled = uiState.draft.isNotBlank() && !uiState.isSending,
                onSend = onSend,
                inputTestTag = "input_sms_composer",
                sendButtonTestTag = "btn_send_sms",
            )
        }
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Delete Conversation?") },
            text = {
                Text("This will permanently remove all messages in this SMS thread from your device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        onDeleteThread()
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_sms_thread"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SmsMessageBubble(
    message: SmsMessageRecord,
    modifier: Modifier = Modifier,
) {
    val alignment = if (message.isIncoming) Alignment.Start else Alignment.End
    val bubbleShape = modernBubbleShape(isOutgoing = !message.isIncoming)
    val containerColor = if (message.isIncoming) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (message.isIncoming) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = alignment,
    ) {
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = bubbleShape,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (message.dateEpochMs > 0L) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatMessageTimestamp(message.dateEpochMs),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Normal,
                        color = contentColor.copy(alpha = 0.75f),
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            }
        }
    }
}

private fun hasSendSmsPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.SEND_SMS,
    ) == PackageManager.PERMISSION_GRANTED
}

private fun formatMessageTimestamp(epochMs: Long): String {
    return MESSAGE_TIMESTAMP_FORMATTER
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMs))
}
