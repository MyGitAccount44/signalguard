package com.tgspamshield.sms

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import com.tgspamshield.domain.sms.GifCompressor
import com.tgspamshield.domain.sms.MmsSendResult
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBitmapFactory
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidSmsStoreTest {

    private lateinit var app: ShieldApplication
    private var fixedNowMs: Long = 1_735_000_030_000L

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        MmsSentReceiver.clearForTest()
        ShadowBitmapFactory.reset()
        clearFileProviderCache()
        cleanMmsArtifacts()
        app.getSystemService(SmsManager::class.java)?.let { manager ->
            Shadows.shadowOf(manager).clearLastSentMultimediaMessageParams()
        }
    }

    @After
    fun tearDown() {
        MmsSentReceiver.clearForTest()
        ShadowBitmapFactory.reset()
        clearFileProviderCache()
        cleanMmsArtifacts()
    }

    @Test
    fun sendMmsWithGifCreatesPduCachesRecordAndReturnsInGetMessagesForThread() = runTest {
        val gifFile = File(app.cacheDir, "test_party.gif").apply {
            // Minimal valid GIF89a header + trailer
            writeBytes(
                byteArrayOf(
                    0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
                    0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00,
                    0x3B,
                ),
            )
        }

        val store = createStoreWithMmsOutcome()
        val sent = store.sendMms(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "Party time",
        )

        assertTrue(sent)

        val pduFiles = app.cacheDir.listFiles { file ->
            file.name.startsWith("mms_out_") && file.name.endsWith(".pdu")
        }.orEmpty()
        assertEquals(1, pduFiles.size)
        assertTrue(pduFiles.single().length() > 0L)

        val smsManager = app.getSystemService(SmsManager::class.java)
        assertNotNull(smsManager)
        val sentParams = Shadows.shadowOf(smsManager!!).lastSentMultimediaMessageParams
        assertNotNull(sentParams)
        assertTrue(
            sentParams!!.contentUri.toString().startsWith("content://${app.packageName}.fileprovider/"),
        )

        val messages = store.getMessagesForThread(0L)
        assertEquals(1, messages.size)
        val record = messages.single()
        assertTrue(record.isMms)
        assertEquals("image/gif", record.mediaMimeType)
        assertEquals("Party time", record.body)
        assertFalse(record.isIncoming)
        assertTrue(record.isRead)
        assertEquals(fixedNowMs, record.dateEpochMs)
        assertNotNull(record.mediaUri)
        val savedCopy = File(record.mediaUri!!)
        assertTrue(savedCopy.exists())
        assertEquals(gifFile.readBytes().toList(), savedCopy.readBytes().toList())
    }

    @Test
    fun sendMmsGrantsReadUriPermissionToMmsServicesBeforeSending() = runTest {
        val gifFile = File(app.cacheDir, "grant_test.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 64))
        }
        val smsManager = app.getSystemService(SmsManager::class.java)!!
        val grantedPermissions = mutableListOf<Triple<String?, Uri?, Int>>()
        val recordingContext = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this

            override fun grantUriPermission(toPackage: String?, uri: Uri?, modeFlags: Int) {
                assertNull(Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams)
                grantedPermissions += Triple(toPackage, uri, modeFlags)
                super.grantUriPermission(toPackage, uri, modeFlags)
            }
        }

        val store = createStoreWithMmsOutcome(context = recordingContext)
        val sent = store.sendMms(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "Grant check",
        )

        assertTrue(sent)
        val sentParams = Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams
        assertNotNull(sentParams)
        val expectedUri = sentParams!!.contentUri
        assertTrue(
            grantedPermissions.contains(
                Triple("com.android.mms.service", expectedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION),
            ),
        )
        assertTrue(
            grantedPermissions.contains(
                Triple("com.android.phone", expectedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION),
            ),
        )
    }

    @Test
    fun sendMmsIgnoresGrantUriPermissionExceptionFromMissingPackage() = runTest {
        val gifFile = File(app.cacheDir, "grant_throw_test.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 64))
        }
        val smsManager = app.getSystemService(SmsManager::class.java)!!
        val grantedPackages = mutableListOf<String?>()
        val throwingContext = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this

            override fun grantUriPermission(toPackage: String?, uri: Uri?, modeFlags: Int) {
                if (toPackage == "com.android.phone") {
                    throw SecurityException("Package com.android.phone not present")
                }
                grantedPackages += toPackage
                super.grantUriPermission(toPackage, uri, modeFlags)
            }
        }

        val store = createStoreWithMmsOutcome(context = throwingContext)
        val sent = store.sendMms(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "Missing OEM pkg",
        )

        assertTrue(sent)
        assertEquals(listOf("com.android.mms.service"), grantedPackages)
        assertNotNull(Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams)
    }

    @Test
    fun sendMmsAcceptsTwoMbGifAsGifWithoutFailing() = runTest {
        val twoMbGifSize = 2 * 1024 * 1024
        val twoMbGif = File(app.cacheDir, "two_mb.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = twoMbGifSize))
        }

        val store = createStoreWithMmsOutcome(carrierMaxMmsBytes = 3 * 1024 * 1024)
        val sent = store.sendMms(
            address = "+15550100",
            mediaPath = twoMbGif.absolutePath,
            mimeType = "image/gif",
            caption = "2MB gif",
        )

        assertTrue(sent)
        val smsManager = app.getSystemService(SmsManager::class.java)!!
        assertNotNull(Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams)

        val messages = store.getMessagesForThread(0L)
        assertEquals(1, messages.size)
        val record = messages.single()
        assertTrue(record.isMms)
        assertEquals("image/gif", record.mediaMimeType)
        assertNotNull(record.mediaUri)
        assertTrue(record.mediaUri!!.endsWith(".gif"))
        assertEquals(twoMbGifSize.toLong(), File(record.mediaUri!!).length())
    }

    @Test
    fun sendMmsWithResultCompressesOversizedAnimatedGifUnderCarrierLimitAndSends() = runTest {
        val rawGifBytes = buildOversizedAnimatedGifBytes(width = 320, height = 320, frameCount = 6)
        val carrierMaxBytes = 200 * 1024
        val maxMediaBytes = carrierMaxBytes - 24 * 1024
        assertTrue(
            "Synthetic animated GIF (${rawGifBytes.size} bytes) must exceed maxMediaBytes ($maxMediaBytes)",
            rawGifBytes.size > maxMediaBytes,
        )

        val oversizedGif = File(app.cacheDir, "oversized_animated.gif").apply {
            writeBytes(rawGifBytes)
        }

        val store = createStoreWithMmsOutcome(carrierMaxMmsBytes = carrierMaxBytes)
        val result: MmsSendResult = store.sendMmsWithResult(
            address = "+15550100",
            mediaPath = oversizedGif.absolutePath,
            mimeType = "image/gif",
            caption = "Compressed animation",
        )

        assertTrue("Expected sendMmsWithResult to succeed, got ${result.errorMessage}", result.success)
        assertNull(result.errorMessage)

        val smsManager = app.getSystemService(SmsManager::class.java)!!
        assertNotNull(Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams)

        val messages = store.getMessagesForThread(0L)
        assertEquals(1, messages.size)
        val savedFile = File(messages.single().mediaUri!!)
        assertTrue(savedFile.exists())
        assertTrue(savedFile.name.endsWith(".gif"))
        val compressedBytes = savedFile.readBytes()
        assertTrue(compressedBytes.size <= maxMediaBytes)
        assertTrue(compressedBytes.size < rawGifBytes.size)
        val decoded = GifCompressor.decode(compressedBytes)
        assertNotNull(decoded)
        assertTrue(decoded!!.frames.size >= 2)
    }

    @Test
    fun sendMmsRejectsOversizedGifExceedingCarrierLimitWithoutCallingSmsManager() = runTest {
        val oversizedInvalidGif = File(app.cacheDir, "oversized_carrier_limit.gif").apply {
            writeBytes(ByteArray(1024 * 1024) { 0x42 })
        }

        val store = createStoreWithMmsOutcome(carrierMaxMmsBytes = 600 * 1024)
        val result: MmsSendResult = store.sendMmsWithResult(
            address = "+15550100",
            mediaPath = oversizedInvalidGif.absolutePath,
            mimeType = "image/gif",
            caption = "Too big for carrier",
        )

        assertFalse(result.success)
        assertEquals(
            "GIF is 1.0 MB, exceeding your carrier's 0.6 MB MMS limit. Try a smaller GIF.",
            result.errorMessage,
        )

        val pduFiles = app.cacheDir.listFiles { file ->
            file.name.startsWith("mms_out_") && file.name.endsWith(".pdu")
        }.orEmpty()
        assertTrue(pduFiles.isEmpty())

        val smsManager = app.getSystemService(SmsManager::class.java)!!
        assertNull(Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams)
        assertTrue(store.getMessagesForThread(0L).isEmpty())
        assertTrue(store.cachedThreads.value.isEmpty())
    }

    @Test
    fun sendMmsWithResultPersistsWhenMmsSentReceiverReturnsResultOk() = runTest {
        val gifFile = File(app.cacheDir, "receiver_ok.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 128))
        }
        val mmsProvider = FakeMmsContentProvider(mutableListOf(), mutableListOf())
        ShadowContentResolver.registerProviderInternal("mms", mmsProvider)

        val store = createStoreWithMmsOutcome(
            resultCode = Activity.RESULT_OK,
            httpStatus = 200,
        )
        val result = store.sendMmsWithResult(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "Confirmed!",
        )

        assertTrue(result.success)
        assertNull(result.errorMessage)
        assertTrue(Telephony.Mms.Sent.CONTENT_URI in mmsProvider.insertedUris)
        val messages = store.getMessagesForThread(0L)
        assertEquals(1, messages.size)
        assertEquals("Confirmed!", messages.single().body)
        assertEquals(1, store.cachedThreads.value.size)
    }

    @Test
    fun sendMmsWithHttpFailureDoesNotPersistAndReturnsCarrierError() = runTest {
        val gifFile = File(app.cacheDir, "http_400.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 128))
        }
        val mmsProvider = FakeMmsContentProvider(mutableListOf(), mutableListOf())
        ShadowContentResolver.registerProviderInternal("mms", mmsProvider)

        val store = createStoreWithMmsOutcome(
            resultCode = SmsManager.MMS_ERROR_HTTP_FAILURE,
            httpStatus = 400,
        )
        val result = store.sendMmsWithResult(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "Should not persist",
        )

        assertFalse(result.success)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("HTTP 400"))
        assertTrue(mmsProvider.insertedUris.isEmpty())
        assertTrue(store.getMessagesForThread(0L).isEmpty())
        assertTrue(store.cachedThreads.value.isEmpty())
    }

    @Test
    fun sendMmsTimeoutDoesNotPersistAndReturnsTimeoutError() = runTest {
        val gifFile = File(app.cacheDir, "timeout.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 128))
        }
        val mmsProvider = FakeMmsContentProvider(mutableListOf(), mutableListOf())
        ShadowContentResolver.registerProviderInternal("mms", mmsProvider)

        val store = AndroidSmsStore(
            context = app,
            nowEpochMs = { fixedNowMs },
            awaitMmsSent = { _, _ -> null },
        )
        val result = store.sendMmsWithResult(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "Timed out",
        )

        assertFalse(result.success)
        assertEquals("MMS send timed out waiting for carrier confirmation.", result.errorMessage)
        assertTrue(mmsProvider.insertedUris.isEmpty())
        assertTrue(store.getMessagesForThread(0L).isEmpty())
    }

    @Test
    fun humanReadableMmsErrorMapsAllCarrierErrorCodes() {
        assertTrue(humanReadableMmsError(null, 0).contains("timed out"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_HTTP_FAILURE, 413).contains("HTTP 413"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_HTTP_FAILURE, 0).contains("HTTP error"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_UNABLE_CONNECT_MMS, 0).contains("connect"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_IO_ERROR, 0).contains("I/O"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_INVALID_APN, 0).contains("APN"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_NO_DATA_NETWORK, 0).contains("mobile data"))
        assertTrue(humanReadableMmsError(SmsManager.MMS_ERROR_CONFIGURATION_ERROR, 0).contains("configuration"))
        assertTrue(humanReadableMmsError(999, 0).contains("999"))
    }

    @Test
    fun getMessagesForThreadMergesSmsAndMmsChronologicallyWithMediaFields() = runTest {
        val threadId = 42L
        val smsRows = mutableListOf(
            SmsRow(
                id = 10L,
                threadId = threadId,
                address = "+15550142",
                body = "Hey there",
                dateMs = 1_735_000_000_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
            SmsRow(
                id = 11L,
                threadId = threadId,
                address = "+15550142",
                body = "Nice photo!",
                dateMs = 1_735_000_020_000L,
                type = Telephony.Sms.MESSAGE_TYPE_SENT,
                read = 1,
                status = Telephony.Sms.STATUS_COMPLETE,
            ),
        )
        val mmsRows = mutableListOf(
            MmsRow(
                id = 20L,
                threadId = threadId,
                dateSec = 1_735_000_010L,
                msgBox = Telephony.Mms.MESSAGE_BOX_INBOX,
                read = 1,
            ),
        )
        val mmsParts = mutableListOf(
            MmsPartRow(
                partId = 501L,
                mmsId = 20L,
                contentType = "text/plain",
                text = "Look at this",
            ),
            MmsPartRow(
                partId = 502L,
                mmsId = 20L,
                contentType = "image/jpeg",
                text = null,
            ),
        )

        ShadowContentResolver.registerProviderInternal(
            "sms",
            FakeSmsContentProvider(smsRows),
        )
        ShadowContentResolver.registerProviderInternal(
            "mms",
            FakeMmsContentProvider(mmsRows, mmsParts),
        )

        val store = AndroidSmsStore(app, nowEpochMs = { fixedNowMs })
        val messages = store.getMessagesForThread(threadId)

        assertEquals(3, messages.size)

        // 1. Earliest SMS (t = 0s)
        assertFalse(messages[0].isMms)
        assertEquals("Hey there", messages[0].body)
        assertEquals(1_735_000_000_000L, messages[0].dateEpochMs)
        assertTrue(messages[0].isIncoming)
        assertNull(messages[0].mediaUri)

        // 2. Middle MMS (t = 10s, converted from Telephony.Mms seconds -> ms)
        assertTrue(messages[1].isMms)
        assertEquals("Look at this", messages[1].body)
        assertEquals(1_735_000_010_000L, messages[1].dateEpochMs)
        assertTrue(messages[1].isIncoming)
        assertEquals("content://mms/part/502", messages[1].mediaUri)
        assertEquals("image/jpeg", messages[1].mediaMimeType)

        // 3. Latest SMS (t = 20s)
        assertFalse(messages[2].isMms)
        assertEquals("Nice photo!", messages[2].body)
        assertEquals(1_735_000_020_000L, messages[2].dateEpochMs)
        assertFalse(messages[2].isIncoming)
        assertNull(messages[2].mediaUri)
    }

    @Test
    fun getThreadsMergesTelephonyMmsGifAndPhotoSnippetsAndSortsNewestToTop() = runTest {
        val smsRows = mutableListOf(
            SmsRow(
                id = 1L,
                threadId = 10L,
                address = "+15550101",
                body = "Newest SMS earlier",
                dateMs = 1_735_000_020_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
            SmsRow(
                id = 2L,
                threadId = 20L,
                address = "+15550102",
                body = "Old SMS",
                dateMs = 1_735_000_010_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
        )
        val mmsRows = mutableListOf(
            // Thread 20 receives a GIF with caption at t = 30s (newer than Thread 10's SMS at t = 20s)
            MmsRow(
                id = 100L,
                threadId = 20L,
                dateSec = 1_735_000_030L,
                msgBox = Telephony.Mms.MESSAGE_BOX_INBOX,
                read = 0,
            ),
            // MMS-only thread 30 receives a Photo without caption at t = 40s
            MmsRow(
                id = 101L,
                threadId = 30L,
                dateSec = 1_735_000_040L,
                msgBox = Telephony.Mms.MESSAGE_BOX_INBOX,
                read = 0,
            ),
        )
        val mmsParts = mutableListOf(
            MmsPartRow(
                partId = 501L,
                mmsId = 100L,
                contentType = "image/gif",
                text = null,
            ),
            MmsPartRow(
                partId = 502L,
                mmsId = 100L,
                contentType = "text/plain",
                text = "Happy Friday!",
            ),
            MmsPartRow(
                partId = 503L,
                mmsId = 101L,
                contentType = "image/jpeg",
                text = null,
            ),
        )
        val mmsAddrs = mutableListOf(
            MmsAddrRow(mmsId = 100L, address = "+15550102", type = 137),
            MmsAddrRow(mmsId = 101L, address = "+15550103", type = 137),
        )

        ShadowContentResolver.registerProviderInternal("sms", FakeSmsContentProvider(smsRows))
        ShadowContentResolver.registerProviderInternal(
            "mms",
            FakeMmsContentProvider(mmsRows, mmsParts, mmsAddrs),
        )

        val store = AndroidSmsStore(app, nowEpochMs = { fixedNowMs })
        val threads = store.getThreads()

        assertEquals(3, threads.size)
        // Index 0: MMS-only thread 30 (t = 40s)
        assertEquals(30L, threads[0].threadId)
        assertEquals("+15550103", threads[0].address)
        assertEquals("Photo", threads[0].snippet)
        assertEquals(1_735_000_040_000L, threads[0].dateEpochMs)
        assertEquals(1, threads[0].unreadCount)

        // Index 1: Thread 20 (t = 30s, GIF with caption)
        assertEquals(20L, threads[1].threadId)
        assertEquals("+15550102", threads[1].address)
        assertEquals("GIF · Happy Friday!", threads[1].snippet)
        assertEquals(1_735_000_030_000L, threads[1].dateEpochMs)
        assertEquals(1, threads[1].unreadCount)

        // Index 2: Thread 10 (t = 20s, SMS only)
        assertEquals(10L, threads[2].threadId)
        assertEquals("Newest SMS earlier", threads[2].snippet)
    }

    @Test
    fun sendMmsUpdatesCachedThreadsImmediatelyAndMovesContactToTopWithGifSnippet() = runTest {
        val smsRows = mutableListOf(
            SmsRow(
                id = 1L,
                threadId = 10L,
                address = "+15550101",
                body = "Recent SMS",
                dateMs = 1_735_000_020_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
            SmsRow(
                id = 2L,
                threadId = 20L,
                address = "+15550100",
                body = "Earlier SMS",
                dateMs = 1_735_000_010_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
        )
        ShadowContentResolver.registerProviderInternal("sms", FakeSmsContentProvider(smsRows))

        val gifFile = File(app.cacheDir, "inbox_top_test.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 64))
        }
        val store = createStoreWithMmsOutcome()

        // Initial load: thread 10 is at index 0
        val initial = store.getThreads()
        assertEquals(10L, initial[0].threadId)
        assertEquals(20L, initial[1].threadId)

        // Send GIF without caption to +15550100 (thread 20) at fixedNowMs = 30s
        val sent = store.sendMms(
            address = "+15550100",
            mediaPath = gifFile.absolutePath,
            mimeType = "image/gif",
            caption = "",
        )
        assertTrue(sent)

        // cachedThreads is updated immediately without a manual getThreads() call
        val cached = store.cachedThreads.value
        assertEquals(2, cached.size)
        assertEquals(20L, cached[0].threadId)
        assertEquals("+15550100", cached[0].address)
        assertEquals("GIF", cached[0].snippet)
        assertEquals(fixedNowMs, cached[0].dateEpochMs)
        assertEquals(10L, cached[1].threadId)

        // Subsequent getThreads() preserves the same ordering and snippet
        val refreshed = store.getThreads()
        assertEquals(20L, refreshed[0].threadId)
        assertEquals("GIF", refreshed[0].snippet)
    }

    @Test
    fun deleteMessageRemovesMmsFromSentCacheAndTelephonyAndRevertsThreadSnippet() = runTest {
        val threadId = 20L
        val smsRows = mutableListOf(
            SmsRow(
                id = 1L,
                threadId = threadId,
                address = "+15550100",
                body = "Original SMS",
                dateMs = 1_735_000_010_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
        )
        val mmsRows = mutableListOf(
            MmsRow(
                id = 200L,
                threadId = threadId,
                dateSec = 1_735_000_020L,
                msgBox = Telephony.Mms.MESSAGE_BOX_SENT,
                read = 1,
            ),
        )
        val mmsParts = mutableListOf(
            MmsPartRow(
                partId = 601L,
                mmsId = 200L,
                contentType = "image/gif",
                text = null,
            ),
        )
        val mmsAddrs = mutableListOf(
            MmsAddrRow(mmsId = 200L, address = "+15550100", type = 151),
        )

        ShadowContentResolver.registerProviderInternal("sms", FakeSmsContentProvider(smsRows))
        ShadowContentResolver.registerProviderInternal(
            "mms",
            FakeMmsContentProvider(mmsRows, mmsParts, mmsAddrs),
        )

        val gifFile = File(app.cacheDir, "delete_test.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 64))
        }
        val store = createStoreWithMmsOutcome()

        assertTrue(
            store.sendMms(
                address = "+15550100",
                mediaPath = gifFile.absolutePath,
                mimeType = "image/gif",
                caption = "Delete me",
            ),
        )
        val messagesBeforeDelete = store.getMessagesForThread(threadId)
        assertEquals(3, messagesBeforeDelete.size)
        val cachedSentMsg = messagesBeforeDelete.last { it.isMms }
        val savedFile = File(cachedSentMsg.mediaUri!!)
        assertTrue(savedFile.exists())
        assertEquals("GIF · Delete me", store.getThreads().single().snippet)

        // Delete the cached sent MMS
        assertTrue(store.deleteMessage(cachedSentMsg.id))
        assertFalse(savedFile.exists())

        // Now thread snippet reverts to Telephony MMS (200L)
        assertEquals("GIF", store.getThreads().single().snippet)
        assertEquals(2, store.getMessagesForThread(threadId).size)

        // Delete the Telephony MMS (id = 200L)
        assertTrue(store.deleteMessage(200L))
        assertTrue(mmsRows.isEmpty())
        assertTrue(mmsParts.isEmpty())

        // Both getMessagesForThread and getThreads() revert cleanly to the original SMS
        val remainingMessages = store.getMessagesForThread(threadId)
        assertEquals(1, remainingMessages.size)
        assertEquals("Original SMS", remainingMessages.single().body)

        val threadsAfterDelete = store.getThreads()
        assertEquals(1, threadsAfterDelete.size)
        assertEquals("Original SMS", threadsAfterDelete.single().snippet)
        assertEquals("Original SMS", store.cachedThreads.value.single().snippet)
    }

    @Test
    fun deleteThreadRemovesSentMmsCacheAndDeletesFromSmsAndMmsProviders() = runTest {
        val threadId = 55L
        val smsRows = mutableListOf(
            SmsRow(
                id = 5L,
                threadId = threadId,
                address = "+15550155",
                body = "SMS in thread",
                dateMs = 1_735_000_010_000L,
                type = Telephony.Sms.MESSAGE_TYPE_INBOX,
                read = 1,
                status = Telephony.Sms.STATUS_NONE,
            ),
        )
        val mmsRows = mutableListOf(
            MmsRow(
                id = 300L,
                threadId = threadId,
                dateSec = 1_735_000_020L,
                msgBox = Telephony.Mms.MESSAGE_BOX_INBOX,
                read = 1,
            ),
        )
        val mmsParts = mutableListOf(
            MmsPartRow(
                partId = 701L,
                mmsId = 300L,
                contentType = "image/png",
                text = null,
            ),
        )
        val mmsAddrs = mutableListOf(
            MmsAddrRow(mmsId = 300L, address = "+15550155", type = 137),
        )

        ShadowContentResolver.registerProviderInternal("sms", FakeSmsContentProvider(smsRows))
        ShadowContentResolver.registerProviderInternal(
            "mms",
            FakeMmsContentProvider(mmsRows, mmsParts, mmsAddrs),
        )

        val gifFile = File(app.cacheDir, "thread_delete_test.gif").apply {
            writeBytes(buildValidGifBytes(minSizeBytes = 64))
        }
        val store = createStoreWithMmsOutcome()
        assertTrue(
            store.sendMms(
                address = "+15550155",
                mediaPath = gifFile.absolutePath,
                mimeType = "image/gif",
                caption = "Thread GIF",
            ),
        )
        val cachedSentMsg = store.getMessagesForThread(threadId).last { it.isMms }
        val savedFile = File(cachedSentMsg.mediaUri!!)
        assertTrue(savedFile.exists())
        assertEquals(1, store.cachedThreads.value.size)

        store.deleteThread(threadId)

        assertFalse(savedFile.exists())
        assertTrue(smsRows.isEmpty())
        assertTrue(mmsRows.isEmpty())
        assertTrue(mmsParts.isEmpty())
        assertTrue(mmsAddrs.isEmpty())
        assertTrue(store.getMessagesForThread(threadId).isEmpty())
        assertTrue(store.cachedThreads.value.isEmpty())
        assertTrue(store.getThreads().isEmpty())
    }

    private fun createStoreWithMmsOutcome(
        context: Context = app,
        resultCode: Int = Activity.RESULT_OK,
        httpStatus: Int = 200,
        carrierMaxMmsBytes: Int? = null,
    ): AndroidSmsStore {
        val smsManager = app.getSystemService(SmsManager::class.java)!!
        return AndroidSmsStore(
            context = context,
            nowEpochMs = { fixedNowMs },
            awaitMmsSent = { _, deferred ->
                val sentParams = Shadows.shadowOf(smsManager).lastSentMultimediaMessageParams!!
                val callbackIntent = Intent(Shadows.shadowOf(sentParams.sentIntent).savedIntent).apply {
                    if (httpStatus > 0) {
                        putExtra(SmsManager.EXTRA_MMS_HTTP_STATUS, httpStatus)
                    }
                }
                MmsSentReceiver().onReceiveWithResult(callbackIntent, resultCode)
                deferred.await()
            },
            carrierConfigProvider = {
                carrierMaxMmsBytes?.let { maxBytes ->
                    Bundle().apply {
                        putInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, maxBytes)
                    }
                }
            },
        )
    }

    private fun buildValidGifBytes(minSizeBytes: Int): ByteArray {
        // Minimal valid 1x1 GIF89a image (header, LSD, 2-color GCT, image descriptor, LZW data, trailer)
        val baseGif = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, // GIF89a
            0x01, 0x00, 0x01, 0x00,             // 1x1
            0x80.toByte(), 0x00, 0x00,          // GCT flag=1, 2 colors
            0x00, 0x00, 0x00,                   // Color 0: black
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), // Color 1: white
            0x2C, 0x00, 0x00, 0x00, 0x00,       // Image descriptor
            0x01, 0x00, 0x01, 0x00, 0x00,       // 1x1, no LCT
            0x02, 0x02, 0x44, 0x01, 0x00,       // LZW min code size=2, 2 bytes: clear(4), idx(0), EOI(5)
            0x3B,                               // Trailer
        )
        if (baseGif.size >= minSizeBytes) {
            return baseGif
        }
        return ByteArray(minSizeBytes).also { padded ->
            System.arraycopy(baseGif, 0, padded, 0, baseGif.size)
        }
    }

    private fun buildOversizedAnimatedGifBytes(
        width: Int,
        height: Int,
        frameCount: Int,
    ): ByteArray {
        val frames = List(frameCount) { frameIdx ->
            val argb = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val hash = ((x / 2) * 73856093) xor ((y / 2) * 19349663) xor ((frameIdx + 1) * 83492791)
                    val r = (hash ushr 16) and 0xFF
                    val g = (hash ushr 8) and 0xFF
                    val b = hash and 0xFF
                    argb[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            GifCompressor.DecodedFrame(argb = argb, delayCs = 10)
        }
        return GifCompressor.encode(width, height, frames)
    }

    private fun clearFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    private fun cleanMmsArtifacts() {
        app.cacheDir.listFiles { file ->
            file.name.startsWith("mms_out_") ||
                file.name.endsWith(".gif") ||
                file.name.endsWith(".jpg")
        }?.forEach { it.delete() }
        File(app.filesDir, "mms_media").deleteRecursively()
    }

    private data class SmsRow(
        val id: Long,
        val threadId: Long,
        val address: String,
        val body: String,
        val dateMs: Long,
        val type: Int,
        val read: Int,
        val status: Int,
    )

    private data class MmsRow(
        val id: Long,
        val threadId: Long,
        val dateSec: Long,
        val msgBox: Int,
        val read: Int,
    )

    private data class MmsPartRow(
        val partId: Long,
        val mmsId: Long,
        val contentType: String,
        val text: String?,
    )

    private data class MmsAddrRow(
        val mmsId: Long,
        val address: String,
        val type: Int,
    )

    private class FakeSmsContentProvider(
        private val rows: MutableList<SmsRow>,
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val targetThreadId = selectionArgs?.firstOrNull()?.toLongOrNull()
            val filtered = if (targetThreadId != null) {
                rows.filter { it.threadId == targetThreadId }
            } else {
                rows
            }
            val cursor = MatrixCursor(
                arrayOf(
                    Telephony.Sms._ID,
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.TYPE,
                    Telephony.Sms.READ,
                    Telephony.Sms.STATUS,
                ),
            )
            for (row in filtered) {
                cursor.addRow(
                    arrayOf<Any>(
                        row.id,
                        row.threadId,
                        row.address,
                        row.body,
                        row.dateMs,
                        row.type,
                        row.read,
                        row.status,
                    ),
                )
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val targetId = selectionArgs?.firstOrNull()?.toLongOrNull() ?: return 0
            val before = rows.size
            when {
                selection?.contains(Telephony.Sms.THREAD_ID) == true -> {
                    rows.removeAll { it.threadId == targetId }
                }
                selection?.contains(Telephony.Sms._ID) == true -> {
                    rows.removeAll { it.id == targetId }
                }
            }
            return before - rows.size
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private class FakeMmsContentProvider(
        private val mmsRows: MutableList<MmsRow>,
        private val partRows: MutableList<MmsPartRow>,
        private val addrRows: MutableList<MmsAddrRow> = mutableListOf(),
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            if (uri == Telephony.Mms.Part.CONTENT_URI) {
                val targetMmsId = selectionArgs?.firstOrNull()?.toLongOrNull()
                val filtered = if (targetMmsId != null) {
                    partRows.filter { it.mmsId == targetMmsId }
                } else {
                    partRows
                }
                val cursor = MatrixCursor(
                    arrayOf(
                        Telephony.Mms.Part._ID,
                        Telephony.Mms.Part.CONTENT_TYPE,
                        Telephony.Mms.Part.TEXT,
                    ),
                )
                for (part in filtered) {
                    cursor.addRow(arrayOf<Any?>(part.partId, part.contentType, part.text))
                }
                return cursor
            }

            if (uri.pathSegments.size == 2 && uri.pathSegments[1] == "addr") {
                val targetMmsId = uri.pathSegments[0].toLongOrNull()
                val filtered = if (targetMmsId != null) {
                    addrRows.filter { it.mmsId == targetMmsId }
                } else {
                    emptyList()
                }
                val cursor = MatrixCursor(
                    arrayOf(
                        Telephony.Mms.Addr.ADDRESS,
                        Telephony.Mms.Addr.TYPE,
                    ),
                )
                for (addr in filtered) {
                    cursor.addRow(arrayOf<Any>(addr.address, addr.type))
                }
                return cursor
            }

            if (uri == Telephony.Mms.CONTENT_URI) {
                val targetThreadId = selectionArgs?.firstOrNull()?.toLongOrNull()
                val filtered = if (targetThreadId != null) {
                    mmsRows.filter { it.threadId == targetThreadId }
                } else {
                    mmsRows
                }
                val cursor = MatrixCursor(
                    arrayOf(
                        Telephony.Mms._ID,
                        Telephony.Mms.THREAD_ID,
                        Telephony.Mms.DATE,
                        Telephony.Mms.MESSAGE_BOX,
                        Telephony.Mms.READ,
                    ),
                )
                for (row in filtered) {
                    cursor.addRow(
                        arrayOf<Any>(
                            row.id,
                            row.threadId,
                            row.dateSec,
                            row.msgBox,
                            row.read,
                        ),
                    )
                }
                return cursor
            }

            return null
        }

        val insertedUris: MutableList<Uri> = mutableListOf()

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            insertedUris += uri
            return null
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            if (uri != Telephony.Mms.CONTENT_URI) return 0
            val targetValue = selectionArgs?.firstOrNull()?.toLongOrNull() ?: return 0
            return when {
                selection?.contains("thread_id") == true -> {
                    val removedIds = mmsRows.filter { it.threadId == targetValue }.map { it.id }.toSet()
                    mmsRows.removeAll { it.threadId == targetValue }
                    partRows.removeAll { it.mmsId in removedIds }
                    addrRows.removeAll { it.mmsId in removedIds }
                    removedIds.size
                }
                selection?.contains("_id") == true -> {
                    val before = mmsRows.size
                    mmsRows.removeAll { it.id == targetValue }
                    partRows.removeAll { it.mmsId == targetValue }
                    addrRows.removeAll { it.mmsId == targetValue }
                    before - mmsRows.size
                }
                else -> 0
            }
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
