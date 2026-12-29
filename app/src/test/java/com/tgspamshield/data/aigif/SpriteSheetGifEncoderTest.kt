package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import com.tgspamshield.domain.sms.GifCompressor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpriteSheetGifEncoderTest {

    @Test
    fun slices2x2SpriteSheetIntoFourOrderedFramesWithValidGif89aBytes() {
        val width = 200
        val height = 200
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = when {
                    y < 100 && x < 100 -> Color.RED // top-left
                    y < 100 && x >= 100 -> Color.GREEN // top-right
                    y >= 100 && x < 100 -> Color.BLUE // bottom-left
                    else -> Color.YELLOW // bottom-right
                }
            }
        }
        val sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        sheet.setPixels(pixels, 0, width, 0, 0, width, height)

        val encoded = SpriteSheetGifEncoder.encode(sheet)
        sheet.recycle()

        assertEquals(320, encoded.width)
        assertEquals(320, encoded.height)
        assertTrue(encoded.bytes.size > 100)
        assertEquals("GIF89a", String(encoded.bytes, 0, 6, Charsets.US_ASCII))
        assertEquals(0x3B.toByte(), encoded.bytes.last())

        val decoded = GifCompressor.decode(encoded.bytes)
        assertNotNull(decoded)
        assertEquals(320, decoded!!.width)
        assertEquals(320, decoded.height)
        assertEquals(4, decoded.frames.size)
        decoded.frames.forEach { frame ->
            assertEquals(SpriteSheetGifEncoder.DEFAULT_DELAY_CS, frame.delayCs)
        }

        val centerIdx = 160 * 320 + 160
        assertEquals(Color.RED, decoded.frames[0].argb[centerIdx])
        assertEquals(Color.GREEN, decoded.frames[1].argb[centerIdx])
        assertEquals(Color.BLUE, decoded.frames[2].argb[centerIdx])
        assertEquals(Color.YELLOW, decoded.frames[3].argb[centerIdx])
    }
}
