package com.tgspamshield.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType

@Entity(
    tableName = "blocked_events",
    indices = [Index(value = ["createdAtEpochMs"])]
)
data class BlockedEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val eventType: String,
    val chatId: Long,
    val senderUserId: Long,
    val senderDisplayName: String,
    val senderUsername: String? = null,
    val chatTitle: String? = null,
    val messageSnippet: String,
    val actionTaken: String,
    val reason: String,
    val unblocked: Boolean = false,
    val createdAtEpochMs: Long,
)

fun BlockedEvent.toEntity(): BlockedEventEntity = BlockedEventEntity(
    id = id,
    eventType = eventType.name,
    chatId = chatId,
    senderUserId = senderUserId,
    senderDisplayName = senderDisplayName,
    senderUsername = senderUsername,
    chatTitle = chatTitle,
    messageSnippet = messageSnippet,
    actionTaken = actionTaken.name,
    reason = reason,
    unblocked = unblocked,
    createdAtEpochMs = createdAtEpochMs,
)

fun BlockedEventEntity.toDomain(): BlockedEvent {
    val resolvedEventType = EventType.entries.firstOrNull { it.name == eventType } ?: EventType.STRANGER_DM
    val resolvedAction = ActionTaken.entries.firstOrNull { it.name == actionTaken }
        ?: if (actionTaken == "SHADOW_LOGGED" && resolvedEventType == EventType.STRANGER_GROUP) {
            ActionTaken.SHADOW_WOULD_LEAVE_GROUP
        } else {
            ActionTaken.SHADOW_WOULD_BLOCK
        }

    return BlockedEvent(
        id = id,
        eventType = resolvedEventType,
        chatId = chatId,
        senderUserId = senderUserId,
        senderDisplayName = senderDisplayName,
        senderUsername = senderUsername,
        chatTitle = chatTitle,
        messageSnippet = messageSnippet,
        actionTaken = resolvedAction,
        reason = reason,
        unblocked = unblocked,
        createdAtEpochMs = createdAtEpochMs,
    )
}
