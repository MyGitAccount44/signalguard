package com.tgspamshield.ui.telegram

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowToast
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DocumentOpenerTest {

    @Before
    fun setUp() {
        clearFileProviderCache()
    }

    @After
    fun tearDown() {
        clearFileProviderCache()
    }

    private fun clearFileProviderCache() {
        val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
        field.isAccessible = true
        val cache = field.get(null) as? MutableMap<*, *>
        synchronized(cache ?: return) {
            cache.clear()
        }
    }

    @Test
    fun openDownloadedDocumentShowsToastAndReturnsFalseWhenFileMissing() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        ShadowToast.reset()

        val result = openDownloadedDocument(
            context = context,
            filePath = File(context.cacheDir, "does_not_exist_inspection.pdf").absolutePath,
            mimeType = "application/pdf",
        )

        assertFalse(result)
        assertEquals("Document file is missing.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun openDownloadedDocumentLaunchesActionViewWithFileProviderUriAndReadGrant() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val docsDir = File(context.cacheDir, "tdlib_files/documents").apply { mkdirs() }
        val pdfFile = File(docsDir, "inspection.pdf").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46))
        }
        try {
            val shadowPm = Shadows.shadowOf(context.packageManager)
            val component = android.content.ComponentName("com.example.viewer", "com.example.viewer.PdfActivity")
            val activityInfo = ActivityInfo().apply {
                packageName = component.packageName
                name = component.className
                exported = true
            }
            @Suppress("DEPRECATION")
            shadowPm.addOrUpdateActivity(activityInfo)
            val filter = IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataType("application/pdf")
            }
            shadowPm.addIntentFilterForActivity(component, filter)

            val launched = openDownloadedDocument(
                context = context,
                filePath = pdfFile.absolutePath,
                mimeType = "application/pdf",
            )

            assertTrue(launched)
            val startedIntent = Shadows.shadowOf(context).nextStartedActivity
            assertNotNull(startedIntent)
            assertEquals(Intent.ACTION_CHOOSER, startedIntent.action)
            @Suppress("DEPRECATION")
            val targetIntent = startedIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertNotNull(targetIntent)
            assertEquals(Intent.ACTION_VIEW, targetIntent!!.action)
            assertEquals("application/pdf", targetIntent.type)
            assertEquals("content", targetIntent.data?.scheme)
            assertEquals("${context.packageName}.fileprovider", targetIntent.data?.authority)
            assertTrue((targetIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        } finally {
            pdfFile.delete()
        }
    }

    @Test
    fun openDownloadedDocumentShowsFriendlyToastWhenNoViewerInstalled() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val docsDir = File(context.filesDir, "tdlib_docs").apply { mkdirs() }
        val customFile = File(docsDir, "archive.customext").apply {
            writeText("data")
        }
        val throwingContext = object : android.content.ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                throw android.content.ActivityNotFoundException("No viewer installed")
            }
        }
        try {
            ShadowToast.reset()
            val launched = openDownloadedDocument(
                context = throwingContext,
                filePath = customFile.absolutePath,
                mimeType = "application/x-unknown-customext",
            )

            assertFalse(launched)
            assertTrue(ShadowToast.getTextOfLatestToast().orEmpty().contains("No app installed"))
        } finally {
            customFile.delete()
        }
    }
}
