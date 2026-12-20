package com.tgspamshield.ui.log

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.repository.InMemorySmsRuleRepository
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.domain.sms.SmsAddressNormalizer
import com.tgspamshield.domain.sms.SmsBlockedSender
import com.tgspamshield.domain.sms.SmsProcessor
import com.tgspamshield.fakes.FakeIncomingSmsNotifier
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun smsSpamEventRendersBadgeAndRoutesUnblockToSmsProcessor() {
        val smsRuleRepository = InMemorySmsRuleRepository(
            initialBlocked = listOf(
                SmsBlockedSender(
                    normalizedAddress = SmsAddressNormalizer.normalize("+15550100"),
                    displayAddress = "+15550100",
                    reason = "Rule: cash offer",
                    blockedAtEpochMs = 1_735_000_500_000L,
                ),
            ),
        )
        val fakeSmsStore = FakeSmsStore()
        val smsProcessor = SmsProcessor(
            smsRuleRepository = smsRuleRepository,
            smsStore = fakeSmsStore,
            blockedEventRepository = blockedEventRepository,
            settingsRepository = settingsRepository,
            incomingSmsNotifier = FakeIncomingSmsNotifier(),
        )

        val eventId = runBlocking {
            blockedEventRepository.insert(
                BlockedEvent(
                    eventType = EventType.SMS_SPAM,
                    chatId = 0L,
                    senderUserId = 0L,
                    senderDisplayName = "+15550100",
                    senderUsername = null,
                    chatTitle = null,
                    messageSnippet = "Cash offer for 123 Oak St",
                    actionTaken = ActionTaken.SMS_DELETED_AND_MUTED,
                    reason = "Rule: cash offer",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_500_000L,
                ),
            )
        }

        val viewModel = BlockedLogViewModel(
            blockedEventRepository = blockedEventRepository,
            eventProcessor = eventProcessor,
            smsProcessor = smsProcessor,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                BlockedLogRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
        composeRule.onNodeWithText("Cash offer for 123 Oak St").assertIsDisplayed()
        composeRule.onNodeWithText("SMS Deleted & Muted").assertIsDisplayed()

        composeRule.onNodeWithTag("unblock_button_$eventId")
            .assertIsEnabled()
            .assertTextEquals("Unblock & Allow")
            .performClick()

        composeRule.waitForIdle()

        assertTrue(fakeTelegramClient.unblockedUserIds.isEmpty())
        assertEquals(listOf("+15550100"), fakeSmsStore.systemBlockedRemoved)
        runBlocking {
            assertFalse(smsRuleRepository.isSenderBlocked(SmsAddressNormalizer.normalize("+15550100")))
            val updated = blockedEventRepository.getAll().first { it.id == eventId }
            assertTrue(updated.unblocked)
        }

        composeRule.onNodeWithTag("unblock_button_$eventId")
            .assertIsNotEnabled()
            .assertTextEquals("Allowed")
    }

    @Test
    fun filterChipsFilterMixedTelegramAndSmsEventsAndDisplayChannelSourceBadges() {
        val tgDmId: Long
        val tgGroupId: Long
        val smsId: Long
        runBlocking {
            tgDmId = blockedEventRepository.insert(
                BlockedEvent(
                    id = 1L,
                    eventType = EventType.STRANGER_DM,
                    chatId = 9101L,
                    senderUserId = 8101L,
                    senderDisplayName = "Crypto Shiller",
                    senderUsername = "crypto_shill",
                    chatTitle = null,
                    messageSnippet = "Claim your free airdrop!",
                    actionTaken = ActionTaken.BLOCKED_AND_DELETED,
                    reason = "stranger_dm",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_300_000L,
                ),
            )
            tgGroupId = blockedEventRepository.insert(
                BlockedEvent(
                    id = 2L,
                    eventType = EventType.STRANGER_GROUP,
                    chatId = -1009102L,
                    senderUserId = 8102L,
                    senderDisplayName = "Unknown Inviter",
                    senderUsername = null,
                    chatTitle = "VIP Signals 100x",
                    messageSnippet = "",
                    actionTaken = ActionTaken.LEFT_GROUP,
                    reason = "stranger_group_invite",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_200_000L,
                ),
            )
            smsId = blockedEventRepository.insert(
                BlockedEvent(
                    id = 3L,
                    eventType = EventType.SMS_SPAM,
                    chatId = 0L,
                    senderUserId = 0L,
                    senderDisplayName = "+15550100",
                    senderUsername = null,
                    chatTitle = null,
                    messageSnippet = "Cash offer for 123 Oak St",
                    actionTaken = ActionTaken.SMS_DELETED_AND_MUTED,
                    reason = "Rule: cash offer",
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

        composeRule.onNodeWithTag("chip_blocked_filter_all")
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithTag("chip_blocked_filter_telegram")
            .assertIsDisplayed()
            .assertIsNotSelected()
        composeRule.onNodeWithTag("chip_blocked_filter_sms")
            .assertIsDisplayed()
            .assertIsNotSelected()

        // All filter shows both Telegram and SMS events with channel + action badges
        composeRule.onNodeWithText("Crypto Shiller").assertIsDisplayed()
        composeRule.onNodeWithTag("source_badge_$tgDmId")
            .assertIsDisplayed()
            .onChild()
            .assertContentDescriptionEquals("Telegram")
        composeRule.onNodeWithText("Blocked & Deleted").assertIsDisplayed()

        composeRule.onNodeWithText("Unknown Inviter").assertIsDisplayed()
        composeRule.onNodeWithTag("source_badge_$tgGroupId")
            .assertIsDisplayed()
            .onChild()
            .assertContentDescriptionEquals("Telegram")
        composeRule.onNodeWithText("Left Group").assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("+15550100"))
        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
        composeRule.onNodeWithTag("source_badge_$smsId")
            .assertIsDisplayed()
            .onChild()
            .assertContentDescriptionEquals("SMS")
        composeRule.onNodeWithText("SMS Deleted & Muted").assertIsDisplayed()

        // Telegram filter hides SMS events
        composeRule.onNodeWithTag("chip_blocked_filter_telegram").performClick()
        composeRule.onNodeWithTag("chip_blocked_filter_telegram").assertIsSelected()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Crypto Shiller"))
        composeRule.onNodeWithText("Crypto Shiller").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Unknown Inviter"))
        composeRule.onNodeWithText("Unknown Inviter").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("+15550100").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("source_badge_$smsId").fetchSemanticsNodes().size)

        // SMS filter hides Telegram events
        composeRule.onNodeWithTag("chip_blocked_filter_sms").performClick()
        composeRule.onNodeWithTag("chip_blocked_filter_sms").assertIsSelected()
        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
        composeRule.onNodeWithTag("source_badge_$smsId")
            .assertIsDisplayed()
            .onChild()
            .assertContentDescriptionEquals("SMS")
        assertEquals(0, composeRule.onAllNodesWithText("Crypto Shiller").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Unknown Inviter").fetchSemanticsNodes().size)

        // All filter restores everything
        composeRule.onNodeWithTag("chip_blocked_filter_all").performClick()
        composeRule.onNodeWithTag("chip_blocked_filter_all").assertIsSelected()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Crypto Shiller"))
        composeRule.onNodeWithText("Crypto Shiller").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Unknown Inviter"))
        composeRule.onNodeWithText("Unknown Inviter").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("+15550100"))
        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
    }

    @Test
    fun filterChipsShowChannelSpecificEmptyStatesWhenSelectedChannelHasNoEvents() {
        runBlocking {
            blockedEventRepository.insert(
                BlockedEvent(
                    id = 10L,
                    eventType = EventType.STRANGER_DM,
                    chatId = 9201L,
                    senderUserId = 8201L,
                    senderDisplayName = "Telegram Spammer",
                    senderUsername = null,
                    chatTitle = null,
                    messageSnippet = "Buy crypto",
                    actionTaken = ActionTaken.BLOCKED_AND_DELETED,
                    reason = "stranger_dm",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_200_000L,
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

        // Only Telegram event present -> selecting SMS filter shows SMS empty state while Clear Log remains enabled
        composeRule.onNodeWithTag("chip_blocked_filter_sms").performClick()
        composeRule.onNodeWithText("No blocked SMS messages").assertIsDisplayed()
        composeRule.onNodeWithText("Caught spam SMS messages will appear here.").assertIsDisplayed()
        composeRule.onNodeWithTag("clear_log_button").assertIsEnabled()

        // Replace with only an SMS event -> selecting Telegram filter shows Telegram empty state
        val smsId = runBlocking {
            blockedEventRepository.clearAll()
            blockedEventRepository.insert(
                BlockedEvent(
                    id = 11L,
                    eventType = EventType.SMS_SPAM,
                    chatId = 0L,
                    senderUserId = 0L,
                    senderDisplayName = "+15550199",
                    senderUsername = null,
                    chatTitle = null,
                    messageSnippet = "Instant loan approval",
                    actionTaken = ActionTaken.SMS_DELETED,
                    reason = "Rule: loan",
                    unblocked = false,
                    createdAtEpochMs = 1_735_000_300_000L,
                ),
            )
        }

        composeRule.onNodeWithTag("chip_blocked_filter_sms").assertIsSelected()
        composeRule.onNodeWithText("+15550199").assertIsDisplayed()
        composeRule.onNodeWithTag("source_badge_$smsId")
            .assertIsDisplayed()
            .onChild()
            .assertContentDescriptionEquals("SMS")
        composeRule.onNodeWithText("SMS Deleted").assertIsDisplayed()

        composeRule.onNodeWithTag("chip_blocked_filter_telegram").performClick()
        composeRule.onNodeWithText("No blocked Telegram messages").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Caught Telegram spam DMs and stranger group invites will appear here.",
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("clear_log_button").assertIsEnabled()
    }
}
