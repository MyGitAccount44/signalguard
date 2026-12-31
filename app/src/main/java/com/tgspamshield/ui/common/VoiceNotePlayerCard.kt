package com.tgspamshield.ui.common

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.messaging.VoiceWaveformCodec
import kotlinx.coroutines.delay

object VoicePlaybackManager {
    private val lock = Any()
    private var activeMessageId: Long? = null
    private var onStopActive: (() -> Unit)? = null

    fun requestPlay(messageId: Long, onStop: () -> Unit) {
        val previousStop: (() -> Unit)? = synchronized(lock) {
            val prev = if (activeMessageId != null && activeMessageId != messageId) {
                onStopActive
            } else {
                null
            }
            activeMessageId = messageId
            onStopActive = onStop
            prev
        }
        previousStop?.invoke()
    }

    fun clear(messageId: Long) {
        synchronized(lock) {
            if (activeMessageId == messageId) {
                activeMessageId = null
                onStopActive = null
            }
        }
    }

    fun stopAll() {
        val prev = synchronized(lock) {
            val callback = onStopActive
            activeMessageId = null
            onStopActive = null
            callback
        }
        prev?.invoke()
    }
}

private val DEFAULT_WAVEFORM_BARS: List<Float> = listOf(
    0.22f, 0.38f, 0.55f, 0.42f, 0.78f, 0.64f, 0.32f, 0.85f,
    0.58f, 0.44f, 0.72f, 0.90f, 0.52f, 0.36f, 0.68f, 0.48f,
    0.76f, 0.62f, 0.40f, 0.82f, 0.54f, 0.34f, 0.66f, 0.45f,
    0.74f, 0.50f, 0.35f, 0.60f, 0.44f, 0.30f, 0.46f, 0.28f,
)

