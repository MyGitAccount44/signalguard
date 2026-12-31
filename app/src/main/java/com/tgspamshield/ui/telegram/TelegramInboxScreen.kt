package com.tgspamshield.ui.telegram

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.ui.common.ConversationAvatar
import com.tgspamshield.ui.common.InboxDraftPreview
import com.tgspamshield.ui.common.InboxMediaPreview
import com.tgspamshield.ui.common.InboxSearchBar
import com.tgspamshield.ui.common.formatRelativeTimestamp
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

@Composable
fun TelegramInboxRoute(
    viewModel: TelegramInboxViewModel,
    onOpenChat: (TelegramChatSummary) -> Unit,
    modifier: Modifier = Modifier,
    drafts: Map<String, String> = emptyMap(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    TelegramInboxContent(
        uiState = uiState,
        onSelectFilter = viewModel::selectFilter,
        onRefresh = viewModel::refresh,
        onOpenChat = onOpenChat,
        onDismissError = viewModel::dismissError,
        onToggleSelection = viewModel::toggleChatSelection,
        onClearSelection = viewModel::clearSelection,
        onToggleMuteSelected = viewModel::toggleMuteSelected,
        onArchiveSelected = viewModel::archiveSelected,
        onDeleteSelected = viewModel::deleteSelected,
        onLoadContacts = viewModel::loadContacts,
        onCreatePrivateChat = viewModel::createPrivateChat,
        onCreateGroupChat = viewModel::createBasicGroupChat,
        drafts = drafts,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramInboxContent(
    uiState: TelegramInboxUiState,
    onSelectFilter: (TelegramChatFilter) -> Unit,
    onRefresh: () -> Unit,
    onOpenChat: (TelegramChatSummary) -> Unit,
    onDismissError: () -> Unit,
    onToggleSelection: (Long) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onToggleMuteSelected: () -> Unit = {},
    onArchiveSelected: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onLoadContacts: suspend () -> List<UserProfile> = { emptyList() },
    onCreatePrivateChat: suspend (Long) -> TelegramChatSummary = { error("Not configured") },
    onCreateGroupChat: suspend (List<Long>, String) -> TelegramChatSummary = { _, _ -> error("Not configured") },
    modifier: Modifier = Modifier,
    drafts: Map<String, String> = emptyMap(),
    listState: LazyListState = rememberLazyListState(),
) {
    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showNewChatDialog by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, listState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                coroutineScope.launch {
                    if (listState.layoutInfo.totalItemsCount > 0 &&
                        (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                    ) {
                        listState.scrollToItem(0)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            yield()
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = isSearchExpanded) {
        isSearchExpanded = false
        searchQuery = ""
    }

    val trimmedQuery = searchQuery.trim()
    val displayedChats = remember(uiState.filteredChats, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            uiState.filteredChats
        } else {
            uiState.filteredChats.filter { chat ->
                chat.title.contains(trimmedQuery, ignoreCase = true) ||
                    chat.lastMessageText.contains(trimmedQuery, ignoreCase = true) ||
                    (chat.lastMessageSenderName?.contains(trimmedQuery, ignoreCase = true) == true)
            }
        }
    }
    val selectionActive = uiState.selectedChatIds.isNotEmpty()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (selectionActive) {
                val selectedChats = uiState.chats.filter { it.chatId in uiState.selectedChatIds }
                val allMuted = selectedChats.isNotEmpty() && selectedChats.all { it.isMuted }
                TopAppBar(
                    modifier = Modifier.testTag("inbox_multiselect_bar"),
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    },
                    title = { Text("${uiState.selectedChatIds.size} Selected") },
                    actions = {
                        IconButton(
                            onClick = onToggleMuteSelected,
                            modifier = Modifier.testTag("btn_multiselect_mute"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = if (allMuted) "Unmute selected" else "Mute selected",
                            )
                        }
                        IconButton(
                            onClick = onArchiveSelected,
                            modifier = Modifier.testTag("btn_multiselect_archive"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Done,
                                contentDescription = "Archive selected",
                            )
                        }
                        IconButton(
                            onClick = { showDeleteConfirmDialog = true },
                            modifier = Modifier.testTag("btn_multiselect_delete"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete selected",
                            )
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("Telegram") },
                    actions = {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("btn_tg_inbox_refresh"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Telegram chats",
                            )
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!selectionActive) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!isSearchExpanded) {
                        SmallFloatingActionButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("fab_search_telegram"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search Telegram chats",
                            )
                        }
                    }
                    FloatingActionButton(
                        onClick = { showNewChatDialog = true },
                        modifier = Modifier.testTag("fab_new_telegram_chat"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New Telegram chat",
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            androidx.compose.animation.AnimatedVisibility(visible = isSearchExpanded) {
                InboxSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search Telegram chats",
                    onClose = {
                        isSearchExpanded = false
                        searchQuery = ""
                    },
                    focusRequester = searchFocusRequester,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TelegramChatFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = uiState.selectedFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("tg_filter_${filter.name.lowercase()}"),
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

            if (uiState.isLoading && uiState.filteredChats.isNotEmpty()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when {
                uiState.isLoading && uiState.filteredChats.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                !uiState.isLoading && displayedChats.isEmpty() -> {
                    if (trimmedQuery.isNotEmpty()) {
                        TelegramSearchEmptyState(
                            query = trimmedQuery,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        TelegramInboxEmptyState(
                            selectedFilter = uiState.selectedFilter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("telegram_inbox_list"),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = displayedChats,
                            key = { index, chat -> "${chat.chatId}_$index" },
                        ) { index, chat ->
                            val avatarLocalPath = chat.avatarLocalPath?.takeIf { it.isNotBlank() }
                                ?: chat.avatarFileId?.let { uiState.downloadedAvatarPaths[it] }
                            val thumbnailLocalPath = chat.lastMessageThumbnailPath?.takeIf { it.isNotBlank() }
                                ?: chat.lastMessageThumbnailFileId?.let { uiState.downloadedThumbnailPaths[it] }
                            val isSelected = chat.chatId in uiState.selectedChatIds
                            val isOnline = !chat.isBot &&
                                chat.kind == TelegramChatKind.PRIVATE &&
                                (chat.isOnline || (chat.peerUserId != null && chat.peerUserId in uiState.onlineUserIds))
                            val draftKey = DraftRepository.telegramKey(chat.chatId)
                            val draftText = drafts[draftKey]?.takeIf { it.isNotBlank() }
                            TelegramChatRow(
                                chat = chat,
                                avatarLocalPath = avatarLocalPath,
                                thumbnailLocalPath = thumbnailLocalPath,
                                isOnline = isOnline,
                                isSelected = isSelected,
                                draftKey = draftKey,
                                draftText = draftText,
                                onClick = {
                                    if (selectionActive) {
                                        onToggleSelection(chat.chatId)
                                    } else {
                                        onOpenChat(chat)
                                    }
                                },
                                onLongClick = { onToggleSelection(chat.chatId) },
                            )
                            if (index < displayedChats.lastIndex) {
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

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Delete selected chats?") },
            text = {
                Text(
                    "Remove ${uiState.selectedChatIds.size} selected conversation(s) from your Telegram chat list?",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        onDeleteSelected()
                    },
                    modifier = Modifier.testTag("btn_confirm_multiselect_delete"),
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

    if (showNewChatDialog) {
        NewTelegramChatDialog(
            onLoadContacts = onLoadContacts,
            onCreatePrivateChat = onCreatePrivateChat,
            onCreateGroupChat = onCreateGroupChat,
            onChatCreated = { chat ->
                showNewChatDialog = false
                onOpenChat(chat)
            },
            onDismiss = { showNewChatDialog = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelegramChatRow(
    chat: TelegramChatSummary,
    avatarLocalPath: String?,
    thumbnailLocalPath: String?,
    isOnline: Boolean,
    isSelected: Boolean,
    draftKey: String,
    draftText: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasUnread = chat.unreadCount > 0
    val title = chat.title.ifBlank { "Telegram Chat" }
    val kindBadge = when (chat.kind) {
        TelegramChatKind.BASIC_GROUP, TelegramChatKind.SUPERGROUP -> "Group"
        TelegramChatKind.CHANNEL -> "Channel"
        TelegramChatKind.PRIVATE -> null
    }
    val formattedDate = formatRelativeTimestamp(chat.lastMessageEpochMs)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tg_chat_row_${chat.chatId}")
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    Color.Transparent
                },
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConversationAvatar(
            title = title,
            source = MessageSource.TELEGRAM,
            avatarLocalPath = avatarLocalPath,
            showOnlineIndicator = isOnline,
        )
        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (hasUnread) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (chat.isMuted) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Muted",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (kindBadge != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = kindBadge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (draftText != null) {
                InboxDraftPreview(
                    draftText = draftText,
                    draftKey = draftKey,
                )
            } else {
                InboxMediaPreview(
                    previewText = chat.lastMessageText,
                    senderName = chat.lastMessageSenderName,
                    thumbnailPath = thumbnailLocalPath,
                    isMediaFlag = chat.lastMessageIsMedia,
                    hasUnread = hasUnread,
                    thumbnailTestTag = "inbox_media_thumb_${chat.chatId}",
                )
            }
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
                                text = chat.unreadCount.toString(),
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
private fun TelegramSearchEmptyState(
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
            text = "Try a different chat title or message keyword.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TelegramInboxEmptyState(
    selectedFilter: TelegramChatFilter,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (selectedFilter == TelegramChatFilter.ALL) {
                "No Telegram chats yet"
            } else {
                "No ${selectedFilter.label.lowercase()} found"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Your allowed Telegram conversations will appear here once synced.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
