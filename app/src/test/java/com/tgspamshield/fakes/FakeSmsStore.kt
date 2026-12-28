package com.tgspamshield.fakes

import com.tgspamshield.domain.sms.IncomingSms
import com.tgspamshield.domain.sms.IncomingSmsNotifier
import com.tgspamshield.domain.sms.MmsSendResult
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeSmsStore(
    initialThreads: List<SmsThreadSummary> = emptyList(),
    initialMessages: Map<Long, List<SmsMessageRecord>> = emptyMap(),
    initialSavedContacts: Set<String> = emptySet(),
    initialDisplayNames: Map<String, String> = emptyMap(),
) : SmsStore {

    private val _cachedThreads = MutableStateFlow(initialThreads.toList())
    override val cachedThreads: StateFlow<List<SmsThreadSummary>> = _cachedThreads.asStateFlow()

    val threads: MutableList<SmsThreadSummary> = initialThreads.toMutableList()
    val messagesByThread: MutableMap<Long, MutableList<SmsMessageRecord>> =
        initialMessages.mapValues { it.value.toMutableList() }.toMutableMap()
    val savedContacts: MutableSet<String> = initialSavedContacts.toMutableSet()
    val displayNames: MutableMap<String, String> = initialDisplayNames.toMutableMap()

    val insertedIncoming: MutableList<Pair<IncomingSms, Boolean>> = mutableListOf()
    val insertedOutgoing: MutableList<Triple<String, String, Long>> = mutableListOf()
    val markedReadThreadIds: MutableList<Long> = mutableListOf()
    val deletedThreadIds: MutableList<Long> = mutableListOf()
    val deletedMessageIds: MutableList<Long> = mutableListOf()
    data class SentMmsRecord(
        val address: String,
        val mediaPath: String,
        val mimeType: String,
        val caption: String,
    )

    val sentMessages: MutableList<Pair<String, String>> = mutableListOf()
    val sentMms: MutableList<SentMmsRecord> = mutableListOf()
    val systemBlockedAdded: MutableList<String> = mutableListOf()
    val systemBlockedRemoved: MutableList<String> = mutableListOf()

    var sendSmsResult: Boolean = true
    var sendMmsResult: Boolean = true
    var nextMmsSendResult: MmsSendResult? = null
    val mmsSendResultsQueue: ArrayDeque<MmsSendResult> = ArrayDeque()
    var insertOutgoingReturnsNull: Boolean = false
    var nextThreadId: Long = 100L
    var getThreadsGate: CompletableDeferred<Unit>? = null
    private var nextMessageId: Long = 1_000L

    override suspend fun insertIncoming(sms: IncomingSms, markSeen: Boolean): Long {
        insertedIncoming += sms to markSeen
        val existing = threads.firstOrNull { it.address == sms.address }
        val threadId = existing?.threadId ?: nextThreadId++
        val msg = SmsMessageRecord(
            id = nextMessageId++,
            threadId = threadId,
            address = sms.address,
            body = sms.body,
            dateEpochMs = sms.timestampEpochMs,
            isIncoming = true,
            isRead = markSeen,
        )
        messagesByThread.getOrPut(threadId) { mutableListOf() }.add(msg)
        return threadId
    }

    override suspend fun insertOutgoing(
        address: String,
        body: String,
        timestampEpochMs: Long,
    ): Long? {
        insertedOutgoing += Triple(address, body, timestampEpochMs)
        if (insertOutgoingReturnsNull) return null
        val existing = threads.firstOrNull { it.address == address }
        val threadId = existing?.threadId ?: nextThreadId++
        val msg = SmsMessageRecord(
            id = nextMessageId++,
            threadId = threadId,
            address = address,
            body = body,
            dateEpochMs = timestampEpochMs,
            isIncoming = false,
            isRead = true,
        )
        messagesByThread.getOrPut(threadId) { mutableListOf() }.add(msg)
        if (existing == null) {
            threads.add(
                0,
                SmsThreadSummary(
                    threadId = threadId,
                    address = address,
                    displayName = displayNames[address],
                    snippet = body,
                    dateEpochMs = timestampEpochMs,
                    unreadCount = 0,
                ),
            )
            _cachedThreads.value = threads.toList()
        }
        return threadId
    }

    override suspend fun getThreads(): List<SmsThreadSummary> {
        getThreadsGate?.await()
        val snapshot = threads.toList()
        _cachedThreads.value = snapshot
        return snapshot
    }

    override suspend fun getMessagesForThread(threadId: Long): List<SmsMessageRecord> =
        messagesByThread[threadId]?.toList().orEmpty()

    override suspend fun markThreadRead(threadId: Long) {
        markedReadThreadIds += threadId
        val idx = threads.indexOfFirst { it.threadId == threadId }
        if (idx >= 0) {
            threads[idx] = threads[idx].copy(unreadCount = 0)
            _cachedThreads.value = threads.toList()
        }
    }

    override suspend fun deleteThread(threadId: Long) {
        deletedThreadIds += threadId
        threads.removeAll { it.threadId == threadId }
        messagesByThread.remove(threadId)
        _cachedThreads.value = threads.toList()
    }

    override suspend fun deleteMessage(messageId: Long): Boolean {
        deletedMessageIds += messageId
        var removed = false
        messagesByThread.values.forEach { list ->
            if (list.removeAll { it.id == messageId }) {
                removed = true
            }
        }
        return removed
    }

    override suspend fun isSavedContact(address: String): Boolean = address in savedContacts

    override suspend fun resolveDisplayName(address: String): String? = displayNames[address]

    override suspend fun addSystemBlockedNumber(address: String): Boolean {
        systemBlockedAdded += address
        return true
    }

    override suspend fun removeSystemBlockedNumber(address: String): Boolean {
        systemBlockedRemoved += address
        return true
    }

    override suspend fun sendSms(address: String, body: String): Boolean {
        sentMessages += address to body
        return sendSmsResult
    }

    override suspend fun sendMms(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String,
    ): Boolean {
        sentMms += SentMmsRecord(address, mediaPath, mimeType, caption)
        if (!sendMmsResult) return false

        recordSentMmsInFake(address, mediaPath, mimeType, caption)
        return true
    }

    override suspend fun sendMmsWithResult(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String,
    ): MmsSendResult {
        val queuedResult = if (mmsSendResultsQueue.isNotEmpty()) mmsSendResultsQueue.removeFirst() else null
        val overrideResult = queuedResult ?: nextMmsSendResult
        if (overrideResult != null) {
            sentMms += SentMmsRecord(address, mediaPath, mimeType, caption)
            if (overrideResult.success) {
                recordSentMmsInFake(address, mediaPath, mimeType, caption)
            }
            return overrideResult
        }
        return if (sendMms(address, mediaPath, mimeType, caption)) {
            MmsSendResult(true)
        } else {
            MmsSendResult(false, "Failed to send MMS.")
        }
    }

    private fun recordSentMmsInFake(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String,
    ) {
        val existing = threads.firstOrNull { it.address == address }
        val threadId = existing?.threadId ?: nextThreadId++
        val timestampEpochMs = System.currentTimeMillis()
        val msg = SmsMessageRecord(
            id = nextMessageId++,
            threadId = threadId,
            address = address,
            body = caption,
            dateEpochMs = timestampEpochMs,
            isIncoming = false,
            isRead = true,
            mediaUri = mediaPath,
            mediaMimeType = mimeType,
            isMms = true,
        )
        messagesByThread.getOrPut(threadId) { mutableListOf() }.add(msg)
        val snippet = caption.ifBlank { "[MMS]" }
        if (existing == null) {
            threads.add(
                0,
                SmsThreadSummary(
                    threadId = threadId,
                    address = address,
                    displayName = displayNames[address],
                    snippet = snippet,
                    dateEpochMs = timestampEpochMs,
                    unreadCount = 0,
                ),
            )
        } else {
            val idx = threads.indexOfFirst { it.threadId == threadId }
            if (idx >= 0) {
                threads[idx] = threads[idx].copy(
                    snippet = snippet,
                    dateEpochMs = timestampEpochMs,
                )
            }
        }
        _cachedThreads.value = threads.toList()
    }
}

class FakeIncomingSmsNotifier : IncomingSmsNotifier {
    data class Notification(
        val threadId: Long,
        val address: String,
        val displayName: String?,
        val body: String,
        val timestampEpochMs: Long,
    )

    override var activeThreadId: Long? = null
    val notifications: MutableList<Notification> = mutableListOf()
    val cancelledThreadIds: MutableList<Long> = mutableListOf()

    override fun notifyIncomingSms(
        threadId: Long,
        address: String,
        displayName: String?,
        body: String,
        timestampEpochMs: Long,
    ) {
        if (activeThreadId == threadId) return
        notifications += Notification(threadId, address, displayName, body, timestampEpochMs)
    }

    override fun cancelThreadNotification(threadId: Long) {
        cancelledThreadIds += threadId
    }
}
