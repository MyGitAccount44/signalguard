package com.tgspamshield.domain.messaging

data class ZoomPanState(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

fun applyTransform(
    current: ZoomPanState,
    zoomChange: Float,
    panX: Float,
    panY: Float,
    containerWidth: Float,
    containerHeight: Float,
    minScale: Float = 1f,
    maxScale: Float = 5f,
): ZoomPanState {
    val safeMinScale = if (minScale.isFinite() && minScale > 0f) minScale else 1f
    val safeMaxScale = if (maxScale.isFinite() && maxScale >= safeMinScale) maxScale else safeMinScale
    val safeCurrentScale = if (current.scale.isFinite() && current.scale > 0f) {
        current.scale.coerceIn(safeMinScale, safeMaxScale)
    } else {
        safeMinScale
    }
    val safeZoomChange = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
    val safePanX = if (panX.isFinite()) panX else 0f
    val safePanY = if (panY.isFinite()) panY else 0f
    val safeWidth = if (containerWidth.isFinite() && containerWidth > 0f) containerWidth else 0f
    val safeHeight = if (containerHeight.isFinite() && containerHeight > 0f) containerHeight else 0f
    val safeOffsetX = if (current.offsetX.isFinite()) current.offsetX else 0f
    val safeOffsetY = if (current.offsetY.isFinite()) current.offsetY else 0f

    val newScale = (safeCurrentScale * safeZoomChange).coerceIn(safeMinScale, safeMaxScale)
    if (newScale <= safeMinScale + 0.001f) {
        return ZoomPanState(scale = safeMinScale, offsetX = 0f, offsetY = 0f)
    }

    val maxOffsetX = ((safeWidth * (newScale - 1f)) / 2f).coerceAtLeast(0f)
    val maxOffsetY = ((safeHeight * (newScale - 1f)) / 2f).coerceAtLeast(0f)
    val newOffsetX = if (maxOffsetX == 0f) 0f else (safeOffsetX + safePanX).coerceIn(-maxOffsetX, maxOffsetX)
    val newOffsetY = if (maxOffsetY == 0f) 0f else (safeOffsetY + safePanY).coerceIn(-maxOffsetY, maxOffsetY)

    return ZoomPanState(
        scale = newScale,
        offsetX = newOffsetX,
        offsetY = newOffsetY,
    )
}

fun toggleDoubleTapZoom(
    current: ZoomPanState,
    tapX: Float,
    tapY: Float,
    containerWidth: Float,
    containerHeight: Float,
    targetScale: Float = 2.5f,
): ZoomPanState {
    if (current.scale.isFinite() && current.scale > 1.05f) {
        return ZoomPanState(scale = 1f, offsetX = 0f, offsetY = 0f)
    }

    val newScale = (if (targetScale.isFinite()) targetScale else 2.5f).coerceAtLeast(1f)
    if (newScale <= 1.001f) {
        return ZoomPanState(scale = 1f, offsetX = 0f, offsetY = 0f)
    }

    val safeWidth = if (containerWidth.isFinite() && containerWidth > 0f) containerWidth else 0f
    val safeHeight = if (containerHeight.isFinite() && containerHeight > 0f) containerHeight else 0f
    val centerX = safeWidth / 2f
    val centerY = safeHeight / 2f
    val safeTapX = if (tapX.isFinite()) tapX else centerX
    val safeTapY = if (tapY.isFinite()) tapY else centerY

    val rawOffsetX = (centerX - safeTapX) * (newScale - 1f)
    val rawOffsetY = (centerY - safeTapY) * (newScale - 1f)
    val maxOffsetX = ((safeWidth * (newScale - 1f)) / 2f).coerceAtLeast(0f)
    val maxOffsetY = ((safeHeight * (newScale - 1f)) / 2f).coerceAtLeast(0f)

    return ZoomPanState(
        scale = newScale,
        offsetX = if (maxOffsetX == 0f) 0f else rawOffsetX.coerceIn(-maxOffsetX, maxOffsetX),
        offsetY = if (maxOffsetY == 0f) 0f else rawOffsetY.coerceIn(-maxOffsetY, maxOffsetY),
    )
}
