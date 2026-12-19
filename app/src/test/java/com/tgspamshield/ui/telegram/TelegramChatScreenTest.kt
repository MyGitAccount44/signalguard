package com.tgspamshield.ui.telegram

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class TelegramChatScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersIncomingOutgoingAndMediaPlaceholderMessagesChronologically() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[701L] = mutableListOf(
                TelegramChatMessage(
                    id = 3L,
                    chatId = 701L,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Got it, thanks!",
                    timestampEpochMs = 1_735_000_300_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 1L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Hello from Telegram",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Photo]",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
        composeRule.onNodeWithText("Direct Message").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_message_1").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_message_2").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_message_3").assertIsDisplayed()
        composeRule.onNodeWithText("Hello from Telegram").assertIsDisplayed()
        composeRule.onNodeWithText("[Photo]").assertIsDisplayed()
        composeRule.onNodeWithText("Got it, thanks!").assertIsDisplayed()

        val firstTop = composeRule.onNodeWithTag("tg_message_1").fetchSemanticsNode().boundsInRoot.top
        val secondTop = composeRule.onNodeWithTag("tg_message_2").fetchSemanticsNode().boundsInRoot.top
        val thirdTop = composeRule.onNodeWithTag("tg_message_3").fetchSemanticsNode().boundsInRoot.top
        assertTrue(firstTop < secondTop)
        assertTrue(secondTop < thirdTop)

        assertEquals(listOf(701L to listOf(1L, 2L)), fakeClient.markedReadCalls)
    }

    @Test
    fun typingMessageAndClickingSendSendsViaFakeClientAndDisplaysMessage() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[701L] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Are you free?",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("btn_tg_send").assertIsNotEnabled()
        composeRule.onNodeWithTag("input_tg_message").performTextInput("Yes, on my way!")
        composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

        assertEquals(listOf(701L to "Yes, on my way!"), fakeClient.sentMessages)
        composeRule.onNodeWithText("Yes, on my way!").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_send").assertIsNotEnabled()
    }

    @Test
    fun channelDisplaysReadOnlyFooterAndHidesComposer() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[-100401L] = mutableListOf(
                TelegramChatMessage(
                    id = 10L,
                    chatId = -100401L,
                    senderName = "Announcements",
                    senderUserId = null,
                    text = "Release v0.3.0 is live",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = -100401L,
            title = "Announcements",
            kind = TelegramChatKind.CHANNEL,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Announcements").assertIsDisplayed()
        composeRule.onNodeWithText("Channel").assertIsDisplayed()
        composeRule.onNodeWithText("Release v0.3.0 is live").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_channel_readonly_footer").assertIsDisplayed()
        composeRule.onNodeWithText("Read-only channel — open in Telegram to interact").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("input_tg_message").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("btn_tg_send").fetchSemanticsNodes().size)
    }

    @Test
    fun groupChatShowsSenderNameForIncomingBubbles() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[-100200L] = mutableListOf(
                TelegramChatMessage(
                    id = 5L,
                    chatId = -100200L,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "Pushed the fix",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = -100200L,
            title = "Core Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Core Team").assertIsDisplayed()
        composeRule.onNodeWithText("Group").assertIsDisplayed()
        composeRule.onNodeWithText("Bob Builder").assertIsDisplayed()
        composeRule.onNodeWithText("Pushed the fix").assertIsDisplayed()
        composeRule.onNodeWithTag("input_tg_message").assertIsDisplayed()
    }
}
