package com.tgspamshield.domain.aigif

import com.tgspamshield.domain.sms.GifCompressor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Gif89aBuilderTest {

    @Test
    fun encodesMultiFrameGifWithValidHeaderTrailerAndDecodableFrames() {
        val width = 16
        val height = 16
        val pixelCount = width * height
        val redFrame = IntArray(pixelCount) { 0xFFFF0000.toInt() }
        val greenFrame = IntArray(pixelCount) { 0xFF00FF00.toInt() }
        val blueFrame = IntArray(pixelCount) { 0xFF0000FF.toInt() }

        val gifBytes = Gif89aBuilder.encodeFramesToGif89a(
            frames = listOf(redFrame, greenFrame, blueFrame),
            width = width,
            height = height,
            delayCs = 15,
        )

        assertTrue(gifBytes.size > 20)
        assertEquals("GIF89a", String(gifBytes, 0, 6, Charsets.US_ASCII))
        assertEquals(0x3B.toByte(), gifBytes.last())

        val decoded = GifCompressor.decode(gifBytes)
        assertNotNull(decoded)
        assertEquals(width, decoded!!.width)
        assertEquals(height, decoded.height)
        assertEquals(3, decoded.frames.size)
        decoded.frames.forEach { frame ->
            assertEquals(15, frame.delayCs)
        }
    }
}
