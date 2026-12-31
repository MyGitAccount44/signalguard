package com.tgspamshield.domain.messaging

import kotlin.math.roundToInt

object VoiceWaveformCodec {
    private const val MAX_TDLIB_SAMPLES = 100
    private const val BITS_PER_SAMPLE = 5
    private const val MAX_5BIT_VALUE = 31

    fun encodeTdLibWaveform(amplitudes: List<Float>): ByteArray {
        if (amplitudes.isEmpty()) return ByteArray(0)

        val clamped = amplitudes.map { value ->
            if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
        }
        val resampled = resampleSamples(clamped, minOf(clamped.size, MAX_TDLIB_SAMPLES))
        val byteCount = (resampled.size * BITS_PER_SAMPLE + 7) / 8
        val out = ByteArray(byteCount)

        for (i in resampled.indices) {
            val quantized = (resampled[i] * MAX_5BIT_VALUE).roundToInt().coerceIn(0, MAX_5BIT_VALUE)
            val bitIndex = i * BITS_PER_SAMPLE
            val byteIndex = bitIndex / 8
            val bitShift = bitIndex % 8

            out[byteIndex] = (out[byteIndex].toInt() or ((quantized shl bitShift) and 0xFF)).toByte()
            if (bitShift > 8 - BITS_PER_SAMPLE && byteIndex + 1 < out.size) {
                out[byteIndex + 1] = (out[byteIndex + 1].toInt() or (quantized ushr (8 - bitShift))).toByte()
            }
        }
        return out
    }

    fun decodeTdLibWaveform(waveform: ByteArray, targetBars: Int = 32): List<Float> {
        if (waveform.isEmpty() || targetBars <= 0) return emptyList()
        val totalSamples = (waveform.size * 8) / BITS_PER_SAMPLE
        if (totalSamples <= 0) return emptyList()

        val rawSamples = List(totalSamples) { i ->
            val bitIndex = i * BITS_PER_SAMPLE
            val byteIndex = bitIndex / 8
            val bitShift = bitIndex % 8
            val low = (waveform[byteIndex].toInt() and 0xFF) ushr bitShift
            val high = if (bitShift > 8 - BITS_PER_SAMPLE && byteIndex + 1 < waveform.size) {
                (waveform[byteIndex + 1].toInt() and 0xFF) shl (8 - bitShift)
            } else {
                0
            }
            val quantized = (low or high) and MAX_5BIT_VALUE
            (quantized.toFloat() / MAX_5BIT_VALUE).coerceIn(0f, 1f)
        }

        return resampleSamples(rawSamples, targetBars)
    }

    fun formatVoiceDuration(durationSec: Int): String {
        val safeSec = durationSec.coerceAtLeast(0)
        val hours = safeSec / 3600
        val minutes = (safeSec % 3600) / 60
        val seconds = safeSec % 60
        val secStr = seconds.toString().padStart(2, '0')
        return if (hours > 0) {
            val minStr = minutes.toString().padStart(2, '0')
            "$hours:$minStr:$secStr"
        } else {
            "$minutes:$secStr"
        }
    }

    private fun resampleSamples(samples: List<Float>, targetCount: Int): List<Float> {
        if (samples.isEmpty() || targetCount <= 0) return emptyList()
        if (samples.size == targetCount) return samples
        if (targetCount == 1) {
            val avg = samples.sum() / samples.size.toFloat()
            return listOf(avg.coerceIn(0f, 1f))
        }
        if (samples.size > targetCount) {
            return List(targetCount) { bar ->
                val start = (bar * samples.size) / targetCount
                val end = (((bar + 1) * samples.size) / targetCount)
                    .coerceAtLeast(start + 1)
                    .coerceAtMost(samples.size)
                var sum = 0f
                for (idx in start until end) {
                    sum += samples[idx]
                }
                (sum / (end - start).toFloat()).coerceIn(0f, 1f)
            }
        }
        if (samples.size == 1) {
            val single = samples[0].coerceIn(0f, 1f)
            return List(targetCount) { single }
        }
        val lastIdx = samples.size - 1
        return List(targetCount) { bar ->
            val pos = (bar.toFloat() * lastIdx) / (targetCount - 1).toFloat()
            val lowIdx = pos.toInt().coerceIn(0, lastIdx - 1)
            val frac = pos - lowIdx
            val interpolated = samples[lowIdx] + (samples[lowIdx + 1] - samples[lowIdx]) * frac
            interpolated.coerceIn(0f, 1f)
        }
    }
}
