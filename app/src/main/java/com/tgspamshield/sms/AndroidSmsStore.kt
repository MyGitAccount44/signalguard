package com.tgspamshield.sms

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.tgspamshield.domain.messaging.MessageDeliveryStatus
import com.tgspamshield.domain.sms.GifCompressor
import com.tgspamshield.domain.sms.IncomingSms
import com.tgspamshield.domain.sms.MmsPduEncoder
import com.tgspamshield.domain.sms.MmsSendResult
import com.tgspamshield.domain.sms.SmsAddressNormalizer
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

class AndroidSmsStore(
    context: Context,
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
    private val mmsSendTimeoutMs: Long = DEFAULT_MMS_SEND_TIMEOUT_MS,
    private val awaitMmsSent: suspend (String, CompletableDeferred<MmsSentOutcome>) -> MmsSentOutcome? = { _, deferred ->
        withTimeoutOrNull(mmsSendTimeoutMs) { deferred.await() }
    },
    private val carrierConfigProvider: (SmsManager) -> Bundle? = { manager ->
        runCatching { manager.carrierConfigValues }.getOrNull()
    },
) : SmsStore {

    private val appContext: Context = context.applicationContext

    private val _cachedThreads = MutableStateFlow<List<SmsThreadSummary>>(emptyList())
    override val cachedThreads: StateFlow<List<SmsThreadSummary>> = _cachedThreads.asStateFlow()

    private val contactNameCache = ConcurrentHashMap<String, CacheEntry<String?>>()
    private val savedContactCache = ConcurrentHashMap<String, CacheEntry<Boolean>>()
    private val sentMmsCache = CopyOnWriteArrayList<CachedSentMms>()
    private val nextCachedMmsId = AtomicLong(-1L)
    private val nextPendingIntentRequestCode = AtomicInteger(1)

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
            val threads = LinkedHashMap<Long, ThreadAccumulator>()
            val smsProjection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.THREAD_ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
                Telephony.Sms.READ,
            )
            runCatching {
                appContext.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    smsProjection,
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
            }

            val mmsProjection = arrayOf(
                MMS_COL_ID,
                MMS_COL_THREAD_ID,
                MMS_COL_DATE,
                MMS_COL_MSG_BOX,
                MMS_COL_READ,
            )
            runCatching {
                appContext.contentResolver.query(
                    MMS_CONTENT_URI,
                    mmsProjection,
                    null,
                    null,
                    "$MMS_COL_DATE DESC",
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(MMS_COL_ID)
                    val threadIdIdx = cursor.getColumnIndex(MMS_COL_THREAD_ID)
                    val dateIdx = cursor.getColumnIndex(MMS_COL_DATE)
                    val msgBoxIdx = cursor.getColumnIndex(MMS_COL_MSG_BOX)
                    val readIdx = cursor.getColumnIndex(MMS_COL_READ)

                    while (cursor.moveToNext()) {
                        if (threadIdIdx < 0 || cursor.isNull(threadIdIdx)) continue
                        val threadId = cursor.getLong(threadIdIdx)
                        val mmsId = if (idIdx >= 0 && !cursor.isNull(idIdx)) {
                            cursor.getLong(idIdx)
                        } else {
                            -1L
                        }
                        val rawDate = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) {
                            cursor.getLong(dateIdx)
                        } else {
                            0L
                        }
                        val dateEpochMs = normalizeMmsDateEpochMs(rawDate)
                        val msgBox = if (msgBoxIdx >= 0 && !cursor.isNull(msgBoxIdx)) {
                            cursor.getInt(msgBoxIdx)
                        } else {
                            Telephony.Mms.MESSAGE_BOX_INBOX
                        }
                        val read = if (readIdx >= 0 && !cursor.isNull(readIdx)) {
                            cursor.getInt(readIdx)
                        } else {
                            1
                        }
                        val isUnreadIncoming =
                            read == 0 && msgBox == Telephony.Mms.MESSAGE_BOX_INBOX

                        val existing = threads[threadId]
                        if (existing == null) {
                            val partsContent = if (mmsId >= 0L) {
                                readMmsParts(mmsId)
                            } else {
                                MmsPartsContent(body = "", mediaUri = null, mediaMimeType = null)
                            }
                            val mmsAddress = if (mmsId >= 0L) {
                                queryMmsAddress(mmsId).orEmpty()
                            } else {
                                ""
                            }
                            threads[threadId] = ThreadAccumulator(
                                address = mmsAddress,
                                snippet = formatMmsSnippet(
                                    mimeType = partsContent.mediaMimeType,
                                    caption = partsContent.body,
                                    mediaUri = partsContent.mediaUri,
                                ),
                                dateEpochMs = dateEpochMs,
                                unreadCount = if (isUnreadIncoming) 1 else 0,
                            )
                        } else {
                            if (dateEpochMs > existing.dateEpochMs) {
                                val partsContent = if (mmsId >= 0L) {
                                    readMmsParts(mmsId)
                                } else {
                                    MmsPartsContent(body = "", mediaUri = null, mediaMimeType = null)
                                }
                                val mmsAddress = if (mmsId >= 0L) queryMmsAddress(mmsId) else null
                                if (!mmsAddress.isNullOrBlank()) {
                                    existing.address = mmsAddress
                                }
                                existing.snippet = formatMmsSnippet(
                                    mimeType = partsContent.mediaMimeType,
                                    caption = partsContent.body,
                                    mediaUri = partsContent.mediaUri,
                                )
                                existing.dateEpochMs = dateEpochMs
                            } else if (existing.address.isBlank() && mmsId >= 0L) {
                                val mmsAddress = queryMmsAddress(mmsId)
                                if (!mmsAddress.isNullOrBlank()) {
                                    existing.address = mmsAddress
                                }
                            }
                            if (isUnreadIncoming) {
                                existing.unreadCount++
                            }
                        }
                    }
                }
            }

            for (entry in sentMmsCache) {
                val msg = entry.record
                val cachedSnippet = formatMmsSnippet(
                    mimeType = msg.mediaMimeType,
                    caption = msg.body,
                    mediaUri = msg.mediaUri,
                )
                val matchedByThreadId = if (msg.threadId > 0L) threads[msg.threadId] else null
                val matchedByAddress = if (matchedByThreadId == null && entry.normalizedAddress.isNotEmpty()) {
                    threads.values.firstOrNull { acc ->
                        SmsAddressNormalizer.normalize(acc.address) == entry.normalizedAddress
                    }
                } else {
                    null
                }
                val existing = matchedByThreadId ?: matchedByAddress
                if (existing == null) {
                    val syntheticThreadId = when {
                        msg.threadId > 0L -> msg.threadId
                        !threads.containsKey(msg.threadId) -> msg.threadId
                        else -> msg.id
                    }
                    threads[syntheticThreadId] = ThreadAccumulator(
                        address = msg.address,
                        snippet = cachedSnippet,
                        dateEpochMs = msg.dateEpochMs,
                        unreadCount = 0,
                    )
                } else {
                    if (msg.dateEpochMs > existing.dateEpochMs) {
                        if (existing.address.isBlank() && msg.address.isNotBlank()) {
                            existing.address = msg.address
                        }
                        existing.snippet = cachedSnippet
                        existing.dateEpochMs = msg.dateEpochMs
                    } else if (existing.address.isBlank() && msg.address.isNotBlank()) {
                        existing.address = msg.address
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
            val smsMessages = querySmsMessagesForThread(threadId)
            val fallbackAddress = smsMessages.firstOrNull { it.address.isNotBlank() }?.address
                ?: _cachedThreads.value.firstOrNull { it.threadId == threadId }?.address
                ?: ""
            val mmsMessages = queryMmsMessagesForThread(threadId, fallbackAddress)

            val knownAddresses = buildSet {
                smsMessages.forEach { msg ->
                    val norm = SmsAddressNormalizer.normalize(msg.address)
                    if (norm.isNotEmpty()) add(norm)
                }
                mmsMessages.forEach { msg ->
                    val norm = SmsAddressNormalizer.normalize(msg.address)
                    if (norm.isNotEmpty()) add(norm)
                }
                val fallbackNorm = SmsAddressNormalizer.normalize(fallbackAddress)
                if (fallbackNorm.isNotEmpty()) add(fallbackNorm)
            }

            val cachedMmsMessages = sentMmsCache.mapNotNull { entry ->
                val matchesThread = when {
                    entry.record.threadId > 0L && entry.record.threadId == threadId -> true
                    knownAddresses.isNotEmpty() && entry.normalizedAddress in knownAddresses -> true
                    threadId <= 0L && entry.record.threadId <= 0L -> true
                    else -> false
                }
                if (!matchesThread) {
                    null
                } else {
                    val alreadyInTelephony = mmsMessages.any { mmsMsg ->
                        isDuplicateMmsRecord(cached = entry.record, queried = mmsMsg)
                    }
                    if (alreadyInTelephony) {
                        null
                    } else if (entry.record.threadId <= 0L && threadId > 0L) {
                        entry.record.copy(threadId = threadId)
                    } else {
                        entry.record
                    }
                }
            }

            (smsMessages + mmsMessages + cachedMmsMessages)
                .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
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
            val removedCached = sentMmsCache.filter { it.record.threadId == threadId }
            if (removedCached.isNotEmpty()) {
                sentMmsCache.removeAll(removedCached)
                removedCached.forEach { deleteLocalMmsMediaFileIfManaged(it.record.mediaUri) }
            }
            runCatching {
                appContext.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms.THREAD_ID} = ?",
                    arrayOf(threadId.toString()),
                )
            }
            runCatching {
                appContext.contentResolver.delete(
                    MMS_CONTENT_URI,
                    "$MMS_COL_THREAD_ID = ?",
                    arrayOf(threadId.toString()),
                )
            }
            _cachedThreads.value = _cachedThreads.value.filterNot { it.threadId == threadId }
            getThreads()
        }
    }

    override suspend fun deleteMessage(messageId: Long): Boolean = withContext(Dispatchers.IO) {
        val removedCached = sentMmsCache.filter { it.record.id == messageId }
        if (removedCached.isNotEmpty()) {
            sentMmsCache.removeAll(removedCached)
            removedCached.forEach { deleteLocalMmsMediaFileIfManaged(it.record.mediaUri) }
        }
        val removedFromCache = removedCached.isNotEmpty()

        val smsRows = if (messageId > 0L && !removedFromCache) {
            runCatching {
                appContext.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms._ID} = ?",
                    arrayOf(messageId.toString()),
                )
            }.getOrDefault(0)
        } else {
            0
        }

        val mmsRows = if (messageId > 0L && smsRows == 0) {
            runCatching {
                appContext.contentResolver.delete(
                    MMS_CONTENT_URI,
                    "$MMS_COL_ID = ?",
                    arrayOf(messageId.toString()),
                )
            }.getOrDefault(0)
        } else {
            0
        }

        val deleted = removedFromCache || smsRows > 0 || mmsRows > 0
        if (deleted) {
            getThreads()
        }
        deleted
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
                val manager = getSmsManager() ?: return@runCatching false
                val parts = manager.divideMessage(body)
                manager.sendMultipartTextMessage(address, null, parts, null, null)
                true
            }.getOrDefault(false)
        }

    override suspend fun sendMms(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String,
    ): Boolean = sendMmsWithResult(address, mediaPath, mimeType, caption).success

    override suspend fun sendMmsWithResult(
        address: String,
        mediaPath: String,
        mimeType: String,
        caption: String,
    ): MmsSendResult = withContext(Dispatchers.IO) {
        val trimmedAddress = address.trim()
        if (trimmedAddress.isBlank() || mediaPath.isBlank()) {
            Log.w(TAG, "sendMms aborted: blank address or mediaPath")
            return@withContext MmsSendResult(false, "Invalid recipient or media attachment.")
        }

        val rawBytes = readMediaBytes(mediaPath)
        if (rawBytes == null || rawBytes.isEmpty()) {
            Log.w(TAG, "sendMms aborted: unable to read media bytes from $mediaPath")
            return@withContext MmsSendResult(false, "Unable to read the selected media file.")
        }

        val manager = getSmsManager()
        if (manager == null) {
            Log.w(TAG, "sendMms aborted: SmsManager unavailable")
            return@withContext MmsSendResult(false, "MMS service is unavailable on this device.")
        }

        val carrierMaxBytes = carrierConfigProvider(manager)
            ?.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, DEFAULT_CARRIER_MAX_MMS_BYTES)
            ?.takeIf { it > MIN_VALID_CARRIER_MMS_BYTES }
            ?: DEFAULT_CARRIER_MAX_MMS_BYTES
        val maxMediaBytes = (carrierMaxBytes - MMS_PDU_OVERHEAD_BYTES).coerceAtLeast(MIN_MEDIA_BYTES)

        val normalizedMime = mimeType.trim().lowercase().ifEmpty { "application/octet-stream" }

        val prepared = runCatching {
            prepareMmsPayload(rawBytes, normalizedMime, maxMediaBytes)
        }.onFailure { err ->
            Log.e(
                TAG,
                "MMS payload preparation threw ${err::class.java.name}: ${err.message}",
                err,
            )
        }.getOrNull()
        if (prepared == null) {
            val errorMessage = when {
                normalizedMime.equals("image/gif", ignoreCase = true) && rawBytes.size > maxMediaBytes -> {
                    String.format(
                        Locale.US,
                        "GIF is %.1f MB, exceeding your carrier's %.1f MB MMS limit. Try a smaller GIF.",
                        rawBytes.size / (1024.0 * 1024.0),
                        carrierMaxBytes / (1024.0 * 1024.0),
                    )
                }
                normalizedMime.startsWith("image/", ignoreCase = true) -> {
                    "Unable to compress image to fit carrier MMS size limit."
                }
                else -> {
                    "Attachment exceeds carrier MMS size limit."
                }
            }
            Log.w(
                TAG,
                "sendMms aborted: $errorMessage (mimeType=$normalizedMime, rawBytes=${rawBytes.size}, maxMediaBytes=$maxMediaBytes)",
            )
            return@withContext MmsSendResult(false, errorMessage)
        }

        val nowMs = nowEpochMs()
        val fileTimestamp = System.currentTimeMillis()
        val mediaFileName = "mms_sent_$fileTimestamp.${prepared.extension}"

        val pduBytes = runCatching {
            MmsPduEncoder.encodeSendReq(
                recipientAddress = trimmedAddress,
                mediaBytes = prepared.bytes,
                mimeType = prepared.mimeType,
                fileName = mediaFileName,
                caption = caption,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to encode MMS SendReq PDU: ${err::class.java.name}: ${err.message}", err)
        }.getOrNull() ?: return@withContext MmsSendResult(false, "Failed to prepare MMS message.")

        val pduFile = File(appContext.cacheDir, "mms_out_$fileTimestamp.pdu")
        val pduUri = runCatching {
            pduFile.writeBytes(pduBytes)
            FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                pduFile,
            )
        }.onFailure { err ->
            Log.w(
                TAG,
                "Failed to write MMS PDU or create FileProvider URI: ${err::class.java.name}: ${err.message}",
                err,
            )
        }.getOrNull() ?: return@withContext MmsSendResult(false, "Failed to prepare MMS attachment URI.")

        for (pkg in MMS_URI_GRANT_PACKAGES) {
            runCatching {
                appContext.grantUriPermission(
                    pkg,
                    pduUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.onFailure { err ->
                Log.w(
                    TAG,
                    "grantUriPermission failed for $pkg: ${err::class.java.name}: ${err.message}",
                )
            }
        }

        val requestId = UUID.randomUUID().toString()
        val sentIntent = Intent(appContext, MmsSentReceiver::class.java)
            .putExtra(MmsSentReceiver.EXTRA_REQUEST_ID, requestId)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val sentPendingIntent = PendingIntent.getBroadcast(
            appContext,
            nextPendingIntentRequestCode.getAndIncrement(),
            sentIntent,
            pendingFlags,
        )

        val deferred = MmsSentReceiver.register(requestId)
        val outcome: MmsSentOutcome? = try {
            val sendResult = runCatching {
                manager.sendMultimediaMessage(appContext, pduUri, null, null, sentPendingIntent)
            }.onFailure { err ->
                Log.e(
                    TAG,
                    "sendMultimediaMessage failed: ${err::class.java.name}: ${err.message}",
                    err,
                )
            }
            if (sendResult.isFailure) {
                return@withContext MmsSendResult(
                    false,
                    "Failed to send MMS. Check signal and MMS permissions.",
                )
            }
            awaitMmsSent(requestId, deferred)
        } finally {
            MmsSentReceiver.unregister(requestId)
        }

        if (outcome == null || outcome.resultCode != Activity.RESULT_OK) {
            val errorMessage = humanReadableMmsError(outcome?.resultCode, outcome?.httpStatus ?: 0)
            Log.w(
                TAG,
                "sendMms failed via MmsSentReceiver: resultCode=${outcome?.resultCode} httpStatus=${outcome?.httpStatus} error=$errorMessage",
            )
            return@withContext MmsSendResult(false, errorMessage)
        }

        val savedMediaFile = runCatching {
            val mediaDir = File(appContext.filesDir, MMS_MEDIA_DIR).apply { mkdirs() }
            File(mediaDir, mediaFileName).apply { writeBytes(prepared.bytes) }
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist sent MMS media file", err)
        }.getOrNull()

        val resolvedThreadId = resolveOrCreateThreadId(trimmedAddress)
        val persisted = persistSentMmsToTelephony(
            address = trimmedAddress,
            threadId = resolvedThreadId,
            dateEpochMs = nowMs,
            caption = caption,
            mimeType = prepared.mimeType,
            fileName = mediaFileName,
            payloadBytes = prepared.bytes,
        )

        val finalThreadId = persisted.threadId ?: resolvedThreadId ?: 0L
        val recordId = persisted.mmsId ?: nextCachedMmsId.getAndDecrement()
        val cachedMediaUri = savedMediaFile?.absolutePath ?: mediaPath

        sentMmsCache.add(
            CachedSentMms(
                normalizedAddress = SmsAddressNormalizer.normalize(trimmedAddress),
                record = SmsMessageRecord(
                    id = recordId,
                    threadId = finalThreadId,
                    address = trimmedAddress,
                    body = caption,
                    dateEpochMs = nowMs,
                    isIncoming = false,
                    isRead = true,
                    deliveryStatus = MessageDeliveryStatus.SENT,
                    mediaUri = cachedMediaUri,
                    mediaMimeType = prepared.mimeType,
                    isMms = true,
                ),
            ),
        )

        getThreads()
        MmsSendResult(true)
    }

    private fun getSmsManager(): SmsManager? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        appContext.getSystemService(SmsManager::class.java)
    } else {
        @Suppress("DEPRECATION")
        SmsManager.getDefault()
    }

    private fun readMediaBytes(mediaPath: String): ByteArray? = runCatching {
        if (mediaPath.startsWith("content://") || mediaPath.startsWith("file://")) {
            val uri = Uri.parse(mediaPath)
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } else {
            File(mediaPath).takeIf { it.exists() && it.isFile }?.readBytes()
        }
    }.onFailure { err ->
        Log.w(TAG, "Error reading media bytes from $mediaPath", err)
    }.getOrNull()

    private fun prepareMmsPayload(
        rawBytes: ByteArray,
        mimeType: String,
        maxMediaBytes: Int,
    ): PreparedMmsPayload? {
        if (mimeType.equals("image/gif", ignoreCase = true)) {
            if (rawBytes.size <= maxMediaBytes) {
                return PreparedMmsPayload(
                    bytes = rawBytes,
                    mimeType = "image/gif",
                    extension = "gif",
                )
            }
            val compressed = GifCompressor.compressToFit(rawBytes, maxMediaBytes) ?: return null
            return PreparedMmsPayload(
                bytes = compressed,
                mimeType = "image/gif",
                extension = "gif",
            )
        }

        if (mimeType.startsWith("image/", ignoreCase = true) && rawBytes.size > maxMediaBytes) {
            return compressImageToJpegPayload(rawBytes, mimeType, maxMediaBytes)
        }

        if (rawBytes.size > maxMediaBytes) {
            return null
        }

        return PreparedMmsPayload(
            bytes = rawBytes,
            mimeType = mimeType,
            extension = extensionForMimeType(mimeType),
        )
    }

    private fun compressImageToJpegPayload(
        rawBytes: ByteArray,
        mimeType: String,
        maxMediaBytes: Int,
    ): PreparedMmsPayload? {
        val decoded = runCatching {
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        }.onFailure { err ->
            Log.w(
                TAG,
                "Failed to decode oversized image ($mimeType, ${rawBytes.size} bytes): ${err::class.java.name}: ${err.message}",
                err,
            )
        }.getOrNull()

        if (decoded == null) {
            Log.w(TAG, "Failed to decode oversized image ($mimeType, ${rawBytes.size} bytes)")
            return null
        }

        var currentBitmap: Bitmap = decoded
        val qualities = intArrayOf(85, 70, 55, 40)

        try {
            for (scaleStep in 0..4) {
                if (scaleStep > 0) {
                    val nextWidth = (currentBitmap.width * 0.75f).toInt().coerceAtLeast(1)
                    val nextHeight = (currentBitmap.height * 0.75f).toInt().coerceAtLeast(1)
                    if (nextWidth == currentBitmap.width && nextHeight == currentBitmap.height) {
                        break
                    }
                    val scaled = Bitmap.createScaledBitmap(currentBitmap, nextWidth, nextHeight, true)
                    if (currentBitmap !== decoded && currentBitmap !== scaled && !currentBitmap.isRecycled) {
                        currentBitmap.recycle()
                    }
                    currentBitmap = scaled
                }

                for (quality in qualities) {
                    val baos = ByteArrayOutputStream()
                    val compressed = currentBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    if (compressed) {
                        val candidate = baos.toByteArray()
                        if (candidate.size <= maxMediaBytes) {
                            return PreparedMmsPayload(
                                bytes = candidate,
                                mimeType = "image/jpeg",
                                extension = "jpg",
                            )
                        }
                    }
                }
            }
        } catch (err: Throwable) {
            Log.w(
                TAG,
                "Failed to compress oversized image ($mimeType) to JPEG: ${err::class.java.name}: ${err.message}",
                err,
            )
            return null
        } finally {
            if (currentBitmap !== decoded && !currentBitmap.isRecycled) {
                currentBitmap.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }

        Log.w(TAG, "Unable to compress image under $maxMediaBytes bytes for MMS")
        return null
    }

    private fun extensionForMimeType(mimeType: String): String = when (mimeType.lowercase()) {
        "image/gif" -> "gif"
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/tiff" -> "tiff"
        else -> MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mimeType)
            ?.takeIf { it.isNotBlank() }
            ?: "bin"
    }

    private fun resolveOrCreateThreadId(address: String): Long? {
        val fromThreads = runCatching {
            Telephony.Threads.getOrCreateThreadId(appContext, address)
        }.getOrNull()?.takeIf { it > 0L }
        if (fromThreads != null) return fromThreads

        val normalizedTarget = SmsAddressNormalizer.normalize(address)
        _cachedThreads.value.firstOrNull {
            normalizedTarget.isNotEmpty() && SmsAddressNormalizer.normalize(it.address) == normalizedTarget
        }?.threadId?.takeIf { it > 0L }?.let { return it }

        return runCatching {
            appContext.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS),
                null,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val threadIdIdx = cursor.getColumnIndex(Telephony.Sms.THREAD_ID)
                val addressIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                var matchedThreadId: Long? = null
                while (cursor.moveToNext()) {
                    if (threadIdIdx < 0 || cursor.isNull(threadIdIdx)) continue
                    val rowAddress = if (addressIdx >= 0 && !cursor.isNull(addressIdx)) {
                        cursor.getString(addressIdx).orEmpty()
                    } else {
                        ""
                    }
                    if (rowAddress == address ||
                        (normalizedTarget.isNotEmpty() && SmsAddressNormalizer.normalize(rowAddress) == normalizedTarget)
                    ) {
                        val found = cursor.getLong(threadIdIdx)
                        if (found > 0L) {
                            matchedThreadId = found
                            break
                        }
                    }
                }
                matchedThreadId
            }
        }.getOrNull()
    }

    private fun persistSentMmsToTelephony(
        address: String,
        threadId: Long?,
        dateEpochMs: Long,
        caption: String,
        mimeType: String,
        fileName: String,
        payloadBytes: ByteArray,
    ): PersistedMmsResult = runCatching {
        val mmsValues = ContentValues().apply {
            if (threadId != null && threadId > 0L) {
                put(Telephony.Mms.THREAD_ID, threadId)
            }
            put(Telephony.Mms.DATE, dateEpochMs / 1000L)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_SENT)
            put(Telephony.Mms.READ, 1)
            put(Telephony.Mms.SEEN, 1)
            put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.related")
        }
        val insertedMmsUri = appContext.contentResolver.insert(
            Telephony.Mms.Sent.CONTENT_URI,
            mmsValues,
        ) ?: return@runCatching PersistedMmsResult(threadId = threadId)

        val mmsId = runCatching { ContentUris.parseId(insertedMmsUri) }
            .getOrNull()
            ?.takeIf { it >= 0L }
        val resolvedThreadId = queryMmsThreadId(insertedMmsUri) ?: threadId

        if (mmsId != null) {
            val partUri = Uri.parse("content://mms/$mmsId/part")

            val mediaPartValues = ContentValues().apply {
                put(Telephony.Mms.Part.MSG_ID, mmsId)
                put(Telephony.Mms.Part.SEQ, 0)
                put(Telephony.Mms.Part.CONTENT_TYPE, mimeType)
                put(Telephony.Mms.Part.NAME, fileName)
                put(Telephony.Mms.Part.CONTENT_LOCATION, fileName)
                put(Telephony.Mms.Part.CONTENT_ID, "<$fileName>")
            }
            val insertedPartUri = runCatching {
                appContext.contentResolver.insert(partUri, mediaPartValues)
            }.getOrNull()

            if (insertedPartUri != null) {
                runCatching {
                    appContext.contentResolver.openOutputStream(insertedPartUri)?.use { out ->
                        out.write(payloadBytes)
                    }
                }
            }

            if (caption.isNotBlank()) {
                val textPartValues = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, mmsId)
                    put(Telephony.Mms.Part.SEQ, 1)
                    put(Telephony.Mms.Part.CONTENT_TYPE, "text/plain")
                    put(Telephony.Mms.Part.CHARSET, 106)
                    put(Telephony.Mms.Part.NAME, "text_0.txt")
                    put(Telephony.Mms.Part.CONTENT_LOCATION, "text_0.txt")
                    put(Telephony.Mms.Part.CONTENT_ID, "<text_0.txt>")
                    put(Telephony.Mms.Part.TEXT, caption)
                }
                runCatching {
                    appContext.contentResolver.insert(partUri, textPartValues)
                }
            }

            runCatching {
                val addrUri = Uri.parse("content://mms/$mmsId/addr")
                val addrValues = ContentValues().apply {
                    put(Telephony.Mms.Addr.MSG_ID, mmsId)
                    put(Telephony.Mms.Addr.ADDRESS, address)
                    put(Telephony.Mms.Addr.TYPE, MMS_ADDR_TYPE_TO)
                    put(Telephony.Mms.Addr.CHARSET, 106)
                }
                appContext.contentResolver.insert(addrUri, addrValues)
            }
        }

        PersistedMmsResult(mmsId = mmsId, threadId = resolvedThreadId)
    }.onFailure { err ->
        Log.w(TAG, "Best-effort Telephony MMS persistence skipped", err)
    }.getOrDefault(PersistedMmsResult(threadId = threadId))

    private fun querySmsMessagesForThread(threadId: Long): List<SmsMessageRecord> = runCatching {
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

    private fun queryMmsMessagesForThread(
        threadId: Long,
        fallbackAddress: String,
    ): List<SmsMessageRecord> = runCatching {
        val projection = arrayOf(
            MMS_COL_ID,
            MMS_COL_THREAD_ID,
            MMS_COL_DATE,
            MMS_COL_MSG_BOX,
            MMS_COL_READ,
        )
        val messages = mutableListOf<SmsMessageRecord>()
        appContext.contentResolver.query(
            MMS_CONTENT_URI,
            projection,
            "$MMS_COL_THREAD_ID = ?",
            arrayOf(threadId.toString()),
            "$MMS_COL_DATE ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MMS_COL_ID)
            val threadIdIdx = cursor.getColumnIndex(MMS_COL_THREAD_ID)
            val dateIdx = cursor.getColumnIndex(MMS_COL_DATE)
            val msgBoxIdx = cursor.getColumnIndex(MMS_COL_MSG_BOX)
            val readIdx = cursor.getColumnIndex(MMS_COL_READ)

            while (cursor.moveToNext()) {
                val mmsId = if (idIdx >= 0 && !cursor.isNull(idIdx)) {
                    cursor.getLong(idIdx)
                } else {
                    0L
                }
                val rowThreadId = if (threadIdIdx >= 0 && !cursor.isNull(threadIdIdx)) {
                    cursor.getLong(threadIdIdx)
                } else {
                    threadId
                }
                val rawDate = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) {
                    cursor.getLong(dateIdx)
                } else {
                    0L
                }
                val dateEpochMs = normalizeMmsDateEpochMs(rawDate)
                val msgBox = if (msgBoxIdx >= 0 && !cursor.isNull(msgBoxIdx)) {
                    cursor.getInt(msgBoxIdx)
                } else {
                    Telephony.Mms.MESSAGE_BOX_INBOX
                }
                val read = if (readIdx >= 0 && !cursor.isNull(readIdx)) {
                    cursor.getInt(readIdx)
                } else {
                    1
                }

                val partsContent = readMmsParts(mmsId)
                val mmsAddress = queryMmsAddress(mmsId) ?: fallbackAddress

                messages.add(
                    SmsMessageRecord(
                        id = mmsId,
                        threadId = rowThreadId,
                        address = mmsAddress,
                        body = partsContent.body,
                        dateEpochMs = dateEpochMs,
                        isIncoming = msgBox == Telephony.Mms.MESSAGE_BOX_INBOX,
                        isRead = read != 0,
                        deliveryStatus = if (msgBox == Telephony.Mms.MESSAGE_BOX_OUTBOX) {
                            MessageDeliveryStatus.SENDING
                        } else {
                            MessageDeliveryStatus.SENT
                        },
                        mediaUri = partsContent.mediaUri,
                        mediaMimeType = partsContent.mediaMimeType,
                        isMms = true,
                    ),
                )
            }
        }
        messages
    }.getOrDefault(emptyList())

    private fun readMmsParts(mmsId: Long): MmsPartsContent {
        val textBuilder = StringBuilder()
        var mediaUri: String? = null
        var mediaMimeType: String? = null

        runCatching {
            appContext.contentResolver.query(
                MMS_PART_CONTENT_URI,
                arrayOf(
                    Telephony.Mms.Part._ID,
                    Telephony.Mms.Part.CONTENT_TYPE,
                    Telephony.Mms.Part.TEXT,
                ),
                "${Telephony.Mms.Part.MSG_ID} = ?",
                arrayOf(mmsId.toString()),
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(Telephony.Mms.Part._ID)
                val ctIdx = cursor.getColumnIndex(Telephony.Mms.Part.CONTENT_TYPE)
                val textIdx = cursor.getColumnIndex(Telephony.Mms.Part.TEXT)

                while (cursor.moveToNext()) {
                    val partId = if (idIdx >= 0 && !cursor.isNull(idIdx)) {
                        cursor.getLong(idIdx)
                    } else {
                        -1L
                    }
                    val contentType = if (ctIdx >= 0 && !cursor.isNull(ctIdx)) {
                        cursor.getString(ctIdx).orEmpty().trim()
                    } else {
                        ""
                    }

                    if (contentType.equals("text/plain", ignoreCase = true)) {
                        val inlineText = if (textIdx >= 0 && !cursor.isNull(textIdx)) {
                            cursor.getString(textIdx)
                        } else {
                            null
                        }
                        val partText = inlineText ?: if (partId >= 0L) {
                            readPartTextFromStream(partId)
                        } else {
                            null
                        }
                        if (!partText.isNullOrEmpty()) {
                            if (textBuilder.isNotEmpty()) {
                                textBuilder.append('\n')
                            }
                            textBuilder.append(partText)
                        }
                    } else if (mediaUri == null && contentType.startsWith("image/", ignoreCase = true) && partId >= 0L) {
                        mediaUri = "content://mms/part/$partId"
                        mediaMimeType = contentType
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to read MMS parts for mmsId=$mmsId", err)
        }

        return MmsPartsContent(
            body = textBuilder.toString(),
            mediaUri = mediaUri,
            mediaMimeType = mediaMimeType,
        )
    }

    private fun readPartTextFromStream(partId: Long): String? = runCatching {
        val partUri = Uri.withAppendedPath(MMS_PART_CONTENT_URI, partId.toString())
        appContext.contentResolver.openInputStream(partUri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
        }
    }.getOrNull()

    private fun queryMmsAddress(mmsId: Long): String? = runCatching {
        val addrUri = Uri.parse("content://mms/$mmsId/addr")
        appContext.contentResolver.query(
            addrUri,
            arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE),
            null,
            null,
            null,
        )?.use { cursor ->
            val addrIdx = cursor.getColumnIndex(Telephony.Mms.Addr.ADDRESS)
            val typeIdx = cursor.getColumnIndex(Telephony.Mms.Addr.TYPE)
            var matchedAddress: String? = null
            var fallback: String? = null
            while (cursor.moveToNext()) {
                if (addrIdx < 0 || cursor.isNull(addrIdx)) continue
                val candidate = cursor.getString(addrIdx).orEmpty().trim()
                if (candidate.isEmpty() || candidate == "insert-address-token") continue
                val type = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) cursor.getInt(typeIdx) else 0
                if (type == MMS_ADDR_TYPE_FROM || type == MMS_ADDR_TYPE_TO) {
                    matchedAddress = candidate
                    break
                }
                if (fallback == null) fallback = candidate
            }
            matchedAddress ?: fallback
        }
    }.getOrNull()

    private fun queryMmsThreadId(mmsUri: Uri): Long? = runCatching {
        appContext.contentResolver.query(
            mmsUri,
            arrayOf(Telephony.Mms.THREAD_ID),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(Telephony.Mms.THREAD_ID)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx).takeIf { it > 0L } else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun normalizeMmsDateEpochMs(rawDate: Long): Long =
        // Telephony.Mms.DATE is stored in seconds since epoch.
        if (rawDate in 1L until 10_000_000_000L) {
            rawDate * 1000L
        } else {
            rawDate
        }

    private fun formatMmsSnippet(
        mimeType: String?,
        caption: String,
        mediaUri: String? = null,
    ): String {
        val trimmedCaption = caption.trim()
        val normalizedMime = mimeType?.trim().orEmpty()
        val isGif = normalizedMime.equals("image/gif", ignoreCase = true) ||
            (normalizedMime.isEmpty() && mediaUri?.endsWith(".gif", ignoreCase = true) == true)
        val isMedia = normalizedMime.startsWith("image/", ignoreCase = true) ||
            !mediaUri.isNullOrBlank()
        if (isMedia) {
            val label = if (isGif) "GIF" else "Photo"
            return if (trimmedCaption.isNotEmpty()) {
                "$label · $trimmedCaption"
            } else {
                label
            }
        }
        return trimmedCaption
    }

    private fun deleteLocalMmsMediaFileIfManaged(mediaUri: String?) {
        val path = mediaUri?.takeIf { it.isNotBlank() } ?: return
        if (path.startsWith("content://") || path.startsWith("file://")) return
        runCatching {
            val mediaDir = File(appContext.filesDir, MMS_MEDIA_DIR).canonicalFile
            val target = File(path).canonicalFile
            if (target.parentFile == mediaDir && target.exists() && target.isFile) {
                target.delete()
            }
        }
    }

    private fun isDuplicateMmsRecord(
        cached: SmsMessageRecord,
        queried: SmsMessageRecord,
    ): Boolean {
        if (cached.id > 0L && cached.id == queried.id) return true
        if (queried.isIncoming) return false
        if (queried.body != cached.body) return false
        val sameMime = queried.mediaMimeType == null ||
            cached.mediaMimeType == null ||
            queried.mediaMimeType.equals(cached.mediaMimeType, ignoreCase = true)
        return sameMime && abs(queried.dateEpochMs - cached.dateEpochMs) <= MMS_DEDUP_WINDOW_MS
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

    private data class CachedSentMms(
        val normalizedAddress: String,
        val record: SmsMessageRecord,
    )

    private data class PreparedMmsPayload(
        val bytes: ByteArray,
        val mimeType: String,
        val extension: String,
    )

    private data class PersistedMmsResult(
        val mmsId: Long? = null,
        val threadId: Long? = null,
    )

    private data class MmsPartsContent(
        val body: String,
        val mediaUri: String?,
        val mediaMimeType: String?,
    )

    private companion object {
        private const val TAG = "AndroidSmsStore"
        private const val CONTACT_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val DEFAULT_MMS_SEND_TIMEOUT_MS = 30_000L
        private const val DEFAULT_CARRIER_MAX_MMS_BYTES = 600 * 1024
        private const val MIN_VALID_CARRIER_MMS_BYTES = 64 * 1024
        private const val MMS_PDU_OVERHEAD_BYTES = 24 * 1024
        private const val MIN_MEDIA_BYTES = 100 * 1024
        private val MMS_URI_GRANT_PACKAGES = listOf(
            "com.android.mms.service",
            "com.android.phone",
        )
        private const val MMS_MEDIA_DIR = "mms_media"
        private const val MMS_DEDUP_WINDOW_MS = 10_000L
        private const val MMS_ADDR_TYPE_FROM = 137
        private const val MMS_ADDR_TYPE_TO = 151
        private val MMS_CONTENT_URI: Uri = Uri.parse("content://mms")
        private val MMS_PART_CONTENT_URI: Uri = Uri.parse("content://mms/part")
        private const val MMS_COL_ID = "_id"
        private const val MMS_COL_THREAD_ID = "thread_id"
        private const val MMS_COL_DATE = "date"
        private const val MMS_COL_MSG_BOX = "msg_box"
        private const val MMS_COL_READ = "read"
    }
}

internal fun humanReadableMmsError(resultCode: Int?, httpStatus: Int): String = when (resultCode) {
    null -> "MMS send timed out waiting for carrier confirmation."
    SmsManager.MMS_ERROR_HTTP_FAILURE -> if (httpStatus > 0) {
        "Carrier rejected MMS (HTTP $httpStatus). Media may exceed carrier size limit."
    } else {
        "Carrier rejected MMS due to an HTTP error. Check signal and try again."
    }
    SmsManager.MMS_ERROR_UNABLE_CONNECT_MMS -> "Unable to connect to carrier MMS server."
    SmsManager.MMS_ERROR_IO_ERROR -> "Network I/O error while sending MMS."
    SmsManager.MMS_ERROR_INVALID_APN -> "Invalid carrier MMS APN settings."
    SmsManager.MMS_ERROR_NO_DATA_NETWORK -> "No mobile data connection available to send MMS."
    SmsManager.MMS_ERROR_CONFIGURATION_ERROR -> "Carrier MMS configuration error."
    else -> "Failed to send MMS (error code $resultCode)."
}

internal fun mapSmsDeliveryStatus(type: Int, status: Int): MessageDeliveryStatus = when {
    status == Telephony.Sms.STATUS_COMPLETE -> MessageDeliveryStatus.READ
    type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED ->
        MessageDeliveryStatus.SENDING
    else -> MessageDeliveryStatus.SENT
}
