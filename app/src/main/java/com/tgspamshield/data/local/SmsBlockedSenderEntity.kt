package com.tgspamshield.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.tgspamshield.domain.sms.SmsBlockedSender

@Entity(tableName = "sms_blocked_senders")
data class SmsBlockedSenderEntity(
    @PrimaryKey
    val normalizedAddress: String,
    val displayAddress: String,
    val reason: String,
    val blockedAtEpochMs: Long,
)

fun SmsBlockedSender.toEntity(): SmsBlockedSenderEntity = SmsBlockedSenderEntity(
    normalizedAddress = normalizedAddress,
    displayAddress = displayAddress,
    reason = reason,
    blockedAtEpochMs = blockedAtEpochMs,
)

fun SmsBlockedSenderEntity.toDomain(): SmsBlockedSender = SmsBlockedSender(
    normalizedAddress = normalizedAddress,
    displayAddress = displayAddress,
    reason = reason,
    blockedAtEpochMs = blockedAtEpochMs,
)
