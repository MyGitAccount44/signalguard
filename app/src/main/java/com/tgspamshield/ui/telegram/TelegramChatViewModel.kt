package com.tgspamshield.ui.telegram

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.SharedMediaItem
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.data.telegram.normalizeTelegramReactionEmoji
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerationState
import com.tgspamshield.domain.aigif.AiGifGenerator
import com.tgspamshield.domain.aigif.AiGifPromptParser
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.aigif.DEFAULT_AI_GIF_COUNT
import com.tgspamshield.domain.aigif.clampAiGifCount
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramReplyPreview
import com.tgspamshield.domain.messaging.extractReplyThumbnail
import com.tgspamshield.domain.messaging.formatGroupMemberCount
import com.tgspamshield.domain.messaging.toReplyPreview
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.TelegramMentionQuery
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.model.applyMentionSuggestion
import com.tgspamshield.domain.model.parseTelegramAtQuery
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.ui.common.isImageMimeType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface TelegramChatEffect {
    data class OpenUrl(val url: String) : TelegramChatEffect
    data class CopyToClipboard(val text: String) : TelegramChatEffect
}

data class TelegramChatUiState(
    val chatId: Long,
    val title: String,
    val kind: TelegramChatKind,
    val peerUserId: Long? = null,
    val messages: List<TelegramChatMessage> = emptyList(),
    val draft: String = "",
    val isLoading: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val hasMoreOlderMessages: Boolean = true,
    val isSending: Boolean = false,
    val errorMessage: String? = null,
    val downloadedPaths: Map<Int, String> = emptyMap(),
    val downloadingFileIds: Set<Int> = emptySet(),
    val replyingTo: TelegramChatMessage? = null,
    val pendingPhotoPath: String? = null,
    val lightboxPhotoPath: String? = null,
    val lightboxIsAnimation: Boolean = false,
    val lightboxVideoPath: String? = null,
    val pendingVideoFileId: Int? = null,
    val actionMenuMessage: TelegramChatMessage? = null,
    val defaultReactionEmoji: String = "❤️",
    val availableReactions: List<String> = TelegramClient.DEFAULT_TELEGRAM_REACTIONS,
    val statusMessage: String? = null,
    val selectedMessageIds: Set<Long> = emptySet(),
    val editingMessage: TelegramChatMessage? = null,
    val showForwardPickerForIds: List<Long> = emptyList(),
    val forwardTargets: List<TelegramChatSummary> = emptyList(),
    val pendingDeleteMessageIds: List<Long> = emptyList(),
    val canDeletePendingForAll: Boolean = false,
    val mentionSuggestions: List<TelegramMentionSuggestion> = emptyList(),
    val showQuickBotChips: Boolean = false,
    val quickBotSuggestions: List<String> = emptyList(),
    val activeInlineBotUsername: String? = null,
    val inlineResults: List<TelegramInlineResult> = emptyList(),
    val isLoadingInlineResults: Boolean = false,
    val lastReadOutboxMessageId: Long = 0L,
    val chatAvatarLocalPath: String? = null,
    val chatSubtitle: String? = null,
    val memberCount: Int? = null,
    val isPeerOnline: Boolean = false,
    val inspectingReactionMessageId: Long? = null,
    val inspectingReactionFilterEmoji: String? = null,
    val reactors: List<TelegramMessageReactor> = emptyList(),
    val isLoadingReactors: Boolean = false,
    val scrollToBottomNonce: Int = 0,
    val isBot: Boolean = false,
    val loadingInlineButtonKey: String? = null,
    val callbackAlertText: String? = null,
    val activeReplyKeyboard: TelegramReplyKeyboard? = null,
    val isReplyKeyboardVisible: Boolean = false,
    val aiGifState: AiGifGenerationState = AiGifGenerationState.Idle,
    val aiGifProvider: AiGifProvider = AiGifProvider.CLOUDFLARE_FLUX,
    val aiGifCount: Int = DEFAULT_AI_GIF_COUNT,
)

