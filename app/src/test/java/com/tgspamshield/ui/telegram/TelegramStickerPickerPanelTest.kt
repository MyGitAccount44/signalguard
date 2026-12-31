package com.tgspamshield.ui.telegram

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.fakes.FakeTelegramClient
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
class TelegramStickerPickerPanelTest {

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
    fun switchingTabsShowsStickersLoadsPacksSwitchesPackAndSendsSticker() {
        val recentSticker = TelegramStickerItem(
            stickerFileId = 101,
            thumbnailFileId = 1001,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "😂",
            format = TelegramStickerFormat.WEBP,
            setId = 1L,
        )
        val pepeSticker1 = TelegramStickerItem(
            stickerFileId = 201,
            thumbnailFileId = 2001,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "🐸",
            format = TelegramStickerFormat.WEBP,
            setId = 2L,
        )
        val pepeSticker2 = TelegramStickerItem(
            stickerFileId = 202,
            thumbnailFileId = 2002,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "☕",
            format = TelegramStickerFormat.TGS,
            setId = 2L,
        )
        val pack = TelegramStickerPackSummary(
            setId = 2L,
            title = "pepefrog",
            name = "pepefrog",
            thumbnailFileId = 2000,
            thumbnailLocalPath = null,
            coverStickerFileId = 2001,
            coverLocalPath = null,
        )

        var loadCalls = 0
        val selectedPackIds = mutableListOf<Long>()
        val sentStickers = mutableListOf<TelegramStickerItem>()
        val appendedEmojis = mutableListOf<String>()
        var closed = false

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramEmojiStickerPickerDrawer(
                    recentStickers = listOf(recentSticker),
                    installedStickerPacks = listOf(pack),
                    loadedStickerSets = mapOf(2L to listOf(pepeSticker1, pepeSticker2)),
                    downloadedPaths = emptyMap(),
                    isLoadingStickers = false,
                    onAppendEmoji = { appendedEmojis.add(it) },
                    onLoadStickerPacks = { loadCalls++ },
                    onSelectStickerPack = { selectedPackIds.add(it) },
                    onSendSticker = { sentStickers.add(it) },
                    onClose = { closed = true },
                )
            }
        }

        // Starts on Emoji tab with quick emoji grid
        composeRule.onNodeWithTag("tab_picker_emoji").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_picker_stickers").assertIsDisplayed()
        composeRule.onNodeWithTag("composer_emoji_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("composer_emoji_🔥").performClick()
        assertEquals(listOf("🔥"), appendedEmojis)

        // Switch to Stickers tab
        composeRule.onNodeWithTag("tab_picker_stickers").performClick()
        composeRule.waitForIdle()

        assertEquals(1, loadCalls)
        composeRule.onNodeWithTag("sticker_picker_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_pack_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_pack_tab_recent").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_pack_tab_2").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_section_title").assertTextEquals("Recently Used")
        composeRule.onNodeWithTag("sticker_item_101").assertIsDisplayed()

        // Switch to pepefrog pack
        composeRule.onNodeWithTag("sticker_pack_tab_2").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(2L), selectedPackIds)
        composeRule.onNodeWithTag("sticker_section_title").assertTextEquals("pepefrog")
        composeRule.onNodeWithTag("sticker_item_201").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_item_202").assertIsDisplayed()

        // Tap sticker to send
        composeRule.onNodeWithTag("sticker_item_201").performClick()
        assertEquals(listOf(pepeSticker1), sentStickers)

        // Close button
        composeRule.onNodeWithTag("btn_close_emoji_sticker_picker").performClick()
        assertTrue(closed)
    }

    @Test
    fun emptyStateShownWhenNoRecentStickersAndNoInstalledPacks() {
        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramStickerPickerPanel(
                    recentStickers = emptyList(),
                    installedStickerPacks = emptyList(),
                    loadedStickerSets = emptyMap(),
                    downloadedPaths = emptyMap(),
                    isLoadingStickers = false,
                    onLoadStickerPacks = {},
                    onSelectStickerPack = {},
                    onSendSticker = {},
                )
            }
        }

        composeRule.onNodeWithTag("sticker_picker_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_picker_empty").assertIsDisplayed()
        composeRule.onNodeWithText("No sticker packs installed on your Telegram account yet")
            .assertIsDisplayed()
    }

    @Test
    fun chatScreenEmojiButtonOpensDrawerSendsStickerAndBackClosesDrawerBeforeExiting() {
        val fakeClient = FakeTelegramClient().apply {
            val packSticker = TelegramStickerItem(
                stickerFileId = 505,
                thumbnailFileId = 5005,
                localPath = null,
                thumbnailLocalPath = null,
                emoji = "🎉",
                format = TelegramStickerFormat.WEBP,
                setId = 99L,
            )
            recentStickers.add(packSticker)
            installedStickerPacks.add(
                TelegramStickerPackSummary(
                    setId = 99L,
                    title = "PartyPack",
                    name = "partypack",
                    thumbnailFileId = null,
                    thumbnailLocalPath = null,
                    coverStickerFileId = 5005,
                    coverLocalPath = null,
                ),
            )
            stickerSetsById[99L] = installedStickerPacks[0].copy(stickers = listOf(packSticker))
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 777L,
            title = "Sticker Friend",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 777L,
        )

        val owner = object : androidx.activity.OnBackPressedDispatcherOwner {
            private val registry = LifecycleRegistry(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
            override val lifecycle: Lifecycle get() = registry
            override val onBackPressedDispatcher = OnBackPressedDispatcher {}
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides owner) {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }
        }

        // Open Emoji/Sticker drawer
        composeRule.onNodeWithTag("btn_composer_emoji").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("emoji_sticker_picker_drawer").assertIsDisplayed()

        // Switch to Stickers tab, tap sticker
        composeRule.onNodeWithTag("tab_picker_stickers").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sticker_picker_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("sticker_item_505").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, fakeClient.sentStickers.size)
        assertEquals(505, fakeClient.sentStickers[0].stickerFileId)

        // Back closes the drawer
        composeRule.runOnUiThread {
            owner.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("emoji_sticker_picker_drawer").assertCountEquals(0)
    }
}
