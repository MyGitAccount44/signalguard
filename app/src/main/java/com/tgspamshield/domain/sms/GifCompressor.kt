package com.tgspamshield.domain.sms

import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Pure-Kotlin animated GIF89a decoder, downscaler, and re-encoder for MMS carrier size limits.
 *
 * Kept free of Android/TDLib dependencies so GIF compression is 100% JVM-testable.
 */
object GifCompressor {

    private const val MAX_DIMENSION = 4096
    private const val MAX_CANVAS_PIXELS = 4096L * 4096L
    private const val MAX_OUTPUT_DIMENSION = 360
    private const val MAX_LZW_CODE_SIZE = 12
    private const val MAX_LZW_TABLE_SIZE = 1 shl MAX_LZW_CODE_SIZE // 4096
    private const val LZW_MIN_CODE_SIZE = 8
    private const val LZW_HASH_SIZE = 5003
    private const val TRANSPARENT_INDEX = 255
    private const val DEFAULT_FRAME_DELAY_CS = 10

    private val NETSCAPE_LOOP_EXTENSION = byteArrayOf(
        0x21, 0xFF.toByte(), 0x0B,
        'N'.code.toByte(), 'E'.code.toByte(), 'T'.code.toByte(), 'S'.code.toByte(),
        'C'.code.toByte(), 'A'.code.toByte(), 'P'.code.toByte(), 'E'.code.toByte(),
        '2'.code.toByte(), '.'.code.toByte(), '0'.code.toByte(),
        0x03, 0x01, 0x00, 0x00, 0x00,
    )

    private val GLOBAL_COLOR_TABLE_BYTES: ByteArray = ByteArray(256 * 3).apply {
        var idx = 0
        // 216-color 6x6x6 RGB web cube (indices 0..215)
        for (ri in 0..5) {
            val r = (ri * 51).toByte()
            for (gi in 0..5) {
                val g = (gi * 51).toByte()
                for (bi in 0..5) {
                    val b = (bi * 51).toByte()
                    this[idx++] = r
                    this[idx++] = g
                    this[idx++] = b
                }
            }
        }
        // 39-step grayscale ramp (indices 216..254)
        for (step in 0 until 39) {
            val v = (((step + 1) * 255) / 40).toByte()
            this[idx++] = v
            this[idx++] = v
            this[idx++] = v
        }
        // Index 255: reserved transparent entry
        this[idx++] = 0
        this[idx++] = 0
        this[idx] = 0
    }

    private data class CompressionPass(
        val scale: Float,
        val dropEverySecond: Boolean,
        val maxFrames: Int,
    )

    private val COMPRESSION_LADDER = listOf(
        CompressionPass(scale = 0.75f, dropEverySecond = false, maxFrames = Int.MAX_VALUE),
        CompressionPass(scale = 0.60f, dropEverySecond = true, maxFrames = Int.MAX_VALUE),
        CompressionPass(scale = 0.45f, dropEverySecond = true, maxFrames = 24),
        CompressionPass(scale = 0.35f, dropEverySecond = true, maxFrames = 16),
    )

    internal data class DecodedFrame(
        val argb: IntArray,
        val delayCs: Int,
    )

    internal data class DecodedGif(
        val width: Int,
        val height: Int,
        val frames: List<DecodedFrame>,
    )

    fun compressToFit(gifBytes: ByteArray, maxBytes: Int): ByteArray? {
        if (gifBytes.isEmpty() || maxBytes <= 0) return null

        val decoded = decode(gifBytes) ?: return null
        if (gifBytes.size <= maxBytes) {
            return gifBytes
        }

        val totalDurationCs = decoded.frames.sumOf { normalizedDelayCs(it.delayCs).toLong() }

        for (pass in COMPRESSION_LADDER) {
            val (targetW, targetH) = computeScaledDimensions(
                srcW = decoded.width,
                srcH = decoded.height,
                scale = pass.scale,
            )
            val sampledFrames = selectFramesForPass(
                frames = decoded.frames,
                dropEverySecond = pass.dropEverySecond,
                maxFrames = pass.maxFrames,
                totalDurationCs = totalDurationCs,
            )
            val scaledFrames = sampledFrames.map { frame ->
                DecodedFrame(
                    argb = downscaleArgbBoxFilter(
                        src = frame.argb,
                        srcW = decoded.width,
                        srcH = decoded.height,
                        dstW = targetW,
                        dstH = targetH,
                    ),
                    delayCs = frame.delayCs,
                )
            }
            val candidate = encode(targetW, targetH, scaledFrames)
            if (candidate.size <= maxBytes) {
                return candidate
            }
        }

        return null
    }

