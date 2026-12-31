package com.tgspamshield.domain.model

enum class EnforcementMode {
    BLOCK_AND_DELETE,
    ARCHIVE_AND_MUTE,
    SHADOW,
}

data class ShieldSettings(
    val protectionEnabled: Boolean = true,
    val enforcementMode: EnforcementMode = EnforcementMode.BLOCK_AND_DELETE,
    val allowMutualGroupMembers: Boolean = false,
    val autoLeaveStrangerGroups: Boolean = true,
    val blockStrangerGroupInviter: Boolean = false,
    val activatedAtEpochSec: Long = 0L,
    val lastProcessedMessageEpochSec: Long = 0L,
    val onboardingCompleted: Boolean = false,
    val notifyAllowedDms: Boolean = true,
    val smsProtectionEnabled: Boolean = true,
    val smsSkipSavedContacts: Boolean = true,
    val unifiedInboxEnabled: Boolean = false,
    val defaultReactionEmoji: String = "❤️",
    val mutedSmsThreadIds: Set<Long> = emptySet(),
    val smsAllowedSenders: Set<String> = emptySet(),
    val smsBlockedSenders: Set<String> = emptySet(),
    val colorTheme: AppColorTheme = AppColorTheme.MIDNIGHT_CYBER,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val messageTextSizeSp: Int = DEFAULT_MESSAGE_TEXT_SIZE_SP,
    val messageCornerRadiusDp: Int = DEFAULT_MESSAGE_CORNER_DP,
    val chatBackgroundPattern: ChatBackgroundPattern = ChatBackgroundPattern.NONE,
    val customWallpaperPath: String = "",
    val gradientBubblesEnabled: Boolean = false,
    val autoCheckUpdatesEnabled: Boolean = true,
    val includeBetaUpdates: Boolean = false,
    val lastUpdateCheckEpochMs: Long = 0L,
    val skippedUpdateVersion: String = "",
)

