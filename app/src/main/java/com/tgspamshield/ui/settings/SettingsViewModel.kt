package com.tgspamshield.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.BuildConfig
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.SmsRuleRepository
import com.tgspamshield.service.ShieldServiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: ShieldSettings = ShieldSettings(),
    val allowedUsers: List<AllowedUser> = emptyList(),
    val authState: AuthState = AuthState.Uninitialized,
    val connectionState: ConnectionState = ConnectionState.WAITING_FOR_NETWORK,
    val currentUser: UserProfile? = null,
    val invitePrivacyContactsOnly: Boolean? = null,
    val isUpdatingInvitePrivacy: Boolean = false,
    val showLogoutConfirmDialog: Boolean = false,
    val isLoggingOut: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val appVersionCode: Int = BuildConfig.VERSION_CODE,
    val smsRuleCount: Int = 0,
    val blockedSmsSenderCount: Int = 0,
)

private data class LocalSettingsState(
    val invitePrivacyContactsOnly: Boolean? = null,
    val isUpdatingInvitePrivacy: Boolean = false,
    val showLogoutConfirmDialog: Boolean = false,
    val isLoggingOut: Boolean = false,
    val fallbackUser: UserProfile? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

class SettingsViewModel(
    private val telegramClient: TelegramClient,
    private val settingsRepository: SettingsRepository,
    private val allowlistRepository: AllowlistRepository,
    private val serviceController: ShieldServiceController,
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val smsRuleRepository: SmsRuleRepository? = null,
    private val appVersionCode: Int = BuildConfig.VERSION_CODE,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalSettingsState())

    private val smsCountsFlow = if (smsRuleRepository != null) {
        combine(
            smsRuleRepository.observeRules().map { it.size },
            smsRuleRepository.observeBlockedSenders().map { it.size },
        ) { ruleCount, blockedCount -> ruleCount to blockedCount }
    } else {
        flowOf(0 to 0)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        allowlistRepository.observeAll(),
        telegramClient.authState,
        telegramClient.connectionState,
        combine(localState, smsCountsFlow) { local, smsCounts -> local to smsCounts },
    ) { settings, allowedUsers, authState, connectionState, localAndSmsCounts ->
        val (local, smsCounts) = localAndSmsCounts
        val resolvedUser = (authState as? AuthState.Ready)?.let { ready ->
            ready.currentUser ?: local.fallbackUser
        }
        SettingsUiState(
            settings = settings,
            allowedUsers = allowedUsers,
            authState = authState,
            connectionState = connectionState,
            currentUser = resolvedUser,
            invitePrivacyContactsOnly = local.invitePrivacyContactsOnly,
            isUpdatingInvitePrivacy = local.isUpdatingInvitePrivacy,
            showLogoutConfirmDialog = local.showLogoutConfirmDialog,
            isLoggingOut = local.isLoggingOut,
            errorMessage = local.errorMessage,
            statusMessage = local.statusMessage,
            appVersion = appVersion,
            appVersionCode = appVersionCode,
            smsRuleCount = smsCounts.first,
            blockedSmsSenderCount = smsCounts.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SettingsUiState(
            settings = settingsRepository.settings.value,
            authState = telegramClient.authState.value,
            connectionState = telegramClient.connectionState.value,
            currentUser = (telegramClient.authState.value as? AuthState.Ready)?.currentUser,
            appVersion = appVersion,
            appVersionCode = appVersionCode,
        ),
    )

    init {
        viewModelScope.launch {
            refreshInvitePrivacy()
        }

        viewModelScope.launch {
            val initialAuth = telegramClient.authState.value
            if (initialAuth is AuthState.Ready && initialAuth.currentUser == null) {
                refreshFallbackUser()
            }
        }

        viewModelScope.launch {
            var previousWasReady = telegramClient.authState.value is AuthState.Ready
            telegramClient.authState.drop(1).collect { auth ->
                val isReady = auth is AuthState.Ready
                if (isReady && !previousWasReady) {
                    launch { refreshInvitePrivacy() }
                    if (auth.currentUser == null) {
                        launch { refreshFallbackUser() }
                    }
                } else if (!isReady && previousWasReady) {
                    localState.update {
                        it.copy(
                            fallbackUser = null,
                            invitePrivacyContactsOnly = null,
                        )
                    }
                }
                previousWasReady = isReady
            }
        }
    }

    fun setAllowMutualGroupMembers(allow: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setAllowMutualGroupMembers(allow)
            }
        }
    }

    fun setAutoLeaveStrangerGroups(autoLeave: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setAutoLeaveStrangerGroups(autoLeave)
            }
        }
    }

    fun setBlockStrangerGroupInviter(blockInviter: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setBlockStrangerGroupInviter(blockInviter)
            }
        }
    }

    fun setNotifyAllowedDms(enabled: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setNotifyAllowedDms(enabled)
            }
        }
    }

    fun setSmsProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setSmsProtectionEnabled(enabled)
            }
        }
    }

    fun setSmsSkipSavedContacts(skip: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setSmsSkipSavedContacts(skip)
            }
        }
    }

    fun setUnifiedInboxEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setUnifiedInboxEnabled(enabled)
            }
        }
    }

    fun setDefaultReactionEmoji(emoji: String) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setDefaultReactionEmoji(emoji)
            }
        }
    }

    fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setAutoCheckUpdatesEnabled(enabled)
            }
        }
    }

    fun setIncludeBetaUpdates(enabled: Boolean) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setIncludeBetaUpdates(enabled)
            }
        }
    }

    fun setAiGifProvider(provider: AiGifProvider) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setAiGifProvider(provider)
            }
        }
    }

    fun setAiGifCount(count: Int) {
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setAiGifCount(count)
            }
        }
    }

    fun setAiGifApiKey(provider: AiGifProvider, apiKey: String) {
        val cleanKey = apiKey.trim()
        viewModelScope.launch {
            runSettingsAction {
                when (provider) {
                    AiGifProvider.HUGGINGFACE_FLUX -> settingsRepository.setAiGifHuggingFaceApiKey(cleanKey)
                    AiGifProvider.CLOUDFLARE_FLUX -> settingsRepository.setAiGifCloudflareApiKey(cleanKey)
                    AiGifProvider.NVIDIA_FLUX -> settingsRepository.setAiGifNvidiaApiKey(cleanKey)
                    AiGifProvider.POLLINATIONS_FREE -> settingsRepository.setAiGifPollinationsApiKey(cleanKey)
                    AiGifProvider.AI_HORDE_FREE -> settingsRepository.setAiGifAiHordeApiKey(cleanKey)
                    AiGifProvider.GEMINI_SPRITE -> settingsRepository.setAiGifGeminiApiKey(cleanKey)
                    AiGifProvider.FAL_VIDEO -> settingsRepository.setAiGifFalApiKey(cleanKey)
                }
                val message = if (cleanKey.isNotEmpty()) {
                    "✓ Saved ${provider.displayName} API key"
                } else {
                    "Cleared ${provider.displayName} API key"
                }
                localState.update { it.copy(statusMessage = message) }
            }
        }
    }

    fun setAiGifCloudflareAccountId(accountId: String) {
        val cleanAccountId = accountId.trim()
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.setAiGifCloudflareAccountId(cleanAccountId)
            }
        }
    }

    fun saveAiGifCredentials(
        provider: AiGifProvider,
        apiKey: String,
        cloudflareAccountId: String = "",
    ) {
        val cleanKey = apiKey.trim()
        val cleanAccountId = cloudflareAccountId.trim()
        viewModelScope.launch {
            runSettingsAction {
                settingsRepository.updateSettings { current ->
                    when (provider) {
                        AiGifProvider.CLOUDFLARE_FLUX -> current.copy(
                            aiGifCloudflareAccountId = cleanAccountId,
                            aiGifCloudflareApiKey = cleanKey,
                        )
                        AiGifProvider.NVIDIA_FLUX -> current.copy(aiGifNvidiaApiKey = cleanKey)
                        AiGifProvider.POLLINATIONS_FREE -> current.copy(aiGifPollinationsApiKey = cleanKey)
                        AiGifProvider.AI_HORDE_FREE -> current.copy(aiGifAiHordeApiKey = cleanKey)
                        AiGifProvider.HUGGINGFACE_FLUX -> current.copy(aiGifHuggingFaceApiKey = cleanKey)
                        AiGifProvider.GEMINI_SPRITE -> current.copy(aiGifGeminiApiKey = cleanKey)
                        AiGifProvider.FAL_VIDEO -> current.copy(aiGifFalApiKey = cleanKey)
                    }
                }
                val message = when {
                    cleanKey.isNotEmpty() -> "✓ Saved ${provider.displayName} API key"
                    provider == AiGifProvider.CLOUDFLARE_FLUX && cleanAccountId.isNotEmpty() ->
                        "✓ Saved ${provider.displayName} Account ID"
                    else -> "Cleared ${provider.displayName} API key"
                }
                localState.update { it.copy(statusMessage = message) }
            }
        }
    }

    fun enableContactsOnlyInvitePrivacy() {
        if (localState.value.isUpdatingInvitePrivacy) return
        viewModelScope.launch {
            localState.update {
                it.copy(
                    isUpdatingInvitePrivacy = true,
                    errorMessage = null,
                )
            }
            try {
                telegramClient.setInvitePrivacyContactsOnly()
                localState.update {
                    it.copy(
                        invitePrivacyContactsOnly = true,
                        isUpdatingInvitePrivacy = false,
                    )
                }
            } catch (e: CancellationException) {
                localState.update { it.copy(isUpdatingInvitePrivacy = false) }
                throw e
            } catch (e: Exception) {
                localState.update {
                    it.copy(
                        isUpdatingInvitePrivacy = false,
                        errorMessage = e.message ?: "Failed to update invite privacy settings.",
                    )
                }
            }
        }
    }

    fun removeAllowedUser(userId: Long) {
        viewModelScope.launch {
            runSettingsAction {
                allowlistRepository.remove(userId)
            }
        }
    }

    fun requestLogOut() {
        localState.update {
            it.copy(
                showLogoutConfirmDialog = true,
                errorMessage = null,
            )
        }
    }

    fun dismissLogOutDialog() {
        if (localState.value.isLoggingOut) return
        localState.update { it.copy(showLogoutConfirmDialog = false) }
    }

    fun confirmLogOut() {
        if (localState.value.isLoggingOut) return
        viewModelScope.launch {
            localState.update {
                it.copy(
                    showLogoutConfirmDialog = false,
                    isLoggingOut = true,
                    errorMessage = null,
                )
            }

            serviceController.stopProtectionService()

            try {
                settingsRepository.updateSettings { current ->
                    current.copy(
                        onboardingCompleted = false,
                        activatedAtEpochSec = 0L,
                        lastProcessedMessageEpochSec = 0L,
                    )
                }
            } catch (e: CancellationException) {
                localState.update { it.copy(isLoggingOut = false) }
                throw e
            } catch (e: Exception) {
                localState.update {
                    it.copy(errorMessage = e.message ?: "Failed to reset onboarding status.")
                }
            }

            try {
                telegramClient.logOut()
                localState.update {
                    it.copy(
                        isLoggingOut = false,
                        fallbackUser = null,
                        invitePrivacyContactsOnly = null,
                    )
                }
            } catch (e: CancellationException) {
                localState.update { it.copy(isLoggingOut = false) }
                throw e
            } catch (e: Exception) {
                localState.update {
                    it.copy(
                        isLoggingOut = false,
                        errorMessage = e.message ?: "Failed to log out.",
                    )
                }
            }
        }
    }

    fun dismissError() {
        localState.update { it.copy(errorMessage = null) }
    }

    fun dismissStatusMessage() {
        localState.update { it.copy(statusMessage = null) }
    }

    private suspend fun refreshInvitePrivacy() {
        try {
            val contactsOnly = telegramClient.getInvitePrivacyContactsOnly()
            localState.update { it.copy(invitePrivacyContactsOnly = contactsOnly) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep null when offline or TDLib is not ready.
        }
    }

    private suspend fun refreshFallbackUser() {
        try {
            val user = telegramClient.getCurrentUser()
            localState.update { it.copy(fallbackUser = user) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep null if user profile fetch fails.
        }
    }

    private suspend inline fun runSettingsAction(block: () -> Unit) {
        try {
            localState.update { it.copy(errorMessage = null) }
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            localState.update {
                it.copy(errorMessage = e.message ?: "Failed to update setting.")
            }
        }
    }

    companion object {
        fun factory(
            telegramClient: TelegramClient,
            settingsRepository: SettingsRepository,
            allowlistRepository: AllowlistRepository,
            serviceController: ShieldServiceController,
            appVersion: String = BuildConfig.VERSION_NAME,
            smsRuleRepository: SmsRuleRepository? = null,
            appVersionCode: Int = BuildConfig.VERSION_CODE,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return SettingsViewModel(
                    telegramClient = telegramClient,
                    settingsRepository = settingsRepository,
                    allowlistRepository = allowlistRepository,
                    serviceController = serviceController,
                    appVersion = appVersion,
                    smsRuleRepository = smsRuleRepository,
                    appVersionCode = appVersionCode,
                ) as T
            }
        }
    }
}