    internal fun decode(gifBytes: ByteArray): DecodedGif? {
        if (gifBytes.size < 14) return null
        if (!hasValidHeader(gifBytes)) return null

        val logicalWidth = readUint16LE(gifBytes, 6)
        val logicalHeight = readUint16LE(gifBytes, 8)
        if (logicalWidth !in 1..MAX_DIMENSION || logicalHeight !in 1..MAX_DIMENSION) return null
        if (logicalWidth.toLong() * logicalHeight.toLong() > MAX_CANVAS_PIXELS) return null

        val lsdPacked = gifBytes[10].toInt() and 0xFF
        val gctFlag = (lsdPacked and 0x80) != 0
        val gctSize = if (gctFlag) 1 shl ((lsdPacked and 0x07) + 1) else 0
        var pos = 13

        val gct: IntArray? = if (gctFlag) {
            val tableBytes = gctSize * 3
            if (pos + tableBytes > gifBytes.size) return null
            readColorTable(gifBytes, pos, gctSize).also { pos += tableBytes }
        } else {
            null
        }

        val pixelCount = logicalWidth * logicalHeight
        val canvas = IntArray(pixelCount)
        var previousCanvas: IntArray? = null
        var prevDisposal = 0
        var prevLeft = 0
        var prevTop = 0
        var prevWidth = 0
        var prevHeight = 0

        var disposal = 0
        var hasTransparency = false
        var delayCs = 0
        var transparentIndex = 0

        val frames = mutableListOf<DecodedFrame>()

        while (pos < gifBytes.size) {
            when (gifBytes[pos++].toInt() and 0xFF) {
                0x3B -> break // Trailer
                0x21 -> { // Extension
                    if (pos >= gifBytes.size) return null
                    val label = gifBytes[pos++].toInt() and 0xFF
                    if (label == 0xF9) { // Graphic Control Extension
                        if (pos >= gifBytes.size) return null
                        val blockSize = gifBytes[pos++].toInt() and 0xFF
                        if (blockSize != 4 || pos + 5 > gifBytes.size) return null
                        val gcePacked = gifBytes[pos++].toInt() and 0xFF
                        disposal = (gcePacked ushr 2) and 0x07
                        hasTransparency = (gcePacked and 0x01) != 0
                        delayCs = readUint16LE(gifBytes, pos)
                        pos += 2
                        transparentIndex = gifBytes[pos++].toInt() and 0xFF
                        val terminator = gifBytes[pos++].toInt() and 0xFF
                        if (terminator != 0) {
                            pos = skipSubBlocksWithFirstSize(gifBytes, pos, terminator)
                            if (pos < 0) return null
                        }
                    } else {
                        pos = skipSubBlocks(gifBytes, pos)
                        if (pos < 0) return null
                    }
                }
                0x2C -> { // Image Descriptor
                    if (pos + 9 > gifBytes.size) return null
                    val left = readUint16LE(gifBytes, pos)
                    val top = readUint16LE(gifBytes, pos + 2)
                    val frameWidth = readUint16LE(gifBytes, pos + 4)
                    val frameHeight = readUint16LE(gifBytes, pos + 6)
                    val imgPacked = gifBytes[pos + 8].toInt() and 0xFF
                    pos += 9

                    if (frameWidth !in 1..MAX_DIMENSION || frameHeight !in 1..MAX_DIMENSION) return null
                    if (frameWidth.toLong() * frameHeight.toLong() > MAX_CANVAS_PIXELS) return null

                    val lctFlag = (imgPacked and 0x80) != 0
                    val interlaced = (imgPacked and 0x40) != 0
                    val lctSize = if (lctFlag) 1 shl ((imgPacked and 0x07) + 1) else 0
                    val lct: IntArray? = if (lctFlag) {
                        val tableBytes = lctSize * 3
                        if (pos + tableBytes > gifBytes.size) return null
                        readColorTable(gifBytes, pos, lctSize).also { pos += tableBytes }
                    } else {
                        null
                    }
                    val colorTable = lct ?: gct ?: return null

                    if (pos >= gifBytes.size) return null
                    val minCodeSize = gifBytes[pos++].toInt() and 0xFF
                    if (minCodeSize !in 1..11) return null

                    val lzwResult = decodeLzwFromSubBlocks(
                        data = gifBytes,
                        startPos = pos,
                        minCodeSize = minCodeSize,
                        pixelCount = frameWidth * frameHeight,
                    ) ?: return null
                    pos = lzwResult.nextPos

                    val indices = if (interlaced) {
                        deinterlace(lzwResult.pixels, frameWidth, frameHeight)
                    } else {
                        lzwResult.pixels
                    }

                    // Apply disposal of previous frame before compositing current frame
                    when (prevDisposal) {
                        2 -> clearRect(canvas, logicalWidth, logicalHeight, prevLeft, prevTop, prevWidth, prevHeight)
                        3 -> previousCanvas?.copyInto(canvas)
                    }

                    if (disposal == 3) {
                        val snapshot = previousCanvas
                        if (snapshot == null || snapshot.size != canvas.size) {
                            previousCanvas = canvas.copyOf()
                        } else {
                            canvas.copyInto(snapshot)
                        }
                    }

                    compositeFrame(
                        canvas = canvas,
                        canvasWidth = logicalWidth,
                        canvasHeight = logicalHeight,
                        indices = indices,
                        left = left,
                        top = top,
                        frameWidth = frameWidth,
                        frameHeight = frameHeight,
                        colorTable = colorTable,
                        hasTransparency = hasTransparency,
                        transparentIndex = transparentIndex,
                    )

                    frames.add(DecodedFrame(argb = canvas.copyOf(), delayCs = delayCs))

                    prevDisposal = disposal
                    prevLeft = left
                    prevTop = top
                    prevWidth = frameWidth
                    prevHeight = frameHeight

                    disposal = 0
                    hasTransparency = false
                    delayCs = 0
                    transparentIndex = 0
                }
                else -> return null
            }
        }

        if (frames.isEmpty()) return null
        return DecodedGif(width = logicalWidth, height = logicalHeight, frames = frames)
    }

