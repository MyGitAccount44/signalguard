package com.tgspamshield.domain.notifier

data class AllowedMessageNotification(
    val chatId: Long,
    val senderUserId: Long,
    val senderDisplayName: String,
    val senderUsername: String?,
    val messageSnippet: String,
    val allowReason: String,
    val timestampEpochSec: Long,
)

fun interface AllowedMessageNotifier {
    fun notifyAllowedMessage(notification: AllowedMessageNotification)
}

object NoOpAllowedMessageNotifier : AllowedMessageNotifier {
    override fun notifyAllowedMessage(notification: AllowedMessageNotification) = Unit
}
