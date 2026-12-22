package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramLinkPreview
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReactionSender
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import org.drinkless.tdlib.TdApi

fun TdApi.User.toUserProfile(): UserProfile {
    val primaryUsername = usernames?.activeUsernames
        ?.firstOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: usernames?.editableUsername?.takeIf { it.isNotBlank() }

    val mappedType = when (type) {
        is TdApi.UserTypeRegular -> UserType.REGULAR
        is TdApi.UserTypeBot -> UserType.BOT
        is TdApi.UserTypeDeleted -> UserType.DELETED
        is TdApi.UserTypeUnknown, null -> UserType.UNKNOWN
        else -> UserType.UNKNOWN
    }

    return UserProfile(
        id = id,
        firstName = firstName.orEmpty(),
        lastName = lastName.orEmpty(),
        username = primaryUsername,
        phoneNumber = phoneNumber?.takeIf { it.isNotBlank() },
        type = mappedType,
        isContact = isContact,
        isMutualContact = isMutualContact,
        isSupport = isSupport,
    )
}

fun TdApi.ConnectionState.toDomainConnectionState(): ConnectionState? = when (this) {
    is TdApi.ConnectionStateWaitingForNetwork -> ConnectionState.WAITING_FOR_NETWORK
    is TdApi.ConnectionStateConnectingToProxy -> ConnectionState.CONNECTING_TO_PROXY
    is TdApi.ConnectionStateConnecting -> ConnectionState.CONNECTING
    is TdApi.ConnectionStateUpdating -> ConnectionState.UPDATING
    is TdApi.ConnectionStateReady -> ConnectionState.CONNECTED
    else -> null
}

fun TdApi.MessageContent?.extractMessageSnippet(): String = when (this) {
    is TdApi.MessageText -> text?.text.orEmpty()
    is TdApi.MessageAnimatedEmoji -> emoji?.takeIf { it.isNotBlank() }
        ?: animatedEmoji?.sticker?.emoji?.takeIf { it.isNotBlank() }
        .orEmpty()
    is TdApi.MessagePhoto -> caption?.text?.takeIf { it.isNotBlank() } ?: "[Media]"
    is TdApi.MessageVideo -> caption?.text?.takeIf { it.isNotBlank() } ?: "[Media]"
    is TdApi.MessageDocument -> caption?.text?.takeIf { it.isNotBlank() } ?: "[Media]"
    is TdApi.MessageAudio -> caption?.text?.takeIf { it.isNotBlank() } ?: "[Media]"
    is TdApi.MessageAnimation -> caption?.text?.takeIf { it.isNotBlank() } ?: "[Media]"
    is TdApi.MessageVoiceNote -> caption?.text?.takeIf { it.isNotBlank() } ?: "[Media]"
    else -> "[Media]"
}

fun TdApi.UserPrivacySettingRules.isContactsOnlyInvitePrivacy(): Boolean {
    val ruleArray = rules ?: return false
    val hasAllowContacts = ruleArray.any { it is TdApi.UserPrivacySettingRuleAllowContacts }
    val hasAllowAll = ruleArray.any { it is TdApi.UserPrivacySettingRuleAllowAll }
    return hasAllowContacts && !hasAllowAll
}

fun TdApi.Chat.toTelegramChatSummary(
    onlineUserIds: Set<Long> = emptySet(),
): TelegramChatSummary {
    val (kind, peerUserId) = when (val chatType = type) {
        is TdApi.ChatTypePrivate -> TelegramChatKind.PRIVATE to chatType.userId
        is TdApi.ChatTypeBasicGroup -> TelegramChatKind.BASIC_GROUP to null
        is TdApi.ChatTypeSupergroup -> {
            val mappedKind = if (chatType.isChannel) {
                TelegramChatKind.CHANNEL
            } else {
                TelegramChatKind.SUPERGROUP
            }
            mappedKind to null
        }
        else -> TelegramChatKind.PRIVATE to null
    }
    val isOnline = kind == TelegramChatKind.PRIVATE &&
        peerUserId != null &&
        peerUserId in onlineUserIds

    return TelegramChatSummary(
        chatId = id,
        title = title.orEmpty(),
        kind = kind,
        peerUserId = peerUserId,
        lastMessageText = lastMessage?.content?.extractMessageSnippet().orEmpty(),
        lastMessageEpochMs = lastMessage?.date?.toLong()?.times(1000L) ?: 0L,
        unreadCount = unreadCount,
        isArchived = positions?.any { it?.list is TdApi.ChatListArchive } == true,
        isMuted = (notificationSettings?.muteFor ?: 0) > 0,
        avatarFileId = photo?.small?.id?.takeIf { it > 0 },
        avatarLocalPath = photo?.small?.toLocalPathOrNull(),
        lastReadOutboxMessageId = lastReadOutboxMessageId,
        isOnline = isOnline,
    )
}

