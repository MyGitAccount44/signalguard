package com.tgspamshield.data.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

data class RecordedVoiceNote(
    val filePath: String,
    val durationSec: Int,
    val amplitudes: List<Float>,
)

class VoiceNoteRecorder(
    private val context: Context,
) {
    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L
    private val amplitudes = mutableListOf<Float>()

    fun start(): Boolean {
        cancel()
        return try {
            val voiceDir = File(context.cacheDir, "voice").apply { mkdirs() }
            val useOggOpus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val extension = if (useOggOpus) "ogg" else "m4a"
            val targetFile = File(voiceDir, "voice_${System.currentTimeMillis()}.$extension")

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (useOggOpus) {
                recorder.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            } else {
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            }
            recorder.setOutputFile(targetFile.absolutePath)
            recorder.prepare()
            recorder.start()

            mediaRecorder = recorder
            outputFile = targetFile
            startTimeMs = System.currentTimeMillis()
            amplitudes.clear()
            true
        } catch (_: Throwable) {
            cancel()
            false
        }
    }

    fun sampleNormalizedAmplitude(): Float {
        val recorder = mediaRecorder ?: return 0f
        val rawAmplitude = runCatching { recorder.maxAmplitude }.getOrDefault(0)
        val normalized = (rawAmplitude / 32767f).coerceIn(0f, 1f)
        amplitudes.add(normalized)
        return normalized
    }

    fun stop(): RecordedVoiceNote? {
        val recorder = mediaRecorder
        val file = outputFile
        val startedAt = startTimeMs
        val recordedAmplitudes = amplitudes.toList()

        mediaRecorder = null
        outputFile = null
        startTimeMs = 0L
        amplitudes.clear()

        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        if (file == null || !file.exists() || file.length() <= 0L) {
            runCatching { file?.delete() }
            return null
        }

        val elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000L).toInt().coerceAtLeast(1)
        return RecordedVoiceNote(
            filePath = file.absolutePath,
            durationSec = elapsedSec,
            amplitudes = recordedAmplitudes,
        )
    }

    fun cancel() {
        val recorder = mediaRecorder
        val file = outputFile

        mediaRecorder = null
        outputFile = null
        startTimeMs = 0L
        amplitudes.clear()

        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
        if (file != null) {
            runCatching { file.delete() }
        }
    }
}
