package com.tgspamshield.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType

@Entity(tableName = "sms_filter_rules")
data class SmsFilterRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val pattern: String,
    val matchType: String,
    val action: String,
    val enabled: Boolean = true,
    val createdAtEpochMs: Long,
)

fun SmsFilterRule.toEntity(): SmsFilterRuleEntity = SmsFilterRuleEntity(
    id = id,
    pattern = pattern,
    matchType = matchType.name,
    action = action.name,
    enabled = enabled,
    createdAtEpochMs = createdAtEpochMs,
)

fun SmsFilterRuleEntity.toDomain(): SmsFilterRule = SmsFilterRule(
    id = id,
    pattern = pattern,
    matchType = SmsMatchType.entries.firstOrNull { it.name == matchType } ?: SmsMatchType.CONTAINS,
    action = SmsAction.entries.firstOrNull { it.name == action } ?: SmsAction.DELETE,
    enabled = enabled,
    createdAtEpochMs = createdAtEpochMs,
)
