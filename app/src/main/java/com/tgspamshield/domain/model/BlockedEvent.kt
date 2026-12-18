package com.tgspamshield.domain.model

enum class EventType {
    STRANGER_DM,
    STRANGER_GROUP,
    SMS_SPAM,
}

enum class ActionTaken {
    BLOCKED_AND_DELETED,
    ARCHIVED_AND_MUTED,
    LEFT_GROUP,
    SHADOW_WOULD_BLOCK,
    SHADOW_WOULD_LEAVE_GROUP,
    SMS_DELETED,
    SMS_MUTED,
    SMS_DELETED_AND_MUTED,
}

data class BlockedEvent(
    val id: Long = 0L,
    val eventType: EventType,
    val chatId: Long,
    val senderUserId: Long,
    val senderDisplayName: String,
    val senderUsername: String? = null,
    val chatTitle: String? = null,
    val messageSnippet: String,
    val actionTaken: ActionTaken,
    val reason: String,
    val unblocked: Boolean = false,
    val createdAtEpochMs: Long,
)

data class AllowedUser(
    val userId: Long,
    val displayName: String,
    val username: String? = null,
    val addedAtEpochMs: Long,
)
