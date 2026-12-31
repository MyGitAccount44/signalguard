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

sealed interface TelegramUserPresence {
    data object Online : TelegramUserPresence
    data class Offline(val wasOnlineEpochSec: Int) : TelegramUserPresence
    data object Recently : TelegramUserPresence
    data object LastWeek : TelegramUserPresence
    data object LastMonth : TelegramUserPresence
    data object Unknown : TelegramUserPresence
}

enum class TelegramChatActionType {
    TYPING,
    RECORDING_VOICE,
    UPLOADING_PHOTO,
    UPLOADING_VIDEO,
    CHOOSING_STICKER,
}

data class TelegramActiveChatAction(
    val chatId: Long,
    val senderUserId: Long,
    val senderName: String,
    val action: TelegramChatActionType,
)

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
    val isBot: Boolean = false,
)

sealed interface TelegramInlineButtonType {
    data class Callback(val dataBase64: String) : TelegramInlineButtonType
    data class Url(val url: String) : TelegramInlineButtonType
    data class CopyText(val text: String) : TelegramInlineButtonType
    data class WebApp(val url: String) : TelegramInlineButtonType
    data class SwitchInline(val query: String, val inCurrentChat: Boolean = false) : TelegramInlineButtonType
    data object Unsupported : TelegramInlineButtonType
}

data class TelegramInlineKeyboardButton(
    val text: String,
    val type: TelegramInlineButtonType,
)

data class TelegramReplyKeyboard(
    val rows: List<List<String>>,
    val isOneTime: Boolean = false,
    val placeholder: String? = null,
)

data class TelegramCallbackAnswer(
    val text: String = "",
    val showAlert: Boolean = false,
    val url: String = "",
)

data class TelegramPinnedMessage(
    val messageId: Long,
    val senderName: String,
    val snippet: String,
)

