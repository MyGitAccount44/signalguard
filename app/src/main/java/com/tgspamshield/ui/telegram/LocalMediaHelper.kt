package com.tgspamshield.ui.telegram

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object LocalBitmapCache {
    private const val MAX_CACHE_ENTRIES = 32

    private val cache = LruCache<String, ImageBitmap>(MAX_CACHE_ENTRIES)

    private fun cacheKey(path: String, maxDimensionPx: Int): String = "$path@$maxDimensionPx"

    fun getCached(path: String, maxDimensionPx: Int = 1080): ImageBitmap? {
        if (path.isBlank() || maxDimensionPx <= 0) return null
        return cache.get(cacheKey(path, maxDimensionPx))
    }

    suspend fun loadDownsampledBitmap(
        path: String,
        maxDimensionPx: Int = 1080,
    ): ImageBitmap? {
        if (path.isBlank() || maxDimensionPx <= 0) return null
        getCached(path, maxDimensionPx)?.let { return it }

        return withContext(Dispatchers.IO) {
            try {
                val file = File(path)
                if (!file.exists() || !file.isFile || file.length() <= 0L) {
                    return@withContext null
                }

                val bounds = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeFile(path, bounds)

                val outWidth = bounds.outWidth
                val outHeight = bounds.outHeight
                if (outWidth <= 0 || outHeight <= 0) {
                    return@withContext null
                }

                var sampleSize = 1
                while (outWidth / sampleSize > maxDimensionPx || outHeight / sampleSize > maxDimensionPx) {
                    sampleSize *= 2
                }

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                }
                val bitmap = BitmapFactory.decodeFile(path, decodeOptions)?.asImageBitmap()
                if (bitmap != null) {
                    cache.put(cacheKey(path, maxDimensionPx), bitmap)
                }
                bitmap
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun clear() {
        cache.evictAll()
    }
}

suspend fun stageUriToCacheFile(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    var outFile: File? = null
    try {
        val dir = File(context.cacheDir, "outgoing_media")
        dir.mkdirs()
        if (!dir.isDirectory) {
            return@withContext null
        }

        val target = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        outFile = target

        val inputStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
        inputStream.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }

        if (target.exists() && target.length() > 0L) {
            target.absolutePath
        } else {
            target.delete()
            null
        }
    } catch (ce: CancellationException) {
        outFile?.delete()
        throw ce
    } catch (_: Throwable) {
        outFile?.delete()
        null
    }
}
