package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import com.tgspamshield.domain.aigif.Gif89aBuilder

object SpriteSheetGifEncoder {
    const val DEFAULT_FRAME_SIZE_PX = 320
    const val DEFAULT_DELAY_CS = 18

    data class EncodedSpriteGif(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
    )

    fun encode2x2SpriteSheet(
        spriteSheet: Bitmap,
        targetSizePx: Int = DEFAULT_FRAME_SIZE_PX,
        delayCs: Int = DEFAULT_DELAY_CS,
    ): EncodedSpriteGif = encode(
        spriteSheet = spriteSheet,
        targetSizePx = targetSizePx,
        delayCs = delayCs,
    )

    fun encode(
        spriteSheet: Bitmap,
        targetSizePx: Int = DEFAULT_FRAME_SIZE_PX,
        delayCs: Int = DEFAULT_DELAY_CS,
    ): EncodedSpriteGif {
        val sheetWidth = spriteSheet.width
        val sheetHeight = spriteSheet.height
        require(sheetWidth >= 2 && sheetHeight >= 2) {
            "Sprite sheet dimensions too small: ${sheetWidth}x$sheetHeight"
        }
        val outSize = targetSizePx.coerceIn(32, 512)
        val cellW = sheetWidth / 2
        val cellH = sheetHeight / 2
        val marginX = (cellW * 0.02f).toInt().coerceAtMost((cellW - 1) / 2)
        val marginY = (cellH * 0.02f).toInt().coerceAtMost((cellH - 1) / 2)
        val cropW = (cellW - marginX * 2).coerceAtLeast(1)
        val cropH = (cellH - marginY * 2).coerceAtLeast(1)

        // 2x2 sequential order: top-left, top-right, bottom-left, bottom-right
        val cellCoords = listOf(
            0 to 0,
            1 to 0,
            0 to 1,
            1 to 1,
        )

        val frames = cellCoords.map { (col, row) ->
            val srcX = (col * cellW + marginX).coerceIn(0, sheetWidth - cropW)
            val srcY = (row * cellH + marginY).coerceIn(0, sheetHeight - cropH)
            val cropped = Bitmap.createBitmap(spriteSheet, srcX, srcY, cropW, cropH)
            val scaled = if (cropped.width == outSize && cropped.height == outSize) {
                cropped
            } else {
                Bitmap.createScaledBitmap(cropped, outSize, outSize, true).also {
                    if (cropped !== spriteSheet) {
                        cropped.recycle()
                    }
                }
            }
            try {
                val pixels = IntArray(outSize * outSize)
                scaled.getPixels(pixels, 0, outSize, 0, 0, outSize, outSize)
                pixels
            } finally {
                if (scaled !== spriteSheet) {
                    scaled.recycle()
                }
            }
        }

        val gifBytes = Gif89aBuilder.encodeFramesToGif89a(
            frames = frames,
            width = outSize,
            height = outSize,
            delayCs = delayCs,
        )
        return EncodedSpriteGif(
            bytes = gifBytes,
            width = outSize,
            height = outSize,
        )
    }
}
