package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatActionType
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramLinkPreview
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReactionSender
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.messaging.VoiceWaveformCodec
import com.tgspamshield.domain.messaging.formatInboxMediaLabel
import com.tgspamshield.domain.messaging.formatNotificationMediaText
import com.tgspamshield.domain.messaging.formatReplyMediaSnippet
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import java.util.Base64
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

fun TdApi.MessageContent?.isServiceMessageContent(): Boolean = when (this) {
    is TdApi.MessagePinMessage,
    is TdApi.MessageChatChangeTitle,
    is TdApi.MessageChatAddMembers,
    is TdApi.MessageChatDeleteMember,
    -> true
    else -> false
}

fun TdApi.MessageContent?.extractMessageSnippet(
    isOutgoing: Boolean = false,
    senderName: String = "",
): String = when (this) {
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
    is TdApi.MessagePinMessage -> if (isOutgoing) {
        "You pinned a message"
    } else {
        "${senderName.trim().ifBlank { "Someone" }} pinned a message"
    }
    is TdApi.MessageChatChangeTitle -> {
        val cleanTitle = title.orEmpty()
        if (cleanTitle.isNotBlank()) "Chat title changed to \"$cleanTitle\"" else "Chat title changed"
    }
    is TdApi.MessageChatAddMembers -> "Joined the chat"
    is TdApi.MessageChatDeleteMember -> "Left the chat"
    else -> "[Media]"
}

fun TdApi.MessageContent?.extractReplySnippet(): String = when (this) {
    null -> ""
    is TdApi.MessageText -> text?.text.orEmpty()
    is TdApi.MessageAnimatedEmoji -> emoji?.takeIf { it.isNotBlank() }
        ?: animatedEmoji?.sticker?.emoji?.takeIf { it.isNotBlank() }
        .orEmpty()
    is TdApi.MessagePhoto -> formatReplyMediaSnippet(
        text = caption?.text.orEmpty(),
        media = TelegramMediaInfo(kind = TelegramMediaKind.PHOTO, fileId = 0),
    )
    is TdApi.MessageAnimation -> formatReplyMediaSnippet(
        text = caption?.text.orEmpty(),
        media = TelegramMediaInfo(kind = TelegramMediaKind.ANIMATION, fileId = 0),
    )
    is TdApi.MessageVideo -> formatReplyMediaSnippet(
        text = caption?.text.orEmpty(),
        media = TelegramMediaInfo(kind = TelegramMediaKind.VIDEO, fileId = 0),
    )
    is TdApi.MessageSticker -> formatReplyMediaSnippet(
        text = "",
        media = TelegramMediaInfo(
            kind = TelegramMediaKind.STICKER,
            fileId = 0,
            stickerEmoji = sticker?.emoji,
        ),
    )
    is TdApi.MessageDocument -> formatReplyMediaSnippet(
        text = caption?.text.orEmpty(),
        media = TelegramMediaInfo(
            kind = TelegramMediaKind.DOCUMENT,
            fileId = 0,
            fileName = document?.fileName,
        ),
    )
    is TdApi.MessageVoiceNote -> formatReplyMediaSnippet(
        text = caption?.text.orEmpty(),
        media = TelegramMediaInfo(kind = TelegramMediaKind.VOICE_NOTE, fileId = 0),
    )
    is TdApi.MessageAudio -> formatReplyMediaSnippet(
        text = caption?.text.orEmpty(),
        media = TelegramMediaInfo(
            kind = TelegramMediaKind.AUDIO,
            fileId = 0,
            fileName = audio?.fileName,
        ),
    )
    else -> extractInboxPreviewLabel()
}

