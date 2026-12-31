package com.tgspamshield.ui.settings

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper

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
                gradientBubblesEnabled = settings.gradientBubblesEnabled,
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
                gradientBubblesEnabled = settings.gradientBubblesEnabled,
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
                gradientBubblesEnabled = settings.gradientBubblesEnabled,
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

    @Test
    fun gradientThemePresetsAppearRightAfterMidnightCyberInCarouselAndSelectUpdatesRepository() {
        assertEquals(
            listOf(
                AppColorTheme.MIDNIGHT_CYBER,
                AppColorTheme.NEON_VAPOR,
                AppColorTheme.CYBER_PULSE,
                AppColorTheme.SUNSET_GLOW,
            ),
            CarouselThemeOrder.take(4),
        )
        assertEquals(AppColorTheme.entries.toSet(), CarouselThemeOrder.toSet())
        assertEquals(AppColorTheme.entries.size, CarouselThemeOrder.size)

        val viewModel = AppearanceSettingsViewModel(settingsRepository)

        composeRule.setContent {
            val settings by settingsRepository.settings.collectAsState()
            TgSpamShieldTheme(
                colorTheme = settings.colorTheme,
                themeMode = settings.themeMode,
                messageTextSizeSp = settings.messageTextSizeSp,
                messageCornerRadiusDp = settings.messageCornerRadiusDp,
                chatBackgroundPattern = settings.chatBackgroundPattern,
                gradientBubblesEnabled = settings.gradientBubblesEnabled,
            ) {
                AppearanceSettingsRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        val gradientThemes = listOf(
            AppColorTheme.NEON_VAPOR,
            AppColorTheme.CYBER_PULSE,
            AppColorTheme.SUNSET_GLOW,
        )

        // Signature gradient themes sit near the front so they are rendered immediately after MIDNIGHT_CYBER
        composeRule.onNodeWithTag("color_theme_carousel").performScrollTo()
        composeRule.onNodeWithTag("theme_card_${AppColorTheme.MIDNIGHT_CYBER.name}").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_card_${AppColorTheme.NEON_VAPOR.name}").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_card_${AppColorTheme.CYBER_PULSE.name}").assertIsDisplayed()

        for (theme in gradientThemes) {
            composeRule.onNodeWithTag("color_theme_carousel")
                .performScrollTo()
                .performScrollToNode(hasTestTag("theme_card_${theme.name}"))
            composeRule.onNodeWithTag("theme_card_${theme.name}")
                .assertIsDisplayed()
                .performClick()

            assertEquals(theme, settingsRepository.settings.value.colorTheme)
            composeRule.onNodeWithTag(
                "theme_card_check_${theme.name}",
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNodeWithTag(
                "theme_card_incoming_pill_${theme.name}",
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNodeWithTag(
                "theme_card_outgoing_pill_${theme.name}",
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNodeWithText("Always active on ${theme.displayName}")
                .performScrollTo()
                .assertIsDisplayed()
        }

        composeRule.onNodeWithTag("live_preview_incoming_bubble")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("live_preview_outgoing_bubble")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun gradientBubblesToggleSwitchUpdatesSettingsRepositoryAndLivePreview() {
        val viewModel = AppearanceSettingsViewModel(settingsRepository)

        composeRule.setContent {
            val settings by settingsRepository.settings.collectAsState()
            TgSpamShieldTheme(
                colorTheme = settings.colorTheme,
                themeMode = settings.themeMode,
                messageTextSizeSp = settings.messageTextSizeSp,
                messageCornerRadiusDp = settings.messageCornerRadiusDp,
                chatBackgroundPattern = settings.chatBackgroundPattern,
                gradientBubblesEnabled = settings.gradientBubblesEnabled,
            ) {
                AppearanceSettingsRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertFalse(settingsRepository.settings.value.gradientBubblesEnabled)
        composeRule.onNodeWithText("Gradient Bubbles").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Apply multi-stop gradient to all chat bubbles")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("switch_gradient_bubbles")
            .performScrollTo()
            .assertIsOff()
            .performClick()

        assertTrue(settingsRepository.settings.value.gradientBubblesEnabled)
        composeRule.onNodeWithTag("switch_gradient_bubbles").assertIsOn()
        composeRule.onNodeWithTag("live_preview_incoming_bubble")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("live_preview_outgoing_bubble")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("switch_gradient_bubbles")
            .performScrollTo()
            .performClick()

        assertFalse(settingsRepository.settings.value.gradientBubblesEnabled)
        composeRule.onNodeWithTag("switch_gradient_bubbles").assertIsOff()
    }

    @Test
    fun newWallpaperChipsSelectAndCustomPhotoCopiesBytesAndUpdatesRepository() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourceFile = File.createTempFile("wallpaper_src_", ".jpg")
        FileOutputStream(sourceFile).use { out ->
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            bmp.recycle()
        }
        val expectedBytes = sourceFile.readBytes()
        val authority = "com.tgspamshield.test.wallpaper"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor? = null

            override fun getType(uri: Uri): String = "image/jpeg"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.apply {
            attachInfo(context, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val pickedUri = Uri.parse("content://$authority/photo/1")

        try {
            val viewModel = AppearanceSettingsViewModel(settingsRepository)
            composeRule.setContent {
                val settings by settingsRepository.settings.collectAsState()
                TgSpamShieldTheme(
                    colorTheme = settings.colorTheme,
                    themeMode = settings.themeMode,
                    messageTextSizeSp = settings.messageTextSizeSp,
                    messageCornerRadiusDp = settings.messageCornerRadiusDp,
                    chatBackgroundPattern = settings.chatBackgroundPattern,
                    customWallpaperPath = settings.customWallpaperPath,
                    gradientBubblesEnabled = settings.gradientBubblesEnabled,
                ) {
                    AppearanceSettingsRoute(
                        viewModel = viewModel,
                        onBack = {},
                        onPickCustomWallpaperOverride = { onPicked -> onPicked(pickedUri) },
                    )
                }
            }

            composeRule.onNodeWithTag("section_chat_wallpaper").performScrollTo()
            for (pattern in listOf(
                ChatBackgroundPattern.STARFIELD,
                ChatBackgroundPattern.HEX_MESH,
                ChatBackgroundPattern.AURORA,
                ChatBackgroundPattern.TOPOGRAPHY,
            )) {
                composeRule.onNodeWithTag("wallpaper_chip_${pattern.name}")
                    .performScrollTo()
                    .assertIsDisplayed()
                    .performClick()
                assertEquals(pattern, settingsRepository.settings.value.chatBackgroundPattern)
            }

            composeRule.onNodeWithTag("wallpaper_chip_${ChatBackgroundPattern.CUSTOM_PHOTO.name}")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("btn_pick_custom_wallpaper")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                ShadowLooper.idleMainLooper()
                settingsRepository.settings.value.customWallpaperPath.isNotBlank() &&
                    settingsRepository.settings.value.chatBackgroundPattern == ChatBackgroundPattern.CUSTOM_PHOTO
            }

            val savedPath = settingsRepository.settings.value.customWallpaperPath
            val savedFile = File(savedPath)
            assertTrue(savedFile.exists())
            assertEquals("custom_wallpaper.jpg", savedFile.name)
            assertEquals("wallpapers", savedFile.parentFile?.name)
            assertArrayEquals(expectedBytes, savedFile.readBytes())

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("chat_wallpaper_custom_photo", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            sourceFile.delete()
            File(context.filesDir, "wallpapers").deleteRecursively()
        }
    }
}
