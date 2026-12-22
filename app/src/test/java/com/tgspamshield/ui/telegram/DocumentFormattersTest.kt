package com.tgspamshield.ui.telegram

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentFormattersTest {

    @Test
    fun formatFileSizeFormatsBytesKilobytesMegabytesAndGigabytes() {
        assertEquals("0 B", formatFileSize(-10L))
        assertEquals("0 B", formatFileSize(0L))
        assertEquals("512 B", formatFileSize(512L))
        assertEquals("1023 B", formatFileSize(1023L))
        assertEquals("1.0 KB", formatFileSize(1024L))
        assertEquals("1.5 KB", formatFileSize(1536L))
        assertEquals("2.4 MB", formatFileSize(2_516_582L))
        assertEquals("1.0 GB", formatFileSize(1_073_741_824L))
    }

    @Test
    fun extractFileExtensionUsesFileNameThenMimeTypeFallback() {
        assertEquals("PDF", extractFileExtension("inspection.pdf", "application/pdf"))
        assertEquals("GZ", extractFileExtension("logs.tar.gz", null))
        assertEquals("DOCX", extractFileExtension("  contract.docx  ", null))
        assertEquals(
            "PDF",
            extractFileExtension("README", "application/pdf"),
        )
        assertEquals(
            "XLSX",
            extractFileExtension(
                fileName = null,
                mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            ),
        )
        assertEquals(
            "TXT",
            extractFileExtension(fileName = ".hidden", mimeType = "text/plain; charset=utf-8"),
        )
        assertEquals("", extractFileExtension("no_extension", "application/octet-stream"))
        assertEquals("", extractFileExtension(null, null))
    }

    @Test
    fun formatDocumentSubtitleCombinesSizeAndExtensionCleanly() {
        assertEquals(
            "2.4 MB • PDF",
            formatDocumentSubtitle(
                fileSizeBytes = 2_516_582L,
                fileName = "inspection.pdf",
                mimeType = "application/pdf",
            ),
        )
        assertEquals(
            "PDF",
            formatDocumentSubtitle(
                fileSizeBytes = null,
                fileName = "report.pdf",
                mimeType = null,
            ),
        )
        assertEquals(
            "1.0 KB",
            formatDocumentSubtitle(
                fileSizeBytes = 1024L,
                fileName = "README",
                mimeType = null,
            ),
        )
        assertEquals(
            "Document",
            formatDocumentSubtitle(
                fileSizeBytes = 0L,
                fileName = null,
                mimeType = null,
            ),
        )
    }
}
