package com.tgspamshield.data.telegram

import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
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

fun TdApi.Chat.toTelegramChatSummary(): TelegramChatSummary {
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

    return TelegramChatSummary(
        chatId = id,
        title = title.orEmpty(),
        kind = kind,
        peerUserId = peerUserId,
        lastMessageText = lastMessage?.content?.extractMessageSnippet().orEmpty(),
        lastMessageEpochMs = lastMessage?.date?.toLong()?.times(1000L) ?: 0L,
        unreadCount = unreadCount,
        isArchived = positions?.any { it?.list is TdApi.ChatListArchive } == true,
    )
}
