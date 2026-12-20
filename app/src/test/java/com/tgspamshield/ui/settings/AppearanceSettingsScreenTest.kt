package com.tgspamshield.ui.settings

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppearanceSettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var settingsRepository: InMemorySettingsRepository

    @Before
    fun setUp() {
        settingsRepository = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
    }

    @Test
    fun livePreviewCardRendersSampleMessagesAndReadouts() {
        val viewModel = AppearanceSettingsViewModel(settingsRepository)

        composeRule.setContent {
            val settings by settingsRepository.settings.collectAsState()
            TgSpamShieldTheme(
                colorTheme = settings.colorTheme,
                themeMode = settings.themeMode,
                messageTextSizeSp = settings.messageTextSizeSp,
                messageCornerRadiusDp = settings.messageCornerRadiusDp,
                chatBackgroundPattern = settings.chatBackgroundPattern,
            ) {
                AppearanceSettingsRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Appearance & Themes").assertIsDisplayed()
        composeRule.onNodeWithTag("live_chat_preview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Good morning! 👋").assertIsDisplayed()
        composeRule.onNodeWithText("Do you know what time it is?").assertIsDisplayed()
        composeRule.onNodeWithText("It's morning in Tokyo 😎").assertIsDisplayed()
        composeRule.onNodeWithTag("preview_receipt_read", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("text_message_text_size").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("15 sp").assertIsDisplayed()
        composeRule.onNodeWithTag("text_message_corner_radius").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("18 dp").assertIsDisplayed()
    }

    @Test
    fun tappingColorThemeCardUpdatesSettingsRepository() {
        val viewModel = AppearanceSettingsViewModel(settingsRepository)

        composeRule.setContent {
            val settings by settingsRepository.settings.collectAsState()
            TgSpamShieldTheme(
                colorTheme = settings.colorTheme,
                themeMode = settings.themeMode,
                messageTextSizeSp = settings.messageTextSizeSp,
                messageCornerRadiusDp = settings.messageCornerRadiusDp,
                chatBackgroundPattern = settings.chatBackgroundPattern,
            ) {
                AppearanceSettingsRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertEquals(AppColorTheme.MIDNIGHT_CYBER, settingsRepository.settings.value.colorTheme)

        composeRule.onNodeWithTag("color_theme_carousel")
            .performScrollTo()
            .performScrollToNode(hasTestTag("theme_card_${AppColorTheme.CLASSIC_TELEGRAM.name}"))
        composeRule.onNodeWithTag("theme_card_${AppColorTheme.CLASSIC_TELEGRAM.name}")
            .performClick()

        assertEquals(AppColorTheme.CLASSIC_TELEGRAM, settingsRepository.settings.value.colorTheme)
        composeRule.onNodeWithTag(
            "theme_card_check_${AppColorTheme.CLASSIC_TELEGRAM.name}",
            useUnmergedTree = true,
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("color_theme_carousel")
            .performScrollToNode(hasTestTag("theme_card_${AppColorTheme.AMOLED_BLACK.name}"))
        composeRule.onNodeWithTag("theme_card_${AppColorTheme.AMOLED_BLACK.name}")
            .performClick()

        assertEquals(AppColorTheme.AMOLED_BLACK, settingsRepository.settings.value.colorTheme)
        composeRule.onNodeWithTag(
            "theme_card_check_${AppColorTheme.AMOLED_BLACK.name}",
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    fun tappingDisplayModeAndWallpaperChipsUpdateSettingsRepositoryAndBackInvokesCallback() {
        val viewModel = AppearanceSettingsViewModel(settingsRepository)
        var backClicked = false

        composeRule.setContent {
            val settings by settingsRepository.settings.collectAsState()
            TgSpamShieldTheme(
                colorTheme = settings.colorTheme,
                themeMode = settings.themeMode,
                messageTextSizeSp = settings.messageTextSizeSp,
                messageCornerRadiusDp = settings.messageCornerRadiusDp,
                chatBackgroundPattern = settings.chatBackgroundPattern,
            ) {
                AppearanceSettingsRoute(
                    viewModel = viewModel,
                    onBack = { backClicked = true },
                )
            }
        }

        assertEquals(ThemeMode.SYSTEM, settingsRepository.settings.value.themeMode)
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        assertEquals(ThemeMode.DARK, settingsRepository.settings.value.themeMode)

        composeRule.onNodeWithText("Light").performScrollTo().performClick()
        assertEquals(ThemeMode.LIGHT, settingsRepository.settings.value.themeMode)

        assertEquals(ChatBackgroundPattern.NONE, settingsRepository.settings.value.chatBackgroundPattern)
        composeRule.onNodeWithTag("section_chat_wallpaper").performScrollTo()
        composeRule.onNodeWithText("Cyber Grid").performScrollTo().performClick()
        assertEquals(
            ChatBackgroundPattern.CYBER_GRID,
            settingsRepository.settings.value.chatBackgroundPattern,
        )

        composeRule.onNodeWithText("Doodles").performScrollTo().performClick()
        assertEquals(
            ChatBackgroundPattern.TELEGRAM_DOODLES,
            settingsRepository.settings.value.chatBackgroundPattern,
        )

        composeRule.onNodeWithTag("appearance_back_button").performClick()
        assertTrue(backClicked)
    }
}