fun TdApi.MessageContent?.extractInboxPreviewLabel(): String = when (this) {
    null -> ""
    is TdApi.MessageText -> text?.text.orEmpty()
    is TdApi.MessagePhoto -> formatInboxMediaLabel(
        kind = TelegramMediaKind.PHOTO,
        caption = caption?.text,
    )
    is TdApi.MessageAnimation -> formatInboxMediaLabel(
        kind = TelegramMediaKind.ANIMATION,
        caption = caption?.text,
    )
    is TdApi.MessageVideo -> formatInboxMediaLabel(
        kind = TelegramMediaKind.VIDEO,
        caption = caption?.text,
    )
    is TdApi.MessageSticker -> formatInboxMediaLabel(
        kind = TelegramMediaKind.STICKER,
        stickerEmoji = sticker?.emoji,
    )
    is TdApi.MessageAnimatedEmoji -> emoji?.takeIf { it.isNotBlank() }
        ?: animatedEmoji?.sticker?.emoji?.takeIf { it.isNotBlank() }
        ?: "👍"
    is TdApi.MessageDocument -> formatInboxMediaLabel(
        kind = TelegramMediaKind.DOCUMENT,
        fileName = document?.fileName,
    )
    is TdApi.MessageVoiceNote -> formatInboxMediaLabel(kind = TelegramMediaKind.VOICE_NOTE)
    is TdApi.MessageAudio -> formatInboxMediaLabel(kind = TelegramMediaKind.AUDIO)
    is TdApi.MessageVideoNote -> "Video message"
    is TdApi.MessageLocation, is TdApi.MessageVenue -> "Location"
    is TdApi.MessageContact -> "Contact"
    is TdApi.MessagePoll -> poll?.question?.text?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { "Poll · $it" }
        ?: "Poll"
    is TdApi.MessagePinMessage -> "Pinned a message"
    is TdApi.MessageChatChangeTitle -> {
        val cleanTitle = title.orEmpty()
        if (cleanTitle.isNotBlank()) "Chat title changed to \"$cleanTitle\"" else "Chat title changed"
    }
    is TdApi.MessageChatAddMembers -> "Joined the chat"
    is TdApi.MessageChatDeleteMember -> "Left the chat"
    else -> "Message"
}

fun TdApi.MessageContent?.extractNotificationMessageText(): String = when (this) {
    null -> ""
    is TdApi.MessageText -> text?.text.orEmpty()
    is TdApi.MessagePhoto -> formatNotificationMediaText(
        kind = TelegramMediaKind.PHOTO,
        caption = caption?.text,
    )
    is TdApi.MessageAnimation -> formatNotificationMediaText(
        kind = TelegramMediaKind.ANIMATION,
        caption = caption?.text,
    )
    is TdApi.MessageVideo -> formatNotificationMediaText(
        kind = TelegramMediaKind.VIDEO,
        caption = caption?.text,
    )
    is TdApi.MessageSticker -> formatNotificationMediaText(
        kind = TelegramMediaKind.STICKER,
        stickerEmoji = sticker?.emoji,
    )
    is TdApi.MessageAnimatedEmoji -> emoji?.takeIf { it.isNotBlank() }
        ?: animatedEmoji?.sticker?.emoji?.takeIf { it.isNotBlank() }
        ?: "👍"
    is TdApi.MessageDocument -> formatNotificationMediaText(
        kind = TelegramMediaKind.DOCUMENT,
        caption = caption?.text,
        fileName = document?.fileName,
    )
    is TdApi.MessageVoiceNote -> formatNotificationMediaText(
        kind = TelegramMediaKind.VOICE_NOTE,
        caption = caption?.text,
    )
    is TdApi.MessageAudio -> formatNotificationMediaText(
        kind = TelegramMediaKind.AUDIO,
        caption = caption?.text,
    )
    is TdApi.MessageVideoNote -> "🎥 Video message"
    is TdApi.MessageLocation, is TdApi.MessageVenue -> "📍 Location"
    is TdApi.MessageContact -> "👤 Contact"
    is TdApi.MessagePoll -> poll?.question?.text?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { "📊 Poll · $it" }
        ?: "📊 Poll"
    is TdApi.MessagePinMessage -> "📌 Pinned a message"
    is TdApi.MessageChatChangeTitle -> {
        val cleanTitle = title.orEmpty()
        if (cleanTitle.isNotBlank()) "Chat title changed to \"$cleanTitle\"" else "Chat title changed"
    }
    is TdApi.MessageChatAddMembers -> "Joined the chat"
    is TdApi.MessageChatDeleteMember -> "Left the chat"
    else -> "📎 Attachment"
}

fun TdApi.MessageContent?.isInboxMediaContent(): Boolean = when (this) {
    null,
    is TdApi.MessageText,
    is TdApi.MessageAnimatedEmoji,
    is TdApi.MessagePinMessage,
    is TdApi.MessageChatChangeTitle,
    is TdApi.MessageChatAddMembers,
    is TdApi.MessageChatDeleteMember,
    -> false
    else -> true
}

