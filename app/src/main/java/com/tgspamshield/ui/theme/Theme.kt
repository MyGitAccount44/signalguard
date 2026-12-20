package com.tgspamshield.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.domain.model.clampMessageCornerRadiusDp
import com.tgspamshield.domain.model.clampMessageTextSizeSp

val TelegramAccentColor = Color(0xFF38BDF8)
val SmsAccentColor = Color(0xFF10B981)

data class ChatBubbleColors(
    val outgoingContainer: Color,
    val outgoingContent: Color,
    val incomingContainer: Color,
    val incomingContent: Color,
    val wallpaperBase: Color,
    val patternTint: Color,
    val accent: Color,
)

data class ChatAppearanceConfig(
    val colorTheme: AppColorTheme,
    val bubbleColors: ChatBubbleColors,
    val messageTextSizeSp: Int,
    val messageCornerRadiusDp: Int,
    val chatBackgroundPattern: ChatBackgroundPattern,
)

private fun defaultChatAppearanceConfig(): ChatAppearanceConfig = ChatAppearanceConfig(
    colorTheme = AppColorTheme.MIDNIGHT_CYBER,
    bubbleColors = bubbleColorsFor(AppColorTheme.MIDNIGHT_CYBER, darkTheme = true),
    messageTextSizeSp = DEFAULT_MESSAGE_TEXT_SIZE_SP,
    messageCornerRadiusDp = DEFAULT_MESSAGE_CORNER_DP,
    chatBackgroundPattern = ChatBackgroundPattern.NONE,
)

val LocalChatAppearance = staticCompositionLocalOf { defaultChatAppearanceConfig() }

// --- 1. MIDNIGHT_CYBER ---

private val MidnightCyberLightScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = Color(0xFF059669),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF8FAFC),
    onSurface = Color(0xFF0F172A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    surfaceContainerHighest = Color(0xFFCBD5E1),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFCBD5E1),
)

private val MidnightCyberDarkScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF10B981),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFD1FAE5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0B1120),
    onSurface = Color(0xFFF1F5F9),
    surfaceContainerLowest = Color(0xFF070B16),
    surfaceContainerLow = Color(0xFF0F172A),
    surfaceContainer = Color(0xFF111C2E),
    surfaceContainerHigh = Color(0xFF17253B),
    surfaceContainerHighest = Color(0xFF1E293B),
    surfaceVariant = Color(0xFF17253B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF1E293B),
)

private val MidnightCyberLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFE0F2FE),
    outgoingContent = Color(0xFF0C4A6E),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF0F172A),
    wallpaperBase = Color(0xFFF1F5F9),
    patternTint = Color(0xFF0284C7),
    accent = Color(0xFF0284C7),
)

private val MidnightCyberDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF0C4A6E),
    outgoingContent = Color(0xFFE0F2FE),
    incomingContainer = Color(0xFF17253B),
    incomingContent = Color(0xFFF1F5F9),
    wallpaperBase = Color(0xFF0B1120),
    patternTint = Color(0xFF38BDF8),
    accent = Color(0xFF38BDF8),
)

// --- 2. CLASSIC_TELEGRAM ---

private val ClassicTelegramLightScheme = lightColorScheme(
    primary = Color(0xFF0088CC),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD2ECFE),
    onPrimaryContainer = Color(0xFF062E47),
    secondary = Color(0xFF4A657A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFECF5),
    onSecondaryContainer = Color(0xFF0D2233),
    tertiary = Color(0xFF1B8A5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD3F4E2),
    onTertiaryContainer = Color(0xFF063B24),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF4F8FB),
    onBackground = Color(0xFF0F1D2A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F1D2A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAFC),
    surfaceContainer = Color(0xFFEEF3F8),
    surfaceContainerHigh = Color(0xFFE3EBF3),
    surfaceContainerHighest = Color(0xFFD5E1EC),
    surfaceVariant = Color(0xFFE3EBF3),
    onSurfaceVariant = Color(0xFF485E73),
    outline = Color(0xFF8CA0B3),
    outlineVariant = Color(0xFFCAD7E3),
)