internal fun TdApi.File.toLocalPathOrNull(): String? =
    local?.path?.takeIf { it.isNotBlank() && local.isDownloadingCompleted }

private fun TdApi.File.isDownloadingNow(): Boolean =
    local?.isDownloadingActive == true

private fun TdApi.Photo?.selectBestPhotoSize(): TdApi.PhotoSize? {
    val validSizes = this?.sizes
        ?.filterNotNull()
        ?.filter { it.photo != null && it.photo.id > 0 }
        .orEmpty()
    val maxReasonablePixels = 1280L * 1280L
    return validSizes
        .filter { it.width.toLong() * it.height.toLong() <= maxReasonablePixels }
        .maxByOrNull { it.width.toLong() * it.height.toLong() }
        ?: validSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
}

fun TdApi.MessageContent?.extractLinkPreview(): TelegramLinkPreview? {
    val textContent = this as? TdApi.MessageText ?: return null
    val lp = textContent.linkPreview ?: return null
    val url = lp.url?.takeIf { it.isNotBlank() } ?: return null
    val thumbFile: TdApi.File? = when (val previewType = lp.type) {
        is TdApi.LinkPreviewTypePhoto -> previewType.photo.selectBestPhotoSize()?.photo
        is TdApi.LinkPreviewTypeArticle -> previewType.photo.selectBestPhotoSize()?.photo
        is TdApi.LinkPreviewTypeVideo ->
            previewType.cover.selectBestPhotoSize()?.photo
                ?: previewType.video?.thumbnail?.file?.takeIf { it.id > 0 }
        else -> null
    }
    val isVideo = lp.type is TdApi.LinkPreviewTypeVideo ||
        lp.type is TdApi.LinkPreviewTypeExternalVideo ||
        url.contains("youtube.com", ignoreCase = true) ||
        url.contains("youtu.be", ignoreCase = true) ||
        url.contains("vimeo.com", ignoreCase = true)
    return TelegramLinkPreview(
        url = url,
        siteName = lp.siteName.orEmpty(),
        title = lp.title.orEmpty(),
        description = lp.description?.text.orEmpty(),
        thumbnailFileId = thumbFile?.id?.takeIf { it > 0 },
        thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
        isVideo = isVideo,
    )
}