data class TelegramScheduledMessage(
    val messageId: Long,
    val text: String,
    val sendDateEpochSec: Int,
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
    val isPinned: Boolean = false,
    val isAnimatedEmoji: Boolean = false,
    val isLargeEmoji: Boolean = false,
    val inlineKeyboard: List<List<TelegramInlineKeyboardButton>> = emptyList(),
    val replyKeyboard: TelegramReplyKeyboard? = null,
    val removesReplyKeyboard: Boolean = false,
    val isServiceMessage: Boolean = false,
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

data class TelegramStickerItem(
    val stickerFileId: Int,
    val thumbnailFileId: Int?,
    val localPath: String?,
    val thumbnailLocalPath: String?,
    val emoji: String = "",
    val width: Int = 512,
    val height: Int = 512,
    val format: TelegramStickerFormat = TelegramStickerFormat.WEBP,
    val setId: Long = 0L,
)

data class TelegramStickerPackSummary(
    val setId: Long,
    val title: String,
    val name: String,
    val thumbnailFileId: Int?,
    val thumbnailLocalPath: String?,
    val coverStickerFileId: Int?,
    val coverLocalPath: String?,
    val stickers: List<TelegramStickerItem> = emptyList(),
)

data class TelegramMediaInfo(
    val kind: TelegramMediaKind,
    val fileId: Int,
    val localPath: String? = null,
    val isDownloading: Boolean = false,
    val mimeType: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long? = null,
    val durationSec: Int? = null,
    val waveformBars: List<Float> = emptyList(),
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
    val thumbnailPath: String? = null,
    val thumbnailFileId: Int? = null,
)

data class TelegramReplyThumbnail(
    val path: String? = null,
    val fileId: Int? = null,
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

private val MEDIA_PLACEHOLDER_LABELS = setOf(
    "[Media]",
    "[Photo]",
    "[Video]",
    "[GIF]",
    "[Document]",
    "[Sticker]",
    "[Voice]",
    "[Audio]",
)

fun formatReplyMediaSnippet(
    text: String,
    media: TelegramMediaInfo?,
): String {
    if (media == null || media.kind == TelegramMediaKind.NONE) return text
    val trimmed = text.trim()
    val cleanCaption = trimmed.takeIf { it.isNotEmpty() && it !in MEDIA_PLACEHOLDER_LABELS }
    return when (media.kind) {
        TelegramMediaKind.PHOTO -> if (cleanCaption != null) "Photo · $cleanCaption" else "Photo"
        TelegramMediaKind.ANIMATION -> if (cleanCaption != null) "GIF · $cleanCaption" else "GIF"
        TelegramMediaKind.VIDEO -> if (cleanCaption != null) "Video · $cleanCaption" else "Video"
        TelegramMediaKind.STICKER -> {
            val emoji = media.stickerEmoji?.trim()?.takeIf { it.isNotEmpty() }
            if (emoji != null) "$emoji Sticker" else "Sticker"
        }
        TelegramMediaKind.DOCUMENT -> {
            val fileName = media.fileName?.trim()?.takeIf { it.isNotEmpty() }
            when {
                fileName != null -> "Document · $fileName"
                cleanCaption != null -> "Document · $cleanCaption"
                else -> "Document"
            }
        }
        TelegramMediaKind.VOICE_NOTE -> {
            if (cleanCaption != null) "Voice message · $cleanCaption" else "Voice message"
        }
        TelegramMediaKind.AUDIO -> {
            if (cleanCaption != null) "Audio · $cleanCaption" else "Audio"
        }
        TelegramMediaKind.NONE -> text
    }
}

fun extractReplyThumbnail(media: TelegramMediaInfo?): TelegramReplyThumbnail {
    if (media == null) return TelegramReplyThumbnail()
    val explicitThumbPath = media.thumbnailLocalPath?.takeIf { it.isNotBlank() }
    val explicitThumbFileId = media.thumbnailFileId?.takeIf { it > 0 }
    return when (media.kind) {
        TelegramMediaKind.PHOTO -> TelegramReplyThumbnail(
            path = explicitThumbPath ?: media.localPath?.takeIf { it.isNotBlank() },
            fileId = explicitThumbFileId ?: media.fileId.takeIf { it > 0 },
        )
        TelegramMediaKind.STICKER -> {
            val isImageSticker = media.stickerFormat != TelegramStickerFormat.TGS &&
                media.stickerFormat != TelegramStickerFormat.WEBM
            if (isImageSticker) {
                TelegramReplyThumbnail(
                    path = explicitThumbPath ?: media.localPath?.takeIf { it.isNotBlank() },
                    fileId = explicitThumbFileId ?: media.fileId.takeIf { it > 0 },
                )
            } else {
                TelegramReplyThumbnail(
                    path = explicitThumbPath,
                    fileId = explicitThumbFileId,
                )
            }
        }
        TelegramMediaKind.VIDEO,
        TelegramMediaKind.ANIMATION,
        TelegramMediaKind.DOCUMENT,
        TelegramMediaKind.VOICE_NOTE,
        TelegramMediaKind.AUDIO,
        TelegramMediaKind.NONE,
        -> TelegramReplyThumbnail(
            path = explicitThumbPath,
            fileId = explicitThumbFileId,
        )
    }
}

fun TelegramChatMessage.toReplyPreview(
    quoteText: String? = null,
    downloadedPaths: Map<Int, String> = emptyMap(),
): TelegramReplyPreview {
    val cleanQuote = quoteText?.trim()?.takeIf { it.isNotEmpty() }
    val snippet = cleanQuote ?: formatReplyMediaSnippet(text = text, media = media)
    val thumb = extractReplyThumbnail(media)
    val resolvedThumbPath = thumb.path
        ?: thumb.fileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
    return TelegramReplyPreview(
        messageId = id,
        senderName = senderName,
        snippet = snippet,
        thumbnailPath = resolvedThumbPath,
        thumbnailFileId = thumb.fileId,
    )
}

