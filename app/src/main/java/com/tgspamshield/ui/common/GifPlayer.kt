package com.tgspamshield.ui.common

import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgspamshield.ui.telegram.LocalBitmapCache

@Composable
fun LoopingGifVideoView(
    filePath: String,
    thumbnailPath: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    cornerRadiusDp: Float = 12f,
) {
    val safeCornerRadiusDp = cornerRadiusDp.coerceAtLeast(0f)
    val density = LocalDensity.current
    val cornerRadiusPx = remember(safeCornerRadiusDp, density) {
        with(density) { safeCornerRadiusDp.dp.toPx().coerceAtLeast(0f) }
    }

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

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(safeCornerRadiusDp.dp))
            .clipToBounds(),
    ) {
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
                        val outlineProvider = MutableRoundedOutlineProvider(cornerRadiusPx)
                        val textureView = TextureView(context).apply {
                            isOpaque = false
                            this.outlineProvider = outlineProvider
                            clipToOutline = true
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
                                        videoWidth = holder.videoWidth,
                                        videoHeight = holder.videoHeight,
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
                                        videoWidth = holder.videoWidth,
                                        videoHeight = holder.videoHeight,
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
                            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                                val tv = view as TextureView
                                updateTextureTransform(
                                    textureView = tv,
                                    viewWidth = tv.width,
                                    viewHeight = tv.height,
                                    videoWidth = holder.videoWidth,
                                    videoHeight = holder.videoHeight,
                                    crop = cropVideo,
                                )
                            }
                        }

                        FrameLayout(context).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            )
                            clipChildren = true
                            clipToPadding = true
                            this.outlineProvider = outlineProvider
                            clipToOutline = true
                            tag = outlineProvider
                            addView(
                                textureView,
                                FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                ),
                            )
                        }
                    },
                    update = { container ->
                        val outlineProvider = container.tag as? MutableRoundedOutlineProvider
                        val textureView = container.getChildAt(0) as? TextureView
                        if (outlineProvider != null && outlineProvider.radiusPx != cornerRadiusPx) {
                            outlineProvider.radiusPx = cornerRadiusPx
                            runCatching { container.invalidateOutline() }
                            runCatching { textureView?.invalidateOutline() }
                        }
                        if (textureView != null) {
                            updateTextureTransform(
                                textureView = textureView,
                                viewWidth = textureView.width,
                                viewHeight = textureView.height,
                                videoWidth = videoWidth.takeIf { it > 0 } ?: holder.videoWidth,
                                videoHeight = videoHeight.takeIf { it > 0 } ?: holder.videoHeight,
                                crop = cropVideo,
                            )
                        }
                    },
                    onRelease = { container ->
                        val textureView = container.getChildAt(0) as? TextureView
                        (textureView?.tag as? GifMediaPlayerHolder)?.release()
                        textureView?.surfaceTextureListener = null
                        textureView?.tag = null
                        container.removeAllViews()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
@JvmName("LoopingGifVideoViewDp")
fun LoopingGifVideoView(
    filePath: String,
    thumbnailPath: String?,
    cornerRadiusDp: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    LoopingGifVideoView(
        filePath = filePath,
        thumbnailPath = thumbnailPath,
        modifier = modifier,
        contentScale = contentScale,
        cornerRadiusDp = cornerRadiusDp.value,
    )
}

@Composable
fun VideoLightboxDialog(
    videoPath: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler(onBack = onDismiss)
        var playbackError by remember(videoPath) { mutableStateOf(false) }
        var isPrepared by remember(videoPath) { mutableStateOf(false) }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .testTag("video_lightbox_dialog"),
        ) {
            if (playbackError) {
                Text(
                    text = "Unable to play video.",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag("video_lightbox_error"),
                )
            } else {
                key(videoPath) {
                    val holder = remember(videoPath) { VideoPlayerViewHolder() }
                    DisposableEffect(holder) {
                        onDispose {
                            holder.release()
                        }
                    }

                    AndroidView(
                        factory = { context ->
                            val container = FrameLayout(context).apply {
                                clipChildren = true
                                clipToPadding = true
                                clipToOutline = true
                            }
                            val mediaController = MediaController(context)
                            val videoView = VideoView(context).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    Gravity.CENTER,
                                )
                                setOnPreparedListener { mediaPlayer ->
                                    isPrepared = true
                                    runCatching { mediaPlayer.setVolume(1f, 1f) }
                                    runCatching {
                                        mediaController.setAnchorView(container)
                                        if (isAttachedToWindow) {
                                            mediaController.show(0)
                                        }
                                    }
                                    runCatching { start() }
                                }
                                setOnErrorListener { _, _, _ ->
                                    playbackError = true
                                    true
                                }
                                setMediaController(mediaController)
                                mediaController.setAnchorView(container)
                            }
                            container.addView(videoView)
                            holder.attach(
                                container = container,
                                videoView = videoView,
                                mediaController = mediaController,
                                attachedPath = videoPath,
                            )
                            runCatching { videoView.setVideoPath(videoPath) }
                            container
                        },
                        update = { container ->
                            val videoView = container.getChildAt(0) as? VideoView
                            if (videoView != null && holder.attachedPath != videoPath) {
                                holder.attachedPath = videoPath
                                isPrepared = false
                                playbackError = false
                                runCatching { videoView.setVideoPath(videoPath) }
                            }
                        },
                        onRelease = {
                            holder.release()
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("video_lightbox_player"),
                    )

                    if (!isPrepared) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("btn_close_video_lightbox"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close video",
                    tint = Color.White,
                )
            }
        }
    }
}

