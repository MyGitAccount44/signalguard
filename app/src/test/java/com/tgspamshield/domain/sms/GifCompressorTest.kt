package com.tgspamshield.domain.sms

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GifCompressorTest {

    @Test
    fun alreadySmallValidGifPassesThroughUnchanged() {
        val smallGif = buildSyntheticAnimatedGif(width = 32, height = 32, frameCount = 3, delayCs = 10)
        val result = GifCompressor.compressToFit(smallGif, maxBytes = smallGif.size + 1024)

        assertNotNull(result)
        assertSame(smallGif, result)
        assertArrayEquals(smallGif, result)
    }

    @Test
    fun invalidCorruptAndEmptyInputsReturnNull() {
        assertNull(GifCompressor.compressToFit(byteArrayOf(), maxBytes = 10_000))
        assertNull(GifCompressor.compressToFit("not a gif".toByteArray(), maxBytes = 10_000))
        assertNull(GifCompressor.compressToFit("GIF89a".toByteArray(), maxBytes = 10_000))

        // Valid header + LSD with 0 width -> invalid
        val zeroWidthGif = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            0x00, 0x00, 0x10, 0x00,
            0x00, 0x00, 0x00,
            0x3B,
        )
        assertNull(GifCompressor.compressToFit(zeroWidthGif, maxBytes = 10_000))

        // Huge dimensions > 4096 -> rejected safely
        val hugeDimGif = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            0x88.toByte(), 0x13, 0x88.toByte(), 0x13, // 5000 x 5000
            0x00, 0x00, 0x00,
            0x3B,
        )
        assertNull(GifCompressor.compressToFit(hugeDimGif, maxBytes = 10_000))

        // Zero-frame GIF (header + LSD + trailer only) -> invalid
        val zeroFrameGif = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            0x01, 0x00, 0x01, 0x00,
            0x00, 0x00, 0x00,
            0x3B,
        )
        assertNull(GifCompressor.compressToFit(zeroFrameGif, maxBytes = 10_000))

        // Non-positive maxBytes -> null
        val validGif = buildSyntheticAnimatedGif(width = 16, height = 16, frameCount = 2, delayCs = 10)
        assertNull(GifCompressor.compressToFit(validGif, maxBytes = 0))
        assertNull(GifCompressor.compressToFit(validGif, maxBytes = -100))
    }

    @Test
    fun oversizedMultiFrameAnimatedGifCompressesToFitAndPreservesAnimation() {
        val rawGif = buildSyntheticAnimatedGif(
            width = 240,
            height = 240,
            frameCount = 6,
            delayCs = 10,
            complexPattern = true,
        )
        // Target roughly 45% of raw size so compression ladder must shrink & re-encode
        val maxBytes = (rawGif.size * 45) / 100
        assertTrue("Synthetic GIF (${rawGif.size}) should exceed maxBytes ($maxBytes)", rawGif.size > maxBytes)

        val compressed = GifCompressor.compressToFit(rawGif, maxBytes = maxBytes)
        assertNotNull("Expected compressed GIF under $maxBytes bytes", compressed)
        val output = compressed!!

        assertTrue(
            "Compressed size ${output.size} must be <= $maxBytes",
            output.size <= maxBytes,
        )
        assertEquals("GIF89a", String(output, 0, 6, Charsets.US_ASCII))
        assertEquals(0x3B, output.last().toInt() and 0xFF)
        assertTrue(
            "Compressed GIF should include NETSCAPE2.0 loop extension",
            containsAsciiBytes(output, "NETSCAPE2.0"),
        )

        val decoded = GifCompressor.decode(output)
        assertNotNull("Compressed GIF should decode cleanly", decoded)
        assertTrue("Decoded width ${decoded!!.width} should be <= 360", decoded.width <= 360)
        assertTrue("Decoded height ${decoded.height} should be <= 360", decoded.height <= 360)
        assertTrue(
            "Compressed animated GIF should retain >= 2 frames (was ${decoded.frames.size})",
            decoded.frames.size >= 2,
        )
        assertTrue(
            "All decoded frames must have non-zero delays",
            decoded.frames.all { it.delayCs > 0 },
        )
    }

    @Test
    fun largeDimensionAnimatedGifCapsMaxDimensionAt360AndPreservesDuration() {
        val rawGif = buildSyntheticAnimatedGif(
            width = 640,
            height = 320,
            frameCount = 4,
            delayCs = 12,
            complexPattern = true,
        )
        // Force at least pass 1 (0.75x of 640x320 = 480x240 -> capped to 360x180)
        val maxBytes = rawGif.size - 1
        val compressed = GifCompressor.compressToFit(rawGif, maxBytes = maxBytes)

        assertNotNull(compressed)
        assertTrue(compressed!!.size <= maxBytes)

        val decoded = GifCompressor.decode(compressed)
        assertNotNull(decoded)
        assertTrue(decoded!!.width <= 360)
        assertTrue(decoded.height <= 360)
        assertTrue(decoded.frames.size >= 2)

        val originalDuration = 4 * 12
        val compressedDuration = decoded.frames.sumOf { it.delayCs }
        assertTrue(
            "Compressed total duration ($compressedDuration cs) should stay close to original ($originalDuration cs)",
            kotlin.math.abs(compressedDuration - originalDuration) <= 4,
        )
    }

    @Test
    fun impossibleMaxBytesReturnsNull() {
        val gif = buildSyntheticAnimatedGif(width = 64, height = 64, frameCount = 4, delayCs = 10)
        assertNull(GifCompressor.compressToFit(gif, maxBytes = 10))
    }

    @Test
    fun decodeHandlesInterlacedGifAndDisposalMethods() {
        val interlacedGif = buildInterlacedTwoFrameGif()
        val decoded = GifCompressor.decode(interlacedGif)

        assertNotNull(decoded)
        assertEquals(4, decoded!!.width)
        assertEquals(8, decoded.height)
        assertEquals(2, decoded.frames.size)
        assertEquals(15, decoded.frames[0].delayCs)
        assertEquals(20, decoded.frames[1].delayCs)
        // Frame 0 had color index 1 (red) across all pixels
        assertEquals(0xFFFF0000.toInt(), decoded.frames[0].argb[0])
        // Frame 1 used disposal=2 on frame 0 and had transparent pixel at (0,0), so (0,0) becomes transparent (0)
        assertEquals(0, decoded.frames[1].argb[0])
        // Frame 1 pixel (1,0) had color index 2 (green)
        assertEquals(0xFF00FF00.toInt(), decoded.frames[1].argb[1])
    }

    private fun buildSyntheticAnimatedGif(
        width: Int,
        height: Int,
        frameCount: Int,
        delayCs: Int,
        complexPattern: Boolean = false,
    ): ByteArray {
        val frames = List(frameCount) { frameIdx ->
            val argb = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val color = if (complexPattern) {
                        val hash = ((x / 2) * 73856093) xor ((y / 2) * 19349663) xor ((frameIdx + 1) * 83492791)
                        val r = ((hash ushr 16) and 0xFF)
                        val g = ((hash ushr 8) and 0xFF)
                        val b = (hash and 0xFF)
                        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    } else {
                        val stripe = ((x + y + frameIdx * 11) / 8) % 3
                        when (stripe) {
                            0 -> 0xFFFF3333.toInt()
                            1 -> 0xFF33FF33.toInt()
                            else -> 0xFF3333FF.toInt()
                        }
                    }
                    argb[y * width + x] = color
                }
            }
            GifCompressor.DecodedFrame(argb = argb, delayCs = delayCs)
        }
        return GifCompressor.encode(width, height, frames)
    }

    private fun buildInterlacedTwoFrameGif(): ByteArray {
        // Minimal 4x8 interlaced 2-frame GIF89a with 4-color GCT:
        // 0: black, 1: red, 2: green, 3: blue
        val out = java.io.ByteArrayOutputStream()
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // LSD: 4x8, GCT flag=1, 4 colors (size=1 -> 2^(1+1)=4)
        out.write(byteArrayOf(0x04, 0x00, 0x08, 0x00, 0x91.toByte(), 0x00, 0x00))
        // GCT: black, red, green, blue
        out.write(
            byteArrayOf(
                0x00, 0x00, 0x00,
                0xFF.toByte(), 0x00, 0x00,
                0x00, 0xFF.toByte(), 0x00,
                0x00, 0x00, 0xFF.toByte(),
            ),
        )
        // Frame 0: GCE disposal=2, delay=15cs, no transparency
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x08, 0x0F, 0x00, 0x00, 0x00))
        // Image descriptor: 0,0, 4x8, interlaced=1 (0x40)
        out.write(byteArrayOf(0x2C, 0x00, 0x00, 0x00, 0x00, 0x04, 0x00, 0x08, 0x00, 0x40))
        // Uncompressed-like LZW codes with minCodeSize=2 (clear=4, eoi=5): 32 pixels of index 1
        writeSimpleLzw(out, minCodeSize = 2, pixels = IntArray(32) { 1 })

        // Frame 1: GCE disposal=1, transparency=1 (index 0), delay=20cs
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x05, 0x14, 0x00, 0x00, 0x00))
        // Image descriptor: 0,0, 4x8, non-interlaced
        out.write(byteArrayOf(0x2C, 0x00, 0x00, 0x00, 0x00, 0x04, 0x00, 0x08, 0x00, 0x00))
        val frame1Pixels = IntArray(32) { idx -> if (idx == 0) 0 else 2 }
        writeSimpleLzw(out, minCodeSize = 2, pixels = frame1Pixels)

        out.write(0x3B)
        return out.toByteArray()
    }

    private fun writeSimpleLzw(out: java.io.ByteArrayOutputStream, minCodeSize: Int, pixels: IntArray) {
        // Emit clear code before every pixel so 3-bit codes stay fixed width for this tiny test fixture
        out.write(minCodeSize)
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        val codeBits = minCodeSize + 1
        var accum = 0
        var bits = 0
        val buf = java.io.ByteArrayOutputStream()

        fun emit(code: Int) {
            accum = accum or (code shl bits)
            bits += codeBits
            while (bits >= 8) {
                buf.write(accum and 0xFF)
                accum = accum ushr 8
                bits -= 8
            }
        }

        emit(clearCode)
        for (p in pixels) {
            emit(p)
            emit(clearCode)
        }
        emit(eoiCode)
        if (bits > 0) {
            buf.write(accum and 0xFF)
        }
        val bytes = buf.toByteArray()
        out.write(bytes.size)
        out.write(bytes)
        out.write(0x00)
    }

    private fun containsAsciiBytes(haystack: ByteArray, needle: String): Boolean {
        val target = needle.toByteArray(Charsets.US_ASCII)
        if (target.isEmpty() || haystack.size < target.size) return false
        outer@ for (i in 0..(haystack.size - target.size)) {
            for (j in target.indices) {
                if (haystack[i + j] != target[j]) continue@outer
            }
            return true
        }
        return false
    }
}
