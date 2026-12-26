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

data class TelegramLinkPreview(
    val url: String,
    val siteName: String = "",
    val title: String = "",
    val description: String = "",
    val thumbnailFileId: Int? = null,
    val thumbnailLocalPath: String? = null,
    val isVideo: Boolean = false,
)

enum class MessageDeliveryStatus {
    SENDING,
    SENT,
    READ,
}

fun resolveTelegramDeliveryStatus(
    isPending: Boolean,
    messageId: Long,
    lastReadOutboxMessageId: Long,
): MessageDeliveryStatus = when {
    isPending -> MessageDeliveryStatus.SENDING
    lastReadOutboxMessageId > 0L && messageId <= lastReadOutboxMessageId -> MessageDeliveryStatus.READ
    else -> MessageDeliveryStatus.SENT
}

data class TelegramChatSummary(
    val chatId: Long,
    val title: String,
    val kind: TelegramChatKind,
    val peerUserId: Long? = null,
    val lastMessageText: String = "",
    val lastMessageEpochMs: Long = 0L,
    val unreadCount: Int = 0,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val avatarFileId: Int? = null,
    val avatarLocalPath: String? = null,
    val lastReadOutboxMessageId: Long = 0L,
    val isOnline: Boolean = false,
    val lastMessageSenderName: String? = null,
    val lastMessageThumbnailPath: String? = null,
    val lastMessageThumbnailFileId: Int? = null,
    val lastMessageIsMedia: Boolean = false,
    val memberCount: Int? = null,
)

data class TelegramChatMessage(
    val id: Long,
    val chatId: Long,
    val senderName: String,
    val senderUserId: Long? = null,
    val text: String,
    val timestampEpochMs: Long,
    val isOutgoing: Boolean,
    val isMediaPlaceholder: Boolean = false,
    val media: TelegramMediaInfo? = null,
    val replyToMessageId: Long? = null,
    val replyPreview: TelegramReplyPreview? = null,
    val reactions: List<TelegramReactionCount> = emptyList(),
    val senderAvatarFileId: Int? = null,
    val senderAvatarLocalPath: String? = null,
    val linkPreview: TelegramLinkPreview? = null,
    val canBeEdited: Boolean = false,
    val canBeDeletedForAll: Boolean = false,
    val isPending: Boolean = false,
    val isEdited: Boolean = false,
    val isAnimatedEmoji: Boolean = false,
    val isLargeEmoji: Boolean = false,
)

fun TelegramChatMessage.isEditableByUser(allowReply: Boolean): Boolean =
    allowReply &&
        isOutgoing &&
        !isAnimatedEmoji &&
        !isLargeEmoji &&
        !isPending &&
        (canBeEdited || media == null || media.kind in setOf(
            TelegramMediaKind.PHOTO,
            TelegramMediaKind.VIDEO,
            TelegramMediaKind.ANIMATION,
            TelegramMediaKind.DOCUMENT,
        ))

enum class TelegramMediaKind {
    NONE,
    PHOTO,
    VIDEO,
    VOICE_NOTE,
    AUDIO,
    DOCUMENT,
    ANIMATION,
    STICKER,
}

enum class TelegramStickerFormat {
    WEBP,
    WEBM,
    TGS,
}

data class TelegramMediaInfo(
    val kind: TelegramMediaKind,
    val fileId: Int,
    val localPath: String? = null,
    val isDownloading: Boolean = false,
    val mimeType: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long? = null,
    val durationSec: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val thumbnailFileId: Int? = null,
    val thumbnailLocalPath: String? = null,
    val stickerFormat: TelegramStickerFormat? = null,
    val stickerEmoji: String? = null,
)

data class TelegramReplyPreview(
    val messageId: Long,
    val senderName: String,
    val snippet: String,
)

data class TelegramReactionSender(
    val userId: Long,
    val displayName: String,
    val avatarLocalPath: String? = null,
    val avatarFileId: Int? = null,
)

data class TelegramReactionCount(
    val emoji: String,
    val count: Int,
    val isChosen: Boolean = false,
    val recentReactorAvatarPaths: List<String> = emptyList(),
    val recentReactorUserIds: List<Long> = emptyList(),
    val recentReactors: List<TelegramReactionSender> = emptyList(),
)

data class TelegramReactionUpdate(
    val chatId: Long,
    val messageId: Long,
    val reactions: List<TelegramReactionCount>,
)