@Composable
fun VoiceNotePlayerCard(
    messageId: Long,
    localPath: String?,
    modifier: Modifier = Modifier,
    isDownloading: Boolean = false,
    durationSec: Int = 0,
    waveformBars: List<Float> = emptyList(),
    title: String? = null,
    contentColor: Color = LocalContentColor.current,
    onDownloadClick: () -> Unit = {},
) {
    val resolvedBars = remember(waveformBars) {
        if (waveformBars.isNotEmpty()) waveformBars else DEFAULT_WAVEFORM_BARS
    }
    var mediaPlayer by remember(messageId, localPath) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(messageId, localPath) { mutableStateOf(false) }
    var isPlaying by remember(messageId, localPath) { mutableStateOf(false) }
    var isSeeking by remember(messageId, localPath) { mutableStateOf(false) }
    var sliderDragFraction by remember(messageId, localPath) { mutableFloatStateOf(0f) }
    var positionMs by remember(messageId, localPath) { mutableIntStateOf(0) }
    var detectedDurationMs by remember(messageId, localPath) {
        mutableIntStateOf(durationSec.coerceAtLeast(0) * 1000)
    }

    val totalDurationMs = if (detectedDurationMs > 0) {
        detectedDurationMs
    } else {
        durationSec.coerceAtLeast(0) * 1000
    }
    val totalDurationSec = if (durationSec > 0) {
        durationSec
    } else {
        (totalDurationMs / 1000).coerceAtLeast(0)
    }

    val playbackFraction = when {
        isSeeking -> sliderDragFraction.coerceIn(0f, 1f)
        totalDurationMs > 0 -> (positionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val elapsedSec = if (isSeeking && totalDurationSec > 0) {
        (sliderDragFraction * totalDurationSec).toInt().coerceIn(0, totalDurationSec)
    } else {
        (positionMs / 1000).coerceIn(0, totalDurationSec.coerceAtLeast(0))
    }

    LaunchedEffect(isPlaying, mediaPlayer, isPrepared) {
        val mp = mediaPlayer
        if (isPlaying && mp != null && isPrepared) {
            while (isPlaying) {
                if (!isSeeking) {
                    val pos = runCatching { mp.currentPosition }.getOrDefault(positionMs)
                    positionMs = pos.coerceAtLeast(0)
                    val mpDur = runCatching { mp.duration }.getOrDefault(0)
                    if (mpDur > 0 && mpDur != detectedDurationMs) {
                        detectedDurationMs = mpDur
                    }
                }
                delay(100L)
            }
        }
    }

    DisposableEffect(messageId, localPath) {
        onDispose {
            VoicePlaybackManager.clear(messageId)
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
        }
    }

    fun startOrTogglePlayback() {
        val path = localPath?.takeIf { it.isNotBlank() } ?: return
        val existingPlayer = mediaPlayer
        if (isPlaying && existingPlayer != null) {
            runCatching {
                if (existingPlayer.isPlaying) {
                    existingPlayer.pause()
                }
            }
            isPlaying = false
            return
        }

        VoicePlaybackManager.requestPlay(messageId) {
            val active = mediaPlayer
            if (active != null) {
                runCatching {
                    if (active.isPlaying) {
                        active.pause()
                    }
                }
            }
            isPlaying = false
        }

        if (existingPlayer != null && isPrepared) {
            runCatching {
                existingPlayer.start()
                isPlaying = true
            }.onFailure {
                isPlaying = false
                VoicePlaybackManager.clear(messageId)
            }
            return
        }

        if (existingPlayer != null) {
            runCatching { existingPlayer.release() }
            mediaPlayer = null
            isPrepared = false
        }

        val player = try {
            MediaPlayer()
        } catch (_: Throwable) {
            VoicePlaybackManager.clear(messageId)
            return
        }
        mediaPlayer = player
        try {
            player.setDataSource(path)
            player.setOnPreparedListener { mp ->
                isPrepared = true
                val mpDuration = runCatching { mp.duration }.getOrDefault(0)
                if (mpDuration > 0) {
                    detectedDurationMs = mpDuration
                }
                if (positionMs > 0) {
                    runCatching { mp.seekTo(positionMs) }
                }
                runCatching {
                    mp.start()
                    isPlaying = true
                }.onFailure {
                    isPlaying = false
                    VoicePlaybackManager.clear(messageId)
                }
            }
            player.setOnCompletionListener { mp ->
                isPlaying = false
                positionMs = 0
                VoicePlaybackManager.clear(messageId)
                runCatching { mp.seekTo(0) }
            }
            player.setOnErrorListener { _, _, _ ->
                isPlaying = false
                isPrepared = false
                VoicePlaybackManager.clear(messageId)
                true
            }
            player.prepareAsync()
        } catch (_: Throwable) {
            runCatching { player.release() }
            mediaPlayer = null
            isPrepared = false
            isPlaying = false
            VoicePlaybackManager.clear(messageId)
        }
    }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveBarColor = contentColor.copy(alpha = 0.28f)

    Surface(
        color = contentColor.copy(alpha = 0.10f),
        contentColor = contentColor,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .widthIn(min = 210.dp, max = 280.dp)
            .fillMaxWidth()
            .testTag("media_card_$messageId"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(activeColor)
                    .clickable(enabled = !isDownloading) {
                        if (localPath.isNullOrBlank()) {
                            onDownloadClick()
                        } else {
                            startOrTogglePlayback()
                        }
                    }
                    .testTag("btn_voice_play_$messageId"),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isDownloading -> {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    localPath.isNullOrBlank() -> {
                        Icon(
                            imageVector = VoiceDownloadIcon,
                            contentDescription = "Download voice note",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    isPlaying -> {
                        Icon(
                            imageVector = VoicePauseIcon,
                            contentDescription = "Pause voice note",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play voice note",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp),
                ) {
                    val barCount = resolvedBars.size.coerceAtLeast(1)
                    val slotWidth = size.width / barCount.toFloat()
                    val barWidth = (slotWidth * 0.58f).coerceIn(2.dp.toPx(), 4.dp.toPx())
                    val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
                    val minHeight = 3.dp.toPx()

                    for (index in 0 until barCount) {
                        val amp = resolvedBars[index].coerceIn(0.08f, 1f)
                        val barHeight = (size.height * amp).coerceAtLeast(minHeight)
                        val left = index * slotWidth + (slotWidth - barWidth) / 2f
                        val top = (size.height - barHeight) / 2f
                        val barFraction = (index + 1).toFloat() / barCount.toFloat()
                        val color = if (playbackFraction > 0f && barFraction <= playbackFraction) {
                            activeColor
                        } else {
                            inactiveBarColor
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barHeight),
                            cornerRadius = corner,
                        )
                    }
                }

                Slider(
                    value = playbackFraction,
                    onValueChange = { fraction ->
                        isSeeking = true
                        sliderDragFraction = fraction.coerceIn(0f, 1f)
                        val targetMs = (sliderDragFraction * totalDurationMs).toInt().coerceAtLeast(0)
                        positionMs = targetMs
                    },
                    onValueChangeFinished = {
                        val targetMs = (sliderDragFraction * totalDurationMs).toInt().coerceAtLeast(0)
                        positionMs = targetMs
                        val mp = mediaPlayer
                        if (mp != null && isPrepared) {
                            runCatching { mp.seekTo(targetMs) }
                        }
                        isSeeking = false
                    },
                    enabled = !localPath.isNullOrBlank(),
                    colors = SliderDefaults.colors(
                        thumbColor = activeColor,
                        activeTrackColor = activeColor,
                        inactiveTrackColor = contentColor.copy(alpha = 0.22f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .testTag("slider_voice_$messageId"),
                )

                Text(
                    text = "${VoiceWaveformCodec.formatVoiceDuration(elapsedSec)} / ${
                        VoiceWaveformCodec.formatVoiceDuration(totalDurationSec)
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    modifier = Modifier.testTag("text_voice_duration_$messageId"),
                )
            }
        }
    }
}

private val VoicePauseIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VoicePause",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6.0f, 19.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(14.0f)
            close()
            moveTo(14.0f, 5.0f)
            verticalLineToRelative(14.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
    }.build()
}

private val VoiceDownloadIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VoiceDownload",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.59f, 9.0f)
            horizontalLineTo(15.0f)
            verticalLineTo(4.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineToRelative(-4.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(5.0f)
            horizontalLineTo(7.41f)
            curveToRelative(-0.89f, 0.0f, -1.34f, 1.08f, -0.71f, 1.71f)
            lineToRelative(4.59f, 4.59f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
            lineToRelative(4.59f, -4.59f)
            curveToRelative(0.63f, -0.63f, 0.19f, -1.71f, -0.7f, -1.71f)
            close()
            moveTo(5.0f, 19.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            horizontalLineToRelative(12.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineTo(6.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            close()
        }
    }.build()
}
