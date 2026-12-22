package com.tgspamshield.ui.telegram

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

fun openDownloadedDocument(
    context: Context,
    filePath: String,
    mimeType: String?,
): Boolean {
    if (filePath.isBlank()) {
        Toast.makeText(context, "Document file is missing.", Toast.LENGTH_SHORT).show()
        return false
    }
    val file = File(filePath)
    if (!file.exists() || !file.isFile) {
        Toast.makeText(context, "Document file is missing.", Toast.LENGTH_SHORT).show()
        return false
    }

    val explicitMime = mimeType
        ?.trim()
        ?.takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
    val ext = extractFileExtension(file.name, mimeType).lowercase(Locale.US)
    val inferredMime = if (ext.isNotBlank()) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    } else {
        null
    }
    val resolvedMime = explicitMime
        ?: inferredMime
        ?: mimeType?.trim()?.takeIf { it.isNotBlank() }
        ?: "*/*"

    val authority = "${context.packageName}.fileprovider"
    val uri = runCatching {
        FileProvider.getUriForFile(context, authority, file)
    }.getOrNull()
    if (uri == null) {
        Toast.makeText(context, "Unable to open ${file.name.ifBlank { "document" }}.", Toast.LENGTH_SHORT).show()
        return false
    }

    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, resolvedMime)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    val chooserIntent = Intent.createChooser(viewIntent, file.name.ifBlank { "Open document" }).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    return try {
        if (viewIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(chooserIntent)
        } else {
            context.startActivity(viewIntent)
        }
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(
            context,
            "No app installed to open ${file.name.ifBlank { "this document" }}.",
            Toast.LENGTH_SHORT,
        ).show()
        false
    } catch (_: Throwable) {
        Toast.makeText(
            context,
            "Unable to open ${file.name.ifBlank { "this document" }}.",
            Toast.LENGTH_SHORT,
        ).show()
        false
    }
}
