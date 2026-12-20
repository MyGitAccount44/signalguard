package com.tgspamshield.ui.telegram

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.ui.common.ChatDateDivider
import com.tgspamshield.ui.common.ConversationAvatar
import com.tgspamshield.ui.common.FloatingComposerBar
import com.tgspamshield.ui.common.formatChatDateDivider
import com.tgspamshield.ui.common.modernBubbleShape
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TG_MESSAGE_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private val QUICK_REACTION_EMOJIS = listOf("👍", "❤️", "😂", "🔥", "😮")

@Composable
fun TelegramChatRoute(
    viewModel: TelegramChatViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                stageUriToCacheFile(context, uri)?.let(viewModel::attachPhoto)
            }
        }
    }

    TelegramChatContent(
        uiState = uiState,
        onBack = onBack,
        onOpenInTelegram = {
            runCatching {
                val peerId = uiState.peerUserId
                val uri = Uri.parse(
                    if (peerId != null && peerId > 0L) {
                        "tg://openmessage?user_id=$peerId"
                    } else {
                        "tg://"
                    },
                )
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
        onDraftChange = viewModel::onDraftChange,
        onSend = viewModel::sendMessage,
        onDismissError = viewModel::dismissError,
        onRequestMediaDownload = viewModel::requestMediaDownload,
        onOpenLightbox = viewModel::openLightbox,
        onCloseLightbox = viewModel::closeLightbox,
        onOpenMessageActions = viewModel::openMessageActions,
        onCloseMessageActions = viewModel::closeMessageActions,
        onStartReply = viewModel::startReply,
        onCancelReply = viewModel::cancelReply,
        onToggleReaction = viewModel::toggleReaction,
        onPickPhoto = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        },
        onClearPendingPhoto = viewModel::clearPendingPhoto,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramChatContent(
    uiState: TelegramChatUiState,
    onBack: () -> Unit,
    onOpenInTelegram: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onDismissError: () -> Unit,
    onRequestMediaDownload: (Int) -> Unit = {},
    onOpenLightbox: (String) -> Unit = {},
    onCloseLightbox: () -> Unit = {},
    onOpenMessageActions: (TelegramChatMessage) -> Unit = {},
    onCloseMessageActions: () -> Unit = {},
    onStartReply: (TelegramChatMessage) -> Unit = {},
    onCancelReply: () -> Unit = {},
    onToggleReaction: (TelegramChatMessage, String) -> Unit = { _, _ -> },
    onPickPhoto: () -> Unit = {},
    onClearPendingPhoto: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val headerTitle = uiState.title.ifBlank { "Telegram Chat" }
    val kindSubtitle = when (uiState.kind) {
        TelegramChatKind.PRIVATE -> "Direct Message"
        TelegramChatKind.BASIC_GROUP, TelegramChatKind.SUPERGROUP -> "Group"
        TelegramChatKind.CHANNEL -> "Channel"
    }
    val showSenderNameInBubbles =
        uiState.kind == TelegramChatKind.BASIC_GROUP || uiState.kind == TelegramChatKind.SUPERGROUP

    val lightboxPath = uiState.lightboxPhotoPath
    if (lightboxPath != null) {
        PhotoLightboxDialog(
            photoPath = lightboxPath,
            onDismiss = onCloseLightbox,
        )
    }

    val actionMenuMessage = uiState.actionMenuMessage
    if (actionMenuMessage != null) {
        MessageActionDialog(
            message = actionMenuMessage,
            allowReply = uiState.kind != TelegramChatKind.CHANNEL,
            onToggleReaction = onToggleReaction,
            onReply = onStartReply,
            onDismiss = onCloseMessageActions,
        )
    }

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
                        Text(
                            text = kindSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("btn_tg_chat_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenInTelegram,
                        modifier = Modifier.testTag("btn_open_in_telegram"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Open in Telegram",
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
                            text = "No messages in this chat yet.",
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
                                val currentDate = if (message.timestampEpochMs > 0L) {
                                    Instant.ofEpochMilli(message.timestampEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val previousMessage = if (index > 0) uiState.messages[index - 1] else null
                                val previousDate = if (previousMessage != null && previousMessage.timestampEpochMs > 0L) {
                                    Instant.ofEpochMilli(previousMessage.timestampEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val showDateDivider = currentDate != null && (index == 0 || currentDate != previousDate)
                                val isGroupedWithPrevious = !showDateDivider &&
                                    previousMessage != null &&
                                    isSameTelegramSender(previousMessage, message)

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (showDateDivider) {
                                        ChatDateDivider(
                                            label = formatChatDateDivider(message.timestampEpochMs),
                                            modifier = Modifier.padding(vertical = 8.dp),
                                        )
                                    }
                                    TelegramMessageBubble(
                                        message = message,
                                        showSenderName = showSenderNameInBubbles && !isGroupedWithPrevious,
                                        showSenderAvatarColumn = showSenderNameInBubbles && !message.isOutgoing,
                                        showSenderAvatar = showSenderNameInBubbles && !message.isOutgoing && !isGroupedWithPrevious,
                                        downloadedPaths = uiState.downloadedPaths,
                                        onRequestMediaDownload = onRequestMediaDownload,
                                        onOpenLightbox = onOpenLightbox,
                                        onOpenMessageActions = onOpenMessageActions,
                                        onToggleReaction = onToggleReaction,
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

            if (uiState.kind == TelegramChatKind.CHANNEL) {
                HorizontalDivider()
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tg_channel_readonly_footer"),
                ) {
                    Text(
                        text = "Read-only channel — open in Telegram to interact",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            } else {
                val replyingTo = uiState.replyingTo
                if (replyingTo != null) {
                    HorizontalDivider()
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reply_composer_banner"),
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
                                    text = "Replying to ${replyingTo.senderName.ifBlank { "message" }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = replyingTo.text.ifBlank { "[Media]" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = onCancelReply,
                                modifier = Modifier.testTag("btn_cancel_reply"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel reply",
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }

                val pendingPhotoPath = uiState.pendingPhotoPath
                if (pendingPhotoPath != null) {
                    HorizontalDivider()
                    var thumbBitmap by remember(pendingPhotoPath) {
                        mutableStateOf(LocalBitmapCache.getCached(pendingPhotoPath, 256))
                    }
                    LaunchedEffect(pendingPhotoPath) {
                        if (thumbBitmap == null) {
                            thumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                                path = pendingPhotoPath,
                                maxDimensionPx = 256,
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pending_photo_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val decodedThumb = thumbBitmap
                            if (decodedThumb != null) {
                                Image(
                                    bitmap = decodedThumb,
                                    contentDescription = "Attached photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                            } else {
                                Text(
                                    text = "📷",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Text(
                                text = "Photo attached",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onClearPendingPhoto,
                                modifier = Modifier.testTag("btn_clear_pending_photo"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove attached photo",
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }

                FloatingComposerBar(
                    draft = uiState.draft,
                    onDraftChange = onDraftChange,
                    placeholder = if (pendingPhotoPath != null) "Caption" else "Message",
                    sendEnabled = (uiState.draft.isNotBlank() || pendingPhotoPath != null) && !uiState.isSending,
                    onSend = onSend,
                    inputTestTag = "input_tg_message",
                    sendButtonTestTag = "btn_tg_send",
                    leadingAction = {
                        IconButton(
                            onClick = onPickPhoto,
                            modifier = Modifier.testTag("btn_attach_photo"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Attach photo",
                            )
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TelegramMessageBubble(
    message: TelegramChatMessage,
    showSenderName: Boolean,
    showSenderAvatarColumn: Boolean,
    showSenderAvatar: Boolean,
    downloadedPaths: Map<Int, String>,
    onRequestMediaDownload: (Int) -> Unit,
    onOpenLightbox: (String) -> Unit,
    onOpenMessageActions: (TelegramChatMessage) -> Unit,
    onToggleReaction: (TelegramChatMessage, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isIncoming = !message.isOutgoing
    val alignment = if (isIncoming) Alignment.Start else Alignment.End
    val bubbleShape = modernBubbleShape(isOutgoing = message.isOutgoing)
    val containerColor = if (isIncoming) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isIncoming) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    val bubbleColumn: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(
            modifier = columnModifier,
            horizontalAlignment = alignment,
        ) {
        if (isIncoming && showSenderName && message.senderName.isNotBlank()) {
            Text(
                text = message.senderName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
            )
        }

        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(color = containerColor, shape = bubbleShape)
                .combinedClickable(
                    onClick = { onOpenMessageActions(message) },
                    onLongClick = { onOpenMessageActions(message) },
                ),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                val replyPreview = message.replyPreview
                if (replyPreview != null) {
                    Surface(
                        color = contentColor.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("reply_preview_${message.id}"),
                    ) {
                        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                if (replyPreview.senderName.isNotBlank()) {
                                    Text(
                                        text = replyPreview.senderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (replyPreview.snippet.isNotBlank()) {
                                    Text(
                                        text = replyPreview.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                val media = message.media
                when {
                    media != null && media.kind == TelegramMediaKind.PHOTO -> {
                        val effectivePath = media.localPath?.takeIf { it.isNotBlank() }
                            ?: downloadedPaths[media.fileId]

                        if (effectivePath == null) {
                            LaunchedEffect(media.fileId) {
                                onRequestMediaDownload(media.fileId)
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = 200.dp, height = 140.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(contentColor.copy(alpha = 0.08f))
                                    .testTag("media_photo_loading_${message.id}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            }
                        } else {
                            var bitmap by remember(effectivePath) {
                                mutableStateOf(LocalBitmapCache.getCached(effectivePath))
                            }
                            LaunchedEffect(effectivePath) {
                                if (bitmap == null) {
                                    bitmap = LocalBitmapCache.loadDownsampledBitmap(effectivePath)
                                }
                            }
                            val decodedBitmap = bitmap
                            if (decodedBitmap != null) {
                                Image(
                                    bitmap = decodedBitmap,
                                    contentDescription = "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onOpenLightbox(effectivePath) }
                                        .testTag("media_photo_${message.id}"),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(width = 200.dp, height = 140.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(contentColor.copy(alpha = 0.08f))
                                        .testTag("media_photo_loading_${message.id}"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "📷 Photo",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = contentColor.copy(alpha = 0.75f),
                                    )
                                }
                            }
                        }

                        val caption = message.text.trim()
                        if (caption.isNotEmpty() && caption != "[Photo]" && caption != "[Media]") {
                            Text(
                                text = caption,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    media != null && media.kind != TelegramMediaKind.NONE -> {
                        Surface(
                            color = contentColor.copy(alpha = 0.12f),
                            contentColor = contentColor,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("media_card_${message.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (media.kind == TelegramMediaKind.VIDEO ||
                                    media.kind == TelegramMediaKind.VOICE_NOTE ||
                                    media.kind == TelegramMediaKind.AUDIO
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    val badgeEmoji = when (media.kind) {
                                        TelegramMediaKind.DOCUMENT -> "📄"
                                        TelegramMediaKind.ANIMATION -> "🎬"
                                        TelegramMediaKind.STICKER -> "✨"
                                        else -> "📎"
                                    }
                                    Text(
                                        text = badgeEmoji,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                                Text(
                                    text = formatRichMediaLabel(media),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        val caption = message.text.trim()
                        val isBracketedLabel = caption.startsWith("[") && caption.endsWith("]")
                        if (caption.isNotEmpty() && !isBracketedLabel) {
                            Text(
                                text = caption,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    message.isMediaPlaceholder -> {
                        val trimmedText = message.text.trim()
                        val isBracketedLabel = trimmedText.startsWith("[") && trimmedText.endsWith("]")
                        val pillLabel = if (isBracketedLabel) trimmedText else "[Media]"
                        Surface(
                            color = contentColor.copy(alpha = 0.12f),
                            contentColor = contentColor,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = pillLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        if (trimmedText.isNotEmpty() && !isBracketedLabel) {
                            Text(
                                text = trimmedText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                    if (message.timestampEpochMs > 0L) {
                        Text(
                            text = formatTgMessageTimestamp(message.timestampEpochMs),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Normal,
                            color = contentColor.copy(alpha = 0.75f),
                            modifier = Modifier.align(Alignment.End),
                        )
                    }
                }
            }
        }

        if (message.reactions.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .widthIn(max = 300.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                message.reactions.forEach { reaction ->
                    val chipContainer = if (reaction.isChosen) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                    val chipContent = if (reaction.isChosen) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val chipBorder = if (reaction.isChosen) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    }
                    Surface(
                        color = chipContainer,
                        contentColor = chipContent,
                        shape = RoundedCornerShape(12.dp),
                        border = chipBorder,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleReaction(message, reaction.emoji) }
                            .testTag("reaction_chip_${message.id}_${reaction.emoji}"),
                    ) {
                        Text(
                            text = "${reaction.emoji} ${reaction.count}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (reaction.isChosen) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        }
    }

    if (showSenderAvatarColumn) {
        val resolvedSenderAvatarPath = message.senderAvatarLocalPath?.takeIf { it.isNotBlank() }
            ?: message.senderAvatarFileId?.let { downloadedPaths[it] }
        Row(
            modifier = modifier
                .fillMaxWidth()
                .testTag("tg_message_${message.id}"),
            verticalAlignment = Alignment.Top,
        ) {
            if (showSenderAvatar) {
                ConversationAvatar(
                    title = message.senderName,
                    source = null,
                    avatarLocalPath = resolvedSenderAvatarPath,
                    size = 32.dp,
                    modifier = Modifier.testTag("sender_avatar_${message.id}"),
                )
            } else {
                Spacer(modifier = Modifier.width(32.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
            bubbleColumn(Modifier.weight(1f))
        }
    } else {
        bubbleColumn(
            modifier
                .fillMaxWidth()
                .testTag("tg_message_${message.id}"),
        )
    }
}

@Composable
private fun PhotoLightboxDialog(
    photoPath: String,
    onDismiss: () -> Unit,
) {
    var bitmap by remember(photoPath) {
        mutableStateOf(LocalBitmapCache.getCached(photoPath, 2048))
    }
    LaunchedEffect(photoPath) {
        if (bitmap == null) {
            bitmap = LocalBitmapCache.loadDownsampledBitmap(
                path = photoPath,
                maxDimensionPx = 2048,
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            val decodedBitmap = bitmap
            if (decodedBitmap != null) {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = "Photo preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("lightbox_image"),
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .testTag("btn_close_lightbox"),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageActionDialog(
    message: TelegramChatMessage,
    allowReply: Boolean,
    onToggleReaction: (TelegramChatMessage, String) -> Unit,
    onReply: (TelegramChatMessage) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("message_action_dialog"),
        title = {
            Text(
                text = message.senderName.ifBlank { "Message" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QUICK_REACTION_EMOJIS.forEach { emoji ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onToggleReaction(message, emoji) }
                                .testTag("quick_react_$emoji"),
                        ) {
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                if (allowReply) {
                    TextButton(
                        onClick = { onReply(message) },
                        modifier = Modifier.testTag("btn_reply_message"),
                    ) {
                        Text("Reply")
                    }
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

private fun formatRichMediaLabel(media: TelegramMediaInfo): String {
    val duration = media.durationSec?.takeIf { it > 0 }?.let(::formatDuration)
    val fileName = media.fileName?.trim()?.takeIf { it.isNotEmpty() }
    return when (media.kind) {
        TelegramMediaKind.VOICE_NOTE -> {
            if (duration != null) "Voice note • $duration" else "Voice note"
        }
        TelegramMediaKind.AUDIO -> {
            listOfNotNull("Audio", fileName, duration).joinToString(" • ")
        }
        TelegramMediaKind.DOCUMENT -> {
            if (fileName != null) "Document • $fileName" else "Document"
        }
        TelegramMediaKind.VIDEO -> {
            if (duration != null) "Video • $duration" else "Video"
        }
        TelegramMediaKind.ANIMATION -> "GIF"
        TelegramMediaKind.STICKER -> "Sticker"
        TelegramMediaKind.PHOTO -> "Photo"
        TelegramMediaKind.NONE -> "Media"
    }
}

private fun formatDuration(durationSec: Int): String {
    val safeSec = durationSec.coerceAtLeast(0)
    val hours = safeSec / 3600
    val minutes = (safeSec % 3600) / 60
    val seconds = safeSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private fun isSameTelegramSender(
    previous: TelegramChatMessage,
    current: TelegramChatMessage,
): Boolean {
    if (previous.isOutgoing != current.isOutgoing) return false
    if (current.isOutgoing) return true
    val prevId = previous.senderUserId
    val currId = current.senderUserId
    if (prevId != null && currId != null) {
        return prevId == currId
    }
    return previous.senderName == current.senderName
}

private fun formatTgMessageTimestamp(epochMs: Long): String {
    return TG_MESSAGE_TIMESTAMP_FORMATTER
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMs))
}