fun TdApi.MessageContent?.extractPreviewThumbnail(): Pair<Int?, String?> = when (this) {
    is TdApi.MessagePhoto -> {
        val validSizes = photo?.sizes
            ?.filterNotNull()
            ?.filter { it.photo != null && it.photo.id > 0 }
            .orEmpty()
        val localPreferred = validSizes
            .filter { it.photo.toLocalPathOrNull() != null }
            .let { locals ->
                locals.filter { it.width.toLong() * it.height.toLong() <= 400L * 400L }
                    .maxByOrNull { it.width.toLong() * it.height.toLong() }
                    ?: locals.minByOrNull { it.width.toLong() * it.height.toLong() }
            }
        val chosenFile = localPreferred?.photo ?: photo.selectInlineThumbnailFile()
        chosenFile?.id?.takeIf { it > 0 } to chosenFile?.toLocalPathOrNull()
    }
    is TdApi.MessageAnimation -> {
        val thumbFile = animation?.thumbnail?.file?.takeIf { it.id > 0 }
        thumbFile?.id to thumbFile?.toLocalPathOrNull()
    }
    is TdApi.MessageVideo -> {
        val thumbFile = video?.thumbnail?.file?.takeIf { it.id > 0 }
        thumbFile?.id to thumbFile?.toLocalPathOrNull()
    }
    is TdApi.MessageSticker -> {
        val s = sticker
        val thumbFile = s?.thumbnail?.file?.takeIf { it.id > 0 }
            ?: s?.sticker?.takeIf {
                it.id > 0 &&
                    s.format !is TdApi.StickerFormatTgs &&
                    s.format !is TdApi.StickerFormatWebm
            }
        thumbFile?.id to thumbFile?.toLocalPathOrNull()
    }
    is TdApi.MessageVideoNote -> {
        val thumbFile = videoNote?.thumbnail?.file?.takeIf { it.id > 0 }
        thumbFile?.id to thumbFile?.toLocalPathOrNull()
    }
    else -> null to null
}

fun TdApi.UserPrivacySettingRules.isContactsOnlyInvitePrivacy(): Boolean {
    val ruleArray = rules ?: return false
    val hasAllowContacts = ruleArray.any { it is TdApi.UserPrivacySettingRuleAllowContacts }
    val hasAllowAll = ruleArray.any { it is TdApi.UserPrivacySettingRuleAllowAll }
    return hasAllowContacts && !hasAllowAll
}

