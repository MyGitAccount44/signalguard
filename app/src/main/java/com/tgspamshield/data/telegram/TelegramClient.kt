package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramActiveChatAction
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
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
import kotlinx.coroutines.flow.StateFlow

interface TelegramClient {
    val authState: StateFlow<AuthState>
    val connectionState: StateFlow<ConnectionState>
    val incomingEvents: Flow<IncomingEvent>
    val chatUpdates: Flow<Long>
    val chatReadOutboxUpdates: Flow<Pair<Long, Long>>
    val reactionUpdates: Flow<TelegramReactionUpdate>
    val onlineUserIds: StateFlow<Set<Long>>
    val userPresences: StateFlow<Map<Long, TelegramUserPresence>>
    val activeChatActions: StateFlow<Map<Long, TelegramActiveChatAction>>
    val cachedChats: StateFlow<List<TelegramChatSummary>>

    suspend fun initialize()
    suspend fun submitPhoneNumber(phoneNumber: String)
    suspend fun submitAuthCode(code: String)
    suspend fun submitPassword(password: String)
    suspend fun logOut()
    suspend fun close()

    suspend fun getCurrentUser(): UserProfile
    suspend fun getContacts(): List<UserProfile>
    suspend fun getUser(userId: Long): UserProfile?
    suspend fun hasPriorOutgoingMessage(chatId: Long): Boolean
    suspend fun getGroupsInCommonCount(userId: Long): Int
    suspend fun getInvitePrivacyContactsOnly(): Boolean

    suspend fun getChats(limit: Int = 50): List<TelegramChatSummary>
    suspend fun getChatSummary(chatId: Long): TelegramChatSummary? =
        cachedChats.value.firstOrNull { it.chatId == chatId }
    suspend fun getChatLastReadOutboxMessageId(chatId: Long): Long
    suspend fun getChatMessages(
        chatId: Long,
        limit: Int = 50,
        fromMessageId: Long = 0L,
    ): List<TelegramChatMessage>
    suspend fun sendTextMessage(chatId: Long, text: String, replyToMessageId: Long? = null): TelegramChatMessage
    suspend fun sendPhotoMessage(
        chatId: Long,
        localFilePath: String,
        caption: String = "",
        replyToMessageId: Long? = null,
    ): TelegramChatMessage
    suspend fun sendPhotoAlbum(
        chatId: Long,
        filePaths: List<String>,
        caption: String = "",
        replyToMessageId: Long? = null,
    ): Result<Unit>
    suspend fun sendDocument(
        chatId: Long,
        filePath: String,
        caption: String = "",
        replyToMessageId: Long = 0L,
    ): Boolean
    suspend fun sendVoiceNoteMessage(
        chatId: Long,
        filePath: String,
        durationSec: Int,
        waveform: ByteArray = ByteArray(0),
        replyToMessageId: Long? = null,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Voice notes are not supported"))
    suspend fun downloadFile(fileId: Int): String?
    suspend fun toggleReaction(chatId: Long, messageId: Long, emoji: String, currentlyChosen: Boolean)
    suspend fun getAvailableReactions(chatId: Long, messageId: Long): List<String> =
        DEFAULT_TELEGRAM_REACTIONS
    suspend fun getMessageAddedReactions(
        chatId: Long,
        messageId: Long,
        emoji: String? = null,
        limit: Int = 50,
    ): List<TelegramMessageReactor> = emptyList()
    suspend fun openChat(chatId: Long) = Unit
    suspend fun closeChat(chatId: Long) = Unit
    suspend fun sendTypingAction(chatId: Long) = Unit
    suspend fun viewMessages(chatId: Long, messageIds: List<Long>) = Unit
    suspend fun markChatRead(chatId: Long, messageIds: List<Long>)
    suspend fun deleteMessages(chatId: Long, messageIds: List<Long>, revoke: Boolean)
    suspend fun editTextMessage(chatId: Long, messageId: Long, newText: String): TelegramChatMessage
    suspend fun editMessageCaption(chatId: Long, messageId: Long, newCaption: String): TelegramChatMessage =
        editTextMessage(chatId, messageId, newCaption)
    suspend fun forwardMessages(fromChatId: Long, toChatId: Long, messageIds: List<Long>)
    suspend fun setChatMuted(chatId: Long, muted: Boolean)
    suspend fun setChatArchived(chatId: Long, archived: Boolean)
    suspend fun createPrivateChat(userId: Long): TelegramChatSummary
    suspend fun createBasicGroupChat(userIds: List<Long>, title: String): TelegramChatSummary
    suspend fun resolveChatByUsername(username: String): TelegramChatSummary? = null

    suspend fun searchChatMembersForMention(chatId: Long, query: String): List<TelegramMentionSuggestion> =
        emptyList()

    suspend fun queryInlineBot(chatId: Long, botUsername: String, query: String): List<TelegramInlineResult> =
        emptyList()

    suspend fun sendInlineQueryResult(
        chatId: Long,
        queryId: Long,
        resultId: String,
        replyToMessageId: Long = 0L,
    ): Boolean = false

    suspend fun answerCallbackQuery(
        chatId: Long,
        messageId: Long,
        dataBase64: String,
    ): Result<TelegramCallbackAnswer> = Result.success(TelegramCallbackAnswer())

    suspend fun getRecentStickers(): List<TelegramStickerItem> = emptyList()
    suspend fun getInstalledStickerSets(): List<TelegramStickerPackSummary> = emptyList()
    suspend fun getStickerSet(setId: Long): TelegramStickerPackSummary? = null
    suspend fun sendStickerMessage(
        chatId: Long,
        stickerFileId: Int,
        width: Int = 512,
        height: Int = 512,
        emoji: String = "",
        replyToMessageId: Long? = null,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Stickers are not supported"))

    suspend fun getPinnedMessage(chatId: Long): TelegramPinnedMessage? = null
    suspend fun pinChatMessage(
        chatId: Long,
        messageId: Long,
        disableNotification: Boolean = false,
        onlyForSelf: Boolean = false,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Pinning is not supported"))
    suspend fun unpinChatMessage(
        chatId: Long,
        messageId: Long,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Unpinning is not supported"))
    suspend fun sendScheduledTextMessage(
        chatId: Long,
        text: String,
        sendDateEpochSec: Int,
        replyToMessageId: Long? = null,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Scheduled messages are not supported"))
    suspend fun getScheduledMessages(chatId: Long): List<TelegramScheduledMessage> = emptyList()
    suspend fun cancelScheduledMessage(chatId: Long, messageId: Long): Result<Unit> =
        Result.failure(UnsupportedOperationException("Scheduled messages are not supported"))
    suspend fun sendScheduledMessageNow(chatId: Long, messageId: Long): Result<Unit> =
        Result.failure(UnsupportedOperationException("Scheduled messages are not supported"))

    suspend fun blockSender(userId: Long)
    suspend fun unblockSender(userId: Long)
    suspend fun deleteChatLocal(chatId: Long)
    suspend fun muteAndArchiveChat(chatId: Long)
    suspend fun unmuteAndUnarchiveChat(chatId: Long)
    suspend fun leaveChat(chatId: Long)
    suspend fun setInvitePrivacyContactsOnly()

    companion object {
        val DEFAULT_TELEGRAM_REACTIONS: List<String> = listOf("❤", "👍", "🔥", "🎉", "😁", "😱")
    }
}

fun normalizeTelegramReactionEmoji(emoji: String): String =
    emoji.trim().replace("\uFE0F", "")
