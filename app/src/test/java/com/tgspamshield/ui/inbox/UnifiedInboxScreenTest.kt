package com.tgspamshield.ui.inbox

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class UnifiedInboxScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersCombinedRowsWithSourceBadgesFiltersProperlyAndTogglesSmsSetupBanner() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Ping from Telegram",
                    lastMessageEpochMs = 1_735_000_200_000L,
                    unreadCount = 2,
                ),
            )
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Ping from SMS",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 1,
                ),
            ),
        )
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    onOpenTelegramChat = { _, _, _, _ -> },
                    onOpenSmsThread = { _, _ -> },
                )
            }
        }

        // ALL filter selected by default: both rows + both source badges + SMS setup banner visible
        composeRule.onNodeWithTag("unified_filter_all").assertIsSelected()
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()
        composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
        composeRule.onNodeWithText("Ping from Telegram").assertIsDisplayed()
        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("Ping from SMS").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_sms_setup_banner").assertIsDisplayed()

        // Both filter chips ("Telegram", "SMS") and one source badge each ("Telegram", "SMS") are present
        composeRule.onAllNodesWithText("Telegram").assertCountEquals(2)
        composeRule.onAllNodesWithText("SMS").assertCountEquals(2)

        // Selecting Telegram filter hides SMS row AND hides unified_sms_setup_banner
        composeRule.onNodeWithTag("unified_filter_telegram").performClick()
        composeRule.onNodeWithTag("unified_filter_telegram").assertIsSelected()
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_sms:55").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("unified_sms_setup_banner").fetchSemanticsNodes().size)
        composeRule.onAllNodesWithText("Telegram").assertCountEquals(2)
        composeRule.onAllNodesWithText("SMS").assertCountEquals(1) // only the filter chip

        // Selecting SMS filter shows SMS row + unified_sms_setup_banner, hides Telegram row
        composeRule.onNodeWithTag("unified_filter_sms").performClick()
        composeRule.onNodeWithTag("unified_filter_sms").assertIsSelected()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_sms_setup_banner").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:701").fetchSemanticsNodes().size)
        composeRule.onAllNodesWithText("Telegram").assertCountEquals(1) // only the filter chip
        composeRule.onAllNodesWithText("SMS").assertCountEquals(2)
    }

    @Test
    fun clickingTelegramAndSmsRowsInvokesExpectedNavigationCallbacks() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = -100777L,
                    title = "Design Group",
                    kind = TelegramChatKind.SUPERGROUP,
                    peerUserId = null,
                    lastMessageText = "Mocks ready",
                    lastMessageEpochMs = 1_735_000_200_000L,
                ),
            )
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 88L,
                    address = "+15550199",
                    displayName = "Courier",
                    snippet = "Arriving today",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )

        data class OpenedTelegram(
            val chatId: Long,
            val title: String,
            val kind: TelegramChatKind,
            val peerUserId: Long?,
        )
        val openedTelegram = mutableListOf<OpenedTelegram>()
        val openedSms = mutableListOf<Pair<Long, String>>()

        composeRule.setContent {
            TgSpamShieldTheme {
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    onOpenTelegramChat = { chatId, title, kind, peerUserId ->
                        openedTelegram += OpenedTelegram(chatId, title, kind, peerUserId)
                    },
                    onOpenSmsThread = { threadId, address ->
                        openedSms += threadId to address
                    },
                )
            }
        }

        composeRule.onNodeWithTag("unified_row_tg:-100777").performClick()
        composeRule.onNodeWithTag("unified_row_sms:88").performClick()

        assertEquals(
            listOf(OpenedTelegram(-100777L, "Design Group", TelegramChatKind.SUPERGROUP, null)),
            openedTelegram,
        )
        assertEquals(listOf(88L to "+15550199"), openedSms)
    }

    @Test
    fun hidesSmsSetupBannerWhenAppIsAlreadyDefaultSmsApp() {
        composeRule.setContent {
            TgSpamShieldTheme {
                UnifiedInboxContent(
                    uiState = UnifiedInboxUiState(),
                    isDefaultSmsApp = true,
                    onRequestDefaultSmsApp = {},
                    onSelectFilter = {},
                    onRefresh = {},
                    onOpenTelegramChat = { _, _, _, _ -> },
                    onOpenSmsThread = { _, _ -> },
                    onDismissError = {},
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("unified_sms_setup_banner").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("No messages yet").assertIsDisplayed()
    }

    @Test
    fun searchBarFiltersCombinedTelegramAndSmsRowsAndShowsEmptyState() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Telegram deployment ready",
                    lastMessageEpochMs = 1_735_000_200_000L,
                ),
            )
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Pickup at noon",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    onOpenTelegramChat = { _, _, _, _ -> },
                    onOpenSmsThread = { _, _ -> },
                )
            }
        }

        // Matches Telegram item by title
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("alice")
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_sms:55").fetchSemanticsNodes().size)

        // Matches SMS item by address
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("0100")
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:701").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()

        // Empty state when query matches neither source
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("unmatched")
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:701").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_sms:55").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("No conversations match \"unmatched\"").assertIsDisplayed()

        // Clearing search restores both Telegram and SMS rows
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()
    }
}
