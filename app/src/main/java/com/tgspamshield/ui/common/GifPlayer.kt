package com.tgspamshield.ui.common

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgspamshield.ui.telegram.LocalBitmapCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AnimatedGifImage(
    source: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    var animatedDrawable by remember(source) { mutableStateOf<Drawable?>(null) }
    var fallbackBitmap by remember(source) {
        mutableStateOf<ImageBitmap?>(
            if (source.isNotBlank() && !source.startsWith("content://") && !source.startsWith("file://")) {
                LocalBitmapCache.getCached(source, 512)
            } else {
                null
            },
        )
    }

    LaunchedEffect(source) {
        if (source.isBlank()) {
            animatedDrawable = null
            fallbackBitmap = null
            return@LaunchedEffect
        }

        val decodedDrawable: Drawable? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val imageSource = when {
                        source.startsWith("content://") || source.startsWith("file://") -> {
                            ImageDecoder.createSource(context.contentResolver, Uri.parse(source))
                        }
                        else -> {
                            val file = File(source)
                            if (file.exists() && file.isFile) {
                                ImageDecoder.createSource(file)
                            } else {
                                null
                            }
                        }
                    }
                    imageSource?.let { ImageDecoder.decodeDrawable(it) }
                }.getOrNull()
            }
        } else {
            null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && decodedDrawable is AnimatedImageDrawable) {
            animatedDrawable = decodedDrawable
        } else {
            animatedDrawable = null
            if (fallbackBitmap == null) {
                fallbackBitmap = loadStaticSourceBitmap(
                    context = context,
                    source = source,
                    maxDimensionPx = 512,
                )
            }
        }
    }

    val activeDrawable = animatedDrawable
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && activeDrawable is AnimatedImageDrawable) {
        DisposableEffect(activeDrawable) {
            runCatching { activeDrawable.start() }
            onDispose {
                runCatching { activeDrawable.stop() }
            }
        }
        val imageViewScaleType = when (contentScale) {
            ContentScale.Fit, ContentScale.Inside -> ImageView.ScaleType.FIT_CENTER
            ContentScale.FillBounds -> ImageView.ScaleType.FIT_XY
            else -> ImageView.ScaleType.CENTER_CROP
        }
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = imageViewScaleType
                    clipToOutline = true
                    adjustViewBounds = false
                    this.contentDescription = contentDescription
                    setImageDrawable(activeDrawable)
                    runCatching { activeDrawable.start() }
                }
            },
            update = { imageView ->
                if (imageView.scaleType != imageViewScaleType) {
                    imageView.scaleType = imageViewScaleType
                }
                if (imageView.drawable !== activeDrawable) {
                    imageView.setImageDrawable(activeDrawable)
                }
                imageView.contentDescription = contentDescription
                if (!activeDrawable.isRunning) {
                    runCatching { activeDrawable.start() }
                }
            },
            onRelease = { imageView ->
                runCatching { (imageView.drawable as? AnimatedImageDrawable)?.stop() }
                imageView.setImageDrawable(null)
            },
            modifier = modifier,
        )
    } else {
        val loadedBitmap = fallbackBitmap
        if (loadedBitmap != null) {
            Image(
                bitmap = loadedBitmap,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = modifier,
            )
        } else {
            Box(
                modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            )
        }
    }
}

