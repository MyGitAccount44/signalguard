package com.tgspamshield.domain.sms

import com.tgspamshield.domain.messaging.MessageDeliveryStatus

enum class SmsMatchType { CONTAINS, REGEX }

enum class SmsAction { DELETE, MUTE, DELETE_AND_MUTE }

data class SmsFilterRule(
    val id: Long = 0L,
    val pattern: String,
    val matchType: SmsMatchType = SmsMatchType.CONTAINS,
    val action: SmsAction = SmsAction.DELETE,
    val enabled: Boolean = true,
    val createdAtEpochMs: Long = 0L,
)

data class SmsBlockedSender(
    val normalizedAddress: String,
    val displayAddress: String,
    val reason: String,
    val blockedAtEpochMs: Long,
)

data class IncomingSms(
    val address: String,
    val body: String,
    val timestampEpochMs: Long,
)

data class SmsMessageRecord(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val dateEpochMs: Long,
    val isIncoming: Boolean,
    val isRead: Boolean,
    val deliveryStatus: MessageDeliveryStatus = MessageDeliveryStatus.SENT,
    val mediaUri: String? = null,
    val mediaMimeType: String? = null,
    val isMms: Boolean = false,
)

data class SmsThreadSummary(
    val threadId: Long,
    val address: String,
    val displayName: String?,
    val snippet: String,
    val dateEpochMs: Long,
    val unreadCount: Int,
)

sealed interface SmsFilterDecision {
    data class Allow(val reason: String) : SmsFilterDecision
    data class Match(
        val action: SmsAction,
        val reason: String,
        val ruleId: Long? = null,
        val matchedPattern: String? = null,
    ) : SmsFilterDecision
}

data class MmsSendResult(
    val success: Boolean,
    val errorMessage: String? = null,
)

