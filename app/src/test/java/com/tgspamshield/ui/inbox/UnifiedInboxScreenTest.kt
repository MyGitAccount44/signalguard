package com.tgspamshield.ui.inbox

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class UnifiedInboxScreenTest {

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

    private fun createTempPngFile(): File {
        val file = File.createTempFile("unified_thumb_", ".png")
        file.deleteOnExit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }
        return file
    }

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

        // Filter chips carry ChannelIconBadge + text; rows use ChannelIconBadge (avatar badge + inline badge)
        composeRule.onAllNodesWithText("Telegram").assertCountEquals(1)
        composeRule.onAllNodesWithText("SMS").assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("Telegram", useUnmergedTree = true).assertCountEquals(3)
        composeRule.onAllNodesWithContentDescription("SMS", useUnmergedTree = true).assertCountEquals(3)

        // Selecting Telegram filter hides SMS row AND hides unified_sms_setup_banner
        composeRule.onNodeWithTag("unified_filter_telegram").performClick()
        composeRule.onNodeWithTag("unified_filter_telegram").assertIsSelected()
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_sms:55").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("unified_sms_setup_banner").fetchSemanticsNodes().size)
        composeRule.onAllNodesWithContentDescription("Telegram", useUnmergedTree = true).assertCountEquals(3)
        composeRule.onAllNodesWithContentDescription("SMS", useUnmergedTree = true).assertCountEquals(1)

        // Selecting SMS filter shows SMS row + unified_sms_setup_banner, hides Telegram row
        composeRule.onNodeWithTag("unified_filter_sms").performClick()
        composeRule.onNodeWithTag("unified_filter_sms").assertIsSelected()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_sms_setup_banner").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:701").fetchSemanticsNodes().size)
        composeRule.onAllNodesWithContentDescription("Telegram", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("SMS", useUnmergedTree = true).assertCountEquals(3)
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

        var backDispatcher: OnBackPressedDispatcher? = null
        var outerBackCalls = 0
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                BackHandler(enabled = true) { outerBackCalls += 1 }
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    onOpenTelegramChat = { _, _, _, _ -> },
                    onOpenSmsThread = { _, _ -> },
                )
            }
        }

        // Search bar is hidden by default; Search FAB is visible
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_messages").assertIsDisplayed()

        // Tap Search FAB -> search bar appears and Search FAB hides
        composeRule.onNodeWithTag("fab_search_messages").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_search_field").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("fab_search_messages").fetchSemanticsNodes().size)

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

        // Tapping close collapses search bar, clears query, restores full list, and shows Search FAB
        composeRule.onNodeWithTag("btn_close_inbox_search").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_messages").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()

        // Re-open search, filter, then press Back -> collapses search without leaving screen
        composeRule.onNodeWithTag("fab_search_messages").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("alice")
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_sms:55").fetchSemanticsNodes().size)

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, outerBackCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_messages").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()
    }

    @Test
    fun instantCachedInboxDisplaysTelegramAndSmsImmediatelyWhileRefreshIsPending() {
        val tgGate = CompletableDeferred<Unit>()
        val smsGate = CompletableDeferred<Unit>()
        val cachedTg = TelegramChatSummary(
            chatId = 701L,
            title = "Cached TG Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            lastMessageText = "Cached Telegram message",
            lastMessageEpochMs = 1_735_000_200_000L,
        )
        val cachedSms = SmsThreadSummary(
            threadId = 55L,
            address = "+15550100",
            displayName = "Cached SMS Alex",
            snippet = "Cached SMS snippet",
            dateEpochMs = 1_735_000_100_000L,
            unreadCount = 0,
        )
        val fakeClient = FakeTelegramClient().apply {
            chats.add(cachedTg)
            cachedChatsFlow.value = listOf(cachedTg)
            getChatsGate = tgGate
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(cachedSms),
        ).apply {
            getThreadsGate = smsGate
        }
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

        // Immediately visible from cached flows without waiting for slow network/cursor refresh
        composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()
        composeRule.onNodeWithText("Cached TG Alice").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()
        composeRule.onNodeWithText("Cached SMS Alex").assertIsDisplayed()

        tgGate.complete(Unit)
        smsGate.complete(Unit)
        composeRule.waitForIdle()
    }

    @Test
    fun longPressMultiSelectShowsArchiveOnlyWhenTelegramSelectedAndExecutesActions() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Ping from Telegram",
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
                    snippet = "Ping from SMS",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val settingsRepository = InMemorySettingsRepository()
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
            settingsRepository = settingsRepository,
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

        // Long-press SMS only -> Archive button hidden, FABs hidden
        composeRule.onNodeWithTag("unified_row_sms:55").performTouchInput { longClick() }
        composeRule.onNodeWithTag("inbox_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_delete").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_multiselect_archive").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("fab_search_messages").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("fab_new_unified_message").fetchSemanticsNodes().size)

        // Tap Telegram row while in selection mode -> "2 Selected" and Archive button appears
        composeRule.onNodeWithTag("unified_row_tg:701").performClick()
        composeRule.onNodeWithText("2 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_archive").assertIsDisplayed()

        // Mute both
        composeRule.onNodeWithTag("btn_multiselect_mute").performClick()
        composeRule.waitForIdle()
        assertTrue(fakeClient.chatMutedCalls.contains(701L to true))
        assertTrue(55L in settingsRepository.settings.value.mutedSmsThreadIds)
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_multiselect_bar").fetchSemanticsNodes().size)

        // Select Telegram and archive
        composeRule.onNodeWithTag("unified_row_tg:701").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_multiselect_archive").performClick()
        composeRule.waitForIdle()
        assertTrue(fakeClient.chatArchivedCalls.contains(701L to true))
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_tg:701").fetchSemanticsNodes().size)

        // Select SMS and delete via confirm dialog
        composeRule.onNodeWithTag("unified_row_sms:55").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_multiselect_delete").performClick()
        composeRule.onNodeWithTag("btn_confirm_multiselect_delete").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(55L), fakeSmsStore.deletedThreadIds)
        assertEquals(0, composeRule.onAllNodesWithTag("unified_row_sms:55").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w320dp-h891dp")
    fun composeFabOpensThreeOptionPickerAndNavigatesForSmsTelegramDmAndGroup() {
        val fakeClient = FakeTelegramClient().apply {
            users[5001L] = UserProfile(
                id = 5001L,
                firstName = "Bob",
                lastName = "Contact",
                username = "bob_tg",
                isContact = true,
            )
            users[5002L] = UserProfile(
                id = 5002L,
                firstName = "Carol",
                lastName = "Peer",
                username = "carol_tg",
                isContact = true,
            )
        }
        val fakeSmsStore = FakeSmsStore()
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )
        val openedTelegram = mutableListOf<Triple<Long, String, TelegramChatKind>>()
        val openedSms = mutableListOf<Pair<Long, String>>()

        composeRule.setContent {
            TgSpamShieldTheme {
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    onOpenTelegramChat = { chatId, title, kind, _ ->
                        openedTelegram += Triple(chatId, title, kind)
                    },
                    onOpenSmsThread = { threadId, address ->
                        openedSms += threadId to address
                    },
                )
            }
        }

        // 1. Picker shows 3 options -> choose New SMS
        composeRule.onNodeWithTag("fab_new_unified_message").performClick()
        composeRule.onNodeWithTag("option_new_sms").assertIsDisplayed()
        composeRule.onNodeWithTag("option_new_tg_dm").assertIsDisplayed()
        composeRule.onNodeWithTag("option_new_tg_group").assertIsDisplayed()

        composeRule.onNodeWithTag("option_new_sms").performClick()
        composeRule.onNodeWithTag("input_new_sms_address").assertIsDisplayed()
        composeRule.onNodeWithTag("input_new_sms_address").performTextReplacement("+15550123")
        composeRule.onNodeWithTag("btn_start_new_sms").assertIsEnabled().performClick()
        assertEquals(listOf(0L to "+15550123"), openedSms)

        // 2. Choose New Telegram Message
        composeRule.onNodeWithTag("fab_new_unified_message").performClick()
        composeRule.onNodeWithTag("option_new_tg_dm").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("tg_contact_row_5001").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tg_contact_row_5001").performClick()
        composeRule.waitForIdle()
        assertTrue(fakeClient.createdPrivateChatUserIds.contains(5001L))
        assertTrue(openedTelegram.any { it.first == 5001L && it.third == TelegramChatKind.PRIVATE })

        // 3. Choose New Telegram Group
        composeRule.onNodeWithTag("fab_new_unified_message").performClick()
        composeRule.onNodeWithTag("option_new_tg_group").performClick()
        composeRule.onNodeWithTag("input_tg_group_title").performTextInput("Unified Squad")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("tg_group_contact_5002").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tg_group_contact_5002").performClick()
        composeRule.onNodeWithTag("btn_create_tg_group").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertTrue(fakeClient.createdBasicGroupChats.contains(listOf(5002L) to "Unified Squad"))
        assertTrue(openedTelegram.any { it.second == "Unified Squad" && it.third == TelegramChatKind.BASIC_GROUP })
    }

    @Test
    fun onlineIndicatorShowsForOnlineTelegramPrivateChatAndUpdatesReactively() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Ping",
                    lastMessageEpochMs = 1_735_000_200_000L,
                ),
            )
            setUserOnline(9001L, true)
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550100",
                    displayName = "SMS Peer",
                    snippet = "Hi",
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

        composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithTag("online_indicator", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(46.dp)
            .assertHeightIsEqualTo(46.dp)

        fakeClient.setUserOnline(9001L, false)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            9001L !in viewModel.uiState.value.onlineUserIds
        }
        composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun unifiedMediaRowRendersSenderPrefix18DpThumbnailAndDownloadsMissingThumbnail() {
        val localThumb = createTempPngFile()
        val downloadedThumb = createTempPngFile()
        try {
            val remoteThumbId = 808
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[remoteThumbId] = downloadedThumb.absolutePath
                chats.addAll(
                    listOf(
                        TelegramChatSummary(
                            chatId = -701L,
                            title = "Video Crew",
                            kind = TelegramChatKind.SUPERGROUP,
                            lastMessageText = "Video · Demo",
                            lastMessageEpochMs = 1_735_000_300_000L,
                            lastMessageSenderName = "Victor",
                            lastMessageThumbnailPath = localThumb.absolutePath,
                            lastMessageIsMedia = true,
                        ),
                        TelegramChatSummary(
                            chatId = 702L,
                            title = "Bob TG",
                            kind = TelegramChatKind.PRIVATE,
                            peerUserId = 9002L,
                            lastMessageText = "GIF",
                            lastMessageEpochMs = 1_735_000_200_000L,
                            lastMessageThumbnailFileId = remoteThumbId,
                            lastMessageThumbnailPath = null,
                            lastMessageIsMedia = true,
                        ),
                        TelegramChatSummary(
                            chatId = -703L,
                            title = "Prefixed Group",
                            kind = TelegramChatKind.BASIC_GROUP,
                            lastMessageText = "Victor: Standup now",
                            lastMessageEpochMs = 1_735_000_100_000L,
                            lastMessageSenderName = "Victor",
                        ),
                    ),
                )
            }
            val viewModel = UnifiedInboxViewModel(
                telegramClient = fakeClient,
                smsStore = FakeSmsStore(),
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

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.downloadedThumbnailPaths[remoteThumbId] == downloadedThumb.absolutePath &&
                    composeRule.onAllNodesWithTag("unified_media_thumb_tg:-701", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("unified_media_thumb_tg:702", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithText("Victor:", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Video · Demo", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("unified_media_thumb_tg:-701", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertWidthIsEqualTo(18.dp)
                .assertHeightIsEqualTo(18.dp)

            composeRule.onNodeWithText("GIF", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("unified_media_thumb_tg:702", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertWidthIsEqualTo(18.dp)
                .assertHeightIsEqualTo(18.dp)

            composeRule.onNodeWithText("Victor: Standup now", useUnmergedTree = true)
                .assertIsDisplayed()
            assertEquals(
                1,
                composeRule.onAllNodesWithText("Victor:", useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )
            assertTrue(fakeClient.downloadedFileIds.contains(remoteThumbId))
        } finally {
            localThumb.delete()
            downloadedThumb.delete()
        }
    }

    @Test
    fun draftIndicatorRendersInPlaceOfSnippetForTelegramAndSms() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Old TG snippet",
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
                    snippet = "Old SMS snippet",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )
        val drafts = mapOf(
            DraftRepository.telegramKey(701L) to "Finish TG reply",
            DraftRepository.smsKey(55L) to "Finish SMS reply",
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    drafts = drafts,
                    onOpenTelegramChat = { _, _, _, _ -> },
                    onOpenSmsThread = { _, _ -> },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_draft_tg_701", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Draft: Finish TG reply", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("inbox_draft_sms_55", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Draft: Finish SMS reply", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Old TG snippet").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Old SMS snippet").fetchSemanticsNodes().size)
    }

    @Test
    fun swipeRightOnDialableSmsRowLaunchesDialerAndIgnoresTelegramOrAlphanumeric() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Ping",
                    lastMessageEpochMs = 1_735_000_300_000L,
                ),
            )
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Call me",
                    dateEpochMs = 1_735_000_200_000L,
                    unreadCount = 0,
                ),
                SmsThreadSummary(
                    threadId = 56L,
                    address = "AMEX",
                    displayName = "AMEX",
                    snippet = "Statement ready",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )
        var activityHost: android.app.Activity? = null

        composeRule.setContent {
            activityHost = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            TgSpamShieldTheme {
                UnifiedInboxRoute(
                    viewModel = viewModel,
                    onOpenTelegramChat = { _, _, _, _ -> },
                    onOpenSmsThread = { _, _ -> },
                )
            }
        }

        composeRule.waitForIdle()

        // Telegram row swipe right should NOT launch dialer
        composeRule.onNodeWithTag("unified_row_tg:701").performTouchInput {
            down(centerLeft + Offset(12.dp.toPx(), 0f))
            moveBy(Offset(90.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertNull(Shadows.shadowOf(activityHost!!).nextStartedActivity)

        // Alphanumeric SMS row swipe right should NOT launch dialer
        composeRule.onNodeWithTag("unified_row_sms:56").performTouchInput {
            down(centerLeft + Offset(12.dp.toPx(), 0f))
            moveBy(Offset(90.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertNull(Shadows.shadowOf(activityHost!!).nextStartedActivity)

        // Dialable SMS row swipe right SHOULD launch ACTION_DIAL
        composeRule.onNodeWithTag("unified_row_sms:55").performTouchInput {
            down(centerLeft + Offset(12.dp.toPx(), 0f))
            moveBy(Offset(90.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        val launched = Shadows.shadowOf(activityHost!!).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, launched?.action)
        assertEquals("tel:%2B15550100", launched?.data?.toString())
    }
}
