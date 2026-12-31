package com.tgspamshield.ui.telegram

import android.graphics.Bitmap
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class TelegramInboxScreenTest {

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
        val file = File.createTempFile("tg_avatar_", ".png")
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

        var backDispatcher: OnBackPressedDispatcher? = null
        var outerBackCalls = 0
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                BackHandler(enabled = true) { outerBackCalls += 1 }
                TelegramInboxRoute(
                    viewModel = viewModel,
                    onOpenChat = {},
                )
            }
        }

        // Hidden by default; search FAB visible
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_telegram").assertIsDisplayed()

        // Expand search
        composeRule.onNodeWithTag("fab_search_telegram").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_search_field").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("fab_search_telegram").fetchSemanticsNodes().size)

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

        // Close button collapses search and restores full list + FAB
        composeRule.onNodeWithTag("btn_close_inbox_search").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_telegram").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()

        // BackHandler collapses search and clears query without leaving screen
        composeRule.onNodeWithTag("fab_search_telegram").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_search_field").performTextInput("ALICE")
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_-201").fetchSemanticsNodes().size)

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, outerBackCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_search_field").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("fab_search_telegram").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_chat_row_-201").assertIsDisplayed()
    }

    @Test
    fun instantCachedInboxDisplaysCachedChatsImmediatelyAndDownloadsAvatar() {
        val avatarFile = createTempPngFile()
        try {
            val gate = CompletableDeferred<Unit>()
            val avatarFileId = 777
            val cachedChat = TelegramChatSummary(
                chatId = 101L,
                title = "Cached Alice",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 5001L,
                lastMessageText = "Instant cached message",
                lastMessageEpochMs = 1_735_000_400_000L,
                unreadCount = 1,
                avatarFileId = avatarFileId,
            )
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[avatarFileId] = avatarFile.absolutePath
                chats.add(cachedChat)
                cachedChatsFlow.value = listOf(cachedChat)
                getChatsGate = gate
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

            composeRule.onNodeWithTag("tg_chat_row_101").assertIsDisplayed()
            composeRule.onNodeWithText("Cached Alice").assertIsDisplayed()
            composeRule.onNodeWithText("Instant cached message").assertIsDisplayed()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.downloadedAvatarPaths[avatarFileId] == avatarFile.absolutePath
            }
            assertTrue(fakeClient.downloadedFileIds.contains(avatarFileId))

            gate.complete(Unit)
            composeRule.waitForIdle()
        } finally {
            avatarFile.delete()
        }
    }

    @Test
    fun longPressMultiSelectMutesArchivesAndDeletesViaConfirmationDialog() {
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
                        chatId = 102L,
                        title = "Bob DM",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 5002L,
                        lastMessageText = "See you soon",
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

        // Long press 101 -> enters multi-select mode and hides FABs
        composeRule.onNodeWithTag("tg_chat_row_101").performTouchInput { longClick() }
        composeRule.onNodeWithTag("inbox_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_archive").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_multiselect_delete").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("fab_search_telegram").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("fab_new_telegram_chat").fetchSemanticsNodes().size)

        // Mute 101
        composeRule.onNodeWithTag("btn_multiselect_mute").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(101L to true), fakeClient.chatMutedCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("inbox_multiselect_bar").fetchSemanticsNodes().size)

        // Long press 101 -> Archive 101
        composeRule.onNodeWithTag("tg_chat_row_101").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_multiselect_archive").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(101L to true), fakeClient.chatArchivedCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_101").fetchSemanticsNodes().size)

        // Long press 102 -> Delete via confirmation dialog
        composeRule.onNodeWithTag("tg_chat_row_102").performTouchInput { longClick() }
        composeRule.onNodeWithTag("btn_multiselect_delete").performClick()
        composeRule.onNodeWithText("Delete selected chats?").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_confirm_multiselect_delete").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(102L), fakeClient.deletedChatIds)
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_row_102").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w320dp-h891dp")
    fun composeFabCreatesNewDmAndInvokesOnOpenChat() {
        val fakeClient = FakeTelegramClient().apply {
            users[5001L] = UserProfile(
                id = 5001L,
                firstName = "Bob",
                lastName = "Contact",
                username = "bob_tg",
                isContact = true,
            )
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

        composeRule.onNodeWithTag("fab_new_telegram_chat").performClick()
        composeRule.onNodeWithText("New Telegram Chat").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("tg_contact_row_5001").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tg_contact_row_5001").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(5001L), fakeClient.createdPrivateChatUserIds)
        assertEquals(1, openedChats.size)
        assertEquals(TelegramChatKind.PRIVATE, openedChats.first().kind)
        assertEquals(5001L, openedChats.first().peerUserId)
    }

    @Test
    @Config(qualifiers = "w320dp-h891dp")
    fun composeFabCreatesNewGroupAndInvokesOnOpenChat() {
        val fakeClient = FakeTelegramClient().apply {
            users[5002L] = UserProfile(
                id = 5002L,
                firstName = "Carol",
                lastName = "Contact",
                username = "carol_tg",
                isContact = true,
            )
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

        composeRule.onNodeWithTag("fab_new_telegram_chat").performClick()
        composeRule.onNodeWithTag("tab_new_tg_group").performClick()
        composeRule.onNodeWithText("New Telegram Group").assertIsDisplayed()
        composeRule.onNodeWithTag("input_tg_group_title").performTextInput("Project Squad")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("tg_group_contact_5002").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tg_group_contact_5002").performClick()
        composeRule.onNodeWithTag("btn_create_tg_group").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(listOf(5002L) to "Project Squad"), fakeClient.createdBasicGroupChats)
        assertEquals(1, openedChats.size)
        assertEquals("Project Squad", openedChats.single().title)
        assertEquals(TelegramChatKind.BASIC_GROUP, openedChats.single().kind)
    }

    @Test
    fun onlineIndicatorShowsOnlyForOnlinePrivateChatsAndUpdatesReactively() {
        val fakeClient = FakeTelegramClient().apply {
            chats.addAll(
                listOf(
                    TelegramChatSummary(
                        chatId = 101L,
                        title = "Alice DM",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 5001L,
                        lastMessageText = "Hey",
                        lastMessageEpochMs = 1_735_000_400_000L,
                    ),
                    TelegramChatSummary(
                        chatId = -201L,
                        title = "Team Group",
                        kind = TelegramChatKind.BASIC_GROUP,
                        peerUserId = null,
                        lastMessageText = "Standup",
                        lastMessageEpochMs = 1_735_000_300_000L,
                    ),
                ),
            )
            setUserOnline(5001L, true)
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

        assertEquals(
            1,
            composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithTag("online_indicator", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(46.dp)
            .assertHeightIsEqualTo(46.dp)

        fakeClient.setUserOnline(5001L, false)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            5001L !in viewModel.uiState.value.onlineUserIds
        }
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun groupMediaRowRendersSenderPrefixMiniThumbnailAndAvoidsDoublePrefixing() {
        val thumbFile = createTempPngFile()
        try {
            val fakeClient = FakeTelegramClient().apply {
                chats.addAll(
                    listOf(
                        TelegramChatSummary(
                            chatId = -301L,
                            title = "Memes Group",
                            kind = TelegramChatKind.SUPERGROUP,
                            lastMessageText = "GIF · Look",
                            lastMessageEpochMs = 1_735_000_500_000L,
                            lastMessageSenderName = "Victor",
                            lastMessageThumbnailPath = thumbFile.absolutePath,
                            lastMessageIsMedia = true,
                        ),
                        TelegramChatSummary(
                            chatId = -302L,
                            title = "Already Prefixed Group",
                            kind = TelegramChatKind.BASIC_GROUP,
                            lastMessageText = "Victor: Already formatted",
                            lastMessageEpochMs = 1_735_000_400_000L,
                            lastMessageSenderName = "Victor",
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

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("inbox_media_thumb_-301", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithText("Victor:", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("GIF · Look", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("inbox_media_thumb_-301", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertWidthIsEqualTo(18.dp)
                .assertHeightIsEqualTo(18.dp)

            composeRule.onNodeWithText("Victor: Already formatted", useUnmergedTree = true)
                .assertIsDisplayed()
            // Exactly 1 standalone "Victor:" (from -301) and 1 "Victor: Already formatted" (from -302)
            assertEquals(
                1,
                composeRule.onAllNodesWithText("Victor:", useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun missingInboxThumbnailDownloadsInBackgroundAndDisplays18DpThumbnail() {
        val thumbFile = createTempPngFile()
        try {
            val thumbFileId = 919
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                chats.add(
                    TelegramChatSummary(
                        chatId = 101L,
                        title = "Alice DM",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 5001L,
                        lastMessageText = "Photo",
                        lastMessageEpochMs = 1_735_000_400_000L,
                        lastMessageThumbnailFileId = thumbFileId,
                        lastMessageThumbnailPath = null,
                        lastMessageIsMedia = true,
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

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.downloadedThumbnailPaths[thumbFileId] == thumbFile.absolutePath &&
                    composeRule.onAllNodesWithTag("inbox_media_thumb_101", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
            }

            assertTrue(fakeClient.downloadedFileIds.contains(thumbFileId))
            composeRule.onNodeWithTag("inbox_media_thumb_101", useUnmergedTree = true)
                .assertIsDisplayed()
                .assertWidthIsEqualTo(18.dp)
                .assertHeightIsEqualTo(18.dp)
            composeRule.onNodeWithText("Photo", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun draftIndicatorRendersInPlaceOfLastMessageSnippet() {
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 101L,
                    title = "Alice DM",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 5001L,
                    lastMessageText = "Old message text",
                    lastMessageEpochMs = 1_735_000_400_000L,
                ),
            )
        }
        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)
        val drafts = mapOf(DraftRepository.telegramKey(101L) to "Unsent TG note")

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramInboxRoute(
                    viewModel = viewModel,
                    drafts = drafts,
                    onOpenChat = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inbox_draft_tg_101", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Draft: Unsent TG note", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Old message text").fetchSemanticsNodes().size)
    }
}
