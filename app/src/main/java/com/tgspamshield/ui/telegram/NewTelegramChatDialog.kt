package com.tgspamshield.ui.telegram

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.ui.common.ConversationAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class NewTelegramChatMode {
    DIRECT_MESSAGE,
    GROUP,
}

@Composable
fun NewTelegramChatDialog(
    initialMode: NewTelegramChatMode = NewTelegramChatMode.DIRECT_MESSAGE,
    onLoadContacts: suspend () -> List<UserProfile>,
    onCreatePrivateChat: suspend (userId: Long) -> TelegramChatSummary,
    onCreateGroupChat: suspend (userIds: List<Long>, title: String) -> TelegramChatSummary,
    onChatCreated: (TelegramChatSummary) -> Unit,
    onDismiss: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var contacts by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isCreating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var groupTitle by remember { mutableStateOf("") }
    var selectedUserIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    LaunchedEffect(Unit) {
        isLoading = true
        errorMessage = null
        try {
            contacts = onLoadContacts()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            errorMessage = t.message?.takeIf { it.isNotBlank() } ?: "Failed to load contacts."
        } finally {
            isLoading = false
        }
    }

    val trimmedQuery = searchQuery.trim()
    val filteredContacts = remember(contacts, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            contacts
        } else {
            contacts.filter { user ->
                user.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    (user.username?.contains(trimmedQuery, ignoreCase = true) == true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isCreating) onDismiss()
        },
        title = {
            Text(
                text = if (mode == NewTelegramChatMode.DIRECT_MESSAGE) {
                    "New Telegram Chat"
                } else {
                    "New Telegram Group"
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = mode == NewTelegramChatMode.DIRECT_MESSAGE,
                        onClick = {
                            if (!isCreating) {
                                mode = NewTelegramChatMode.DIRECT_MESSAGE
                                errorMessage = null
                            }
                        },
                        label = { Text("New DM") },
                        modifier = Modifier.testTag("tab_new_tg_dm"),
                    )
                    FilterChip(
                        selected = mode == NewTelegramChatMode.GROUP,
                        onClick = {
                            if (!isCreating) {
                                mode = NewTelegramChatMode.GROUP
                                errorMessage = null
                            }
                        },
                        label = { Text("New Group") },
                        modifier = Modifier.testTag("tab_new_tg_group"),
                    )
                }

                if (mode == NewTelegramChatMode.GROUP) {
                    OutlinedTextField(
                        value = groupTitle,
                        onValueChange = { groupTitle = it },
                        label = { Text("Group name") },
                        singleLine = true,
                        enabled = !isCreating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_tg_group_title"),
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search contacts") },
                    singleLine = true,
                    enabled = !isCreating,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_tg_contact_search"),
                )

                if (isCreating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                    filteredContacts.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (contacts.isEmpty()) {
                                    "No Telegram contacts available."
                                } else {
                                    "No contacts match \"$trimmedQuery\"."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(
                                items = filteredContacts,
                                key = { it.id },
                            ) { user ->
                                val username = user.username?.trim()?.removePrefix("@")
                                if (mode == NewTelegramChatMode.DIRECT_MESSAGE) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("tg_contact_row_${user.id}")
                                            .clickable(enabled = !isCreating) {
                                                coroutineScope.launch {
                                                    isCreating = true
                                                    errorMessage = null
                                                    try {
                                                        val chat = onCreatePrivateChat(user.id)
                                                        onChatCreated(chat)
                                                    } catch (ce: CancellationException) {
                                                        throw ce
                                                    } catch (t: Throwable) {
                                                        errorMessage = t.message?.takeIf { it.isNotBlank() }
                                                            ?: "Failed to start chat."
                                                    } finally {
                                                        isCreating = false
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ConversationAvatar(
                                            title = user.displayName,
                                            source = null,
                                            size = 36.dp,
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = user.displayName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!username.isNullOrBlank()) {
                                                Text(
                                                    text = "@$username",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    val isSelected = user.id in selectedUserIds
                                    val toggleSelection = {
                                        selectedUserIds = if (isSelected) {
                                            selectedUserIds - user.id
                                        } else {
                                            selectedUserIds + user.id
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isCreating) { toggleSelection() }
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ConversationAvatar(
                                            title = user.displayName,
                                            source = null,
                                            size = 36.dp,
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = user.displayName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!username.isNullOrBlank()) {
                                                Text(
                                                    text = "@$username",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { if (!isCreating) toggleSelection() },
                                            enabled = !isCreating,
                                            modifier = Modifier.testTag("tg_group_contact_${user.id}"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (mode == NewTelegramChatMode.GROUP) {
                Button(
                    onClick = {
                        val trimmedTitle = groupTitle.trim()
                        if (trimmedTitle.isNotEmpty() && selectedUserIds.isNotEmpty() && !isCreating) {
                            coroutineScope.launch {
                                isCreating = true
                                errorMessage = null
                                try {
                                    val chat = onCreateGroupChat(selectedUserIds.toList(), trimmedTitle)
                                    onChatCreated(chat)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    errorMessage = t.message?.takeIf { it.isNotBlank() }
                                        ?: "Failed to create group."
                                } finally {
                                    isCreating = false
                                }
                            }
                        }
                    },
                    enabled = groupTitle.isNotBlank() && selectedUserIds.isNotEmpty() && !isCreating,
                    modifier = Modifier.testTag("btn_create_tg_group"),
                ) {
                    Text("Create Group")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isCreating,
            ) {
                Text("Cancel")
            }
        },
    )
}
