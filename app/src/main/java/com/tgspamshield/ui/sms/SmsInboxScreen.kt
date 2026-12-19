package com.tgspamshield.ui.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.sms.DefaultSmsRoleHelper
import com.tgspamshield.ui.common.ConversationAvatar
import com.tgspamshield.ui.common.InboxSearchBar
import com.tgspamshield.ui.common.formatRelativeTimestamp

private val SMS_PERMISSIONS = arrayOf(
    Manifest.permission.READ_SMS,
    Manifest.permission.SEND_SMS,
    Manifest.permission.RECEIVE_SMS,
)

@Composable
fun SmsInboxRoute(
    viewModel: SmsInboxViewModel,
    onOpenThread: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isDefaultSmsApp by remember(context) {
        mutableStateOf(DefaultSmsRoleHelper.isDefaultSmsApp(context))
    }
    var hasSmsPermissions by remember(context) {
        mutableStateOf(hasRequiredSmsPermissions(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
                hasSmsPermissions = hasRequiredSmsPermissions(context)
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
        viewModel.refresh()
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasSmsPermissions = hasRequiredSmsPermissions(context)
        viewModel.refresh()
    }

    SmsInboxContent(
        uiState = uiState,
        isDefaultSmsApp = isDefaultSmsApp,
        hasSmsPermissions = hasSmsPermissions,
        onRequestDefaultSmsApp = {
            val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
            if (intent != null) {
                defaultSmsLauncher.launch(intent)
            } else {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
                viewModel.refresh()
            }
        },
        onRequestSmsPermissions = {
            permissionsLauncher.launch(SMS_PERMISSIONS)
        },
        onRefresh = viewModel::refresh,
        onOpenThread = onOpenThread,
        onDismissError = viewModel::dismissError,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsInboxContent(
    uiState: SmsInboxUiState,
    isDefaultSmsApp: Boolean,
    hasSmsPermissions: Boolean,
    onRequestDefaultSmsApp: () -> Unit,
    onRequestSmsPermissions: () -> Unit,
    onRefresh: () -> Unit,
    onOpenThread: (Long, String) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    val trimmedQuery = searchQuery.trim()
    val displayedThreads = remember(uiState.threads, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            uiState.threads
        } else {
            uiState.threads.filter { thread ->
                (thread.displayName?.contains(trimmedQuery, ignoreCase = true) == true) ||
                    thread.address.contains(trimmedQuery, ignoreCase = true) ||
                    thread.snippet.contains(trimmedQuery, ignoreCase = true)
            }
        }
    }

    var showNewMessageDialog by remember { mutableStateOf(false) }
    var newMessageAddress by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Messages") },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("btn_sms_refresh"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh messages",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    newMessageAddress = ""
                    showNewMessageDialog = true
                },
                modifier = Modifier.testTag("fab_new_sms"),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New message",
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            InboxSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search SMS conversations",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            if (!isDefaultSmsApp) {
                SmsPromptBanner(
                    title = "Set as Default SMS App",
                    description = "Required to filter incoming spam texts, save sent messages, and manage threads.",
                    buttonText = "Set as Default SMS App",
                    buttonTestTag = "btn_set_default_sms",
                    onAction = onRequestDefaultSmsApp,
                )
            }

            if (!hasSmsPermissions) {
                SmsPromptBanner(
                    title = "SMS permissions needed",
                    description = "Grant READ_SMS, SEND_SMS, and RECEIVE_SMS to view and reply to messages.",
                    buttonText = "Grant SMS Permissions",
                    buttonTestTag = "btn_grant_sms_permissions",
                    onAction = onRequestSmsPermissions,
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

            if (uiState.isLoading && uiState.threads.isNotEmpty()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when {
                uiState.isLoading && uiState.threads.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                displayedThreads.isEmpty() && !uiState.isLoading -> {
                    if (trimmedQuery.isNotEmpty()) {
                        SmsSearchEmptyState(
                            query = trimmedQuery,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        SmsInboxEmptyState(modifier = Modifier.fillMaxSize())
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = displayedThreads,
                            key = { index, thread -> "${thread.threadId}_$index" },
                        ) { index, thread ->
                            SmsThreadRow(
                                thread = thread,
                                onClick = { onOpenThread(thread.threadId, thread.address) },
                            )
                            if (index < displayedThreads.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewMessageDialog) {
        AlertDialog(
            onDismissRequest = { showNewMessageDialog = false },
            title = { Text("New Message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a recipient phone number to start an SMS conversation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = newMessageAddress,
                        onValueChange = { newMessageAddress = it },
                        label = { Text("Phone number") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_new_sms_address"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newMessageAddress.trim()
                        if (trimmed.isNotBlank()) {
                            showNewMessageDialog = false
                            onOpenThread(0L, trimmed)
                        }
                    },
                    enabled = newMessageAddress.isNotBlank(),
                    modifier = Modifier.testTag("btn_start_new_sms"),
                ) {
                    Text("Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewMessageDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SmsPromptBanner(
    title: String,
    description: String,
    buttonText: String,
    buttonTestTag: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = onAction,
                modifier = Modifier.testTag(buttonTestTag),
            ) {
                Text(buttonText)
            }
        }
    }
}

@Composable
private fun SmsThreadRow(
    thread: SmsThreadSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasUnread = thread.unreadCount > 0
    val title = thread.displayName?.takeIf { it.isNotBlank() } ?: thread.address
    val formattedDate = formatRelativeTimestamp(thread.dateEpochMs)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sms_thread_row_${thread.threadId}")
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConversationAvatar(
            title = title,
            source = MessageSource.SMS,
        )
        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (hasUnread) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = thread.snippet,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (hasUnread) FontWeight.SemiBold else FontWeight.Normal,
                color = if (hasUnread) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (formattedDate.isNotEmpty() || hasUnread) {
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (formattedDate.isNotEmpty()) {
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.Normal,
                        color = if (hasUnread) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (hasUnread) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = thread.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmsSearchEmptyState(
    query: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "No conversations match \"$query\"",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Try a different contact name, phone number, or message keyword.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SmsInboxEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "No messages yet",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Tap + to start a new text conversation. Standard SMS and long multipart texts are supported; MMS/RCS attachments are not supported in default-SMS mode.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun hasRequiredSmsPermissions(context: Context): Boolean {
    return SMS_PERMISSIONS.all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
