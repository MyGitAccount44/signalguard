package com.tgspamshield.sms

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.BlockedNumberContract
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.tgspamshield.domain.messaging.MessageDeliveryStatus
import com.tgspamshield.domain.sms.IncomingSms
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class AndroidSmsStore(
    context: Context,
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) : SmsStore {

    private val appContext: Context = context.applicationContext

    private val _cachedThreads = MutableStateFlow<List<SmsThreadSummary>>(emptyList())
    override val cachedThreads: StateFlow<List<SmsThreadSummary>> = _cachedThreads.asStateFlow()

    private val contactNameCache = ConcurrentHashMap<String, CacheEntry<String?>>()
    private val savedContactCache = ConcurrentHashMap<String, CacheEntry<Boolean>>()

    override suspend fun insertIncoming(sms: IncomingSms, markSeen: Boolean): Long? =
        withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, sms.address)
                    put(Telephony.Sms.BODY, sms.body)
                    put(Telephony.Sms.DATE, sms.timestampEpochMs)
                    put(Telephony.Sms.DATE_SENT, sms.timestampEpochMs)
                    put(Telephony.Sms.SEEN, if (markSeen) 1 else 0)
                    put(Telephony.Sms.READ, 0)
                }
                val insertedUri = appContext.contentResolver.insert(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    values,
                ) ?: return@runCatching null

                val threadId = queryThreadId(insertedUri)
                    ?: runCatching {
                        Telephony.Threads.getOrCreateThreadId(appContext, sms.address)
                    }.getOrNull()
                val insertedId = runCatching {
                    ContentUris.parseId(insertedUri)
                }.getOrNull()?.takeIf { it >= 0L }

                threadId ?: insertedId
            }.getOrNull()
        }

    override suspend fun insertOutgoing(
        address: String,
        body: String,
        timestampEpochMs: Long,
    ): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampEpochMs)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            val insertedUri = appContext.contentResolver.insert(
                Telephony.Sms.Sent.CONTENT_URI,
                values,
            ) ?: return@runCatching null

            val threadId = queryThreadId(insertedUri)
                ?: runCatching {
                    Telephony.Threads.getOrCreateThreadId(appContext, address)
                }.getOrNull()
            val insertedId = runCatching {
                ContentUris.parseId(insertedUri)
            }.getOrNull()?.takeIf { it >= 0L }

            threadId ?: insertedId
        }.getOrNull()
    }

    override suspend fun getThreads(): List<SmsThreadSummary> = withContext(Dispatchers.IO) {
        val result = runCatching {
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.THREAD_ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
                Telephony.Sms.READ,
            )
            val threads = LinkedHashMap<Long, ThreadAccumulator>()
            appContext.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val threadIdIdx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                val addressIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                val typeIdx = cursor.getColumnIndex(Telephony.Sms.TYPE)
                val readIdx = cursor.getColumnIndex(Telephony.Sms.READ)

                while (cursor.moveToNext()) {
                    if (threadIdIdx < 0 || cursor.isNull(threadIdIdx)) continue
                    val threadId = cursor.getLong(threadIdIdx)
                    val address = if (addressIdx >= 0 && !cursor.isNull(addressIdx)) {
                        cursor.getString(addressIdx).orEmpty()
                    } else {
                        ""
                    }
                    val body = if (bodyIdx >= 0 && !cursor.isNull(bodyIdx)) {
                        cursor.getString(bodyIdx).orEmpty()
                    } else {
                        ""
                    }
                    val date = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) {
                        cursor.getLong(dateIdx)
                    } else {
                        0L
                    }
                    val type = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) {
                        cursor.getInt(typeIdx)
                    } else {
                        0
                    }
                    val read = if (readIdx >= 0 && !cursor.isNull(readIdx)) {
                        cursor.getInt(readIdx)
                    } else {
                        1
                    }
                    val isUnreadIncoming =
                        read == 0 && type == Telephony.Sms.MESSAGE_TYPE_INBOX

                    val existing = threads[threadId]
                    if (existing == null) {
                        threads[threadId] = ThreadAccumulator(
                            address = address,
                            snippet = body,
                            dateEpochMs = date,
                            unreadCount = if (isUnreadIncoming) 1 else 0,
                        )
                    } else {
                        if (date > existing.dateEpochMs) {
                            existing.address = address
                            existing.snippet = body
                            existing.dateEpochMs = date
                        }
                        if (isUnreadIncoming) {
                            existing.unreadCount++
                        }
                    }
                }
            }

            val displayNameCache = HashMap<String, String?>()
            threads.map { (threadId, acc) ->
                val displayName = displayNameCache.getOrPut(acc.address) {
                    resolveDisplayNameSync(acc.address)
                }
                SmsThreadSummary(
                    threadId = threadId,
                    address = acc.address,
                    displayName = displayName,
                    snippet = acc.snippet,
                    dateEpochMs = acc.dateEpochMs,
                    unreadCount = acc.unreadCount,
                )
            }.sortedByDescending { it.dateEpochMs }
        }.getOrDefault(emptyList())
        _cachedThreads.value = result
        result
    }

    override suspend fun getMessagesForThread(threadId: Long): List<SmsMessageRecord> =
        withContext(Dispatchers.IO) {
            runCatching {
                val projection = arrayOf(
                    Telephony.Sms._ID,
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.TYPE,
                    Telephony.Sms.READ,
                    Telephony.Sms.STATUS,
                )
                val messages = mutableListOf<SmsMessageRecord>()
                appContext.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    projection,
                    "${Telephony.Sms.THREAD_ID} = ?",
                    arrayOf(threadId.toString()),
                    "${Telephony.Sms.DATE} ASC",
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(Telephony.Sms._ID)
                    val threadIdIdx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                    val addressIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                    val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                    val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                    val typeIdx = cursor.getColumnIndex(Telephony.Sms.TYPE)
                    val readIdx = cursor.getColumnIndex(Telephony.Sms.READ)
                    val statusIdx = cursor.getColumnIndex(Telephony.Sms.STATUS)

                    while (cursor.moveToNext()) {
                        val id = if (idIdx >= 0 && !cursor.isNull(idIdx)) {
                            cursor.getLong(idIdx)
                        } else {
                            0L
                        }
                        val rowThreadId = if (threadIdIdx >= 0 && !cursor.isNull(threadIdIdx)) {
                            cursor.getLong(threadIdIdx)
                        } else {
                            threadId
                        }
                        val address = if (addressIdx >= 0 && !cursor.isNull(addressIdx)) {
                            cursor.getString(addressIdx).orEmpty()
                        } else {
                            ""
                        }
                        val body = if (bodyIdx >= 0 && !cursor.isNull(bodyIdx)) {
                            cursor.getString(bodyIdx).orEmpty()
                        } else {
                            ""
                        }
                        val date = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) {
                            cursor.getLong(dateIdx)
                        } else {
                            0L
                        }
                        val type = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) {
                            cursor.getInt(typeIdx)
                        } else {
                            Telephony.Sms.MESSAGE_TYPE_INBOX
                        }
                        val read = if (readIdx >= 0 && !cursor.isNull(readIdx)) {
                            cursor.getInt(readIdx)
                        } else {
                            1
                        }
                        val status = if (statusIdx >= 0 && !cursor.isNull(statusIdx)) {
                            cursor.getInt(statusIdx)
                        } else {
                            Telephony.Sms.STATUS_NONE
                        }
                        messages.add(
                            SmsMessageRecord(
                                id = id,
                                threadId = rowThreadId,
                                address = address,
                                body = body,
                                dateEpochMs = date,
                                isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX,
                                isRead = read != 0,
                                deliveryStatus = mapSmsDeliveryStatus(type = type, status = status),
                            ),
                        )
                    }
                }
                messages
            }.getOrDefault(emptyList())
        }

    override suspend fun markThreadRead(threadId: Long) {
        withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(Telephony.Sms.READ, 1)
                    put(Telephony.Sms.SEEN, 1)
                }
                appContext.contentResolver.update(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    values,
                    "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                    arrayOf(threadId.toString()),
                )
            }
        }
    }

    override suspend fun deleteThread(threadId: Long) {
        withContext(Dispatchers.IO) {
            runCatching {
                appContext.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms.THREAD_ID} = ?",
                    arrayOf(threadId.toString()),
                )
            }
            _cachedThreads.value = _cachedThreads.value.filterNot { it.threadId == threadId }
        }
    }

    override suspend fun deleteMessage(messageId: Long) {
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, messageId)
                appContext.contentResolver.delete(uri, null, null)
            }
        }
    }

    override suspend fun isSavedContact(address: String): Boolean = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission() || address.isBlank()) {
            return@withContext false
        }
        val now = nowEpochMs()
        val cached = savedContactCache[address]
        if (cached != null && now < cached.expiresAtMs) {
            return@withContext cached.value
        }
        val result = runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(address),
            )
            appContext.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        }.getOrDefault(false)
        savedContactCache[address] = CacheEntry(result, now + CONTACT_CACHE_TTL_MS)
        result
    }

    override suspend fun resolveDisplayName(address: String): String? = withContext(Dispatchers.IO) {
        resolveDisplayNameSync(address)
    }

    override suspend fun addSystemBlockedNumber(address: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!BlockedNumberContract.canCurrentUserBlockNumbers(appContext)) {
                    return@runCatching false
                }
                val values = ContentValues().apply {
                    put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, address)
                }
                appContext.contentResolver.insert(
                    BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                    values,
                ) != null
            }.getOrDefault(false)
        }

    override suspend fun removeSystemBlockedNumber(address: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!BlockedNumberContract.canCurrentUserBlockNumbers(appContext)) {
                    return@runCatching false
                }
                BlockedNumberContract.unblock(appContext, address) > 0
            }.getOrDefault(false)
        }

    override suspend fun sendSms(address: String, body: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    appContext.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                val manager = smsManager ?: return@runCatching false
                val parts = manager.divideMessage(body)
                manager.sendMultipartTextMessage(address, null, parts, null, null)
                true
            }.getOrDefault(false)
        }

    private fun hasReadContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

    private fun resolveDisplayNameSync(address: String): String? {
        if (!hasReadContactsPermission() || address.isBlank()) {
            return null
        }
        val now = nowEpochMs()
        val cached = contactNameCache[address]
        if (cached != null && now < cached.expiresAtMs) {
            return cached.value
        }
        val result = runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(address),
            )
            appContext.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        cursor.getString(idx)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        }.getOrNull()
        contactNameCache[address] = CacheEntry(result, now + CONTACT_CACHE_TTL_MS)
        return result
    }

    private fun queryThreadId(messageUri: Uri): Long? = runCatching {
        appContext.contentResolver.query(
            messageUri,
            arrayOf(Telephony.Sms.THREAD_ID),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private data class CacheEntry<T>(
        val value: T,
        val expiresAtMs: Long,
    )

    private data class ThreadAccumulator(
        var address: String,
        var snippet: String,
        var dateEpochMs: Long,
        var unreadCount: Int,
    )

    private companion object {
        private const val CONTACT_CACHE_TTL_MS = 5 * 60 * 1000L
    }
}

internal fun mapSmsDeliveryStatus(type: Int, status: Int): MessageDeliveryStatus = when {
    status == Telephony.Sms.STATUS_COMPLETE -> MessageDeliveryStatus.READ
    type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED ->
        MessageDeliveryStatus.SENDING
    else -> MessageDeliveryStatus.SENT
}
