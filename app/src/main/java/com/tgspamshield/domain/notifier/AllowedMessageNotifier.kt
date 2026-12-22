package com.tgspamshield.domain.notifier

data class AllowedMessageNotification(
    val chatId: Long,
    val senderUserId: Long,
    val senderDisplayName: String,
    val senderUsername: String?,
    val messageSnippet: String,
    val allowReason: String,
    val timestampEpochSec: Long,
    val chatTitle: String? = null,
    val isGroup: Boolean = false,
    val isSupergroup: Boolean = false,
    val mediaThumbnailPath: String? = null,
)

interface AllowedMessageNotifier {
    var activeChatId: Long?
        get() = null
        set(_) = Unit

    fun notifyAllowedMessage(notification: AllowedMessageNotification)

    fun cancelChatNotification(chatId: Long) = Unit
}

object NoOpAllowedMessageNotifier : AllowedMessageNotifier {
    override fun notifyAllowedMessage(notification: AllowedMessageNotification) = Unit
}
