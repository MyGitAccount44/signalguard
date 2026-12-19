package com.tgspamshield.domain.messaging

enum class MessageSource {
    TELEGRAM,
    SMS
}

enum class TelegramChatKind {
    PRIVATE,
    BASIC_GROUP,
    SUPERGROUP,
    CHANNEL
}

enum class InboxSourceFilter {
    ALL,
    TELEGRAM,
    SMS
}

data class TelegramChatSummary(
    val chatId: Long,
    val title: String,
    val kind: TelegramChatKind,
    val peerUserId: Long? = null,
    val lastMessageText: String = "",
    val lastMessageEpochMs: Long = 0L,
    val unreadCount: Int = 0,
    val isArchived: Boolean = false
)

data class TelegramChatMessage(
    val id: Long,
    val chatId: Long,
    val senderName: String,
    val senderUserId: Long? = null,
    val text: String,
    val timestampEpochMs: Long,
    val isOutgoing: Boolean,
    val isMediaPlaceholder: Boolean = false
)

data class UnifiedConversation(
    val key: String,
    val source: MessageSource,
    val id: Long,
    val title: String,
    val subtitle: String? = null,
    val snippet: String,
    val timestampEpochMs: Long,
    val unreadCount: Int = 0,
    val telegramChatKind: TelegramChatKind? = null,
    val peerUserId: Long? = null,
    val smsAddress: String? = null
)