    internal fun encode(width: Int, height: Int, frames: List<DecodedFrame>): ByteArray {
        val out = ByteArrayOutputStream(width * height + 1024)

        // Header: GIF89a
        out.write('G'.code)
        out.write('I'.code)
        out.write('F'.code)
        out.write('8'.code)
        out.write('9'.code)
        out.write('a'.code)

        // Logical Screen Descriptor (256-color GCT)
        writeUint16LE(out, width)
        writeUint16LE(out, height)
        out.write(0xF7) // GCT flag=1, color res=7, sort=0, size=7 (256 colors)
        out.write(0x00) // Background color index
        out.write(0x00) // Pixel aspect ratio

        // Global Color Table
        out.write(GLOBAL_COLOR_TABLE_BYTES)

        // NETSCAPE2.0 infinite loop application extension
        out.write(NETSCAPE_LOOP_EXTENSION)

        val frameHasAlpha = BooleanArray(frames.size) { i -> hasTransparentPixels(frames[i].argb) }
        var prevOpaqueIndices: ByteArray? = null

        for (i in frames.indices) {
            val frame = frames[i]
            val currentHasAlpha = frameHasAlpha[i]
            val nextHasAlpha = if (i + 1 < frames.size) frameHasAlpha[i + 1] else false
            val disposal = if (currentHasAlpha || nextHasAlpha) 2 else 1

            val rawIndices = ByteArray(width * height)
            val argb = frame.argb
            for (p in rawIndices.indices) {
                rawIndices[p] = nearestPaletteIndex(argb[p]).toByte()
            }

            val emitIndices: ByteArray
            val useTransparency: Boolean
            val prev = prevOpaqueIndices
            if (!currentHasAlpha && prev != null) {
                val diffIndices = ByteArray(rawIndices.size)
                var anyTransparent = false
                for (p in rawIndices.indices) {
                    val b = rawIndices[p]
                    if (b == prev[p]) {
                        diffIndices[p] = TRANSPARENT_INDEX.toByte()
                        anyTransparent = true
                    } else {
                        diffIndices[p] = b
                    }
                }
                emitIndices = diffIndices
                useTransparency = anyTransparent
            } else {
                emitIndices = rawIndices
                useTransparency = currentHasAlpha
            }

            prevOpaqueIndices = if (!currentHasAlpha) rawIndices else null

            // Graphic Control Extension
            out.write(0x21)
            out.write(0xF9)
            out.write(0x04)
            val gcePacked = ((disposal and 0x07) shl 2) or (if (useTransparency) 0x01 else 0x00)
            out.write(gcePacked)
            writeUint16LE(out, frame.delayCs.coerceIn(0, 65535))
            out.write(if (useTransparency) TRANSPARENT_INDEX else 0)
            out.write(0x00) // Terminator

            // Image Descriptor
            out.write(0x2C)
            writeUint16LE(out, 0) // Left
            writeUint16LE(out, 0) // Top
            writeUint16LE(out, width)
            writeUint16LE(out, height)
            out.write(0x00) // No LCT, non-interlaced

            // LZW Image Data
            encodeLzw(out, emitIndices, LZW_MIN_CODE_SIZE)
        }

        // Trailer
        out.write(0x3B)
        return out.toByteArray()
    }

