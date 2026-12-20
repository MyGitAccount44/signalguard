package com.tgspamshield.domain.model

sealed interface IncomingEvent {
    val chatId: Long
    val messageId: Long
    val messageEpochSec: Long
}

data class PrivateMessageEvent(
    override val chatId: Long,
    override val messageId: Long,
    val senderUserId: Long,
    override val messageEpochSec: Long,
    val isOutgoing: Boolean,
    val messageText: String,
    val hasReadOutboxHistory: Boolean = false,
    val isMuted: Boolean = false,
) : IncomingEvent

data class GroupAddEvent(
    override val chatId: Long,
    override val messageId: Long,
    val inviterUserId: Long,
    val addedUserIds: List<Long>,
    val chatTitle: String,
    override val messageEpochSec: Long,
) : IncomingEvent

data class GroupMessageEvent(
    override val chatId: Long,
    override val messageId: Long,
    val senderUserId: Long,
    val chatTitle: String,
    override val messageEpochSec: Long,
    val isOutgoing: Boolean,
    val messageText: String,
    val isMuted: Boolean = false,
    val isSupergroup: Boolean = false,
    val senderName: String? = null,
) : IncomingEvent
