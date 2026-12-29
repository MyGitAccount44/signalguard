package com.tgspamshield.domain.aigif

import com.tgspamshield.domain.sms.GifCompressor

object Gif89aBuilder {
    fun encodeFramesToGif89a(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        delayCs: Int,
    ): ByteArray {
        require(width in 1..4096) { "Invalid GIF width: $width" }
        require(height in 1..4096) { "Invalid GIF height: $height" }
        require(frames.isNotEmpty()) { "At least one frame is required" }

        val expectedPixels = width * height
        val clampedDelayCs = delayCs.coerceIn(1, 65535)
        val decodedFrames = frames.map { argb ->
            require(argb.size == expectedPixels) {
                "Frame pixel count ${argb.size} does not match ${width}x$height ($expectedPixels)"
            }
            GifCompressor.DecodedFrame(
                argb = argb,
                delayCs = clampedDelayCs,
            )
        }
        return GifCompressor.encode(
            width = width,
            height = height,
            frames = decodedFrames,
        )
    }
}
