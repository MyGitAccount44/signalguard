package com.tgspamshield.ui.telegram

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.data.audio.VoiceNoteRecorder
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.data.telegram.normalizeTelegramReactionEmoji
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.messaging.UserPresenceFormatter
import com.tgspamshield.domain.messaging.VoiceWaveformCodec
import com.tgspamshield.domain.messaging.extractReplyThumbnail
import com.tgspamshield.domain.messaging.formatGroupMemberCount
import com.tgspamshield.domain.messaging.formatReplyMediaSnippet
import com.tgspamshield.domain.messaging.isEditableByUser
import com.tgspamshield.domain.messaging.resolveTelegramDeliveryStatus
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.ui.common.AttachFileIcon
import com.tgspamshield.ui.common.CameraAltIcon
import com.tgspamshield.ui.common.ChatBubbleBox
import com.tgspamshield.ui.common.ChatDateDivider
import com.tgspamshield.ui.common.ChatWallpaperBackground
import com.tgspamshield.ui.common.CompactMessageTextWithMeta
import com.tgspamshield.ui.common.ConversationAvatar
import com.tgspamshield.ui.common.FloatingChatTopBar
import com.tgspamshield.ui.common.FloatingComposerBar
import com.tgspamshield.ui.common.InChatSearchBar
import com.tgspamshield.ui.common.InlineVideoPlayerView
import com.tgspamshield.ui.common.LinkifiedMessageText
import com.tgspamshield.ui.common.LoopingGifVideoView
import com.tgspamshield.ui.common.MessageDeliveryStatusIcon
import com.tgspamshield.ui.common.MutedBellIcon
import com.tgspamshield.ui.common.ReceiptScheduleIcon
import com.tgspamshield.ui.common.SwipeToReplyBox
import com.tgspamshield.ui.common.TelegramLinkPreviewCard
import com.tgspamshield.ui.common.VideoLightboxDialog
import com.tgspamshield.ui.common.VoiceNotePlayerCard
import com.tgspamshield.ui.common.VoicePlaybackManager
import com.tgspamshield.ui.common.ZoomableMediaContainer
import com.tgspamshield.ui.common.computeBoundedMediaSizeDp
import com.tgspamshield.ui.common.copyUriToShareCacheAsync
import com.tgspamshield.ui.common.formatChatDateDivider
import com.tgspamshield.ui.common.formatChatTime
import com.tgspamshield.ui.common.modernBubbleShape
import com.tgspamshield.ui.common.senderAccentColor
import com.tgspamshield.ui.theme.LocalChatAppearance
import com.tgspamshield.ui.theme.effectiveIncomingGradient
import com.tgspamshield.ui.theme.effectiveOutgoingGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val QUICK_REACTION_EMOJIS = TelegramClient.DEFAULT_TELEGRAM_REACTIONS

