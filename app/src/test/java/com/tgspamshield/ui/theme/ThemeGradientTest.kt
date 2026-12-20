package com.tgspamshield.ui.theme

import androidx.compose.ui.graphics.Color
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_TEXT_SIZE_SP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeGradientTest {

    private fun appearanceFor(
        theme: AppColorTheme,
        darkTheme: Boolean = true,
        gradientBubblesEnabled: Boolean = false,
    ): ChatAppearanceConfig = ChatAppearanceConfig(
        colorTheme = theme,
        bubbleColors = bubbleColorsFor(theme, darkTheme = darkTheme),
        messageTextSizeSp = DEFAULT_MESSAGE_TEXT_SIZE_SP,
        messageCornerRadiusDp = DEFAULT_MESSAGE_CORNER_DP,
        chatBackgroundPattern = ChatBackgroundPattern.NONE,
        gradientBubblesEnabled = gradientBubblesEnabled,
    )

    @Test
    fun allThemesDefineMultiStopOutgoingAndIncomingGradientsInLightAndDarkModes() {
        for (theme in AppColorTheme.entries) {
            for (dark in listOf(false, true)) {
                val colors = bubbleColorsFor(theme, darkTheme = dark)
                assertTrue(
                    "${theme.name} (dark=$dark) should define >= 2 outgoing gradient stops",
                    colors.outgoingGradientColors.size >= 2,
                )
                assertTrue(
                    "${theme.name} (dark=$dark) should define >= 2 incoming gradient stops",
                    colors.incomingGradientColors.size >= 2,
                )
                assertTrue(
                    "${theme.name} (dark=$dark) incoming and outgoing gradients should differ",
                    colors.incomingGradientColors != colors.outgoingGradientColors,
                )
                assertEquals(theme.isGradientByDefault, colors.isGradientByDefault)
            }
        }
    }

    @Test
    fun curatedGradientPresetsUseExactExpectedColorStops() {
        assertEquals(
            listOf(Color(0xFFE040B0), Color(0xFF9C51E0), Color(0xFF4B84E8)),
            bubbleColorsFor(AppColorTheme.NEON_VAPOR, darkTheme = true).outgoingGradientColors,
        )
        assertEquals(
            listOf(Color(0xFF00B8D9), Color(0xFF5B5BFF), Color(0xFF9D4EDD)),
            bubbleColorsFor(AppColorTheme.CYBER_PULSE, darkTheme = true).outgoingGradientColors,
        )
        assertEquals(
            listOf(Color(0xFFFF6B4A), Color(0xFFE84393), Color(0xFF7C3AED)),
            bubbleColorsFor(AppColorTheme.SUNSET_GLOW, darkTheme = false).outgoingGradientColors,
        )
    }

    @Test
    fun effectiveOutgoingAndIncomingGradientsReturnNullForSolidThemeWhenToggleDisabled() {
        val solidThemes = AppColorTheme.entries.filterNot { it.isGradientByDefault }
        for (theme in solidThemes) {
            assertFalse(theme.isGradientByDefault)
            for (dark in listOf(false, true)) {
                val appearance = appearanceFor(
                    theme = theme,
                    darkTheme = dark,
                    gradientBubblesEnabled = false,
                )
                assertNull(
                    "Expected null outgoing gradient for solid theme ${theme.name} (dark=$dark) when toggle is off",
                    effectiveOutgoingGradient(appearance),
                )
                assertNull(
                    "Expected null incoming gradient for solid theme ${theme.name} (dark=$dark) when toggle is off",
                    effectiveIncomingGradient(appearance),
                )
            }
        }
    }

    @Test
    fun effectiveOutgoingAndIncomingGradientsReturnPalettesForSolidThemesWhenToggleEnabled() {
        val solidThemes = AppColorTheme.entries.filterNot { it.isGradientByDefault }
        for (theme in solidThemes) {
            for (dark in listOf(false, true)) {
                val appearance = appearanceFor(
                    theme = theme,
                    darkTheme = dark,
                    gradientBubblesEnabled = true,
                )
                val outgoing = effectiveOutgoingGradient(appearance)
                val incoming = effectiveIncomingGradient(appearance)
                assertNotNull(outgoing)
                assertNotNull(incoming)
                assertEquals(appearance.bubbleColors.outgoingGradientColors, outgoing)
                assertEquals(appearance.bubbleColors.incomingGradientColors, incoming)
                assertTrue(incoming != outgoing)
            }
        }
    }

    @Test
    fun effectiveOutgoingAndIncomingGradientsAlwaysReturnPalettesForGradientPresetsEvenWhenToggleDisabled() {
        val gradientThemes = listOf(
            AppColorTheme.NEON_VAPOR,
            AppColorTheme.CYBER_PULSE,
            AppColorTheme.SUNSET_GLOW,
        )
        for (theme in gradientThemes) {
            for (dark in listOf(false, true)) {
                val appearance = appearanceFor(
                    theme = theme,
                    darkTheme = dark,
                    gradientBubblesEnabled = false,
                )
                val outgoing = effectiveOutgoingGradient(appearance)
                val incoming = effectiveIncomingGradient(appearance)
                assertNotNull("Gradient theme ${theme.name} must always return outgoing gradient", outgoing)
                assertNotNull("Gradient theme ${theme.name} must always return incoming gradient", incoming)
                assertEquals(appearance.bubbleColors.outgoingGradientColors, outgoing)
                assertEquals(appearance.bubbleColors.incomingGradientColors, incoming)
            }
        }
    }
}
