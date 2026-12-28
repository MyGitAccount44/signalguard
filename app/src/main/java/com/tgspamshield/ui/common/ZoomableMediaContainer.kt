package com.tgspamshield.ui.common

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import com.tgspamshield.domain.messaging.ZoomPanState
import com.tgspamshield.domain.messaging.applyTransform
import com.tgspamshield.domain.messaging.toggleDoubleTapZoom

@Composable
fun ZoomableMediaContainer(
    modifier: Modifier = Modifier,
    minScale: Float = 1f,
    maxScale: Float = 5f,
    content: @Composable BoxScope.() -> Unit,
) {
    var zoomState by remember { mutableStateOf(ZoomPanState(scale = minScale)) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .pointerInput(minScale, maxScale) {
                detectTransformGestures { _, pan, zoom, _ ->
                    zoomState = applyTransform(
                        current = zoomState,
                        zoomChange = zoom,
                        panX = pan.x,
                        panY = pan.y,
                        containerWidth = containerSize.width.toFloat(),
                        containerHeight = containerSize.height.toFloat(),
                        minScale = minScale,
                        maxScale = maxScale,
                    )
                }
            }
            .pointerInput(minScale, maxScale) {
                detectTapGestures(
                    onDoubleTap = { offset ->
                        val effectiveTarget = 2.5f.coerceIn(
                            minScale,
                            maxScale.coerceAtLeast(minScale),
                        )
                        zoomState = toggleDoubleTapZoom(
                            current = zoomState,
                            tapX = offset.x,
                            tapY = offset.y,
                            containerWidth = containerSize.width.toFloat(),
                            containerHeight = containerSize.height.toFloat(),
                            targetScale = effectiveTarget,
                        )
                    },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("zoomable_media_content")
                .graphicsLayer {
                    scaleX = zoomState.scale
                    scaleY = zoomState.scale
                    translationX = zoomState.offsetX
                    translationY = zoomState.offsetY
                },
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}
