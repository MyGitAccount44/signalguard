package com.tgspamshield.domain.model

const val MIN_MESSAGE_TEXT_SIZE_SP = 12
const val MAX_MESSAGE_TEXT_SIZE_SP = 22
const val DEFAULT_MESSAGE_TEXT_SIZE_SP = 15

const val MIN_MESSAGE_CORNER_DP = 4
const val MAX_MESSAGE_CORNER_DP = 22
const val DEFAULT_MESSAGE_CORNER_DP = 18

fun clampMessageTextSizeSp(value: Int): Int =
    value.coerceIn(MIN_MESSAGE_TEXT_SIZE_SP, MAX_MESSAGE_TEXT_SIZE_SP)

fun clampMessageCornerRadiusDp(value: Int): Int =
    value.coerceIn(MIN_MESSAGE_CORNER_DP, MAX_MESSAGE_CORNER_DP)

enum class AppColorTheme(
    val displayName: String,
    val isGradientByDefault: Boolean = false,
) {
    MIDNIGHT_CYBER("Midnight Cyber"),
    CLASSIC_TELEGRAM("Classic Blue"),
    SUNSET_VIOLET("Sunset Violet"),
    EMERALD_MATRIX("Emerald"),
    AMBER_GOLD("Amber Gold"),
    AMOLED_BLACK("AMOLED Black"),
    DAYLIGHT_BLUE("Daylight"),
    NEON_VAPOR("Neon Vapor", isGradientByDefault = true),
    CYBER_PULSE("Cyber Pulse", isGradientByDefault = true),
    SUNSET_GLOW("Sunset Glow", isGradientByDefault = true),
    ;

    companion object {
        fun fromName(raw: String?): AppColorTheme {
            val normalized = raw?.trim()
            if (normalized.isNullOrEmpty()) return MIDNIGHT_CYBER
            return entries.firstOrNull { it.name.equals(normalized, ignoreCase = true) }
                ?: MIDNIGHT_CYBER
        }
    }
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light"),
    ;

    companion object {
        fun fromName(raw: String?): ThemeMode {
            val normalized = raw?.trim()
            if (normalized.isNullOrEmpty()) return SYSTEM
            return entries.firstOrNull { it.name.equals(normalized, ignoreCase = true) }
                ?: SYSTEM
        }
    }
}

enum class ChatBackgroundPattern(val displayName: String) {
    NONE("None"),
    SUBTLE_DOTS("Dots"),
    CYBER_GRID("Cyber Grid"),
    TELEGRAM_DOODLES("Doodles"),
    STARFIELD("Starfield"),
    HEX_MESH("Hex Mesh"),
    AURORA("Aurora"),
    TOPOGRAPHY("Topography"),
    CUSTOM_PHOTO("Custom Photo"),
    ;

    companion object {
        fun fromName(raw: String?): ChatBackgroundPattern {
            val normalized = raw?.trim()
            if (normalized.isNullOrEmpty()) return NONE
            return entries.firstOrNull { it.name.equals(normalized, ignoreCase = true) }
                ?: NONE
        }
    }
}
