package com.tgspamshield.ui.telegram

import java.util.Locale

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / kb)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / mb)
        else -> String.format(Locale.US, "%.1f GB", bytes / gb)
    }
}

fun extractFileExtension(fileName: String?, mimeType: String?): String {
    val trimmedName = fileName?.trim().orEmpty()
    val dotIndex = trimmedName.lastIndexOf('.')
    if (dotIndex > 0 && dotIndex < trimmedName.lastIndex) {
        val ext = trimmedName.substring(dotIndex + 1)
        if (ext.length in 1..10 && ext.all { it.isLetterOrDigit() }) {
            return ext.uppercase(Locale.US)
        }
    }

    val normalizedMime = mimeType
        ?.trim()
        ?.lowercase(Locale.US)
        ?.substringBefore(';')
        ?.trim()
        .orEmpty()
    if (normalizedMime.isEmpty()) return ""

    MIME_TO_EXTENSION[normalizedMime]?.let { return it }

    val subtype = normalizedMime.substringAfter('/', missingDelimiterValue = "")
    return if (subtype != "octet-stream" &&
        subtype.length in 1..8 &&
        subtype.all { it.isLetterOrDigit() }
    ) {
        subtype.uppercase(Locale.US)
    } else {
        ""
    }
}

fun formatDocumentSubtitle(
    fileSizeBytes: Long?,
    fileName: String?,
    mimeType: String?,
): String {
    val sizePart = fileSizeBytes?.takeIf { it > 0L }?.let(::formatFileSize)
    val extPart = extractFileExtension(fileName, mimeType).takeIf { it.isNotBlank() }
    return listOfNotNull(sizePart, extPart)
        .joinToString(" • ")
        .ifBlank { "Document" }
}

private val MIME_TO_EXTENSION = mapOf(
    "application/pdf" to "PDF",
    "text/plain" to "TXT",
    "text/csv" to "CSV",
    "text/html" to "HTML",
    "text/markdown" to "MD",
    "application/json" to "JSON",
    "application/rtf" to "RTF",
    "application/zip" to "ZIP",
    "application/x-zip-compressed" to "ZIP",
    "application/x-rar-compressed" to "RAR",
    "application/vnd.rar" to "RAR",
    "application/x-7z-compressed" to "7Z",
    "application/msword" to "DOC",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "DOCX",
    "application/vnd.ms-excel" to "XLS",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "XLSX",
    "application/vnd.ms-powerpoint" to "PPT",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "PPTX",
    "application/vnd.android.package-archive" to "APK",
    "image/jpeg" to "JPG",
    "image/png" to "PNG",
    "image/webp" to "WEBP",
    "image/gif" to "GIF",
    "video/mp4" to "MP4",
    "audio/mpeg" to "MP3",
    "audio/ogg" to "OGG",
)
