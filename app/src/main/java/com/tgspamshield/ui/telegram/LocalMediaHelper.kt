package com.tgspamshield.ui.telegram

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

object LocalBitmapCache {
    private const val MAX_CACHE_ENTRIES = 32

    private val cache = LruCache<String, ImageBitmap>(MAX_CACHE_ENTRIES)

    private fun cacheKey(path: String, maxDimensionPx: Int): String = "$path@$maxDimensionPx"

    fun videoFrameCacheKey(path: String): String = "$path#frame"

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

    suspend fun loadDownsampledBitmapFromSource(
        context: Context,
        source: String,
        maxDimensionPx: Int = 1024,
    ): ImageBitmap? {
        if (source.isBlank() || maxDimensionPx <= 0) return null
        getCached(source, maxDimensionPx)?.let { return it }

        if (!source.startsWith("content://") && !source.startsWith("file://")) {
            return loadDownsampledBitmap(source, maxDimensionPx)
        }

        return withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(source)
                val bounds = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                val boundsStream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext null
                boundsStream.use { stream ->
                    try {
                        BitmapFactory.decodeStream(stream, null, bounds)
                    } finally {
                        if (stream is ByteArrayInputStream) {
                            stream.reset()
                        }
                    }
                }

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
                val decodeStream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext null
                val bitmap = decodeStream.use { stream ->
                    try {
                        BitmapFactory.decodeStream(stream, null, decodeOptions)?.asImageBitmap()
                    } finally {
                        if (stream is ByteArrayInputStream) {
                            stream.reset()
                        }
                    }
                }
                if (bitmap != null) {
                    cache.put(cacheKey(source, maxDimensionPx), bitmap)
                }
                bitmap
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
    }

    suspend fun loadVideoFrameBitmap(
        path: String,
        maxDimensionPx: Int = 512,
    ): ImageBitmap? {
        if (path.isBlank() || maxDimensionPx <= 0) return null
        val frameKey = videoFrameCacheKey(path)
        getCached(frameKey, maxDimensionPx)?.let { return it }

        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                val file = File(path)
                if (!file.exists() || !file.isFile || file.length() <= 0L) {
                    return@withContext null
                }
                retriever.setDataSource(path)
                val raw = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                    ?: return@withContext null
                val maxSide = maxOf(raw.width, raw.height)
                val scaled = if (maxSide > maxDimensionPx && maxSide > 0) {
                    val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
                    val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(raw, targetW, targetH, true).also {
                        if (it !== raw) raw.recycle()
                    }
                } else {
                    raw
                }
                val imageBitmap = scaled.asImageBitmap()
                cache.put(cacheKey(frameKey, maxDimensionPx), imageBitmap)
                imageBitmap
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    fun evictPath(path: String) {
        if (path.isBlank()) return
        val prefix = "$path@"
        val keysToRemove = cache.snapshot().keys.filter { it.startsWith(prefix) }
        keysToRemove.forEach { cache.remove(it) }
    }

    fun clear() {
        cache.evictAll()
    }
}

private val stagedPhotoSeq = AtomicInteger(0)

suspend fun stageUriToCacheFile(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    var outFile: File? = null
    try {
        val dir = File(context.cacheDir, "outgoing_media")
        dir.mkdirs()
        if (!dir.isDirectory) {
            return@withContext null
        }

        val target = File(dir, "photo_${System.currentTimeMillis()}_${stagedPhotoSeq.incrementAndGet()}.jpg")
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
