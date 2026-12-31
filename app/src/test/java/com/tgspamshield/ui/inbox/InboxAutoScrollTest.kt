package com.tgspamshield.ui.inbox

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.UnifiedConversation
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.sms.SmsInboxContent
import com.tgspamshield.ui.sms.SmsInboxUiState
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.telegram.TelegramInboxContent
import com.tgspamshield.ui.telegram.TelegramInboxUiState
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class InboxAutoScrollTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        LocalBitmapCache.clear()
    }

    @After
    fun tearDown() {
        LocalBitmapCache.clear()
    }

    @Test
    fun unifiedInboxScrollsToTopOnStartAndPreservesScrollOnResumeWithoutStart() {
        val lifecycleOwner = TestLifecycleOwner()
        val items = (0 until 30).map { index ->
            UnifiedConversation(
                key = "tg:${100L + index}",
                source = MessageSource.TELEGRAM,
                id = 100L + index,
                title = "Conversation $index",
                snippet = "Message snippet $index",
                timestampEpochMs = 1_735_000_000_000L - index * 1_000L,
                telegramChatKind = TelegramChatKind.PRIVATE,
                peerUserId = 1_000L + index,
            )
        }
        lateinit var listState: LazyListState

        composeRule.setContent {
            listState = rememberLazyListState()
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    UnifiedInboxContent(
                        uiState = UnifiedInboxUiState(items = items),
                        isDefaultSmsApp = true,
                        onRequestDefaultSmsApp = {},
                        onSelectFilter = {},
                        onRefresh = {},
                        onOpenTelegramChat = { _, _, _, _ -> },
                        onOpenSmsThread = { _, _ -> },
                        onDismissError = {},
                        listState = listState,
                    )
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_row_tg:100").assertIsDisplayed()

        composeRule.onNodeWithTag("unified_inbox_list").performScrollToIndex(25)
        composeRule.waitForIdle()
        assertTrue(listState.firstVisibleItemIndex > 0)
        composeRule.onNodeWithTag("unified_row_tg:125").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:100").fetchSemanticsNodes().size)

        // Plain ON_RESUME without ON_START (e.g. dismissing a dialog) must preserve scroll position
        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        assertTrue(listState.firstVisibleItemIndex > 0)
        composeRule.onNodeWithTag("unified_row_tg:125").assertIsDisplayed()

        // Background -> foreground (ON_STOP -> ON_START) must scroll back to top
        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        composeRule.onNodeWithTag("unified_row_tg:100").assertIsDisplayed()
    }

    @Test
    fun unifiedInboxRouteScrollsToTopOnStartAfterBackgrounding() {
        val lifecycleOwner = TestLifecycleOwner()
        val fakeClient = FakeTelegramClient().apply {
            chats.addAll(
                (0 until 30).map { index ->
                    TelegramChatSummary(
                        chatId = 100L + index,
                        title = "TG Chat $index",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 1_000L + index,
                        lastMessageText = "Latest message $index",
                        lastMessageEpochMs = 1_735_000_000_000L - index * 1_000L,
                    )
                },
            )
        }
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = FakeSmsStore(),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    UnifiedInboxRoute(
                        viewModel = viewModel,
                        onOpenTelegramChat = { _, _, _, _ -> },
                        onOpenSmsThread = { _, _ -> },
                    )
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_row_tg:100").assertIsDisplayed()

        composeRule.onNodeWithTag("unified_inbox_list").performScrollToIndex(25)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_row_tg:125").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:100").fetchSemanticsNodes().size)

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_row_tg:100").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:125").fetchSemanticsNodes().size)
    }

    @Test
    fun telegramInboxScrollsToTopOnStart() {
        val lifecycleOwner = TestLifecycleOwner()
        val chats = (0 until 30).map { index ->
            TelegramChatSummary(
                chatId = 100L + index,
                title = "Telegram Peer $index",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 2_000L + index,
                lastMessageText = "Chat preview $index",
                lastMessageEpochMs = 1_735_000_000_000L - index * 1_000L,
            )
        }
        lateinit var listState: LazyListState

        composeRule.setContent {
            listState = rememberLazyListState()
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    TelegramInboxContent(
                        uiState = TelegramInboxUiState(
                            chats = chats,
                            filteredChats = chats,
                        ),
                        onSelectFilter = {},
                        onRefresh = {},
                        onOpenChat = {},
                        onDismissError = {},
                        listState = listState,
                    )
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tg_chat_row_100").assertIsDisplayed()

        composeRule.onNodeWithTag("telegram_inbox_list").performScrollToIndex(25)
        composeRule.waitForIdle()
        assertTrue(listState.firstVisibleItemIndex > 0)
        composeRule.onNodeWithTag("tg_chat_row_125").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_100").fetchSemanticsNodes().size)

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        composeRule.onNodeWithTag("tg_chat_row_100").assertIsDisplayed()
    }

    @Test
    fun smsInboxScrollsToTopOnStart() {
        val lifecycleOwner = TestLifecycleOwner()
        val threads = (0 until 30).map { index ->
            SmsThreadSummary(
                threadId = 100L + index,
                address = "+155501%02d".format(index),
                displayName = "SMS Contact $index",
                snippet = "SMS snippet $index",
                dateEpochMs = 1_735_000_000_000L - index * 1_000L,
                unreadCount = 0,
            )
        }
        lateinit var listState: LazyListState

        composeRule.setContent {
            listState = rememberLazyListState()
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    SmsInboxContent(
                        uiState = SmsInboxUiState(threads = threads),
                        isDefaultSmsApp = true,
                        hasSmsPermissions = true,
                        onRequestDefaultSmsApp = {},
                        onRequestSmsPermissions = {},
                        onRefresh = {},
                        onOpenThread = { _, _ -> },
                        onDismissError = {},
                        listState = listState,
                    )
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sms_thread_row_100").assertIsDisplayed()

        composeRule.onNodeWithTag("sms_inbox_list").performScrollToIndex(25)
        composeRule.waitForIdle()
        assertTrue(listState.firstVisibleItemIndex > 0)
        composeRule.onNodeWithTag("sms_thread_row_125").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("sms_thread_row_100").fetchSemanticsNodes().size)

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        composeRule.onNodeWithTag("sms_thread_row_100").assertIsDisplayed()
    }

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry
    }
}