fun TdApi.MessageContent?.extractMediaInfo(): TelegramMediaInfo? = when (this) {
    is TdApi.MessagePhoto -> {
        val chosen = photo.selectBestPhotoSize()
        val file = chosen?.photo
        if (chosen == null || file == null || file.id <= 0) {
            null
        } else {
            TelegramMediaInfo(
                kind = TelegramMediaKind.PHOTO,
                fileId = file.id,
                localPath = file.toLocalPathOrNull(),
                isDownloading = file.isDownloadingNow(),
                width = chosen.width.takeIf { it > 0 },
                height = chosen.height.takeIf { it > 0 },
            )
        }
    }
    is TdApi.MessageVideo -> {
        val videoData = video
        val file = videoData?.video?.takeIf { it.id > 0 }
        if (videoData == null || file == null) {
            null
        } else {
            val thumbFile = videoData.thumbnail?.file?.takeIf { it.id > 0 }
            TelegramMediaInfo(
                kind = TelegramMediaKind.VIDEO,
                fileId = file.id,
                localPath = file.toLocalPathOrNull(),
                isDownloading = file.isDownloadingNow(),
                mimeType = videoData.mimeType?.takeIf { it.isNotBlank() },
                fileName = videoData.fileName?.takeIf { it.isNotBlank() },
                durationSec = videoData.duration.takeIf { it > 0 },
                width = videoData.width.takeIf { it > 0 },
                height = videoData.height.takeIf { it > 0 },
                thumbnailFileId = thumbFile?.id,
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                fileSizeBytes = file.size.takeIf { it > 0L } ?: file.expectedSize.takeIf { it > 0L },
            )
        }
    }
    is TdApi.MessageVoiceNote -> {
        val voiceData = voiceNote
        val file = voiceData?.voice?.takeIf { it.id > 0 }
        if (voiceData == null || file == null) {
            null
        } else {
            TelegramMediaInfo(
                kind = TelegramMediaKind.VOICE_NOTE,
                fileId = file.id,
                localPath = file.toLocalPathOrNull(),
                isDownloading = file.isDownloadingNow(),
                mimeType = voiceData.mimeType?.takeIf { it.isNotBlank() },
                durationSec = voiceData.duration.takeIf { it > 0 },
            )
        }
    }
    is TdApi.MessageAudio -> {
        val audioData = audio
        val file = audioData?.audio?.takeIf { it.id > 0 }
        if (audioData == null || file == null) {
            null
        } else {
            TelegramMediaInfo(
                kind = TelegramMediaKind.AUDIO,
                fileId = file.id,
                localPath = file.toLocalPathOrNull(),
                isDownloading = file.isDownloadingNow(),
                mimeType = audioData.mimeType?.takeIf { it.isNotBlank() },
                fileName = audioData.fileName?.takeIf { it.isNotBlank() },
                durationSec = audioData.duration.takeIf { it > 0 },
            )
        }
    }
    is TdApi.MessageDocument -> {
        val documentData = document
        val file = documentData?.document?.takeIf { it.id > 0 }
        if (documentData == null || file == null) {
            null
        } else {
            val fileSize = file.size.takeIf { it > 0L } ?: file.expectedSize.takeIf { it > 0L }
            TelegramMediaInfo(
                kind = TelegramMediaKind.DOCUMENT,
                fileId = file.id,
                localPath = file.toLocalPathOrNull(),
                isDownloading = file.isDownloadingNow(),
                mimeType = documentData.mimeType?.takeIf { it.isNotBlank() },
                fileName = documentData.fileName?.takeIf { it.isNotBlank() },
                fileSizeBytes = fileSize,
            )
        }
    }
    is TdApi.MessageAnimation -> {
        val animData = animation
        val file = animData?.animation?.takeIf { it.id > 0 }
        if (animData == null || file == null) {
            null
        } else {
            val thumbFile = animData.thumbnail?.file?.takeIf { it.id > 0 }
            TelegramMediaInfo(
                kind = TelegramMediaKind.ANIMATION,
                fileId = file.id,
                localPath = file.toLocalPathOrNull(),
                isDownloading = file.isDownloadingNow(),
                mimeType = animData.mimeType?.takeIf { it.isNotBlank() },
                fileName = animData.fileName?.takeIf { it.isNotBlank() },
                durationSec = animData.duration.takeIf { it > 0 },
                width = animData.width.takeIf { it > 0 },
                height = animData.height.takeIf { it > 0 },
                thumbnailFileId = thumbFile?.id,
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
            )
        }
    }
    is TdApi.MessageSticker -> sticker?.toTelegramStickerMediaInfo()
    is TdApi.MessageAnimatedEmoji -> {
        val animated = animatedEmoji
        animated?.sticker?.toTelegramStickerMediaInfo(
            overrideEmoji = emoji,
            fallbackWidth = animated.stickerWidth,
            fallbackHeight = animated.stickerHeight,
        )
    }
    else -> null
}

