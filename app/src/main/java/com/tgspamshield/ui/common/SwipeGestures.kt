package com.tgspamshield.ui.common

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SwipeReplyIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AutoMirrored.Filled.Reply",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(10.0f, 9.0f)
            verticalLineTo(5.0f)
            lineToRelative(-7.0f, 7.0f)
            lineToRelative(7.0f, 7.0f)
            verticalLineToRelative(-4.1f)
            curveToRelative(5.0f, 0.0f, 8.5f, 1.6f, 11.0f, 5.1f)
            curveToRelative(-1.0f, -5.0f, -4.0f, -10.0f, -11.0f, -11.0f)
            close()
        }
    }.build()
}

@Composable
fun SwipeToReplyBox(
    enabled: Boolean = true,
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnReply by rememberUpdatedState(onReply)

    val maxSwipePx = remember(density) { with(density) { 72.dp.toPx() } }
    val thresholdPx = remember(density) { with(density) { 48.dp.toPx() } }
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(enabled) {
        if (!enabled && offsetX.value != 0f) {
            offsetX.snapTo(0f)
        }
    }

    val swipeModifier = if (enabled) {
        Modifier.pointerInput(maxSwipePx, thresholdPx) {
            var dragOffset = 0f
            var triggeredHaptic = false
            detectHorizontalDragGestures(
                onDragStart = {
                    dragOffset = offsetX.value.coerceIn(-maxSwipePx, 0f)
                    triggeredHaptic = dragOffset <= -thresholdPx
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (dragOffset < 0f || dragAmount < 0f) {
                        change.consume()
                        val next = (dragOffset + dragAmount).coerceIn(-maxSwipePx, 0f)
                        dragOffset = next
                        if (!triggeredHaptic && next <= -thresholdPx) {
                            triggeredHaptic = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        coroutineScope.launch {
                            offsetX.snapTo(next)
                        }
                    }
                },
                onDragEnd = {
                    val shouldTrigger = dragOffset <= -thresholdPx
                    dragOffset = 0f
                    if (shouldTrigger) {
                        latestOnReply()
                    }
                    coroutineScope.launch {
                        offsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                    }
                },
                onDragCancel = {
                    dragOffset = 0f
                    coroutineScope.launch {
                        offsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                    }
                },
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(swipeModifier),
    ) {
        val currentOffset = offsetX.value
        val progress = (-currentOffset / thresholdPx).coerceIn(0f, 1f)
        if (currentOffset < -0.5f) {
            val scale = 0.5f + 0.5f * progress
            Surface(
                shape = CircleShape,
                color = if (progress >= 1f) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                },
                contentColor = if (progress >= 1f) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(34.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = progress.coerceIn(0.15f, 1f)
                    }
                    .testTag("swipe_reply_indicator"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = SwipeReplyIcon,
                        contentDescription = "Reply",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) },
        ) {
            content()
        }
    }
}

@Composable
fun SwipeToCallRow(
    enabled: Boolean,
    onDial: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnDial by rememberUpdatedState(onDial)

    val maxSwipePx = remember(density) { with(density) { 84.dp.toPx() } }
    val thresholdPx = remember(density) { with(density) { 56.dp.toPx() } }
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(enabled) {
        if (!enabled && offsetX.value != 0f) {
            offsetX.snapTo(0f)
        }
    }

    val swipeModifier = if (enabled) {
        Modifier.pointerInput(maxSwipePx, thresholdPx) {
            var dragOffset = 0f
            var triggeredHaptic = false
            detectHorizontalDragGestures(
                onDragStart = {
                    dragOffset = offsetX.value.coerceIn(0f, maxSwipePx)
                    triggeredHaptic = dragOffset >= thresholdPx
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (dragOffset > 0f || dragAmount > 0f) {
                        change.consume()
                        val next = (dragOffset + dragAmount).coerceIn(0f, maxSwipePx)
                        dragOffset = next
                        if (!triggeredHaptic && next >= thresholdPx) {
                            triggeredHaptic = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        coroutineScope.launch {
                            offsetX.snapTo(next)
                        }
                    }
                },
                onDragEnd = {
                    val shouldTrigger = dragOffset >= thresholdPx
                    dragOffset = 0f
                    if (shouldTrigger) {
                        latestOnDial()
                    }
                    coroutineScope.launch {
                        offsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                    }
                },
                onDragCancel = {
                    dragOffset = 0f
                    coroutineScope.launch {
                        offsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                    }
                },
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(swipeModifier),
    ) {
        val revealPx = offsetX.value.coerceAtLeast(0f)
        if (revealPx > 0.5f) {
            val revealDp = with(density) { revealPx.toDp() }
            val progress = (revealPx / thresholdPx).coerceIn(0f, 1f)
            Box(
                modifier = Modifier.matchParentSize(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(revealDp)
                        .background(Color(0xFF2E7D32))
                        .clipToBounds()
                        .testTag("swipe_call_reveal"),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .graphicsLayer { alpha = progress.coerceIn(0.35f, 1f) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = "Call",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Call",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) },
        ) {
            content()
        }
    }
}

fun launchDialer(context: Context, phoneNumber: String) {
    val trimmed = phoneNumber.trim()
    if (trimmed.isEmpty()) return
    runCatching {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(trimmed)}")).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    }
}