private val ClassicTelegramDarkScheme = darkColorScheme(
    primary = Color(0xFF5EB5F7),
    onPrimary = Color(0xFF042740),
    primaryContainer = Color(0xFF2B5278),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF8CA8C2),
    onSecondary = Color(0xFF0C1D2B),
    secondaryContainer = Color(0xFF1F2D3D),
    onSecondaryContainer = Color(0xFFE1ECF5),
    tertiary = Color(0xFF4CD49A),
    onTertiary = Color(0xFF032E1C),
    tertiaryContainer = Color(0xFF145238),
    onTertiaryContainer = Color(0xFFD3F4E2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1621),
    onBackground = Color(0xFFF5F7FA),
    surface = Color(0xFF17212B),
    onSurface = Color(0xFFF5F7FA),
    surfaceContainerLowest = Color(0xFF0A1018),
    surfaceContainerLow = Color(0xFF131C26),
    surfaceContainer = Color(0xFF182533),
    surfaceContainerHigh = Color(0xFF203040),
    surfaceContainerHighest = Color(0xFF293B4D),
    surfaceVariant = Color(0xFF203040),
    onSurfaceVariant = Color(0xFF92A5B8),
    outline = Color(0xFF4B6075),
    outlineVariant = Color(0xFF22303F),
)

private val ClassicTelegramLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFD2ECFE),
    outgoingContent = Color(0xFF062E47),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF0F1D2A),
    wallpaperBase = Color(0xFFECF2F8),
    patternTint = Color(0xFF0088CC),
    accent = Color(0xFF0088CC),
)

private val ClassicTelegramDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF2B5278),
    outgoingContent = Color(0xFFFFFFFF),
    incomingContainer = Color(0xFF182533),
    incomingContent = Color(0xFFF5F7FA),
    wallpaperBase = Color(0xFF0E1621),
    patternTint = Color(0xFF5EB5F7),
    accent = Color(0xFF5EB5F7),
)

// --- 3. SUNSET_VIOLET ---

private val SunsetVioletLightScheme = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF3B0764),
    secondary = Color(0xFFDB2777),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFCE7F3),
    onSecondaryContainer = Color(0xFF500724),
    tertiary = Color(0xFF0D9488),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF042F2E),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1E1630),
    surface = Color(0xFFFAF8FF),
    onSurface = Color(0xFF1E1630),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF3EFFB),
    surfaceContainerHigh = Color(0xFFE9E2F6),
    surfaceContainerHighest = Color(0xFFDDD4EE),
    surfaceVariant = Color(0xFFE9E2F6),
    onSurfaceVariant = Color(0xFF574B70),
    outline = Color(0xFF968AB0),
    outlineVariant = Color(0xFFD5CCE6),
)

private val SunsetVioletDarkScheme = darkColorScheme(
    primary = Color(0xFFC084FC),
    onPrimary = Color(0xFF2E0854),
    primaryContainer = Color(0xFF581C87),
    onPrimaryContainer = Color(0xFFF5E8FF),
    secondary = Color(0xFFF472B6),
    onSecondary = Color(0xFF4A0724),
    secondaryContainer = Color(0xFF831843),
    onSecondaryContainer = Color(0xFFFCE7F3),
    tertiary = Color(0xFF2DD4BF),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = Color(0xFFCCFBF1),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF110D1B),
    onBackground = Color(0xFFF3EFFA),
    surface = Color(0xFF110D1B),
    onSurface = Color(0xFFF3EFFA),
    surfaceContainerLowest = Color(0xFF0B0812),
    surfaceContainerLow = Color(0xFF161124),
    surfaceContainer = Color(0xFF1C162E),
    surfaceContainerHigh = Color(0xFF241C3B),
    surfaceContainerHighest = Color(0xFF2E244A),
    surfaceVariant = Color(0xFF241C3B),
    onSurfaceVariant = Color(0xFFAEA1C9),
    outline = Color(0xFF5C4E7A),
    outlineVariant = Color(0xFF2B2242),
)

private val SunsetVioletLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFEDE9FE),
    outgoingContent = Color(0xFF3B0764),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF1E1630),
    wallpaperBase = Color(0xFFF3EFFB),
    patternTint = Color(0xFF7C3AED),
    accent = Color(0xFF7C3AED),
)

private val SunsetVioletDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF581C87),
    outgoingContent = Color(0xFFF5E8FF),
    incomingContainer = Color(0xFF241C3B),
    incomingContent = Color(0xFFF3EFFA),
    wallpaperBase = Color(0xFF110D1B),
    patternTint = Color(0xFFC084FC),
    accent = Color(0xFFC084FC),
)

// --- 4. EMERALD_MATRIX ---

