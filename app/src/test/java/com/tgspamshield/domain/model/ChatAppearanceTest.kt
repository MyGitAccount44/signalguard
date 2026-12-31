package com.tgspamshield.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAppearanceTest {

    @Test
    fun appColorThemeFromNameParsesValidAndDefaultsOnInvalid() {
        for (theme in AppColorTheme.entries) {
            assertEquals(theme, AppColorTheme.fromName(theme.name))
            assertEquals(theme, AppColorTheme.fromName("  ${theme.name.lowercase()}  "))
        }
        assertEquals(AppColorTheme.MIDNIGHT_CYBER, AppColorTheme.fromName(null))
        assertEquals(AppColorTheme.MIDNIGHT_CYBER, AppColorTheme.fromName(""))
        assertEquals(AppColorTheme.MIDNIGHT_CYBER, AppColorTheme.fromName("   "))
        assertEquals(AppColorTheme.MIDNIGHT_CYBER, AppColorTheme.fromName("UNKNOWN_THEME"))
    }

    @Test
    fun appColorThemeDisplayNamesMatchSpec() {
        assertEquals("Midnight Cyber", AppColorTheme.MIDNIGHT_CYBER.displayName)
        assertEquals("Classic Blue", AppColorTheme.CLASSIC_TELEGRAM.displayName)
        assertEquals("Sunset Violet", AppColorTheme.SUNSET_VIOLET.displayName)
        assertEquals("Emerald", AppColorTheme.EMERALD_MATRIX.displayName)
        assertEquals("Amber Gold", AppColorTheme.AMBER_GOLD.displayName)
        assertEquals("AMOLED Black", AppColorTheme.AMOLED_BLACK.displayName)
        assertEquals("Daylight", AppColorTheme.DAYLIGHT_BLUE.displayName)
        assertEquals("Neon Vapor", AppColorTheme.NEON_VAPOR.displayName)
        assertEquals("Cyber Pulse", AppColorTheme.CYBER_PULSE.displayName)
        assertEquals("Sunset Glow", AppColorTheme.SUNSET_GLOW.displayName)
    }

    @Test
    fun appColorThemeIsGradientByDefaultOnlyForCuratedGradientPresets() {
        val gradientThemes = setOf(
            AppColorTheme.NEON_VAPOR,
            AppColorTheme.CYBER_PULSE,
            AppColorTheme.SUNSET_GLOW,
        )
        for (theme in AppColorTheme.entries) {
            if (theme in gradientThemes) {
                assertTrue("${theme.name} should be gradient by default", theme.isGradientByDefault)
            } else {
                assertFalse("${theme.name} should not be gradient by default", theme.isGradientByDefault)
            }
        }
    }

    @Test
    fun themeModeFromNameParsesValidAndDefaultsOnInvalid() {
        for (mode in ThemeMode.entries) {
            assertEquals(mode, ThemeMode.fromName(mode.name))
            assertEquals(mode, ThemeMode.fromName("  ${mode.name.lowercase()}  "))
        }
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName(""))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("   "))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("HIGH_CONTRAST"))
        assertEquals("System", ThemeMode.SYSTEM.displayName)
        assertEquals("Dark", ThemeMode.DARK.displayName)
        assertEquals("Light", ThemeMode.LIGHT.displayName)
    }

    @Test
    fun chatBackgroundPatternFromNameParsesValidAndDefaultsOnInvalid() {
        for (pattern in ChatBackgroundPattern.entries) {
            assertEquals(pattern, ChatBackgroundPattern.fromName(pattern.name))
            assertEquals(pattern, ChatBackgroundPattern.fromName("  ${pattern.name.lowercase()}  "))
        }
        assertEquals(ChatBackgroundPattern.NONE, ChatBackgroundPattern.fromName(null))
        assertEquals(ChatBackgroundPattern.NONE, ChatBackgroundPattern.fromName(""))
        assertEquals(ChatBackgroundPattern.NONE, ChatBackgroundPattern.fromName("   "))
        assertEquals(ChatBackgroundPattern.NONE, ChatBackgroundPattern.fromName("STRIPES"))
        assertEquals("None", ChatBackgroundPattern.NONE.displayName)
        assertEquals("Dots", ChatBackgroundPattern.SUBTLE_DOTS.displayName)
        assertEquals("Cyber Grid", ChatBackgroundPattern.CYBER_GRID.displayName)
        assertEquals("Doodles", ChatBackgroundPattern.TELEGRAM_DOODLES.displayName)
        assertEquals("Starfield", ChatBackgroundPattern.STARFIELD.displayName)
        assertEquals("Hex Mesh", ChatBackgroundPattern.HEX_MESH.displayName)
        assertEquals("Aurora", ChatBackgroundPattern.AURORA.displayName)
        assertEquals("Topography", ChatBackgroundPattern.TOPOGRAPHY.displayName)
        assertEquals("Custom Photo", ChatBackgroundPattern.CUSTOM_PHOTO.displayName)
    }

    @Test
    fun clampingHelpersEnforceBounds() {
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, clampMessageTextSizeSp(-5))
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, clampMessageTextSizeSp(11))
        assertEquals(MIN_MESSAGE_TEXT_SIZE_SP, clampMessageTextSizeSp(12))
        assertEquals(16, clampMessageTextSizeSp(16))
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, clampMessageTextSizeSp(22))
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, clampMessageTextSizeSp(23))
        assertEquals(MAX_MESSAGE_TEXT_SIZE_SP, clampMessageTextSizeSp(100))

        assertEquals(MIN_MESSAGE_CORNER_DP, clampMessageCornerRadiusDp(0))
        assertEquals(MIN_MESSAGE_CORNER_DP, clampMessageCornerRadiusDp(3))
        assertEquals(MIN_MESSAGE_CORNER_DP, clampMessageCornerRadiusDp(4))
        assertEquals(14, clampMessageCornerRadiusDp(14))
        assertEquals(MAX_MESSAGE_CORNER_DP, clampMessageCornerRadiusDp(22))
        assertEquals(MAX_MESSAGE_CORNER_DP, clampMessageCornerRadiusDp(23))
        assertEquals(MAX_MESSAGE_CORNER_DP, clampMessageCornerRadiusDp(99))
    }

    @Test
    fun shieldSettingsDefaultsMatchChatAppearanceSpec() {
        val defaults = ShieldSettings()
        assertEquals(AppColorTheme.MIDNIGHT_CYBER, defaults.colorTheme)
        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertEquals(DEFAULT_MESSAGE_TEXT_SIZE_SP, defaults.messageTextSizeSp)
        assertEquals(15, defaults.messageTextSizeSp)
        assertEquals(DEFAULT_MESSAGE_CORNER_DP, defaults.messageCornerRadiusDp)
        assertEquals(18, defaults.messageCornerRadiusDp)
        assertEquals(ChatBackgroundPattern.NONE, defaults.chatBackgroundPattern)
        assertEquals("", defaults.customWallpaperPath)
        assertFalse(defaults.gradientBubblesEnabled)
    }
}
