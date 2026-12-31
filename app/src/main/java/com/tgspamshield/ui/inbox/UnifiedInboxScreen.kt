package com.tgspamshield.ui.inbox

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.messaging.InboxSourceFilter
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.UnifiedConversation
import com.tgspamshield.domain.messaging.isDialablePhoneNumber
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.sms.DefaultSmsRoleHelper
import com.tgspamshield.ui.common.ChannelIconBadge
import com.tgspamshield.ui.common.ConversationAvatar
import com.tgspamshield.ui.common.InboxDraftPreview
import com.tgspamshield.ui.common.InboxMediaPreview
import com.tgspamshield.ui.common.InboxSearchBar
import com.tgspamshield.ui.common.SwipeToCallRow
import com.tgspamshield.ui.common.formatRelativeTimestamp
import com.tgspamshield.ui.common.launchDialer
import com.tgspamshield.ui.telegram.NewTelegramChatDialog
import com.tgspamshield.ui.telegram.NewTelegramChatMode
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

@Composable
fun UnifiedInboxRoute(
    viewModel: UnifiedInboxViewModel,
    onOpenTelegramChat: (chatId: Long, title: String, kind: TelegramChatKind, peerUserId: Long?) -> Unit,
    onOpenSmsThread: (threadId: Long, address: String) -> Unit,
    modifier: Modifier = Modifier,
    drafts: Map<String, String> = emptyMap(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isDefaultSmsApp by remember(context) {
        mutableStateOf(DefaultSmsRoleHelper.isDefaultSmsApp(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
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

    UnifiedInboxContent(
        uiState = uiState,
        isDefaultSmsApp = isDefaultSmsApp,
        onRequestDefaultSmsApp = {
            val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
            if (intent != null) {
                defaultSmsLauncher.launch(intent)
            } else {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
                viewModel.refresh()
            }
        },
        onSelectFilter = viewModel::selectFilter,
        onRefresh = viewModel::refresh,
        onOpenTelegramChat = onOpenTelegramChat,
        onOpenSmsThread = onOpenSmsThread,
        onDismissError = viewModel::dismissError,
        modifier = modifier,
        onToggleSelection = viewModel::toggleSelection,
        onClearSelection = viewModel::clearSelection,
        onToggleMuteSelected = viewModel::toggleMuteSelected,
        onArchiveSelectedTelegram = viewModel::archiveSelectedTelegram,
        onDeleteSelected = viewModel::deleteSelected,
        onLoadContacts = viewModel::loadContacts,
        onCreatePrivateChat = viewModel::createPrivateChat,
        onCreateGroupChat = viewModel::createBasicGroupChat,
        drafts = drafts,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedInboxContent(
    uiState: UnifiedInboxUiState,
    isDefaultSmsApp: Boolean,
    onRequestDefaultSmsApp: () -> Unit,
    onSelectFilter: (InboxSourceFilter) -> Unit,
    onRefresh: () -> Unit,
    onOpenTelegramChat: (Long, String, TelegramChatKind, Long?) -> Unit,
    onOpenSmsThread: (Long, String) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleSelection: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onToggleMuteSelected: () -> Unit = {},
    onArchiveSelectedTelegram: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onLoadContacts: suspend () -> List<UserProfile> = { emptyList() },
    onCreatePrivateChat: suspend (Long) -> TelegramChatSummary = { userId ->
        TelegramChatSummary(
            chatId = userId,
            title = "User $userId",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = userId,
        )
    },
    onCreateGroupChat: suspend (List<Long>, String) -> TelegramChatSummary = { _, title ->
        TelegramChatSummary(
            chatId = -1L,
            title = title,
            kind = TelegramChatKind.BASIC_GROUP,
        )
    },
    drafts: Map<String, String> = emptyMap(),
    onDialNumber: ((String) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val effectiveOnDial = onDialNumber ?: { phone -> launchDialer(context, phone) }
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
    val trimmedQuery = searchQuery.trim()
    val displayedItems = remember(uiState.items, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            uiState.items
        } else {
            uiState.items.filter { item ->
                item.title.contains(trimmedQuery, ignoreCase = true) ||
                    (item.smsAddress?.contains(trimmedQuery, ignoreCase = true) == true) ||
                    item.snippet.contains(trimmedQuery, ignoreCase = true) ||
                    (item.lastMessageSenderName?.contains(trimmedQuery, ignoreCase = true) == true)
            }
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

    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showComposePickerDialog by remember { mutableStateOf(false) }
    var showNewSmsDialog by remember { mutableStateOf(false) }
    var newSmsAddress by remember { mutableStateOf("") }
    var newTelegramChatMode by remember { mutableStateOf<NewTelegramChatMode?>(null) }

    val isSelectionMode = uiState.selectedKeys.isNotEmpty()
    val selectedItems = remember(uiState.items, uiState.selectedKeys) {
        uiState.items.filter { it.key in uiState.selectedKeys }
    }
    val selectedCount = uiState.selectedKeys.size
    val hasSelectedTelegram = selectedItems.any { it.source == MessageSource.TELEGRAM }
    val allSelectedMuted = selectedItems.isNotEmpty() && selectedItems.all { it.isMuted }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    modifier = Modifier.testTag("inbox_multiselect_bar"),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    },
                    title = { Text("$selectedCount Selected") },
                    actions = {
                        IconButton(
                            onClick = onToggleMuteSelected,
                            modifier = Modifier.testTag("btn_multiselect_mute"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = if (allSelectedMuted) "Unmute" else "Mute",
                            )
                        }
                        if (hasSelectedTelegram) {
                            IconButton(
                                onClick = onArchiveSelectedTelegram,
                                modifier = Modifier.testTag("btn_multiselect_archive"),
                            ) {
                                Icon(
                                    imageVector = ArchiveBoxIcon,
                                    contentDescription = "Archive",
                                )
                            }
                        }
                        IconButton(
                            onClick = { showDeleteConfirmDialog = true },
                            modifier = Modifier.testTag("btn_multiselect_delete"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete",
                            )
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("Messages") },
                    actions = {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("btn_unified_refresh"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh messages",
                            )
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!isSelectionMode) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!isSearchExpanded) {
                        SmallFloatingActionButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("fab_search_messages"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search messages",
                            )
                        }
                    }
                    FloatingActionButton(
                        onClick = { showComposePickerDialog = true },
                        modifier = Modifier.testTag("fab_new_unified_message"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New message",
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
                    placeholder = "Search messages",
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InboxSourceFilter.entries.forEach { filter ->
                    val label = when (filter) {
                        InboxSourceFilter.ALL -> "All"
                        InboxSourceFilter.TELEGRAM -> "Telegram"
                        InboxSourceFilter.SMS -> "SMS"
                    }
                    FilterChip(
                        selected = uiState.selectedFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        leadingIcon = when (filter) {
                            InboxSourceFilter.ALL -> null
                            InboxSourceFilter.TELEGRAM -> {
                                { ChannelIconBadge(source = MessageSource.TELEGRAM, size = 18.dp) }
                            }
                            InboxSourceFilter.SMS -> {
                                { ChannelIconBadge(source = MessageSource.SMS, size = 18.dp) }
                            }
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("unified_filter_${filter.name.lowercase()}"),
                    )
                }
            }

            if (!isDefaultSmsApp && uiState.selectedFilter != InboxSourceFilter.TELEGRAM) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("unified_sms_setup_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SMS filtering inactive",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Set as default SMS app to read, filter, and reply to texts.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Button(
                            onClick = onRequestDefaultSmsApp,
                            modifier = Modifier.testTag("btn_unified_set_default_sms"),
                        ) {
                            Text("Set Default SMS")
                        }
                    }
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

            if (uiState.isLoading && uiState.items.isNotEmpty()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when {
                uiState.isLoading && uiState.items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                !uiState.isLoading && displayedItems.isEmpty() -> {
                    if (trimmedQuery.isNotEmpty()) {
                        UnifiedSearchEmptyState(
                            query = trimmedQuery,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        UnifiedInboxEmptyState(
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
                            .testTag("unified_inbox_list"),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        itemsIndexed(
                            items = displayedItems,
                            key = { _, item -> item.key },
                        ) { index, item ->
                            val isSelected = item.key in uiState.selectedKeys
                            val resolvedAvatarPath = item.avatarLocalPath?.takeIf { it.isNotBlank() }
                                ?: item.avatarFileId?.let { uiState.downloadedAvatarPaths[it] }
                            val resolvedThumbnailPath = item.lastMessageThumbnailPath?.takeIf { it.isNotBlank() }
                                ?: item.lastMessageThumbnailFileId?.let { uiState.downloadedThumbnailPaths[it] }
                            val isOnline = item.source == MessageSource.TELEGRAM &&
                                item.telegramChatKind == TelegramChatKind.PRIVATE &&
                                (item.isOnline || (item.peerUserId != null && item.peerUserId in uiState.onlineUserIds))
                            val smsAddress = item.smsAddress.orEmpty()
                            val canDial = !isSelectionMode &&
                                item.source == MessageSource.SMS &&
                                isDialablePhoneNumber(smsAddress)
                            val draftKey = when (item.source) {
                                MessageSource.TELEGRAM -> DraftRepository.telegramKey(item.id)
                                MessageSource.SMS -> if (item.id > 0L) DraftRepository.smsKey(item.id) else null
                            }
                            val draftText = draftKey?.let { drafts[it] }?.takeIf { it.isNotBlank() }
                            SwipeToCallRow(
                                enabled = canDial,
                                onDial = { effectiveOnDial(smsAddress) },
                            ) {
                                UnifiedConversationRow(
                                    item = item,
                                    avatarLocalPath = resolvedAvatarPath,
                                    thumbnailLocalPath = resolvedThumbnailPath,
                                    isOnline = isOnline,
                                    isSelected = isSelected,
                                    draftKey = draftKey,
                                    draftText = draftText,
                                    onClick = {
                                        if (isSelectionMode) {
                                            onToggleSelection(item.key)
                                        } else {
                                            when (item.source) {
                                                MessageSource.TELEGRAM -> {
                                                    onOpenTelegramChat(
                                                        item.id,
                                                        item.title,
                                                        item.telegramChatKind ?: TelegramChatKind.PRIVATE,
                                                        item.peerUserId,
                                                    )
                                                }
                                                MessageSource.SMS -> {
                                                    onOpenSmsThread(
                                                        item.id,
                                                        item.smsAddress.orEmpty(),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onLongClick = { onToggleSelection(item.key) },
                                )
                            }
                            if (index < displayedItems.lastIndex) {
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
            title = { Text("Delete $selectedCount conversation${if (selectedCount == 1) "" else "s"}?") },
            text = {
                Text("Selected conversations will be deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        onDeleteSelected()
                    },
                    modifier = Modifier.testTag("btn_confirm_multiselect_delete"),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showComposePickerDialog) {
        AlertDialog(
            onDismissRequest = { showComposePickerDialog = false },
            title = { Text("New Message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComposePickerOptionRow(
                        source = MessageSource.SMS,
                        title = "New SMS",
                        subtitle = "Start a text conversation",
                        testTag = "option_new_sms",
                        onClick = {
                            showComposePickerDialog = false
                            newSmsAddress = ""
                            showNewSmsDialog = true
                        },
                    )
                    ComposePickerOptionRow(
                        source = MessageSource.TELEGRAM,
                        title = "New Telegram Message",
                        subtitle = "Message a Telegram contact",
                        testTag = "option_new_tg_dm",
                        onClick = {
                            showComposePickerDialog = false
                            newTelegramChatMode = NewTelegramChatMode.DIRECT_MESSAGE
                        },
                    )
                    ComposePickerOptionRow(
                        source = MessageSource.TELEGRAM,
                        title = "New Telegram Group",
                        subtitle = "Create a group chat",
                        testTag = "option_new_tg_group",
                        onClick = {
                            showComposePickerDialog = false
                            newTelegramChatMode = NewTelegramChatMode.GROUP
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showComposePickerDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showNewSmsDialog) {
        AlertDialog(
            onDismissRequest = { showNewSmsDialog = false },
            title = { Text("New SMS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a recipient phone number to start an SMS conversation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = newSmsAddress,
                        onValueChange = { newSmsAddress = it },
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
                        val trimmed = newSmsAddress.trim()
                        if (trimmed.isNotBlank()) {
                            showNewSmsDialog = false
                            onOpenSmsThread(0L, trimmed)
                        }
                    },
                    enabled = newSmsAddress.isNotBlank(),
                    modifier = Modifier.testTag("btn_start_new_sms"),
                ) {
                    Text("Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewSmsDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    val activeTelegramMode = newTelegramChatMode
    if (activeTelegramMode != null) {
        NewTelegramChatDialog(
            initialMode = activeTelegramMode,
            onLoadContacts = onLoadContacts,
            onCreatePrivateChat = onCreatePrivateChat,
            onCreateGroupChat = onCreateGroupChat,
            onChatCreated = { chat ->
                newTelegramChatMode = null
                onOpenTelegramChat(chat.chatId, chat.title, chat.kind, chat.peerUserId)
            },
            onDismiss = { newTelegramChatMode = null },
        )
    }
}

@Composable
private fun ComposePickerOptionRow(
    source: MessageSource,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChannelIconBadge(source = source, size = 24.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UnifiedConversationRow(
    item: UnifiedConversation,
    avatarLocalPath: String?,
    thumbnailLocalPath: String?,
    isOnline: Boolean,
    isSelected: Boolean,
    draftKey: String?,
    draftText: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasUnread = item.unreadCount > 0
    val formattedDate = formatRelativeTimestamp(item.timestampEpochMs)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("unified_row_${item.key}")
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
            title = item.title,
            source = item.source,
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
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (hasUnread) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                ChannelIconBadge(source = item.source, size = 18.dp)

                if (item.isMuted) {
                    Icon(
                        imageVector = UnifiedMutedBellIcon,
                        contentDescription = "Muted",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (draftText != null && draftKey != null) {
                InboxDraftPreview(
                    draftText = draftText,
                    draftKey = draftKey,
                )
            } else {
                InboxMediaPreview(
                    previewText = item.snippet,
                    senderName = item.lastMessageSenderName,
                    thumbnailPath = thumbnailLocalPath,
                    isMediaFlag = item.lastMessageIsMedia,
                    hasUnread = hasUnread,
                    thumbnailTestTag = "unified_media_thumb_${item.key}",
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
                                text = item.unreadCount.toString(),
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
private fun UnifiedSearchEmptyState(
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
private fun UnifiedInboxEmptyState(
    selectedFilter: InboxSourceFilter,
    modifier: Modifier = Modifier,
) {
    val subtitle = when (selectedFilter) {
        InboxSourceFilter.ALL -> "Telegram chats and SMS threads will appear here."
        InboxSourceFilter.TELEGRAM -> "No Telegram chats loaded yet."
        InboxSourceFilter.SMS -> "No SMS conversations yet."
    }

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
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private val UnifiedMutedBellIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "UnifiedMutedBell",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20.0f, 18.69f)
            lineTo(7.84f, 6.14f)
            lineTo(5.27f, 3.49f)
            lineTo(4.0f, 4.76f)
            lineToRelative(2.8f, 2.8f)
            verticalLineToRelative(0.01f)
            curveToRelative(-0.52f, 0.99f, -0.8f, 2.16f, -0.8f, 3.42f)
            verticalLineToRelative(5.0f)
            lineToRelative(-2.0f, 2.0f)
            verticalLineToRelative(1.0f)
            horizontalLineToRelative(13.73f)
            lineToRelative(2.0f, 2.0f)
            lineTo(21.0f, 19.72f)
            lineToRelative(-1.0f, -1.03f)
            close()
            moveTo(12.0f, 22.0f)
            curveToRelative(1.11f, 0.0f, 2.0f, -0.89f, 2.0f, -2.0f)
            horizontalLineToRelative(-4.0f)
            curveToRelative(0.0f, 1.11f, 0.89f, 2.0f, 2.0f, 2.0f)
            close()
            moveTo(18.0f, 14.68f)
            verticalLineTo(11.0f)
            curveToRelative(0.0f, -3.08f, -1.64f, -5.64f, -4.5f, -6.32f)
            verticalLineTo(4.0f)
            curveToRelative(0.0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f)
            reflectiveCurveToRelative(-1.5f, 0.67f, -1.5f, 1.5f)
            verticalLineToRelative(0.68f)
            curveToRelative(-0.15f, 0.03f, -0.29f, 0.08f, -0.42f, 0.12f)
            curveToRelative(-0.1f, 0.03f, -0.2f, 0.07f, -0.3f, 0.11f)
            horizontalLineToRelative(-0.01f)
            curveToRelative(-0.01f, 0.0f, -0.01f, 0.0f, -0.02f, 0.01f)
            curveToRelative(-0.23f, 0.09f, -0.46f, 0.2f, -0.68f, 0.31f)
            curveToRelative(0.0f, 0.0f, -0.01f, 0.0f, -0.01f, 0.01f)
            lineTo(18.0f, 14.68f)
            close()
        }
    }.build()
}

private val ArchiveBoxIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ArchiveBox",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20.54f, 5.23f)
            lineToRelative(-1.39f, -1.68f)
            curveTo(18.88f, 3.21f, 18.47f, 3.0f, 18.0f, 3.0f)
            horizontalLineTo(6.0f)
            curveToRelative(-0.47f, 0.0f, -0.88f, 0.21f, -1.16f, 0.55f)
            lineTo(3.46f, 5.23f)
            curveTo(3.17f, 5.57f, 3.0f, 6.02f, 3.0f, 6.5f)
            verticalLineTo(19.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(6.5f)
            curveToRelative(0.0f, -0.48f, -0.17f, -0.93f, -0.46f, -1.27f)
            close()
            moveTo(12.0f, 17.5f)
            lineTo(6.5f, 12.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(3.5f)
            lineTo(12.0f, 17.5f)
            close()
            moveTo(5.12f, 5.0f)
            lineToRelative(0.81f, -1.0f)
            horizontalLineToRelative(12.0f)
            lineToRelative(0.94f, 1.0f)
            horizontalLineTo(5.12f)
            close()
        }
    }.build()
}