private val EmeraldMatrixLightScheme = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF0D9488),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF042F2E),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE0F2FE),
    onTertiaryContainer = Color(0xFF0C4A6E),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF4FBF7),
    onBackground = Color(0xFF0B2219),
    surface = Color(0xFFF4FBF7),
    onSurface = Color(0xFF0B2219),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFECF6F0),
    surfaceContainerHigh = Color(0xFFDFEFE6),
    surfaceContainerHighest = Color(0xFFCDE6D8),
    surfaceVariant = Color(0xFFDFEFE6),
    onSurfaceVariant = Color(0xFF3E5E50),
    outline = Color(0xFF7FA393),
    outlineVariant = Color(0xFFC2DDD0),
)

private val EmeraldMatrixDarkScheme = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color(0xFFECFDF5),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF115E59),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF082F49),
    tertiaryContainer = Color(0xFF0C4A6E),
    onTertiaryContainer = Color(0xFFE0F2FE),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF07130F),
    onBackground = Color(0xFFE6F7F0),
    surface = Color(0xFF07130F),
    onSurface = Color(0xFFE6F7F0),
    surfaceContainerLowest = Color(0xFF040C09),
    surfaceContainerLow = Color(0xFF0A1A14),
    surfaceContainer = Color(0xFF0E211A),
    surfaceContainerHigh = Color(0xFF132B23),
    surfaceContainerHighest = Color(0xFF19362C),
    surfaceVariant = Color(0xFF132B23),
    onSurfaceVariant = Color(0xFF8AB5A2),
    outline = Color(0xFF3D6656),
    outlineVariant = Color(0xFF1A382E),
)

private val EmeraldMatrixLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFD1FAE5),
    outgoingContent = Color(0xFF064E3B),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF0B2219),
    wallpaperBase = Color(0xFFECF6F0),
    patternTint = Color(0xFF059669),
    accent = Color(0xFF059669),
)

private val EmeraldMatrixDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF065F46),
    outgoingContent = Color(0xFFECFDF5),
    incomingContainer = Color(0xFF132B23),
    incomingContent = Color(0xFFE6F7F0),
    wallpaperBase = Color(0xFF07130F),
    patternTint = Color(0xFF34D399),
    accent = Color(0xFF34D399),
)

// --- 5. AMBER_GOLD ---

private val AmberGoldLightScheme = lightColorScheme(
    primary = Color(0xFFB45309),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF451A03),
    secondary = Color(0xFF9A3412),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFEDD5),
    onSecondaryContainer = Color(0xFF431407),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF042F2E),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFFFDF7),
    onBackground = Color(0xFF1F160A),
    surface = Color(0xFFFFFDF7),
    onSurface = Color(0xFF1F160A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF7F2E6),
    surfaceContainerHigh = Color(0xFFEFE7D6),
    surfaceContainerHighest = Color(0xFFE3D8C1),
    surfaceVariant = Color(0xFFEFE7D6),
    onSurfaceVariant = Color(0xFF63533D),
    outline = Color(0xFFA69378),
    outlineVariant = Color(0xFFDDD2BE),
)

private val AmberGoldDarkScheme = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF3B2300),
    primaryContainer = Color(0xFF78350F),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFFFB923C),
    onSecondary = Color(0xFF431407),
    secondaryContainer = Color(0xFF7C2D12),
    onSecondaryContainer = Color(0xFFFFEDD5),
    tertiary = Color(0xFF2DD4BF),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = Color(0xFFCCFBF1),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF141009),
    onBackground = Color(0xFFFAF3E6),
    surface = Color(0xFF141009),
    onSurface = Color(0xFFFAF3E6),
    surfaceContainerLowest = Color(0xFF0D0A06),
    surfaceContainerLow = Color(0xFF1A140C),
    surfaceContainer = Color(0xFF211A10),
    surfaceContainerHigh = Color(0xFF2B2214),
    surfaceContainerHighest = Color(0xFF362B1A),
    surfaceVariant = Color(0xFF2B2214),
    onSurfaceVariant = Color(0xFFC2B299),
    outline = Color(0xFF6B5B45),
    outlineVariant = Color(0xFF33291B),
)

private val AmberGoldLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFFEF3C7),
    outgoingContent = Color(0xFF451A03),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF1F160A),
    wallpaperBase = Color(0xFFF7F2E6),
    patternTint = Color(0xFFB45309),
    accent = Color(0xFFB45309),
)

