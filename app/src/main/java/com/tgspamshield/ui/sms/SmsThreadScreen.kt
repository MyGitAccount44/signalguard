package com.tgspamshield.ui.sms

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.messaging.isDialablePhoneNumber
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.sms.DefaultSmsRoleHelper
import com.tgspamshield.ui.common.AnimatedGifImage
import com.tgspamshield.ui.common.AttachFileIcon
import com.tgspamshield.ui.common.CameraAltIcon
import com.tgspamshield.ui.common.ChatBubbleBox
import com.tgspamshield.ui.common.ChatDateDivider
import com.tgspamshield.ui.common.ChatWallpaperBackground
import com.tgspamshield.ui.common.CompactMessageTextWithMeta
import com.tgspamshield.ui.common.FloatingChatTopBar
import com.tgspamshield.ui.common.FloatingComposerBar
import com.tgspamshield.ui.common.GalleryPhotoIcon
import com.tgspamshield.ui.common.InChatSearchBar
import com.tgspamshield.ui.common.MessageDeliveryStatusIcon
import com.tgspamshield.ui.common.MutedBellIcon
import com.tgspamshield.ui.common.SwipeToReplyBox
import com.tgspamshield.ui.common.ZoomableMediaContainer
import com.tgspamshield.ui.common.computeBoundedMediaSizeDp
import com.tgspamshield.ui.common.formatChatDateDivider
import com.tgspamshield.ui.common.formatChatTime
import com.tgspamshield.ui.common.launchDialer
import com.tgspamshield.ui.common.modernBubbleShape
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.theme.LocalChatAppearance
import com.tgspamshield.ui.theme.effectiveIncomingGradient
import com.tgspamshield.ui.theme.effectiveOutgoingGradient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Instant
import java.time.ZoneId

private val SMS_QUICK_REACTION_EMOJIS = listOf("👍", "❤️", "😂", "😮", "😢", "😠")

