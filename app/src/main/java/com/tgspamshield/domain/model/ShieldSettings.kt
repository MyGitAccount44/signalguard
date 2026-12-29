package com.tgspamshield.domain.model

import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.aigif.DEFAULT_AI_GIF_COUNT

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
    val colorTheme: AppColorTheme = AppColorTheme.MIDNIGHT_CYBER,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val messageTextSizeSp: Int = DEFAULT_MESSAGE_TEXT_SIZE_SP,
    val messageCornerRadiusDp: Int = DEFAULT_MESSAGE_CORNER_DP,
    val chatBackgroundPattern: ChatBackgroundPattern = ChatBackgroundPattern.NONE,
    val gradientBubblesEnabled: Boolean = false,
    val autoCheckUpdatesEnabled: Boolean = true,
    val includeBetaUpdates: Boolean = false,
    val lastUpdateCheckEpochMs: Long = 0L,
    val skippedUpdateVersion: String = "",
    val aiGifProvider: AiGifProvider = AiGifProvider.CLOUDFLARE_FLUX,
    val aiGifHuggingFaceApiKey: String = "",
    val aiGifCloudflareAccountId: String = "",
    val aiGifCloudflareApiKey: String = "",
    val aiGifNvidiaApiKey: String = "",
    val aiGifPollinationsApiKey: String = "",
    val aiGifAiHordeApiKey: String = "",
    val aiGifGeminiApiKey: String = "",
    val aiGifFalApiKey: String = "",
    val aiGifCount: Int = DEFAULT_AI_GIF_COUNT,
) {
    fun apiKeyFor(provider: AiGifProvider): String = when (provider) {
        AiGifProvider.CLOUDFLARE_FLUX -> aiGifCloudflareApiKey
        AiGifProvider.NVIDIA_FLUX -> aiGifNvidiaApiKey
        AiGifProvider.POLLINATIONS_FREE -> aiGifPollinationsApiKey
        AiGifProvider.AI_HORDE_FREE -> aiGifAiHordeApiKey
        AiGifProvider.HUGGINGFACE_FLUX -> aiGifHuggingFaceApiKey
        AiGifProvider.GEMINI_SPRITE -> aiGifGeminiApiKey
        AiGifProvider.FAL_VIDEO -> aiGifFalApiKey
    }.trim()

    fun activeAiGifApiKey(): String = apiKeyFor(aiGifProvider)

    fun hasAiGifCredentials(provider: AiGifProvider = aiGifProvider): Boolean {
        if (provider.requiresApiKey && apiKeyFor(provider).isBlank()) return false
        if (provider.requiresAccountId && aiGifCloudflareAccountId.trim().isBlank()) return false
        return true
    }
}

