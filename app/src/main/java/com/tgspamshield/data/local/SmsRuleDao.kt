package com.tgspamshield.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SmsRuleDao {
    @Query("SELECT * FROM sms_filter_rules ORDER BY id ASC")
    fun observeRules(): Flow<List<SmsFilterRuleEntity>>

    @Query("SELECT * FROM sms_filter_rules ORDER BY id ASC")
    suspend fun getRules(): List<SmsFilterRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(entity: SmsFilterRuleEntity): Long

    @Query("DELETE FROM sms_filter_rules WHERE id = :ruleId")
    suspend fun deleteRule(ruleId: Long)

    @Query("UPDATE sms_filter_rules SET enabled = :enabled WHERE id = :ruleId")
    suspend fun setRuleEnabled(ruleId: Long, enabled: Boolean)

    @Query("SELECT * FROM sms_blocked_senders ORDER BY blockedAtEpochMs DESC")
    fun observeBlockedSenders(): Flow<List<SmsBlockedSenderEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM sms_blocked_senders WHERE normalizedAddress = :normalizedAddress)")
    suspend fun isSenderBlocked(normalizedAddress: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun blockSender(entity: SmsBlockedSenderEntity)

    @Query("DELETE FROM sms_blocked_senders WHERE normalizedAddress = :normalizedAddress")
    suspend fun unblockSender(normalizedAddress: String)
}