@Composable
fun SmsThreadRoute(
    viewModel: SmsThreadViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPickMediaOverride: (() -> Unit)? = null,
    onTakePhotoOverride: (() -> Unit)? = null,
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

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentHasSendPermission by rememberUpdatedState(hasSendPermission)

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null && file.exists() && file.length() > 0L) {
            viewModel.sendMultipleMediaMessages(
                mediaItems = listOf(file.absolutePath to "image/jpeg"),
                caption = viewModel.uiState.value.draft,
                hasSendPermission = currentHasSendPermission,
            )
        } else {
            file?.delete()
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val mediaItems = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        stageUriToMmsCacheFile(context, uri)
                    }
                }
                if (mediaItems.isNotEmpty()) {
                    viewModel.sendMultipleMediaMessages(
                        mediaItems = mediaItems,
                        caption = viewModel.uiState.value.draft,
                        hasSendPermission = currentHasSendPermission,
                    )
                }
            }
        }
    }

    SmsThreadContent(
        uiState = uiState,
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
        onAttachClick = {
            if (onPickMediaOverride != null) {
                onPickMediaOverride()
            } else {
                pickMediaLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }
        },
        onTakePhoto = {
            if (onTakePhotoOverride != null) {
                onTakePhotoOverride()
            } else {
                try {
                    val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
                    val photoFile = File(cameraDir, "photo_${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        photoFile,
                    )
                    pendingCameraFile = photoFile
                    cameraLauncher.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    pendingCameraFile?.delete()
                    pendingCameraFile = null
                    scope.launch {
                        snackbarHostState.showSnackbar("No camera app available on this device.")
                    }
                } catch (_: SecurityException) {
                    pendingCameraFile?.delete()
                    pendingCameraFile = null
                    scope.launch {
                        snackbarHostState.showSnackbar("Camera access was denied.")
                    }
                }
            }
        },
        onReceiveMediaUri = { uri, mime ->
            viewModel.stageMediaFromUri(context, uri, mime)
        },
        onClearStagedMedia = viewModel::clearStagedMedia,
        onEnterSelectionMode = viewModel::enterSelectionMode,
        onToggleMessageSelection = viewModel::toggleMessageSelection,
        onClearSelection = viewModel::clearSelection,
        onOpenMessageActions = viewModel::openMessageActions,
        onCloseMessageActions = viewModel::closeMessageActions,
        onSendReaction = viewModel::sendReaction,
        onDoubleTapMessage = { message -> viewModel.sendReaction(message) },
        onRequestForward = viewModel::requestForward,
        onDismissForwardDialog = viewModel::dismissForwardDialog,
        onConfirmForward = viewModel::confirmForward,
        onDeleteMessage = viewModel::deleteMessage,
        onDeleteSelectedMessages = viewModel::deleteSelectedMessages,
        onStartReply = viewModel::startReply,
        onCancelReply = viewModel::cancelReply,
        onOpenSearch = viewModel::openSearch,
        onCloseSearch = viewModel::closeSearch,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSearchPrevMatch = viewModel::prevSearchMatch,
        onSearchNextMatch = viewModel::nextSearchMatch,
        onDialNumber = { phone -> launchDialer(context, phone) },
        onToggleMute = viewModel::toggleMute,
        onToggleBlockSender = viewModel::toggleBlockSender,
        onToggleAllowSender = viewModel::toggleAllowSender,
        onDismissStatusMessage = viewModel::dismissStatusMessage,
        snackbarHostState = snackbarHostState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsThreadContent(
    uiState: SmsThreadUiState,
    onBack: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onDeleteThread: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    onAttachClick: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onReceiveMediaUri: (Uri, String) -> Unit = { _, _ -> },
    onClearStagedMedia: () -> Unit = {},
    onEnterSelectionMode: (Long) -> Unit = {},
    onToggleMessageSelection: (Long) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onOpenMessageActions: (SmsMessageRecord) -> Unit = {},
    onCloseMessageActions: () -> Unit = {},
    onSendReaction: (SmsMessageRecord, String) -> Unit = { _, _ -> },
    onDoubleTapMessage: (SmsMessageRecord) -> Unit = {},
    onRequestForward: (List<String>) -> Unit = {},
    onDismissForwardDialog: () -> Unit = {},
    onConfirmForward: (String) -> Unit = {},
    onDeleteMessage: (Long) -> Unit = {},
    onDeleteSelectedMessages: () -> Unit = {},
    onStartReply: (SmsMessageRecord) -> Unit = {},
    onCancelReply: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSearchPrevMatch: () -> Unit = {},
    onSearchNextMatch: () -> Unit = {},
    onDialNumber: ((String) -> Unit)? = null,
    onToggleMute: () -> Unit = {},
    onToggleBlockSender: () -> Unit = {},
    onToggleAllowSender: () -> Unit = {},
    onDismissStatusMessage: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showTopBarOverflowMenu by remember { mutableStateOf(false) }
    var lightboxMedia by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val effectiveOnDial = onDialNumber ?: { phone -> launchDialer(context, phone) }
    val clipboardManager = LocalClipboardManager.current
    val appearance = LocalChatAppearance.current
    val coroutineScope = rememberCoroutineScope()
    val reversedMessages = remember(uiState.messages) { uiState.messages.asReversed() }
    val showScrollToBottom by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.totalItemsCount > 0 &&
                listState.firstVisibleItemIndex > 2
        }
    }

    var previousLastMessageId by remember { mutableStateOf<Long?>(null) }
    var previousLastTimestampMs by remember { mutableStateOf<Long?>(null) }
    var previousMessageCount by remember { mutableStateOf(0) }
    var highlightedMessageId by remember { mutableStateOf<Long?>(null) }
    val currentUiState by rememberUpdatedState(uiState)

    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId != null) {
            delay(1500L)
            highlightedMessageId = null
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val status = uiState.statusMessage
        if (!status.isNullOrBlank()) {
            snackbarHostState.showSnackbar(status)
            onDismissStatusMessage()
        }
    }

    val activeSearchMatchId = uiState.searchMatchIds.getOrNull(uiState.activeSearchMatchIndex)
    LaunchedEffect(uiState.isSearchOpen, activeSearchMatchId, uiState.searchJumpNonce) {
        if (uiState.isSearchOpen && activeSearchMatchId != null) {
            val msgIndex = currentUiState.messages.indexOfFirst { it.id == activeSearchMatchId }
            if (msgIndex >= 0) {
                val lazyIndex = currentUiState.messages.lastIndex - msgIndex
                listState.animateScrollToItem(lazyIndex)
                highlightedMessageId = activeSearchMatchId
            }
        }
    }

    LaunchedEffect(uiState.messages) {
        val messages = uiState.messages
        if (messages.isEmpty()) {
            previousLastMessageId = null
            previousLastTimestampMs = null
            previousMessageCount = 0
            return@LaunchedEffect
        }
        val lastMessage = messages.last()
        val lastId = lastMessage.id
        val count = messages.size
        val prevLastId = previousLastMessageId
        val prevLastTimestampMs = previousLastTimestampMs
        val isNewMessageAppended = prevLastId != null &&
            lastId != prevLastId &&
            count >= previousMessageCount &&
            (prevLastTimestampMs == null || lastMessage.dateEpochMs >= prevLastTimestampMs)
        if (isNewMessageAppended) {
            val totalItems = listState.layoutInfo.totalItemsCount
            val isNearBottom = totalItems == 0 || listState.firstVisibleItemIndex <= 2
            if (isNearBottom) {
                listState.animateScrollToItem(0)
            }
        }
        previousLastMessageId = lastId
        previousLastTimestampMs = lastMessage.dateEpochMs
        previousMessageCount = count
    }

    LaunchedEffect(uiState.scrollToBottomNonce) {
        if (uiState.scrollToBottomNonce > 0 && currentUiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    val isMultiSelectMode = uiState.selectedMessageIds.isNotEmpty()
    val selectedCount = uiState.selectedMessageIds.size

    val hasActiveOverlayOrMode = lightboxMedia != null ||
        uiState.showForwardDialogForText != null ||
        showDeleteConfirmDialog ||
        uiState.actionMenuMessage != null ||
        isMultiSelectMode ||
        uiState.replyingToMessage != null ||
        uiState.isSearchOpen

    BackHandler(enabled = hasActiveOverlayOrMode) {
        when {
            lightboxMedia != null -> lightboxMedia = null
            uiState.showForwardDialogForText != null -> onDismissForwardDialog()
            showDeleteConfirmDialog -> showDeleteConfirmDialog = false
            uiState.actionMenuMessage != null -> onCloseMessageActions()
            isMultiSelectMode -> onClearSelection()
            uiState.replyingToMessage != null -> onCancelReply()
            uiState.isSearchOpen -> onCloseSearch()
        }
    }

    val hasDisplayName = !uiState.displayName.isNullOrBlank()
    val headerTitle = uiState.displayName?.takeIf { it.isNotBlank() }
        ?: uiState.address.ifBlank { "New Message" }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (isMultiSelectMode) {
                TopAppBar(
                    modifier = Modifier.testTag("sms_thread_multiselect_bar"),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onClearSelection,
                            modifier = Modifier.testTag("btn_sms_multiselect_close"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "$selectedCount Selected",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                val selectedTexts = uiState.messages
                                    .filter { it.id in uiState.selectedMessageIds }
                                    .map { it.body }
                                    .filter { it.isNotBlank() }
                                if (selectedTexts.isNotEmpty()) {
                                    clipboardManager.setText(
                                        AnnotatedString(selectedTexts.joinToString("\n")),
                                    )
                                }
                                onClearSelection()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.testTag("btn_sms_multiselect_copy"),
                        ) {
                            Text(text = "Copy", maxLines = 1)
                        }
                        TextButton(
                            onClick = {
                                val selectedTexts = uiState.messages
                                    .filter { it.id in uiState.selectedMessageIds }
                                    .map { it.body }
                                onRequestForward(selectedTexts)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.testTag("btn_sms_multiselect_forward"),
                        ) {
                            Text(text = "Forward", maxLines = 1)
                        }
                        IconButton(
                            onClick = onDeleteSelectedMessages,
                            modifier = Modifier.testTag("btn_sms_multiselect_delete"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete selected",
                            )
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topListPadding = if (isMultiSelectMode) 12.dp else statusBarTopPadding + 76.dp
        val density = LocalDensity.current
        var bottomOverlayHeightPx by remember { mutableIntStateOf(0) }
        val bottomOverlayHeightDp = with(density) {
            bottomOverlayHeightPx.toDp().coerceAtLeast(80.dp)
        }
        var previousBottomOverlayHeightPx by remember { mutableIntStateOf(0) }
        LaunchedEffect(bottomOverlayHeightPx) {
            val prevHeight = previousBottomOverlayHeightPx
            previousBottomOverlayHeightPx = bottomOverlayHeightPx
            if (bottomOverlayHeightPx > prevHeight && currentUiState.messages.isNotEmpty()) {
                val totalItems = listState.layoutInfo.totalItemsCount
                val isNearBottom = totalItems == 0 || listState.firstVisibleItemIndex <= 2
                if (isNearBottom) {
                    listState.scrollToItem(0)
                }
            }
        }

        ChatWallpaperBackground(
            pattern = appearance.chatBackgroundPattern,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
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
                        reverseLayout = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("sms_thread_message_list"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = topListPadding,
                            bottom = bottomOverlayHeightDp + 8.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(0.dp, Alignment.Bottom),
                    ) {
                            itemsIndexed(
                                items = reversedMessages,
                                key = { _, message -> "${if (message.isMms) "mms" else "sms"}_${message.id}" },
                                contentType = { _, message -> if (!message.mediaUri.isNullOrBlank()) "MEDIA" else "TEXT" },
                            ) { index, message ->
                                val currentDate = if (message.dateEpochMs > 0L) {
                                    Instant.ofEpochMilli(message.dateEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val prevOlder = reversedMessages.getOrNull(index + 1)
                                val prevOlderDate = if (prevOlder != null && prevOlder.dateEpochMs > 0L) {
                                    Instant.ofEpochMilli(prevOlder.dateEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val showDateDivider = currentDate != null && (prevOlder == null || currentDate != prevOlderDate)
                                val isGroupedWithPrevious = !showDateDivider &&
                                    prevOlder != null &&
                                    prevOlder.isIncoming == message.isIncoming

                                val nextNewer = reversedMessages.getOrNull(index - 1)
                                val nextNewerDate = if (nextNewer != null && nextNewer.dateEpochMs > 0L) {
                                    Instant.ofEpochMilli(nextNewer.dateEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val nextStartsDateDivider = nextNewerDate != null && nextNewerDate != currentDate
                                val isGroupedWithNext = !nextStartsDateDivider &&
                                    nextNewer != null &&
                                    message.isIncoming == nextNewer.isIncoming

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (showDateDivider) {
                                        ChatDateDivider(
                                            label = formatChatDateDivider(message.dateEpochMs),
                                            modifier = Modifier.padding(vertical = 8.dp),
                                        )
                                    }
                                    SwipeToReplyBox(
                                        enabled = !isMultiSelectMode,
                                        onReply = { onStartReply(message) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        SmsMessageBubble(
                                            message = message,
                                            isMultiSelectMode = isMultiSelectMode,
                                            isSelected = message.id in uiState.selectedMessageIds,
                                            isHighlighted = highlightedMessageId == message.id,
                                            isGroupedWithNext = isGroupedWithNext,
                                            onToggleSelection = { onToggleMessageSelection(message.id) },
                                            onOpenMediaLightbox = { mediaUri, isGif ->
                                                lightboxMedia = mediaUri to isGif
                                            },
                                            onLongClick = {
                                                if (isMultiSelectMode) {
                                                    onToggleMessageSelection(message.id)
                                                } else {
                                                    onOpenMessageActions(message)
                                                }
                                            },
                                            onDoubleClick = {
                                                if (!isMultiSelectMode) {
                                                    onDoubleTapMessage(message)
                                                }
                                            },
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

                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollToBottom,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = bottomOverlayHeightDp + 12.dp),
                ) {
                    Surface(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(0)
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("btn_scroll_to_bottom"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Scroll to bottom",
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
                ) {
                    if (!isMultiSelectMode) {
                        if (uiState.isSearchOpen) {
                            InChatSearchBar(
                                query = uiState.searchQuery,
                                onQueryChange = onSearchQueryChange,
                                activeMatchIndex = uiState.activeSearchMatchIndex,
                                totalMatches = uiState.searchMatchIds.size,
                                onPrevMatch = onSearchPrevMatch,
                                onNextMatch = onSearchNextMatch,
                                onClose = onCloseSearch,
                            )
                        } else {
                            FloatingChatTopBar(
                                title = headerTitle,
                                subtitle = if (hasDisplayName && uiState.address.isNotBlank()) {
                                    uiState.address
                                } else {
                                    null
                                },
                                avatarTestTag = "sms_topbar_avatar",
                                onBack = onBack,
                                backButtonTestTag = "btn_sms_thread_back",
                                barTestTag = "floating_sms_top_bar",
                                trailingAction = { pillColor, borderColor ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            onClick = onOpenSearch,
                                            shape = CircleShape,
                                            color = pillColor,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            border = BorderStroke(0.5.dp, borderColor),
                                            modifier = Modifier
                                                .size(30.dp)
                                                .testTag("btn_sms_chat_search"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Search,
                                                    contentDescription = "Search in chat",
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = onToggleMute,
                                            enabled = uiState.threadId > 0L,
                                            shape = CircleShape,
                                            color = pillColor,
                                            contentColor = if (uiState.isMuted) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            border = BorderStroke(0.5.dp, borderColor),
                                            modifier = Modifier
                                                .size(30.dp)
                                                .testTag("btn_sms_toggle_mute"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (uiState.isMuted) {
                                                        MutedBellIcon
                                                    } else {
                                                        Icons.Default.Notifications
                                                    },
                                                    contentDescription = if (uiState.isMuted) {
                                                        "Unmute notifications"
                                                    } else {
                                                        "Mute notifications"
                                                    },
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (isDialablePhoneNumber(uiState.address)) {
                                            Surface(
                                                onClick = { effectiveOnDial(uiState.address) },
                                                shape = CircleShape,
                                                color = pillColor,
                                                contentColor = MaterialTheme.colorScheme.onSurface,
                                                border = BorderStroke(0.5.dp, borderColor),
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .testTag("btn_sms_dial"),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.Call,
                                                        contentDescription = "Dial",
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Surface(
                                            onClick = { showDeleteConfirmDialog = true },
                                            shape = CircleShape,
                                            color = pillColor,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            border = BorderStroke(0.5.dp, borderColor),
                                            modifier = Modifier
                                                .size(30.dp)
                                                .testTag("btn_delete_sms_thread"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Delete thread",
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (uiState.address.isNotBlank()) {
                                            Box {
                                                Surface(
                                                    onClick = { showTopBarOverflowMenu = true },
                                                    shape = CircleShape,
                                                    color = pillColor,
                                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                                    border = BorderStroke(0.5.dp, borderColor),
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .testTag("btn_sms_more_options"),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Default.MoreVert,
                                                            contentDescription = "Sender options",
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                                DropdownMenu(
                                                    expanded = showTopBarOverflowMenu,
                                                    onDismissRequest = { showTopBarOverflowMenu = false },
                                                ) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = if (uiState.isSenderBlocked) {
                                                                    "Unblock Sender"
                                                                } else {
                                                                    "Block Sender"
                                                                },
                                                            )
                                                        },
                                                        onClick = {
                                                            showTopBarOverflowMenu = false
                                                            onToggleBlockSender()
                                                        },
                                                        modifier = Modifier.testTag("menu_sms_block_sender"),
                                                    )
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = if (uiState.isSenderAllowed) {
                                                                    "Remove Always Allow"
                                                                } else {
                                                                    "Always Allow Sender"
                                                                },
                                                            )
                                                        },
                                                        onClick = {
                                                            showTopBarOverflowMenu = false
                                                            onToggleAllowSender()
                                                        },
                                                        modifier = Modifier.testTag("menu_sms_allow_sender"),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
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
                }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        bottomOverlayHeightPx = coords.size.height
                    }
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                val stagedMediaPath = uiState.stagedMediaPath
                if (!stagedMediaPath.isNullOrBlank()) {
                    val isStagedGif = uiState.stagedMediaMimeType?.contains("gif", ignoreCase = true) == true ||
                        stagedMediaPath.endsWith(".gif", ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .testTag("sms_staged_media_preview"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isStagedGif) {
                                AnimatedGifImage(
                                    source = stagedMediaPath,
                                    contentDescription = "Staged GIF",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                            } else {
                                SmsStaticImage(
                                    source = stagedMediaPath,
                                    contentDescription = "Staged photo",
                                    contentScale = ContentScale.Crop,
                                    maxDimensionPx = 256,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            Text(
                                text = if (isStagedGif) "GIF" else "Photo",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onClearStagedMedia,
                                modifier = Modifier.testTag("btn_clear_staged_media"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove attached media",
                                )
                            }
                        }
                    }
                }

                val replyingToMessage = uiState.replyingToMessage
                if (replyingToMessage != null) {
                    val replySenderName = if (!replyingToMessage.isIncoming) {
                        "You"
                    } else {
                        uiState.displayName?.takeIf { it.isNotBlank() }
                            ?: replyingToMessage.address.ifBlank { uiState.address }.ifBlank { "Contact" }
                    }
                    val replySnippet = replyingToMessage.body.trim().ifBlank {
                        if (!replyingToMessage.mediaUri.isNullOrBlank()) "[Media]" else "Message"
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .testTag("sms_reply_composer_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(32.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Replying to $replySenderName",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = replySnippet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = onCancelReply,
                                modifier = Modifier.testTag("btn_sms_cancel_reply"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel reply",
                                )
                            }
                        }
                    }
                }

                FloatingComposerBar(
                    draft = uiState.draft,
                    onDraftChange = onDraftChange,
                    placeholder = if (!stagedMediaPath.isNullOrBlank()) "Caption" else "Text message",
                    sendEnabled = (uiState.draft.isNotBlank() || !stagedMediaPath.isNullOrBlank()) && !uiState.isSending,
                    onSend = onSend,
                    inputTestTag = "input_sms_composer",
                    sendButtonTestTag = "btn_send_sms",
                    leadingAction = {
                        var showAttachMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("btn_attach_media"),
                            ) {
                                Icon(
                                    imageVector = AttachFileIcon,
                                    contentDescription = "Attach media",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.rotate(-45f),
                                )
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false },
                                modifier = Modifier.testTag("attach_menu"),
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Take Photo") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = CameraAltIcon,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showAttachMenu = false
                                        onTakePhoto()
                                    },
                                    modifier = Modifier.testTag("attach_option_camera"),
                                )
                                DropdownMenuItem(
                                    text = { Text("Photo / Gallery") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = GalleryPhotoIcon,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showAttachMenu = false
                                        onAttachClick()
                                    },
                                    modifier = Modifier.testTag("attach_menu_photo"),
                                )
                            }
                        }
                    },
                    onReceiveMediaUri = onReceiveMediaUri,
                    hasStagedMedia = !stagedMediaPath.isNullOrBlank() && !uiState.isSending,
                )
            }
        }
    }
    val activeLightbox = lightboxMedia
    if (activeLightbox != null) {
        SmsMediaLightboxDialog(
            source = activeLightbox.first,
            isGif = activeLightbox.second,
            onDismiss = { lightboxMedia = null },
        )
    }

    val actionMenuMessage = uiState.actionMenuMessage
    if (actionMenuMessage != null) {
        SmsMessageActionDialog(
            message = actionMenuMessage,
            onSendReaction = onSendReaction,
            onForward = { message -> onRequestForward(listOf(message.body)) },
            onCopy = { message ->
                if (message.body.isNotBlank()) {
                    clipboardManager.setText(AnnotatedString(message.body))
                }
                onCloseMessageActions()
            },
            onDelete = { message -> onDeleteMessage(message.id) },
            onSelectMore = { message -> onEnterSelectionMode(message.id) },
            onDismiss = onCloseMessageActions,
        )
    }

    val forwardText = uiState.showForwardDialogForText
    if (forwardText != null) {
        var recipientAddress by remember(forwardText) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismissForwardDialog,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .testTag("sms_forward_dialog"),
            title = { Text("Forward SMS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = recipientAddress,
                        onValueChange = { recipientAddress = it },
                        label = { Text("Recipient phone or address") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_sms_forward_recipient"),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = forwardText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onConfirmForward(recipientAddress) },
                    enabled = recipientAddress.isNotBlank(),
                    modifier = Modifier.testTag("btn_confirm_sms_forward"),
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissForwardDialog) {
                    Text("Cancel")
                }
            },
        )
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmsMessageBubble(
    message: SmsMessageRecord,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isHighlighted: Boolean = false,
    isGroupedWithNext: Boolean = false,
    onToggleSelection: () -> Unit,
    onOpenMediaLightbox: (String, Boolean) -> Unit = { _, _ -> },
    onLongClick: () -> Unit,
    onDoubleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appearance = LocalChatAppearance.current
    val highlightColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
        } else {
            Color.Transparent
        },
        label = "smsJumpHighlightColor",
    )
    val alignment = if (message.isIncoming) Alignment.Start else Alignment.End
    val bubbleShape = modernBubbleShape(
        isOutgoing = !message.isIncoming,
        cornerRadiusDp = appearance.messageCornerRadiusDp,
        isGroupedWithNext = isGroupedWithNext,
    )
    val containerColor = if (message.isIncoming) {
        appearance.bubbleColors.incomingContainer
    } else {
        appearance.bubbleColors.outgoingContainer
    }
    val bubbleGradient = if (message.isIncoming) {
        effectiveIncomingGradient(appearance)
    } else {
        effectiveOutgoingGradient(appearance)
    }
    val contentColor = if (message.isIncoming) {
        appearance.bubbleColors.incomingContent
    } else {
        appearance.bubbleColors.outgoingContent
    }
    val messageBodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = appearance.messageTextSizeSp.sp,
        lineHeight = (appearance.messageTextSizeSp * 1.35f).sp,
    )

    val rowBackground = when {
        isMultiSelectMode && isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        highlightColor != Color.Transparent -> highlightColor.copy(alpha = highlightColor.alpha * 0.45f)
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBackground)
            .then(
                if (isMultiSelectMode) {
                    Modifier.clickable { onToggleSelection() }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isMultiSelectMode) {
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                    )
                    .border(
                        width = 2.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    )
                    .testTag("sms_select_checkbox_${message.id}"),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = alignment,
        ) {
            ChatBubbleBox(
                solidColor = containerColor,
                gradientColors = bubbleGradient,
                shape = bubbleShape,
                modifier = Modifier.widthIn(max = 300.dp),
                afterBackgroundModifier = Modifier
                    .combinedClickable(
                        onClick = {
                            if (isMultiSelectMode) {
                                onToggleSelection()
                            }
                        },
                        onLongClick = onLongClick,
                        onDoubleClick = if (isMultiSelectMode) null else onDoubleClick,
                    )
                    .testTag("sms_message_${message.id}"),
            ) {
                CompositionLocalProvider(LocalContentColor provides contentColor) {
                    val showMeta = message.dateEpochMs > 0L || !message.isIncoming
                    val mediaUri = message.mediaUri?.takeIf { it.isNotBlank() }
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (mediaUri != null) {
                            val isGif = message.mediaMimeType?.contains("gif", ignoreCase = true) == true ||
                                mediaUri.endsWith(".gif", ignoreCase = true)
                            var mediaDimensions by remember(mediaUri) {
                                mutableStateOf<Pair<Int, Int>?>(null)
                            }
                            LaunchedEffect(mediaUri) {
                                mediaDimensions = resolveSmsMediaDimensions(context, mediaUri)
                            }
                            val (boxWidthDp, boxHeightDp) = remember(mediaDimensions) {
                                computeBoundedMediaSizeDp(
                                    widthPx = mediaDimensions?.first,
                                    heightPx = mediaDimensions?.second,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(width = boxWidthDp.dp, height = boxHeightDp.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clipToBounds()
                                    .background(contentColor.copy(alpha = 0.08f))
                                    .combinedClickable(
                                        onClick = {
                                            if (isMultiSelectMode) {
                                                onToggleSelection()
                                            } else {
                                                onOpenMediaLightbox(mediaUri, isGif)
                                            }
                                        },
                                        onLongClick = onLongClick,
                                    )
                                    .testTag("sms_media_bubble_${message.id}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isGif) {
                                    AnimatedGifImage(
                                        source = mediaUri,
                                        contentDescription = "GIF attachment",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp),
                                    ) {
                                        Text(
                                            text = "GIF",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                } else {
                                    SmsStaticImage(
                                        source = mediaUri,
                                        contentDescription = "Photo attachment",
                                        contentScale = ContentScale.Crop,
                                        maxDimensionPx = 512,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }

                        if (message.body.isNotBlank()) {
                            CompactMessageTextWithMeta(
                                text = message.body,
                                textColor = contentColor,
                                textStyle = messageBodyStyle,
                                showMeta = showMeta,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                SmsMessageMeta(
                                    message = message,
                                    contentColor = contentColor,
                                    context = context,
                                )
                            }
                        } else if (showMeta) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                SmsMessageMeta(
                                    message = message,
                                    contentColor = contentColor,
                                    context = context,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmsMessageMeta(
    message: SmsMessageRecord,
    contentColor: Color,
    context: Context,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (message.dateEpochMs > 0L) {
            Text(
                text = formatChatTime(context, message.dateEpochMs),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Normal,
                color = contentColor.copy(alpha = 0.75f),
            )
        }
        if (!message.isIncoming) {
            MessageDeliveryStatusIcon(
                status = message.deliveryStatus,
                messageId = message.id,
                tint = contentColor.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
private fun SmsStaticImage(
    source: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    maxDimensionPx: Int = 512,
) {
    val context = LocalContext.current
    var bitmap by remember(source, maxDimensionPx) {
        mutableStateOf<ImageBitmap?>(
            LocalBitmapCache.getCached(source, maxDimensionPx),
        )
    }

    LaunchedEffect(source, maxDimensionPx) {
        if (source.isNotBlank() && bitmap == null) {
            bitmap = LocalBitmapCache.loadDownsampledBitmapFromSource(
                context = context,
                source = source,
                maxDimensionPx = maxDimensionPx,
            )
        }
    }

    val loadedBitmap = bitmap
    if (loadedBitmap != null) {
        Image(
            bitmap = loadedBitmap,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "📷",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
internal fun SmsMediaLightboxDialog(
    source: String,
    isGif: Boolean,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .testTag("sms_media_lightbox"),
        ) {
            ZoomableMediaContainer(
                modifier = Modifier.fillMaxSize(),
            ) {
                if (isGif) {
                    AnimatedGifImage(
                        source = source,
                        contentDescription = "GIF preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("sms_lightbox_gif"),
                    )
                } else {
                    SmsStaticImage(
                        source = source,
                        contentDescription = "Photo preview",
                        contentScale = ContentScale.Fit,
                        maxDimensionPx = 2048,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("sms_lightbox_image"),
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .testTag("btn_close_sms_lightbox"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White,
                )
            }
        }
    }
}

private suspend fun resolveSmsMediaDimensions(
    context: Context,
    source: String,
): Pair<Int, Int>? {
    if (source.isBlank()) return null
    return withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            if (source.startsWith("content://") || source.startsWith("file://")) {
                context.contentResolver.openInputStream(Uri.parse(source))?.use { stream ->
                    try {
                        BitmapFactory.decodeStream(stream, null, bounds)
                    } finally {
                        if (stream is ByteArrayInputStream) {
                            stream.reset()
                        }
                    }
                }
            } else {
                val file = File(source)
                if (file.exists() && file.isFile) {
                    BitmapFactory.decodeFile(source, bounds)
                }
            }
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                bounds.outWidth to bounds.outHeight
            } else {
                null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsMessageActionDialog(
    message: SmsMessageRecord,
    onSendReaction: (SmsMessageRecord, String) -> Unit,
    onForward: (SmsMessageRecord) -> Unit,
    onCopy: (SmsMessageRecord) -> Unit,
    onDelete: (SmsMessageRecord) -> Unit,
    onSelectMore: (SmsMessageRecord) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("sms_message_action_dialog"),
        title = {
            Text(
                text = message.body.ifBlank { "Message" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SMS_QUICK_REACTION_EMOJIS.forEach { emoji ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSendReaction(message, emoji) }
                                .testTag("sms_quick_react_$emoji"),
                        ) {
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                TextButton(
                    onClick = { onForward(message) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_sms_forward_message"),
                ) {
                    Text("Forward", modifier = Modifier.fillMaxWidth())
                }
                TextButton(
                    onClick = { onCopy(message) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_sms_copy_message"),
                ) {
                    Text("Copy", modifier = Modifier.fillMaxWidth())
                }
                TextButton(
                    onClick = { onDelete(message) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_sms_delete_message"),
                ) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    onClick = { onSelectMore(message) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_sms_select_more"),
                ) {
                    Text("Select more", modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

private fun hasSendSmsPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.SEND_SMS,
    ) == PackageManager.PERMISSION_GRANTED
}
