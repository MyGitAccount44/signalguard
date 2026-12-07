package com.tgspamshield.ui.log

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BlockedLogScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var fakeTelegramClient: FakeTelegramClient
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var allowlistRepository: InMemoryAllowlistRepository
    private lateinit var blockedEventRepository: InMemoryBlockedEventRepository
    private lateinit var eventProcessor: EventProcessor

    @Before
    fun setUp() {
        fakeTelegramClient = FakeTelegramClient()
        settingsRepository = InMemorySettingsRepository()
        allowlistRepository = InMemoryAllowlistRepository()
        blockedEventRepository = InMemoryBlockedEventRepository()
        eventProcessor = EventProcessor(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            allowlistRepository = allowlistRepository,
            blockedEventRepository = blockedEventRepository,
            actionThrottler = ActionThrottler(jitterDelayMsProvider = { 0L }),
        )
    }

    @Test
    fun emptyStateRendersFriendlyMessageAndDisablesClearLogButton() {
        val viewModel = BlockedLogViewModel(
            blockedEventRepository = blockedEventRepository,
            eventProcessor = eventProcessor,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                BlockedLogRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("No blocked messages yet").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Caught spam DMs and stranger group invites will appear here.",
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("clear_log_button")
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun rendersStrangerDmAndStrangerGroupCardsWithBadges() {
        runBlocking {
            blockedEventRepository.insert(
                BlockedEvent(
                    id = 1L,
                    eventType = EventType.STRANGER_DM,
                    chatId = 9001L,
                    senderUserId = 8001L,
                    senderDisplayName = "Crypto Shiller",
                    senderUsername = "crypto_shill",
                    chatTitle = null,
                    messageSnippet = "Claim your free airdrop!",
                    actionTaken = ActionTaken.BLOCKED_AND_DELETED,
                    reason = "stranger_dm",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_200_000L,
                ),
            )
            blockedEventRepository.insert(
                BlockedEvent(
                    id = 2L,
                    eventType = EventType.STRANGER_GROUP,
                    chatId = -1009002L,
                    senderUserId = 8002L,
                    senderDisplayName = "Unknown Inviter",
                    senderUsername = null,
                    chatTitle = "VIP Signals 100x",
                    messageSnippet = "",
                    actionTaken = ActionTaken.LEFT_GROUP,
                    reason = "stranger_group_invite",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_100_000L,
                ),
            )
        }

        val viewModel = BlockedLogViewModel(
            blockedEventRepository = blockedEventRepository,
            eventProcessor = eventProcessor,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                BlockedLogRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithTag("clear_log_button").assertIsEnabled()

        composeRule.onNodeWithText("Crypto Shiller").assertIsDisplayed()
        composeRule.onNodeWithText("@crypto_shill").assertIsDisplayed()
        composeRule.onNodeWithText("Claim your free airdrop!").assertIsDisplayed()
        composeRule.onNodeWithText("Blocked & Deleted").assertIsDisplayed()

        composeRule.onNodeWithText("Unknown Inviter").assertIsDisplayed()
        composeRule.onNodeWithText("Group: VIP Signals 100x").assertIsDisplayed()
        composeRule.onNodeWithText("Left Group").assertIsDisplayed()
    }

    @Test
    fun clickingUnblockAndAllowUnblocksSenderAddsAllowlistAndRendersAllowedButton() {
        val eventId = runBlocking {
            blockedEventRepository.insert(
                BlockedEvent(
                    eventType = EventType.STRANGER_DM,
                    chatId = 9010L,
                    senderUserId = 8010L,
                    senderDisplayName = "False Positive",
                    senderUsername = "real_person",
                    chatTitle = null,
                    messageSnippet = "Hey, met you at the conference!",
                    actionTaken = ActionTaken.BLOCKED_AND_DELETED,
                    reason = "stranger_dm",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_300_000L,
                ),
            )
        }

        val viewModel = BlockedLogViewModel(
            blockedEventRepository = blockedEventRepository,
            eventProcessor = eventProcessor,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                BlockedLogRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithTag("unblock_button_$eventId")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextEquals("Unblock & Allow")
            .performClick()

        composeRule.waitForIdle()

        assertEquals(listOf(8010L), fakeTelegramClient.unblockedUserIds)
        runBlocking {
            assertTrue(allowlistRepository.isAllowed(8010L))
            val updated = blockedEventRepository.getAll().first { it.id == eventId }
            assertTrue(updated.unblocked)
        }

        composeRule.onNodeWithTag("unblock_button_$eventId")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertTextEquals("Allowed")
    }

    @Test
    fun clearLogDialogCancelKeepsEventsAndConfirmClearWipesAll() {
        runBlocking {
            blockedEventRepository.insert(
                BlockedEvent(
                    eventType = EventType.STRANGER_DM,
                    chatId = 9020L,
                    senderUserId = 8020L,
                    senderDisplayName = "Spam Bot",
                    senderUsername = "spambot99",
                    chatTitle = null,
                    messageSnippet = "Click this link",
                    actionTaken = ActionTaken.BLOCKED_AND_DELETED,
                    reason = "stranger_dm",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_400_000L,
                ),
            )
        }

        val viewModel = BlockedLogViewModel(
            blockedEventRepository = blockedEventRepository,
            eventProcessor = eventProcessor,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                BlockedLogRoute(viewModel = viewModel)
            }
        }

        // Open dialog and click Cancel -> keeps event
        composeRule.onNodeWithTag("clear_log_button").performClick()
        composeRule.onNodeWithText("Clear Blocked Log?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        assertEquals(
            0,
            composeRule.onAllNodesWithText("Clear Blocked Log?").fetchSemanticsNodes().size,
        )
        runBlocking {
            assertEquals(1, blockedEventRepository.getAll().size)
        }
        composeRule.onNodeWithText("Spam Bot").assertIsDisplayed()

        // Open dialog and click Confirm Clear -> wipes events
        composeRule.onNodeWithTag("clear_log_button").performClick()
        composeRule.onNodeWithTag("confirm_clear_log_button").performClick()

        runBlocking {
            assertTrue(blockedEventRepository.getAll().isEmpty())
        }
        composeRule.onNodeWithText("No blocked messages yet").assertIsDisplayed()
        composeRule.onNodeWithTag("clear_log_button").assertIsNotEnabled()
    }
}
