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
    val notifyAllowedDms: Boolean = false,
    val smsProtectionEnabled: Boolean = true,
    val smsSkipSavedContacts: Boolean = true,
    val unifiedInboxEnabled: Boolean = false,
    val defaultReactionEmoji: String = "❤️",
    val mutedSmsThreadIds: Set<Long> = emptySet(),
)