data class TelegramMessageReactor(
    val userId: Long,
    val displayName: String,
    val username: String? = null,
    val avatarLocalPath: String? = null,
    val emoji: String,
    val reactedAtEpochSec: Long = 0L,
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
    val smsAddress: String? = null,
    val isMuted: Boolean = false,
    val avatarFileId: Int? = null,
    val avatarLocalPath: String? = null,
    val isOnline: Boolean = false,
    val lastMessageSenderName: String? = null,
    val lastMessageThumbnailPath: String? = null,
    val lastMessageThumbnailFileId: Int? = null,
    val lastMessageIsMedia: Boolean = false,
)

fun formatInboxMediaLabel(
    kind: TelegramMediaKind,
    caption: String? = null,
    fileName: String? = null,
    stickerEmoji: String? = null,
): String {
    val cleanCaption = caption?.trim()?.takeIf { it.isNotEmpty() }
    val base = when (kind) {
        TelegramMediaKind.PHOTO -> "Photo"
        TelegramMediaKind.ANIMATION -> "GIF"
        TelegramMediaKind.VIDEO -> "Video"
        TelegramMediaKind.STICKER -> {
            val emoji = stickerEmoji?.trim().orEmpty()
            if (emoji.isNotEmpty()) "Sticker $emoji" else "Sticker"
        }
        TelegramMediaKind.DOCUMENT -> fileName?.trim()?.takeIf { it.isNotEmpty() } ?: "Document"
        TelegramMediaKind.VOICE_NOTE -> "Voice message"
        TelegramMediaKind.AUDIO -> "Audio"
        TelegramMediaKind.NONE -> ""
    }
    return when {
        base.isEmpty() -> cleanCaption.orEmpty()
        cleanCaption != null &&
            (kind == TelegramMediaKind.PHOTO ||
                kind == TelegramMediaKind.ANIMATION ||
                kind == TelegramMediaKind.VIDEO) -> "$base · $cleanCaption"
        else -> base
    }
}

fun formatNotificationMediaText(
    kind: TelegramMediaKind,
    caption: String? = null,
    fileName: String? = null,
    stickerEmoji: String? = null,
): String {
    val cleanCaption = caption?.trim()?.takeIf { it.isNotEmpty() }
    val base = when (kind) {
        TelegramMediaKind.PHOTO -> "📷 Photo"
        TelegramMediaKind.ANIMATION -> "🎬 GIF"
        TelegramMediaKind.VIDEO -> "🎥 Video"
        TelegramMediaKind.STICKER -> {
            val emoji = stickerEmoji?.trim().orEmpty()
            if (emoji.isNotEmpty()) "✨ Sticker $emoji" else "✨ Sticker"
        }
        TelegramMediaKind.DOCUMENT -> {
            val name = fileName?.trim()?.takeIf { it.isNotEmpty() } ?: "Document"
            "📄 $name"
        }
        TelegramMediaKind.VOICE_NOTE -> "🎤 Voice message"
        TelegramMediaKind.AUDIO -> "🎵 Audio"
        TelegramMediaKind.NONE -> ""
    }
    return when {
        base.isEmpty() -> cleanCaption.orEmpty()
        cleanCaption != null && kind != TelegramMediaKind.STICKER -> "$base · $cleanCaption"
        else -> base
    }
}

fun isMediaPreviewLabel(
    text: String,
    isMediaFlag: Boolean = false,
    hasThumbnail: Boolean = false,
): Boolean {
    if (isMediaFlag || hasThumbnail) return true
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    return trimmed == "Photo" ||
        trimmed.startsWith("Photo · ") ||
        trimmed == "GIF" ||
        trimmed.startsWith("GIF · ") ||
        trimmed == "Video" ||
        trimmed.startsWith("Video · ") ||
        trimmed == "Sticker" ||
        trimmed.startsWith("Sticker ") ||
        trimmed == "Document" ||
        trimmed == "Voice message" ||
        trimmed == "Audio" ||
        trimmed == "Video message" ||
        trimmed == "Location" ||
        trimmed == "Contact" ||
        trimmed == "Poll" ||
        trimmed.startsWith("Poll · ")
}

fun formatGroupMemberCount(memberCount: Int?): String = when {
    memberCount == 1 -> "1 member"
    memberCount != null && memberCount > 1 -> "$memberCount members"
    else -> "Group"
}