private val AmberGoldDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF78350F),
    outgoingContent = Color(0xFFFEF3C7),
    incomingContainer = Color(0xFF2B2214),
    incomingContent = Color(0xFFFAF3E6),
    wallpaperBase = Color(0xFF141009),
    patternTint = Color(0xFFFBBF24),
    accent = Color(0xFFFBBF24),
)

// --- 6. AMOLED_BLACK ---

private val AmoledBlackLightScheme = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4E4E7),
    onPrimaryContainer = Color(0xFF09090B),
    secondary = Color(0xFF52525B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF4F4F5),
    onSecondaryContainer = Color(0xFF18181B),
    tertiary = Color(0xFF2563EB),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDBEAFE),
    onTertiaryContainer = Color(0xFF1E3A8A),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF09090B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF09090B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainer = Color(0xFFF4F4F5),
    surfaceContainerHigh = Color(0xFFE4E4E7),
    surfaceContainerHighest = Color(0xFFD4D4D8),
    surfaceVariant = Color(0xFFE4E4E7),
    onSurfaceVariant = Color(0xFF52525B),
    outline = Color(0xFFA1A1AA),
    outlineVariant = Color(0xFFD4D4D8),
)

private val AmoledBlackDarkScheme = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF041E49),
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color(0xFF09090B),
    secondaryContainer = Color(0xFF18181B),
    onSecondaryContainer = Color(0xFFF4F4F5),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFD1FAE5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF080808),
    surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF242424),
    surfaceVariant = Color(0xFF18181B),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF52525B),
    outlineVariant = Color(0xFF27272A),
)

private val AmoledBlackLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFE4E4E7),
    outgoingContent = Color(0xFF09090B),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF18181B),
    wallpaperBase = Color(0xFFF4F4F5),
    patternTint = Color(0xFF52525B),
    accent = Color(0xFF18181B),
)

private val AmoledBlackDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF1E3A5F),
    outgoingContent = Color(0xFFFFFFFF),
    incomingContainer = Color(0xFF18181B),
    incomingContent = Color(0xFFF4F4F5),
    wallpaperBase = Color(0xFF000000),
    patternTint = Color(0xFF60A5FA),
    accent = Color(0xFF60A5FA),
)

// --- 7. DAYLIGHT_BLUE ---

private val DaylightBlueLightScheme = lightColorScheme(
    primary = Color(0xFF0369A1),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFE9FF),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF2563EB),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = Color(0xFF059669),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6FAFF),
    onBackground = Color(0xFF0B192C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B192C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAFE),
    surfaceContainer = Color(0xFFEDF4FC),
    surfaceContainerHigh = Color(0xFFE1ECF9),
    surfaceContainerHighest = Color(0xFFD1E2F5),
    surfaceVariant = Color(0xFFE1ECF9),
    onSurfaceVariant = Color(0xFF445972),
    outline = Color(0xFF8AA1BC),
    outlineVariant = Color(0xFFC8D9EC),
)

private val DaylightBlueDarkScheme = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF062347),
    primaryContainer = Color(0xFF1E40AF),
    onPrimaryContainer = Color(0xFFEFF6FF),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFD1FAE5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0A1526),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0A1526),
    onSurface = Color(0xFFF1F5F9),
    surfaceContainerLowest = Color(0xFF060E1A),
    surfaceContainerLow = Color(0xFF0E1B30),
    surfaceContainer = Color(0xFF122036),
    surfaceContainerHigh = Color(0xFF1A2D4A),
    surfaceContainerHighest = Color(0xFF22395C),
    surfaceVariant = Color(0xFF1A2D4A),
    onSurfaceVariant = Color(0xFF94A9C4),
    outline = Color(0xFF4B6485),
    outlineVariant = Color(0xFF1E324F),
)

private val DaylightBlueLightBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFFCFE9FF),
    outgoingContent = Color(0xFF082F49),
    incomingContainer = Color(0xFFFFFFFF),
    incomingContent = Color(0xFF0B192C),
    wallpaperBase = Color(0xFFEEF5FD),
    patternTint = Color(0xFF0369A1),
    accent = Color(0xFF0369A1),
)

private val DaylightBlueDarkBubbles = ChatBubbleColors(
    outgoingContainer = Color(0xFF1E40AF),
    outgoingContent = Color(0xFFEFF6FF),
    incomingContainer = Color(0xFF1A2D4A),
    incomingContent = Color(0xFFF1F5F9),
    wallpaperBase = Color(0xFF0A1526),
    patternTint = Color(0xFF60A5FA),
    accent = Color(0xFF60A5FA),
)

