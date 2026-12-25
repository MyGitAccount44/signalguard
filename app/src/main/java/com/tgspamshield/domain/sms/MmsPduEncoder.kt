package com.tgspamshield.domain.sms

import java.io.ByteArrayOutputStream

/**
 * Pure-Kotlin encoder for OMA/WAP M-Send.req MMS PDUs (WAP-230-WSP & OMA-MMS-ENC 1.2).
 *
 * Kept free of Android/TDLib dependencies so PDU encoding is 100% JVM-testable.
 */
object MmsPduEncoder {

    private const val HEADER_MMS_MESSAGE_TYPE = 0x8C
    private const val HEADER_MMS_TRANSACTION_ID = 0x98
    private const val HEADER_MMS_VERSION = 0x8D
    private const val HEADER_DATE = 0x85
    private const val HEADER_TO = 0x97
    private const val HEADER_FROM = 0x89
    private const val HEADER_MMS_MESSAGE_CLASS = 0x8A
    private const val HEADER_MMS_PRIORITY = 0x8F
    private const val HEADER_CONTENT_TYPE = 0x84

    private const val VALUE_MESSAGE_TYPE_SEND_REQ = 0x80
    private const val VALUE_MMS_VERSION_1_2 = 0x92
    private const val VALUE_FROM_INSERT_ADDRESS_TOKEN = 0x81
    private const val VALUE_MESSAGE_CLASS_PERSONAL = 0x80
    private const val VALUE_PRIORITY_NORMAL = 0x81

    private const val CONTENT_TYPE_MULTIPART_RELATED = 0xB3 // 0x33 | 0x80
    private const val CONTENT_TYPE_TEXT_PLAIN = 0x83 // 0x03 | 0x80
    private const val CONTENT_TYPE_IMAGE_GIF = 0x9D // 0x1D | 0x80
    private const val CONTENT_TYPE_IMAGE_JPEG = 0x9E // 0x1E | 0x80
    private const val CONTENT_TYPE_IMAGE_TIFF = 0x9F // 0x1F | 0x80
    private const val CONTENT_TYPE_IMAGE_PNG = 0xA0 // 0x20 | 0x80

    private const val PARAM_CHARSET = 0x81 // 0x01 | 0x80
    private const val PARAM_TYPE = 0x89 // 0x09 | 0x80
    private const val PARAM_START = 0x8A // 0x0A | 0x80

    private const val CHARSET_UTF_8 = 0xEA // MIBEnum 106 (0x6A) | 0x80

    private const val PART_HEADER_CONTENT_LOCATION = 0x8E // 0x0E | 0x80
    private const val PART_HEADER_CONTENT_ID = 0xC0 // 0x40 | 0x80

    private const val WSP_LENGTH_QUOTE = 0x1F
    private const val WSP_QUOTED_STRING = 0x22
    private const val WSP_TEXT_QUOTE = 0x7F