private class MutableRoundedOutlineProvider(
    var radiusPx: Float,
) : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        if (view.width > 0 && view.height > 0) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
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

internal fun computeTextureTransformScale(
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    crop: Boolean,
): Pair<Float, Float>? {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return null
    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    return if (crop) {
        if (videoRatio > viewRatio) {
            (videoRatio / viewRatio) to 1f
        } else {
            1f to (viewRatio / videoRatio)
        }
    } else {
        if (videoRatio > viewRatio) {
            1f to (viewRatio / videoRatio)
        } else {
            (videoRatio / viewRatio) to 1f
        }
    }
}

private fun updateTextureTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    crop: Boolean,
) {
    val (scaleX, scaleY) = computeTextureTransformScale(
        viewWidth = viewWidth,
        viewHeight = viewHeight,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
        crop = crop,
    ) ?: return
    runCatching {
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
        textureView.setTransform(matrix)
    }
}

internal class GifMediaPlayerHolder(
    private val filePath: String,
    private val onVideoSize: (Int, Int) -> Unit,
    private val onFirstFrame: () -> Unit,
    private val onError: () -> Unit,
) {
    @Volatile
    var videoWidth: Int = 0
        private set

    @Volatile
    var videoHeight: Int = 0
        private set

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
                    videoWidth = width
                    videoHeight = height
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

internal class VideoPlayerViewHolder {
    var attachedPath: String? = null
    private var container: FrameLayout? = null
    private var videoView: VideoView? = null
    private var mediaController: MediaController? = null
    private var released = false

    fun attach(
        container: FrameLayout,
        videoView: VideoView,
        mediaController: MediaController,
        attachedPath: String,
    ) {
        this.container = container
        this.videoView = videoView
        this.mediaController = mediaController
        this.attachedPath = attachedPath
        released = false
    }

    fun release() {
        if (released) return
        released = true
        val controller = mediaController
        mediaController = null
        runCatching { controller?.hide() }
        runCatching { controller?.setAnchorView(null) }

        val vv = videoView
        videoView = null
        if (vv != null) {
            runCatching { vv.setOnPreparedListener(null) }
            runCatching { vv.setOnErrorListener(null) }
            runCatching { vv.setOnCompletionListener(null) }
            runCatching { vv.setMediaController(null) }
            runCatching { vv.stopPlayback() }
        }

        val parent = container
        container = null
        runCatching { parent?.removeAllViews() }
    }
}
