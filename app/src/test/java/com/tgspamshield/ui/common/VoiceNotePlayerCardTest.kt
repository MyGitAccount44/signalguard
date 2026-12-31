package com.tgspamshield.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class VoiceNotePlayerCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        VoicePlaybackManager.stopAll()
    }

    @Test
    fun rendersDownloadButtonWhenLocalPathIsMissingAndTriggersDownload() {
        var downloadClicks = 0
        composeRule.setContent {
            MaterialTheme {
                VoiceNotePlayerCard(
                    messageId = 42L,
                    localPath = null,
                    durationSec = 15,
                    waveformBars = listOf(0.2f, 0.8f, 0.5f, 0.9f),
                    onDownloadClick = { downloadClicks++ },
                )
            }
        }

        composeRule.onNodeWithTag("media_card_42").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_voice_play_42").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Download voice note", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("slider_voice_42").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("text_voice_duration_42").assertTextEquals("0:00 / 0:15")

        composeRule.onNodeWithTag("btn_voice_play_42").performClick()
        assertEquals(1, downloadClicks)
    }

    @Test
    fun rendersPlayButtonAndEnabledSliderWhenLocalPathIsPresent() {
        composeRule.setContent {
            MaterialTheme {
                VoiceNotePlayerCard(
                    messageId = 88L,
                    localPath = "/tmp/sample_voice.ogg",
                    durationSec = 65,
                    waveformBars = listOf(0.1f, 0.5f, 1.0f, 0.4f),
                    title = "track.mp3",
                )
            }
        }

        composeRule.onNodeWithTag("media_card_88").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_voice_play_88").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Play voice note", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("slider_voice_88").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("text_voice_duration_88").assertTextEquals("0:00 / 1:05")
    }
}
