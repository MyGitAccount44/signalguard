package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramActiveChatAction
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReactionUpdate
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

class NoOpTelegramClient : TelegramClient {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Uninitialized)
    override val authState: StateFlow<AuthState> = _authState

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.WAITING_FOR_NETWORK)
    override val connectionState: StateFlow<ConnectionState> = _connectionState

    override val incomingEvents: Flow<IncomingEvent> = emptyFlow()
    override val chatUpdates: Flow<Long> = emptyFlow()
    override val chatReadOutboxUpdates: Flow<Pair<Long, Long>> = emptyFlow()
    override val reactionUpdates: Flow<TelegramReactionUpdate> = emptyFlow()
    override val onlineUserIds: StateFlow<Set<Long>> = MutableStateFlow(emptySet())
    override val userPresences: StateFlow<Map<Long, TelegramUserPresence>> = MutableStateFlow(emptyMap())
    override val activeChatActions: StateFlow<Map<Long, TelegramActiveChatAction>> = MutableStateFlow(emptyMap())
    override val cachedChats: StateFlow<List<TelegramChatSummary>> = MutableStateFlow(emptyList())

    override suspend fun initialize() {}
    override suspend fun submitPhoneNumber(phoneNumber: String) {}
    override suspend fun submitAuthCode(code: String) {}
    override suspend fun submitPassword(password: String) {}
    override suspend fun logOut() {
        _authState.value = AuthState.Uninitialized
    }
    override suspend fun close() {
        _authState.value = AuthState.Closed
    }

    override suspend fun getCurrentUser(): UserProfile = UserProfile(id = 0L, firstName = "")
    override suspend fun getContacts(): List<UserProfile> = emptyList()
    override suspend fun getUser(userId: Long): UserProfile? = null
    override suspend fun hasPriorOutgoingMessage(chatId: Long): Boolean = false
    override suspend fun getGroupsInCommonCount(userId: Long): Int = 0
    override suspend fun getInvitePrivacyContactsOnly(): Boolean = false

    override suspend fun getChats(limit: Int): List<TelegramChatSummary> = emptyList()
    override suspend fun getChatSummary(chatId: Long): TelegramChatSummary? = null
    override suspend fun getChatLastReadOutboxMessageId(chatId: Long): Long = 0L
    override suspend fun getChatMessages(
        chatId: Long,
        limit: Int,
        fromMessageId: Long,
    ): List<TelegramChatMessage> = emptyList()
    override suspend fun sendTextMessage(
        chatId: Long,
        text: String,
        replyToMessageId: Long?,
    ): TelegramChatMessage =
        TelegramChatMessage(
            id = 0L,
            chatId = chatId,
            senderName = "",
            senderUserId = null,
            text = text,
            timestampEpochMs = 0L,
            isOutgoing = true,
            canBeEdited = true,
            canBeDeletedForAll = true,
            replyToMessageId = replyToMessageId,
        )

    override suspend fun sendPhotoMessage(
        chatId: Long,
        localFilePath: String,
        caption: String,
        replyToMessageId: Long?,
    ): TelegramChatMessage =
        TelegramChatMessage(
            id = 0L,
            chatId = chatId,
            senderName = "",
            senderUserId = null,
            text = caption.ifBlank { "[Media]" },
            timestampEpochMs = 0L,
            isOutgoing = true,
            isMediaPlaceholder = true,
            canBeEdited = true,
            canBeDeletedForAll = true,
            replyToMessageId = replyToMessageId,
        )

    override suspend fun sendPhotoAlbum(
        chatId: Long,
        filePaths: List<String>,
        caption: String,
        replyToMessageId: Long?,
    ): Result<Unit> = if (filePaths.isEmpty()) {
        Result.failure(IllegalArgumentException("No photos provided"))
    } else {
        Result.success(Unit)
    }

    override suspend fun sendDocument(
        chatId: Long,
        filePath: String,
        caption: String,
        replyToMessageId: Long,
    ): Boolean = false

    override suspend fun sendVoiceNoteMessage(
        chatId: Long,
        filePath: String,
        durationSec: Int,
        waveform: ByteArray,
        replyToMessageId: Long?,
    ): Result<Unit> = if (filePath.isBlank()) {
        Result.failure(IllegalArgumentException("Voice note file path is empty"))
    } else {
        Result.success(Unit)
    }

    override suspend fun downloadFile(fileId: Int): String? = null

    override suspend fun toggleReaction(
        chatId: Long,
        messageId: Long,
        emoji: String,
        currentlyChosen: Boolean,
    ) {}

    override suspend fun getAvailableReactions(chatId: Long, messageId: Long): List<String> =
        TelegramClient.DEFAULT_TELEGRAM_REACTIONS

    override suspend fun getMessageAddedReactions(
        chatId: Long,
        messageId: Long,
        emoji: String?,
        limit: Int,
    ): List<TelegramMessageReactor> = emptyList()

    override suspend fun openChat(chatId: Long) {}

    override suspend fun closeChat(chatId: Long) {}

    override suspend fun sendTypingAction(chatId: Long) {}

    override suspend fun viewMessages(chatId: Long, messageIds: List<Long>) {}

    override suspend fun markChatRead(chatId: Long, messageIds: List<Long>) {}

    override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>, revoke: Boolean) {}

    override suspend fun editTextMessage(
        chatId: Long,
        messageId: Long,
        newText: String,
    ): TelegramChatMessage =
        TelegramChatMessage(
            id = messageId,
            chatId = chatId,
            senderName = "",
            senderUserId = null,
            text = newText,
            timestampEpochMs = 0L,
            isOutgoing = true,
            canBeEdited = true,
            canBeDeletedForAll = true,
        )

    override suspend fun forwardMessages(fromChatId: Long, toChatId: Long, messageIds: List<Long>) {}

    override suspend fun setChatMuted(chatId: Long, muted: Boolean) {}

    override suspend fun setChatArchived(chatId: Long, archived: Boolean) {}

    override suspend fun createPrivateChat(userId: Long): TelegramChatSummary =
        TelegramChatSummary(
            chatId = userId,
            title = "",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = userId,
        )

    override suspend fun createBasicGroupChat(userIds: List<Long>, title: String): TelegramChatSummary =
        TelegramChatSummary(
            chatId = 0L,
            title = title,
            kind = TelegramChatKind.BASIC_GROUP,
        )

    override suspend fun searchChatMembersForMention(
        chatId: Long,
        query: String,
    ): List<TelegramMentionSuggestion> = emptyList()

    override suspend fun queryInlineBot(
        chatId: Long,
        botUsername: String,
        query: String,
    ): List<TelegramInlineResult> = emptyList()

    override suspend fun sendInlineQueryResult(
        chatId: Long,
        queryId: Long,
        resultId: String,
        replyToMessageId: Long,
    ): Boolean = false

    override suspend fun answerCallbackQuery(
        chatId: Long,
        messageId: Long,
        dataBase64: String,
    ): Result<TelegramCallbackAnswer> = Result.success(TelegramCallbackAnswer())

    override suspend fun getRecentStickers(): List<TelegramStickerItem> = emptyList()

    override suspend fun getInstalledStickerSets(): List<TelegramStickerPackSummary> = emptyList()

    override suspend fun getStickerSet(setId: Long): TelegramStickerPackSummary? = null

    override suspend fun sendStickerMessage(
        chatId: Long,
        stickerFileId: Int,
        width: Int,
        height: Int,
        emoji: String,
        replyToMessageId: Long?,
    ): Result<Unit> = if (stickerFileId <= 0) {
        Result.failure(IllegalArgumentException("Invalid sticker file ID"))
    } else {
        Result.success(Unit)
    }

    override suspend fun getPinnedMessage(chatId: Long): TelegramPinnedMessage? = null

    override suspend fun pinChatMessage(
        chatId: Long,
        messageId: Long,
        disableNotification: Boolean,
        onlyForSelf: Boolean,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun unpinChatMessage(chatId: Long, messageId: Long): Result<Unit> =
        Result.success(Unit)

    override suspend fun sendScheduledTextMessage(
        chatId: Long,
        text: String,
        sendDateEpochSec: Int,
        replyToMessageId: Long?,
    ): Result<Unit> = if (text.isBlank()) {
        Result.failure(IllegalArgumentException("Message text is blank"))
    } else {
        Result.success(Unit)
    }

    override suspend fun getScheduledMessages(chatId: Long): List<TelegramScheduledMessage> = emptyList()

    override suspend fun cancelScheduledMessage(chatId: Long, messageId: Long): Result<Unit> =
        Result.success(Unit)

    override suspend fun sendScheduledMessageNow(chatId: Long, messageId: Long): Result<Unit> =
        Result.success(Unit)

    override suspend fun blockSender(userId: Long) {}
    override suspend fun unblockSender(userId: Long) {}
    override suspend fun deleteChatLocal(chatId: Long) {}
    override suspend fun muteAndArchiveChat(chatId: Long) {}
    override suspend fun unmuteAndUnarchiveChat(chatId: Long) {}
    override suspend fun leaveChat(chatId: Long) {}
    override suspend fun setInvitePrivacyContactsOnly() {}
}
