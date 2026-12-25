package com.tgspamshield.ui.telegram

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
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

internal val DocumentDescriptionIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "DocumentDescription",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd,
        ) {
            moveTo(14.17f, 2.0f)
            horizontalLineTo(6.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(16.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(12.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(7.83f)
            curveToRelative(0.0f, -0.53f, -0.21f, -1.04f, -0.59f, -1.41f)
            lineToRelative(-3.83f, -3.83f)
            curveTo(15.21f, 2.21f, 14.7f, 2.0f, 14.17f, 2.0f)
            close()
            moveTo(9.0f, 16.0f)
            horizontalLineToRelative(6.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
            reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
            horizontalLineTo(9.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
            reflectiveCurveToRelative(0.45f, -1.0f, 1.0f, -1.0f)
            close()
            moveTo(9.0f, 12.0f)
            horizontalLineToRelative(6.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
            reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
            horizontalLineTo(9.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
            reflectiveCurveToRelative(0.45f, -1.0f, 1.0f, -1.0f)
            close()
            moveTo(13.0f, 8.0f)
            verticalLineTo(3.5f)
            lineTo(18.5f, 9.0f)
            horizontalLineTo(14.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
            close()
        }
    }.build()
}

internal val PhotoImageIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "PhotoImage",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd,
        ) {
            moveTo(21.0f, 19.0f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineTo(5.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            close()
            moveTo(8.5f, 13.5f)
            lineToRelative(2.5f, 3.01f)
            lineTo(14.5f, 12.0f)
            lineToRelative(4.5f, 6.0f)
            horizontalLineTo(5.0f)
            lineToRelative(3.5f, -4.5f)
            close()
        }
    }.build()
}