fun colorSchemeFor(theme: AppColorTheme, darkTheme: Boolean): ColorScheme = when (theme) {
    AppColorTheme.MIDNIGHT_CYBER -> if (darkTheme) MidnightCyberDarkScheme else MidnightCyberLightScheme
    AppColorTheme.CLASSIC_TELEGRAM -> if (darkTheme) ClassicTelegramDarkScheme else ClassicTelegramLightScheme
    AppColorTheme.SUNSET_VIOLET -> if (darkTheme) SunsetVioletDarkScheme else SunsetVioletLightScheme
    AppColorTheme.EMERALD_MATRIX -> if (darkTheme) EmeraldMatrixDarkScheme else EmeraldMatrixLightScheme
    AppColorTheme.AMBER_GOLD -> if (darkTheme) AmberGoldDarkScheme else AmberGoldLightScheme
    AppColorTheme.AMOLED_BLACK -> if (darkTheme) AmoledBlackDarkScheme else AmoledBlackLightScheme
    AppColorTheme.DAYLIGHT_BLUE -> if (darkTheme) DaylightBlueDarkScheme else DaylightBlueLightScheme
}

fun bubbleColorsFor(theme: AppColorTheme, darkTheme: Boolean): ChatBubbleColors = when (theme) {
    AppColorTheme.MIDNIGHT_CYBER -> if (darkTheme) MidnightCyberDarkBubbles else MidnightCyberLightBubbles
    AppColorTheme.CLASSIC_TELEGRAM -> if (darkTheme) ClassicTelegramDarkBubbles else ClassicTelegramLightBubbles
    AppColorTheme.SUNSET_VIOLET -> if (darkTheme) SunsetVioletDarkBubbles else SunsetVioletLightBubbles
    AppColorTheme.EMERALD_MATRIX -> if (darkTheme) EmeraldMatrixDarkBubbles else EmeraldMatrixLightBubbles
    AppColorTheme.AMBER_GOLD -> if (darkTheme) AmberGoldDarkBubbles else AmberGoldLightBubbles
    AppColorTheme.AMOLED_BLACK -> if (darkTheme) AmoledBlackDarkBubbles else AmoledBlackLightBubbles
    AppColorTheme.DAYLIGHT_BLUE -> if (darkTheme) DaylightBlueDarkBubbles else DaylightBlueLightBubbles
}

fun isDarkThemeFor(
    colorTheme: AppColorTheme,
    themeMode: ThemeMode,
    systemDark: Boolean,
): Boolean = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> if (colorTheme == AppColorTheme.DAYLIGHT_BLUE) false else systemDark
}

@Composable
fun TgSpamShieldTheme(
    colorTheme: AppColorTheme = AppColorTheme.MIDNIGHT_CYBER,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    messageTextSizeSp: Int = DEFAULT_MESSAGE_TEXT_SIZE_SP,
    messageCornerRadiusDp: Int = DEFAULT_MESSAGE_CORNER_DP,
    chatBackgroundPattern: ChatBackgroundPattern = ChatBackgroundPattern.NONE,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = isDarkThemeFor(
        colorTheme = colorTheme,
        themeMode = themeMode,
        systemDark = systemDark,
    )

    val colorScheme = remember(colorTheme, useDarkTheme) {
        colorSchemeFor(colorTheme, useDarkTheme)
    }
    val bubbleColors = remember(colorTheme, useDarkTheme) {
        bubbleColorsFor(colorTheme, useDarkTheme)
    }
    val clampedTextSize = clampMessageTextSizeSp(messageTextSizeSp)
    val clampedCornerRadius = clampMessageCornerRadiusDp(messageCornerRadiusDp)
    val appearanceConfig = remember(
        colorTheme,
        bubbleColors,
        clampedTextSize,
        clampedCornerRadius,
        chatBackgroundPattern,
    ) {
        ChatAppearanceConfig(
            colorTheme = colorTheme,
            bubbleColors = bubbleColors,
            messageTextSizeSp = clampedTextSize,
            messageCornerRadiusDp = clampedCornerRadius,
            chatBackgroundPattern = chatBackgroundPattern,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                runCatching {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !useDarkTheme
                    controller.isAppearanceLightNavigationBars = !useDarkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalChatAppearance provides appearanceConfig) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
