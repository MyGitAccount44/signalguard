package com.tgspamshield.ui.common

import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class GifPlayerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun computeTextureTransformScalePreservesAspectRatioForCropAndFit() {
        // Invalid dimensions return null
        assertNull(computeTextureTransformScale(0, 100, 1920, 1080, crop = true))
        assertNull(computeTextureTransformScale(100, 100, 0, 1080, crop = false))

        // Wide video (16:9) inside 4:3 view
        val cropWide = computeTextureTransformScale(400, 300, 1920, 1080, crop = true)!!
        assertEquals((16f / 9f) / (4f / 3f), cropWide.first, 0.001f)
        assertEquals(1f, cropWide.second, 0.001f)

        val fitWide = computeTextureTransformScale(400, 300, 1920, 1080, crop = false)!!
        assertEquals(1f, fitWide.first, 0.001f)
        assertEquals((4f / 3f) / (16f / 9f), fitWide.second, 0.001f)

        // Portrait video (9:16) inside 1:1 square view
        val cropPortrait = computeTextureTransformScale(300, 300, 1080, 1920, crop = true)!!
        assertEquals(1f, cropPortrait.first, 0.001f)
        assertEquals(16f / 9f, cropPortrait.second, 0.001f)

        // Fit must scale DOWN width (<= 1f), never stretch > 1f
        val fitPortrait = computeTextureTransformScale(300, 300, 1080, 1920, crop = false)!!
        assertEquals(9f / 16f, fitPortrait.first, 0.001f)
        assertEquals(1f, fitPortrait.second, 0.001f)
    }

    @Test
    fun loopingGifVideoViewWrapsTextureViewInClippedRoundedFrameLayout() {
        val mp4File = File.createTempFile("tg_gif_clip_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            var rootView: View? = null
            composeRule.setContent {
                rootView = LocalView.current.rootView
                TgSpamShieldTheme {
                    LoopingGifVideoView(
                        filePath = mp4File.absolutePath,
                        thumbnailPath = null,
                        contentScale = ContentScale.Crop,
                        cornerRadiusDp = 12.dp,
                        modifier = Modifier.size(width = 200.dp, height = 150.dp),
                    )
                }
            }
            composeRule.waitForIdle()

            val frameLayouts = findViewsOfType<FrameLayout>(rootView!!)
            val gifContainer = frameLayouts.firstOrNull { fl ->
                fl.childCount == 1 && fl.getChildAt(0) is TextureView
            }
            assertNotNull("Expected FrameLayout wrapping TextureView", gifContainer)
            val container = gifContainer!!
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, container.layoutParams.width)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, container.layoutParams.height)
            assertTrue(container.clipChildren)
            assertTrue(container.clipToPadding)
            assertTrue(container.clipToOutline)
            assertNotNull(container.outlineProvider)

            val textureView = container.getChildAt(0) as TextureView
            assertTrue(textureView.clipToOutline)
            assertNotNull(textureView.outlineProvider)
        } finally {
            mp4File.delete()
        }
    }

    @Test
    fun loopingGifVideoViewAcceptsFloatCornerRadiusDpAndClipsWithOutline() {
        val mp4File = File.createTempFile("tg_gif_float_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            var rootView: View? = null
            composeRule.setContent {
                rootView = LocalView.current.rootView
                TgSpamShieldTheme {
                    LoopingGifVideoView(
                        filePath = mp4File.absolutePath,
                        thumbnailPath = null,
                        contentScale = ContentScale.Crop,
                        cornerRadiusDp = 12f,
                        modifier = Modifier.size(width = 146.dp, height = 260.dp),
                    )
                }
            }
            composeRule.waitForIdle()

            val frameLayouts = findViewsOfType<FrameLayout>(rootView!!)
            val gifContainer = frameLayouts.firstOrNull { fl ->
                fl.childCount == 1 && fl.getChildAt(0) is TextureView
            }
            assertNotNull("Expected FrameLayout wrapping TextureView", gifContainer)
            val container = gifContainer!!
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, container.layoutParams.width)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, container.layoutParams.height)
            assertTrue(container.clipToOutline)
            assertNotNull(container.outlineProvider)
        } finally {
            mp4File.delete()
        }
    }

    @Test
    fun videoLightboxDialogRendersPlayerAndDismissesOnCloseAndBack() {
        val mp4File = File.createTempFile("tg_video_lightbox_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            var dismissCount = 0
            var backDispatcher: OnBackPressedDispatcher? = null
            composeRule.setContent {
                backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                TgSpamShieldTheme {
                    VideoLightboxDialog(
                        videoPath = mp4File.absolutePath,
                        onDismiss = { dismissCount++ },
                    )
                }
            }
            composeRule.onNodeWithTag("video_lightbox_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("video_lightbox_player").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_close_video_lightbox").assertIsDisplayed()

            composeRule.onNodeWithTag("btn_close_video_lightbox").performClick()
            assertEquals(1, dismissCount)

            composeRule.runOnIdle { backDispatcher?.onBackPressed() }
            composeRule.waitForIdle()
            assertTrue(dismissCount >= 1)
            assertEquals(
                1,
                composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size,
            )
        } finally {
            mp4File.delete()
        }
    }

    private inline fun <reified T : View> findViewsOfType(root: View): List<T> {
        val result = mutableListOf<T>()
        val queue = ArrayDeque<View>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view is T) result.add(view)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    queue.add(view.getChildAt(i))
                }
            }
        }
        return result
    }
}
