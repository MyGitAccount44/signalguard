package com.tgspamshield.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.tgspamshield.ui.sms.SmsMediaLightboxDialog
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.telegram.PhotoLightboxDialog
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ZoomableMediaContainerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun zoomableMediaContainerRendersContentAndRespondsToDoubleTapAndPinch() {
        composeRule.setContent {
            TgSpamShieldTheme {
                ZoomableMediaContainer(
                    modifier = Modifier.size(300.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inner_media_child"),
                    ) {
                        Text("Media")
                    }
                }
            }
        }

        val contentNode = composeRule.onNodeWithTag("zoomable_media_content")
        contentNode.assertIsDisplayed()
        composeRule.onNodeWithTag("inner_media_child", useUnmergedTree = true).assertIsDisplayed()

        // Double tap to zoom in, pan, pinch, then double tap to zoom out
        contentNode.performTouchInput {
            doubleClick(position = center)
        }
        composeRule.waitForIdle()
        contentNode.assertIsDisplayed()

        contentNode.performTouchInput {
            swipeLeft()
        }
        composeRule.waitForIdle()

        contentNode.performTouchInput {
            pinch(
                start0 = Offset(centerX - 30f, centerY),
                end0 = Offset(centerX - 100f, centerY),
                start1 = Offset(centerX + 30f, centerY),
                end1 = Offset(centerX + 100f, centerY),
            )
        }
        composeRule.waitForIdle()

        contentNode.performTouchInput {
            doubleClick(position = center)
        }
        composeRule.waitForIdle()
        contentNode.assertIsDisplayed()
    }

    @Test
    fun photoLightboxDialogRendersZoomableMediaAndCloseRemainsClickable() {
        LocalBitmapCache.clear()
        val tempPng = File.createTempFile("tg_photo_lightbox_", ".png")
        try {
            val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
            tempPng.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            bitmap.recycle()

            var dismissCount = 0
            composeRule.setContent {
                TgSpamShieldTheme {
                    PhotoLightboxDialog(
                        photoPath = tempPng.absolutePath,
                        isAnimation = false,
                        onDismiss = { dismissCount++ },
                    )
                }
            }

            composeRule.onNodeWithTag("zoomable_media_content").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("lightbox_image")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("lightbox_image").assertIsDisplayed()

            composeRule.onNodeWithTag("zoomable_media_content").performTouchInput {
                doubleClick(position = center)
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("btn_close_lightbox")
                .assertIsDisplayed()
                .performClick()
            assertEquals(1, dismissCount)
        } finally {
            LocalBitmapCache.clear()
            tempPng.delete()
        }
    }

    @Test
    fun smsMediaLightboxDialogRendersZoomableMediaAndCloseRemainsClickable() {
        LocalBitmapCache.clear()
        val tempPng = File.createTempFile("sms_photo_lightbox_", ".png")
        try {
            val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
            tempPng.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            bitmap.recycle()

            var dismissCount = 0
            composeRule.setContent {
                TgSpamShieldTheme {
                    SmsMediaLightboxDialog(
                        source = tempPng.absolutePath,
                        isGif = false,
                        onDismiss = { dismissCount++ },
                    )
                }
            }

            composeRule.onNodeWithTag("sms_media_lightbox").assertIsDisplayed()
            composeRule.onNodeWithTag("zoomable_media_content").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("sms_lightbox_image")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("sms_lightbox_image").assertIsDisplayed()

            composeRule.onNodeWithTag("zoomable_media_content").performTouchInput {
                doubleClick(position = center)
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("btn_close_sms_lightbox")
                .assertIsDisplayed()
                .performClick()
            assertEquals(1, dismissCount)
        } finally {
            LocalBitmapCache.clear()
            tempPng.delete()
        }
    }
}
