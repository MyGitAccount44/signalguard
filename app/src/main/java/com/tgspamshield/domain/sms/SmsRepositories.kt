package com.tgspamshield.domain.sms

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface SmsRuleRepository {
    fun observeRules(): Flow<List<SmsFilterRule>>
    suspend fun getRules(): List<SmsFilterRule>
    suspend fun upsert(rule: SmsFilterRule): Long
    suspend fun delete(ruleId: Long)
    suspend fun setEnabled(ruleId: Long, enabled: Boolean)
    fun observeBlockedSenders(): Flow<List<SmsBlockedSender>>
    suspend fun isSenderBlocked(normalizedAddress: String): Boolean
    suspend fun blockSender(sender: SmsBlockedSender)
    suspend fun unblockSender(normalizedAddress: String)
}

interface SmsStore {
    val cachedThreads: StateFlow<List<SmsThreadSummary>>
        get() = MutableStateFlow(emptyList())

    suspend fun insertIncoming(sms: IncomingSms, markSeen: Boolean): Long?
    suspend fun insertOutgoing(address: String, body: String, timestampEpochMs: Long): Long?
    suspend fun getThreads(): List<SmsThreadSummary>
    suspend fun getMessagesForThread(threadId: Long): List<SmsMessageRecord>
    suspend fun markThreadRead(threadId: Long)
    suspend fun deleteThread(threadId: Long)
    suspend fun deleteMessage(messageId: Long): Boolean
    suspend fun isSavedContact(address: String): Boolean
    suspend fun resolveDisplayName(address: String): String?
    suspend fun addSystemBlockedNumber(address: String): Boolean
    suspend fun removeSystemBlockedNumber(address: String): Boolean
    suspend fun sendSms(address: String, body: String): Boolean
    suspend fun sendMms(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String = "",
    ): Boolean = false

    suspend fun sendMmsWithResult(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String = "",
    ): MmsSendResult = if (sendMms(address, mediaPath, mimeType, caption)) {
        MmsSendResult(true)
    } else {
        MmsSendResult(false, "Failed to send MMS.")
    }
}

interface IncomingSmsNotifier {
    var activeThreadId: Long?
        get() = null
        set(_) = Unit

    fun notifyIncomingSms(threadId: Long, address: String, displayName: String?, body: String, timestampEpochMs: Long)

    fun cancelThreadNotification(threadId: Long) = Unit
}
