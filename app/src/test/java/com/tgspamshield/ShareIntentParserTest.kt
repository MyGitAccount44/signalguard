package com.tgspamshield

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
class ShareIntentParserTest {

    private lateinit var context: Application
    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        cacheDir = createTempDirectory("share_parser_test_").toFile()
    }

    @After
    fun tearDown() {
        cacheDir.deleteRecursively()
    }

    @Test
    fun parseShareIntentExtractsPlainText() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "  https://example.com/article  ")
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertEquals(
            PendingSharePayload(
                text = "https://example.com/article",
                mediaFilePath = null,
                mimeType = "text/plain",
            ),
            payload,
        )
    }

    @Test
    fun parseShareIntentPrependsSubjectWhenNotAlreadyInTextAndAvoidsDuplication() {
        val separateSubjectIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "SignalGuard Release")
            putExtra(Intent.EXTRA_TEXT, "https://example.com/v1.5.0")
        }
        val separatePayload = parseShareIntent(separateSubjectIntent, context.contentResolver, cacheDir)
        assertEquals("SignalGuard Release\nhttps://example.com/v1.5.0", separatePayload?.text)

        val containedSubjectIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "SignalGuard Release")
            putExtra(Intent.EXTRA_TEXT, "Check out SignalGuard Release at https://example.com")
        }
        val containedPayload = parseShareIntent(containedSubjectIntent, context.contentResolver, cacheDir)
        assertEquals(
            "Check out SignalGuard Release at https://example.com",
            containedPayload?.text,
        )
    }

    @Test
    fun parseShareIntentCopiesGifStreamToCacheDirUsingResolverMimeTypeAndPreservesCaption() {
        val gifBytes = "GIF89a\u0001\u0000\u0001\u0000\u0000\u0000\u0000;".toByteArray()
        val sourceFile = File(cacheDir, "source_anim.gif").apply { writeBytes(gifBytes) }
        val authority = "com.tgspamshield.test.share.gif"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor? = null

            override fun getType(uri: Uri): String = "image/gif"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.apply {
            attachInfo(context, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val uri = Uri.parse("content://$authority/item/1")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "Funny GIF")
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertNotNull(payload)
        assertEquals("Funny GIF", payload!!.text)
        assertEquals("image/gif", payload.mimeType)
        val copiedPath = payload.mediaFilePath
        assertNotNull(copiedPath)
        val copiedFile = File(copiedPath!!)
        assertTrue(copiedFile.exists())
        assertTrue(copiedFile.name.startsWith("shared_"))
        assertTrue(copiedFile.name.endsWith(".gif"))
        assertArrayEquals(gifBytes, copiedFile.readBytes())
    }

    @Test
    fun parseShareIntentCopiesJpegStreamToCacheDirWithIntentMimeFallback() {
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val uri = Uri.parse("content://com.tgspamshield.test.share.jpeg/photo/7")
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            uri,
            ByteArrayInputStream(jpegBytes),
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertNotNull(payload)
        assertNull(payload!!.text)
        assertEquals("image/jpeg", payload.mimeType)
        val copiedFile = File(payload.mediaFilePath!!)
        assertTrue(copiedFile.exists())
        assertTrue(copiedFile.name.startsWith("shared_"))
        assertTrue(copiedFile.name.endsWith(".jpg"))
        assertArrayEquals(jpegBytes, copiedFile.readBytes())
    }

    @Test
    fun parseShareIntentIgnoresNonSendIntentsEmptyPayloadsAndSmsSchemes() {
        assertNull(parseShareIntent(null, context.contentResolver, cacheDir))
        assertNull(parseShareIntent(Intent(Intent.ACTION_MAIN), context.contentResolver, cacheDir))
        assertNull(
            parseShareIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                context.contentResolver,
                cacheDir,
            ),
        )
        assertNull(
            parseShareIntent(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "   ")
                },
                context.contentResolver,
                cacheDir,
            ),
        )
        assertNull(
            parseShareIntent(
                Intent(Intent.ACTION_SEND, Uri.parse("smsto:+15550100")).apply {
                    putExtra(Intent.EXTRA_TEXT, "Hello")
                },
                context.contentResolver,
                cacheDir,
            ),
        )
    }

    @Test
    fun parseShareIntentCopiesApkPreservingOriginalFilenameSizeAndSharedSubdir() {
        val apkBytes = ByteArray(2048) { idx -> (idx % 251).toByte() }
        val sourceFile = File(cacheDir, "raw_source_blob").apply { writeBytes(apkBytes) }
        val authority = "com.tgspamshield.test.share.apk"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor {
                val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                val cursor = MatrixCursor(cols)
                val row = cols.map { col ->
                    when (col) {
                        OpenableColumns.DISPLAY_NAME -> "signalguard-v1.5.0.apk"
                        OpenableColumns.SIZE -> apkBytes.size.toLong()
                        else -> null
                    }
                }.toTypedArray()
                cursor.addRow(row)
                return cursor
            }

            override fun getType(uri: Uri): String = "application/vnd.android.package-archive"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.apply {
            attachInfo(context, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val uri = Uri.parse("content://$authority/downloads/42")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertNotNull(payload)
        assertEquals("application/vnd.android.package-archive", payload!!.mimeType)
        assertEquals("signalguard-v1.5.0.apk", payload.fileName)
        assertEquals(apkBytes.size.toLong(), payload.fileSizeBytes)
        val copiedPath = payload.mediaFilePath
        assertNotNull(copiedPath)
        val copiedFile = File(copiedPath!!)
        assertTrue(copiedFile.exists())
        assertEquals("signalguard-v1.5.0.apk", copiedFile.name)
        val timestampDir = copiedFile.parentFile
        assertNotNull(timestampDir)
        assertTrue(timestampDir!!.name.toLongOrNull() != null)
        val sharedRootDir = timestampDir.parentFile
        assertNotNull(sharedRootDir)
        assertEquals("shared", sharedRootDir!!.name)
        assertEquals(cacheDir, sharedRootDir.parentFile)
        assertArrayEquals(apkBytes, copiedFile.readBytes())
    }

    @Test
    fun parseShareIntentSanitizesUnsafeDisplayNameAndFallsBackToCopiedLength() {
        val pdfBytes = "%PDF-1.4\ntest-content".toByteArray()
        val sourceFile = File(cacheDir, "raw_pdf_blob").apply { writeBytes(pdfBytes) }
        val authority = "com.tgspamshield.test.share.pdf"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor {
                val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
                cursor.addRow(arrayOf("../../bad\u0000name/report..pdf", null))
                return cursor
            }

            override fun getType(uri: Uri): String = "application/pdf"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.apply {
            attachInfo(context, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val uri = Uri.parse("content://$authority/item/9")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertNotNull(payload)
        assertEquals("application/pdf", payload!!.mimeType)
        assertEquals(pdfBytes.size.toLong(), payload.fileSizeBytes)
        val copiedFile = File(payload.mediaFilePath!!)
        assertTrue(copiedFile.exists())
        assertTrue(!copiedFile.name.contains("/"))
        assertTrue(!copiedFile.name.contains("\\"))
        assertTrue(!copiedFile.name.contains(".."))
        assertTrue(!copiedFile.name.contains("\u0000"))
        assertEquals("shared", copiedFile.parentFile?.parentFile?.name)
        assertArrayEquals(pdfBytes, copiedFile.readBytes())
    }

    @Test
    fun parseShareIntentExtractsAllStreamUrisForActionSendMultipleAndPreservesCaption() {
        val bytes1 = byteArrayOf(1, 2, 3, 4)
        val bytes2 = byteArrayOf(5, 6, 7, 8, 9)
        val bytes3 = byteArrayOf(10, 11, 12)
        val uri1 = Uri.parse("content://com.tgspamshield.test.share.multi/img/1")
        val uri2 = Uri.parse("content://com.tgspamshield.test.share.multi/img/2")
        val uri3 = Uri.parse("content://com.tgspamshield.test.share.multi/img/3")
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerInputStream(uri1, ByteArrayInputStream(bytes1))
        shadowResolver.registerInputStream(uri2, ByteArrayInputStream(bytes2))
        shadowResolver.registerInputStream(uri3, ByteArrayInputStream(bytes3))

        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri1, uri2, uri3))
            putExtra(Intent.EXTRA_TEXT, "Vacation pics")
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertNotNull(payload)
        assertEquals("Vacation pics", payload!!.text)
        assertEquals(3, payload.mediaItems.size)
        assertEquals(3, payload.allMediaItems.size)
        assertEquals(payload.mediaItems[0].filePath, payload.mediaFilePath)
        assertEquals("image/jpeg", payload.mediaItems[0].mimeType)
        assertArrayEquals(bytes1, File(payload.mediaItems[0].filePath).readBytes())
        assertArrayEquals(bytes2, File(payload.mediaItems[1].filePath).readBytes())
        assertArrayEquals(bytes3, File(payload.mediaItems[2].filePath).readBytes())
    }

    @Test
    fun parseShareIntentMultipleFallsBackToTextWhenNoStreamsReadable() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                arrayListOf(Uri.parse("content://com.tgspamshield.test.missing/1")),
            )
            putExtra(Intent.EXTRA_TEXT, "Fallback caption")
        }

        val payload = parseShareIntent(intent, context.contentResolver, cacheDir)

        assertNotNull(payload)
        assertEquals("Fallback caption", payload!!.text)
        assertNull(payload.mediaFilePath)
        assertTrue(payload.mediaItems.isEmpty())
    }
}