private fun TdApi.Sticker.toTelegramStickerMediaInfo(
    overrideEmoji: String? = null,
    fallbackWidth: Int = 0,
    fallbackHeight: Int = 0,
): TelegramMediaInfo? {
    val mappedFormat = when (format) {
        is TdApi.StickerFormatWebp -> TelegramStickerFormat.WEBP
        is TdApi.StickerFormatWebm -> TelegramStickerFormat.WEBM
        is TdApi.StickerFormatTgs -> TelegramStickerFormat.TGS
        else -> TelegramStickerFormat.WEBP
    }
    val resolvedEmoji = overrideEmoji?.takeIf { it.isNotBlank() }
        ?: emoji?.takeIf { it.isNotBlank() }
    val resolvedWidth = width.takeIf { it > 0 } ?: fallbackWidth.takeIf { it > 0 }
    val resolvedHeight = height.takeIf { it > 0 } ?: fallbackHeight.takeIf { it > 0 }
    val thumbFile = thumbnail?.file?.takeIf { it.id > 0 }
    val stickerFile = sticker?.takeIf { it.id > 0 }
    return if (mappedFormat == TelegramStickerFormat.TGS) {
        if (thumbFile == null && stickerFile == null) {
            null
        } else {
            val thumbPath = thumbFile?.toLocalPathOrNull()
            TelegramMediaInfo(
                kind = TelegramMediaKind.STICKER,
                fileId = thumbFile?.id ?: 0,
                localPath = thumbPath,
                isDownloading = thumbFile?.isDownloadingNow() ?: false,
                width = resolvedWidth,
                height = resolvedHeight,
                thumbnailFileId = thumbFile?.id,
                thumbnailLocalPath = thumbPath,
                stickerFormat = mappedFormat,
                stickerEmoji = resolvedEmoji,
            )
        }
    } else {
        if (stickerFile == null && thumbFile == null) {
            null
        } else {
            TelegramMediaInfo(
                kind = TelegramMediaKind.STICKER,
                fileId = stickerFile?.id ?: 0,
                localPath = stickerFile?.toLocalPathOrNull(),
                isDownloading = stickerFile?.isDownloadingNow() ?: false,
                width = resolvedWidth,
                height = resolvedHeight,
                thumbnailFileId = thumbFile?.id,
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                stickerFormat = mappedFormat,
                stickerEmoji = resolvedEmoji,
            )
        }
    }
}

fun TdApi.Message.isSendingPending(): Boolean =
    sendingState is TdApi.MessageSendingStatePending

internal fun TdApi.MessageReaction.toReactionEmojiOrNull(): String? {
    if (totalCount <= 0) return null
    return when (val reactionType = type) {
        is TdApi.ReactionTypeEmoji -> reactionType.emoji?.takeIf { it.isNotBlank() }
        is TdApi.ReactionTypeCustomEmoji -> "✨"
        is TdApi.ReactionTypePaid -> "⭐"
        null -> null
        else -> "✨"
    }
}

internal fun TdApi.MessageReaction.extractRecentReactorUserIds(): List<Long> =
    recentSenderIds
        ?.filterNotNull()
        ?.mapNotNull { (it as? TdApi.MessageSenderUser)?.userId?.takeIf { uid -> uid > 0L } }
        ?.distinct()
        ?.take(3)
        .orEmpty()

fun TdApi.MessageInteractionInfo?.extractReactions(
    resolveAvatarPath: (Long) -> String? = { null },
    resolveReactionSender: ((Long) -> TelegramReactionSender)? = null,
): List<TelegramReactionCount> {
    val rawReactions = this?.reactions?.reactions ?: return emptyList()
    return rawReactions.filterNotNull().mapNotNull { reaction ->
        val emoji = reaction.toReactionEmojiOrNull() ?: return@mapNotNull null
        val recentUserIds = reaction.extractRecentReactorUserIds()
        val recentReactors = if (resolveReactionSender != null) {
            recentUserIds.map(resolveReactionSender).take(3)
        } else {
            emptyList()
        }
        val avatarPaths = if (recentReactors.isNotEmpty()) {
            recentReactors
                .mapNotNull { it.avatarLocalPath?.takeIf { path -> path.isNotBlank() } }
                .take(3)
        } else {
            recentUserIds
                .mapNotNull { uid -> resolveAvatarPath(uid)?.takeIf { it.isNotBlank() } }
                .take(3)
        }
        TelegramReactionCount(
            emoji = emoji,
            count = reaction.totalCount,
            isChosen = reaction.isChosen,
            recentReactorAvatarPaths = avatarPaths,
            recentReactorUserIds = recentUserIds,
            recentReactors = recentReactors,
        )
    }
}

