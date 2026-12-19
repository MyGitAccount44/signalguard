package com.tgspamshield.ui.telegram

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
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
class TelegramInboxScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun filterChipsFilterChatsAcrossAllDmsGroupsAndChannels() {
        val fakeClient = FakeTelegramClient().apply {
            chats.addAll(
                listOf(
                    TelegramChatSummary(
                        chatId = 101L,
                        title = "Alice DM",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 5001L,
                        lastMessageText = "Hey there!",
                        lastMessageEpochMs = 1_735_000_400_000L,
                        unreadCount = 2,
                    ),
                    TelegramChatSummary(
                        chatId = -201L,
                        title = "Neighborhood Group",
                        kind = TelegramChatKind.BASIC_GROUP,
                        lastMessageText = "Meeting at 6",
                        lastMessageEpochMs = 1_735_000_300_000L,
                        unreadCount = 0,
                    ),
                    TelegramChatSummary(
                        chatId = -100301L,
                        title = "Kotlin Supergroup",
                        kind = TelegramChatKind.SUPERGROUP,
                        lastMessageText = "Compose tips",
                        lastMessageEpochMs = 1_735_000_200_000L,
                        unreadCount = 1,
                    ),
                    TelegramChatSummary(
                        chatId = -100401L,
                        title = "Security Alerts Channel",
                        kind = TelegramChatKind.CHANNEL,
                        lastMessageText = "Weekly digest",
                        lastMessageEpochMs = 1_735_000_100_000L,
                        unreadCount = 0,
                    ),
                ),
            )
        }
        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramInboxRoute(
                    viewModel = viewModel,
                    onOpenChat = {},
                )
            }
        }

        // Default ALL filter shows all 4 chats
        composeRule.onNodeWithTag("tg_filter_all").assertIsSelected()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-100301").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-100401").assertIsDisplayed()
        composeRule.onNodeWithText("2").assertIsDisplayed()

        // DMs filter shows only PRIVATE chat
        composeRule.onNodeWithTag("tg_filter_dms").performClick()
        composeRule.onNodeWithTag("tg_filter_dms").assertIsSelected()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-201").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-100301").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-100401").fetchSemanticsNodes().size)

        // Groups filter shows BASIC_GROUP and SUPERGROUP
        composeRule.onNodeWithTag("tg_filter_groups").performClick()
        composeRule.onNodeWithTag("tg_filter_groups").assertIsSelected()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_101").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-100301").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-100401").fetchSemanticsNodes().size)

        // Channels filter shows only CHANNEL
        composeRule.onNodeWithTag("tg_filter_channels").performClick()
        composeRule.onNodeWithTag("tg_filter_channels").assertIsSelected()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_101").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-201").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-100301").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("tg_chat_row_-100401").assertIsDisplayed()

        // Back to ALL restores all rows
        composeRule.onNodeWithTag("tg_filter_all").performClick()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-100301").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-100401").assertIsDisplayed()
    }

    @Test
    fun clickingChatRowInvokesOnOpenChatWithExpectedSummary() {
        val alice = TelegramChatSummary(
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            lastMessageText = "See you tomorrow",
            lastMessageEpochMs = 1_735_000_200_000L,
            unreadCount = 1,
        )
        val group = TelegramChatSummary(
            chatId = -100555L,
            title = "Dev Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
            lastMessageText = "Build passed",
            lastMessageEpochMs = 1_735_000_100_000L,
            unreadCount = 0,
        )
        val fakeClient = FakeTelegramClient().apply {
            chats.addAll(listOf(alice, group))
        }
        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)
        val openedChats = mutableListOf<TelegramChatSummary>()

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramInboxRoute(
                    viewModel = viewModel,
                    onOpenChat = { openedChats += it },
                )
            }
        }

        composeRule.onNodeWithTag("tg_chat_row_701").performClick()
        composeRule.onNodeWithTag("tg_chat_row_-100555").performClick()

        assertEquals(listOf(alice, group), openedChats)
    }

    @Test
    fun emptyStateDisplaysFilterSpecificMessageWhenNoChatsMatch() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 101L,
                    title = "Only DM",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 5001L,
                    lastMessageText = "Hi",
                    lastMessageEpochMs = 1_735_000_100_000L,
                ),
            )
        }
        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramInboxRoute(
                    viewModel = viewModel,
                    onOpenChat = {},
                )
            }
        }

        composeRule.onNodeWithTag("tg_filter_channels").performClick()
        composeRule.onNodeWithText("No channels found").assertIsDisplayed()
    }

    @Test
    fun searchBarFiltersChatsCaseInsensitivelyShowsEmptyStateAndClearsSearch() {
        val fakeClient = FakeTelegramClient().apply {
            chats.addAll(
                listOf(
                    TelegramChatSummary(
                        chatId = 101L,
                        title = "Alice DM",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 5001L,
                        lastMessageText = "Hey there!",
                        lastMessageEpochMs = 1_735_000_400_000L,
                    ),
                    TelegramChatSummary(
                        chatId = -201L,
                        title = "Kotlin Developers",
                        kind = TelegramChatKind.SUPERGROUP,
                        lastMessageText = "Compose tips for release",
                        lastMessageEpochMs = 1_735_000_300_000L,
                    ),
                ),
            )
        }
        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramInboxRoute(
                    viewModel = viewModel,
                    onOpenChat = {},
                )
            }
        }

        // Case-insensitive match on title
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("ALICE")
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-201").fetchSemanticsNodes().size)

        // Clear restores all rows
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()

        // Case-insensitive match on snippet
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("COMPOSE TIPS")
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_101").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()

        // No match shows empty search state
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("zzz")
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_101").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-201").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("No conversations match \"zzz\"").assertIsDisplayed()

        // Clear button restores all rows from empty search state
        composeRule.onNodeWithTag("btn_clear_inbox_search").performClick()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()
    }
}
