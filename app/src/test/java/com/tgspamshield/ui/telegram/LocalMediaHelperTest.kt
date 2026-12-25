package com.tgspamshield.ui.telegram

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowBitmapFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LocalMediaHelperTest {

    @Before
    fun setUp() {
        LocalBitmapCache.clear()
        ShadowBitmapFactory.setAllowInvalidImageData(false)
    }

    @After
    fun tearDown() {
        ShadowBitmapFactory.reset()
        LocalBitmapCache.clear()
    }

    @Test
    fun loadDownsampledBitmapFromSourceDecodesContentUriAndCachesResult() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourceBitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        val pngBytes = ByteArrayOutputStream().use { out ->
            assertTrue(sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            out.toByteArray()
        }
        sourceBitmap.recycle()

        val uri = Uri.parse("content://mms/part/42")
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            uri,
            ByteArrayInputStream(pngBytes),
        )

        val decoded = LocalBitmapCache.loadDownsampledBitmapFromSource(
            context = context,
            source = uri.toString(),
            maxDimensionPx = 64,
        )

        assertNotNull(decoded)
        assertTrue(decoded!!.width <= 64)
        assertTrue(decoded.height <= 64)

        val cached = LocalBitmapCache.getCached(uri.toString(), 64)
        assertSame(decoded, cached)

        val secondLoad = LocalBitmapCache.loadDownsampledBitmapFromSource(
            context = context,
            source = uri.toString(),
            maxDimensionPx = 64,
        )
        assertSame(decoded, secondLoad)
    }

    @Test
    fun loadDownsampledBitmapFromSourceReturnsNullWhenContentUriMissingOrBlank() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()

        assertNull(LocalBitmapCache.loadDownsampledBitmapFromSource(context, "", maxDimensionPx = 512))
        assertNull(
            LocalBitmapCache.loadDownsampledBitmapFromSource(
                context = context,
                source = "content://mms/part/9999",
                maxDimensionPx = 512,
            ),
        )
    }

    @Test
    fun loadDownsampledBitmapFromSourceDelegatesFilePaths() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val tempFile = File.createTempFile("local_media_test_", ".png")
        try {
            val sourceBitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            tempFile.outputStream().use { out ->
                assertTrue(sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            sourceBitmap.recycle()

            val decoded = LocalBitmapCache.loadDownsampledBitmapFromSource(
                context = context,
                source = tempFile.absolutePath,
                maxDimensionPx = 32,
            )

            assertNotNull(decoded)
            assertEquals(32, decoded!!.width)
            assertEquals(32, decoded.height)
            assertSame(decoded, LocalBitmapCache.getCached(tempFile.absolutePath, 32))
        } finally {
            tempFile.delete()
        }
    }
}