fun TdApi.Message.extractReactions(
    resolveAvatarPath: (Long) -> String? = { null },
    resolveReactionSender: ((Long) -> TelegramReactionSender)? = null,
): List<TelegramReactionCount> = interactionInfo.extractReactions(
    resolveAvatarPath = resolveAvatarPath,
    resolveReactionSender = resolveReactionSender,
)

private fun TdApi.Photo?.selectInlineThumbnailFile(): TdApi.File? {
    val validSizes = this?.sizes
        ?.filterNotNull()
        ?.filter { it.photo != null && it.photo.id > 0 }
        .orEmpty()
    val maxThumbPixels = 400L * 400L
    val chosen = validSizes
        .filter { it.width.toLong() * it.height.toLong() <= maxThumbPixels }
        .maxByOrNull { it.width.toLong() * it.height.toLong() }
        ?: validSizes.minByOrNull { it.width.toLong() * it.height.toLong() }
    return chosen?.photo
}

fun TdApi.InlineQueryResult.toTelegramInlineResult(queryId: Long): TelegramInlineResult? {
    return when (this) {
        is TdApi.InlineQueryResultAnimation -> {
            val resultId = id?.takeIf { it.isNotBlank() } ?: return null
            val anim = animation
            val thumb = anim?.thumbnail
            val thumbFile = thumb?.file?.takeIf { it.id > 0 }
            val mediaFile = anim?.animation?.takeIf { it.id > 0 }
            TelegramInlineResult(
                queryId = queryId,
                id = resultId,
                type = "animation",
                title = title.orEmpty(),
                description = "",
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                thumbnailFileId = thumbFile?.id?.takeIf { it > 0 },
                thumbnailIsMpeg4 = thumb?.format is TdApi.ThumbnailFormatMpeg4,
                mediaFileId = mediaFile?.id,
                mediaLocalPath = mediaFile?.toLocalPathOrNull(),
            )
        }
        is TdApi.InlineQueryResultPhoto -> {
            val resultId = id?.takeIf { it.isNotBlank() } ?: return null
            val thumbFile = photo.selectInlineThumbnailFile()
            TelegramInlineResult(
                queryId = queryId,
                id = resultId,
                type = "photo",
                title = title.orEmpty(),
                description = description.orEmpty(),
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                thumbnailFileId = thumbFile?.id?.takeIf { it > 0 },
            )
        }
        is TdApi.InlineQueryResultVideo -> {
            val resultId = id?.takeIf { it.isNotBlank() } ?: return null
            val thumbFile = video?.thumbnail?.file?.takeIf { it.id > 0 }
            TelegramInlineResult(
                queryId = queryId,
                id = resultId,
                type = "video",
                title = title.orEmpty(),
                description = description.orEmpty(),
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                thumbnailFileId = thumbFile?.id?.takeIf { it > 0 },
            )
        }
        is TdApi.InlineQueryResultArticle -> {
            val resultId = id?.takeIf { it.isNotBlank() } ?: return null
            val thumbFile = thumbnail?.file?.takeIf { it.id > 0 }
            TelegramInlineResult(
                queryId = queryId,
                id = resultId,
                type = "article",
                title = title.orEmpty(),
                description = description.orEmpty(),
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                thumbnailFileId = thumbFile?.id?.takeIf { it > 0 },
            )
        }
        is TdApi.InlineQueryResultSticker -> {
            val resultId = id?.takeIf { it.isNotBlank() } ?: return null
            val thumbFile = sticker?.thumbnail?.file?.takeIf { it.id > 0 }
                ?: sticker?.sticker?.takeIf { it.id > 0 }
            TelegramInlineResult(
                queryId = queryId,
                id = resultId,
                type = "sticker",
                title = sticker?.emoji.orEmpty(),
                description = "",
                thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
                thumbnailFileId = thumbFile?.id?.takeIf { it > 0 },
            )
        }
        else -> null
    }
}
