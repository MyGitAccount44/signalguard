package com.tgspamshield.domain.messaging

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomPanMathTest {

    private val width = 1000f
    private val height = 2000f

    @Test
    fun applyTransformClampsScaleBetweenMinAndMax() {
        val zoomedOut = applyTransform(
            current = ZoomPanState(scale = 1.5f, offsetX = 20f, offsetY = -30f),
            zoomChange = 0.2f,
            panX = 0f,
            panY = 0f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(1f, zoomedOut.scale, 0.0001f)
        assertEquals(0f, zoomedOut.offsetX, 0.0001f)
        assertEquals(0f, zoomedOut.offsetY, 0.0001f)

        val zoomedIn = applyTransform(
            current = ZoomPanState(scale = 3f, offsetX = 0f, offsetY = 0f),
            zoomChange = 4f,
            panX = 0f,
            panY = 0f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(5f, zoomedIn.scale, 0.0001f)
    }

    @Test
    fun applyTransformClampsPanAtAllFourEdges() {
        // At scale 2f on 1000x2000: maxOffsetX = 500f, maxOffsetY = 1000f
        val topLeftClamped = applyTransform(
            current = ZoomPanState(scale = 2f, offsetX = 300f, offsetY = 800f),
            zoomChange = 1f,
            panX = 500f,
            panY = 500f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2f, topLeftClamped.scale, 0.0001f)
        assertEquals(500f, topLeftClamped.offsetX, 0.0001f)
        assertEquals(1000f, topLeftClamped.offsetY, 0.0001f)

        val bottomRightClamped = applyTransform(
            current = ZoomPanState(scale = 2f, offsetX = -300f, offsetY = -800f),
            zoomChange = 1f,
            panX = -500f,
            panY = -500f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2f, bottomRightClamped.scale, 0.0001f)
        assertEquals(-500f, bottomRightClamped.offsetX, 0.0001f)
        assertEquals(-1000f, bottomRightClamped.offsetY, 0.0001f)
    }

    @Test
    fun applyTransformResetsOffsetsWhenZoomedBackNearMinScale() {
        val state = applyTransform(
            current = ZoomPanState(scale = 1.0005f, offsetX = 120f, offsetY = -240f),
            zoomChange = 1f,
            panX = 50f,
            panY = -50f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(1f, state.scale, 0.0001f)
        assertEquals(0f, state.offsetX, 0.0001f)
        assertEquals(0f, state.offsetY, 0.0001f)
    }

    @Test
    fun applyTransformGuardsAgainstNonFiniteAndNonPositiveInputs() {
        val nanZoom = applyTransform(
            current = ZoomPanState(scale = 2f, offsetX = 10f, offsetY = -10f),
            zoomChange = Float.NaN,
            panX = Float.POSITIVE_INFINITY,
            panY = Float.NEGATIVE_INFINITY,
            containerWidth = -100f,
            containerHeight = 0f,
        )
        assertEquals(2f, nanZoom.scale, 0.0001f)
        assertEquals(0f, nanZoom.offsetX, 0.0001f)
        assertEquals(0f, nanZoom.offsetY, 0.0001f)

        val nonPositiveZoom = applyTransform(
            current = ZoomPanState(scale = 2f, offsetX = 0f, offsetY = 0f),
            zoomChange = -2f,
            panX = 100f,
            panY = 50f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2f, nonPositiveZoom.scale, 0.0001f)
        assertEquals(100f, nonPositiveZoom.offsetX, 0.0001f)
        assertEquals(50f, nonPositiveZoom.offsetY, 0.0001f)
    }

    @Test
    fun toggleDoubleTapZoomFocusesOnTapPointAndClampsBounds() {
        // Container 1000x2000, center (500, 1000), targetScale = 2.5f => maxOffsetX = 750, maxOffsetY = 1500
        val centerTap = toggleDoubleTapZoom(
            current = ZoomPanState(),
            tapX = 500f,
            tapY = 1000f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2.5f, centerTap.scale, 0.0001f)
        assertEquals(0f, centerTap.offsetX, 0.0001f)
        assertEquals(0f, centerTap.offsetY, 0.0001f)

        // Top-left tap (200, 400): rawOffsetX = (500 - 200) * 1.5 = +450, rawOffsetY = (1000 - 400) * 1.5 = +900
        val topLeftTap = toggleDoubleTapZoom(
            current = ZoomPanState(),
            tapX = 200f,
            tapY = 400f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2.5f, topLeftTap.scale, 0.0001f)
        assertEquals(450f, topLeftTap.offsetX, 0.0001f)
        assertEquals(900f, topLeftTap.offsetY, 0.0001f)

        // Bottom-right tap (950, 1950): rawOffsetX = -675, rawOffsetY = -1425 (within bounds)
        val bottomRightTap = toggleDoubleTapZoom(
            current = ZoomPanState(),
            tapX = 950f,
            tapY = 1950f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2.5f, bottomRightTap.scale, 0.0001f)
        assertEquals(-675f, bottomRightTap.offsetX, 0.0001f)
        assertEquals(-1425f, bottomRightTap.offsetY, 0.0001f)

        // Tap outside container at (-500, -500) is clamped to +maxOffsetX, +maxOffsetY
        val clampedTap = toggleDoubleTapZoom(
            current = ZoomPanState(),
            tapX = -500f,
            tapY = -500f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(2.5f, clampedTap.scale, 0.0001f)
        assertEquals(750f, clampedTap.offsetX, 0.0001f)
        assertEquals(1500f, clampedTap.offsetY, 0.0001f)
    }

    @Test
    fun toggleDoubleTapZoomResetsToUnitScaleWhenAlreadyZoomed() {
        val reset = toggleDoubleTapZoom(
            current = ZoomPanState(scale = 2.5f, offsetX = 450f, offsetY = -900f),
            tapX = 100f,
            tapY = 100f,
            containerWidth = width,
            containerHeight = height,
        )
        assertEquals(1f, reset.scale, 0.0001f)
        assertEquals(0f, reset.offsetX, 0.0001f)
        assertEquals(0f, reset.offsetY, 0.0001f)
    }
}
