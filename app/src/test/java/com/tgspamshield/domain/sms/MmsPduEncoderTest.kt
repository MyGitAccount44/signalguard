package com.tgspamshield.domain.sms

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MmsPduEncoderTest {

    @Test
    fun encodeUintVarHandlesBoundaryAndLargeValues() {
        assertArrayEquals(byteArrayOf(0x00), MmsPduEncoder.encodeUintVar(0))
        assertArrayEquals(byteArrayOf(0x7F), MmsPduEncoder.encodeUintVar(127))
        assertArrayEquals(byteArrayOf(0x81.toByte(), 0x00), MmsPduEncoder.encodeUintVar(128))
        assertArrayEquals(
            byteArrayOf(0xFF.toByte(), 0x7F),
            MmsPduEncoder.encodeUintVar(16_383),
        )
        assertArrayEquals(
            byteArrayOf(0x81.toByte(), 0x80.toByte(), 0x00),
            MmsPduEncoder.encodeUintVar(16_384),
        )
        assertArrayEquals(
            byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x7F),
            MmsPduEncoder.encodeUintVar(2_097_151),
        )
        assertArrayEquals(
            byteArrayOf(
                0x87.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0x7F,
            ),
            MmsPduEncoder.encodeUintVar(Int.MAX_VALUE),
        )
        assertThrows(IllegalArgumentException::class.java) {
            MmsPduEncoder.encodeUintVar(-1)
        }
    }

    @Test
    fun encodeSendReqWritesStandardHeadersAndSanitizesRecipient() {
        val gifBytes = "GIF89a\u0001\u0000\u0001\u0000".toByteArray(Charsets.ISO_8859_1)
        val pdu = MmsPduEncoder.encodeSendReq(
            recipientAddress = " +1 (555) 123-4567 ",
            mediaBytes = gifBytes,
            mimeType = "image/gif",
            fileName = "anim.gif",
            caption = "",
            transactionId = "sg_12345",
        )

        val parsed = parsePdu(pdu)
        assertEquals(0x80, parsed.messageType)
        assertEquals("sg_12345", parsed.transactionId)
        assertEquals(0x92, parsed.mmsVersion)
        assertEquals("+15551234567/TYPE=PLMN", parsed.to)
        assertEquals(0x81, parsed.fromToken)
        assertTrue(parsed.dateEpochSec > 0L)
        assertEquals(0x80, parsed.messageClass)
        assertEquals(0x81, parsed.priority)
        assertEquals(0xB3, parsed.contentTypeShortInt)
        assertEquals("application/smil", parsed.contentTypeParamType)
        assertEquals("<smil>", parsed.contentTypeParamStart)
        assertEquals(2, parsed.parts.size)
    }

    @Test
    fun encodeQuotedStringWritesQuotePrefixUtf8AndNullTerminator() {
        assertArrayEquals(
            byteArrayOf(0x22, '<'.code.toByte(), 's'.code.toByte(), 'm'.code.toByte(), 'i'.code.toByte(), 'l'.code.toByte(), '>'.code.toByte(), 0x00),
            MmsPduEncoder.encodeQuotedString("<smil>"),
        )
        assertArrayEquals(
            byteArrayOf(0x22, 0x00),
            MmsPduEncoder.encodeQuotedString(""),
        )
        val utf8Sample = "café"
        assertArrayEquals(
            byteArrayOf(0x22) + utf8Sample.toByteArray(Charsets.UTF_8) + byteArrayOf(0x00),
            MmsPduEncoder.encodeQuotedString(utf8Sample),
        )
        val highFirstByte = "\u00E9abc"
        assertArrayEquals(
            byteArrayOf(0x22) + highFirstByte.toByteArray(Charsets.UTF_8) + byteArrayOf(0x00),
            MmsPduEncoder.encodeQuotedString(highFirstByte),
        )
    }

    @Test
    fun encodeLongIntegerHandlesZeroSingleByteEpochAndMultiByteValues() {
        assertArrayEquals(byteArrayOf(0x01, 0x00), MmsPduEncoder.encodeLongInteger(0L))
        assertArrayEquals(byteArrayOf(0x01, 0x01), MmsPduEncoder.encodeLongInteger(1L))
        assertArrayEquals(byteArrayOf(0x01, 0x7F), MmsPduEncoder.encodeLongInteger(127L))
        assertArrayEquals(byteArrayOf(0x01, 0xFF.toByte()), MmsPduEncoder.encodeLongInteger(255L))
        assertArrayEquals(byteArrayOf(0x02, 0x01, 0x00), MmsPduEncoder.encodeLongInteger(256L))
        assertArrayEquals(
            byteArrayOf(0x04, 0x65, 0x53, 0xF1.toByte(), 0x00),
            MmsPduEncoder.encodeLongInteger(1_700_000_000L),
        )
        assertArrayEquals(
            byteArrayOf(0x05, 0x01, 0x00, 0x00, 0x00, 0x00),
            MmsPduEncoder.encodeLongInteger(0x01_00_00_00_00L),
        )
        assertArrayEquals(
            byteArrayOf(
                0x08,
                0x01,
                0x23,
                0x45,
                0x67,
                0x89.toByte(),
                0xAB.toByte(),
                0xCD.toByte(),
                0xEF.toByte(),
            ),
            MmsPduEncoder.encodeLongInteger(0x01_23_45_67_89_AB_CD_EFL),
        )
        assertArrayEquals(
            byteArrayOf(
                0x08,
                0x7F,
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
            ),
            MmsPduEncoder.encodeLongInteger(Long.MAX_VALUE),
        )
        assertThrows(IllegalArgumentException::class.java) {
            MmsPduEncoder.encodeLongInteger(-1L)
        }
    }

    @Test
    fun encodeSendReqEncodesDateMessageClassAndPriorityBeforeContentType() {
        val pdu = MmsPduEncoder.encodeSendReq(
            recipientAddress = "+15550100",
            mediaBytes = byteArrayOf(0x01, 0x02),
            mimeType = "image/png",
            fileName = "pic.png",
            caption = "",
            transactionId = "txn_hdr",
            dateEpochSec = 1_700_000_000L,
        )

        val parsed = parsePdu(pdu)
        assertEquals(1_700_000_000L, parsed.dateEpochSec)
        assertEquals(0x80, parsed.messageClass)
        assertEquals(0x81, parsed.priority)

        val expectedHeaderBytes = byteArrayOf(
            0x85.toByte(), 0x04, 0x65, 0x53, 0xF1.toByte(), 0x00, // Date = 1700000000
            0x8A.toByte(), 0x80.toByte(), // X-Mms-Message-Class = Personal
            0x8F.toByte(), 0x81.toByte(), // X-Mms-Priority = Normal
            0x84.toByte(), // Content-Type follows immediately
        )
        assertTrue(containsSubsequence(pdu, expectedHeaderBytes))

        assertThrows(IllegalArgumentException::class.java) {
            MmsPduEncoder.encodeSendReq(
                recipientAddress = "+15550100",
                mediaBytes = byteArrayOf(0x01),
                mimeType = "image/png",
                fileName = "pic.png",
                transactionId = "txn_neg_date",
                dateEpochSec = -1L,
            )
        }
    }

    @Test
    fun encodeSendReqUsesQuotedStringContentIdOnSmilMediaAndTextParts() {
        val pdu = MmsPduEncoder.encodeSendReq(
            recipientAddress = "+15550123",
            mediaBytes = byteArrayOf(0x47, 0x49, 0x46),
            mimeType = "image/gif",
            fileName = "photo.gif",
            caption = "hello",
            transactionId = "txn_cid",
            dateEpochSec = 1_700_000_000L,
        )

        val parsed = parsePdu(pdu)
        assertEquals(3, parsed.parts.size)
        assertEquals("<smil>", parsed.parts[0].contentId)
        assertEquals("<photo.gif>", parsed.parts[1].contentId)
        assertEquals("<text_0.txt>", parsed.parts[2].contentId)

        assertTrue(
            containsSubsequence(
                pdu,
                byteArrayOf(0xC0.toByte(), 0x22) + "<smil>".toByteArray(Charsets.UTF_8) + byteArrayOf(0x00),
            ),
        )
        assertTrue(
            containsSubsequence(
                pdu,
                byteArrayOf(0xC0.toByte(), 0x22) + "<photo.gif>".toByteArray(Charsets.UTF_8) + byteArrayOf(0x00),
            ),
        )
        assertTrue(
            containsSubsequence(
                pdu,
                byteArrayOf(0xC0.toByte(), 0x22) + "<text_0.txt>".toByteArray(Charsets.UTF_8) + byteArrayOf(0x00),
            ),
        )
    }

    @Test
    fun sanitizeRecipientStripsFormattingWhilePreservingLeadingPlus() {
        assertEquals("+15551234567", MmsPduEncoder.sanitizeRecipient("+1 (555) 123-4567"))
        assertEquals("5551234567", MmsPduEncoder.sanitizeRecipient("555-123-4567"))
        assertEquals("+442079460958", MmsPduEncoder.sanitizeRecipient(" +44 20 7946 0958 "))
        assertEquals("123456", MmsPduEncoder.sanitizeRecipient("123-45+6")) // non-leading '+' stripped
    }

    @Test
    fun encodeSendReqWithoutCaptionProducesTwoPartsAndOmitsTextFromSmil() {
        val media = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x00, 0xFF.toByte(), 0x3B)
        val pdu = MmsPduEncoder.encodeSendReq(
            recipientAddress = "555-0199",
            mediaBytes = media,
            mimeType = "image/gif",
            fileName = "funny.gif",
            caption = "   ",
            transactionId = "txn_nocap",
        )

        val parsed = parsePdu(pdu)
        assertEquals("5550199/TYPE=PLMN", parsed.to)
        assertEquals(2, parsed.parts.size)

        val smilPart = parsed.parts[0]
        assertEquals("application/smil", smilPart.contentTypeName)
        assertEquals("<smil>", smilPart.contentId)
        val smil = smilPart.data.toString(Charsets.UTF_8)
        assertTrue(smil.contains("<smil>"))
        assertTrue(smil.contains("<img src=\"funny.gif\" region=\"Image\"/>"))
        assertFalse(smil.contains("text_0.txt"))

        val mediaPart = parsed.parts[1]
        assertEquals(0x9D, mediaPart.contentTypeShortInt)
        assertEquals("<funny.gif>", mediaPart.contentId)
        assertEquals("funny.gif", mediaPart.contentLocation)
        assertArrayEquals(media, mediaPart.data)
    }

    @Test
    fun encodeSendReqWithUtf8CaptionProducesThreePartsAndPreservesBinaryMedia() {
        val gifHeader = "GIF89a".toByteArray(Charsets.US_ASCII)
        val binaryBody = ByteArray(200) { idx -> ((idx * 17) and 0xFF).toByte() }
        val gifBytes = gifHeader + binaryBody
        val caption = "Check this out 🎉 café 日本語"

        val pdu = MmsPduEncoder.encodeSendReq(
            recipientAddress = "+1 (555) 987-6543",
            mediaBytes = gifBytes,
            mimeType = "image/gif",
            fileName = "party.gif",
            caption = caption,
            transactionId = "txn_cap",
        )

        val parsed = parsePdu(pdu)
        assertEquals(3, parsed.parts.size)

        val smil = parsed.parts[0].data.toString(Charsets.UTF_8)
        assertTrue(smil.contains("<img src=\"party.gif\" region=\"Image\"/>"))
        assertTrue(smil.contains("<text src=\"text_0.txt\" region=\"Text\"/>"))

        val mediaPart = parsed.parts[1]
        assertEquals(0x9D, mediaPart.contentTypeShortInt)
        assertArrayEquals(gifBytes, mediaPart.data)

        val textPart = parsed.parts[2]
        assertEquals(0x83, textPart.contentTypeShortInt)
        assertEquals(0xEA, textPart.charsetMibEnumShortInt)
        assertEquals("<text_0.txt>", textPart.contentId)
        assertEquals("text_0.txt", textPart.contentLocation)
        assertEquals(caption, textPart.data.toString(Charsets.UTF_8))
        assertArrayEquals(caption.toByteArray(Charsets.UTF_8), textPart.data)
    }

    @Test
    fun encodeSendReqHandlesSupportedImageMimeTypesAndXmlEscapesFileName() {
        val payload = byteArrayOf(1, 2, 3, 4)

        val jpegPdu = parsePdu(
            MmsPduEncoder.encodeSendReq("+15550001", payload, "image/jpeg", "a&b<1>\"2'.jpg", transactionId = "t1"),
        )
        assertEquals(0x9E, jpegPdu.parts[1].contentTypeShortInt)
        val escapedSmil = jpegPdu.parts[0].data.toString(Charsets.UTF_8)
        assertTrue(escapedSmil.contains("<img src=\"a&amp;b&lt;1&gt;&quot;2&apos;.jpg\" region=\"Image\"/>"))

        val pngPdu = parsePdu(
            MmsPduEncoder.encodeSendReq("+15550001", payload, "image/png", "img.png", transactionId = "t2"),
        )
        assertEquals(0xA0, pngPdu.parts[1].contentTypeShortInt)

        val webpPdu = parsePdu(
            MmsPduEncoder.encodeSendReq("+15550001", payload, "image/webp", "img.webp", transactionId = "t3"),
        )
        assertEquals("image/webp", webpPdu.parts[1].contentTypeName)
    }

    // --- Minimal OMA/WAP M-Send.req parser for structural verification ---

    private data class ParsedPart(
        val contentTypeShortInt: Int? = null,
        val contentTypeName: String? = null,
        val charsetMibEnumShortInt: Int? = null,
        val contentId: String? = null,
        val contentLocation: String? = null,
        val data: ByteArray = ByteArray(0),
    )

    private fun containsSubsequence(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    private data class ParsedSendReq(
        val messageType: Int,
        val transactionId: String,
        val mmsVersion: Int,
        val to: String,
        val fromToken: Int,
        val dateEpochSec: Long,
        val messageClass: Int,
        val priority: Int,
        val contentTypeShortInt: Int,
        val contentTypeParamType: String,
        val contentTypeParamStart: String,
        val parts: List<ParsedPart>,
    )

    private fun parsePdu(pdu: ByteArray): ParsedSendReq {
        var idx = 0
        fun nextU8(): Int = pdu[idx++].toInt() and 0xFF
        fun readCString(): String {
            if ((pdu[idx].toInt() and 0xFF) == 0x7F) idx++
            val start = idx
            while ((pdu[idx].toInt() and 0xFF) != 0) idx++
            val s = String(pdu, start, idx - start, Charsets.UTF_8)
            idx++ // consume 0x00
            return s
        }
        fun readQuotedString(): String {
            assertEquals(0x22, nextU8())
            val start = idx
            while ((pdu[idx].toInt() and 0xFF) != 0) idx++
            val s = String(pdu, start, idx - start, Charsets.UTF_8)
            idx++ // consume 0x00
            return s
        }
        fun readLongInteger(): Long {
            val len = nextU8()
            assertTrue("long-integer length must be 1..8, was $len", len in 1..8)
            var value = 0L
            repeat(len) {
                value = (value shl 8) or nextU8().toLong()
            }
            return value
        }
        fun readUintVar(): Int {
            var value = 0
            while (true) {
                val b = nextU8()
                value = (value shl 7) or (b and 0x7F)
                if ((b and 0x80) == 0) return value
            }
        }
        fun readValueLength(): Int {
            val b = nextU8()
            return if (b == 0x1F) readUintVar() else b
        }

        // X-Mms-Message-Type
        assertEquals(0x8C, nextU8())
        val messageType = nextU8()

        // X-Mms-Transaction-Id
        assertEquals(0x98, nextU8())
        val txnId = readCString()

        // X-Mms-MMS-Version
        assertEquals(0x8D, nextU8())
        val version = nextU8()

        // To
        assertEquals(0x97, nextU8())
        val to = readCString()

        // From
        assertEquals(0x89, nextU8())
        assertEquals(0x01, nextU8())
        val fromToken = nextU8()

        // Date
        assertEquals(0x85, nextU8())
        val dateEpochSec = readLongInteger()

        // X-Mms-Message-Class
        assertEquals(0x8A, nextU8())
        val messageClass = nextU8()

        // X-Mms-Priority
        assertEquals(0x8F, nextU8())
        val priority = nextU8()

        // Content-Type
        assertEquals(0x84, nextU8())
        val ctLen = readValueLength()
        val ctEnd = idx + ctLen
        val ctShortInt = nextU8()
        var paramType = ""
        var paramStart = ""
        while (idx < ctEnd) {
            when (val p = nextU8()) {
                0x89 -> paramType = readCString()
                0x8A -> paramStart = readCString()
                else -> throw AssertionError("Unexpected Content-Type parameter: 0x${p.toString(16)}")
            }
        }
        assertEquals(ctEnd, idx)

        val partCount = readUintVar()
        val parts = mutableListOf<ParsedPart>()
        repeat(partCount) {
            val headersLen = readUintVar()
            val dataLen = readUintVar()
            val headersEnd = idx + headersLen

            var partCtShort: Int? = null
            var partCtName: String? = null
            var charsetShort: Int? = null
            val firstCtByte = pdu[idx].toInt() and 0xFF
            if (firstCtByte <= 0x1F) {
                val len = readValueLength()
                val ctBlockEnd = idx + len
                partCtShort = nextU8()
                while (idx < ctBlockEnd) {
                    val param = nextU8()
                    if (param == 0x81) {
                        charsetShort = nextU8()
                    } else {
                        throw AssertionError("Unexpected part CT param: 0x${param.toString(16)}")
                    }
                }
                assertEquals(ctBlockEnd, idx)
            } else if ((firstCtByte and 0x80) != 0) {
                partCtShort = nextU8()
            } else {
                partCtName = readCString()
            }

            var contentId: String? = null
            var contentLocation: String? = null
            while (idx < headersEnd) {
                when (val h = nextU8()) {
                    0xC0 -> contentId = readQuotedString()
                    0x8E -> contentLocation = readCString()
                    else -> throw AssertionError("Unexpected part header: 0x${h.toString(16)}")
                }
            }
            assertEquals(headersEnd, idx)

            val data = pdu.copyOfRange(idx, idx + dataLen)
            idx += dataLen

            parts += ParsedPart(
                contentTypeShortInt = partCtShort,
                contentTypeName = partCtName,
                charsetMibEnumShortInt = charsetShort,
                contentId = contentId,
                contentLocation = contentLocation,
                data = data,
            )
        }
        assertEquals(pdu.size, idx)

        return ParsedSendReq(
            messageType = messageType,
            transactionId = txnId,
            mmsVersion = version,
            to = to,
            fromToken = fromToken,
            dateEpochSec = dateEpochSec,
            messageClass = messageClass,
            priority = priority,
            contentTypeShortInt = ctShortInt,
            contentTypeParamType = paramType,
            contentTypeParamStart = paramStart,
            parts = parts,
        )
    }
}