class TelegramChatViewModel(
    private val telegramClient: TelegramClient,
    private val chatId: Long,
    title: String,
    kind: TelegramChatKind,
    peerUserId: Long?,
    private val settingsRepository: SettingsRepository? = null,
    private val allowedMessageNotifier: AllowedMessageNotifier? = null,
    initialDraft: String = "",
    initialPhotoPath: String? = null,
    initialShareNonce: Long = 0L,
    private val aiGifGenerator: AiGifGenerator? = null,
) : ViewModel() {

    private val initialCachedSummary: TelegramChatSummary? =
        telegramClient.cachedChats.value.firstOrNull { it.chatId == chatId }

    private val initialResolvedKind: TelegramChatKind = initialCachedSummary?.kind ?: kind
    private val initialResolvedPeerUserId: Long? = peerUserId ?: initialCachedSummary?.peerUserId
    private val initialResolvedMemberCount: Int? = initialCachedSummary?.memberCount
    private val initialResolvedIsBot: Boolean = initialCachedSummary?.isBot == true

    private val _uiState = MutableStateFlow(
        TelegramChatUiState(
            chatId = chatId,
            title = title.ifBlank { initialCachedSummary?.title.orEmpty() },
            kind = initialResolvedKind,
            peerUserId = initialResolvedPeerUserId,
            draft = initialDraft,
            pendingPhotoPath = initialPhotoPath?.takeIf { it.isNotBlank() },
            defaultReactionEmoji = settingsRepository?.settings?.value?.defaultReactionEmoji
                ?.ifBlank { "❤️" } ?: "❤️",
            chatAvatarLocalPath = initialCachedSummary?.avatarLocalPath?.takeIf { it.isNotBlank() },
            chatSubtitle = defaultSubtitleForKind(
                kind = initialResolvedKind,
                memberCount = initialResolvedMemberCount,
                isBot = initialResolvedIsBot,
            ),
            memberCount = initialResolvedMemberCount,
            isBot = initialResolvedIsBot,
            isPeerOnline = !initialResolvedIsBot &&
                initialResolvedKind == TelegramChatKind.PRIVATE &&
                initialResolvedPeerUserId != null &&
                (
                    initialResolvedPeerUserId in telegramClient.onlineUserIds.value ||
                        initialCachedSummary?.isOnline == true
                    ),
            aiGifState = if (initialResolvedKind != TelegramChatKind.CHANNEL) {
                AiGifPromptParser.parsePrompt(initialDraft)?.let { AiGifGenerationState.Ready(it) }
                    ?: AiGifGenerationState.Idle
            } else {
                AiGifGenerationState.Idle
            },
            aiGifProvider = settingsRepository?.settings?.value?.aiGifProvider
                ?: AiGifProvider.CLOUDFLARE_FLUX,
            aiGifCount = clampAiGifCount(
                settingsRepository?.settings?.value?.aiGifCount ?: DEFAULT_AI_GIF_COUNT,
            ),
        ),
    )
    val uiState: StateFlow<TelegramChatUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<TelegramChatEffect>(extraBufferCapacity = 32)
    val effects: SharedFlow<TelegramChatEffect> = _effects.asSharedFlow()

    private var refreshJob: Job? = null
    private var loadOlderJob: Job? = null
    private var reactionsLoadJob: Job? = null
    private var reactionInspectorJob: Job? = null
    private var mentionSearchJob: Job? = null
    private var inlineQueryJob: Job? = null
    private var aiGifJob: Job? = null
    private var chatAvatarFileId: Int? = null
    private var appliedShareNonce: Long = initialShareNonce
    private val markedReadMessageIds = mutableSetOf<Long>()
    private val viewedMessageIds = mutableSetOf<Long>()
    private val failedDownloadFileIds = mutableSetOf<Int>()
    private var reactionUpdateSeq: Long = 0L
    private val liveReactionsByMessageId = mutableMapOf<Long, Pair<Long, List<TelegramReactionCount>>>()
    private var lastReplyKeyboardMessageId: Long? = null

    init {
        if (chatId != 0L) {
            allowedMessageNotifier?.activeChatId = chatId
            allowedMessageNotifier?.cancelChatNotification(chatId)
        }
        initialCachedSummary?.let { cached ->
            val fileId = cached.avatarFileId?.takeIf { it > 0 }
            chatAvatarFileId = fileId
            if (cached.avatarLocalPath.isNullOrBlank() && fileId != null) {
                requestMediaDownload(fileId)
            }
        }
        viewModelScope.launch {
            telegramClient.chatUpdates
                .filter { updatedChatId -> updatedChatId == chatId }
                .conflate()
                .collect {
                    refresh()
                }
        }
        viewModelScope.launch {
            telegramClient.chatReadOutboxUpdates
                .filter { (updatedChatId, _) -> updatedChatId == chatId }
                .collect { (_, readOutboxId) ->
                    _uiState.update { state ->
                        state.copy(lastReadOutboxMessageId = readOutboxId)
                    }
                }
        }
        viewModelScope.launch {
            telegramClient.reactionUpdates
                .filter { update -> update.chatId == chatId }
                .collect { update ->
                    var reactionsToDownload: List<TelegramReactionCount> = emptyList()
                    _uiState.update { state ->
                        val seq = ++reactionUpdateSeq
                        val resolvedReactions = update.reactions.withDownloadedPaths(state.downloadedPaths)
                        liveReactionsByMessageId[update.messageId] = seq to resolvedReactions
                        reactionsToDownload = resolvedReactions
                        var changed = false
                        val updatedMessages = state.messages.map { msg ->
                            if (msg.id == update.messageId) {
                                changed = true
                                msg.copy(reactions = resolvedReactions)
                            } else {
                                msg
                            }
                        }
                        val updatedActionMenu = state.actionMenuMessage?.let { actionMsg ->
                            if (actionMsg.id == update.messageId) {
                                actionMsg.copy(reactions = resolvedReactions)
                            } else {
                                actionMsg
                            }
                        }
                        if (changed || updatedActionMenu != state.actionMenuMessage) {
                            state.copy(
                                messages = if (changed) updatedMessages else state.messages,
                                actionMenuMessage = updatedActionMenu,
                            )
                        } else {
                            state
                        }
                    }
                    requestReactorAvatarDownloads(reactionsToDownload)
                }
        }
        viewModelScope.launch {
            telegramClient.onlineUserIds.collect { onlineIds ->
                _uiState.update { state ->
                    val isOnline = !state.isBot &&
                        state.kind == TelegramChatKind.PRIVATE &&
                        state.peerUserId != null &&
                        state.peerUserId in onlineIds
                    if (state.isPeerOnline != isOnline) {
                        state.copy(isPeerOnline = isOnline)
                    } else {
                        state
                    }
                }
            }
        }
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    val emoji = settings.defaultReactionEmoji.ifBlank { "❤️" }
                    _uiState.update {
                        it.copy(
                            defaultReactionEmoji = emoji,
                            aiGifProvider = settings.aiGifProvider,
                            aiGifCount = clampAiGifCount(settings.aiGifCount),
                        )
                    }
                }
            }
        }
        if (chatId != 0L) {
            viewModelScope.launch {
                try {
                    telegramClient.openChat(chatId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Best-effort chat lifecycle open.
                }
            }
        }
        refresh()
    }

    fun refresh() {
        refreshJob?.cancel()
        if (chatId != 0L) {
            allowedMessageNotifier?.cancelChatNotification(chatId)
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        refreshJob = viewModelScope.launch {
            try {
                val summary = try {
                    telegramClient.getChatSummary(chatId)
                        ?: telegramClient.cachedChats.value.firstOrNull { it.chatId == chatId }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    telegramClient.cachedChats.value.firstOrNull { it.chatId == chatId }
                }
                if (summary != null) {
                    applyChatSummary(summary)
                } else {
                    val currentState = _uiState.value
                    val fallbackPeerId = currentState.peerUserId?.takeIf { it > 0L }
                    if (currentState.kind == TelegramChatKind.PRIVATE && !currentState.isBot && fallbackPeerId != null) {
                        val peerProfile = try {
                            telegramClient.getUser(fallbackPeerId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        if (peerProfile?.type == UserType.BOT) {
                            _uiState.update { state ->
                                state.copy(
                                    isBot = true,
                                    isPeerOnline = false,
                                    chatSubtitle = defaultSubtitleForKind(
                                        kind = state.kind,
                                        memberCount = state.memberCount,
                                        isBot = true,
                                    ),
                                )
                            }
                        }
                    }
                }
                val seqBeforeLoad = reactionUpdateSeq
                val loaded = telegramClient.getChatMessages(chatId, 50)
                    .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                val readOutboxId = try {
                    telegramClient.getChatLastReadOutboxMessageId(chatId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.value.lastReadOutboxMessageId
                }
                var mergedForMedia: List<TelegramChatMessage> = emptyList()
                _uiState.update { state ->
                    val downloaded = state.downloadedPaths
                    val loadedWithLive = loaded.map { msg ->
                        msg.withMergedLiveReactions(
                            liveReactionsByMessageId = liveReactionsByMessageId,
                            seqBeforeLoad = seqBeforeLoad,
                        ).withDownloadedPaths(downloaded)
                    }
                    val loadedIds = loadedWithLive.map { it.id }.toSet()
                    val oldestLoaded = loadedWithLive.firstOrNull()
                    val preservedOlder = if (oldestLoaded != null) {
                        state.messages.filter { existing ->
                            existing.id !in loadedIds &&
                                (
                                    existing.timestampEpochMs < oldestLoaded.timestampEpochMs ||
                                        (existing.timestampEpochMs == oldestLoaded.timestampEpochMs && existing.id < oldestLoaded.id)
                                    )
                        }.map { existing ->
                            existing.withMergedLiveReactions(
                                liveReactionsByMessageId = liveReactionsByMessageId,
                                seqBeforeLoad = seqBeforeLoad,
                            ).withDownloadedPaths(downloaded)
                        }
                    } else {
                        emptyList()
                    }
                    val merged = (preservedOlder + loadedWithLive)
                        .distinctBy { it.id }
                        .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                        .resolveMissingReplyPreviews(downloaded)
                    mergedForMedia = merged
                    val updatedActionMenu = state.actionMenuMessage?.let { actionMsg ->
                        merged.firstOrNull { it.id == actionMsg.id } ?: actionMsg
                    }
                    val (derivedReplyKeyboard, derivedReplyKeyboardMsgId) = deriveActiveReplyKeyboard(merged)
                    val nextReplyKeyboardVisible = when {
                        derivedReplyKeyboard == null -> false
                        derivedReplyKeyboardMsgId != lastReplyKeyboardMessageId -> true
                        else -> state.isReplyKeyboardVisible
                    }
                    lastReplyKeyboardMessageId = derivedReplyKeyboardMsgId
                    state.copy(
                        messages = merged,
                        actionMenuMessage = updatedActionMenu,
                        lastReadOutboxMessageId = readOutboxId,
                        activeReplyKeyboard = derivedReplyKeyboard,
                        isReplyKeyboardVisible = nextReplyKeyboardVisible,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
                requestMediaDownloadsForMessages(mergedForMedia)
                val unviewedIds = loaded
                    .map { it.id }
                    .filter { it > 0L && it !in viewedMessageIds }
                if (chatId != 0L && unviewedIds.isNotEmpty()) {
                    try {
                        viewedMessageIds.addAll(unviewedIds)
                        telegramClient.viewMessages(chatId, unviewedIds)
                    } catch (e: CancellationException) {
                        viewedMessageIds.removeAll(unviewedIds.toSet())
                        throw e
                    } catch (_: Exception) {
                        // View tracking failure is non-fatal.
                    }
                }
                val unreadIncomingIds = loaded
                    .filter { !it.isOutgoing && it.id !in markedReadMessageIds }
                    .map { it.id }
                if (unreadIncomingIds.isNotEmpty()) {
                    try {
                        markedReadMessageIds.addAll(unreadIncomingIds)
                        telegramClient.markChatRead(chatId, unreadIncomingIds)
                    } catch (e: CancellationException) {
                        markedReadMessageIds.removeAll(unreadIncomingIds.toSet())
                        throw e
                    } catch (_: Exception) {
                        // Read receipt failure is non-fatal.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Failed to load Telegram messages.",
                    )
                }
            }
        }
    }

    fun loadOlderMessages() {
        val current = _uiState.value
        if (current.isLoadingOlder || !current.hasMoreOlderMessages) return
        val oldestId = current.messages.firstOrNull()?.id ?: return
        _uiState.update { it.copy(isLoadingOlder = true) }
        loadOlderJob?.cancel()
        loadOlderJob = viewModelScope.launch {
            try {
                val seqBeforeLoad = reactionUpdateSeq
                val older = telegramClient.getChatMessages(
                    chatId = chatId,
                    limit = 40,
                    fromMessageId = oldestId,
                )
                var newlyAddedMessages: List<TelegramChatMessage> = emptyList()
                _uiState.update { state ->
                    val downloaded = state.downloadedPaths
                    val existingIds = state.messages.map { it.id }.toSet()
                    val dedupedOlder = older
                        .filter { it.id !in existingIds }
                        .distinctBy { it.id }
                        .map { msg ->
                            msg.withMergedLiveReactions(
                                liveReactionsByMessageId = liveReactionsByMessageId,
                                seqBeforeLoad = seqBeforeLoad,
                            ).withDownloadedPaths(downloaded)
                        }
                    val merged = (state.messages + dedupedOlder)
                        .distinctBy { it.id }
                        .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                        .resolveMissingReplyPreviews(downloaded)
                    val newlyResolvedReplies = merged.filter { msg ->
                        val old = state.messages.firstOrNull { it.id == msg.id }
                        old != null && old.replyPreview == null && msg.replyPreview != null
                    }
                    newlyAddedMessages = (dedupedOlder + newlyResolvedReplies).distinctBy { it.id }
                    val newlyAddedCount = merged.size - existingIds.size
                    state.copy(
                        messages = merged,
                        isLoadingOlder = false,
                        hasMoreOlderMessages = newlyAddedCount > 0,
                    )
                }
                requestMediaDownloadsForMessages(newlyAddedMessages)
                val unviewedOlderIds = newlyAddedMessages
                    .map { it.id }
                    .filter { it > 0L && it !in viewedMessageIds }
                if (chatId != 0L && unviewedOlderIds.isNotEmpty()) {
                    try {
                        viewedMessageIds.addAll(unviewedOlderIds)
                        telegramClient.viewMessages(chatId, unviewedOlderIds)
                    } catch (e: CancellationException) {
                        viewedMessageIds.removeAll(unviewedOlderIds.toSet())
                        throw e
                    } catch (_: Exception) {
                        // View tracking failure is non-fatal.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing messages; finally resets isLoadingOlder.
            } finally {
                _uiState.update { state ->
                    if (state.isLoadingOlder) state.copy(isLoadingOlder = false) else state
                }
            }
        }
    }

    private fun requestReactorAvatarDownloads(reactions: List<TelegramReactionCount>) {
        reactions.forEach { reaction ->
            reaction.recentReactors.forEach { sender ->
                val reactorFileId = sender.avatarFileId
                if (sender.avatarLocalPath.isNullOrBlank() && reactorFileId != null && reactorFileId > 0) {
                    requestMediaDownload(reactorFileId)
                }
            }
        }
    }

    private fun requestMediaDownloadsForMessages(messages: List<TelegramChatMessage>) {
        messages.forEach { message ->
            val avatarFileId = message.senderAvatarFileId
            if (message.senderAvatarLocalPath.isNullOrBlank() && avatarFileId != null && avatarFileId > 0) {
                requestMediaDownload(avatarFileId)
            }
            requestReactorAvatarDownloads(message.reactions)
            val preview = message.linkPreview
            val thumbnailFileId = preview?.thumbnailFileId
            if (preview != null && preview.thumbnailLocalPath.isNullOrBlank() && thumbnailFileId != null && thumbnailFileId > 0) {
                requestMediaDownload(thumbnailFileId)
            }
            val replyPreview = message.replyPreview
            val replyThumbFileId = replyPreview?.thumbnailFileId
            if (replyPreview != null &&
                replyPreview.thumbnailPath.isNullOrBlank() &&
                replyThumbFileId != null &&
                replyThumbFileId > 0
            ) {
                requestMediaDownload(replyThumbFileId)
            }
            val media = message.media
            if (media != null) {
                when (media.kind) {
                    TelegramMediaKind.ANIMATION, TelegramMediaKind.STICKER -> {
                        val mediaThumbFileId = media.thumbnailFileId
                        if (media.thumbnailLocalPath.isNullOrBlank() && mediaThumbFileId != null && mediaThumbFileId > 0) {
                            requestMediaDownload(mediaThumbFileId)
                        }
                        if (media.localPath.isNullOrBlank() && media.fileId > 0) {
                            requestMediaDownload(media.fileId)
                        }
                    }
                    TelegramMediaKind.VIDEO -> {
                        val mediaThumbFileId = media.thumbnailFileId
                        if (media.thumbnailLocalPath.isNullOrBlank() && mediaThumbFileId != null && mediaThumbFileId > 0) {
                            requestMediaDownload(mediaThumbFileId)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun onComposerTextChanged(text: String) {
        onDraftChange(text)
    }

    fun onDraftChange(value: String) {
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.editingMessage != null) {
            mentionSearchJob?.cancel()
            inlineQueryJob?.cancel()
            aiGifJob?.cancel()
            _uiState.update {
                it.copy(
                    draft = value,
                    mentionSuggestions = emptyList(),
                    showQuickBotChips = false,
                    quickBotSuggestions = emptyList(),
                    activeInlineBotUsername = null,
                    inlineResults = emptyList(),
                    isLoadingInlineResults = false,
                    aiGifState = AiGifGenerationState.Idle,
                )
            }
            return
        }

        val aiGifPrompt = AiGifPromptParser.parsePrompt(value)
        if (aiGifPrompt != null) {
            mentionSearchJob?.cancel()
            inlineQueryJob?.cancel()
            val existingAiState = current.aiGifState
            val nextAiState = when {
                existingAiState is AiGifGenerationState.Results && existingAiState.prompt == aiGifPrompt -> {
                    existingAiState
                }
                existingAiState is AiGifGenerationState.Generating && existingAiState.prompt == aiGifPrompt -> {
                    existingAiState
                }
                else -> {
                    aiGifJob?.cancel()
                    AiGifGenerationState.Ready(aiGifPrompt)
                }
            }
            _uiState.update {
                it.copy(
                    draft = value,
                    mentionSuggestions = emptyList(),
                    showQuickBotChips = false,
                    quickBotSuggestions = emptyList(),
                    activeInlineBotUsername = null,
                    inlineResults = emptyList(),
                    isLoadingInlineResults = false,
                    aiGifState = nextAiState,
                )
            }
            return
        }

        aiGifJob?.cancel()

        when (val parsed = parseTelegramAtQuery(value)) {
            is TelegramMentionQuery.MentionPrefix -> {
                inlineQueryJob?.cancel()
                mentionSearchJob?.cancel()
                val matchingBots = QUICK_INLINE_BOTS.filter { bot ->
                    parsed.prefix.isEmpty() || bot.startsWith(parsed.prefix, ignoreCase = true)
                }
                _uiState.update {
                    it.copy(
                        draft = value,
                        showQuickBotChips = matchingBots.isNotEmpty(),
                        quickBotSuggestions = matchingBots,
                        activeInlineBotUsername = null,
                        inlineResults = emptyList(),
                        isLoadingInlineResults = false,
                        aiGifState = AiGifGenerationState.Idle,
                    )
                }
                mentionSearchJob = viewModelScope.launch {
                    delay(200L)
                    try {
                        val suggestions = telegramClient.searchChatMembersForMention(chatId, parsed.prefix)
                        _uiState.update { state ->
                            if (parseTelegramAtQuery(state.draft) == parsed) {
                                state.copy(mentionSuggestions = suggestions)
                            } else {
                                state
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.update { state ->
                            if (parseTelegramAtQuery(state.draft) == parsed) {
                                state.copy(mentionSuggestions = emptyList())
                            } else {
                                state
                            }
                        }
                    }
                }
            }
            is TelegramMentionQuery.InlineBotQuery -> {
                mentionSearchJob?.cancel()
                inlineQueryJob?.cancel()
                _uiState.update {
                    it.copy(
                        draft = value,
                        mentionSuggestions = emptyList(),
                        showQuickBotChips = false,
                        quickBotSuggestions = emptyList(),
                        activeInlineBotUsername = parsed.botUsername,
                        isLoadingInlineResults = true,
                        aiGifState = AiGifGenerationState.Idle,
                    )
                }
                inlineQueryJob = viewModelScope.launch {
                    delay(350L)
                    try {
                        val results = telegramClient.queryInlineBot(
                            chatId = chatId,
                            botUsername = parsed.botUsername,
                            query = parsed.query,
                        )
                        _uiState.update { state ->
                            if (parseTelegramAtQuery(state.draft) == parsed) {
                                val downloaded = state.downloadedPaths
                                state.copy(
                                    inlineResults = results.map { it.withDownloadedPaths(downloaded) },
                                    isLoadingInlineResults = false,
                                )
                            } else {
                                state
                            }
                        }
                        results.forEach { result ->
                            val thumbFileId = result.thumbnailFileId
                            if (result.thumbnailLocalPath.isNullOrBlank() && thumbFileId != null && thumbFileId > 0) {
                                requestMediaDownload(thumbFileId)
                            }
                            if (result.type == "animation") {
                                val mediaFileId = result.mediaFileId
                                if ((thumbFileId == null || !result.thumbnailIsMpeg4) &&
                                    result.mediaLocalPath.isNullOrBlank() &&
                                    mediaFileId != null &&
                                    mediaFileId > 0
                                ) {
                                    requestMediaDownload(mediaFileId)
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        _uiState.update { state ->
                            if (parseTelegramAtQuery(state.draft) == parsed) {
                                state.copy(
                                    inlineResults = emptyList(),
                                    isLoadingInlineResults = false,
                                )
                            } else {
                                state
                            }
                        }
                    }
                }
            }
            TelegramMentionQuery.None -> {
                mentionSearchJob?.cancel()
                inlineQueryJob?.cancel()
                _uiState.update {
                    it.copy(
                        draft = value,
                        mentionSuggestions = emptyList(),
                        showQuickBotChips = false,
                        quickBotSuggestions = emptyList(),
                        activeInlineBotUsername = null,
                        inlineResults = emptyList(),
                        isLoadingInlineResults = false,
                        aiGifState = AiGifGenerationState.Idle,
                    )
                }
            }
        }
    }

    fun generateAiGifs() {
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.editingMessage != null) return
        val prompt = AiGifPromptParser.parsePrompt(current.draft)
            ?.takeIf { it.isNotBlank() }
            ?: return
        val generator = aiGifGenerator ?: run {
            _uiState.update {
                it.copy(
                    aiGifState = AiGifGenerationState.Error(
                        prompt = prompt,
                        message = "AI GIF generator is unavailable.",
                    ),
                )
            }
            return
        }
        val settings = settingsRepository?.settings?.value ?: ShieldSettings()
        val provider = settings.aiGifProvider
        val count = clampAiGifCount(settings.aiGifCount)
        val apiKey = when (provider) {
            AiGifProvider.HUGGINGFACE_FLUX -> settings.aiGifHuggingFaceApiKey
            AiGifProvider.CLOUDFLARE_FLUX -> settings.aiGifCloudflareApiKey
            AiGifProvider.GEMINI_SPRITE -> settings.aiGifGeminiApiKey
            AiGifProvider.FAL_VIDEO -> settings.aiGifFalApiKey
        }.trim()
        val accountId = if (provider.requiresAccountId) {
            settings.aiGifCloudflareAccountId.trim()
        } else {
            ""
        }

        if (apiKey.isBlank() || (provider.requiresAccountId && accountId.isBlank())) {
            val missingMessage = when {
                provider.requiresAccountId && accountId.isBlank() && apiKey.isBlank() ->
                    "Add your ${provider.displayName} Account ID and API token in Settings → AI GIF Generator"
                provider.requiresAccountId && accountId.isBlank() ->
                    "Add your ${provider.displayName} Account ID in Settings → AI GIF Generator"
                else ->
                    "Add your API key in Settings → AI GIF Generator"
            }
            _uiState.update {
                it.copy(
                    aiGifState = AiGifGenerationState.Error(
                        prompt = prompt,
                        message = missingMessage,
                        missingApiKey = true,
                    ),
                )
            }
            return
        }

        aiGifJob?.cancel()
        _uiState.update {
            it.copy(
                aiGifProvider = provider,
                aiGifCount = count,
                aiGifState = AiGifGenerationState.Generating(
                    prompt = prompt,
                    completed = 0,
                    total = count,
                ),
            )
        }

        aiGifJob = viewModelScope.launch {
            val result = generator.generate(
                prompt = prompt,
                provider = provider,
                apiKey = apiKey,
                count = count,
                accountId = accountId,
                onProgress = { completed, total ->
                    _uiState.update { state ->
                        val gen = state.aiGifState
                        if (gen is AiGifGenerationState.Generating && gen.prompt == prompt) {
                            state.copy(
                                aiGifState = AiGifGenerationState.Generating(
                                    prompt = prompt,
                                    completed = completed,
                                    total = total,
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
            result.fold(
                onSuccess = { candidates ->
                    _uiState.update { state ->
                        if (AiGifPromptParser.parsePrompt(state.draft) == prompt) {
                            state.copy(
                                aiGifState = if (candidates.isEmpty()) {
                                    AiGifGenerationState.Error(
                                        prompt = prompt,
                                        message = "No GIFs were generated. Please try again.",
                                    )
                                } else {
                                    AiGifGenerationState.Results(prompt = prompt, candidates = candidates)
                                },
                            )
                        } else {
                            state
                        }
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { state ->
                        if (AiGifPromptParser.parsePrompt(state.draft) == prompt) {
                            state.copy(
                                aiGifState = AiGifGenerationState.Error(
                                    prompt = prompt,
                                    message = error.message?.takeIf { it.isNotBlank() }
                                        ?: "Failed to generate AI GIFs.",
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
        }
    }

    fun cancelAiGifGeneration() {
        aiGifJob?.cancel()
        aiGifJob = null
        _uiState.update { state ->
            val prompt = AiGifPromptParser.parsePrompt(state.draft)
            state.copy(
                aiGifState = if (prompt != null) {
                    AiGifGenerationState.Ready(prompt)
                } else {
                    AiGifGenerationState.Idle
                },
            )
        }
    }

    fun selectAiGifCandidate(candidate: AiGifCandidate) {
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) return
        aiGifJob?.cancel()
        aiGifJob = null
        val replyToId = current.replyingTo?.id
        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = telegramClient.sendAnimationMessage(
                    chatId = chatId,
                    filePath = candidate.localGifPath,
                    width = candidate.width,
                    height = candidate.height,
                    caption = "",
                    replyToMessageId = replyToId,
                )
                result.fold(
                    onSuccess = {
                        _uiState.update {
                            it.copy(
                                draft = "",
                                replyingTo = null,
                                isSending = false,
                                errorMessage = null,
                                aiGifState = AiGifGenerationState.Idle,
                                scrollToBottomNonce = it.scrollToBottomNonce + 1,
                            )
                        }
                        refresh()
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isSending = false,
                                errorMessage = error.message ?: "Failed to send GIF.",
                            )
                        }
                    },
                )
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isSending = false) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = t.message ?: "Failed to send GIF.",
                    )
                }
            }
        }
    }

    fun onSelectMention(username: String) {
        mentionSearchJob?.cancel()
        inlineQueryJob?.cancel()
        _uiState.update { state ->
            state.copy(
                draft = applyMentionSuggestion(state.draft, username),
                mentionSuggestions = emptyList(),
                showQuickBotChips = false,
                quickBotSuggestions = emptyList(),
            )
        }
    }

    fun onSelectQuickBot(botUsername: String) {
        val cleanBot = botUsername.trim().removePrefix("@")
        if (cleanBot.isEmpty()) return
        onDraftChange("@$cleanBot ")
    }

    fun onSelectInlineResult(result: TelegramInlineResult) {
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) return
        mentionSearchJob?.cancel()
        inlineQueryJob?.cancel()
        val replyToId = current.replyingTo?.id ?: 0L
        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val sent = telegramClient.sendInlineQueryResult(
                    chatId = chatId,
                    queryId = result.queryId,
                    resultId = result.id,
                    replyToMessageId = replyToId,
                )
                if (sent) {
                    _uiState.update {
                        it.copy(
                            draft = "",
                            replyingTo = null,
                            pendingPhotoPath = null,
                            mentionSuggestions = emptyList(),
                            showQuickBotChips = false,
                            quickBotSuggestions = emptyList(),
                            activeInlineBotUsername = null,
                            inlineResults = emptyList(),
                            isLoadingInlineResults = false,
                            isSending = false,
                            errorMessage = null,
                            scrollToBottomNonce = it.scrollToBottomNonce + 1,
                        )
                    }
                    refresh()
                } else {
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            errorMessage = "Failed to send inline result.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send inline result.",
                    )
                }
            }
        }
    }

    private fun applyChatSummary(summary: TelegramChatSummary) {
        val fileId = summary.avatarFileId?.takeIf { it > 0 }
        chatAvatarFileId = fileId
        _uiState.update { state ->
            val resolvedAvatar = summary.avatarLocalPath?.takeIf { it.isNotBlank() }
                ?: fileId?.let { state.downloadedPaths[it] }?.takeIf { it.isNotBlank() }
                ?: state.chatAvatarLocalPath
            val resolvedPeerUserId = state.peerUserId ?: summary.peerUserId
            val isBot = summary.isBot || state.isBot
            val isPeerOnline = !isBot &&
                summary.kind == TelegramChatKind.PRIVATE &&
                resolvedPeerUserId != null &&
                (resolvedPeerUserId in telegramClient.onlineUserIds.value || summary.isOnline)
            val resolvedMemberCount = summary.memberCount ?: state.memberCount
            state.copy(
                title = state.title.ifBlank { summary.title },
                kind = summary.kind,
                peerUserId = resolvedPeerUserId,
                chatAvatarLocalPath = resolvedAvatar,
                chatSubtitle = defaultSubtitleForKind(summary.kind, resolvedMemberCount, isBot),
                memberCount = resolvedMemberCount,
                isBot = isBot,
                isPeerOnline = isPeerOnline,
            )
        }
        val currentState = _uiState.value
        val hasPathForCurrentFile = !summary.avatarLocalPath.isNullOrBlank() ||
            (fileId != null && !currentState.downloadedPaths[fileId].isNullOrBlank())
        if (!hasPathForCurrentFile && fileId != null) {
            requestMediaDownload(fileId)
        }
    }

    fun requestMediaDownload(fileId: Int) {
        val current = _uiState.value
        if (fileId <= 0 ||
            fileId in current.downloadedPaths ||
            fileId in current.downloadingFileIds ||
            fileId in failedDownloadFileIds
        ) {
            return
        }
        _uiState.update { it.copy(downloadingFileIds = it.downloadingFileIds + fileId) }
        viewModelScope.launch {
            try {
                val path = telegramClient.downloadFile(fileId)
                if (!path.isNullOrBlank()) {
                    _uiState.update { state ->
                        val updatedChatAvatar = if (chatAvatarFileId == fileId) {
                            path
                        } else {
                            state.chatAvatarLocalPath
                        }
                        val shouldOpenVideo = state.pendingVideoFileId == fileId
                        state.copy(
                            downloadedPaths = state.downloadedPaths + (fileId to path),
                            downloadingFileIds = state.downloadingFileIds - fileId,
                            chatAvatarLocalPath = updatedChatAvatar,
                            messages = state.messages.map { it.withDownloadedFile(fileId, path) },
                            replyingTo = state.replyingTo?.withDownloadedFile(fileId, path),
                            actionMenuMessage = state.actionMenuMessage?.withDownloadedFile(fileId, path),
                            inlineResults = state.inlineResults.map { it.withDownloadedFile(fileId, path) },
                            pendingVideoFileId = if (shouldOpenVideo) null else state.pendingVideoFileId,
                            lightboxVideoPath = if (shouldOpenVideo) path else state.lightboxVideoPath,
                        )
                    }
                } else {
                    failedDownloadFileIds.add(fileId)
                    _uiState.update { state ->
                        val wasPendingVideo = state.pendingVideoFileId == fileId
                        state.copy(
                            downloadingFileIds = state.downloadingFileIds - fileId,
                            pendingVideoFileId = if (wasPendingVideo) null else state.pendingVideoFileId,
                            statusMessage = if (wasPendingVideo) "Couldn't download video." else state.statusMessage,
                        )
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { state ->
                    state.copy(
                        downloadingFileIds = state.downloadingFileIds - fileId,
                        pendingVideoFileId = if (state.pendingVideoFileId == fileId) null else state.pendingVideoFileId,
                    )
                }
                throw e
            } catch (_: Exception) {
                failedDownloadFileIds.add(fileId)
                _uiState.update { state ->
                    val wasPendingVideo = state.pendingVideoFileId == fileId
                    state.copy(
                        downloadingFileIds = state.downloadingFileIds - fileId,
                        pendingVideoFileId = if (wasPendingVideo) null else state.pendingVideoFileId,
                        statusMessage = if (wasPendingVideo) "Couldn't download video." else state.statusMessage,
                    )
                }
            }
        }
    }

    fun startReply(message: TelegramChatMessage) {
        val resolvedMessage = message.withDownloadedPaths(_uiState.value.downloadedPaths)
        _uiState.update {
            it.copy(
                replyingTo = resolvedMessage,
                editingMessage = null,
                actionMenuMessage = null,
            )
        }
        val replyThumb = extractReplyThumbnail(resolvedMessage.media)
        val thumbFileId = replyThumb.fileId
        if (replyThumb.path.isNullOrBlank() && thumbFileId != null && thumbFileId > 0) {
            requestMediaDownload(thumbFileId)
        }
    }

    fun cancelReply() {
        _uiState.update { it.copy(replyingTo = null) }
    }

    fun enterSelectionMode(messageId: Long) {
        _uiState.update {
            it.copy(
                selectedMessageIds = setOf(messageId),
                actionMenuMessage = null,
            )
        }
    }

    fun toggleMessageSelection(messageId: Long) {
        _uiState.update { state ->
            val updated = if (messageId in state.selectedMessageIds) {
                state.selectedMessageIds - messageId
            } else {
                state.selectedMessageIds + messageId
            }
            state.copy(selectedMessageIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedMessageIds = emptySet()) }
    }

    fun startEdit(message: TelegramChatMessage) {
        mentionSearchJob?.cancel()
        inlineQueryJob?.cancel()
        aiGifJob?.cancel()
        _uiState.update {
            it.copy(
                editingMessage = message,
                draft = message.text,
                replyingTo = null,
                pendingPhotoPath = null,
                actionMenuMessage = null,
                selectedMessageIds = emptySet(),
                mentionSuggestions = emptyList(),
                showQuickBotChips = false,
                quickBotSuggestions = emptyList(),
                activeInlineBotUsername = null,
                inlineResults = emptyList(),
                isLoadingInlineResults = false,
                aiGifState = AiGifGenerationState.Idle,
            )
        }
    }

    fun cancelEdit() {
        mentionSearchJob?.cancel()
        inlineQueryJob?.cancel()
        aiGifJob?.cancel()
        _uiState.update {
            it.copy(
                editingMessage = null,
                draft = "",
                mentionSuggestions = emptyList(),
                showQuickBotChips = false,
                quickBotSuggestions = emptyList(),
                activeInlineBotUsername = null,
                inlineResults = emptyList(),
                isLoadingInlineResults = false,
                aiGifState = AiGifGenerationState.Idle,
            )
        }
    }

    fun requestForward(messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        _uiState.update {
            it.copy(
                actionMenuMessage = null,
                showForwardPickerForIds = messageIds,
                forwardTargets = telegramClient.cachedChats.value,
            )
        }
        viewModelScope.launch {
            try {
                val freshChats = telegramClient.getChats(50)
                _uiState.update { state ->
                    if (state.showForwardPickerForIds.isNotEmpty()) {
                        state.copy(forwardTargets = freshChats)
                    } else {
                        state
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep cached targets if refresh fails.
            }
        }
    }

    fun confirmForward(targetChatId: Long) {
        val ids = _uiState.value.showForwardPickerForIds
        if (ids.isEmpty()) return
        _uiState.update {
            it.copy(
                showForwardPickerForIds = emptyList(),
                selectedMessageIds = emptySet(),
            )
        }
        viewModelScope.launch {
            try {
                telegramClient.forwardMessages(
                    fromChatId = chatId,
                    toChatId = targetChatId,
                    messageIds = ids,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = e.message ?: "Failed to forward messages.")
                }
            }
        }
    }

    fun dismissForwardPicker() {
        _uiState.update { it.copy(showForwardPickerForIds = emptyList()) }
    }

    fun requestDelete(messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        _uiState.update { state ->
            val canDeleteForAll = messageIds.all { id ->
                state.messages.firstOrNull { it.id == id }
                    ?.let { it.canBeDeletedForAll || it.isOutgoing } == true
            }
            state.copy(
                pendingDeleteMessageIds = messageIds,
                canDeletePendingForAll = canDeleteForAll,
                actionMenuMessage = null,
            )
        }
    }

    fun confirmDelete(revoke: Boolean) {
        val ids = _uiState.value.pendingDeleteMessageIds
        if (ids.isEmpty()) return
        _uiState.update {
            it.copy(
                pendingDeleteMessageIds = emptyList(),
                canDeletePendingForAll = false,
                selectedMessageIds = emptySet(),
            )
        }
        viewModelScope.launch {
            try {
                telegramClient.deleteMessages(chatId, ids, revoke)
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = e.message ?: "Failed to delete messages.")
                }
            }
        }
    }

    fun dismissDeleteDialog() {
        _uiState.update {
            it.copy(
                pendingDeleteMessageIds = emptyList(),
                canDeletePendingForAll = false,
            )
        }
    }

    fun applyDefaultReaction(message: TelegramChatMessage) {
        val requested = _uiState.value.defaultReactionEmoji.ifBlank { "❤️" }
        reactWithFallback(
            message = message,
            requestedEmoji = requested,
            fetchAvailableFirst = true,
        )
    }

    fun attachPhoto(localPath: String) {
        if (localPath.isNotBlank()) {
            _uiState.update { it.copy(pendingPhotoPath = localPath) }
        }
    }

    fun stageSharedContent(
        text: String? = null,
        mediaFilePath: String? = null,
        shareNonce: Long = 0L,
    ) {
        if (shareNonce > 0L && shareNonce == appliedShareNonce) return
        if (shareNonce > 0L) {
            appliedShareNonce = shareNonce
        }
        val cleanText = text?.takeIf { it.isNotBlank() }
        val cleanMediaPath = mediaFilePath?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanText == null && cleanMediaPath == null) return
        _uiState.update { state ->
            state.copy(
                draft = cleanText ?: state.draft,
                pendingPhotoPath = cleanMediaPath ?: state.pendingPhotoPath,
                editingMessage = null,
                errorMessage = null,
            )
        }
    }

    fun applySharedMedia(
        filePath: String? = null,
        mimeType: String? = null,
        fileName: String? = null,
        caption: String? = null,
        shareNonce: Long = 0L,
    ) {
        if (shareNonce > 0L && shareNonce == appliedShareNonce) return
        val cleanMediaPath = filePath?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCaption = caption?.takeIf { it.isNotBlank() }
        if (cleanMediaPath == null && cleanCaption == null) return

        if (cleanMediaPath != null && !isImageMimeType(mimeType)) {
            if (shareNonce > 0L) {
                appliedShareNonce = shareNonce
            }
            sendDocument(
                filePath = cleanMediaPath,
                caption = cleanCaption.orEmpty(),
            )
        } else {
            stageSharedContent(
                text = cleanCaption,
                mediaFilePath = cleanMediaPath,
                shareNonce = shareNonce,
            )
        }
    }

    fun applySharedMultipleMedia(
        items: List<SharedMediaItem>,
        caption: String? = null,
        shareNonce: Long = 0L,
    ) {
        if (shareNonce > 0L && shareNonce == appliedShareNonce) return
        val validItems = items.filter { it.filePath.isNotBlank() }
        if (validItems.isEmpty()) return
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL) return
        if (shareNonce > 0L) {
            appliedShareNonce = shareNonce
        }

        val cleanCaption = caption?.trim().orEmpty()
        val imagePaths = validItems.filter { isImageMimeType(it.mimeType) }.map { it.filePath }
        val docItems = validItems.filterNot { isImageMimeType(it.mimeType) }

        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            var lastError: String? = null
            var anySucceeded = false
            try {
                if (imagePaths.size >= 2) {
                    val albumResult = telegramClient.sendPhotoAlbum(
                        chatId = chatId,
                        filePaths = imagePaths,
                        caption = cleanCaption,
                        replyToMessageId = null,
                    )
                    if (albumResult.isSuccess) {
                        anySucceeded = true
                    } else {
                        lastError = albumResult.exceptionOrNull()?.message ?: "Failed to send photos."
                    }
                } else if (imagePaths.size == 1) {
                    try {
                        telegramClient.sendPhotoMessage(
                            chatId = chatId,
                            localFilePath = imagePaths[0],
                            caption = cleanCaption,
                            replyToMessageId = null,
                        )
                        anySucceeded = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e.message ?: "Failed to send photo."
                    }
                }

                docItems.forEachIndexed { idx, doc ->
                    val docCaption = if (imagePaths.isEmpty() && idx == 0) cleanCaption else ""
                    try {
                        val sent = telegramClient.sendDocument(
                            chatId = chatId,
                            filePath = doc.filePath,
                            caption = docCaption,
                            replyToMessageId = 0L,
                        )
                        if (sent) {
                            anySucceeded = true
                        } else if (lastError == null) {
                            lastError = "Failed to send document."
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (lastError == null) {
                            lastError = e.message ?: "Failed to send document."
                        }
                    }
                }

                _uiState.update { state ->
                    state.copy(
                        isSending = false,
                        errorMessage = lastError,
                        scrollToBottomNonce = if (anySucceeded) {
                            state.scrollToBottomNonce + 1
                        } else {
                            state.scrollToBottomNonce
                        },
                    )
                }
                if (anySucceeded) {
                    refresh()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send shared files.",
                    )
                }
            }
        }
    }

    fun clearPendingPhoto() {
        _uiState.update { it.copy(pendingPhotoPath = null) }
    }

    fun openLightbox(localPath: String, isAnimation: Boolean = false) {
        if (localPath.isNotBlank()) {
            _uiState.update {
                it.copy(
                    lightboxPhotoPath = localPath,
                    lightboxIsAnimation = isAnimation,
                )
            }
        }
    }

    fun closeLightbox() {
        _uiState.update {
            it.copy(
                lightboxPhotoPath = null,
                lightboxIsAnimation = false,
            )
        }
    }

    fun playOrDownloadVideo(media: TelegramMediaInfo) {
        val localPath = media.localPath?.takeIf { it.isNotBlank() }
            ?: _uiState.value.downloadedPaths[media.fileId]?.takeIf { it.isNotBlank() }
        if (localPath != null) {
            _uiState.update {
                it.copy(
                    pendingVideoFileId = null,
                    lightboxVideoPath = localPath,
                )
            }
            return
        }
        val fileId = media.fileId
        if (fileId <= 0) return
        failedDownloadFileIds.remove(fileId)
        _uiState.update { it.copy(pendingVideoFileId = fileId) }
        requestMediaDownload(fileId)
    }

    fun openVideoLightbox(localPath: String) {
        if (localPath.isNotBlank()) {
            _uiState.update {
                it.copy(
                    pendingVideoFileId = null,
                    lightboxVideoPath = localPath,
                )
            }
        }
    }

    fun closeVideoLightbox() {
        _uiState.update {
            it.copy(
                lightboxVideoPath = null,
                pendingVideoFileId = null,
            )
        }
    }

    fun openMessageActions(message: TelegramChatMessage) {
        _uiState.update { it.copy(actionMenuMessage = message) }
        loadAvailableReactions(message.id)
    }

    fun loadAvailableReactions(messageId: Long) {
        reactionsLoadJob?.cancel()
        reactionsLoadJob = viewModelScope.launch {
            try {
                val reactions = telegramClient.getAvailableReactions(chatId, messageId)
                if (reactions.isNotEmpty()) {
                    _uiState.update { it.copy(availableReactions = reactions) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep existing availableReactions fallback.
            }
        }
    }

    fun closeMessageActions() {
        _uiState.update { it.copy(actionMenuMessage = null) }
    }

    fun toggleReaction(message: TelegramChatMessage, emoji: String) {
        _uiState.update { it.copy(actionMenuMessage = null) }
        reactWithFallback(
            message = message,
            requestedEmoji = emoji,
            fetchAvailableFirst = false,
        )
    }

    fun inspectMessageReactions(messageId: Long, emoji: String? = null) {
        reactionInspectorJob?.cancel()
        _uiState.update {
            it.copy(
                actionMenuMessage = null,
                inspectingReactionMessageId = messageId,
                inspectingReactionFilterEmoji = emoji,
                reactors = emptyList(),
                isLoadingReactors = true,
            )
        }
        reactionInspectorJob = viewModelScope.launch {
            try {
                val fetched = telegramClient.getMessageAddedReactions(
                    chatId = chatId,
                    messageId = messageId,
                    emoji = emoji,
                )
                _uiState.update { state ->
                    if (state.inspectingReactionMessageId == messageId &&
                        state.inspectingReactionFilterEmoji == emoji
                    ) {
                        state.copy(
                            reactors = fetched,
                            isLoadingReactors = false,
                        )
                    } else {
                        state
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state.inspectingReactionMessageId == messageId &&
                        state.inspectingReactionFilterEmoji == emoji
                    ) {
                        state.copy(
                            reactors = emptyList(),
                            isLoadingReactors = false,
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun filterInspectedReactions(emoji: String?) {
        val messageId = _uiState.value.inspectingReactionMessageId ?: return
        inspectMessageReactions(messageId = messageId, emoji = emoji)
    }

    fun dismissReactionInspector() {
        reactionInspectorJob?.cancel()
        _uiState.update {
            it.copy(
                inspectingReactionMessageId = null,
                inspectingReactionFilterEmoji = null,
                reactors = emptyList(),
                isLoadingReactors = false,
            )
        }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun showStatusMessage(message: String) {
        if (message.isNotBlank()) {
            _uiState.update { it.copy(statusMessage = message) }
        }
    }

    fun onMentionClick(
        mention: String,
        onOpenChat: ((TelegramChatSummary) -> Unit)?,
        onFallbackCopy: (String) -> Unit,
    ) {
        val trimmed = mention.trim()
        if (trimmed.isEmpty()) return
        val normalizedMention = if (trimmed.startsWith("@")) trimmed else "@$trimmed"
        if (onOpenChat == null) {
            onFallbackCopy(normalizedMention)
            showStatusMessage("Copied $normalizedMention")
            return
        }
        viewModelScope.launch {
            val resolved = try {
                telegramClient.resolveChatByUsername(normalizedMention)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (resolved != null && resolved.chatId != chatId) {
                onOpenChat(resolved)
            } else {
                onFallbackCopy(normalizedMention)
                showStatusMessage("Copied $normalizedMention")
            }
        }
    }

    private fun reactWithFallback(
        message: TelegramChatMessage,
        requestedEmoji: String,
        fetchAvailableFirst: Boolean,
    ) {
        val requestedNormalized = normalizeTelegramReactionEmoji(requestedEmoji)
        if (requestedNormalized.isEmpty()) return

        viewModelScope.launch {
            val matchingExisting = message.reactions.firstOrNull {
                normalizeTelegramReactionEmoji(it.emoji) == requestedNormalized
            }
            val currentlyChosen = matchingExisting?.isChosen == true

            if (currentlyChosen) {
                val emojiToRemove = matchingExisting?.emoji ?: requestedNormalized
                try {
                    telegramClient.toggleReaction(chatId, message.id, emojiToRemove, currentlyChosen = true)
                    refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.update {
                        it.copy(statusMessage = "Couldn't remove reaction right now.")
                    }
                }
                return@launch
            }

            val available = if (fetchAvailableFirst) {
                try {
                    val fetched = telegramClient.getAvailableReactions(chatId, message.id)
                    if (fetched.isNotEmpty()) {
                        _uiState.update { it.copy(availableReactions = fetched) }
                        fetched
                    } else {
                        _uiState.value.availableReactions
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.value.availableReactions
                }
            } else {
                _uiState.value.availableReactions
            }

            val matchedAvailable = available.firstOrNull {
                normalizeTelegramReactionEmoji(it) == requestedNormalized
            }
            val primaryEmoji: String?
            val primaryIsFallback: Boolean
            when {
                matchedAvailable != null -> {
                    primaryEmoji = matchedAvailable
                    primaryIsFallback = false
                }
                matchingExisting != null -> {
                    primaryEmoji = matchingExisting.emoji
                    primaryIsFallback = false
                }
                else -> {
                    primaryEmoji = available.firstOrNull()
                    primaryIsFallback = true
                }
            }

            if (primaryEmoji == null) {
                _uiState.update {
                    it.copy(statusMessage = "Reactions aren't available for this message.")
                }
                return@launch
            }

            try {
                telegramClient.toggleReaction(chatId, message.id, primaryEmoji, currentlyChosen = false)
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                val primaryNormalized = normalizeTelegramReactionEmoji(primaryEmoji)
                val fallbackEmoji = if (!primaryIsFallback) {
                    available.firstOrNull { normalizeTelegramReactionEmoji(it) != primaryNormalized }
                } else {
                    null
                }
                if (fallbackEmoji != null) {
                    try {
                        telegramClient.toggleReaction(chatId, message.id, fallbackEmoji, currentlyChosen = false)
                        refresh()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        _uiState.update {
                            it.copy(statusMessage = "Couldn't add reaction to this message.")
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(statusMessage = "Couldn't add reaction to this message.")
                    }
                }
            }
        }
    }

    fun sendMessage() {
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) {
            return
        }
        val editing = current.editingMessage
        if (editing != null) {
            val text = current.draft.trim()
            if (text.isEmpty()) return
            _uiState.update { it.copy(isSending = true, errorMessage = null) }
            viewModelScope.launch {
                try {
                    val editedMessage = if (editing.media != null && editing.media.kind != TelegramMediaKind.NONE) {
                        telegramClient.editMessageCaption(chatId, editing.id, text)
                    } else {
                        telegramClient.editTextMessage(chatId, editing.id, text)
                    }
                    val normalizedEdited = editedMessage.copy(
                        isOutgoing = true,
                        isEdited = true,
                    )
                    _uiState.update { state ->
                        val updatedMessages = state.messages.map { existing ->
                            if (existing.id == normalizedEdited.id) normalizedEdited else existing
                        }.resolveMissingReplyPreviews(state.downloadedPaths)
                        state.copy(
                            messages = updatedMessages,
                            editingMessage = null,
                            draft = "",
                            isSending = false,
                            errorMessage = null,
                        )
                    }
                    refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            errorMessage = e.message ?: "Failed to edit message.",
                        )
                    }
                }
            }
            return
        }

        val photoPath = current.pendingPhotoPath?.takeIf { it.isNotBlank() }
        val text = current.draft.trim()
        if (photoPath == null && text.isEmpty()) return
        val replyToId = current.replyingTo?.id

        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val sentMessage = if (photoPath != null) {
                    telegramClient.sendPhotoMessage(
                        chatId = chatId,
                        localFilePath = photoPath,
                        caption = text,
                        replyToMessageId = replyToId,
                    )
                } else {
                    telegramClient.sendTextMessage(
                        chatId = chatId,
                        text = text,
                        replyToMessageId = replyToId,
                    )
                }
                val normalizedSent = sentMessage.copy(
                    isOutgoing = true,
                    canBeEdited = sentMessage.canBeEdited || !sentMessage.isPending,
                )
                mentionSearchJob?.cancel()
                inlineQueryJob?.cancel()
                aiGifJob?.cancel()
                _uiState.update { state ->
                    val updatedMessages = (state.messages.filterNot { it.id == normalizedSent.id } + normalizedSent)
                        .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                        .resolveMissingReplyPreviews(state.downloadedPaths)
                    state.copy(
                        messages = updatedMessages,
                        draft = "",
                        pendingPhotoPath = null,
                        replyingTo = null,
                        mentionSuggestions = emptyList(),
                        showQuickBotChips = false,
                        quickBotSuggestions = emptyList(),
                        activeInlineBotUsername = null,
                        inlineResults = emptyList(),
                        isLoadingInlineResults = false,
                        aiGifState = AiGifGenerationState.Idle,
                        isSending = false,
                        errorMessage = null,
                        scrollToBottomNonce = state.scrollToBottomNonce + 1,
                    )
                }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send message.",
                    )
                }
            }
        }
    }

    fun sendPhotoMessages(filePaths: List<String>) {
        val cleanPaths = filePaths.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanPaths.isEmpty()) return
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) {
            return
        }
        val caption = current.draft.trim()
        val replyToId = current.replyingTo?.id
        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                if (cleanPaths.size == 1) {
                    val sentMessage = telegramClient.sendPhotoMessage(
                        chatId = chatId,
                        localFilePath = cleanPaths[0],
                        caption = caption,
                        replyToMessageId = replyToId,
                    )
                    val normalizedSent = sentMessage.copy(
                        isOutgoing = true,
                        canBeEdited = sentMessage.canBeEdited || !sentMessage.isPending,
                    )
                    mentionSearchJob?.cancel()
                    inlineQueryJob?.cancel()
                    _uiState.update { state ->
                        val updatedMessages = (state.messages.filterNot { it.id == normalizedSent.id } + normalizedSent)
                            .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                            .resolveMissingReplyPreviews(state.downloadedPaths)
                        state.copy(
                            messages = updatedMessages,
                            draft = "",
                            pendingPhotoPath = null,
                            replyingTo = null,
                            mentionSuggestions = emptyList(),
                            showQuickBotChips = false,
                            quickBotSuggestions = emptyList(),
                            activeInlineBotUsername = null,
                            inlineResults = emptyList(),
                            isLoadingInlineResults = false,
                            isSending = false,
                            errorMessage = null,
                            scrollToBottomNonce = state.scrollToBottomNonce + 1,
                        )
                    }
                    refresh()
                } else {
                    val result = telegramClient.sendPhotoAlbum(
                        chatId = chatId,
                        filePaths = cleanPaths,
                        caption = caption,
                        replyToMessageId = replyToId,
                    )
                    if (result.isSuccess) {
                        mentionSearchJob?.cancel()
                        inlineQueryJob?.cancel()
                        _uiState.update { state ->
                            state.copy(
                                draft = "",
                                pendingPhotoPath = null,
                                replyingTo = null,
                                mentionSuggestions = emptyList(),
                                showQuickBotChips = false,
                                quickBotSuggestions = emptyList(),
                                activeInlineBotUsername = null,
                                inlineResults = emptyList(),
                                isLoadingInlineResults = false,
                                isSending = false,
                                errorMessage = null,
                                scrollToBottomNonce = state.scrollToBottomNonce + 1,
                            )
                        }
                        refresh()
                    } else {
                        _uiState.update {
                            it.copy(
                                isSending = false,
                                errorMessage = result.exceptionOrNull()?.message ?: "Failed to send photos.",
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send photos.",
                    )
                }
            }
        }
    }

    fun sendDocument(filePath: String, caption: String = "") {
        val cleanPath = filePath.trim()
        if (cleanPath.isEmpty()) return
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) {
            return
        }
        val cleanCaption = caption.trim()
        val replyToId = current.replyingTo?.id ?: 0L
        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val sent = telegramClient.sendDocument(
                    chatId = chatId,
                    filePath = cleanPath,
                    caption = cleanCaption,
                    replyToMessageId = replyToId,
                )
                if (sent) {
                    _uiState.update {
                        it.copy(
                            replyingTo = null,
                            isSending = false,
                            errorMessage = null,
                            scrollToBottomNonce = it.scrollToBottomNonce + 1,
                        )
                    }
                    refresh()
                } else {
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            errorMessage = "Failed to send document.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send document.",
                    )
                }
            }
        }
    }

    fun onInlineButtonClick(
        messageId: Long,
        rowIndex: Int,
        colIndex: Int,
        button: TelegramInlineKeyboardButton,
    ) {
        when (val type = button.type) {
            is TelegramInlineButtonType.Callback -> {
                val key = "$messageId:$rowIndex:$colIndex"
                if (_uiState.value.loadingInlineButtonKey == key) return
                _uiState.update { it.copy(loadingInlineButtonKey = key) }
                viewModelScope.launch {
                    try {
                        val result = telegramClient.answerCallbackQuery(
                            chatId = chatId,
                            messageId = messageId,
                            dataBase64 = type.dataBase64,
                        )
                        result.onSuccess { answer ->
                            _uiState.update { state ->
                                val nextLoading = if (state.loadingInlineButtonKey == key) {
                                    null
                                } else {
                                    state.loadingInlineButtonKey
                                }
                                when {
                                    answer.showAlert && answer.text.isNotBlank() -> state.copy(
                                        loadingInlineButtonKey = nextLoading,
                                        callbackAlertText = answer.text,
                                    )
                                    answer.text.isNotBlank() -> state.copy(
                                        loadingInlineButtonKey = nextLoading,
                                        statusMessage = answer.text,
                                    )
                                    else -> state.copy(loadingInlineButtonKey = nextLoading)
                                }
                            }
                            if (answer.url.isNotBlank()) {
                                _effects.emit(TelegramChatEffect.OpenUrl(answer.url))
                            }
                        }.onFailure { error ->
                            _uiState.update { state ->
                                val nextLoading = if (state.loadingInlineButtonKey == key) {
                                    null
                                } else {
                                    state.loadingInlineButtonKey
                                }
                                state.copy(
                                    loadingInlineButtonKey = nextLoading,
                                    statusMessage = error.message?.takeIf { it.isNotBlank() } ?: "Action failed.",
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        _uiState.update { state ->
                            if (state.loadingInlineButtonKey == key) {
                                state.copy(loadingInlineButtonKey = null)
                            } else {
                                state
                            }
                        }
                        throw e
                    }
                }
            }
            is TelegramInlineButtonType.Url -> {
                if (type.url.isNotBlank()) {
                    viewModelScope.launch {
                        _effects.emit(TelegramChatEffect.OpenUrl(type.url))
                    }
                }
            }
            is TelegramInlineButtonType.WebApp -> {
                if (type.url.isNotBlank()) {
                    viewModelScope.launch {
                        _effects.emit(TelegramChatEffect.OpenUrl(type.url))
                    }
                }
            }
            is TelegramInlineButtonType.CopyText -> {
                viewModelScope.launch {
                    _effects.emit(TelegramChatEffect.CopyToClipboard(type.text))
                }
                _uiState.update { it.copy(statusMessage = "Copied to clipboard") }
            }
            is TelegramInlineButtonType.SwitchInline -> {
                if (_uiState.value.editingMessage != null) {
                    _uiState.update { it.copy(editingMessage = null) }
                }
                onDraftChange(type.query)
            }
            TelegramInlineButtonType.Unsupported -> {
                _uiState.update { it.copy(statusMessage = "This button is not supported yet.") }
            }
        }
    }

    fun dismissCallbackAlert() {
        _uiState.update { it.copy(callbackAlertText = null) }
    }

    fun toggleReplyKeyboard() {
        _uiState.update { state ->
            if (state.activeReplyKeyboard == null) {
                state.copy(isReplyKeyboardVisible = false)
            } else {
                state.copy(isReplyKeyboardVisible = !state.isReplyKeyboardVisible)
            }
        }
    }

    fun onReplyKeyboardButtonClick(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) return
        val hideAfterSend = current.activeReplyKeyboard?.isOneTime == true
        val replyToId = current.replyingTo?.id
        _uiState.update {
            it.copy(
                isSending = true,
                errorMessage = null,
                isReplyKeyboardVisible = if (hideAfterSend) false else it.isReplyKeyboardVisible,
            )
        }
        viewModelScope.launch {
            try {
                val sentMessage = telegramClient.sendTextMessage(
                    chatId = chatId,
                    text = trimmed,
                    replyToMessageId = replyToId,
                )
                val normalizedSent = sentMessage.copy(
                    isOutgoing = true,
                    canBeEdited = sentMessage.canBeEdited || !sentMessage.isPending,
                )
                _uiState.update { state ->
                    val updatedMessages = (state.messages.filterNot { it.id == normalizedSent.id } + normalizedSent)
                        .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                        .resolveMissingReplyPreviews(state.downloadedPaths)
                    state.copy(
                        messages = updatedMessages,
                        replyingTo = null,
                        isSending = false,
                        errorMessage = null,
                        scrollToBottomNonce = state.scrollToBottomNonce + 1,
                    )
                }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send message.",
                    )
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        if (chatId != 0L) {
            if (allowedMessageNotifier?.activeChatId == chatId) {
                allowedMessageNotifier.activeChatId = null
            }
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                try {
                    telegramClient.closeChat(chatId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Best-effort chat lifecycle close.
                }
            }
        }
        super.onCleared()
    }

    companion object {
        val DEFAULT_TELEGRAM_REACTIONS: List<String> = TelegramClient.DEFAULT_TELEGRAM_REACTIONS
        val QUICK_INLINE_BOTS: List<String> = listOf("gif", "pic", "vid", "aigif")

        fun factory(
            telegramClient: TelegramClient,
            chatId: Long,
            title: String,
            kind: TelegramChatKind,
            peerUserId: Long?,
            settingsRepository: SettingsRepository? = null,
            allowedMessageNotifier: AllowedMessageNotifier? = null,
            initialDraft: String = "",
            initialPhotoPath: String? = null,
            initialShareNonce: Long = 0L,
            aiGifGenerator: AiGifGenerator? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(TelegramChatViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return TelegramChatViewModel(
                    telegramClient = telegramClient,
                    chatId = chatId,
                    title = title,
                    kind = kind,
                    peerUserId = peerUserId,
                    settingsRepository = settingsRepository,
                    allowedMessageNotifier = allowedMessageNotifier,
                    initialDraft = initialDraft,
                    initialPhotoPath = initialPhotoPath,
                    initialShareNonce = initialShareNonce,
                    aiGifGenerator = aiGifGenerator,
                ) as T
            }
        }
    }
}

private fun defaultSubtitleForKind(
    kind: TelegramChatKind,
    memberCount: Int? = null,
    isBot: Boolean = false,
): String = when (kind) {
    TelegramChatKind.PRIVATE -> if (isBot) "bot" else "Direct Message"
    TelegramChatKind.BASIC_GROUP, TelegramChatKind.SUPERGROUP -> formatGroupMemberCount(memberCount)
    TelegramChatKind.CHANNEL -> "Channel"
}

private fun deriveActiveReplyKeyboard(
    messages: List<TelegramChatMessage>,
): Pair<TelegramReplyKeyboard?, Long?> {
    for (i in messages.indices.reversed()) {
        val msg = messages[i]
        if (msg.isOutgoing) continue
        if (msg.removesReplyKeyboard) return null to null
        if (msg.replyKeyboard != null) return msg.replyKeyboard to msg.id
    }
    return null to null
}

private fun List<TelegramChatMessage>.resolveMissingReplyPreviews(
    downloadedPaths: Map<Int, String> = emptyMap(),
): List<TelegramChatMessage> {
    if (none { it.replyToMessageId != null && it.replyPreview == null }) return this
    val byId = associateBy { it.id }
    var changed = false
    val resolved = map { message ->
        val replyId = message.replyToMessageId
        if (replyId != null && message.replyPreview == null) {
            val target = byId[replyId]
            if (target != null) {
                changed = true
                message.copy(
                    replyPreview = target.toReplyPreview(downloadedPaths = downloadedPaths),
                )
            } else {
                message
            }
        } else {
            message
        }
    }
    return if (changed) resolved else this
}

private fun TelegramChatMessage.withMergedLiveReactions(
    liveReactionsByMessageId: Map<Long, Pair<Long, List<TelegramReactionCount>>>,
    seqBeforeLoad: Long,
): TelegramChatMessage {
    val live = liveReactionsByMessageId[id] ?: return this
    val effectiveReactions = when {
        live.first > seqBeforeLoad -> live.second
        reactions.isEmpty() && live.second.isNotEmpty() -> live.second
        else -> reactions
    }
    return if (effectiveReactions != reactions) copy(reactions = effectiveReactions) else this
}

private fun List<TelegramReactionCount>.withDownloadedFile(
    fileId: Int,
    path: String,
): List<TelegramReactionCount> {
    if (isEmpty()) return this
    var listChanged = false
    val updated = map { reaction ->
        var reactionChanged = false
        val updatedReactors = reaction.recentReactors.map { sender ->
            if (sender.avatarFileId == fileId && sender.avatarLocalPath.isNullOrBlank()) {
                reactionChanged = true
                sender.copy(avatarLocalPath = path)
            } else {
                sender
            }
        }
        if (reactionChanged) {
            listChanged = true
            reaction.copy(
                recentReactors = updatedReactors,
                recentReactorAvatarPaths = updatedReactors
                    .mapNotNull { it.avatarLocalPath?.takeIf { p -> p.isNotBlank() } }
                    .take(3),
            )
        } else {
            reaction
        }
    }
    return if (listChanged) updated else this
}

private fun List<TelegramReactionCount>.withDownloadedPaths(
    downloadedPaths: Map<Int, String>,
): List<TelegramReactionCount> {
    if (isEmpty() || downloadedPaths.isEmpty()) return this
    var listChanged = false
    val updated = map { reaction ->
        var reactionChanged = false
        val updatedReactors = reaction.recentReactors.map { sender ->
            val resolved = sender.avatarLocalPath?.takeIf { it.isNotBlank() }
                ?: sender.avatarFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
            if (resolved != sender.avatarLocalPath) {
                reactionChanged = true
                sender.copy(avatarLocalPath = resolved)
            } else {
                sender
            }
        }
        if (reactionChanged) {
            listChanged = true
            reaction.copy(
                recentReactors = updatedReactors,
                recentReactorAvatarPaths = updatedReactors
                    .mapNotNull { it.avatarLocalPath?.takeIf { p -> p.isNotBlank() } }
                    .take(3),
            )
        } else {
            reaction
        }
    }
    return if (listChanged) updated else this
}

private fun TelegramChatMessage.withDownloadedFile(fileId: Int, path: String): TelegramChatMessage {
    val updatedAvatar = if (senderAvatarFileId == fileId && senderAvatarLocalPath.isNullOrBlank()) {
        path
    } else {
        senderAvatarLocalPath
    }
    val updatedMedia = media?.let { info ->
        val newLocal = if (info.fileId == fileId && info.localPath.isNullOrBlank()) path else info.localPath
        val newThumb = if (info.thumbnailFileId == fileId && info.thumbnailLocalPath.isNullOrBlank()) {
            path
        } else {
            info.thumbnailLocalPath
        }
        if (newLocal != info.localPath || newThumb != info.thumbnailLocalPath) {
            info.copy(localPath = newLocal, thumbnailLocalPath = newThumb, isDownloading = false)
        } else {
            info
        }
    }
    val updatedPreview = linkPreview?.let { preview ->
        if (preview.thumbnailFileId == fileId && preview.thumbnailLocalPath.isNullOrBlank()) {
            preview.copy(thumbnailLocalPath = path)
        } else {
            preview
        }
    }
    val updatedReplyPreview = replyPreview?.let { rp ->
        if (rp.thumbnailFileId == fileId && rp.thumbnailPath.isNullOrBlank()) {
            rp.copy(thumbnailPath = path)
        } else {
            rp
        }
    }
    val updatedReactions = reactions.withDownloadedFile(fileId, path)
    return if (updatedAvatar != senderAvatarLocalPath ||
        updatedMedia != media ||
        updatedPreview != linkPreview ||
        updatedReplyPreview != replyPreview ||
        updatedReactions != reactions
    ) {
        copy(
            senderAvatarLocalPath = updatedAvatar,
            media = updatedMedia,
            linkPreview = updatedPreview,
            replyPreview = updatedReplyPreview,
            reactions = updatedReactions,
        )
    } else {
        this
    }
}

private fun TelegramChatMessage.withDownloadedPaths(downloadedPaths: Map<Int, String>): TelegramChatMessage {
    if (downloadedPaths.isEmpty()) return this
    val updatedAvatar = senderAvatarLocalPath?.takeIf { it.isNotBlank() }
        ?: senderAvatarFileId?.let { downloadedPaths[it] }
        ?: senderAvatarLocalPath
    val updatedMedia = media?.let { info ->
        val newLocal = info.localPath?.takeIf { it.isNotBlank() } ?: downloadedPaths[info.fileId]
        val newThumb = info.thumbnailLocalPath?.takeIf { it.isNotBlank() }
            ?: info.thumbnailFileId?.let { downloadedPaths[it] }
        if (newLocal != info.localPath || newThumb != info.thumbnailLocalPath) {
            info.copy(localPath = newLocal, thumbnailLocalPath = newThumb, isDownloading = false)
        } else {
            info
        }
    }
    val updatedPreview = linkPreview?.let { preview ->
        val newThumb = preview.thumbnailLocalPath?.takeIf { it.isNotBlank() }
            ?: preview.thumbnailFileId?.let { downloadedPaths[it] }
        if (newThumb != preview.thumbnailLocalPath) preview.copy(thumbnailLocalPath = newThumb) else preview
    }
    val updatedReplyPreview = replyPreview?.let { rp ->
        val newThumb = rp.thumbnailPath?.takeIf { it.isNotBlank() }
            ?: rp.thumbnailFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
        if (newThumb != rp.thumbnailPath) rp.copy(thumbnailPath = newThumb) else rp
    }
    val updatedReactions = reactions.withDownloadedPaths(downloadedPaths)
    return if (updatedAvatar != senderAvatarLocalPath ||
        updatedMedia != media ||
        updatedPreview != linkPreview ||
        updatedReplyPreview != replyPreview ||
        updatedReactions != reactions
    ) {
        copy(
            senderAvatarLocalPath = updatedAvatar,
            media = updatedMedia,
            linkPreview = updatedPreview,
            replyPreview = updatedReplyPreview,
            reactions = updatedReactions,
        )
    } else {
        this
    }
}

private fun TelegramInlineResult.withDownloadedFile(fileId: Int, path: String): TelegramInlineResult {
    val newThumb = if (thumbnailFileId == fileId && thumbnailLocalPath.isNullOrBlank()) path else thumbnailLocalPath
    val newMedia = if (mediaFileId == fileId && mediaLocalPath.isNullOrBlank()) path else mediaLocalPath
    return if (newThumb != thumbnailLocalPath || newMedia != mediaLocalPath) {
        copy(thumbnailLocalPath = newThumb, mediaLocalPath = newMedia)
    } else {
        this
    }
}

private fun TelegramInlineResult.withDownloadedPaths(downloadedPaths: Map<Int, String>): TelegramInlineResult {
    if (downloadedPaths.isEmpty()) return this
    val newThumb = thumbnailLocalPath?.takeIf { it.isNotBlank() }
        ?: thumbnailFileId?.let { downloadedPaths[it] }
        ?: thumbnailLocalPath
    val newMedia = mediaLocalPath?.takeIf { it.isNotBlank() }
        ?: mediaFileId?.let { downloadedPaths[it] }
        ?: mediaLocalPath
    return if (newThumb != thumbnailLocalPath || newMedia != mediaLocalPath) {
        copy(thumbnailLocalPath = newThumb, mediaLocalPath = newMedia)
    } else {
        this
    }
}
