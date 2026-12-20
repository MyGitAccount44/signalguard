package com.tgspamshield.domain.repository

import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: StateFlow<ShieldSettings>
    suspend fun getSettings(): ShieldSettings
    suspend fun setProtectionEnabled(enabled: Boolean)
    suspend fun setEnforcementMode(mode: EnforcementMode)
    suspend fun setAllowMutualGroupMembers(allow: Boolean)
    suspend fun setAutoLeaveStrangerGroups(autoLeave: Boolean)
    suspend fun setBlockStrangerGroupInviter(blockInviter: Boolean)
    suspend fun setActivatedAtEpochSec(epochSec: Long)
    suspend fun updateLastProcessedMessageEpochSec(epochSec: Long)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setNotifyAllowedDms(enabled: Boolean)
    suspend fun setSmsProtectionEnabled(enabled: Boolean)
    suspend fun setSmsSkipSavedContacts(skip: Boolean)
    suspend fun setUnifiedInboxEnabled(enabled: Boolean)
    suspend fun setDefaultReactionEmoji(emoji: String)
    suspend fun setSmsThreadMuted(threadId: Long, muted: Boolean)
    suspend fun updateSettings(transform: (ShieldSettings) -> ShieldSettings)
}

