package com.tgspamshield.fakes

import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.data.telegram.normalizeTelegramReactionEmoji
import com.tgspamshield.domain.messaging.TelegramActiveChatAction
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatActionType
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReactionUpdate
import com.tgspamshield.domain.messaging.TelegramReplyPreview
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.messaging.VoiceWaveformCodec
import com.tgspamshield.domain.messaging.formatReplyMediaSnippet
import com.tgspamshield.domain.messaging.toReplyPreview
import com.tgspamshield.domain.model.IncomingEvent
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CallRecord(
    val method: String,
    val targetId: Long? = null,
)

class FakeTelegramClient(
    var currentUser: UserProfile = UserProfile(
        id = 1001L,
        firstName = "Test",
        lastName = "User",
        username = "test_user",
    ),
    val users: MutableMap<Long, UserProfile> = mutableMapOf(),
    val priorOutgoingChatIds: MutableSet<Long> = mutableSetOf(),
    val mutualGroupsByUser: MutableMap<Long, Int> = mutableMapOf(),
    var invitePrivacyContactsOnly: Boolean = false,
) : TelegramClient {

    val authStateFlow = MutableStateFlow<AuthState>(AuthState.Uninitialized)
    val connectionStateFlow = MutableStateFlow(ConnectionState.CONNECTED)
    val incomingEventsFlow = MutableSharedFlow<IncomingEvent>(extraBufferCapacity = 64)
    val chatUpdatesFlow = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    val chatReadOutboxUpdatesFlow = MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 64)
    val reactionUpdatesFlow = MutableSharedFlow<TelegramReactionUpdate>(extraBufferCapacity = 64)
    val onlineUserIdsFlow = MutableStateFlow<Set<Long>>(emptySet())
    val userPresencesFlow = MutableStateFlow<Map<Long, TelegramUserPresence>>(emptyMap())
    val activeChatActionsFlow = MutableStateFlow<Map<Long, TelegramActiveChatAction>>(emptyMap())
    val cachedChatsFlow = MutableStateFlow<List<TelegramChatSummary>>(emptyList())

    override val authState: StateFlow<AuthState> get() = authStateFlow
    override val connectionState: StateFlow<ConnectionState> get() = connectionStateFlow
    override val incomingEvents: Flow<IncomingEvent> get() = incomingEventsFlow
    override val chatUpdates: Flow<Long> get() = chatUpdatesFlow
    override val chatReadOutboxUpdates: Flow<Pair<Long, Long>> get() = chatReadOutboxUpdatesFlow
    override val reactionUpdates: Flow<TelegramReactionUpdate> get() = reactionUpdatesFlow
    override val onlineUserIds: StateFlow<Set<Long>> get() = onlineUserIdsFlow
    override val userPresences: StateFlow<Map<Long, TelegramUserPresence>> get() = userPresencesFlow
    override val activeChatActions: StateFlow<Map<Long, TelegramActiveChatAction>> get() = activeChatActionsFlow
    override val cachedChats: StateFlow<List<TelegramChatSummary>> get() = cachedChatsFlow

    val callRecords: MutableList<CallRecord> = mutableListOf()
    val operations: MutableList<String> = mutableListOf()

    data class SentPhotoRecord(
        val chatId: Long,
        val localFilePath: String,
        val caption: String,
        val replyToMessageId: Long?,
    )

    data class SentPhotoAlbumRecord(
        val chatId: Long,
        val filePaths: List<String>,
        val caption: String,
        val replyToMessageId: Long?,
    )

    data class SentDocumentRecord(
        val chatId: Long,
        val filePath: String,
        val caption: String,
        val replyToMessageId: Long,
    )

    data class SentVoiceNoteRecord(
        val chatId: Long,
        val filePath: String,
        val durationSec: Int,
        val waveform: ByteArray,
        val replyToMessageId: Long?,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SentVoiceNoteRecord) return false
            return chatId == other.chatId &&
                filePath == other.filePath &&
                durationSec == other.durationSec &&
                waveform.contentEquals(other.waveform) &&
                replyToMessageId == other.replyToMessageId
        }

        override fun hashCode(): Int {
            var result = chatId.hashCode()
            result = 31 * result + filePath.hashCode()
            result = 31 * result + durationSec
            result = 31 * result + waveform.contentHashCode()
            result = 31 * result + (replyToMessageId?.hashCode() ?: 0)
            return result
        }
    }

    data class ToggledReactionRecord(
        val chatId: Long,
        val messageId: Long,
        val emoji: String,
        val currentlyChosen: Boolean,
    )

    data class DeletedMessagesRecord(
        val chatId: Long,
        val messageIds: List<Long>,
        val revoke: Boolean,
    )

    data class EditedMessageRecord(
        val chatId: Long,
        val messageId: Long,
        val newText: String,
    )

    data class ForwardedMessagesRecord(
        val fromChatId: Long,
        val toChatId: Long,
        val messageIds: List<Long>,
    )

    val chats: MutableList<TelegramChatSummary> = mutableListOf()
    val lastReadOutboxMessageIds: MutableMap<Long, Long> = mutableMapOf()
    val messagesByChat: MutableMap<Long, MutableList<TelegramChatMessage>> = mutableMapOf()
    val sentMessages: MutableList<Pair<Long, String>> = mutableListOf()
    val sentReplies: MutableList<Triple<Long, String, Long?>> = mutableListOf()
    val sentPhotos: MutableList<SentPhotoRecord> = mutableListOf()
    val sentPhotoAlbums: MutableList<SentPhotoAlbumRecord> = mutableListOf()
    var failNextSendPhotoAlbum: Throwable? = null
    val sentDocuments: MutableList<SentDocumentRecord> = mutableListOf()
    var sendDocumentSuccess: Boolean = true
    val sentVoiceNotes: MutableList<SentVoiceNoteRecord> = mutableListOf()
    var failNextSendVoiceNote: Throwable? = null
    val downloadedFileIds: MutableList<Int> = mutableListOf()
    val downloadableFiles: MutableMap<Int, String> = mutableMapOf()
    val toggledReactions: MutableList<ToggledReactionRecord> = mutableListOf()
    val openedChatIds: MutableList<Long> = mutableListOf()
    val closedChatIds: MutableList<Long> = mutableListOf()
    val sentTypingActions: MutableList<Long> = mutableListOf()
    val viewedMessages: MutableList<Pair<Long, List<Long>>> = mutableListOf()
    val markedReadCalls: MutableList<Pair<Long, List<Long>>> = mutableListOf()
    val deletedMessages: MutableList<DeletedMessagesRecord> = mutableListOf()
    val editedMessages: MutableList<EditedMessageRecord> = mutableListOf()
    val forwardedMessages: MutableList<ForwardedMessagesRecord> = mutableListOf()
    val chatMutedCalls: MutableList<Pair<Long, Boolean>> = mutableListOf()
    val chatArchivedCalls: MutableList<Pair<Long, Boolean>> = mutableListOf()
    val createdPrivateChatUserIds: MutableList<Long> = mutableListOf()
    val createdBasicGroupChats: MutableList<Pair<List<Long>, String>> = mutableListOf()
    val resolvableChatsByUsername: MutableMap<String, TelegramChatSummary> = mutableMapOf()
    val resolvedUsernameCalls: MutableList<String> = mutableListOf()

    data class SentInlineResultRecord(
        val chatId: Long,
        val queryId: Long,
        val resultId: String,
        val replyToMessageId: Long,
    )

    data class CallbackQueryRecord(
        val chatId: Long,
        val messageId: Long,
        val dataBase64: String,
    )

    val mentionSuggestionsByChat: MutableMap<Long, List<TelegramMentionSuggestion>> = mutableMapOf()
    val defaultMentionSuggestions: MutableList<TelegramMentionSuggestion> = mutableListOf()
    val mentionSearchQueries: MutableList<Pair<Long, String>> = mutableListOf()
    val inlineResultsByBot: MutableMap<String, List<TelegramInlineResult>> = mutableMapOf()
    var inlineQueryHandler: ((chatId: Long, botUsername: String, query: String) -> List<TelegramInlineResult>)? = null
    val inlineBotQueries: MutableList<Triple<Long, String, String>> = mutableListOf()
    val sentInlineResults: MutableList<SentInlineResultRecord> = mutableListOf()
    var sendInlineQueryResultSuccess: Boolean = true
    val callbackQueries: MutableList<CallbackQueryRecord> = mutableListOf()
    var callbackQueryAnswer: TelegramCallbackAnswer = TelegramCallbackAnswer()
    var callbackQueryHandler: (suspend (chatId: Long, messageId: Long, dataBase64: String) -> Result<TelegramCallbackAnswer>)? = null
    var callbackQueryGate: CompletableDeferred<Unit>? = null
    var failNextCallbackQuery: Throwable? = null

    data class SentStickerRecord(
        val chatId: Long,
        val stickerFileId: Int,
        val width: Int,
        val height: Int,
        val emoji: String,
        val replyToMessageId: Long?,
    )

    val recentStickers: MutableList<TelegramStickerItem> = mutableListOf()
    val installedStickerPacks: MutableList<TelegramStickerPackSummary> = mutableListOf()
    val stickerSetsById: MutableMap<Long, TelegramStickerPackSummary> = mutableMapOf()
    val getStickerSetCalls: MutableList<Long> = mutableListOf()
    var getRecentStickersCalls: Int = 0
    var getInstalledStickerSetsCalls: Int = 0
    val sentStickers: MutableList<SentStickerRecord> = mutableListOf()
    var failNextSendSticker: Throwable? = null

    val blockedUserIds: MutableList<Long> = mutableListOf()
    val unblockedUserIds: MutableList<Long> = mutableListOf()
    val deletedChatIds: MutableList<Long> = mutableListOf()
    val mutedAndArchivedChatIds: MutableList<Long> = mutableListOf()
    val unmutedAndUnarchivedChatIds: MutableList<Long> = mutableListOf()
    val leftChatIds: MutableList<Long> = mutableListOf()
    val getUserCalls: MutableList<Long> = mutableListOf()
    val hasPriorOutgoingCalls: MutableList<Long> = mutableListOf()
    val mutualGroupsCalls: MutableList<Long> = mutableListOf()
    val submittedPhoneNumbers: MutableList<String> = mutableListOf()
    val submittedAuthCodes: MutableList<String> = mutableListOf()
    val submittedPasswords: MutableList<String> = mutableListOf()

    val availableReactionsByMessage: MutableMap<Pair<Long, Long>, List<String>> = mutableMapOf()
    var defaultAvailableReactions: List<String> = TelegramClient.DEFAULT_TELEGRAM_REACTIONS
    val addedReactionsByMessage: MutableMap<Pair<Long, Long>, List<TelegramMessageReactor>> = mutableMapOf()
    val getMessageAddedReactionsCalls: MutableList<Triple<Long, Long, String?>> = mutableListOf()

    data class ScheduledTextMessageRecord(
        val chatId: Long,
        val text: String,
        val sendDateEpochSec: Int,
        val replyToMessageId: Long?,
    )

    val pinnedMessageByChat: MutableMap<Long, TelegramPinnedMessage?> = mutableMapOf()
    val pinChatMessageCalls: MutableList<Triple<Long, Long, Boolean>> = mutableListOf()
    val pinChatMessageOnlyForSelfCalls: MutableList<Boolean> = mutableListOf()
    val unpinChatMessageCalls: MutableList<Pair<Long, Long>> = mutableListOf()
    val scheduledTextMessages: MutableList<ScheduledTextMessageRecord> = mutableListOf()
    val scheduledMessagesByChat: MutableMap<Long, MutableList<TelegramScheduledMessage>> = mutableMapOf()
    val cancelledScheduledMessages: MutableList<Pair<Long, Long>> = mutableListOf()
    val sentScheduledMessagesNow: MutableList<Pair<Long, Long>> = mutableListOf()
    var failNextPinChatMessage: Throwable? = null
    var failNextUnpinChatMessage: Throwable? = null
    var failNextSendScheduledTextMessage: Throwable? = null
    var failNextCancelScheduledMessage: Throwable? = null
    var failNextSendScheduledMessageNow: Throwable? = null
    private var nextScheduledMessageId: Long = 10_000L

    var failNextSubmitPhoneNumber: Throwable? = null
    var failNextSubmitAuthCode: Throwable? = null
    var failNextSubmitPassword: Throwable? = null
    var failNextGetAvailableReactions: Throwable? = null
    var failNextGetMessageAddedReactions: Throwable? = null
    var failNextToggleReaction: Throwable? = null
    var failNextBlockSender: Throwable? = null
    var failNextUnblockSender: Throwable? = null
    var failNextDeleteChat: Throwable? = null
    var failNextMuteAndArchiveChat: Throwable? = null
    var failNextUnmuteAndUnarchiveChat: Throwable? = null
    var failNextLeaveChat: Throwable? = null

    var onMutation: (suspend (String) -> Unit)? = null
    var getChatsGate: CompletableDeferred<Unit>? = null
    var getOlderMessagesGate: CompletableDeferred<Unit>? = null
    var downloadFileGate: CompletableDeferred<Unit>? = null

    private fun record(method: String, targetId: Long? = null) {
        callRecords.add(CallRecord(method = method, targetId = targetId))
        val op = if (targetId != null) "$method($targetId)" else method
        operations.add(op)
    }

    override suspend fun initialize() {
        record("initialize")
    }

    override suspend fun submitPhoneNumber(phoneNumber: String) {
        failNextSubmitPhoneNumber?.let { error ->
            failNextSubmitPhoneNumber = null
            throw error
        }
        record("submitPhoneNumber")
        submittedPhoneNumbers.add(phoneNumber)
    }

    override suspend fun submitAuthCode(code: String) {
        failNextSubmitAuthCode?.let { error ->
            failNextSubmitAuthCode = null
            throw error
        }
        record("submitAuthCode")
        submittedAuthCodes.add(code)
    }

    override suspend fun submitPassword(password: String) {
        failNextSubmitPassword?.let { error ->
            failNextSubmitPassword = null
            throw error
        }
        record("submitPassword")
        submittedPasswords.add(password)
    }

    override suspend fun logOut() {
        record("logOut")
    }

    override suspend fun close() {
        record("close")
    }

    override suspend fun getCurrentUser(): UserProfile {
        record("getCurrentUser")
        return currentUser
    }

    override suspend fun getContacts(): List<UserProfile> {
        record("getContacts")
        return users.values.filter { it.isContact || it.isMutualContact }
    }

    override suspend fun getUser(userId: Long): UserProfile? {
        record("getUser", userId)
        getUserCalls.add(userId)
        return users[userId]
    }

    override suspend fun hasPriorOutgoingMessage(chatId: Long): Boolean {
        record("hasPriorOutgoingMessage", chatId)
        hasPriorOutgoingCalls.add(chatId)
        return chatId in priorOutgoingChatIds
    }

    override suspend fun getGroupsInCommonCount(userId: Long): Int {
        record("getGroupsInCommonCount", userId)
        mutualGroupsCalls.add(userId)
        return mutualGroupsByUser[userId] ?: 0
    }

    override suspend fun getInvitePrivacyContactsOnly(): Boolean {
        record("getInvitePrivacyContactsOnly")
        return invitePrivacyContactsOnly
    }

    override suspend fun getChats(limit: Int): List<TelegramChatSummary> {
        getChatsGate?.await()
        record("getChats")
        val sorted = chats.sortedWith(
            compareByDescending<TelegramChatSummary> { it.lastMessageEpochMs }
                .thenBy { it.chatId },
        )
        cachedChatsFlow.value = sorted
        return sorted.take(limit)
    }

    private fun syncCachedChats() {
        cachedChatsFlow.value = chats.sortedWith(
            compareByDescending<TelegramChatSummary> { it.lastMessageEpochMs }
                .thenBy { it.chatId },
        )
    }

    private fun formatCurrentUserName(): String =
        listOf(currentUser.firstName, currentUser.lastName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { currentUser.username?.let { "@$it" } ?: "User ${currentUser.id}" }

    fun emitChatReadOutboxUpdate(chatId: Long, lastReadOutboxMessageId: Long) {
        lastReadOutboxMessageIds[chatId] = lastReadOutboxMessageId
        val idx = chats.indexOfFirst { it.chatId == chatId }
        if (idx >= 0) {
            chats[idx] = chats[idx].copy(lastReadOutboxMessageId = lastReadOutboxMessageId)
            syncCachedChats()
        }
        chatReadOutboxUpdatesFlow.tryEmit(chatId to lastReadOutboxMessageId)
    }

    fun emitReactionUpdate(
        chatId: Long,
        messageId: Long,
        reactions: List<TelegramReactionCount>,
    ) {
        val chatMessages = messagesByChat[chatId]
        if (chatMessages != null) {
            val msgIndex = chatMessages.indexOfFirst { it.id == messageId }
            if (msgIndex >= 0) {
                chatMessages[msgIndex] = chatMessages[msgIndex].copy(reactions = reactions)
            }
        }
        reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(
                chatId = chatId,
                messageId = messageId,
                reactions = reactions,
            ),
        )
    }

    fun setUserOnline(userId: Long, online: Boolean) {
        onlineUserIdsFlow.value = if (online) {
            onlineUserIdsFlow.value + userId
        } else {
            onlineUserIdsFlow.value - userId
        }
        if (online) {
            userPresencesFlow.value = userPresencesFlow.value + (userId to TelegramUserPresence.Online)
        } else if (userPresencesFlow.value[userId] is TelegramUserPresence.Online) {
            userPresencesFlow.value = userPresencesFlow.value - userId
        }
        var changed = false
        for (i in chats.indices) {
            val chat = chats[i]
            val targetOnline = online && !chat.isBot
            if (chat.kind == TelegramChatKind.PRIVATE && chat.peerUserId == userId && chat.isOnline != targetOnline) {
                chats[i] = chat.copy(isOnline = targetOnline)
                changed = true
            }
        }
        if (changed) {
            syncCachedChats()
        }
    }

    fun setUserPresence(userId: Long, presence: TelegramUserPresence) {
        userPresencesFlow.value = userPresencesFlow.value + (userId to presence)
        val online = presence is TelegramUserPresence.Online
        onlineUserIdsFlow.value = if (online) {
            onlineUserIdsFlow.value + userId
        } else {
            onlineUserIdsFlow.value - userId
        }
        var changed = false
        for (i in chats.indices) {
            val chat = chats[i]
            val targetOnline = online && !chat.isBot
            if (chat.kind == TelegramChatKind.PRIVATE && chat.peerUserId == userId && chat.isOnline != targetOnline) {
                chats[i] = chat.copy(isOnline = targetOnline)
                changed = true
            }
        }
        if (changed) {
            syncCachedChats()
        }
    }

    fun setActiveChatAction(
        chatId: Long,
        senderUserId: Long,
        senderName: String,
        action: TelegramChatActionType = TelegramChatActionType.TYPING,
    ) {
        activeChatActionsFlow.value = activeChatActionsFlow.value + (
            chatId to TelegramActiveChatAction(
                chatId = chatId,
                senderUserId = senderUserId,
                senderName = senderName,
                action = action,
            )
            )
    }

    fun clearActiveChatAction(chatId: Long) {
        activeChatActionsFlow.value = activeChatActionsFlow.value - chatId
    }

    override suspend fun getChatSummary(chatId: Long): TelegramChatSummary? {
        record("getChatSummary", chatId)
        return chats.firstOrNull { it.chatId == chatId }
            ?: cachedChatsFlow.value.firstOrNull { it.chatId == chatId }
    }

    override suspend fun getChatLastReadOutboxMessageId(chatId: Long): Long {
        record("getChatLastReadOutboxMessageId", chatId)
        return lastReadOutboxMessageIds[chatId]
            ?: chats.firstOrNull { it.chatId == chatId }?.lastReadOutboxMessageId
            ?: 0L
    }

    override suspend fun getChatMessages(
        chatId: Long,
        limit: Int,
        fromMessageId: Long,
    ): List<TelegramChatMessage> {
        if (fromMessageId > 0L) {
            getOlderMessagesGate?.await()
        }
        record("getChatMessages", chatId)
        val sorted = messagesByChat[chatId]
            .orEmpty()
            .sortedWith(
                compareBy<TelegramChatMessage> { it.timestampEpochMs }
                    .thenBy { it.id },
            )
        val older = if (fromMessageId > 0L) {
            val anchorIndex = sorted.indexOfFirst { it.id == fromMessageId }
            if (anchorIndex >= 0) {
                sorted.take(anchorIndex)
            } else {
                sorted.filter { it.id < fromMessageId }
            }
        } else {
            sorted
        }
        return older.takeLast(limit)
    }

    override suspend fun sendTextMessage(
        chatId: Long,
        text: String,
        replyToMessageId: Long?,
    ): TelegramChatMessage {
        record("sendTextMessage", chatId)
        sentMessages.add(chatId to text)
        sentReplies.add(Triple(chatId, text, replyToMessageId))
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        val nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        val senderName = listOf(currentUser.firstName, currentUser.lastName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { currentUser.username?.let { "@$it" } ?: "User ${currentUser.id}" }
        val replyPreview = replyToMessageId?.let { targetId ->
            chatMessages.find { it.id == targetId }?.toReplyPreview()
        }
        val message = TelegramChatMessage(
            id = nextId,
            chatId = chatId,
            senderName = senderName,
            senderUserId = currentUser.id,
            text = text,
            timestampEpochMs = nextTimestamp,
            isOutgoing = true,
            canBeEdited = true,
            canBeDeletedForAll = true,
            replyToMessageId = replyToMessageId,
            replyPreview = replyPreview,
        )
        chatMessages.add(message)
        chatUpdatesFlow.tryEmit(chatId)
        return message
    }

    override suspend fun sendPhotoMessage(
        chatId: Long,
        localFilePath: String,
        caption: String,
        replyToMessageId: Long?,
    ): TelegramChatMessage {
        record("sendPhotoMessage", chatId)
        sentPhotos.add(
            SentPhotoRecord(
                chatId = chatId,
                localFilePath = localFilePath,
                caption = caption,
                replyToMessageId = replyToMessageId,
            ),
        )
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        val nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        val senderName = listOf(currentUser.firstName, currentUser.lastName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { currentUser.username?.let { "@$it" } ?: "User ${currentUser.id}" }
        val replyPreview = replyToMessageId?.let { targetId ->
            chatMessages.find { it.id == targetId }?.toReplyPreview()
        }
        val message = TelegramChatMessage(
            id = nextId,
            chatId = chatId,
            senderName = senderName,
            senderUserId = currentUser.id,
            text = caption.ifBlank { "[Media]" },
            timestampEpochMs = nextTimestamp,
            isOutgoing = true,
            isMediaPlaceholder = true,
            canBeEdited = true,
            canBeDeletedForAll = true,
            media = TelegramMediaInfo(
                kind = TelegramMediaKind.PHOTO,
                fileId = nextId.toInt(),
                localPath = localFilePath,
            ),
            replyToMessageId = replyToMessageId,
            replyPreview = replyPreview,
        )
        chatMessages.add(message)
        chatUpdatesFlow.tryEmit(chatId)
        return message
    }

    override suspend fun sendPhotoAlbum(
        chatId: Long,
        filePaths: List<String>,
        caption: String,
        replyToMessageId: Long?,
    ): Result<Unit> {
        record("sendPhotoAlbum", chatId)
        failNextSendPhotoAlbum?.let { error ->
            failNextSendPhotoAlbum = null
            return Result.failure(error)
        }
        val cleanPaths = filePaths.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanPaths.isEmpty()) {
            return Result.failure(IllegalArgumentException("No photos provided"))
        }
        sentPhotoAlbums.add(
            SentPhotoAlbumRecord(
                chatId = chatId,
                filePaths = cleanPaths,
                caption = caption,
                replyToMessageId = replyToMessageId,
            ),
        )
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val senderName = formatCurrentUserName()
        val replyPreview = replyToMessageId?.let { targetId ->
            chatMessages.find { it.id == targetId }?.toReplyPreview()
        }
        var nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        var nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        cleanPaths.forEachIndexed { index, path ->
            val itemCaption = if (index == 0) caption else ""
            val msgId = nextId++
            chatMessages.add(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = senderName,
                    senderUserId = currentUser.id,
                    text = itemCaption.ifBlank { "[Media]" },
                    timestampEpochMs = nextTimestamp++,
                    isOutgoing = true,
                    isMediaPlaceholder = true,
                    canBeEdited = true,
                    canBeDeletedForAll = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.PHOTO,
                        fileId = msgId.toInt(),
                        localPath = path,
                    ),
                    replyToMessageId = replyToMessageId,
                    replyPreview = replyPreview,
                ),
            )
        }
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun sendDocument(
        chatId: Long,
        filePath: String,
        caption: String,
        replyToMessageId: Long,
    ): Boolean {
        record("sendDocument", chatId)
        if (!sendDocumentSuccess) return false
        sentDocuments.add(
            SentDocumentRecord(
                chatId = chatId,
                filePath = filePath,
                caption = caption,
                replyToMessageId = replyToMessageId,
            ),
        )
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        val nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        val senderName = formatCurrentUserName()
        val effectiveReplyId = replyToMessageId.takeIf { it > 0L }
        val replyPreview = effectiveReplyId?.let { targetId ->
            chatMessages.find { it.id == targetId }?.toReplyPreview()
        }
        val docFile = java.io.File(filePath)
        val message = TelegramChatMessage(
            id = nextId,
            chatId = chatId,
            senderName = senderName,
            senderUserId = currentUser.id,
            text = caption.ifBlank { "[Document]" },
            timestampEpochMs = nextTimestamp,
            isOutgoing = true,
            isMediaPlaceholder = true,
            canBeEdited = true,
            canBeDeletedForAll = true,
            media = TelegramMediaInfo(
                kind = TelegramMediaKind.DOCUMENT,
                fileId = nextId.toInt(),
                localPath = filePath,
                fileName = docFile.name.takeIf { it.isNotBlank() },
                fileSizeBytes = docFile.takeIf { it.exists() }?.length()?.takeIf { it > 0L },
            ),
            replyToMessageId = effectiveReplyId,
            replyPreview = replyPreview,
        )
        chatMessages.add(message)
        chatUpdatesFlow.tryEmit(chatId)
        return true
    }

    override suspend fun sendVoiceNoteMessage(
        chatId: Long,
        filePath: String,
        durationSec: Int,
        waveform: ByteArray,
        replyToMessageId: Long?,
    ): Result<Unit> {
        record("sendVoiceNoteMessage", chatId)
        failNextSendVoiceNote?.let { error ->
            failNextSendVoiceNote = null
            return Result.failure(error)
        }
        val cleanPath = filePath.trim()
        if (cleanPath.isEmpty()) {
            return Result.failure(IllegalArgumentException("Voice note file path is empty"))
        }
        sentVoiceNotes.add(
            SentVoiceNoteRecord(
                chatId = chatId,
                filePath = cleanPath,
                durationSec = durationSec,
                waveform = waveform.copyOf(),
                replyToMessageId = replyToMessageId,
            ),
        )
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        val nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        val effectiveReplyId = replyToMessageId?.takeIf { it > 0L }
        val replyPreview = effectiveReplyId?.let { targetId ->
            chatMessages.find { it.id == targetId }?.toReplyPreview()
        }
        val message = TelegramChatMessage(
            id = nextId,
            chatId = chatId,
            senderName = formatCurrentUserName(),
            senderUserId = currentUser.id,
            text = "[Voice note]",
            timestampEpochMs = nextTimestamp,
            isOutgoing = true,
            isMediaPlaceholder = true,
            canBeEdited = false,
            canBeDeletedForAll = true,
            media = TelegramMediaInfo(
                kind = TelegramMediaKind.VOICE_NOTE,
                fileId = nextId.toInt(),
                localPath = cleanPath,
                durationSec = durationSec.coerceAtLeast(1),
                waveformBars = VoiceWaveformCodec.decodeTdLibWaveform(waveform),
            ),
            replyToMessageId = effectiveReplyId,
            replyPreview = replyPreview,
        )
        chatMessages.add(message)
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun downloadFile(fileId: Int): String? {
        downloadFileGate?.await()
        record("downloadFile")
        downloadedFileIds.add(fileId)
        return downloadableFiles[fileId]
    }

    override suspend fun getAvailableReactions(chatId: Long, messageId: Long): List<String> {
        record("getAvailableReactions", messageId)
        failNextGetAvailableReactions?.let { error ->
            failNextGetAvailableReactions = null
            throw error
        }
        return availableReactionsByMessage[chatId to messageId] ?: defaultAvailableReactions
    }

    override suspend fun getMessageAddedReactions(
        chatId: Long,
        messageId: Long,
        emoji: String?,
        limit: Int,
    ): List<TelegramMessageReactor> {
        record("getMessageAddedReactions", messageId)
        getMessageAddedReactionsCalls.add(Triple(chatId, messageId, emoji))
        failNextGetMessageAddedReactions?.let { error ->
            failNextGetMessageAddedReactions = null
            throw error
        }
        val normalizedFilter = emoji
            ?.let(::normalizeTelegramReactionEmoji)
            ?.takeIf { it.isNotEmpty() }
        return addedReactionsByMessage[chatId to messageId]
            .orEmpty()
            .filter { reactor ->
                normalizedFilter == null ||
                    normalizeTelegramReactionEmoji(reactor.emoji) == normalizedFilter
            }
            .sortedByDescending { it.reactedAtEpochSec }
            .take(limit)
    }

    override suspend fun toggleReaction(
        chatId: Long,
        messageId: Long,
        emoji: String,
        currentlyChosen: Boolean,
    ) {
        failNextToggleReaction?.let { error ->
            failNextToggleReaction = null
            throw error
        }
        record("toggleReaction", chatId)
        toggledReactions.add(
            ToggledReactionRecord(
                chatId = chatId,
                messageId = messageId,
                emoji = emoji,
                currentlyChosen = currentlyChosen,
            ),
        )
        val chatMessages = messagesByChat[chatId]
        if (chatMessages != null) {
            val msgIndex = chatMessages.indexOfFirst { it.id == messageId }
            if (msgIndex >= 0) {
                val msg = chatMessages[msgIndex]
                val updatedReactions = msg.reactions.toMutableList()
                val normalizedTarget = normalizeTelegramReactionEmoji(emoji)
                val reactionIndex = updatedReactions.indexOfFirst {
                    normalizeTelegramReactionEmoji(it.emoji) == normalizedTarget
                }
                if (currentlyChosen) {
                    if (reactionIndex >= 0) {
                        val existing = updatedReactions[reactionIndex]
                        val newCount = existing.count - 1
                        if (newCount <= 0) {
                            updatedReactions.removeAt(reactionIndex)
                        } else {
                            updatedReactions[reactionIndex] = existing.copy(
                                count = newCount,
                                isChosen = false,
                            )
                        }
                    }
                } else {
                    if (reactionIndex >= 0) {
                        val existing = updatedReactions[reactionIndex]
                        updatedReactions[reactionIndex] = existing.copy(
                            count = existing.count + 1,
                            isChosen = true,
                        )
                    } else {
                        updatedReactions.add(
                            TelegramReactionCount(
                                emoji = emoji,
                                count = 1,
                                isChosen = true,
                            ),
                        )
                    }
                }
                chatMessages[msgIndex] = msg.copy(reactions = updatedReactions)
                reactionUpdatesFlow.tryEmit(
                    TelegramReactionUpdate(
                        chatId = chatId,
                        messageId = messageId,
                        reactions = updatedReactions,
                    ),
                )
            }
        }
        chatUpdatesFlow.tryEmit(chatId)
    }

    override suspend fun openChat(chatId: Long) {
        record("openChat", chatId)
        openedChatIds.add(chatId)
    }

    override suspend fun closeChat(chatId: Long) {
        record("closeChat", chatId)
        closedChatIds.add(chatId)
    }

    override suspend fun sendTypingAction(chatId: Long) {
        record("sendTypingAction", chatId)
        sentTypingActions.add(chatId)
    }

    override suspend fun viewMessages(chatId: Long, messageIds: List<Long>) {
        record("viewMessages", chatId)
        if (messageIds.isEmpty()) return
        viewedMessages.add(chatId to messageIds.toList())
    }

    override suspend fun markChatRead(chatId: Long, messageIds: List<Long>) {
        record("markChatRead", chatId)
        markedReadCalls.add(chatId to messageIds.toList())
        chatUpdatesFlow.tryEmit(chatId)
    }

    override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>, revoke: Boolean) {
        record("deleteMessages", chatId)
        if (messageIds.isEmpty()) return
        deletedMessages.add(DeletedMessagesRecord(chatId, messageIds.toList(), revoke))
        messagesByChat[chatId]?.removeAll { it.id in messageIds }
        chatUpdatesFlow.tryEmit(chatId)
    }

    override suspend fun editTextMessage(
        chatId: Long,
        messageId: Long,
        newText: String,
    ): TelegramChatMessage {
        record("editTextMessage", chatId)
        editedMessages.add(EditedMessageRecord(chatId, messageId, newText))
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val index = chatMessages.indexOfFirst { it.id == messageId }
        val updated = if (index >= 0) {
            chatMessages[index].copy(text = newText, isEdited = true).also { chatMessages[index] = it }
        } else {
            val fallback = TelegramChatMessage(
                id = messageId,
                chatId = chatId,
                senderName = formatCurrentUserName(),
                senderUserId = currentUser.id,
                text = newText,
                timestampEpochMs = System.currentTimeMillis(),
                isOutgoing = true,
                canBeEdited = true,
                canBeDeletedForAll = true,
            )
            chatMessages.add(fallback)
            fallback
        }
        chatUpdatesFlow.tryEmit(chatId)
        return updated
    }

    override suspend fun forwardMessages(
        fromChatId: Long,
        toChatId: Long,
        messageIds: List<Long>,
    ) {
        record("forwardMessages", toChatId)
        if (messageIds.isEmpty()) return
        forwardedMessages.add(ForwardedMessagesRecord(fromChatId, toChatId, messageIds.toList()))
        val sourceMessages = messagesByChat[fromChatId].orEmpty()
        val targetMessages = messagesByChat.getOrPut(toChatId) { mutableListOf() }
        var nextId = (targetMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        var nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (targetMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        for (msgId in messageIds) {
            val original = sourceMessages.find { it.id == msgId }
            targetMessages.add(
                TelegramChatMessage(
                    id = nextId++,
                    chatId = toChatId,
                    senderName = formatCurrentUserName(),
                    senderUserId = currentUser.id,
                    text = original?.text ?: "",
                    timestampEpochMs = nextTimestamp++,
                    isOutgoing = true,
                    isMediaPlaceholder = original?.isMediaPlaceholder ?: false,
                    media = original?.media,
                    linkPreview = original?.linkPreview,
                    canBeDeletedForAll = true,
                ),
            )
        }
        chatUpdatesFlow.tryEmit(toChatId)
    }

    override suspend fun setChatMuted(chatId: Long, muted: Boolean) {
        record("setChatMuted", chatId)
        chatMutedCalls.add(chatId to muted)
        val idx = chats.indexOfFirst { it.chatId == chatId }
        if (idx >= 0) {
            chats[idx] = chats[idx].copy(isMuted = muted)
            syncCachedChats()
        }
        chatUpdatesFlow.tryEmit(chatId)
    }

    override suspend fun setChatArchived(chatId: Long, archived: Boolean) {
        record("setChatArchived", chatId)
        chatArchivedCalls.add(chatId to archived)
        val idx = chats.indexOfFirst { it.chatId == chatId }
        if (idx >= 0) {
            chats[idx] = chats[idx].copy(isArchived = archived)
            syncCachedChats()
        }
        chatUpdatesFlow.tryEmit(chatId)
    }

    override suspend fun createPrivateChat(userId: Long): TelegramChatSummary {
        record("createPrivateChat", userId)
        createdPrivateChatUserIds.add(userId)
        val existing = chats.find {
            it.kind == TelegramChatKind.PRIVATE && (it.chatId == userId || it.peerUserId == userId)
        }
        if (existing != null) {
            chatUpdatesFlow.tryEmit(existing.chatId)
            return existing
        }
        val user = users[userId]
        val title = if (user != null) {
            listOf(user.firstName, user.lastName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { user.username?.let { "@$it" } ?: "User $userId" }
        } else {
            "User $userId"
        }
        val created = TelegramChatSummary(
            chatId = userId,
            title = title,
            kind = TelegramChatKind.PRIVATE,
            peerUserId = userId,
            isBot = user?.type == UserType.BOT,
        )
        chats.add(created)
        syncCachedChats()
        chatUpdatesFlow.tryEmit(created.chatId)
        return created
    }

    override suspend fun createBasicGroupChat(
        userIds: List<Long>,
        title: String,
    ): TelegramChatSummary {
        record("createBasicGroupChat")
        createdBasicGroupChats.add(userIds.toList() to title)
        val minId = chats.minOfOrNull { it.chatId } ?: 0L
        val nextGroupChatId = minOf(-100L, minId - 1L)
        val created = TelegramChatSummary(
            chatId = nextGroupChatId,
            title = title,
            kind = TelegramChatKind.BASIC_GROUP,
        )
        chats.add(created)
        syncCachedChats()
        chatUpdatesFlow.tryEmit(created.chatId)
        return created
    }

    override suspend fun resolveChatByUsername(username: String): TelegramChatSummary? {
        val clean = username.trim().removePrefix("@")
        record("resolveChatByUsername")
        resolvedUsernameCalls.add(clean)
        if (clean.isEmpty()) return null
        resolvableChatsByUsername[clean.lowercase()]?.let { return it }
        val user = users.values.firstOrNull { it.username.equals(clean, ignoreCase = true) } ?: return null
        return createPrivateChat(user.id)
    }

    override suspend fun searchChatMembersForMention(
        chatId: Long,
        query: String,
    ): List<TelegramMentionSuggestion> {
        record("searchChatMembersForMention", chatId)
        mentionSearchQueries.add(chatId to query)
        val trimmed = query.trim().removePrefix("@")
        val source = mentionSuggestionsByChat[chatId] ?: defaultMentionSuggestions
        return source.filter { suggestion ->
            suggestion.username.isNotBlank() && (
                trimmed.isEmpty() ||
                    suggestion.username.contains(trimmed, ignoreCase = true) ||
                    suggestion.displayName.contains(trimmed, ignoreCase = true)
                )
        }
    }

    override suspend fun queryInlineBot(
        chatId: Long,
        botUsername: String,
        query: String,
    ): List<TelegramInlineResult> {
        record("queryInlineBot", chatId)
        inlineBotQueries.add(Triple(chatId, botUsername, query))
        val custom = inlineQueryHandler?.invoke(chatId, botUsername, query)
        if (custom != null) return custom
        return inlineResultsByBot[botUsername.trim().removePrefix("@").lowercase()].orEmpty()
    }

    override suspend fun sendInlineQueryResult(
        chatId: Long,
        queryId: Long,
        resultId: String,
        replyToMessageId: Long,
    ): Boolean {
        record("sendInlineQueryResult", chatId)
        if (!sendInlineQueryResultSuccess) return false
        sentInlineResults.add(
            SentInlineResultRecord(
                chatId = chatId,
                queryId = queryId,
                resultId = resultId,
                replyToMessageId = replyToMessageId,
            ),
        )
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        val nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        chatMessages.add(
            TelegramChatMessage(
                id = nextId,
                chatId = chatId,
                senderName = formatCurrentUserName(),
                senderUserId = currentUser.id,
                text = "[Inline result $resultId]",
                timestampEpochMs = nextTimestamp,
                isOutgoing = true,
                replyToMessageId = replyToMessageId.takeIf { it > 0L },
            ),
        )
        chatUpdatesFlow.tryEmit(chatId)
        return true
    }

    override suspend fun answerCallbackQuery(
        chatId: Long,
        messageId: Long,
        dataBase64: String,
    ): Result<TelegramCallbackAnswer> {
        callbackQueryGate?.await()
        record("answerCallbackQuery", messageId)
        callbackQueries.add(CallbackQueryRecord(chatId, messageId, dataBase64))
        failNextCallbackQuery?.let { error ->
            failNextCallbackQuery = null
            return Result.failure(error)
        }
        callbackQueryHandler?.let { handler ->
            return handler(chatId, messageId, dataBase64)
        }
        return Result.success(callbackQueryAnswer)
    }

    override suspend fun getRecentStickers(): List<TelegramStickerItem> {
        record("getRecentStickers")
        getRecentStickersCalls++
        return recentStickers.toList()
    }

    override suspend fun getInstalledStickerSets(): List<TelegramStickerPackSummary> {
        record("getInstalledStickerSets")
        getInstalledStickerSetsCalls++
        return installedStickerPacks.toList()
    }

    override suspend fun getStickerSet(setId: Long): TelegramStickerPackSummary? {
        record("getStickerSet", setId)
        getStickerSetCalls.add(setId)
        return stickerSetsById[setId] ?: installedStickerPacks.firstOrNull { it.setId == setId }
    }

    override suspend fun sendStickerMessage(
        chatId: Long,
        stickerFileId: Int,
        width: Int,
        height: Int,
        emoji: String,
        replyToMessageId: Long?,
    ): Result<Unit> {
        record("sendStickerMessage", chatId)
        failNextSendSticker?.let { error ->
            failNextSendSticker = null
            return Result.failure(error)
        }
        if (stickerFileId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid sticker file ID"))
        }
        sentStickers.add(
            SentStickerRecord(
                chatId = chatId,
                stickerFileId = stickerFileId,
                width = width,
                height = height,
                emoji = emoji,
                replyToMessageId = replyToMessageId,
            ),
        )
        val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
        val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
        val nextTimestamp = maxOf(
            System.currentTimeMillis(),
            (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
        )
        val replyPreview = replyToMessageId?.let { targetId ->
            chatMessages.find { it.id == targetId }?.toReplyPreview()
        }
        chatMessages.add(
            TelegramChatMessage(
                id = nextId,
                chatId = chatId,
                senderName = formatCurrentUserName(),
                senderUserId = currentUser.id,
                text = emoji.ifBlank { "[Sticker]" },
                timestampEpochMs = nextTimestamp,
                isOutgoing = true,
                isMediaPlaceholder = true,
                canBeDeletedForAll = true,
                media = TelegramMediaInfo(
                    kind = TelegramMediaKind.STICKER,
                    fileId = stickerFileId,
                    localPath = downloadableFiles[stickerFileId],
                    width = width,
                    height = height,
                    stickerFormat = TelegramStickerFormat.WEBP,
                    stickerEmoji = emoji.takeIf { it.isNotBlank() },
                ),
                replyToMessageId = replyToMessageId,
                replyPreview = replyPreview,
            ),
        )
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun getPinnedMessage(chatId: Long): TelegramPinnedMessage? {
        record("getPinnedMessage", chatId)
        if (pinnedMessageByChat.containsKey(chatId)) {
            return pinnedMessageByChat[chatId]
        }
        val pinnedMsg = messagesByChat[chatId]?.lastOrNull { it.isPinned } ?: return null
        val snippet = formatReplyMediaSnippet(pinnedMsg.text, pinnedMsg.media).ifBlank { "Pinned message" }
        return TelegramPinnedMessage(
            messageId = pinnedMsg.id,
            senderName = pinnedMsg.senderName,
            snippet = snippet,
        )
    }

    override suspend fun pinChatMessage(
        chatId: Long,
        messageId: Long,
        disableNotification: Boolean,
        onlyForSelf: Boolean,
    ): Result<Unit> {
        record("pinChatMessage", chatId)
        failNextPinChatMessage?.let { error ->
            failNextPinChatMessage = null
            return Result.failure(error)
        }
        pinChatMessageCalls.add(Triple(chatId, messageId, disableNotification))
        pinChatMessageOnlyForSelfCalls.add(onlyForSelf)
        val chatMessages = messagesByChat[chatId]
        var pinnedTarget: TelegramChatMessage? = null
        if (chatMessages != null) {
            for (i in chatMessages.indices) {
                val msg = chatMessages[i]
                if (msg.id == messageId) {
                    val updated = msg.copy(isPinned = true)
                    chatMessages[i] = updated
                    pinnedTarget = updated
                } else if (msg.isPinned) {
                    chatMessages[i] = msg.copy(isPinned = false)
                }
            }
        }
        val snippet = if (pinnedTarget != null) {
            formatReplyMediaSnippet(pinnedTarget.text, pinnedTarget.media).ifBlank { "Pinned message" }
        } else {
            "Pinned message"
        }
        pinnedMessageByChat[chatId] = TelegramPinnedMessage(
            messageId = messageId,
            senderName = pinnedTarget?.senderName.orEmpty(),
            snippet = snippet,
        )
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun unpinChatMessage(
        chatId: Long,
        messageId: Long,
    ): Result<Unit> {
        record("unpinChatMessage", chatId)
        failNextUnpinChatMessage?.let { error ->
            failNextUnpinChatMessage = null
            return Result.failure(error)
        }
        unpinChatMessageCalls.add(chatId to messageId)
        val chatMessages = messagesByChat[chatId]
        if (chatMessages != null) {
            for (i in chatMessages.indices) {
                val msg = chatMessages[i]
                if (msg.id == messageId && msg.isPinned) {
                    chatMessages[i] = msg.copy(isPinned = false)
                }
            }
        }
        if (pinnedMessageByChat[chatId]?.messageId == messageId || messageId == 0L) {
            pinnedMessageByChat[chatId] = null
        }
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun sendScheduledTextMessage(
        chatId: Long,
        text: String,
        sendDateEpochSec: Int,
        replyToMessageId: Long?,
    ): Result<Unit> {
        record("sendScheduledTextMessage", chatId)
        failNextSendScheduledTextMessage?.let { error ->
            failNextSendScheduledTextMessage = null
            return Result.failure(error)
        }
        if (text.isBlank()) {
            return Result.failure(IllegalArgumentException("Message text is blank"))
        }
        scheduledTextMessages.add(
            ScheduledTextMessageRecord(
                chatId = chatId,
                text = text,
                sendDateEpochSec = sendDateEpochSec,
                replyToMessageId = replyToMessageId,
            ),
        )
        scheduledMessagesByChat.getOrPut(chatId) { mutableListOf() }.add(
            TelegramScheduledMessage(
                messageId = nextScheduledMessageId++,
                text = text,
                sendDateEpochSec = sendDateEpochSec,
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun getScheduledMessages(chatId: Long): List<TelegramScheduledMessage> {
        record("getScheduledMessages", chatId)
        return scheduledMessagesByChat[chatId].orEmpty().sortedBy { it.sendDateEpochSec }
    }

    override suspend fun cancelScheduledMessage(chatId: Long, messageId: Long): Result<Unit> {
        record("cancelScheduledMessage", chatId)
        failNextCancelScheduledMessage?.let { error ->
            failNextCancelScheduledMessage = null
            return Result.failure(error)
        }
        cancelledScheduledMessages.add(chatId to messageId)
        scheduledMessagesByChat[chatId]?.removeAll { it.messageId == messageId }
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun sendScheduledMessageNow(chatId: Long, messageId: Long): Result<Unit> {
        record("sendScheduledMessageNow", chatId)
        failNextSendScheduledMessageNow?.let { error ->
            failNextSendScheduledMessageNow = null
            return Result.failure(error)
        }
        sentScheduledMessagesNow.add(chatId to messageId)
        val chatScheduled = scheduledMessagesByChat[chatId]
        val existing = chatScheduled?.firstOrNull { it.messageId == messageId }
        chatScheduled?.removeAll { it.messageId == messageId }
        if (existing != null) {
            val chatMessages = messagesByChat.getOrPut(chatId) { mutableListOf() }
            val nextId = (chatMessages.maxOfOrNull { it.id } ?: 0L) + 1L
            val nextTimestamp = maxOf(
                System.currentTimeMillis(),
                (chatMessages.maxOfOrNull { it.timestampEpochMs } ?: 0L) + 1L,
            )
            chatMessages.add(
                TelegramChatMessage(
                    id = nextId,
                    chatId = chatId,
                    senderName = formatCurrentUserName(),
                    senderUserId = currentUser.id,
                    text = existing.text,
                    timestampEpochMs = nextTimestamp,
                    isOutgoing = true,
                    canBeEdited = true,
                    canBeDeletedForAll = true,
                ),
            )
        }
        chatUpdatesFlow.tryEmit(chatId)
        return Result.success(Unit)
    }

    override suspend fun blockSender(userId: Long) {
        onMutation?.invoke("blockSender($userId)")
        failNextBlockSender?.let { error ->
            failNextBlockSender = null
            throw error
        }
        record("blockSender", userId)
        blockedUserIds.add(userId)
    }

    override suspend fun unblockSender(userId: Long) {
        onMutation?.invoke("unblockSender($userId)")
        failNextUnblockSender?.let { error ->
            failNextUnblockSender = null
            throw error
        }
        record("unblockSender", userId)
        unblockedUserIds.add(userId)
    }

    override suspend fun deleteChatLocal(chatId: Long) {
        onMutation?.invoke("deleteChatLocal($chatId)")
        failNextDeleteChat?.let { error ->
            failNextDeleteChat = null
            throw error
        }
        record("deleteChatLocal", chatId)
        deletedChatIds.add(chatId)
        if (chats.removeAll { it.chatId == chatId }) {
            syncCachedChats()
        }
    }

    override suspend fun muteAndArchiveChat(chatId: Long) {
        onMutation?.invoke("muteAndArchiveChat($chatId)")
        failNextMuteAndArchiveChat?.let { error ->
            failNextMuteAndArchiveChat = null
            throw error
        }
        record("muteAndArchiveChat", chatId)
        mutedAndArchivedChatIds.add(chatId)
    }

    override suspend fun unmuteAndUnarchiveChat(chatId: Long) {
        onMutation?.invoke("unmuteAndUnarchiveChat($chatId)")
        failNextUnmuteAndUnarchiveChat?.let { error ->
            failNextUnmuteAndUnarchiveChat = null
            throw error
        }
        record("unmuteAndUnarchiveChat", chatId)
        unmutedAndUnarchivedChatIds.add(chatId)
    }

    override suspend fun leaveChat(chatId: Long) {
        onMutation?.invoke("leaveChat($chatId)")
        failNextLeaveChat?.let { error ->
            failNextLeaveChat = null
            throw error
        }
        record("leaveChat", chatId)
        leftChatIds.add(chatId)
    }

    override suspend fun setInvitePrivacyContactsOnly() {
        onMutation?.invoke("setInvitePrivacyContactsOnly")
        record("setInvitePrivacyContactsOnly")
        invitePrivacyContactsOnly = true
    }

    fun mutationOperations(): List<String> = operations.filter { op ->
        op.startsWith("blockSender") ||
            op.startsWith("unblockSender") ||
            op.startsWith("deleteChatLocal") ||
            op.startsWith("muteAndArchiveChat") ||
            op.startsWith("unmuteAndUnarchiveChat") ||
            op.startsWith("leaveChat") ||
            op.startsWith("setInvitePrivacyContactsOnly")
    }
}