fun TdApi.Chat.toTelegramChatSummary(
    onlineUserIds: Set<Long> = emptySet(),
    memberCount: Int? = null,
    isBot: Boolean = false,
    resolveSenderName: (TdApi.Message) -> String? = { null },
    resolveDownloadedFilePath: (Int) -> String? = { null },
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
    val isOnline = !isBot &&
        kind == TelegramChatKind.PRIVATE &&
        peerUserId != null &&
        peerUserId in onlineUserIds
    val lastMsg = lastMessage
    val lastContent = lastMsg?.content
    val (thumbFileId, directThumbPath) = lastContent.extractPreviewThumbnail()
    val resolvedThumbPath = directThumbPath
        ?: thumbFileId?.let(resolveDownloadedFilePath)?.takeIf { it.isNotBlank() }
    val senderName = if (kind == TelegramChatKind.BASIC_GROUP || kind == TelegramChatKind.SUPERGROUP) {
        lastMsg?.let(resolveSenderName)?.trim()?.takeIf { it.isNotEmpty() }
    } else {
        null
    }

    return TelegramChatSummary(
        chatId = id,
        title = title.orEmpty(),
        kind = kind,
        peerUserId = peerUserId,
        lastMessageText = lastContent.extractInboxPreviewLabel(),
        lastMessageEpochMs = lastMsg?.date?.toLong()?.times(1000L) ?: 0L,
        unreadCount = unreadCount,
        isArchived = positions?.any { it?.list is TdApi.ChatListArchive } == true,
        isMuted = (notificationSettings?.muteFor ?: 0) > 0,
        avatarFileId = photo?.small?.id?.takeIf { it > 0 },
        avatarLocalPath = photo?.small?.toLocalPathOrNull(),
        lastReadOutboxMessageId = lastReadOutboxMessageId,
        isOnline = isOnline,
        lastMessageSenderName = senderName,
        lastMessageThumbnailPath = resolvedThumbPath,
        lastMessageThumbnailFileId = thumbFileId,
        lastMessageIsMedia = lastContent.isInboxMediaContent(),
        memberCount = memberCount?.takeIf { it > 0 },
        isBot = isBot,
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
                waveformBars = voiceData.waveform
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { VoiceWaveformCodec.decodeTdLibWaveform(it) }
                    .orEmpty(),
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

fun TdApi.StickerFormat?.toTelegramStickerFormat(): TelegramStickerFormat = when (this) {
    is TdApi.StickerFormatWebp -> TelegramStickerFormat.WEBP
    is TdApi.StickerFormatWebm -> TelegramStickerFormat.WEBM
    is TdApi.StickerFormatTgs -> TelegramStickerFormat.TGS
    else -> TelegramStickerFormat.WEBP
}

fun TdApi.Sticker.toTelegramStickerItem(overrideSetId: Long = 0L): TelegramStickerItem? {
    val stickerFile = sticker?.takeIf { it.id > 0 } ?: return null
    val thumbFile = thumbnail?.file?.takeIf { it.id > 0 }
    return TelegramStickerItem(
        stickerFileId = stickerFile.id,
        thumbnailFileId = thumbFile?.id,
        localPath = stickerFile.toLocalPathOrNull(),
        thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
        emoji = emoji.orEmpty(),
        width = width.takeIf { it > 0 } ?: 512,
        height = height.takeIf { it > 0 } ?: 512,
        format = format.toTelegramStickerFormat(),
        setId = setId.takeIf { it != 0L } ?: overrideSetId,
    )
}

fun TdApi.StickerSetInfo.toTelegramStickerPackSummary(): TelegramStickerPackSummary {
    val thumbFile = thumbnail?.file?.takeIf { it.id > 0 }
    val mappedCovers = covers?.filterNotNull()?.mapNotNull { it.toTelegramStickerItem(overrideSetId = id) }.orEmpty()
    val firstCover = mappedCovers.firstOrNull()
    val coverFileId = firstCover?.let { cover ->
        if (cover.format == TelegramStickerFormat.TGS || cover.format == TelegramStickerFormat.WEBM) {
            cover.thumbnailFileId ?: cover.stickerFileId
        } else {
            cover.thumbnailFileId ?: cover.stickerFileId
        }
    }
    val coverPath = firstCover?.let { cover ->
        if (cover.format == TelegramStickerFormat.TGS) {
            cover.thumbnailLocalPath
        } else {
            cover.thumbnailLocalPath ?: cover.localPath
        }
    }
    return TelegramStickerPackSummary(
        setId = id,
        title = title.orEmpty(),
        name = name.orEmpty(),
        thumbnailFileId = thumbFile?.id,
        thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
        coverStickerFileId = coverFileId,
        coverLocalPath = coverPath,
        stickers = mappedCovers,
    )
}

fun TdApi.StickerSet.toTelegramStickerPackSummary(): TelegramStickerPackSummary {
    val thumbFile = thumbnail?.file?.takeIf { it.id > 0 }
    val mappedStickers = stickers
        ?.filterNotNull()
        ?.mapNotNull { it.toTelegramStickerItem(overrideSetId = id) }
        .orEmpty()
    val firstSticker = mappedStickers.firstOrNull()
    val coverFileId = firstSticker?.let { cover ->
        cover.thumbnailFileId ?: cover.stickerFileId
    }
    val coverPath = firstSticker?.let { cover ->
        if (cover.format == TelegramStickerFormat.TGS) {
            cover.thumbnailLocalPath
        } else {
            cover.thumbnailLocalPath ?: cover.localPath
        }
    }
    return TelegramStickerPackSummary(
        setId = id,
        title = title.orEmpty(),
        name = name.orEmpty(),
        thumbnailFileId = thumbFile?.id,
        thumbnailLocalPath = thumbFile?.toLocalPathOrNull(),
        coverStickerFileId = coverFileId,
        coverLocalPath = coverPath,
        stickers = mappedStickers,
    )
}

private fun TdApi.Sticker.toTelegramStickerMediaInfo(
    overrideEmoji: String? = null,
    fallbackWidth: Int = 0,
    fallbackHeight: Int = 0,
): TelegramMediaInfo? {
    val mappedFormat = format.toTelegramStickerFormat()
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

fun TdApi.Message.isEditedMessage(): Boolean =
    editDate > 0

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

private fun TdApi.InlineKeyboardButtonType?.toInlineButtonType(): TelegramInlineButtonType = when (this) {
    is TdApi.InlineKeyboardButtonTypeCallback -> TelegramInlineButtonType.Callback(
        dataBase64 = Base64.getEncoder().encodeToString(data ?: ByteArray(0)),
    )
    is TdApi.InlineKeyboardButtonTypeUrl -> TelegramInlineButtonType.Url(url = url.orEmpty())
    is TdApi.InlineKeyboardButtonTypeCopyText -> TelegramInlineButtonType.CopyText(text = text.orEmpty())
    is TdApi.InlineKeyboardButtonTypeWebApp -> TelegramInlineButtonType.WebApp(url = url.orEmpty())
    is TdApi.InlineKeyboardButtonTypeSwitchInline -> TelegramInlineButtonType.SwitchInline(
        query = query.orEmpty(),
        inCurrentChat = targetChat is TdApi.TargetChatCurrent,
    )
    else -> TelegramInlineButtonType.Unsupported
}

fun TdApi.ReplyMarkup?.extractInlineKeyboard(): List<List<TelegramInlineKeyboardButton>> {
    val markup = this as? TdApi.ReplyMarkupInlineKeyboard ?: return emptyList()
    return markup.rows
        ?.filterNotNull()
        ?.mapNotNull { row ->
            val buttons = row.filterNotNull().mapNotNull { button ->
                val text = button.text ?: return@mapNotNull null
                TelegramInlineKeyboardButton(
                    text = text,
                    type = button.type.toInlineButtonType(),
                )
            }
            buttons.takeIf { it.isNotEmpty() }
        }
        .orEmpty()
}

fun TdApi.ReplyMarkup?.extractReplyKeyboard(): TelegramReplyKeyboard? {
    val markup = this as? TdApi.ReplyMarkupShowKeyboard ?: return null
    val mappedRows = markup.rows
        ?.filterNotNull()
        ?.mapNotNull { row ->
            val labels = row.filterNotNull()
                .mapNotNull { button -> button.text?.takeIf { it.isNotEmpty() } }
            labels.takeIf { it.isNotEmpty() }
        }
        .orEmpty()
    if (mappedRows.isEmpty()) return null
    return TelegramReplyKeyboard(
        rows = mappedRows,
        isOneTime = markup.oneTime,
        placeholder = markup.inputFieldPlaceholder?.takeIf { it.isNotBlank() },
    )
}

fun TdApi.ReplyMarkup?.isRemoveReplyKeyboard(): Boolean =
    this is TdApi.ReplyMarkupRemoveKeyboard

fun TdApi.CallbackQueryAnswer.toTelegramCallbackAnswer(): TelegramCallbackAnswer =
    TelegramCallbackAnswer(
        text = text.orEmpty(),
        showAlert = showAlert,
        url = url.orEmpty(),
    )

fun TdApi.UserStatus?.toTelegramUserPresence(): TelegramUserPresence = when (this) {
    is TdApi.UserStatusOnline -> TelegramUserPresence.Online
    is TdApi.UserStatusOffline -> TelegramUserPresence.Offline(wasOnlineEpochSec = wasOnline)
    is TdApi.UserStatusRecently -> TelegramUserPresence.Recently
    is TdApi.UserStatusLastWeek -> TelegramUserPresence.LastWeek
    is TdApi.UserStatusLastMonth -> TelegramUserPresence.LastMonth
    is TdApi.UserStatusEmpty, null -> TelegramUserPresence.Unknown
    else -> TelegramUserPresence.Unknown
}

fun TdApi.ChatAction?.toTelegramChatActionType(): TelegramChatActionType? = when (this) {
    is TdApi.ChatActionTyping -> TelegramChatActionType.TYPING
    is TdApi.ChatActionRecordingVoiceNote -> TelegramChatActionType.RECORDING_VOICE
    is TdApi.ChatActionUploadingPhoto -> TelegramChatActionType.UPLOADING_PHOTO
    is TdApi.ChatActionUploadingVideo -> TelegramChatActionType.UPLOADING_VIDEO
    is TdApi.ChatActionChoosingSticker -> TelegramChatActionType.CHOOSING_STICKER
    else -> null
}