private suspend fun loadStaticSourceBitmap(
    context: Context,
    source: String,
    maxDimensionPx: Int = 512,
): ImageBitmap? {
    if (source.isBlank() || maxDimensionPx <= 0) return null
    if (!source.startsWith("content://") && !source.startsWith("file://")) {
        return LocalBitmapCache.loadDownsampledBitmap(source, maxDimensionPx = maxDimensionPx)
    }
    return withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(source)
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext null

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
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)?.asImageBitmap()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }
}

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
fun InlineVideoPlayerView(
    filePath: String,
    thumbnailPath: String?,
    isMuted: Boolean,
    isPlaying: Boolean,
    cornerRadiusDp: Float = 12f,
    onTogglePlay: () -> Unit,
    onToggleMute: () -> Unit,
    onExpandFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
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
            val thumbFile = File(thumbnailPath)
            if (thumbFile.exists() && thumbFile.isFile) {
                fallbackBitmap = LocalBitmapCache.loadDownsampledBitmap(thumbnailPath, maxDimensionPx = 512)
                    ?: LocalBitmapCache.loadVideoFrameBitmap(thumbnailPath, maxDimensionPx = 512)
            }
        }
        if (fallbackBitmap == null && filePath.isNotBlank()) {
            val videoFile = File(filePath)
            if (videoFile.exists() && videoFile.isFile) {
                fallbackBitmap = LocalBitmapCache.loadVideoFrameBitmap(filePath, maxDimensionPx = 512)
                    ?: LocalBitmapCache.loadDownsampledBitmap(filePath, maxDimensionPx = 512)
            }
        }
    }

    var isVideoRendering by remember(filePath) { mutableStateOf(false) }
    var playerFailed by remember(filePath) { mutableStateOf(false) }
    var videoWidth by remember(filePath) { mutableIntStateOf(0) }
    var videoHeight by remember(filePath) { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(safeCornerRadiusDp.dp))
            .clipToBounds()
            .background(Color.Black)
            .clickable(onClick = onTogglePlay),
    ) {
        val loadedFallback = fallbackBitmap
        if (loadedFallback != null && (!isVideoRendering || playerFailed)) {
            Image(
                bitmap = loadedFallback,
                contentDescription = "Video thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (filePath.isNotBlank() && !playerFailed) {
            key(filePath) {
                val holder = remember(filePath) {
                    InlineVideoMediaPlayerHolder(
                        filePath = filePath,
                        initialMuted = isMuted,
                        initialPlaying = isPlaying,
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

                LaunchedEffect(holder, isMuted, isPlaying) {
                    holder.updateState(isMuted = isMuted, isPlaying = isPlaying)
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
                                        crop = true,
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
                                        crop = true,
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
                                    crop = true,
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
                        holder.updateState(isMuted = isMuted, isPlaying = isPlaying)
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
                                crop = true,
                            )
                        }
                    },
                    onRelease = { container ->
                        val textureView = container.getChildAt(0) as? TextureView
                        (textureView?.tag as? InlineVideoMediaPlayerHolder)?.release()
                        textureView?.surfaceTextureListener = null
                        textureView?.tag = null
                        container.removeAllViews()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (!isPlaying) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("inline_video_paused_icon"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        IconButton(
            onClick = onToggleMute,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .testTag("btn_inline_video_mute"),
        ) {
            Icon(
                imageVector = if (isMuted) VolumeOffIcon else VolumeUpIcon,
                contentDescription = if (isMuted) "Unmute video" else "Mute video",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }

        IconButton(
            onClick = onExpandFullscreen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .testTag("btn_inline_video_fullscreen"),
        ) {
            Icon(
                imageVector = FullscreenIcon,
                contentDescription = "Fullscreen video",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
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

internal class InlineVideoMediaPlayerHolder(
    private val filePath: String,
    initialMuted: Boolean,
    initialPlaying: Boolean,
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

    @Volatile
    private var currentMuted: Boolean = initialMuted

    @Volatile
    private var currentPlaying: Boolean = initialPlaying

    private var mediaPlayer: MediaPlayer? = null
    private var surface: Surface? = null
    private var isPrepared = false
    private var released = false

    fun updateState(isMuted: Boolean, isPlaying: Boolean) {
        currentMuted = isMuted
        currentPlaying = isPlaying
        val mp = mediaPlayer ?: return
        if (released || !isPrepared) return
        val volume = if (isMuted) 0f else 1f
        runCatching { mp.setVolume(volume, volume) }
        runCatching {
            if (isPlaying) {
                if (!mp.isPlaying) {
                    mp.start()
                }
            } else {
                if (mp.isPlaying) {
                    mp.pause()
                }
            }
        }
    }

    fun attachSurface(surfaceTexture: SurfaceTexture) {
        if (released) return
        releasePlayerOnly()
        isPrepared = false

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
            val initVolume = if (currentMuted) 0f else 1f
            player.setVolume(initVolume, initVolume)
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
                isPrepared = true
                try {
                    mp.isLooping = true
                    val volume = if (currentMuted) 0f else 1f
                    mp.setVolume(volume, volume)
                    if (currentPlaying) {
                        mp.start()
                    }
                } catch (_: Throwable) {
                    onError()
                }
            }
            player.setOnErrorListener { _, _, _ ->
                if (!released) {
                    isPrepared = false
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
        isPrepared = false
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

private val VolumeOffIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VolumeOffRounded",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.5f, 12.0f)
            curveToRelative(0.0f, -1.77f, -1.02f, -3.29f, -2.5f, -4.03f)
            verticalLineToRelative(2.21f)
            lineToRelative(2.45f, 2.45f)
            curveToRelative(0.03f, -0.2f, 0.05f, -0.41f, 0.05f, -0.63f)
            close()
            moveTo(19.0f, 12.0f)
            curveToRelative(0.0f, 0.94f, -0.2f, 1.82f, -0.54f, 2.64f)
            lineToRelative(1.51f, 1.51f)
            curveTo(20.63f, 14.91f, 21.0f, 13.5f, 21.0f, 12.0f)
            curveToRelative(0.0f, -4.28f, -2.99f, -7.86f, -7.0f, -8.77f)
            verticalLineToRelative(2.06f)
            curveToRelative(2.89f, 0.86f, 5.0f, 3.54f, 5.0f, 6.71f)
            close()
            moveTo(4.27f, 3.0f)
            lineTo(3.0f, 4.27f)
            lineTo(7.73f, 9.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(4.0f)
            lineToRelative(5.0f, 5.0f)
            verticalLineToRelative(-6.73f)
            lineToRelative(4.25f, 4.25f)
            curveToRelative(-0.67f, 0.52f, -1.42f, 0.93f, -2.25f, 1.18f)
            verticalLineToRelative(2.06f)
            curveToRelative(1.38f, -0.31f, 2.63f, -0.95f, 3.69f, -1.81f)
            lineTo(19.73f, 21.0f)
            lineTo(21.0f, 19.73f)
            lineToRelative(-9.0f, -9.0f)
            lineTo(4.27f, 3.0f)
            close()
            moveTo(12.0f, 4.0f)
            lineTo(9.91f, 6.09f)
            lineTo(12.0f, 8.18f)
            verticalLineTo(4.0f)
            close()
        }
    }.build()
}

private val VolumeUpIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VolumeUpRounded",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3.0f, 9.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(4.0f)
            lineToRelative(5.0f, 5.0f)
            verticalLineTo(4.0f)
            lineTo(7.0f, 9.0f)
            horizontalLineTo(3.0f)
            close()
            moveTo(16.5f, 12.0f)
            curveToRelative(0.0f, -1.77f, -1.02f, -3.29f, -2.5f, -4.03f)
            verticalLineToRelative(8.05f)
            curveToRelative(1.48f, -0.73f, 2.5f, -2.25f, 2.5f, -4.02f)
            close()
            moveTo(14.0f, 3.23f)
            verticalLineToRelative(2.06f)
            curveToRelative(2.89f, 0.86f, 5.0f, 3.54f, 5.0f, 6.71f)
            reflectiveCurveToRelative(-2.11f, 5.85f, -5.0f, 6.71f)
            verticalLineToRelative(2.06f)
            curveToRelative(4.01f, -0.91f, 7.0f, -4.49f, 7.0f, -8.77f)
            reflectiveCurveToRelative(-2.99f, -7.86f, -7.0f, -8.77f)
            close()
        }
    }.build()
}

private val FullscreenIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "FullscreenRounded",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6.0f, 14.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(3.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            horizontalLineToRelative(3.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineTo(7.0f)
            verticalLineToRelative(-2.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            close()
            moveTo(6.0f, 10.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineTo(7.0f)
            horizontalLineToRelative(2.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineTo(6.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(3.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            close()
            moveTo(17.0f, 17.0f)
            horizontalLineToRelative(-2.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            reflectiveCurveToRelative(0.45f, 1.0f, 1.0f, 1.0f)
            horizontalLineToRelative(3.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineToRelative(-3.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(14.0f, 6.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineTo(6.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineToRelative(-3.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            close()
        }
    }.build()
}
