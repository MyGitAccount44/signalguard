package com.tgspamshield.domain.messaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceWaveformCodecTest {

    @Test
    fun encodeAndDecodeEmptyInputsReturnEmptyCollections() {
        assertEquals(0, VoiceWaveformCodec.encodeTdLibWaveform(emptyList()).size)
        assertTrue(VoiceWaveformCodec.decodeTdLibWaveform(ByteArray(0)).isEmpty())
        assertTrue(VoiceWaveformCodec.decodeTdLibWaveform(byteArrayOf(0x1F), targetBars = 0).isEmpty())
        assertTrue(VoiceWaveformCodec.decodeTdLibWaveform(byteArrayOf(0x1F), targetBars = -3).isEmpty())
    }

    @Test
    fun encodeClampsOutOfRangeValuesAndRoundTrips5BitSamples() {
        val sevenSamples = listOf(0f, 0.2f, 0.4f, 0.5f, 0.6f, 0.8f, 1.0f)
        assertEquals((7 * 5 + 7) / 8, VoiceWaveformCodec.encodeTdLibWaveform(sevenSamples).size)

        // 8 samples * 5 bits = 40 bits = 5 bytes exact (no trailing phantom padding sample)
        val input = listOf(-0.5f, 0f, 0.2f, 0.4f, 0.6f, 0.8f, 1.0f, 2.5f)
        val encoded = VoiceWaveformCodec.encodeTdLibWaveform(input)
        assertEquals((input.size * 5 + 7) / 8, encoded.size)

        val decoded = VoiceWaveformCodec.decodeTdLibWaveform(encoded, targetBars = input.size)
        assertEquals(input.size, decoded.size)

        val expected = listOf(0f, 0f, 0.2f, 0.4f, 0.6f, 0.8f, 1.0f, 1.0f)
        expected.forEachIndexed { index, target ->
            assertEquals(
                "Sample $index mismatch",
                target,
                decoded[index],
                1f / 31f + 0.001f,
            )
        }
    }

    @Test
    fun encodeDownsamplesLongAmplitudeListsToAtMost100SamplesAndResamplesToTargetBars() {
        val longAmplitudes = List(250) { i -> (i % 10) / 9f }
        val encoded = VoiceWaveformCodec.encodeTdLibWaveform(longAmplitudes)
        // 100 samples * 5 bits = 500 bits -> 63 bytes
        assertEquals(63, encoded.size)

        val bars32 = VoiceWaveformCodec.decodeTdLibWaveform(encoded, targetBars = 32)
        assertEquals(32, bars32.size)
        assertTrue(bars32.all { it in 0f..1f })

        val bars16 = VoiceWaveformCodec.decodeTdLibWaveform(encoded, targetBars = 16)
        assertEquals(16, bars16.size)
        assertTrue(bars16.all { it in 0f..1f })
    }

    @Test
    fun formatVoiceDurationFormatsZeroSecondsMinutesAndHoursCorrectly() {
        assertEquals("0:00", VoiceWaveformCodec.formatVoiceDuration(-10))
        assertEquals("0:00", VoiceWaveformCodec.formatVoiceDuration(0))
        assertEquals("0:05", VoiceWaveformCodec.formatVoiceDuration(5))
        assertEquals("1:05", VoiceWaveformCodec.formatVoiceDuration(65))
        assertEquals("59:59", VoiceWaveformCodec.formatVoiceDuration(3599))
        assertEquals("1:01:01", VoiceWaveformCodec.formatVoiceDuration(3661))
    }
}
