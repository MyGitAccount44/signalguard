package com.tgspamshield.ui.common

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class CopiedShareFile(
    val file: File,
    val mimeType: String,
    val sizeBytes: Long?,
)

fun copyUriToShareCache(
    contentResolver: ContentResolver,
    uri: Uri,
    cacheDir: File,
    fallbackMimeType: String? = null,
): CopiedShareFile? {
    val resolverMime = try {
        contentResolver.getType(uri)?.trim()?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) {
        null
    }
    val fallbackMime = fallbackMimeType?.trim()?.takeIf { it.isNotBlank() }
    val resolvedMimeType = when {
        resolverMime != null && !resolverMime.endsWith("/*") -> resolverMime
        fallbackMime != null && !fallbackMime.endsWith("/*") -> fallbackMime
        resolverMime != null && resolverMime != "*/*" -> resolverMime
        fallbackMime != null && fallbackMime != "*/*" -> fallbackMime
        else -> "application/octet-stream"
    }
    val metadata = queryStreamMetadata(contentResolver, uri)
    val ext = resolveExtensionForMimeType(resolvedMimeType)
    val sanitizedDisplayName = sanitizeSharedFileName(metadata.displayName)
    val copiedFile = copySharedStreamToCache(
        contentResolver = contentResolver,
        uri = uri,
        cacheDir = cacheDir,
        preferredFileName = sanitizedDisplayName,
        fallbackExt = ext,
    ) ?: return null

    val resolvedSizeBytes = metadata.sizeBytes?.takeIf { it > 0L }
        ?: copiedFile.length().takeIf { it > 0L }
    return CopiedShareFile(
        file = copiedFile,
        mimeType = resolvedMimeType,
        sizeBytes = resolvedSizeBytes,
    )
}

suspend fun copyUriToShareCacheAsync(
    context: Context,
    uri: Uri,
    fallbackMimeType: String? = null,
): CopiedShareFile? = withContext(Dispatchers.IO) {
    try {
        copyUriToShareCache(
            contentResolver = context.contentResolver,
            uri = uri,
            cacheDir = context.cacheDir,
            fallbackMimeType = fallbackMimeType,
        )
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }
}

private data class SharedStreamMetadata(
    val displayName: String? = null,
    val sizeBytes: Long? = null,
)

private fun queryStreamMetadata(
    contentResolver: ContentResolver,
    uri: Uri,
): SharedStreamMetadata {
    return try {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return SharedStreamMetadata()
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                cursor.getString(nameIdx)
            } else {
                null
            }
            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                cursor.getLong(sizeIdx).takeIf { it > 0L }
            } else {
                null
            }
            SharedStreamMetadata(displayName = name, sizeBytes = size)
        } ?: SharedStreamMetadata()
    } catch (_: Throwable) {
        SharedStreamMetadata()
    }
}

internal fun sanitizeSharedFileName(rawName: String?): String? {
    val trimmed = rawName?.trim() ?: return null
    if (trimmed.isEmpty()) return null
    val cleaned = buildString(trimmed.length) {
        for (ch in trimmed) {
            when {
                ch.code < 32 || ch.code == 127 -> Unit
                ch == '/' || ch == '\\' -> append('_')
                else -> append(ch)
            }
        }
    }.trim().trimStart('.')
    if (cleaned.isEmpty()) return null
    val noTraversal = cleaned.replace("..", "_").trimStart('.')
    return noTraversal
        .takeIf { it.isNotBlank() && it != "." }
        ?.take(180)
}

private fun resolveExtensionForMimeType(mimeType: String): String {
    val normalized = mimeType.trim().lowercase(Locale.US).substringBefore(';').trim()
    return when (normalized) {
        "image/gif" -> "gif"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/jpeg", "image/jpg", "image/*" -> "jpg"
        "application/vnd.android.package-archive" -> "apk"
        "application/pdf" -> "pdf"
        "application/zip", "application/x-zip-compressed" -> "zip"
        else -> MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(normalized)
            ?.takeIf { it.isNotBlank() }
            ?: "bin"
    }
}

private fun copySharedStreamToCache(
    contentResolver: ContentResolver,
    uri: Uri,
    cacheDir: File,
    preferredFileName: String?,
    fallbackExt: String,
): File? {
    var targetDir: File? = null
    var targetFile: File? = null
    return try {
        val timestamp = System.currentTimeMillis()
        val sharedRoot = File(cacheDir, "shared")
        var dir = File(sharedRoot, timestamp.toString())
        var suffix = 1
        while (dir.exists()) {
            dir = File(sharedRoot, "${timestamp}_${suffix++}")
        }
        if (!dir.mkdirs() && !dir.exists()) {
            return null
        }
        targetDir = dir

        val effectiveFileName = preferredFileName ?: "shared_$timestamp.$fallbackExt"
        val file = File(dir, effectiveFileName)
        targetFile = file

        val inputStream = contentResolver.openInputStream(uri) ?: run {
            dir.delete()
            return null
        }
        inputStream.use { input ->
            file.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        if (file.exists() && file.length() > 0L) {
            file
        } else {
            file.delete()
            dir.delete()
            null
        }
    } catch (_: Throwable) {
        targetFile?.delete()
        targetDir?.delete()
        null
    }
}