@Composable
fun TelegramChatRoute(
    viewModel: TelegramChatViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenChat: ((TelegramChatSummary) -> Unit)? = null,
    onPickPhotoOverride: (() -> Unit)? = null,
    onTakePhotoOverride: (() -> Unit)? = null,
    onPickDocumentOverride: (((Uri?) -> Unit) -> Unit)? = null,
    onOpenUrlOverride: ((String) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null && file.exists() && file.length() > 0L) {
            viewModel.sendPhotoMessages(listOf(file.absolutePath))
        } else {
            file?.delete()
        }
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val paths = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri -> stageUriToCacheFile(context, uri) }
                }
                if (paths.isNotEmpty()) {
                    viewModel.sendPhotoMessages(paths)
                }
            }
        }
    }
    val handlePickedDocumentUri: (Uri?) -> Unit = { uri ->
        if (uri != null) {
            scope.launch {
                copyUriToShareCacheAsync(context, uri)?.let { copied ->
                    viewModel.sendDocument(copied.file.absolutePath)
                }
            }
        }
    }
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = handlePickedDocumentUri,
    )

    val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }
    var isRecordingVoice by remember(uiState.chatId) { mutableStateOf(false) }
    var voiceRecordingStartedAtMs by remember(uiState.chatId) { mutableLongStateOf(0L) }
    var voiceRecordingElapsedSec by remember(uiState.chatId) { mutableIntStateOf(0) }
    var voiceRecordingAmplitudes by remember(uiState.chatId) { mutableStateOf<List<Float>>(emptyList()) }

    fun startVoiceRecording() {
        if (voiceRecorder.start()) {
            voiceRecordingStartedAtMs = System.currentTimeMillis()
            voiceRecordingElapsedSec = 0
            voiceRecordingAmplitudes = emptyList()
            isRecordingVoice = true
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Unable to start voice recording.")
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceRecording()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is required to record voice notes.")
            }
        }
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            while (isRecordingVoice) {
                val amp = voiceRecorder.sampleNormalizedAmplitude()
                voiceRecordingAmplitudes = (voiceRecordingAmplitudes + amp).takeLast(40)
                voiceRecordingElapsedSec = ((System.currentTimeMillis() - voiceRecordingStartedAtMs) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)
                delay(100L)
            }
        }
    }

    DisposableEffect(voiceRecorder) {
        onDispose {
            voiceRecorder.cancel()
            VoicePlaybackManager.stopAll()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is TelegramChatEffect.OpenUrl -> {
                    if (onOpenUrlOverride != null) {
                        onOpenUrlOverride(effect.url)
                    } else {
                        runCatching { uriHandler.openUri(effect.url) }
                    }
                }
                is TelegramChatEffect.CopyToClipboard -> {
                    clipboardManager.setText(AnnotatedString(effect.text))
                }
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
        onDismissStatusMessage = viewModel::dismissStatusMessage,
        onRequestMediaDownload = viewModel::requestMediaDownload,
        onOpenLightbox = { path -> viewModel.openLightbox(path, isAnimation = false) },
        onOpenAnimationLightbox = { path -> viewModel.openLightbox(path, isAnimation = true) },
        onCloseLightbox = viewModel::closeLightbox,
        onPlayVideo = viewModel::playOrDownloadVideo,
        onCloseVideoLightbox = viewModel::closeVideoLightbox,
        onOpenMessageActions = viewModel::openMessageActions,
        onCloseMessageActions = viewModel::closeMessageActions,
        onStartReply = viewModel::startReply,
        onCancelReply = viewModel::cancelReply,
        onToggleReaction = viewModel::toggleReaction,
        onPickPhoto = {
            if (onPickPhotoOverride != null) {
                onPickPhotoOverride()
            } else {
                photoPickerLauncher.launch(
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
        onPickDocument = {
            if (onPickDocumentOverride != null) {
                onPickDocumentOverride(handlePickedDocumentUri)
            } else {
                documentPickerLauncher.launch(arrayOf("*/*"))
            }
        },
        onClearPendingPhoto = viewModel::clearPendingPhoto,
        onDoubleTapMessage = viewModel::applyDefaultReaction,
        onEnterSelectionMode = viewModel::enterSelectionMode,
        onToggleMessageSelection = viewModel::toggleMessageSelection,
        onClearSelection = viewModel::clearSelection,
        onStartEdit = viewModel::startEdit,
        onCancelEdit = viewModel::cancelEdit,
        onRequestForward = viewModel::requestForward,
        onConfirmForward = viewModel::confirmForward,
        onDismissForwardPicker = viewModel::dismissForwardPicker,
        onRequestDelete = viewModel::requestDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissDeleteDialog = viewModel::dismissDeleteDialog,
        onSelectMention = viewModel::onSelectMention,
        onSelectQuickBot = viewModel::onSelectQuickBot,
        onSelectInlineResult = viewModel::onSelectInlineResult,
        onInspectMessageReactions = viewModel::inspectMessageReactions,
        onFilterInspectedReactions = viewModel::filterInspectedReactions,
        onDismissReactionInspector = viewModel::dismissReactionInspector,
        onLoadOlderMessages = viewModel::loadOlderMessages,
        onMentionClick = { mention ->
            viewModel.onMentionClick(
                mention = mention,
                onOpenChat = onOpenChat,
                onFallbackCopy = { formatted ->
                    clipboardManager.setText(AnnotatedString(formatted))
                },
            )
        },
        onInlineButtonClick = viewModel::onInlineButtonClick,
        onDismissCallbackAlert = viewModel::dismissCallbackAlert,
        onReplyKeyboardButtonClick = viewModel::onReplyKeyboardButtonClick,
        onToggleReplyKeyboard = viewModel::toggleReplyKeyboard,
        onLoadStickerPacks = viewModel::loadStickerPacks,
        onSelectStickerPack = viewModel::loadStickerSet,
        onSendSticker = viewModel::sendSticker,
        onOpenSearch = viewModel::openSearch,
        onCloseSearch = viewModel::closeSearch,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSearchPrevMatch = viewModel::prevSearchMatch,
        onSearchNextMatch = viewModel::nextSearchMatch,
        onPinMessage = viewModel::pinMessage,
        onUnpinMessage = viewModel::unpinMessage,
        onSendScheduledMessage = viewModel::sendScheduledMessage,
        onCancelScheduledMessage = viewModel::cancelScheduledMessage,
        onSendScheduledMessageNow = viewModel::sendScheduledMessageNow,
        onToggleMute = viewModel::toggleMute,
        isRecordingVoice = isRecordingVoice,
        voiceRecordingElapsedSec = voiceRecordingElapsedSec,
        voiceRecordingAmplitudes = voiceRecordingAmplitudes,
        onStartVoiceRecord = {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startVoiceRecording()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onCancelVoiceRecord = {
            voiceRecorder.cancel()
            isRecordingVoice = false
            voiceRecordingElapsedSec = 0
            voiceRecordingAmplitudes = emptyList()
        },
        onSendVoiceRecord = {
            val recorded = voiceRecorder.stop()
            isRecordingVoice = false
            voiceRecordingElapsedSec = 0
            voiceRecordingAmplitudes = emptyList()
            if (recorded != null) {
                val waveform = VoiceWaveformCodec.encodeTdLibWaveform(recorded.amplitudes)
                viewModel.sendVoiceNote(
                    filePath = recorded.filePath,
                    durationSec = recorded.durationSec,
                    waveform = waveform,
                )
            }
        },
        snackbarHostState = snackbarHostState,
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
    onDismissStatusMessage: () -> Unit = {},
    onRequestMediaDownload: (Int) -> Unit = {},
    onOpenLightbox: (String) -> Unit = {},
    onOpenAnimationLightbox: (String) -> Unit = onOpenLightbox,
    onCloseLightbox: () -> Unit = {},
    onPlayVideo: (TelegramMediaInfo) -> Unit = {},
    onCloseVideoLightbox: () -> Unit = {},
    onOpenMessageActions: (TelegramChatMessage) -> Unit = {},
    onCloseMessageActions: () -> Unit = {},
    onStartReply: (TelegramChatMessage) -> Unit = {},
    onCancelReply: () -> Unit = {},
    onToggleReaction: (TelegramChatMessage, String) -> Unit = { _, _ -> },
    onPickPhoto: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onClearPendingPhoto: () -> Unit = {},
    onDoubleTapMessage: (TelegramChatMessage) -> Unit = {},
    onEnterSelectionMode: (Long) -> Unit = {},
    onToggleMessageSelection: (Long) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onStartEdit: (TelegramChatMessage) -> Unit = {},
    onCancelEdit: () -> Unit = {},
    onRequestForward: (List<Long>) -> Unit = {},
    onConfirmForward: (Long) -> Unit = {},
    onDismissForwardPicker: () -> Unit = {},
    onRequestDelete: (List<Long>) -> Unit = {},
    onConfirmDelete: (Boolean) -> Unit = {},
    onDismissDeleteDialog: () -> Unit = {},
    onSelectMention: (String) -> Unit = {},
    onSelectQuickBot: (String) -> Unit = {},
    onSelectInlineResult: (TelegramInlineResult) -> Unit = {},
    onInspectMessageReactions: (Long, String?) -> Unit = { _, _ -> },
    onFilterInspectedReactions: (String?) -> Unit = {},
    onDismissReactionInspector: () -> Unit = {},
    onLoadOlderMessages: () -> Unit = {},
    onMentionClick: ((String) -> Unit)? = null,
    onInlineButtonClick: (Long, Int, Int, TelegramInlineKeyboardButton) -> Unit = { _, _, _, _ -> },
    onDismissCallbackAlert: () -> Unit = {},
    onReplyKeyboardButtonClick: (String) -> Unit = {},
    onToggleReplyKeyboard: () -> Unit = {},
    onLoadStickerPacks: () -> Unit = {},
    onSelectStickerPack: (Long) -> Unit = {},
    onSendSticker: (TelegramStickerItem) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSearchPrevMatch: () -> Unit = {},
    onSearchNextMatch: () -> Unit = {},
    onPinMessage: (Long, Boolean) -> Unit = { _, _ -> },
    onUnpinMessage: (Long) -> Unit = {},
    onSendScheduledMessage: (Int) -> Unit = {},
    onCancelScheduledMessage: (Long) -> Unit = {},
    onSendScheduledMessageNow: (Long) -> Unit = {},
    onToggleMute: () -> Unit = {},
    isRecordingVoice: Boolean = false,
    voiceRecordingElapsedSec: Int = 0,
    voiceRecordingAmplitudes: List<Float> = emptyList(),
    onStartVoiceRecord: () -> Unit = {},
    onCancelVoiceRecord: () -> Unit = {},
    onSendVoiceRecord: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val appearance = LocalChatAppearance.current
    val coroutineScope = rememberCoroutineScope()
    val reversedMessages = remember(uiState.messages) { uiState.messages.asReversed() }
    val showScrollToBottom by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.totalItemsCount > 0 &&
                listState.firstVisibleItemIndex > 2
        }
    }
    val effectiveOnMentionClick: (String) -> Unit = onMentionClick ?: { mention ->
        val normalized = if (mention.startsWith("@")) mention else "@$mention"
        clipboardManager.setText(AnnotatedString(normalized))
        coroutineScope.launch {
            snackbarHostState.showSnackbar("Copied $normalized")
        }
    }
    val isMultiSelectMode = uiState.selectedMessageIds.isNotEmpty()
    val selectedMessages = remember(uiState.messages, uiState.selectedMessageIds) {
        uiState.messages.filter { it.id in uiState.selectedMessageIds }
    }
    val selectedIds = remember(selectedMessages) {
        selectedMessages.map { it.id }
    }

    var activeInlineVideoMessageId by remember(uiState.chatId) { mutableStateOf<Long?>(null) }
    var inlineVideoMuted by remember(uiState.chatId) { mutableStateOf(false) }
    var inlineVideoPaused by remember(uiState.chatId) { mutableStateOf(false) }
    var pendingPlayInlineVideoMessageId by remember(uiState.chatId) { mutableStateOf<Long?>(null) }
    var sawPendingInlineVideoDownloading by remember(pendingPlayInlineVideoMessageId) {
        mutableStateOf(false)
    }
    var activeVideoLightbox by remember(uiState.chatId) { mutableStateOf<String?>(null) }
    var showEmojiPicker by remember(uiState.chatId) { mutableStateOf(false) }
    var showScheduleDialog by remember(uiState.chatId) { mutableStateOf(false) }
    var showScheduledMessagesSheet by remember(uiState.chatId) { mutableStateOf(false) }
    var pendingPinMessageId by remember(uiState.chatId) { mutableStateOf<Long?>(null) }
    var showTopBarOverflowMenu by remember(uiState.chatId) { mutableStateOf(false) }

    LaunchedEffect(uiState.scheduledMessages.isEmpty()) {
        if (uiState.scheduledMessages.isEmpty()) {
            showScheduledMessagesSheet = false
        }
    }

    val hasActiveOverlayOrMode = isRecordingVoice ||
        uiState.showForwardPickerForIds.isNotEmpty() ||
        uiState.pendingDeleteMessageIds.isNotEmpty() ||
        pendingPinMessageId != null ||
        showScheduledMessagesSheet ||
        showScheduleDialog ||
        activeVideoLightbox != null ||
        uiState.lightboxVideoPath != null ||
        uiState.lightboxPhotoPath != null ||
        uiState.inspectingReactionMessageId != null ||
        uiState.actionMenuMessage != null ||
        isMultiSelectMode ||
        showEmojiPicker ||
        uiState.editingMessage != null ||
        uiState.replyingTo != null ||
        uiState.isSearchOpen

    BackHandler(enabled = hasActiveOverlayOrMode) {
        when {
            isRecordingVoice -> onCancelVoiceRecord()
            uiState.showForwardPickerForIds.isNotEmpty() -> onDismissForwardPicker()
            uiState.pendingDeleteMessageIds.isNotEmpty() -> onDismissDeleteDialog()
            pendingPinMessageId != null -> pendingPinMessageId = null
            showScheduledMessagesSheet -> showScheduledMessagesSheet = false
            showScheduleDialog -> showScheduleDialog = false
            activeVideoLightbox != null || uiState.lightboxVideoPath != null -> {
                activeVideoLightbox = null
                onCloseVideoLightbox()
            }
            uiState.lightboxPhotoPath != null -> onCloseLightbox()
            uiState.inspectingReactionMessageId != null -> onDismissReactionInspector()
            uiState.actionMenuMessage != null -> onCloseMessageActions()
            isMultiSelectMode -> onClearSelection()
            showEmojiPicker -> showEmojiPicker = false
            uiState.editingMessage != null -> onCancelEdit()
            uiState.replyingTo != null -> onCancelReply()
            uiState.isSearchOpen -> onCloseSearch()
        }
    }

    var previousLastMessageId by remember { mutableStateOf<Long?>(null) }
    var previousLastTimestampMs by remember { mutableStateOf<Long?>(null) }
    var previousMessageCount by remember { mutableStateOf(0) }
    var highlightedMessageId by remember { mutableStateOf<Long?>(null) }
    var pendingJumpMessageId by remember { mutableStateOf<Long?>(null) }
    var lastLoadedOldestIdForJump by remember { mutableStateOf<Long?>(null) }
    var pendingOpenDocumentFileId by remember { mutableStateOf<Int?>(null) }
    var sawPendingDocumentDownloading by remember(pendingOpenDocumentFileId) { mutableStateOf(false) }
    val currentUiState by rememberUpdatedState(uiState)
    val currentOnLoadOlderMessages by rememberUpdatedState(onLoadOlderMessages)

    LaunchedEffect(isMultiSelectMode) {
        if (isMultiSelectMode) {
            inlineVideoPaused = true
        }
    }

    LaunchedEffect(
        pendingPlayInlineVideoMessageId,
        uiState.messages,
        uiState.downloadedPaths,
        uiState.downloadingFileIds,
    ) {
        val pendingId = pendingPlayInlineVideoMessageId ?: return@LaunchedEffect
        val pendingMessage = uiState.messages.firstOrNull { it.id == pendingId }
        val pendingMedia = pendingMessage?.media
        if (pendingMedia == null) {
            pendingPlayInlineVideoMessageId = null
            return@LaunchedEffect
        }
        val resolvedPath = pendingMedia.localPath?.takeIf { it.isNotBlank() }
            ?: uiState.downloadedPaths[pendingMedia.fileId]?.takeIf { it.isNotBlank() }
        if (resolvedPath != null) {
            activeInlineVideoMessageId = pendingId
            inlineVideoPaused = false
            pendingPlayInlineVideoMessageId = null
        } else if (pendingMedia.fileId in uiState.downloadingFileIds || pendingMedia.isDownloading) {
            sawPendingInlineVideoDownloading = true
        } else if (sawPendingInlineVideoDownloading) {
            pendingPlayInlineVideoMessageId = null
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
            (prevLastTimestampMs == null || lastMessage.timestampEpochMs >= prevLastTimestampMs)
        if (isNewMessageAppended) {
            val totalItems = listState.layoutInfo.totalItemsCount
            val isNearBottom = totalItems == 0 || listState.firstVisibleItemIndex <= 2
            if (isNearBottom) {
                listState.animateScrollToItem(0)
            }
        }
        previousLastMessageId = lastId
        previousLastTimestampMs = lastMessage.timestampEpochMs
        previousMessageCount = count
    }

    LaunchedEffect(uiState.scrollToBottomNonce) {
        if (uiState.scrollToBottomNonce > 0 && currentUiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId != null) {
            delay(1500L)
            highlightedMessageId = null
        }
    }

    val activeSearchMatchId = uiState.searchMatchIds.getOrNull(uiState.activeSearchMatchIndex)
    LaunchedEffect(uiState.isSearchOpen, activeSearchMatchId, uiState.searchJumpNonce) {
        if (uiState.isSearchOpen && activeSearchMatchId != null) {
            val targetIndex = computeTelegramMessageLazyIndex(
                messages = currentUiState.messages,
                targetMessageId = activeSearchMatchId,
            )
            if (targetIndex != null) {
                listState.animateScrollToItem(targetIndex)
                highlightedMessageId = activeSearchMatchId
            }
        }
    }

    val onJumpToMessage: (Long) -> Unit = { targetId ->
        val state = currentUiState
        val targetIndex = computeTelegramMessageLazyIndex(
            messages = state.messages,
            targetMessageId = targetId,
        )
        if (targetIndex != null) {
            pendingJumpMessageId = null
            lastLoadedOldestIdForJump = null
            coroutineScope.launch {
                listState.animateScrollToItem(targetIndex)
                highlightedMessageId = targetId
            }
        } else if (state.hasMoreOlderMessages) {
            pendingJumpMessageId = targetId
            lastLoadedOldestIdForJump = state.messages.firstOrNull()?.id
            if (!state.isLoadingOlder) {
                currentOnLoadOlderMessages()
            }
        }
    }

    LaunchedEffect(
        uiState.messages,
        uiState.isLoadingOlder,
        uiState.hasMoreOlderMessages,
        pendingJumpMessageId,
    ) {
        val targetId = pendingJumpMessageId ?: return@LaunchedEffect
        val targetIndex = computeTelegramMessageLazyIndex(
            messages = uiState.messages,
            targetMessageId = targetId,
        )
        if (targetIndex != null) {
            pendingJumpMessageId = null
            lastLoadedOldestIdForJump = null
            coroutineScope.launch {
                listState.animateScrollToItem(targetIndex)
                highlightedMessageId = targetId
            }
        } else if (!uiState.isLoadingOlder) {
            if (!uiState.hasMoreOlderMessages) {
                pendingJumpMessageId = null
                lastLoadedOldestIdForJump = null
            } else {
                val currentOldestId = uiState.messages.firstOrNull()?.id
                if (currentOldestId != null && currentOldestId != lastLoadedOldestIdForJump) {
                    lastLoadedOldestIdForJump = currentOldestId
                    currentOnLoadOlderMessages()
                }
            }
        }
    }

    LaunchedEffect(
        pendingOpenDocumentFileId,
        uiState.downloadedPaths,
        uiState.downloadingFileIds,
        uiState.messages,
    ) {
        val targetFileId = pendingOpenDocumentFileId ?: return@LaunchedEffect
        val resolvedMedia = uiState.messages.asSequence()
            .mapNotNull { it.media }
            .firstOrNull { it.fileId == targetFileId }
        val resolvedPath = uiState.downloadedPaths[targetFileId]?.takeIf { it.isNotBlank() }
            ?: resolvedMedia?.localPath?.takeIf { it.isNotBlank() }
        if (resolvedPath != null) {
            pendingOpenDocumentFileId = null
            openDownloadedDocument(
                context = context,
                filePath = resolvedPath,
                mimeType = resolvedMedia?.mimeType,
            )
        } else if (targetFileId in uiState.downloadingFileIds) {
            sawPendingDocumentDownloading = true
        } else if (sawPendingDocumentDownloading) {
            pendingOpenDocumentFileId = null
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val totalItemsCount = layoutInfo.totalItemsCount
            val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            totalItemsCount to lastVisibleItemIndex
        }.collect { (totalItemsCount, lastVisibleItemIndex) ->
            val state = currentUiState
            if (totalItemsCount > 0 &&
                lastVisibleItemIndex >= totalItemsCount - 6 &&
                state.messages.isNotEmpty() &&
                state.hasMoreOlderMessages &&
                !state.isLoadingOlder
            ) {
                currentOnLoadOlderMessages()
            }
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val status = uiState.statusMessage
        if (!status.isNullOrBlank()) {
            snackbarHostState.showSnackbar(status)
            onDismissStatusMessage()
        }
    }

    val headerTitle = uiState.title.ifBlank { "Telegram Chat" }
    val showSenderNameInBubbles =
        uiState.kind == TelegramChatKind.BASIC_GROUP || uiState.kind == TelegramChatKind.SUPERGROUP

    val lightboxPath = uiState.lightboxPhotoPath
    if (lightboxPath != null) {
        PhotoLightboxDialog(
            photoPath = lightboxPath,
            isAnimation = uiState.lightboxIsAnimation ||
                lightboxPath.endsWith(".mp4", ignoreCase = true) ||
                lightboxPath.endsWith(".webm", ignoreCase = true),
            onDismiss = onCloseLightbox,
        )
    }

    val lightboxVideoPath = activeVideoLightbox ?: uiState.lightboxVideoPath
    if (lightboxVideoPath != null) {
        VideoLightboxDialog(
            videoPath = lightboxVideoPath,
            onDismiss = {
                activeVideoLightbox = null
                onCloseVideoLightbox()
            },
        )
    }

    val actionMenuMessage = uiState.actionMenuMessage
    if (actionMenuMessage != null) {
        val isActionMessagePinned = actionMenuMessage.isPinned ||
            uiState.pinnedMessage?.messageId == actionMenuMessage.id
        MessageActionDialog(
            message = actionMenuMessage,
            quickReactionEmojis = uiState.availableReactions.ifEmpty { QUICK_REACTION_EMOJIS },
            allowReply = uiState.kind != TelegramChatKind.CHANNEL,
            isPinned = isActionMessagePinned,
            onToggleReaction = onToggleReaction,
            onReply = onStartReply,
            onCopy = { msg ->
                clipboardManager.setText(AnnotatedString(msg.text))
                onCloseMessageActions()
            },
            onForward = { msg -> onRequestForward(listOf(msg.id)) },
            onEdit = onStartEdit,
            onTogglePin = { msg ->
                if (isActionMessagePinned) {
                    onUnpinMessage(msg.id)
                } else if (uiState.kind == TelegramChatKind.PRIVATE) {
                    onCloseMessageActions()
                    pendingPinMessageId = msg.id
                } else {
                    onPinMessage(msg.id, false)
                }
            },
            onDelete = { msg -> onRequestDelete(listOf(msg.id)) },
            onSelect = { msg -> onEnterSelectionMode(msg.id) },
            onInspectReactions = { msg -> onInspectMessageReactions(msg.id, null) },
            onDismiss = onCloseMessageActions,
        )
    }

    val pinTargetId = pendingPinMessageId
    if (pinTargetId != null) {
        PinConfirmDialog(
            peerName = uiState.title,
            onPinForBoth = {
                pendingPinMessageId = null
                onPinMessage(pinTargetId, false)
            },
            onPinForSelf = {
                pendingPinMessageId = null
                onPinMessage(pinTargetId, true)
            },
            onDismiss = { pendingPinMessageId = null },
        )
    }

    if (showScheduleDialog) {
        ScheduleMessageDialog(
            onConfirm = { sendDateEpochSec ->
                showScheduleDialog = false
                onSendScheduledMessage(sendDateEpochSec)
            },
            onDismiss = { showScheduleDialog = false },
        )
    }

    if (showScheduledMessagesSheet && uiState.scheduledMessages.isNotEmpty()) {
        ScheduledMessagesDialog(
            scheduledMessages = uiState.scheduledMessages,
            onSendNow = onSendScheduledMessageNow,
            onCancel = onCancelScheduledMessage,
            onDismiss = { showScheduledMessagesSheet = false },
        )
    }

    val inspectingMessageId = uiState.inspectingReactionMessageId
    if (inspectingMessageId != null) {
        val inspectedMessage = remember(uiState.messages, inspectingMessageId) {
            uiState.messages.firstOrNull { it.id == inspectingMessageId }
        }
        val filterEmojis = remember(inspectedMessage?.reactions, uiState.reactors) {
            val fromMessage = inspectedMessage?.reactions?.map { it.emoji }.orEmpty()
            val fromReactors = uiState.reactors.map { it.emoji }
            (fromMessage + fromReactors)
                .filter { it.isNotBlank() }
                .distinctBy { normalizeTelegramReactionEmoji(it) }
        }
        ReactionInspectorDialog(
            filterEmojis = filterEmojis,
            selectedFilterEmoji = uiState.inspectingReactionFilterEmoji,
            reactors = uiState.reactors,
            isLoading = uiState.isLoadingReactors,
            onSelectFilter = onFilterInspectedReactions,
            onDismiss = onDismissReactionInspector,
        )
    }

    if (uiState.pendingDeleteMessageIds.isNotEmpty()) {
        DeleteMessageDialog(
            count = uiState.pendingDeleteMessageIds.size,
            canDeleteForAll = uiState.canDeletePendingForAll,
            onConfirmDelete = onConfirmDelete,
            onDismiss = onDismissDeleteDialog,
        )
    }

    if (uiState.showForwardPickerForIds.isNotEmpty()) {
        ForwardChatPickerDialog(
            targets = uiState.forwardTargets,
            downloadedPaths = uiState.downloadedPaths,
            onSelectTarget = onConfirmForward,
            onDismiss = onDismissForwardPicker,
        )
    }

    val callbackAlertText = uiState.callbackAlertText
    if (callbackAlertText != null) {
        AlertDialog(
            onDismissRequest = onDismissCallbackAlert,
            modifier = Modifier.testTag("callback_alert_dialog"),
            text = {
                Text(
                    text = callbackAlertText,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onDismissCallbackAlert,
                    modifier = Modifier.testTag("btn_callback_alert_ok"),
                ) {
                    Text("OK")
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (isMultiSelectMode) {
                TopAppBar(
                    modifier = Modifier.testTag("tg_chat_multiselect_bar"),
                    navigationIcon = {
                        IconButton(
                            onClick = onClearSelection,
                            modifier = Modifier.testTag("btn_tg_multiselect_close"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                    },
                    title = { Text("${uiState.selectedMessageIds.size} Selected") },
                    actions = {
                        if (selectedMessages.size == 1 &&
                            selectedMessages.first().isEditableByUser(allowReply = uiState.kind != TelegramChatKind.CHANNEL)
                        ) {
                            val selectedMessage = selectedMessages.first()
                            IconButton(
                                onClick = {
                                    onClearSelection()
                                    onStartEdit(selectedMessage)
                                },
                                modifier = Modifier.testTag("btn_tg_multiselect_edit"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit message",
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                val joined = selectedMessages
                                    .map { it.text.trim() }
                                    .filter { it.isNotEmpty() }
                                    .joinToString("\n")
                                if (joined.isNotEmpty()) {
                                    clipboardManager.setText(AnnotatedString(joined))
                                }
                                onClearSelection()
                            },
                            modifier = Modifier.testTag("btn_tg_multiselect_copy"),
                        ) {
                            Text("Copy")
                        }
                        TextButton(
                            onClick = { onRequestForward(selectedIds) },
                            modifier = Modifier.testTag("btn_tg_multiselect_forward"),
                        ) {
                            Text("Forward")
                        }
                        IconButton(
                            onClick = { onRequestDelete(selectedIds) },
                            modifier = Modifier.testTag("btn_tg_multiselect_delete"),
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
        val topListPadding = if (isMultiSelectMode) {
            12.dp
        } else {
            statusBarTopPadding + if (uiState.pinnedMessage != null) 128.dp else 76.dp
        }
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
                        reverseLayout = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("tg_chat_message_list"),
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
                                key = { _, message -> message.id },
                                contentType = { _, message -> message.media?.kind?.name ?: "TEXT" },
                            ) { index, message ->
                                val currentDate = if (message.timestampEpochMs > 0L) {
                                    Instant.ofEpochMilli(message.timestampEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val prevOlder = reversedMessages.getOrNull(index + 1)
                                val prevOlderDate = if (prevOlder != null && prevOlder.timestampEpochMs > 0L) {
                                    Instant.ofEpochMilli(prevOlder.timestampEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val showDateDivider = currentDate != null && (prevOlder == null || currentDate != prevOlderDate)
                                val isGroupedWithPrevious = !showDateDivider &&
                                    prevOlder != null &&
                                    isSameTelegramSender(prevOlder, message)

                                val nextNewer = reversedMessages.getOrNull(index - 1)
                                val nextNewerDate = if (nextNewer != null && nextNewer.timestampEpochMs > 0L) {
                                    Instant.ofEpochMilli(nextNewer.timestampEpochMs).atZone(zoneId).toLocalDate()
                                } else {
                                    null
                                }
                                val nextStartsDateDivider = nextNewerDate != null && nextNewerDate != currentDate
                                val isGroupedWithNext = !nextStartsDateDivider &&
                                    nextNewer != null &&
                                    isSameTelegramSender(message, nextNewer)

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (showDateDivider) {
                                        ChatDateDivider(
                                            label = formatChatDateDivider(message.timestampEpochMs),
                                            modifier = Modifier.padding(vertical = 8.dp),
                                        )
                                    }
                                    if (message.isServiceMessage) {
                                        ServiceMessagePill(
                                            messageId = message.id,
                                            text = message.text.ifBlank { "Service message" },
                                            modifier = Modifier.padding(vertical = 6.dp),
                                        )
                                    } else {
                                        SwipeToReplyBox(
                                            enabled = !isMultiSelectMode && uiState.kind != TelegramChatKind.CHANNEL,
                                            onReply = { onStartReply(message) },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            TelegramMessageBubble(
                                                message = message,
                                                lastReadOutboxMessageId = uiState.lastReadOutboxMessageId,
                                                showSenderName = showSenderNameInBubbles && !isGroupedWithPrevious,
                                                showSenderAvatarColumn = showSenderNameInBubbles && !message.isOutgoing,
                                                showSenderAvatar = showSenderNameInBubbles && !message.isOutgoing && !isGroupedWithNext,
                                                isGroupedWithNext = isGroupedWithNext,
                                                downloadedPaths = uiState.downloadedPaths,
                                                downloadingFileIds = uiState.downloadingFileIds,
                                                isMultiSelectMode = isMultiSelectMode,
                                                isSelected = message.id in uiState.selectedMessageIds,
                                                isHighlighted = highlightedMessageId == message.id,
                                                onRequestMediaDownload = onRequestMediaDownload,
                                                onDownloadAndOpenDocument = { fileId, _ ->
                                                    pendingOpenDocumentFileId = fileId
                                                    onRequestMediaDownload(fileId)
                                                },
                                                onOpenDocument = { filePath, mimeType ->
                                                    openDownloadedDocument(
                                                        context = context,
                                                        filePath = filePath,
                                                        mimeType = mimeType,
                                                    )
                                                },
                                                onOpenLightbox = onOpenLightbox,
                                                onOpenAnimationLightbox = onOpenAnimationLightbox,
                                                onPlayVideo = onPlayVideo,
                                                activeInlineVideoMessageId = activeInlineVideoMessageId,
                                                inlineVideoMuted = inlineVideoMuted,
                                                inlineVideoPaused = inlineVideoPaused,
                                                onStartOrDownloadInlineVideo = { msgId, media, resolvedPath ->
                                                    if (resolvedPath != null) {
                                                        pendingPlayInlineVideoMessageId = null
                                                        activeInlineVideoMessageId = msgId
                                                        inlineVideoPaused = false
                                                    } else if (media.fileId > 0) {
                                                        pendingPlayInlineVideoMessageId = msgId
                                                        onRequestMediaDownload(media.fileId)
                                                    }
                                                },
                                                onToggleInlineVideoPlay = {
                                                    inlineVideoPaused = !inlineVideoPaused
                                                },
                                                onToggleInlineVideoMute = {
                                                    inlineVideoMuted = !inlineVideoMuted
                                                },
                                                onExpandInlineVideoFullscreen = { path ->
                                                    inlineVideoPaused = true
                                                    activeVideoLightbox = path
                                                },
                                                onOpenMessageActions = onOpenMessageActions,
                                                onDoubleTapMessage = onDoubleTapMessage,
                                                onEnterSelectionMode = onEnterSelectionMode,
                                                onToggleSelection = onToggleMessageSelection,
                                                onToggleReaction = onToggleReaction,
                                                onInspectReaction = { msg, emoji ->
                                                    onInspectMessageReactions(msg.id, emoji)
                                                },
                                                onJumpToMessage = onJumpToMessage,
                                                onMentionClick = effectiveOnMentionClick,
                                                loadingInlineButtonKey = uiState.loadingInlineButtonKey,
                                                onInlineButtonClick = onInlineButtonClick,
                                                modifier = Modifier.padding(
                                                    top = if (isGroupedWithPrevious) 2.dp else 8.dp,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                            if (uiState.isLoadingOlder) {
                                item(
                                    key = "loading_older_indicator",
                                    contentType = "LOADING_OLDER",
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .testTag("loading_older_indicator"),
                                            strokeWidth = 2.dp,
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
                            val isGroupChat = uiState.kind == TelegramChatKind.BASIC_GROUP ||
                                uiState.kind == TelegramChatKind.SUPERGROUP
                            val activeActionSubtitle = uiState.activeChatAction?.let { action ->
                                UserPresenceFormatter.formatChatActionSubtitle(action, isGroup = isGroupChat)
                            }
                            val showOnlineSubtitle = activeActionSubtitle == null &&
                                !uiState.isBot &&
                                uiState.kind == TelegramChatKind.PRIVATE &&
                                (uiState.peerPresence is TelegramUserPresence.Online || uiState.isPeerOnline)
                            val subtitle = when {
                                activeActionSubtitle != null -> activeActionSubtitle
                                uiState.isBot -> "bot"
                                showOnlineSubtitle -> "Online"
                                isGroupChat -> if (uiState.memberCount != null) {
                                    formatGroupMemberCount(uiState.memberCount)
                                } else {
                                    uiState.chatSubtitle
                                }
                                else -> uiState.chatSubtitle ?: uiState.peerPresence?.let { presence ->
                                    UserPresenceFormatter.formatPresenceSubtitle(
                                        presence = presence,
                                        nowEpochSec = System.currentTimeMillis() / 1000L,
                                    )
                                }
                            }
                            val subtitleColor = when {
                                activeActionSubtitle != null -> MaterialTheme.colorScheme.primary
                                showOnlineSubtitle -> Color(0xFF22C55E)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            FloatingChatTopBar(
                                title = headerTitle,
                                subtitle = subtitle,
                                subtitleColor = subtitleColor,
                                subtitleTestTag = "text_chat_subtitle",
                                avatarLocalPath = uiState.chatAvatarLocalPath,
                                avatarTestTag = "chat_topbar_avatar",
                                showOnlineIndicator = uiState.isPeerOnline && !uiState.isBot,
                                onBack = onBack,
                                backButtonTestTag = "btn_tg_chat_back",
                                barTestTag = "floating_chat_top_bar",
                                trailingAction = { pillColor, borderColor ->
                                    Box {
                                        Surface(
                                            onClick = { showTopBarOverflowMenu = true },
                                            shape = CircleShape,
                                            color = pillColor,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            border = BorderStroke(0.5.dp, borderColor),
                                            modifier = Modifier
                                                .size(42.dp)
                                                .testTag("btn_tg_chat_more"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.MoreVert,
                                                    contentDescription = "Chat options",
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = showTopBarOverflowMenu,
                                            onDismissRequest = { showTopBarOverflowMenu = false },
                                            modifier = Modifier.testTag("menu_tg_chat_overflow"),
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Search") },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Default.Search,
                                                        contentDescription = null,
                                                    )
                                                },
                                                onClick = {
                                                    showTopBarOverflowMenu = false
                                                    onOpenSearch()
                                                },
                                                modifier = Modifier.testTag("menu_tg_chat_search"),
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = if (uiState.isMuted) {
                                                            "Unmute notifications"
                                                        } else {
                                                            "Mute notifications"
                                                        },
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (uiState.isMuted) {
                                                            Icons.Default.Notifications
                                                        } else {
                                                            MutedBellIcon
                                                        },
                                                        contentDescription = null,
                                                    )
                                                },
                                                onClick = {
                                                    showTopBarOverflowMenu = false
                                                    onToggleMute()
                                                },
                                                modifier = Modifier.testTag("menu_tg_toggle_mute"),
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Open in Telegram") },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                                        contentDescription = null,
                                                    )
                                                },
                                                onClick = {
                                                    showTopBarOverflowMenu = false
                                                    onOpenInTelegram()
                                                },
                                                modifier = Modifier.testTag("menu_tg_open_telegram"),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        val pinnedMessage = uiState.pinnedMessage
                        if (pinnedMessage != null) {
                            PinnedMessageBanner(
                                pinnedMessage = pinnedMessage,
                                onJumpToMessage = { onJumpToMessage(pinnedMessage.messageId) },
                                onUnpin = { onUnpinMessage(pinnedMessage.messageId) },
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

            val bottomPillColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            val bottomPillBorder = BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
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
                if (isMultiSelectMode) {
                    HorizontalDivider()
                    Surface(
                        tonalElevation = 2.dp,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tg_multiselect_bottom_bar"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectedMessages.size == 1 && uiState.kind != TelegramChatKind.CHANNEL) {
                                val selectedMsg = selectedMessages.first()
                                TextButton(
                                    onClick = {
                                        onClearSelection()
                                        onStartReply(selectedMsg)
                                    },
                                    modifier = Modifier.testTag("btn_tg_multiselect_reply"),
                                ) {
                                    Text("Reply")
                                }
                            }
                            Button(
                                onClick = { onRequestForward(selectedIds) },
                                modifier = Modifier.testTag("btn_tg_multiselect_bottom_forward"),
                            ) {
                                Text("Forward")
                            }
                        }
                    }
                } else if (uiState.kind == TelegramChatKind.CHANNEL) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = bottomPillColor,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        border = bottomPillBorder,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("tg_channel_readonly_footer"),
                    ) {
                        Text(
                            text = "Read-only channel — open in Telegram to interact",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                } else {
                    if (uiState.scheduledMessages.isNotEmpty()) {
                        ScheduledMessagesBanner(
                            scheduledMessages = uiState.scheduledMessages,
                            pillColor = bottomPillColor,
                            pillBorder = bottomPillBorder,
                            onClick = { showScheduledMessagesSheet = true },
                        )
                    }

                    val editingMessage = uiState.editingMessage
                    if (editingMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = bottomPillColor,
                            border = bottomPillBorder,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .testTag("edit_composer_banner"),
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
                                        text = "Editing message",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = editingMessage.text.ifBlank { "[Media]" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = onCancelEdit,
                                    modifier = Modifier.testTag("btn_cancel_edit"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cancel edit",
                                    )
                                }
                            }
                        }
                    }

                    val replyingTo = uiState.replyingTo
                    if (replyingTo != null) {
                        val replyThumb = remember(replyingTo) {
                            extractReplyThumbnail(replyingTo.media)
                        }
                        val effectiveComposerThumbPath = replyThumb.path
                            ?: replyThumb.fileId?.let { uiState.downloadedPaths[it] }
                                ?.takeIf { it.isNotBlank() }
                        val composerThumbFileId = replyThumb.fileId
                        if (effectiveComposerThumbPath == null &&
                            composerThumbFileId != null &&
                            composerThumbFileId > 0
                        ) {
                            LaunchedEffect(composerThumbFileId) {
                                onRequestMediaDownload(composerThumbFileId)
                            }
                        }
                        var composerThumbBitmap by remember(effectiveComposerThumbPath) {
                            mutableStateOf(
                                if (!effectiveComposerThumbPath.isNullOrBlank()) {
                                    LocalBitmapCache.getCached(effectiveComposerThumbPath, 160)
                                } else {
                                    null
                                },
                            )
                        }
                        if (!effectiveComposerThumbPath.isNullOrBlank()) {
                            LaunchedEffect(effectiveComposerThumbPath) {
                                if (composerThumbBitmap == null) {
                                    composerThumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                                        path = effectiveComposerThumbPath,
                                        maxDimensionPx = 160,
                                    )
                                }
                            }
                        }
                        val composerReplySnippet = remember(replyingTo.text, replyingTo.media) {
                            formatReplyMediaSnippet(
                                text = replyingTo.text,
                                media = replyingTo.media,
                            ).ifBlank { "Message" }
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = bottomPillColor,
                            border = bottomPillBorder,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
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
                                val decodedComposerThumb = composerThumbBitmap
                                if (decodedComposerThumb != null) {
                                    Image(
                                        bitmap = decodedComposerThumb,
                                        contentDescription = "Reply thumbnail",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .testTag("composer_reply_thumb"),
                                    )
                                }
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
                                        text = composerReplySnippet,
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
                    }

                    val pendingPhotoPath = uiState.pendingPhotoPath
                    if (pendingPhotoPath != null) {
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
                            shape = RoundedCornerShape(18.dp),
                            color = bottomPillColor,
                            border = bottomPillBorder,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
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
                    }

                    val activeInlineBot = uiState.activeInlineBotUsername
                    if (activeInlineBot != null) {
                        InlineBotResultsBar(
                            botUsername = activeInlineBot,
                            results = uiState.inlineResults,
                            isLoading = uiState.isLoadingInlineResults,
                            downloadedPaths = uiState.downloadedPaths,
                            downloadingFileIds = uiState.downloadingFileIds,
                            onSelectResult = onSelectInlineResult,
                        )
                    } else if (uiState.showQuickBotChips || uiState.mentionSuggestions.isNotEmpty()) {
                        MentionAndQuickBotBar(
                            quickBotSuggestions = if (uiState.showQuickBotChips) {
                                uiState.quickBotSuggestions
                            } else {
                                emptyList()
                            },
                            mentionSuggestions = uiState.mentionSuggestions,
                            onSelectQuickBot = onSelectQuickBot,
                            onSelectMention = onSelectMention,
                        )
                    }

                    val activeReplyKeyboard = uiState.activeReplyKeyboard
                    if (activeReplyKeyboard != null &&
                        uiState.isReplyKeyboardVisible &&
                        editingMessage == null &&
                        !showEmojiPicker
                    ) {
                        ReplyKeyboardPanel(
                            keyboard = activeReplyKeyboard,
                            onButtonClick = onReplyKeyboardButtonClick,
                        )
                    }

                    if (showEmojiPicker && editingMessage == null) {
                        TelegramEmojiStickerPickerDrawer(
                            recentStickers = uiState.recentStickers,
                            installedStickerPacks = uiState.installedStickerPacks,
                            loadedStickerSets = uiState.loadedStickerSets,
                            downloadedPaths = uiState.downloadedPaths,
                            isLoadingStickers = uiState.isLoadingStickers,
                            onAppendEmoji = { emoji -> onDraftChange(uiState.draft + emoji) },
                            onLoadStickerPacks = onLoadStickerPacks,
                            onSelectStickerPack = onSelectStickerPack,
                            onSendSticker = onSendSticker,
                            onClose = { showEmojiPicker = false },
                            onRequestMediaDownload = onRequestMediaDownload,
                        )
                    }

                    if (isRecordingVoice) {
                        VoiceRecordingBar(
                            elapsedSec = voiceRecordingElapsedSec,
                            amplitudes = voiceRecordingAmplitudes,
                            onCancel = onCancelVoiceRecord,
                            onSend = onSendVoiceRecord,
                        )
                    } else {
                        FloatingComposerBar(
                            draft = uiState.draft,
                            onDraftChange = onDraftChange,
                            placeholder = when {
                                editingMessage != null -> "Edit message"
                                pendingPhotoPath != null -> "Caption"
                                else -> activeReplyKeyboard?.placeholder?.takeIf { it.isNotBlank() } ?: "Message"
                            },
                            sendEnabled = (uiState.draft.isNotBlank() || pendingPhotoPath != null) && !uiState.isSending,
                            onSend = onSend,
                            inputTestTag = "input_tg_message",
                            sendButtonTestTag = "btn_tg_send",
                            hasStagedMedia = pendingPhotoPath != null,
                            isEditing = editingMessage != null,
                            isEmojiPickerOpen = showEmojiPicker,
                            onToggleEmojiPicker = { showEmojiPicker = !showEmojiPicker },
                            onLongClickSend = if (editingMessage == null && uiState.draft.isNotBlank() && !uiState.isSending) {
                                { showScheduleDialog = true }
                            } else {
                                null
                            },
                            showMicWhenEmpty = true,
                            onStartVoiceRecord = onStartVoiceRecord,
                            leadingAction = if (editingMessage == null) {
                                {
                                    var showAttachMenu by remember { mutableStateOf(false) }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (activeReplyKeyboard != null) {
                                            IconButton(
                                                onClick = onToggleReplyKeyboard,
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .testTag("btn_toggle_reply_keyboard"),
                                            ) {
                                                Icon(
                                                    imageVector = ReplyKeyboardGridIcon,
                                                    contentDescription = if (uiState.isReplyKeyboardVisible) {
                                                        "Hide bot keyboard"
                                                    } else {
                                                        "Show bot keyboard"
                                                    },
                                                    tint = if (uiState.isReplyKeyboardVisible) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            }
                                        }
                                        Box {
                                            IconButton(
                                                onClick = { showAttachMenu = true },
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .testTag("btn_attach_photo"),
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
                                                    text = { Text("Photo / Video") },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = PhotoImageIcon,
                                                            contentDescription = null,
                                                        )
                                                    },
                                                    onClick = {
                                                        showAttachMenu = false
                                                        onPickPhoto()
                                                    },
                                                    modifier = Modifier.testTag("attach_menu_photo"),
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("File / Document") },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = DocumentDescriptionIcon,
                                                            contentDescription = null,
                                                        )
                                                    },
                                                    onClick = {
                                                        showAttachMenu = false
                                                        onPickDocument()
                                                    },
                                                    modifier = Modifier.testTag("attach_menu_document"),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TelegramMessageBubble(
    message: TelegramChatMessage,
    lastReadOutboxMessageId: Long,
    showSenderName: Boolean,
    showSenderAvatarColumn: Boolean,
    showSenderAvatar: Boolean,
    downloadedPaths: Map<Int, String>,
    downloadingFileIds: Set<Int> = emptySet(),
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isHighlighted: Boolean = false,
    isGroupedWithNext: Boolean = false,
    onRequestMediaDownload: (Int) -> Unit,
    onDownloadAndOpenDocument: (Int, String?) -> Unit = { fileId, _ -> onRequestMediaDownload(fileId) },
    onOpenDocument: (String, String?) -> Unit = { _, _ -> },
    onOpenLightbox: (String) -> Unit,
    onOpenAnimationLightbox: (String) -> Unit,
    onPlayVideo: (TelegramMediaInfo) -> Unit = {},
    activeInlineVideoMessageId: Long? = null,
    inlineVideoMuted: Boolean = false,
    inlineVideoPaused: Boolean = false,
    onStartOrDownloadInlineVideo: (Long, TelegramMediaInfo, String?) -> Unit = { _, media, _ ->
        onPlayVideo(media)
    },
    onToggleInlineVideoPlay: () -> Unit = {},
    onToggleInlineVideoMute: () -> Unit = {},
    onExpandInlineVideoFullscreen: (String) -> Unit = {},
    onOpenMessageActions: (TelegramChatMessage) -> Unit,
    onDoubleTapMessage: (TelegramChatMessage) -> Unit,
    onEnterSelectionMode: (Long) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onToggleReaction: (TelegramChatMessage, String) -> Unit,
    onInspectReaction: (TelegramChatMessage, String) -> Unit = { _, _ -> },
    onJumpToMessage: (Long) -> Unit = {},
    onMentionClick: ((String) -> Unit)? = null,
    loadingInlineButtonKey: String? = null,
    onInlineButtonClick: (Long, Int, Int, TelegramInlineKeyboardButton) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val activeOnMentionClick = if (isMultiSelectMode) null else onMentionClick
    val appearance = LocalChatAppearance.current
    val highlightColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
        } else {
            Color.Transparent
        },
        label = "jumpHighlightColor",
    )
    val isIncoming = !message.isOutgoing
    val alignment = if (isIncoming) Alignment.Start else Alignment.End
    val bubbleShape = modernBubbleShape(
        isOutgoing = message.isOutgoing,
        cornerRadiusDp = appearance.messageCornerRadiusDp,
        isGroupedWithNext = isGroupedWithNext,
    )
    val containerColor = if (isIncoming) {
        appearance.bubbleColors.incomingContainer
    } else {
        appearance.bubbleColors.outgoingContainer
    }
    val bubbleGradient = if (isIncoming) {
        effectiveIncomingGradient(appearance)
    } else {
        effectiveOutgoingGradient(appearance)
    }
    val contentColor = if (isIncoming) {
        appearance.bubbleColors.incomingContent
    } else {
        appearance.bubbleColors.outgoingContent
    }
    val messageBodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = appearance.messageTextSizeSp.sp,
        lineHeight = (appearance.messageTextSizeSp * 1.35f).sp,
    )
    val trimmedMessageText = message.text.trim()
    val hasStickerCaption = message.media?.kind == TelegramMediaKind.STICKER &&
        !message.isAnimatedEmoji &&
        trimmedMessageText.isNotEmpty() &&
        !(trimmedMessageText.startsWith("[") && trimmedMessageText.endsWith("]"))
    val isStickerWithoutCaption = message.media?.kind == TelegramMediaKind.STICKER && !hasStickerCaption
    val isFrameless = (message.isAnimatedEmoji || message.isLargeEmoji || isStickerWithoutCaption) &&
        message.replyPreview == null &&
        message.linkPreview == null

    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shouldShowSenderName = isIncoming && showSenderName && message.senderName.isNotBlank()
    val senderAccent = remember(message.senderName, message.senderUserId, isDarkTheme) {
        senderAccentColor(
            senderKey = message.senderName,
            senderUserId = message.senderUserId,
            isDarkTheme = isDarkTheme,
        )
    }

    val bubbleColumn: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(
            modifier = columnModifier,
            horizontalAlignment = alignment,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
        if (shouldShowSenderName && isFrameless) {
            Text(
                text = message.senderName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = senderAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .testTag("sender_name_${message.id}"),
            )
        }

        val media = message.media
        val hasMeta = message.timestampEpochMs > 0L || message.isOutgoing || message.isEdited
        val hasReactions = message.reactions.isNotEmpty()
        val hasReplyPreview = message.replyPreview != null
        val isPlainTextMessage = (media == null || media.kind == TelegramMediaKind.NONE) &&
            !message.isLargeEmoji &&
            !message.isAnimatedEmoji &&
            !message.isMediaPlaceholder
        val useInlineMetaInPlainText = !isFrameless &&
            isPlainTextMessage &&
            !hasReplyPreview &&
            message.linkPreview == null &&
            !hasReactions &&
            hasMeta

        ChatBubbleBox(
            solidColor = if (isFrameless) Color.Transparent else containerColor,
            gradientColors = if (isFrameless) null else bubbleGradient,
            shape = bubbleShape,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .testTag(
                    if (isFrameless) {
                        "frameless_bubble_${message.id}"
                    } else {
                        "tg_bubble_${message.id}"
                    },
                ),
            afterBackgroundModifier = Modifier.combinedClickable(
                onClick = {
                    if (isMultiSelectMode) {
                        onToggleSelection(message.id)
                    } else {
                        onOpenMessageActions(message)
                    }
                },
                onDoubleClick = if (isMultiSelectMode) {
                    null
                } else {
                    { onDoubleTapMessage(message) }
                },
                onLongClick = {
                    if (isMultiSelectMode) {
                        onToggleSelection(message.id)
                    } else {
                        onEnterSelectionMode(message.id)
                    }
                },
            ),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Column(
                    modifier = if (isFrameless) {
                        Modifier
                            .width(IntrinsicSize.Max)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    } else {
                        Modifier
                            .width(IntrinsicSize.Max)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                if (shouldShowSenderName && !isFrameless) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = senderAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("sender_name_${message.id}"),
                    )
                }

                val replyPreview = message.replyPreview
                if (replyPreview != null) {
                    val replyTargetId = message.replyToMessageId?.takeIf { it > 0L }
                        ?: replyPreview.messageId
                    val replyAccent = remember(replyPreview.senderName, isDarkTheme) {
                        senderAccentColor(
                            senderKey = replyPreview.senderName,
                            senderUserId = null,
                            isDarkTheme = isDarkTheme,
                        )
                    }
                    val effectiveReplyThumbPath = replyPreview.thumbnailPath?.takeIf { it.isNotBlank() }
                        ?: replyPreview.thumbnailFileId?.let { downloadedPaths[it] }
                            ?.takeIf { it.isNotBlank() }
                    val replyThumbFileId = replyPreview.thumbnailFileId
                    if (effectiveReplyThumbPath == null &&
                        replyThumbFileId != null &&
                        replyThumbFileId > 0
                    ) {
                        LaunchedEffect(replyThumbFileId) {
                            onRequestMediaDownload(replyThumbFileId)
                        }
                    }
                    var replyThumbBitmap by remember(effectiveReplyThumbPath) {
                        mutableStateOf(
                            if (!effectiveReplyThumbPath.isNullOrBlank()) {
                                LocalBitmapCache.getCached(effectiveReplyThumbPath, 160)
                            } else {
                                null
                            },
                        )
                    }
                    if (!effectiveReplyThumbPath.isNullOrBlank()) {
                        LaunchedEffect(effectiveReplyThumbPath) {
                            if (replyThumbBitmap == null) {
                                replyThumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                                    path = effectiveReplyThumbPath,
                                    maxDimensionPx = 160,
                                )
                            }
                        }
                    }
                    Surface(
                        color = replyAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reply_preview_${message.id}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .height(IntrinsicSize.Min)
                                .then(
                                    if (!isMultiSelectMode && replyTargetId > 0L) {
                                        Modifier.clickable { onJumpToMessage(replyTargetId) }
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("reply_quote_${message.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(replyAccent),
                            )
                            val decodedReplyThumb = replyThumbBitmap
                            if (decodedReplyThumb != null) {
                                Image(
                                    bitmap = decodedReplyThumb,
                                    contentDescription = "Reply thumbnail",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .testTag("reply_preview_thumb_${message.id}"),
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                if (replyPreview.senderName.isNotBlank()) {
                                    Text(
                                        text = replyPreview.senderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = replyAccent,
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
                                    .widthIn(min = 200.dp)
                                    .fillMaxWidth()
                                    .height(140.dp)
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
                                        .widthIn(min = 200.dp)
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (isMultiSelectMode) {
                                                onToggleSelection(message.id)
                                            } else {
                                                onOpenLightbox(effectivePath)
                                            }
                                        }
                                        .testTag("media_photo_${message.id}"),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 200.dp)
                                        .fillMaxWidth()
                                        .height(140.dp)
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
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    media != null && media.kind == TelegramMediaKind.VIDEO -> {
                        val effectiveVideoPath = media.localPath?.takeIf { it.isNotBlank() }
                            ?: downloadedPaths[media.fileId]?.takeIf { it.isNotBlank() }
                        val effectiveThumbPath = media.thumbnailLocalPath?.takeIf { it.isNotBlank() }
                            ?: media.thumbnailFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }

                        val thumbFileId = media.thumbnailFileId
                        if (effectiveThumbPath == null && thumbFileId != null && thumbFileId > 0) {
                            LaunchedEffect(thumbFileId) {
                                onRequestMediaDownload(thumbFileId)
                            }
                        }

                        val (boxWidthDp, boxHeightDp) = remember(media.width, media.height) {
                            computeBoundedMediaSizeDp(media.width, media.height)
                        }

                        var thumbBitmap by remember(effectiveThumbPath, effectiveVideoPath) {
                            mutableStateOf(
                                resolveCachedVideoThumbnail(
                                    thumbnailPath = effectiveThumbPath,
                                    videoPath = effectiveVideoPath,
                                ),
                            )
                        }
                        LaunchedEffect(effectiveThumbPath, effectiveVideoPath) {
                            if (thumbBitmap == null) {
                                if (!effectiveThumbPath.isNullOrBlank()) {
                                    thumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                                        path = effectiveThumbPath,
                                        maxDimensionPx = 512,
                                    ) ?: LocalBitmapCache.loadVideoFrameBitmap(
                                        path = effectiveThumbPath,
                                        maxDimensionPx = 512,
                                    )
                                }
                                if (thumbBitmap == null && !effectiveVideoPath.isNullOrBlank()) {
                                    thumbBitmap = LocalBitmapCache.loadVideoFrameBitmap(
                                        path = effectiveVideoPath,
                                        maxDimensionPx = 512,
                                    ) ?: LocalBitmapCache.loadDownsampledBitmap(
                                        path = effectiveVideoPath,
                                        maxDimensionPx = 512,
                                    )
                                }
                            }
                        }

                        val isDownloadingVideo = effectiveVideoPath == null &&
                            (media.fileId in downloadingFileIds || media.isDownloading)
                        val isInlinePlayingThis =
                            activeInlineVideoMessageId == message.id && effectiveVideoPath != null

                        Box(
                            modifier = Modifier
                                .size(width = boxWidthDp.dp, height = boxHeightDp.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clipToBounds()
                                .background(Color.Black.copy(alpha = 0.22f))
                                .then(
                                    if (isInlinePlayingThis) {
                                        if (isMultiSelectMode) {
                                            Modifier.clickable { onToggleSelection(message.id) }
                                        } else {
                                            Modifier
                                        }
                                    } else {
                                        Modifier.clickable {
                                            if (isMultiSelectMode) {
                                                onToggleSelection(message.id)
                                            } else {
                                                onStartOrDownloadInlineVideo(
                                                    message.id,
                                                    media,
                                                    effectiveVideoPath,
                                                )
                                            }
                                        }
                                    },
                                )
                                .testTag("media_video_${message.id}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isInlinePlayingThis) {
                                InlineVideoPlayerView(
                                    filePath = effectiveVideoPath,
                                    thumbnailPath = effectiveThumbPath,
                                    isMuted = inlineVideoMuted,
                                    isPlaying = !inlineVideoPaused,
                                    cornerRadiusDp = 12f,
                                    onTogglePlay = {
                                        if (isMultiSelectMode) {
                                            onToggleSelection(message.id)
                                        } else {
                                            onToggleInlineVideoPlay()
                                        }
                                    },
                                    onToggleMute = onToggleInlineVideoMute,
                                    onExpandFullscreen = {
                                        onExpandInlineVideoFullscreen(effectiveVideoPath)
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("media_video_inline_player_${message.id}"),
                                )
                            } else {
                                val loadedThumb = thumbBitmap
                                if (loadedThumb != null) {
                                    Image(
                                        bitmap = loadedThumb,
                                        contentDescription = "Video thumbnail",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("media_video_thumbnail_${message.id}"),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.18f)),
                                    )
                                }

                                val durationLabel = media.durationSec?.takeIf { it > 0 }
                                    ?.let(::formatDuration)
                                    ?: "Video"
                                Surface(
                                    color = Color.Black.copy(alpha = 0.58f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .testTag("media_video_duration_${message.id}"),
                                ) {
                                    Text(
                                        text = durationLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.58f))
                                        .testTag(
                                            if (isDownloadingVideo) {
                                                "media_video_downloading_${message.id}"
                                            } else {
                                                "media_video_play_${message.id}"
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isDownloadingVideo) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play video",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                            }
                        }

                        val caption = message.text.trim()
                        val isBracketedLabel = caption.startsWith("[") && caption.endsWith("]")
                        if (caption.isNotEmpty() && !isBracketedLabel) {
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    media != null && media.kind == TelegramMediaKind.ANIMATION -> {
                        val effectiveAnimPath = media.localPath?.takeIf { it.isNotBlank() }
                            ?: downloadedPaths[media.fileId]
                        val effectiveThumbPath = media.thumbnailLocalPath?.takeIf { it.isNotBlank() }
                            ?: media.thumbnailFileId?.let { downloadedPaths[it] }

                        val (boxWidthDp, boxHeightDp) = remember(media.width, media.height) {
                            computeBoundedMediaSizeDp(media.width, media.height)
                        }

                        if (effectiveAnimPath == null && media.fileId > 0) {
                            LaunchedEffect(media.fileId) {
                                onRequestMediaDownload(media.fileId)
                            }
                        }
                        val thumbFileId = media.thumbnailFileId
                        if (effectiveThumbPath == null && thumbFileId != null && thumbFileId > 0) {
                            LaunchedEffect(thumbFileId) {
                                onRequestMediaDownload(thumbFileId)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(width = boxWidthDp.dp, height = boxHeightDp.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clipToBounds()
                                .background(contentColor.copy(alpha = 0.08f))
                                .then(
                                    if (effectiveAnimPath != null) {
                                        Modifier.clickable {
                                            if (isMultiSelectMode) {
                                                onToggleSelection(message.id)
                                            } else {
                                                onOpenAnimationLightbox(effectiveAnimPath)
                                            }
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag(
                                    if (effectiveAnimPath != null) {
                                        "media_animation_${message.id}"
                                    } else {
                                        "media_animation_loading_${message.id}"
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (effectiveAnimPath != null) {
                                LoopingGifVideoView(
                                    filePath = effectiveAnimPath,
                                    thumbnailPath = effectiveThumbPath,
                                    cornerRadiusDp = 12f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                if (effectiveThumbPath != null) {
                                    var thumbBitmap by remember(effectiveThumbPath) {
                                        mutableStateOf(LocalBitmapCache.getCached(effectiveThumbPath, 512))
                                    }
                                    LaunchedEffect(effectiveThumbPath) {
                                        if (thumbBitmap == null) {
                                            thumbBitmap = LocalBitmapCache.loadDownsampledBitmap(effectiveThumbPath, 512)
                                                ?: LocalBitmapCache.loadVideoFrameBitmap(effectiveThumbPath, 512)
                                        }
                                    }
                                    val decodedThumb = thumbBitmap
                                    if (decodedThumb != null) {
                                        Image(
                                            bitmap = decodedThumb,
                                            contentDescription = "GIF thumbnail",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            }

                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .testTag("media_animation_badge_${message.id}"),
                            ) {
                                Text(
                                    text = "GIF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }

                        val caption = message.text.trim()
                        val isBracketedLabel = caption.startsWith("[") && caption.endsWith("]")
                        if (caption.isNotEmpty() && !isBracketedLabel) {
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    media != null && media.kind == TelegramMediaKind.STICKER -> {
                        val effectiveLocalPath = media.localPath?.takeIf { it.isNotBlank() }
                            ?: downloadedPaths[media.fileId]?.takeIf { it.isNotBlank() }
                        val effectiveThumbPath = media.thumbnailLocalPath?.takeIf { it.isNotBlank() }
                            ?: media.thumbnailFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }

                        if (effectiveLocalPath == null && media.fileId > 0) {
                            LaunchedEffect(media.fileId) {
                                onRequestMediaDownload(media.fileId)
                            }
                        }
                        val thumbFileId = media.thumbnailFileId
                        if (effectiveThumbPath == null && thumbFileId != null && thumbFileId > 0) {
                            LaunchedEffect(thumbFileId) {
                                onRequestMediaDownload(thumbFileId)
                            }
                        }

                        val stickerAspectRatio = remember(media.width, media.height) {
                            val w = media.width ?: 0
                            val h = media.height ?: 0
                            if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.5f, 2.0f) else 1f
                        }
                        val stickerWidth = if (stickerAspectRatio >= 1f) 168.dp else (168f * stickerAspectRatio).dp
                        val stickerHeight = if (stickerAspectRatio <= 1f) 168.dp else (168f / stickerAspectRatio).dp

                        val isWebmReady = media.stickerFormat == TelegramStickerFormat.WEBM &&
                            effectiveLocalPath != null &&
                            File(effectiveLocalPath).let { it.exists() && it.isFile }
                        val imagePath = when {
                            isWebmReady -> null
                            media.stickerFormat == TelegramStickerFormat.TGS -> {
                                effectiveThumbPath ?: effectiveLocalPath
                            }
                            else -> effectiveLocalPath ?: effectiveThumbPath
                        }

                        var stickerBitmap by remember(imagePath) {
                            mutableStateOf<ImageBitmap?>(
                                if (imagePath != null) LocalBitmapCache.getCached(imagePath, 512) else null,
                            )
                        }
                        LaunchedEffect(imagePath) {
                            if (imagePath != null && stickerBitmap == null) {
                                stickerBitmap = LocalBitmapCache.loadDownsampledBitmap(imagePath, maxDimensionPx = 512)
                            }
                        }

                        val decodedSticker = stickerBitmap
                        val lightboxTargetPath = when {
                            isWebmReady -> effectiveLocalPath
                            decodedSticker != null -> imagePath
                            else -> null
                        }

                        Box(
                            modifier = Modifier
                                .size(width = stickerWidth, height = stickerHeight)
                                .clip(RoundedCornerShape(12.dp))
                                .clipToBounds()
                                .then(
                                    if (lightboxTargetPath != null) {
                                        Modifier.clickable {
                                            if (isMultiSelectMode) {
                                                onToggleSelection(message.id)
                                            } else if (isWebmReady) {
                                                onOpenAnimationLightbox(effectiveLocalPath)
                                            } else {
                                                onOpenLightbox(lightboxTargetPath)
                                            }
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("media_sticker_${message.id}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                isWebmReady -> {
                                    LoopingGifVideoView(
                                        filePath = effectiveLocalPath,
                                        thumbnailPath = effectiveThumbPath,
                                        contentScale = ContentScale.Fit,
                                        cornerRadiusDp = 12.dp,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("media_sticker_video_${message.id}"),
                                    )
                                }

                                decodedSticker != null -> {
                                    Image(
                                        bitmap = decodedSticker,
                                        contentDescription = media.stickerEmoji
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { "Sticker $it" }
                                            ?: "Sticker",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("media_sticker_image_${message.id}"),
                                    )
                                }

                                else -> {
                                    if (message.isAnimatedEmoji) {
                                        val emojiText = media.stickerEmoji?.takeIf { it.isNotBlank() }
                                            ?: message.text.trim().takeIf { it.isNotEmpty() }
                                            ?: "👍"
                                        Text(
                                            text = emojiText,
                                            fontSize = 64.sp,
                                            modifier = Modifier.testTag("animated_emoji_fallback_${message.id}"),
                                        )
                                    } else {
                                        val fallbackEmoji = media.stickerEmoji?.takeIf { it.isNotBlank() } ?: "🎭"
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = fallbackEmoji,
                                                fontSize = 48.sp,
                                            )
                                            CircularProgressIndicator(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .testTag("media_sticker_loading_${message.id}"),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val caption = message.text.trim()
                        val isBracketedLabel = caption.startsWith("[") && caption.endsWith("]")
                        if (!message.isAnimatedEmoji && caption.isNotEmpty() && !isBracketedLabel) {
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    message.isLargeEmoji || (message.isAnimatedEmoji && (media == null || media.kind == TelegramMediaKind.NONE)) -> {
                        val emojiText = message.text.trim().ifEmpty { "👍" }
                        Text(
                            text = emojiText,
                            fontSize = 64.sp,
                            modifier = Modifier
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("animated_emoji_fallback_${message.id}"),
                        )
                    }

                    media != null && media.kind == TelegramMediaKind.DOCUMENT -> {
                        val effectiveLocalPath = media.localPath?.takeIf { it.isNotBlank() }
                            ?: downloadedPaths[media.fileId]?.takeIf { it.isNotBlank() }
                        val isDownloading = media.isDownloading || media.fileId in downloadingFileIds
                        val displayName = media.fileName?.trim()?.takeIf { it.isNotEmpty() } ?: "Document"
                        val subtitleText = formatDocumentSubtitle(
                            fileSizeBytes = media.fileSizeBytes,
                            fileName = media.fileName,
                            mimeType = media.mimeType,
                        )

                        Surface(
                            color = contentColor.copy(alpha = 0.10f),
                            contentColor = contentColor,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isMultiSelectMode) {
                                        onToggleSelection(message.id)
                                    } else if (effectiveLocalPath != null) {
                                        onOpenDocument(effectiveLocalPath, media.mimeType)
                                    } else if (media.fileId > 0) {
                                        onDownloadAndOpenDocument(media.fileId, media.mimeType)
                                    }
                                }
                                .testTag("media_card_${message.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .testTag("document_action_button_${message.id}"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when {
                                        isDownloading -> {
                                            CircularProgressIndicator(
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .testTag("document_downloading_${message.id}"),
                                            )
                                        }
                                        effectiveLocalPath != null -> {
                                            Icon(
                                                imageVector = DocumentDescriptionIcon,
                                                contentDescription = "Open document",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .testTag("document_open_icon_${message.id}"),
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = DocumentDownloadIcon,
                                                contentDescription = "Download document",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .testTag("document_download_icon_${message.id}"),
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f, fill = false),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("document_filename_${message.id}"),
                                    )
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = contentColor.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("document_meta_${message.id}"),
                                    )
                                }
                            }
                        }

                        val caption = message.text.trim()
                        val isBracketedLabel = caption.startsWith("[") && caption.endsWith("]")
                        if (caption.isNotEmpty() && !isBracketedLabel) {
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    media != null && (media.kind == TelegramMediaKind.VOICE_NOTE || media.kind == TelegramMediaKind.AUDIO) -> {
                        val effectiveLocalPath = media.localPath?.takeIf { it.isNotBlank() }
                            ?: downloadedPaths[media.fileId]?.takeIf { it.isNotBlank() }
                        val isDownloading = media.isDownloading || media.fileId in downloadingFileIds
                        VoiceNotePlayerCard(
                            messageId = message.id,
                            localPath = effectiveLocalPath,
                            isDownloading = isDownloading,
                            durationSec = media.durationSec ?: 0,
                            waveformBars = media.waveformBars,
                            title = if (media.kind == TelegramMediaKind.AUDIO) {
                                media.fileName?.trim()?.takeIf { it.isNotEmpty() }
                            } else {
                                null
                            },
                            contentColor = contentColor,
                            onDownloadClick = {
                                if (media.fileId > 0) {
                                    onRequestMediaDownload(media.fileId)
                                }
                            },
                        )

                        val caption = message.text.trim()
                        val isBracketedLabel = caption.startsWith("[") && caption.endsWith("]")
                        if (caption.isNotEmpty() && !isBracketedLabel) {
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    media != null && media.kind != TelegramMediaKind.NONE -> {
                        Surface(
                            color = contentColor.copy(alpha = 0.12f),
                            contentColor = contentColor,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("media_card_${message.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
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
                            LinkifiedMessageText(
                                text = caption,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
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
                            LinkifiedMessageText(
                                text = trimmedText,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    else -> {
                        if (useInlineMetaInPlainText) {
                            CompactMessageTextWithMeta(
                                text = message.text,
                                textColor = contentColor,
                                textStyle = messageBodyStyle,
                                showMeta = true,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics(mergeDescendants = true) {},
                            ) {
                                TelegramMessageMeta(
                                    message = message,
                                    lastReadOutboxMessageId = lastReadOutboxMessageId,
                                    textColor = contentColor,
                                )
                            }
                        } else if (message.text.isNotEmpty()) {
                            LinkifiedMessageText(
                                text = message.text,
                                color = contentColor,
                                style = messageBodyStyle,
                                onMentionClick = activeOnMentionClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                    val preview = message.linkPreview
                    if (preview != null) {
                        val thumbnailPath = preview.thumbnailLocalPath?.takeIf { it.isNotBlank() }
                            ?: preview.thumbnailFileId?.let { downloadedPaths[it] }
                        TelegramLinkPreviewCard(
                            preview = preview,
                            thumbnailPath = thumbnailPath,
                            onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (isFrameless) {
                        if (hasMeta) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                TelegramMessageMeta(
                                    message = message,
                                    lastReadOutboxMessageId = lastReadOutboxMessageId,
                                    textColor = LocalContentColor.current,
                                    textAlpha = 0.85f,
                                    iconAlpha = 0.85f,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (hasReactions) {
                            FlowRow(
                                modifier = Modifier.align(alignment),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                message.reactions.forEach { reaction ->
                                    ReactionPill(
                                        message = message,
                                        reaction = reaction,
                                        downloadedPaths = downloadedPaths,
                                        onToggleReaction = onToggleReaction,
                                        onInspectReaction = onInspectReaction,
                                    )
                                }
                            }
                        }
                    } else if (!useInlineMetaInPlainText) {
                        when {
                            hasReactions -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = if (hasMeta) {
                                        Arrangement.SpaceBetween
                                    } else {
                                        Arrangement.Start
                                    },
                                ) {
                                    FlowRow(
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .then(if (hasMeta) Modifier.padding(end = 8.dp) else Modifier),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        message.reactions.forEach { reaction ->
                                            ReactionPill(
                                                message = message,
                                                reaction = reaction,
                                                downloadedPaths = downloadedPaths,
                                                onToggleReaction = onToggleReaction,
                                                onInspectReaction = onInspectReaction,
                                            )
                                        }
                                    }
                                    if (hasMeta) {
                                        TelegramMessageMeta(
                                            message = message,
                                            lastReadOutboxMessageId = lastReadOutboxMessageId,
                                            textColor = contentColor,
                                        )
                                    }
                                }
                            }

                            hasMeta -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TelegramMessageMeta(
                                        message = message,
                                        lastReadOutboxMessageId = lastReadOutboxMessageId,
                                        textColor = contentColor,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (highlightColor != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(highlightColor, shape = bubbleShape)
                        .then(
                            if (isHighlighted) {
                                Modifier.testTag("highlighted_message_${message.id}")
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
        if (message.inlineKeyboard.isNotEmpty()) {
            InlineKeyboardPanel(
                messageId = message.id,
                rows = message.inlineKeyboard,
                loadingInlineButtonKey = loadingInlineButtonKey,
                enabled = !isMultiSelectMode,
                onButtonClick = { rowIndex, colIndex, button ->
                    onInlineButtonClick(message.id, rowIndex, colIndex, button)
                },
            )
        }
        }
    }

    val rowBackground = when {
        isMultiSelectMode && isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
        highlightColor != Color.Transparent -> highlightColor.copy(alpha = highlightColor.alpha * 0.45f)
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBackground)
            .testTag("tg_message_${message.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isMultiSelectMode) {
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .then(
                        if (isSelected) {
                            Modifier.background(MaterialTheme.colorScheme.primary)
                        } else {
                            Modifier.border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            )
                        },
                    )
                    .clickable { onToggleSelection(message.id) }
                    .testTag("select_indicator_${message.id}"),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        if (showSenderAvatarColumn) {
            val resolvedSenderAvatarPath = message.senderAvatarLocalPath?.takeIf { it.isNotBlank() }
                ?: message.senderAvatarFileId?.let { downloadedPaths[it] }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Bottom,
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
            bubbleColumn(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun PhotoLightboxDialog(
    photoPath: String,
    isAnimation: Boolean = false,
    onDismiss: () -> Unit,
) {
    var bitmap by remember(photoPath, isAnimation) {
        mutableStateOf(
            if (!isAnimation) {
                LocalBitmapCache.getCached(photoPath, 2048)
                    ?: LocalBitmapCache.getCached(photoPath, 1080)
                    ?: LocalBitmapCache.getCached(photoPath, 512)
            } else {
                null
            },
        )
    }
    LaunchedEffect(photoPath, isAnimation) {
        if (!isAnimation && LocalBitmapCache.getCached(photoPath, 2048) == null) {
            LocalBitmapCache.loadDownsampledBitmap(
                path = photoPath,
                maxDimensionPx = 2048,
            )?.let { loaded ->
                bitmap = loaded
            }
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
            ZoomableMediaContainer(
                modifier = Modifier.fillMaxSize(),
            ) {
                if (isAnimation) {
                    LoopingGifVideoView(
                        filePath = photoPath,
                        thumbnailPath = null,
                        contentScale = ContentScale.Fit,
                        cornerRadiusDp = 0.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("lightbox_animation"),
                    )
                } else {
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
                }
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

@Composable
private fun MessageActionDialog(
    message: TelegramChatMessage,
    quickReactionEmojis: List<String>,
    allowReply: Boolean,
    isPinned: Boolean = false,
    onToggleReaction: (TelegramChatMessage, String) -> Unit,
    onReply: (TelegramChatMessage) -> Unit,
    onCopy: (TelegramChatMessage) -> Unit,
    onForward: (TelegramChatMessage) -> Unit,
    onEdit: (TelegramChatMessage) -> Unit,
    onTogglePin: (TelegramChatMessage) -> Unit = {},
    onDelete: (TelegramChatMessage) -> Unit,
    onSelect: (TelegramChatMessage) -> Unit,
    onInspectReactions: (TelegramChatMessage) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var isReactionsExpanded by remember(message.id) { mutableStateOf(false) }
    val hasMoreReactions = quickReactionEmojis.size > 5

    LaunchedEffect(hasMoreReactions) {
        if (!hasMoreReactions) {
            isReactionsExpanded = false
        }
    }

    Dialog(
        onDismissRequest = {
            isReactionsExpanded = false
            onDismiss()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("message_action_dialog"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isReactionsExpanded && hasMoreReactions) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Reactions",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { isReactionsExpanded = false }
                                    .testTag("btn_collapse_reactions"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = "Less reactions",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                                .testTag("expanded_reactions_grid"),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            quickReactionEmojis.chunked(7).forEach { rowEmojis ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    rowEmojis.forEach { emoji ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(CircleShape)
                                                .clickable {
                                                    isReactionsExpanded = false
                                                    onToggleReaction(message, emoji)
                                                }
                                                .testTag("quick_react_$emoji"),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(vertical = 6.dp),
                                            ) {
                                                Text(
                                                    text = emoji,
                                                    style = MaterialTheme.typography.titleMedium,
                                                )
                                            }
                                        }
                                    }
                                    repeat(7 - rowEmojis.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        quickReactionEmojis.take(5).forEach { emoji ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        isReactionsExpanded = false
                                        onToggleReaction(message, emoji)
                                    }
                                    .testTag("quick_react_$emoji"),
                            ) {
                                Text(
                                    text = emoji,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                        if (hasMoreReactions) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable { isReactionsExpanded = true }
                                    .testTag("btn_expand_reactions"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "More reactions",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 6.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            ) {
                Column(
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (allowReply) {
                        MessageActionMenuItem(
                            label = "Reply",
                            onClick = { onReply(message) },
                            testTag = "btn_reply_message",
                        )
                    }
                    MessageActionMenuItem(
                        label = "Copy",
                        onClick = { onCopy(message) },
                        testTag = "btn_copy_message",
                    )
                    MessageActionMenuItem(
                        label = "Forward",
                        onClick = { onForward(message) },
                        testTag = "btn_forward_message",
                    )
                    if (message.isEditableByUser(allowReply = allowReply)) {
                        MessageActionMenuItem(
                            label = "Edit",
                            onClick = { onEdit(message) },
                            testTag = "btn_edit_message",
                        )
                    }
                    if (allowReply && !message.isPending) {
                        MessageActionMenuItem(
                            label = if (isPinned) "Unpin" else "Pin",
                            onClick = { onTogglePin(message) },
                            testTag = "action_pin_message",
                        )
                    }
                    if (message.reactions.isNotEmpty()) {
                        MessageActionMenuItem(
                            label = "Reactions",
                            onClick = { onInspectReactions(message) },
                            testTag = "btn_inspect_reactions",
                        )
                    }
                    MessageActionMenuItem(
                        label = "Select",
                        onClick = { onSelect(message) },
                        testTag = "btn_select_message",
                    )
                    MessageActionMenuItem(
                        label = "Delete",
                        onClick = { onDelete(message) },
                        textColor = MaterialTheme.colorScheme.error,
                        testTag = "btn_delete_message",
                    )
                }
            }
        }
    }
}

@Composable
private fun ReactionInspectorDialog(
    filterEmojis: List<String>,
    selectedFilterEmoji: String?,
    reactors: List<TelegramMessageReactor>,
    isLoading: Boolean,
    onSelectFilter: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val normalizedSelected = selectedFilterEmoji
        ?.let(::normalizeTelegramReactionEmoji)
        ?.takeIf { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("reaction_inspector_dialog"),
        title = { Text("Reactions") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reaction_inspector_filters"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "filter_all") {
                        FilterChip(
                            selected = normalizedSelected == null,
                            onClick = { onSelectFilter(null) },
                            label = { Text("All") },
                            modifier = Modifier.testTag("reaction_filter_all"),
                        )
                    }
                    items(
                        items = filterEmojis,
                        key = { normalizeTelegramReactionEmoji(it) },
                    ) { emoji ->
                        val isSelected = normalizedSelected != null &&
                            normalizeTelegramReactionEmoji(emoji) == normalizedSelected
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectFilter(emoji) },
                            label = { Text(emoji) },
                            modifier = Modifier.testTag("reaction_filter_$emoji"),
                        )
                    }
                }

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("reaction_inspector_loading"),
                                strokeWidth = 2.5.dp,
                            )
                        }
                    }

                    reactors.isEmpty() -> {
                        Text(
                            text = "No reactions yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(vertical = 12.dp)
                                .testTag("reaction_inspector_empty"),
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .testTag("reaction_inspector_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = reactors,
                                key = { index, reactor -> "${reactor.userId}_${reactor.emoji}_$index" },
                            ) { _, reactor ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .testTag("reactor_row_${reactor.userId}_${reactor.emoji}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ConversationAvatar(
                                        title = reactor.displayName,
                                        source = null,
                                        avatarLocalPath = reactor.avatarLocalPath,
                                        size = 36.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = reactor.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val username = reactor.username?.trim()?.takeIf { it.isNotEmpty() }
                                        if (username != null) {
                                            Text(
                                                text = "@$username",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        text = reactor.emoji,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_close_reaction_inspector"),
            ) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun TelegramMessageMeta(
    message: TelegramChatMessage,
    lastReadOutboxMessageId: Long,
    textColor: Color,
    modifier: Modifier = Modifier,
    textAlpha: Float = 0.75f,
    iconAlpha: Float = 0.78f,
) {
    val context = LocalContext.current
    Row(
        modifier = modifier.testTag("tg_message_meta_${message.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val formattedTime = if (message.timestampEpochMs > 0L) {
            formatChatTime(context, message.timestampEpochMs)
        } else {
            ""
        }
        val metaLabel = when {
            message.isEdited && formattedTime.isNotEmpty() -> "edited $formattedTime"
            message.isEdited -> "edited"
            else -> formattedTime
        }
        if (metaLabel.isNotEmpty()) {
            Text(
                text = metaLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Normal,
                color = textColor.copy(alpha = textAlpha),
                maxLines = 1,
                softWrap = false,
            )
        }
        if (message.isOutgoing) {
            val deliveryStatus = resolveTelegramDeliveryStatus(
                isPending = message.isPending,
                messageId = message.id,
                lastReadOutboxMessageId = lastReadOutboxMessageId,
            )
            MessageDeliveryStatusIcon(
                status = deliveryStatus,
                messageId = message.id,
                tint = textColor.copy(alpha = iconAlpha),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReactionPill(
    message: TelegramChatMessage,
    reaction: TelegramReactionCount,
    downloadedPaths: Map<Int, String> = emptyMap(),
    onToggleReaction: (TelegramChatMessage, String) -> Unit,
    onInspectReaction: (TelegramChatMessage, String) -> Unit,
) {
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
    val reactorsToRender = reaction.recentReactors.take(3)
    val hasRecentReactors = reactorsToRender.isNotEmpty()
    val hasLegacyPaths = reaction.recentReactorAvatarPaths.isNotEmpty()
    val showAvatarStack = reaction.count <= 3 && (hasRecentReactors || hasLegacyPaths)
    Surface(
        color = chipContainer,
        contentColor = chipContent,
        shape = RoundedCornerShape(12.dp),
        border = chipBorder,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = { onToggleReaction(message, reaction.emoji) },
                onLongClick = { onInspectReaction(message, reaction.emoji) },
            )
            .testTag("reaction_pill_${message.id}_${reaction.emoji}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (showAvatarStack) {
                Text(
                    text = reaction.emoji,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (reaction.isChosen) FontWeight.SemiBold else FontWeight.Normal,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((-6).dp),
                ) {
                    if (hasRecentReactors) {
                        reactorsToRender.forEachIndexed { index, sender ->
                            val resolvedPath = sender.avatarLocalPath?.takeIf { it.isNotBlank() }
                                ?: sender.avatarFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
                            ConversationAvatar(
                                title = sender.displayName,
                                source = null,
                                avatarLocalPath = resolvedPath,
                                size = 18.dp,
                                modifier = Modifier
                                    .border(1.dp, chipContainer, CircleShape)
                                    .testTag("reaction_avatar_${message.id}_${reaction.emoji}_$index"),
                            )
                        }
                    } else {
                        reaction.recentReactorAvatarPaths.take(3).forEachIndexed { index, path ->
                            ConversationAvatar(
                                title = "",
                                source = null,
                                avatarLocalPath = path.takeIf { it.isNotBlank() },
                                size = 18.dp,
                                modifier = Modifier
                                    .border(1.dp, chipContainer, CircleShape)
                                    .testTag("reaction_avatar_${message.id}_${reaction.emoji}_$index"),
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "${reaction.emoji} ${reaction.count}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (reaction.isChosen) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun MessageActionMenuItem(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
        )
    }
}

@Composable
private fun DeleteMessageDialog(
    count: Int,
    canDeleteForAll: Boolean,
    onConfirmDelete: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("tg_delete_message_dialog"),
        title = {
            Text(if (count == 1) "Delete message?" else "Delete $count messages?")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (count == 1) {
                        "Choose how you want to delete this message."
                    } else {
                        "Choose how you want to delete these $count messages."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (canDeleteForAll) {
                    TextButton(
                        onClick = { onConfirmDelete(true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_delete_for_everyone"),
                    ) {
                        Text(
                            text = "Delete for everyone",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(
                    onClick = { onConfirmDelete(false) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_delete_for_me"),
                ) {
                    Text(
                        text = "Delete for me",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_cancel_delete"),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ForwardChatPickerDialog(
    targets: List<com.tgspamshield.domain.messaging.TelegramChatSummary>,
    downloadedPaths: Map<Int, String>,
    onSelectTarget: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("forward_chat_picker_dialog"),
        title = { Text("Forward to...") },
        text = {
            if (targets.isEmpty()) {
                Text(
                    text = "No chats available.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = targets,
                        key = { index, chat -> "${chat.chatId}_$index" },
                    ) { _, chat ->
                        val avatarPath = chat.avatarLocalPath?.takeIf { it.isNotBlank() }
                            ?: chat.avatarFileId?.let { downloadedPaths[it] }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectTarget(chat.chatId) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("forward_target_${chat.chatId}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ConversationAvatar(
                                title = chat.title.ifBlank { "Telegram Chat" },
                                source = null,
                                avatarLocalPath = avatarPath,
                                size = 36.dp,
                            )
                            Text(
                                text = chat.title.ifBlank { "Telegram Chat" },
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_cancel_forward"),
            ) {
                Text("Cancel")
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

private fun resolveCachedVideoThumbnail(
    thumbnailPath: String?,
    videoPath: String?,
): ImageBitmap? {
    if (!thumbnailPath.isNullOrBlank()) {
        LocalBitmapCache.getCached(thumbnailPath, 512)?.let { return it }
        LocalBitmapCache.getCached(LocalBitmapCache.videoFrameCacheKey(thumbnailPath), 512)
            ?.let { return it }
    }
    if (!videoPath.isNullOrBlank()) {
        LocalBitmapCache.getCached(LocalBitmapCache.videoFrameCacheKey(videoPath), 512)
            ?.let { return it }
        LocalBitmapCache.getCached(videoPath, 512)?.let { return it }
    }
    return null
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
    if (previous.isServiceMessage || current.isServiceMessage) return false
    if (previous.isOutgoing != current.isOutgoing) return false
    if (current.isOutgoing) return true
    val prevId = previous.senderUserId
    val currId = current.senderUserId
    if (prevId != null && currId != null) {
        return prevId == currId
    }
    return previous.senderName == current.senderName
}

@Composable
private fun ServiceMessagePill(
    messageId: Long,
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("service_message_$messageId"),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

internal fun computeTelegramMessageLazyIndex(
    messages: List<TelegramChatMessage>,
    targetMessageId: Long,
): Int? {
    val msgIndex = messages.indexOfFirst { it.id == targetMessageId }
    if (msgIndex < 0) return null
    return messages.lastIndex - msgIndex
}

@Composable
private fun MentionAndQuickBotBar(
    quickBotSuggestions: List<String>,
    mentionSuggestions: List<TelegramMentionSuggestion>,
    onSelectQuickBot: (String) -> Unit,
    onSelectMention: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("mention_suggestion_panel"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (quickBotSuggestions.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = quickBotSuggestions,
                        key = { it },
                    ) { bot ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectQuickBot(bot) }
                                .testTag("quick_bot_chip_$bot"),
                        ) {
                            Text(
                                text = "@$bot",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            if (quickBotSuggestions.isNotEmpty() && mentionSuggestions.isNotEmpty()) {
                HorizontalDivider()
            }

            if (mentionSuggestions.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                ) {
                    items(
                        items = mentionSuggestions,
                        key = { it.userId },
                    ) { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMention(suggestion.username) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("mention_row_${suggestion.username}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ConversationAvatar(
                                title = suggestion.displayName,
                                source = null,
                                avatarLocalPath = suggestion.avatarLocalPath,
                                size = 32.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = suggestion.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "@${suggestion.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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
private fun InlineBotResultsBar(
    botUsername: String,
    results: List<TelegramInlineResult>,
    isLoading: Boolean,
    downloadedPaths: Map<Int, String>,
    downloadingFileIds: Set<Int> = emptySet(),
    onSelectResult: (TelegramInlineResult) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("inline_bot_results_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "@$botUsername",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(14.dp)
                            .testTag("inline_bot_loading"),
                        strokeWidth = 2.dp,
                    )
                }
            }

            if (!isLoading && results.isEmpty()) {
                Text(
                    text = "No results from @$botUsername",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("inline_bot_empty"),
                )
            } else if (results.isNotEmpty()) {
                val mediaResults = results.filter { it.type != "article" }
                val articleResults = results.filter { it.type == "article" }

                if (mediaResults.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = mediaResults,
                            key = { "${it.queryId}_${it.id}" },
                        ) { result ->
                            InlineMediaResultCard(
                                result = result,
                                downloadedPaths = downloadedPaths,
                                downloadingFileIds = downloadingFileIds,
                                onClick = { onSelectResult(result) },
                            )
                        }
                    }
                }

                if (articleResults.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp),
                    ) {
                        items(
                            items = articleResults,
                            key = { "${it.queryId}_${it.id}" },
                        ) { result ->
                            InlineArticleResultRow(
                                result = result,
                                downloadedPaths = downloadedPaths,
                                onClick = { onSelectResult(result) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineMediaResultCard(
    result: TelegramInlineResult,
    downloadedPaths: Map<Int, String>,
    downloadingFileIds: Set<Int> = emptySet(),
    onClick: () -> Unit,
) {
    val thumbPath = result.thumbnailLocalPath?.takeIf { it.isNotBlank() }
        ?: result.thumbnailFileId?.let { downloadedPaths[it] }
    val mediaPath = result.mediaLocalPath?.takeIf { it.isNotBlank() }
        ?: result.mediaFileId?.let { downloadedPaths[it] }

    val isThumbMpeg4 = result.thumbnailIsMpeg4 ||
        (thumbPath != null && thumbPath.endsWith(".mp4", ignoreCase = true))

    val videoPreviewPath: String? = when {
        mediaPath != null && (result.type == "animation" || mediaPath.endsWith(".mp4", ignoreCase = true)) -> mediaPath
        thumbPath != null && isThumbMpeg4 -> thumbPath
        else -> null
    }
    val staticThumbPath: String? = if (!isThumbMpeg4) thumbPath else null

    var thumbBitmap by remember(staticThumbPath) {
        mutableStateOf(
            if (!staticThumbPath.isNullOrBlank()) {
                LocalBitmapCache.getCached(staticThumbPath, 256)
            } else {
                null
            },
        )
    }
    if (!staticThumbPath.isNullOrBlank()) {
        LaunchedEffect(staticThumbPath) {
            if (thumbBitmap == null) {
                thumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                    path = staticThumbPath,
                    maxDimensionPx = 256,
                )
            }
        }
    }

    val isDownloadingPreview = (result.thumbnailFileId != null && result.thumbnailFileId in downloadingFileIds) ||
        (result.mediaFileId != null && result.mediaFileId in downloadingFileIds) ||
        (result.thumbnailFileId != null && thumbPath == null) ||
        (result.type == "animation" && result.mediaFileId != null && mediaPath == null && thumbPath == null)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .size(width = 96.dp, height = 84.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("inline_result_${result.id}"),
    ) {
        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
            val loaded = thumbBitmap
            when {
                videoPreviewPath != null -> {
                    LoopingGifVideoView(
                        filePath = videoPreviewPath,
                        thumbnailPath = staticThumbPath,
                        cornerRadiusDp = 10.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inline_gif_preview_${result.id}"),
                    )
                }

                loaded != null -> {
                    Image(
                        bitmap = loaded,
                        contentDescription = result.title.ifBlank { result.type },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inline_thumb_image_${result.id}"),
                    )
                }

                isDownloadingPreview -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f))
                            .testTag("inline_result_loading_${result.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = when (result.type) {
                                "animation" -> "GIF"
                                "video" -> "VIDEO"
                                "sticker" -> "STICKER"
                                else -> "PHOTO"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (result.title.isNotBlank()) {
                            Text(
                                text = result.title,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineArticleResultRow(
    result: TelegramInlineResult,
    downloadedPaths: Map<Int, String>,
    onClick: () -> Unit,
) {
    val thumbPath = result.thumbnailLocalPath?.takeIf { it.isNotBlank() }
        ?: result.thumbnailFileId?.let { downloadedPaths[it] }

    var thumbBitmap by remember(thumbPath) {
        mutableStateOf(
            if (!thumbPath.isNullOrBlank()) {
                LocalBitmapCache.getCached(thumbPath, 160)
            } else {
                null
            },
        )
    }
    if (!thumbPath.isNullOrBlank()) {
        LaunchedEffect(thumbPath) {
            if (thumbBitmap == null) {
                thumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                    path = thumbPath,
                    maxDimensionPx = 160,
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("inline_result_${result.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val loaded = thumbBitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = result.title.ifBlank { "Result" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            if (result.title.isNotBlank()) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (result.description.isNotBlank()) {
                Text(
                    text = result.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val DocumentDownloadIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "DocumentDownload",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.59f, 9.0f)
            horizontalLineTo(15.0f)
            verticalLineTo(4.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineToRelative(-4.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(5.0f)
            horizontalLineTo(7.41f)
            curveToRelative(-0.89f, 0.0f, -1.34f, 1.08f, -0.71f, 1.71f)
            lineToRelative(4.59f, 4.59f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
            lineToRelative(4.59f, -4.59f)
            curveToRelative(0.63f, -0.63f, 0.19f, -1.71f, -0.7f, -1.71f)
            close()
            moveTo(5.0f, 19.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            horizontalLineToRelative(12.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineTo(6.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            close()
        }
    }.build()
}

@Composable
private fun InlineKeyboardPanel(
    messageId: Long,
    rows: List<List<TelegramInlineKeyboardButton>>,
    loadingInlineButtonKey: String?,
    enabled: Boolean,
    onButtonClick: (rowIndex: Int, colIndex: Int, button: TelegramInlineKeyboardButton) -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .testTag("inline_keyboard_$messageId"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        rows.forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.forEachIndexed { colIndex, button ->
                    val buttonKey = "$messageId:$rowIndex:$colIndex"
                    val isLoading = loadingInlineButtonKey == buttonKey
                    val isExternalLink = button.type is TelegramInlineButtonType.Url ||
                        button.type is TelegramInlineButtonType.WebApp
                    Surface(
                        onClick = { onButtonClick(rowIndex, colIndex, button) },
                        enabled = enabled && !isLoading,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .testTag("inline_btn_${messageId}_${rowIndex}_${colIndex}"),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(vertical = 8.dp)
                                        .size(16.dp)
                                        .testTag("inline_btn_loading_${messageId}_${rowIndex}_${colIndex}"),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(
                                    text = button.text,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(
                                        horizontal = if (isExternalLink) 16.dp else 10.dp,
                                        vertical = 8.dp,
                                    ),
                                )
                                if (isExternalLink) {
                                    Text(
                                        text = "↗",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 3.dp, end = 5.dp)
                                            .testTag("inline_btn_link_icon_${messageId}_${rowIndex}_${colIndex}"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyKeyboardPanel(
    keyboard: TelegramReplyKeyboard,
    onButtonClick: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("reply_keyboard_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            keyboard.rows.forEachIndexed { rowIndex, row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    row.forEachIndexed { colIndex, label ->
                        Surface(
                            onClick = { onButtonClick(label) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(
                                width = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .testTag("reply_kb_btn_${rowIndex}_${colIndex}"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ReplyKeyboardGridIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ReplyKeyboardGrid",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(4.0f, 4.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(6.0f)
            horizontalLineTo(4.0f)
            close()
            moveTo(14.0f, 4.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(-6.0f)
            close()
            moveTo(4.0f, 14.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(6.0f)
            horizontalLineTo(4.0f)
            close()
            moveTo(14.0f, 14.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(-6.0f)
            close()
        }
    }.build()
}

@Composable
private fun PinnedMessageBanner(
    pinnedMessage: TelegramPinnedMessage,
    onJumpToMessage: () -> Unit,
    onUnpin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onJumpToMessage,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(
            width = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("pinned_message_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pinned Message",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pinnedMessage.snippet.ifBlank { "Message" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onUnpin,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("btn_unpin_message"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Unpin message",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleMessageDialog(
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val zoneId = remember { ZoneId.systemDefault() }
    var targetDateTime by remember {
        mutableStateOf(
            ZonedDateTime.now(zoneId).plusMinutes(30).withSecond(0).withNano(0),
        )
    }
    val formatter = remember {
        DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.getDefault())
    }
    val minAllowed = ZonedDateTime.now(zoneId).plusMinutes(1).withSecond(0).withNano(0)
    fun updateTarget(candidate: ZonedDateTime) {
        targetDateTime = if (candidate.isBefore(minAllowed)) minAllowed else candidate
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("schedule_message_dialog"),
        title = { Text("Schedule Message") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatter.format(targetDateTime),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("text_schedule_target_time"),
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            targetDateTime = ZonedDateTime.now(zoneId)
                                .plusMinutes(30)
                                .withSecond(0)
                                .withNano(0)
                        },
                        label = { Text("In 30 min") },
                        modifier = Modifier.testTag("schedule_preset_30m"),
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            targetDateTime = ZonedDateTime.now(zoneId)
                                .plusHours(1)
                                .withSecond(0)
                                .withNano(0)
                        },
                        label = { Text("In 1 hour") },
                        modifier = Modifier.testTag("schedule_preset_1h"),
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            targetDateTime = ZonedDateTime.now(zoneId)
                                .plusDays(1)
                                .withHour(9)
                                .withMinute(0)
                                .withSecond(0)
                                .withNano(0)
                        },
                        label = { Text("Tomorrow 9:00 AM") },
                        modifier = Modifier.testTag("schedule_preset_tomorrow"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Hour",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { updateTarget(targetDateTime.minusHours(1)) },
                            modifier = Modifier.testTag("btn_schedule_hour_minus"),
                        ) {
                            Text("-1h")
                        }
                        Text(
                            text = String.format(Locale.getDefault(), "%02d", targetDateTime.hour),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        TextButton(
                            onClick = { updateTarget(targetDateTime.plusHours(1)) },
                            modifier = Modifier.testTag("btn_schedule_hour_plus"),
                        ) {
                            Text("+1h")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Minute",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { updateTarget(targetDateTime.minusMinutes(5)) },
                            modifier = Modifier.testTag("btn_schedule_minute_minus"),
                        ) {
                            Text("-5m")
                        }
                        Text(
                            text = String.format(Locale.getDefault(), "%02d", targetDateTime.minute),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        TextButton(
                            onClick = { updateTarget(targetDateTime.plusMinutes(5)) },
                            modifier = Modifier.testTag("btn_schedule_minute_plus"),
                        ) {
                            Text("+5m")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(targetDateTime.toEpochSecond().toInt()) },
                modifier = Modifier.testTag("btn_confirm_schedule"),
            ) {
                Text("Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinConfirmDialog(
    peerName: String,
    onPinForBoth: () -> Unit,
    onPinForSelf: () -> Unit,
    onDismiss: () -> Unit,
) {
    val displayName = peerName.ifBlank { "this user" }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("pin_confirm_dialog"),
        title = { Text("Pin message") },
        text = {
            Text(
                text = "Do you want to pin this message for yourself only or for $displayName too?",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("btn_pin_cancel"),
                ) {
                    Text("Cancel")
                }
                TextButton(
                    onClick = onPinForSelf,
                    modifier = Modifier.testTag("btn_pin_for_self"),
                ) {
                    Text("Pin for me only")
                }
                Button(
                    onClick = onPinForBoth,
                    modifier = Modifier.testTag("btn_pin_for_both"),
                ) {
                    Text("Pin for both")
                }
            }
        },
    )
}

private val ScheduledBannerDateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())

private fun formatScheduledBannerDateTime(sendDateEpochSec: Int): String =
    ScheduledBannerDateTimeFormatter
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochSecond(sendDateEpochSec.toLong()))

@Composable
private fun ScheduledMessagesBanner(
    scheduledMessages: List<TelegramScheduledMessage>,
    pillColor: Color,
    pillBorder: BorderStroke,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bannerText = if (scheduledMessages.size == 1) {
        val single = scheduledMessages.first()
        val timeLabel = formatScheduledBannerDateTime(single.sendDateEpochSec)
        val snippet = single.text.ifBlank { "Message" }
        "Scheduled for $timeLabel · $snippet"
    } else {
        "${scheduledMessages.size} scheduled messages — Tap to view"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = pillColor,
        border = pillBorder,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("scheduled_messages_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = ReceiptScheduleIcon,
                contentDescription = "Scheduled messages",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = bannerText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ScheduledMessagesDialog(
    scheduledMessages: List<TelegramScheduledMessage>,
    onSendNow: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("scheduled_messages_sheet"),
        title = { Text("Scheduled Messages") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = scheduledMessages,
                    key = { it.messageId },
                ) { msg ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scheduled_message_item_${msg.messageId}"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = ReceiptScheduleIcon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Scheduled for ${formatScheduledBannerDateTime(msg.sendDateEpochSec)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = msg.text.ifBlank { "Message" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = { onCancel(msg.messageId) },
                                    modifier = Modifier.testTag("btn_scheduled_cancel_${msg.messageId}"),
                                ) {
                                    Text(
                                        text = "Cancel",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { onSendNow(msg.messageId) },
                                    modifier = Modifier.testTag("btn_scheduled_send_now_${msg.messageId}"),
                                ) {
                                    Text("Send Now")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_close_scheduled_sheet"),
            ) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun VoiceRecordingBar(
    elapsedSec: Int,
    amplitudes: List<Float>,
    onCancel: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voiceRecPulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "voiceRecDotAlpha",
    )
    val pillColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
    val pillBorder = BorderStroke(
        width = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
    val primaryColor = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = pillColor,
        border = pillBorder,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("voice_recording_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444).copy(alpha = dotAlpha)),
            )

            Text(
                text = VoiceWaveformCodec.formatVoiceDuration(elapsedSec),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("text_voice_rec_timer"),
            )

            val barsToDraw = remember(amplitudes) {
                val target = 24
                if (amplitudes.isEmpty()) {
                    List(target) { 0.15f }
                } else if (amplitudes.size >= target) {
                    amplitudes.takeLast(target)
                } else {
                    List(target - amplitudes.size) { 0.12f } + amplitudes
                }
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp),
            ) {
                val count = barsToDraw.size.coerceAtLeast(1)
                val slotWidth = size.width / count.toFloat()
                val barWidth = (slotWidth * 0.55f).coerceIn(2.dp.toPx(), 4.dp.toPx())
                val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
                val minHeight = 3.dp.toPx()

                for (i in 0 until count) {
                    val amp = barsToDraw[i].coerceIn(0.1f, 1f)
                    val barHeight = (size.height * amp).coerceAtLeast(minHeight)
                    val left = i * slotWidth + (slotWidth - barWidth) / 2f
                    val top = (size.height - barHeight) / 2f
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.85f),
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barHeight),
                        cornerRadius = corner,
                    )
                }
            }

            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(38.dp)
                    .testTag("btn_voice_cancel"),
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Cancel voice recording",
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(primaryColor)
                    .clickable(onClick = onSend)
                    .testTag("btn_voice_send"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send voice message",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
