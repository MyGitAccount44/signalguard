package com.tgspamshield.domain.repository

import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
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
    suspend fun setColorTheme(theme: AppColorTheme)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setMessageTextSizeSp(sizeSp: Int)
    suspend fun setMessageCornerRadiusDp(radiusDp: Int)
    suspend fun setChatBackgroundPattern(pattern: ChatBackgroundPattern)
    suspend fun setGradientBubblesEnabled(enabled: Boolean)
    suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean)
    suspend fun setIncludeBetaUpdates(enabled: Boolean)
    suspend fun setLastUpdateCheckEpochMs(epochMs: Long)
    suspend fun setSkippedUpdateVersion(versionName: String)
    suspend fun setAiGifProvider(provider: AiGifProvider)
    suspend fun setAiGifHuggingFaceApiKey(apiKey: String)
    suspend fun setAiGifCloudflareAccountId(accountId: String)
    suspend fun setAiGifCloudflareApiKey(apiKey: String)
    suspend fun setAiGifNvidiaApiKey(apiKey: String)
    suspend fun setAiGifPollinationsApiKey(apiKey: String)
    suspend fun setAiGifAiHordeApiKey(apiKey: String)
    suspend fun setAiGifGeminiApiKey(apiKey: String)
    suspend fun setAiGifFalApiKey(apiKey: String)
    suspend fun setAiGifCount(count: Int)
    suspend fun updateSettings(transform: (ShieldSettings) -> ShieldSettings)
}

