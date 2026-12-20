package com.tgspamshield.ui.common

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import com.tgspamshield.ui.telegram.LocalBitmapCache

@Composable
fun LoopingGifVideoView(
    filePath: String,
    thumbnailPath: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    var fallbackBitmap by remember(filePath, thumbnailPath) {
        mutableStateOf<ImageBitmap?>(
            resolveCachedFallbackBitmap(filePath = filePath, thumbnailPath = thumbnailPath),
        )
    }
    LaunchedEffect(filePath, thumbnailPath) {
        if (fallbackBitmap == null && !thumbnailPath.isNullOrBlank()) {
            fallbackBitmap = LocalBitmapCache.loadDownsampledBitmap(thumbnailPath, maxDimensionPx = 512)
                ?: LocalBitmapCache.loadVideoFrameBitmap(thumbnailPath, maxDimensionPx = 512)
        }
        if (fallbackBitmap == null && filePath.isNotBlank()) {
            fallbackBitmap = LocalBitmapCache.loadVideoFrameBitmap(filePath, maxDimensionPx = 512)
                ?: LocalBitmapCache.loadDownsampledBitmap(filePath, maxDimensionPx = 512)
        }
    }

    var isVideoRendering by remember(filePath) { mutableStateOf(false) }
    var playerFailed by remember(filePath) { mutableStateOf(false) }
    var videoWidth by remember(filePath) { mutableIntStateOf(0) }
    var videoHeight by remember(filePath) { mutableIntStateOf(0) }

    Box(modifier = modifier) {
        val loadedFallback = fallbackBitmap
        if (loadedFallback != null && (!isVideoRendering || playerFailed)) {
            Image(
                bitmap = loadedFallback,
                contentDescription = "GIF preview",
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (filePath.isNotBlank() && !playerFailed) {
            key(filePath) {
                val cropVideo = contentScale == ContentScale.Crop
                val holder = remember(filePath) {
                    GifMediaPlayerHolder(
                        filePath = filePath,
                        onVideoSize = { w, h ->
                            videoWidth = w
                            videoHeight = h
                        },
                        onFirstFrame = {
                            isVideoRendering = true
                        },
                        onError = {
                            playerFailed = true
                            isVideoRendering = false
                        },
                    )
                }

                DisposableEffect(holder) {
                    onDispose {
                        holder.release()
                    }
                }

                AndroidView(
                    factory = { context ->
                        TextureView(context).apply {
                            isOpaque = false
                            tag = holder
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(
                                    surface: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    updateTextureTransform(
                                        textureView = this@apply,
                                        viewWidth = width,
                                        viewHeight = height,
                                        videoWidth = videoWidth,
                                        videoHeight = videoHeight,
                                        crop = cropVideo,
                                    )
                                    holder.attachSurface(surface)
                                }

                                override fun onSurfaceTextureSizeChanged(
                                    surface: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    updateTextureTransform(
                                        textureView = this@apply,
                                        viewWidth = width,
                                        viewHeight = height,
                                        videoWidth = videoWidth,
                                        videoHeight = videoHeight,
                                        crop = cropVideo,
                                    )
                                }

                                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                    holder.release()
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                                    if (!isVideoRendering) {
                                        isVideoRendering = true
                                    }
                                }
                            }
                        }
                    },
                    update = { textureView ->
                        updateTextureTransform(
                            textureView = textureView,
                            viewWidth = textureView.width,
                            viewHeight = textureView.height,
                            videoWidth = videoWidth,
                            videoHeight = videoHeight,
                            crop = cropVideo,
                        )
                    },
                    onRelease = { textureView ->
                        (textureView.tag as? GifMediaPlayerHolder)?.release()
                        textureView.surfaceTextureListener = null
                        textureView.tag = null
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

private fun resolveCachedFallbackBitmap(
    filePath: String,
    thumbnailPath: String?,
): ImageBitmap? {
    if (!thumbnailPath.isNullOrBlank()) {
        LocalBitmapCache.getCached(thumbnailPath, 512)?.let { return it }
        LocalBitmapCache.getCached(LocalBitmapCache.videoFrameCacheKey(thumbnailPath), 512)
            ?.let { return it }
    }
    if (filePath.isNotBlank()) {
        LocalBitmapCache.getCached(LocalBitmapCache.videoFrameCacheKey(filePath), 512)
            ?.let { return it }
        LocalBitmapCache.getCached(filePath, 512)?.let { return it }
    }
    return null
}

private fun updateTextureTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    crop: Boolean,
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (crop) {
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        }
    } else {
        if (videoRatio > viewRatio) {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        } else {
            scaleX = viewRatio / videoRatio
            scaleY = 1f
        }
    }
    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    textureView.setTransform(matrix)
}

internal class GifMediaPlayerHolder(
    private val filePath: String,
    private val onVideoSize: (Int, Int) -> Unit,
    private val onFirstFrame: () -> Unit,
    private val onError: () -> Unit,
) {
    private var mediaPlayer: MediaPlayer? = null
    private var surface: Surface? = null
    private var released = false

    fun attachSurface(surfaceTexture: SurfaceTexture) {
        if (released) return
        releasePlayerOnly()

        val newSurface = try {
            Surface(surfaceTexture)
        } catch (_: Throwable) {
            onError()
            return
        }
        surface = newSurface

        val player = try {
            MediaPlayer()
        } catch (_: Throwable) {
            runCatching { newSurface.release() }
            surface = null
            onError()
            return
        }
        mediaPlayer = player

        try {
            player.setSurface(newSurface)
            player.setDataSource(filePath)
            player.isLooping = true
            player.setVolume(0f, 0f)
            player.setOnVideoSizeChangedListener { _, width, height ->
                if (!released && width > 0 && height > 0) {
                    onVideoSize(width, height)
                }
            }
            player.setOnInfoListener { _, what, _ ->
                if (!released && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    onFirstFrame()
                }
                false
            }
            player.setOnPreparedListener { mp ->
                if (released) return@setOnPreparedListener
                try {
                    mp.isLooping = true
                    mp.setVolume(0f, 0f)
                    mp.start()
                } catch (_: Throwable) {
                    onError()
                }
            }
            player.setOnErrorListener { _, _, _ ->
                if (!released) {
                    onError()
                }
                true
            }
            player.prepareAsync()
        } catch (_: Throwable) {
            release()
            onError()
        }
    }

    private fun releasePlayerOnly() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) {
                    mp.stop()
                }
            }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        val activeSurface = surface
        surface = null
        if (activeSurface != null) {
            runCatching { activeSurface.release() }
        }
    }

    fun release() {
        released = true
        releasePlayerOnly()
    }
}