    fun encodeSendReq(
        recipientAddress: String,
        mediaBytes: ByteArray,
        mimeType: String,
        fileName: String,
        caption: String = "",
        transactionId: String = "sg_${System.currentTimeMillis()}",
        dateEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): ByteArray {
        val safeRecipient = sanitizeRecipient(recipientAddress)
        val safeFileName = fileName.trim().ifEmpty { "media" }
        val hasCaption = caption.isNotBlank()
        val out = ByteArrayOutputStream()

        // 1. X-Mms-Message-Type: m-send-req
        out.write(HEADER_MMS_MESSAGE_TYPE)
        out.write(VALUE_MESSAGE_TYPE_SEND_REQ)

        // 2. X-Mms-Transaction-Id
        out.write(HEADER_MMS_TRANSACTION_ID)
        out.write(encodeTextString(transactionId))

        // 3. X-Mms-MMS-Version: 1.2
        out.write(HEADER_MMS_VERSION)
        out.write(VALUE_MMS_VERSION_1_2)

        // 4. To: <sanitizedRecipient>/TYPE=PLMN
        out.write(HEADER_TO)
        out.write(encodeTextString("$safeRecipient/TYPE=PLMN"))

        // 5. From: Insert-address-token (required by OMA-MMS-ENC 1.2)
        out.write(HEADER_FROM)
        out.write(0x01)
        out.write(VALUE_FROM_INSERT_ADDRESS_TOKEN)

        // 6. Date (WAP-230-WSP Long-integer epoch seconds)
        out.write(HEADER_DATE)
        out.write(encodeLongInteger(dateEpochSec))

        // 7. X-Mms-Message-Class: Personal
        out.write(HEADER_MMS_MESSAGE_CLASS)
        out.write(VALUE_MESSAGE_CLASS_PERSONAL)

        // 8. X-Mms-Priority: Normal
        out.write(HEADER_MMS_PRIORITY)
        out.write(VALUE_PRIORITY_NORMAL)

        // 9. Content-Type: application/vnd.wap.multipart.related; type="application/smil"; start="<smil>"
        val contentTypeParams = ByteArrayOutputStream().apply {
            write(CONTENT_TYPE_MULTIPART_RELATED)
            write(PARAM_TYPE)
            write(encodeTextString("application/smil"))
            write(PARAM_START)
            write(encodeTextString("<smil>"))
        }.toByteArray()
        out.write(HEADER_CONTENT_TYPE)
        out.write(encodeValueLength(contentTypeParams.size))
        out.write(contentTypeParams)

        // 10. Multipart entries count
        val partCount = if (hasCaption) 3 else 2
        out.write(encodeUintVar(partCount))

        // Part 1: SMIL presentation
        val smilXml = buildSmil(safeFileName, includeText = hasCaption)
        writeMultipartPart(
            out = out,
            contentTypeBytes = encodeTextString("application/smil"),
            extraHeadersBytes = ByteArrayOutputStream().apply {
                write(PART_HEADER_CONTENT_ID)
                write(encodeQuotedString("<smil>"))
            }.toByteArray(),
            dataBytes = smilXml.toByteArray(Charsets.UTF_8),
        )

        // Part 2: Media attachment
        writeMultipartPart(
            out = out,
            contentTypeBytes = encodePartContentType(mimeType),
            extraHeadersBytes = ByteArrayOutputStream().apply {
                write(PART_HEADER_CONTENT_ID)
                write(encodeQuotedString("<$safeFileName>"))
                write(PART_HEADER_CONTENT_LOCATION)
                write(encodeTextString(safeFileName))
            }.toByteArray(),
            dataBytes = mediaBytes,
        )

        // Part 3 (optional): UTF-8 text caption
        if (hasCaption) {
            val textContentType = byteArrayOf(
                0x03, // Value-length = 3
                CONTENT_TYPE_TEXT_PLAIN.toByte(),
                PARAM_CHARSET.toByte(),
                CHARSET_UTF_8.toByte(),
            )
            writeMultipartPart(
                out = out,
                contentTypeBytes = textContentType,
                extraHeadersBytes = ByteArrayOutputStream().apply {
                    write(PART_HEADER_CONTENT_ID)
                    write(encodeQuotedString("<text_0.txt>"))
                    write(PART_HEADER_CONTENT_LOCATION)
                    write(encodeTextString("text_0.txt"))
                }.toByteArray(),
                dataBytes = caption.toByteArray(Charsets.UTF_8),
            )
        }

        return out.toByteArray()
    }

    fun encodeUintVar(value: Int): ByteArray {
        require(value >= 0) { "uintvar value must be non-negative: $value" }
        if (value == 0) return byteArrayOf(0x00)
        val buffer = ByteArray(5)
        var pos = 4
        var remaining = value
        buffer[pos--] = (remaining and 0x7F).toByte()
        remaining = remaining ushr 7
        while (remaining > 0) {
            buffer[pos--] = ((remaining and 0x7F) or 0x80).toByte()
            remaining = remaining ushr 7
        }
        return buffer.copyOfRange(pos + 1, 5)
    }

