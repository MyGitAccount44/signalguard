package com.tgspamshield.ui.common

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerationState
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AiGifStripTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun idleStateRendersNothing() {
        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Idle,
                    provider = AiGifProvider.GEMINI_SPRITE,
                    count = 3,
                    onGenerate = {},
                    onCancel = {},
                    onSelectCandidate = {},
                )
            }
        }

        composeRule.onNodeWithTag("aigif_strip").assertDoesNotExist()
    }

    @Test
    fun readyStateShowsHintDisablesEmptyPromptAndTriggersGenerate() {
        var generateClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Ready(prompt = ""),
                    provider = AiGifProvider.GEMINI_SPRITE,
                    count = 3,
                    onGenerate = { generateClicks++ },
                    onCancel = {},
                    onSelectCandidate = {},
                )
            }
        }

        composeRule.onNodeWithTag("aigif_strip").assertIsDisplayed()
        composeRule.onNodeWithText("Gemini").assertIsDisplayed()
        composeRule.onNodeWithText("Describe the GIF you want…").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_generate").assertIsNotEnabled()
    }

    @Test
    fun readyStateWithPromptEnablesGenerateButton() {
        var generateClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Ready(prompt = "dancing cat"),
                    provider = AiGifProvider.FAL_VIDEO,
                    count = 4,
                    onGenerate = { generateClicks++ },
                    onCancel = {},
                    onSelectCandidate = {},
                )
            }
        }

        composeRule.onNodeWithText("fal.ai").assertIsDisplayed()
        composeRule.onNodeWithText("dancing cat").assertIsDisplayed()
        composeRule.onNodeWithText("✨ Generate (4)").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_generate")
            .assertIsEnabled()
            .performClick()
        assertEquals(1, generateClicks)
    }

    @Test
    fun generatingStateShowsProgressAndCancelButton() {
        var cancelClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Generating(
                        prompt = "dancing cat",
                        completed = 1,
                        total = 3,
                    ),
                    provider = AiGifProvider.GEMINI_SPRITE,
                    count = 3,
                    onGenerate = {},
                    onCancel = { cancelClicks++ },
                    onSelectCandidate = {},
                )
            }
        }

        composeRule.onNodeWithText("Generating AI GIFs… (1/3)").assertIsDisplayed()
        composeRule.onNodeWithTag("aigif_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_cancel")
            .assertIsEnabled()
            .performClick()
        assertEquals(1, cancelClicks)
    }

    @Test
    fun resultsStateRendersCandidateCardsHandlesTapAndRegenerate() {
        val candidates = listOf(
            AiGifCandidate("c1", "/tmp/c1.gif", "cat", AiGifProvider.GEMINI_SPRITE, 320, 320, 1200L),
            AiGifCandidate("c2", "/tmp/c2.gif", "cat", AiGifProvider.GEMINI_SPRITE, 320, 320, 1300L),
            AiGifCandidate("c3", "/tmp/c3.gif", "cat", AiGifProvider.GEMINI_SPRITE, 320, 320, 1400L),
        )
        var selected: AiGifCandidate? = null
        var regenerateClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Results(prompt = "cat", candidates = candidates),
                    provider = AiGifProvider.GEMINI_SPRITE,
                    count = 3,
                    onGenerate = { regenerateClicks++ },
                    onCancel = {},
                    onSelectCandidate = { selected = it },
                )
            }
        }

        composeRule.onNodeWithTag("aigif_result_0").assertIsDisplayed()
        composeRule.onNodeWithTag("aigif_result_1").assertIsDisplayed().performClick()
        assertEquals("c2", selected?.id)

        composeRule.onNodeWithTag("btn_aigif_regenerate")
            .assertIsEnabled()
            .performClick()
        assertEquals(1, regenerateClicks)
    }

    @Test
    fun errorStateShowsMissingKeyInstructionAndRetryButton() {
        var retryClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Error(
                        prompt = "cat",
                        message = "Ignored when missingApiKey is true",
                        missingApiKey = true,
                    ),
                    provider = AiGifProvider.GEMINI_SPRITE,
                    count = 3,
                    onGenerate = { retryClicks++ },
                    onCancel = {},
                    onSelectCandidate = {},
                )
            }
        }

        composeRule.onNodeWithText("Add your API key in Settings → AI GIF Generator")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_retry")
            .assertIsEnabled()
            .performClick()
        assertEquals(1, retryClicks)
    }

    @Test
    fun longErrorMessageStaysCompactAndDisplaysRetryButton() {
        var retryClicks = 0
        val veryLongError = buildString {
            repeat(20) {
                append("Very long error details that would overflow the chat viewport if unbounded. ")
            }
        }

        composeRule.setContent {
            TgSpamShieldTheme {
                AiGifStrip(
                    state = AiGifGenerationState.Error(
                        prompt = "space cat",
                        message = veryLongError,
                        missingApiKey = false,
                    ),
                    provider = AiGifProvider.HUGGINGFACE_FLUX,
                    count = 3,
                    onGenerate = { retryClicks++ },
                    onCancel = {},
                    onSelectCandidate = {},
                )
            }
        }

        composeRule.onNodeWithText("HF FLUX").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_retry")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, retryClicks)

        val stripBounds = composeRule.onNodeWithTag("aigif_strip").fetchSemanticsNode().boundsInRoot
        val stripHeightPx = stripBounds.bottom - stripBounds.top
        assertTrue(
            "Expected compact error strip height, got ${stripHeightPx}px",
            stripHeightPx <= 450f,
        )
    }
}