    internal fun downscaleArgbBoxFilter(
        src: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
    ): IntArray {
        if (srcW == dstW && srcH == dstH) return src.copyOf()
        val dst = IntArray(dstW * dstH)

        for (dy in 0 until dstH) {
            val y0 = (dy * srcH) / dstH
            val y1 = (((dy + 1) * srcH + dstH - 1) / dstH).coerceIn(y0 + 1, srcH)
            for (dx in 0 until dstW) {
                val x0 = (dx * srcW) / dstW
                val x1 = (((dx + 1) * srcW + dstW - 1) / dstW).coerceIn(x0 + 1, srcW)

                var totalAlpha = 0L
                var opaqueR = 0L
                var opaqueG = 0L
                var opaqueB = 0L
                var opaqueCount = 0
                var totalCount = 0

                for (sy in y0 until y1) {
                    val rowOffset = sy * srcW
                    for (sx in x0 until x1) {
                        val pixel = src[rowOffset + sx]
                        val a = (pixel ushr 24) and 0xFF
                        totalAlpha += a
                        if (a >= 128) {
                            opaqueR += (pixel ushr 16) and 0xFF
                            opaqueG += (pixel ushr 8) and 0xFF
                            opaqueB += pixel and 0xFF
                            opaqueCount++
                        }
                        totalCount++
                    }
                }

                val avgAlpha = (totalAlpha / totalCount).toInt()
                dst[dy * dstW + dx] = if (avgAlpha < 128 || opaqueCount == 0) {
                    0
                } else {
                    val r = (opaqueR / opaqueCount).toInt().coerceIn(0, 255)
                    val g = (opaqueG / opaqueCount).toInt().coerceIn(0, 255)
                    val b = (opaqueB / opaqueCount).toInt().coerceIn(0, 255)
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        return dst
    }

    private fun computeScaledDimensions(srcW: Int, srcH: Int, scale: Float): Pair<Int, Int> {
        val rawW = (srcW * scale).roundToInt().coerceAtLeast(1)
        val rawH = (srcH * scale).roundToInt().coerceAtLeast(1)
        val maxRaw = maxOf(rawW, rawH)
        return if (maxRaw > MAX_OUTPUT_DIMENSION) {
            val cap = MAX_OUTPUT_DIMENSION.toFloat() / maxRaw.toFloat()
            (rawW * cap).roundToInt().coerceAtLeast(1) to
                (rawH * cap).roundToInt().coerceAtLeast(1)
        } else {
            rawW to rawH
        }
    }

    private fun selectFramesForPass(
        frames: List<DecodedFrame>,
        dropEverySecond: Boolean,
        maxFrames: Int,
        totalDurationCs: Long,
    ): List<DecodedFrame> {
        if (frames.size <= 1) {
            return frames.map { frame ->
                DecodedFrame(
                    argb = frame.argb,
                    delayCs = normalizedDelayCs(frame.delayCs),
                )
            }
        }

        val afterHalfDrop = if (dropEverySecond && frames.size > 2) {
            frames.filterIndexed { index, _ -> index % 2 == 0 }
        } else {
            frames
        }

        val capped = if (afterHalfDrop.size > maxFrames) {
            List(maxFrames) { idx ->
                afterHalfDrop[(idx * afterHalfDrop.size) / maxFrames]
            }
        } else {
            afterHalfDrop
        }

        val keptDurationCs = capped.sumOf { normalizedDelayCs(it.delayCs).toLong() }
            .coerceAtLeast(1L)

        return capped.map { frame ->
            val baseDelay = normalizedDelayCs(frame.delayCs).toLong()
            val scaledDelay = ((baseDelay * totalDurationCs) / keptDurationCs)
                .toInt()
                .coerceIn(1, 65535)
            DecodedFrame(argb = frame.argb, delayCs = scaledDelay)
        }
    }

    private fun normalizedDelayCs(delayCs: Int): Int =
        if (delayCs <= 0) DEFAULT_FRAME_DELAY_CS else delayCs.coerceAtMost(65535)

    private fun hasValidHeader(data: ByteArray): Boolean {
        if (data.size < 6) return false
        return data[0] == 'G'.code.toByte() &&
            data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() &&
            data[3] == '8'.code.toByte() &&
            (data[4] == '7'.code.toByte() || data[4] == '9'.code.toByte()) &&
            data[5] == 'a'.code.toByte()
    }

    private fun readColorTable(data: ByteArray, offset: Int, count: Int): IntArray {
        val table = IntArray(count)
        var pos = offset
        for (i in 0 until count) {
            val r = data[pos++].toInt() and 0xFF
            val g = data[pos++].toInt() and 0xFF
            val b = data[pos++].toInt() and 0xFF
            table[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return table
    }

    private fun skipSubBlocks(data: ByteArray, startPos: Int): Int {
        var pos = startPos
        while (true) {
            if (pos >= data.size) return -1
            val blockSize = data[pos++].toInt() and 0xFF
            if (blockSize == 0) return pos
            if (pos + blockSize > data.size) return -1
            pos += blockSize
        }
    }

    private fun skipSubBlocksWithFirstSize(data: ByteArray, startPos: Int, firstBlockSize: Int): Int {
        var pos = startPos + firstBlockSize
        if (pos > data.size) return -1
        return skipSubBlocks(data, pos)
    }

    private class LzwDecodeResult(
        val pixels: IntArray,
        val nextPos: Int,
    )

    private class SubBlockReader(
        private val data: ByteArray,
        startPos: Int,
    ) {
        private var pos = startPos
        private var blockRemaining = 0
        private var endOfBlocks = false

        fun nextByte(): Int {
            if (endOfBlocks) return -1
            while (blockRemaining == 0) {
                if (pos >= data.size) return -2
                val len = data[pos++].toInt() and 0xFF
                if (len == 0) {
                    endOfBlocks = true
                    return -1
                }
                if (pos + len > data.size) return -2
                blockRemaining = len
            }
            blockRemaining--
            return data[pos++].toInt() and 0xFF
        }

        fun finishBlocks(): Int {
            if (endOfBlocks) return pos
            if (blockRemaining > 0) {
                pos += blockRemaining
                blockRemaining = 0
            }
            while (true) {
                if (pos >= data.size) return -1
                val len = data[pos++].toInt() and 0xFF
                if (len == 0) return pos
                if (pos + len > data.size) return -1
                pos += len
            }
        }
    }

    private fun decodeLzwFromSubBlocks(
        data: ByteArray,
        startPos: Int,
        minCodeSize: Int,
        pixelCount: Int,
    ): LzwDecodeResult? {
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        if (eoiCode >= MAX_LZW_TABLE_SIZE) return null

        val prefix = IntArray(MAX_LZW_TABLE_SIZE)
        val suffix = IntArray(MAX_LZW_TABLE_SIZE)
        val pixelStack = IntArray(MAX_LZW_TABLE_SIZE + 1)
        for (i in 0 until clearCode) {
            suffix[i] = i
        }

        val outPixels = IntArray(pixelCount)
        var pixelPos = 0

        var codeSize = minCodeSize + 1
        var codeMask = (1 shl codeSize) - 1
        var availableCode = eoiCode + 1
        var oldCode = -1
        var firstChar = 0

        var datum = 0
        var bits = 0
        val reader = SubBlockReader(data, startPos)

        while (true) {
            while (bits < codeSize) {
                val b = reader.nextByte()
                if (b == -2) return null
                if (b == -1) break
                datum = datum or (b shl bits)
                bits += 8
            }
            if (bits < codeSize) {
                // Reached 0x00 terminator without explicit EOI
                if (pixelPos < pixelCount) return null
                break
            }

            val code = datum and codeMask
            datum = datum ushr codeSize
            bits -= codeSize

            if (code == clearCode) {
                codeSize = minCodeSize + 1
                codeMask = (1 shl codeSize) - 1
                availableCode = eoiCode + 1
                oldCode = -1
                continue
            }
            if (code == eoiCode) {
                break
            }

            if (oldCode == -1) {
                if (code >= clearCode) return null
                if (pixelPos < pixelCount) {
                    outPixels[pixelPos++] = suffix[code]
                }
                oldCode = code
                firstChar = code
                continue
            }

            val inCode = code
            var workingCode = code
            var top = 0
            if (workingCode >= availableCode) {
                if (workingCode > availableCode) return null
                pixelStack[top++] = firstChar
                workingCode = oldCode
            }

            while (workingCode >= clearCode) {
                if (workingCode >= MAX_LZW_TABLE_SIZE || top >= MAX_LZW_TABLE_SIZE) return null
                pixelStack[top++] = suffix[workingCode]
                workingCode = prefix[workingCode]
            }

            firstChar = suffix[workingCode]
            pixelStack[top++] = firstChar

            if (availableCode < MAX_LZW_TABLE_SIZE) {
                prefix[availableCode] = oldCode
                suffix[availableCode] = firstChar
                availableCode++
                if ((availableCode and codeMask) == 0 && availableCode < MAX_LZW_TABLE_SIZE) {
                    codeSize++
                    codeMask += availableCode
                }
            }
            oldCode = inCode

            while (top > 0) {
                top--
                if (pixelPos < pixelCount) {
                    outPixels[pixelPos++] = pixelStack[top]
                }
            }
        }

        val nextPos = reader.finishBlocks()
        if (nextPos < 0) return null
        return LzwDecodeResult(pixels = outPixels, nextPos = nextPos)
    }

    private fun deinterlace(src: IntArray, width: Int, height: Int): IntArray {
        val dst = IntArray(src.size)
        var srcRow = 0
        val passes = arrayOf(
            0 to 8,
            4 to 8,
            2 to 4,
            1 to 2,
        )
        for ((startRow, step) in passes) {
            var y = startRow
            while (y < height && srcRow < height) {
                System.arraycopy(src, srcRow * width, dst, y * width, width)
                srcRow++
                y += step
            }
        }
        return dst
    }

    private fun clearRect(
        canvas: IntArray,
        canvasWidth: Int,
        canvasHeight: Int,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
    ) {
        val xStart = left.coerceIn(0, canvasWidth)
        val xEnd = (left + width).coerceIn(0, canvasWidth)
        val yStart = top.coerceIn(0, canvasHeight)
        val yEnd = (top + height).coerceIn(0, canvasHeight)
        for (y in yStart until yEnd) {
            val rowOffset = y * canvasWidth
            for (x in xStart until xEnd) {
                canvas[rowOffset + x] = 0
            }
        }
    }

    private fun compositeFrame(
        canvas: IntArray,
        canvasWidth: Int,
        canvasHeight: Int,
        indices: IntArray,
        left: Int,
        top: Int,
        frameWidth: Int,
        frameHeight: Int,
        colorTable: IntArray,
        hasTransparency: Boolean,
        transparentIndex: Int,
    ) {
        val maxY = minOf(frameHeight, canvasHeight - top)
        val maxX = minOf(frameWidth, canvasWidth - left)
        val startY = maxOf(0, -top)
        val startX = maxOf(0, -left)

        for (fy in startY until maxY) {
            val srcRow = fy * frameWidth
            val dstRow = (top + fy) * canvasWidth
            for (fx in startX until maxX) {
                val colorIdx = indices[srcRow + fx]
                if (hasTransparency && colorIdx == transparentIndex) continue
                if (colorIdx in colorTable.indices) {
                    canvas[dstRow + left + fx] = colorTable[colorIdx]
                }
            }
        }
    }

    private fun hasTransparentPixels(argb: IntArray): Boolean {
        for (pixel in argb) {
            if (((pixel ushr 24) and 0xFF) < 128) return true
        }
        return false
    }

    private fun nearestPaletteIndex(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        if (a < 128) return TRANSPARENT_INDEX

        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF

        val ri = ((r + 25) / 51).coerceIn(0, 5)
        val gi = ((g + 25) / 51).coerceIn(0, 5)
        val bi = ((b + 25) / 51).coerceIn(0, 5)
        val cubeIdx = ri * 36 + gi * 6 + bi
        val dr = r - ri * 51
        val dg = g - gi * 51
        val db = b - bi * 51
        val cubeDist = dr * dr + dg * dg + db * db

        val lum = (r + g + b + 1) / 3
        val grayStep = (((lum * 40 + 127) / 255) - 1).coerceIn(0, 38)
        val grayIdx = 216 + grayStep
        val gv = ((grayStep + 1) * 255) / 40
        val gr = r - gv
        val gg = g - gv
        val gb = b - gv
        val grayDist = gr * gr + gg * gg + gb * gb

        return if (grayDist < cubeDist) grayIdx else cubeIdx
    }

    private fun encodeLzw(
        out: ByteArrayOutputStream,
        indices: ByteArray,
        minCodeSize: Int,
    ) {
        out.write(minCodeSize)

        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        val initBits = minCodeSize + 1
        val maxMaxCode = MAX_LZW_TABLE_SIZE

        val htab = IntArray(LZW_HASH_SIZE) { -1 }
        val codetab = IntArray(LZW_HASH_SIZE)

        var nBits = initBits
        var maxCode = (1 shl nBits) - 1
        var freeEnt = clearCode + 2
        var clearFlg = false

        var curAccum = 0
        var curBits = 0
        val accum = ByteArray(256)
        var aCount = 0

        val masks = intArrayOf(
            0x0000, 0x0001, 0x0003, 0x0007, 0x000F,
            0x001F, 0x003F, 0x007F, 0x00FF, 0x01FF,
            0x03FF, 0x07FF, 0x0FFF, 0x1FFF, 0x3FFF,
            0x7FFF, 0xFFFF,
        )

        fun flushPacket() {
            if (aCount > 0) {
                out.write(aCount)
                out.write(accum, 0, aCount)
                aCount = 0
            }
        }

        fun charOut(byteVal: Int) {
            accum[aCount++] = byteVal.toByte()
            if (aCount >= 255) {
                flushPacket()
            }
        }

        fun output(code: Int) {
            curAccum = curAccum and masks[curBits]
            curAccum = if (curBits > 0) {
                curAccum or (code shl curBits)
            } else {
                code
            }
            curBits += nBits
            while (curBits >= 8) {
                charOut(curAccum and 0xFF)
                curAccum = curAccum ushr 8
                curBits -= 8
            }

            if (freeEnt > maxCode || clearFlg) {
                if (clearFlg) {
                    nBits = initBits
                    maxCode = (1 shl nBits) - 1
                    clearFlg = false
                } else {
                    nBits++
                    maxCode = if (nBits == MAX_LZW_CODE_SIZE) {
                        maxMaxCode
                    } else {
                        (1 shl nBits) - 1
                    }
                }
            }

            if (code == eoiCode) {
                while (curBits > 0) {
                    charOut(curAccum and 0xFF)
                    curAccum = curAccum ushr 8
                    curBits -= 8
                }
                flushPacket()
            }
        }

        fun clearBlock() {
            htab.fill(-1)
            freeEnt = clearCode + 2
            clearFlg = true
            output(clearCode)
        }

        output(clearCode)

        var ent = indices[0].toInt() and 0xFF
        for (idx in 1 until indices.size) {
            val c = indices[idx].toInt() and 0xFF
            val fcode = (c shl MAX_LZW_CODE_SIZE) + ent
            var hashIdx = (c shl 4) xor ent

            if (htab[hashIdx] == fcode) {
                ent = codetab[hashIdx]
                continue
            }

            var found = false
            if (htab[hashIdx] >= 0) {
                val disp = if (hashIdx == 0) 1 else LZW_HASH_SIZE - hashIdx
                while (true) {
                    hashIdx -= disp
                    if (hashIdx < 0) hashIdx += LZW_HASH_SIZE
                    if (htab[hashIdx] == fcode) {
                        ent = codetab[hashIdx]
                        found = true
                        break
                    }
                    if (htab[hashIdx] < 0) break
                }
            }
            if (found) continue

            output(ent)
            ent = c
            if (freeEnt < maxMaxCode) {
                codetab[hashIdx] = freeEnt++
                htab[hashIdx] = fcode
            } else {
                clearBlock()
            }
        }

        output(ent)
        output(eoiCode)
        out.write(0x00) // Block terminator
    }

    private fun readUint16LE(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun writeUint16LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }
}