    internal fun encodeValueLength(length: Int): ByteArray {
        require(length >= 0) { "value length must be non-negative: $length" }
        return if (length <= 30) {
            byteArrayOf(length.toByte())
        } else {
            byteArrayOf(WSP_LENGTH_QUOTE.toByte()) + encodeUintVar(length)
        }
    }

    internal fun encodeTextString(value: String): ByteArray {
        val raw = value.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(raw.size + 2)
        if (raw.isNotEmpty() && (raw[0].toInt() and 0xFF) >= WSP_TEXT_QUOTE) {
            out.write(WSP_TEXT_QUOTE)
        }
        out.write(raw)
        out.write(0x00)
        return out.toByteArray()
    }

    internal fun encodeQuotedString(value: String): ByteArray {
        val raw = value.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(raw.size + 2)
        out.write(WSP_QUOTED_STRING)
        out.write(raw)
        out.write(0x00)
        return out.toByteArray()
    }

    internal fun encodeLongInteger(value: Long): ByteArray {
        require(value >= 0L) { "long-integer value must be non-negative: $value" }
        if (value == 0L) return byteArrayOf(0x01, 0x00)
        val buffer = ByteArray(8)
        var pos = 8
        var remaining = value
        while (remaining != 0L) {
            buffer[--pos] = (remaining and 0xFFL).toByte()
            remaining = remaining ushr 8
        }
        val length = 8 - pos
        val out = ByteArray(1 + length)
        out[0] = length.toByte()
        buffer.copyInto(out, destinationOffset = 1, startIndex = pos, endIndex = 8)
        return out
    }

    internal fun sanitizeRecipient(recipientAddress: String): String {
        val trimmed = recipientAddress.trim()
        val sb = StringBuilder(trimmed.length)
        for ((index, ch) in trimmed.withIndex()) {
            if (index == 0 && ch == '+') {
                sb.append(ch)
            } else if (ch.isDigit()) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    internal fun escapeXml(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun buildSmil(fileName: String, includeText: Boolean): String {
        val escapedName = escapeXml(fileName)
        val textElement = if (includeText) {
            "<text src=\"text_0.txt\" region=\"Text\"/>"
        } else {
            ""
        }
        return "<smil>" +
            "<head><layout><root-layout/>" +
            "<region id=\"Image\" fit=\"meet\"/>" +
            "<region id=\"Text\" fit=\"scroll\"/>" +
            "</layout></head>" +
            "<body><par dur=\"5000ms\">" +
            "<img src=\"$escapedName\" region=\"Image\"/>" +
            textElement +
            "</par></body>" +
            "</smil>"
    }

    private fun encodePartContentType(mimeType: String): ByteArray {
        return when (val normalized = mimeType.trim().lowercase()) {
            "image/gif" -> byteArrayOf(CONTENT_TYPE_IMAGE_GIF.toByte())
            "image/jpeg", "image/jpg" -> byteArrayOf(CONTENT_TYPE_IMAGE_JPEG.toByte())
            "image/tiff" -> byteArrayOf(CONTENT_TYPE_IMAGE_TIFF.toByte())
            "image/png" -> byteArrayOf(CONTENT_TYPE_IMAGE_PNG.toByte())
            "text/plain" -> byteArrayOf(CONTENT_TYPE_TEXT_PLAIN.toByte())
            else -> encodeTextString(normalized)
        }
    }

    private fun writeMultipartPart(
        out: ByteArrayOutputStream,
        contentTypeBytes: ByteArray,
        extraHeadersBytes: ByteArray,
        dataBytes: ByteArray,
    ) {
        val headersLen = contentTypeBytes.size + extraHeadersBytes.size
        out.write(encodeUintVar(headersLen))
        out.write(encodeUintVar(dataBytes.size))
        out.write(contentTypeBytes)
        out.write(extraHeadersBytes)
        out.write(dataBytes)
    }
}
