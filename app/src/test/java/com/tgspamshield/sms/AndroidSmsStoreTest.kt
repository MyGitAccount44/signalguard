package com.tgspamshield.sms

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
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
        cleanMmsArtifacts()
        app.getSystemService(SmsManager::class.java)?.let { manager ->
            Shadows.shadowOf(manager).clearLastSentMultimediaMessageParams()
        }
    }

    @After
    fun tearDown() {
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

        val store = AndroidSmsStore(app, nowEpochMs = { fixedNowMs })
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
    fun sendMmsRejectsOversizedGifGracefullyReturningFalse() = runTest {
        val oversizedGif = File(app.cacheDir, "oversized.gif").apply {
            writeBytes(ByteArray(1_572_865) { 0x47 })
        }

        val store = AndroidSmsStore(app, nowEpochMs = { fixedNowMs })
        val sent = store.sendMms(
            address = "+15550100",
            mediaPath = oversizedGif.absolutePath,
            mimeType = "image/gif",
            caption = "Too large",
        )

        assertFalse(sent)

        val pduFiles = app.cacheDir.listFiles { file ->
            file.name.startsWith("mms_out_") && file.name.endsWith(".pdu")
        }.orEmpty()
        assertTrue(pduFiles.isEmpty())

        val smsManager = app.getSystemService(SmsManager::class.java)
        assertNotNull(smsManager)
        assertNull(Shadows.shadowOf(smsManager!!).lastSentMultimediaMessageParams)
        assertTrue(store.getMessagesForThread(0L).isEmpty())
    }

    @Test
    fun getMessagesForThreadMergesSmsAndMmsChronologicallyWithMediaFields() = runTest {
        val threadId = 42L
        val smsRows = listOf(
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
        val mmsRows = listOf(
            MmsRow(
                id = 20L,
                threadId = threadId,
                dateSec = 1_735_000_010L,
                msgBox = Telephony.Mms.MESSAGE_BOX_INBOX,
                read = 1,
            ),
        )
        val mmsParts = listOf(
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

    private fun cleanMmsArtifacts() {
        app.cacheDir.listFiles { file ->
            file.name.startsWith("mms_out_") || file.name.endsWith(".gif")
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

    private class FakeSmsContentProvider(
        private val rows: List<SmsRow>,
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
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private class FakeMmsContentProvider(
        private val mmsRows: List<MmsRow>,
        private val partRows: List<MmsPartRow>,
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

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
