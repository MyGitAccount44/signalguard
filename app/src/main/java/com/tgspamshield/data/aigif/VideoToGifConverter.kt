package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.tgspamshield.domain.aigif.Gif89aBuilder
import java.io.File
import kotlin.math.roundToInt

object VideoToGifConverter {
    const val MAX_DIMENSION_PX = 320
    const val MAX_FRAMES = 20
    const val MAX_DURATION_MS = 2500L
    const val FRAME_STEP_MS = 125L // ~8 fps
    const val DEFAULT_DELAY_CS = 12

    data class ConvertedVideoGif(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
    )

    fun convert(
        videoFile: File,
        maxDimensionPx: Int = MAX_DIMENSION_PX,
        maxFrames: Int = MAX_FRAMES,
        delayCs: Int = DEFAULT_DELAY_CS,
    ): ConvertedVideoGif {
        require(videoFile.exists() && videoFile.isFile && videoFile.length() > 0L) {
            "Video file does not exist or is empty"
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
            val effectiveDurationMs = if (durationMs > 0L) {
                minOf(durationMs, MAX_DURATION_MS)
            } else {
                MAX_DURATION_MS
            }

            val sampleTimesMs = buildList {
                var t = 0L
                while (t < effectiveDurationMs && size < maxFrames) {
                    add(t)
                    t += FRAME_STEP_MS
                }
                if (isEmpty()) add(0L)
            }

            val sampledBitmaps = mutableListOf<Bitmap>()
            try {
                for (tMs in sampleTimesMs) {
                    val timeUs = tMs * 1000L
                    val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (frame != null) {
                        sampledBitmaps.add(frame)
                    }
                }
                if (sampledBitmaps.isEmpty()) {
                    val fallback = retriever.getFrameAtTime(0L)
                        ?: throw IllegalStateException("Unable to extract any frames from video")
                    sampledBitmaps.add(fallback)
                }

                val first = sampledBitmaps.first()
                val (targetW, targetH) = computeTargetSize(
                    srcW = first.width.coerceAtLeast(1),
                    srcH = first.height.coerceAtLeast(1),
                    maxDim = maxDimensionPx.coerceIn(32, 512),
                )

                val pixelFrames = sampledBitmaps.map { srcBitmap ->
                    val scaled = if (srcBitmap.width == targetW && srcBitmap.height == targetH) {
                        srcBitmap
                    } else {
                        Bitmap.createScaledBitmap(srcBitmap, targetW, targetH, true)
                    }
                    try {
                        val pixels = IntArray(targetW * targetH)
                        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                        pixels
                    } finally {
                        if (scaled !== srcBitmap) {
                            scaled.recycle()
                        }
                    }
                }

                val gifBytes = Gif89aBuilder.encodeFramesToGif89a(
                    frames = pixelFrames,
                    width = targetW,
                    height = targetH,
                    delayCs = delayCs,
                )
                ConvertedVideoGif(
                    bytes = gifBytes,
                    width = targetW,
                    height = targetH,
                )
            } finally {
                sampledBitmaps.forEach { bitmap ->
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    internal fun computeTargetSize(srcW: Int, srcH: Int, maxDim: Int): Pair<Int, Int> {
        val largest = maxOf(srcW, srcH)
        if (largest <= maxDim) {
            return srcW.coerceAtLeast(1) to srcH.coerceAtLeast(1)
        }
        val scale = maxDim.toFloat() / largest.toFloat()
        val w = (srcW * scale).roundToInt().coerceIn(1, maxDim)
        val h = (srcH * scale).roundToInt().coerceIn(1, maxDim)
        return w to h
    }
}
