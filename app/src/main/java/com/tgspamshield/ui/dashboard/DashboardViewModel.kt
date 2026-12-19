package com.tgspamshield.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.SmsRuleRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DashboardProtectionStatus(val label: String) {
    CONNECTED_PROTECTING("Connected & Protecting"),
    SHADOW_MODE_ACTIVE("Shadow Mode Active"),
    RECONNECTING("Reconnecting..."),
    PAUSED("Paused"),
}

data class DashboardUiState(
    val protectionEnabled: Boolean = true,
    val enforcementMode: EnforcementMode = EnforcementMode.BLOCK_AND_DELETE,
    val connectionState: ConnectionState = ConnectionState.CONNECTING,
    val status: DashboardProtectionStatus = DashboardProtectionStatus.RECONNECTING,
    val statusLabel: String = status.label,
    val weeklyBlockedCount: Int = 0,
    val totalBlockedCount: Int = 0,
    val telegramBlockedThisWeek: Int = 0,
    val telegramBlockedTotal: Int = 0,
    val smsBlockedThisWeek: Int = 0,
    val smsBlockedTotal: Int = 0,
    val smsProtectionEnabled: Boolean = true,
    val activeSmsRuleCount: Int = 0,
)

class DashboardViewModel(
    private val telegramClient: TelegramClient,
    private val settingsRepository: SettingsRepository,
    private val blockedEventRepository: BlockedEventRepository,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val smsRuleRepository: SmsRuleRepository? = null,
) : ViewModel() {

    private val initialSettings = settingsRepository.settings.value
    private val initialConnectionState = telegramClient.connectionState.value
    private val initialStatus = deriveStatus(
        protectionEnabled = initialSettings.protectionEnabled,
        enforcementMode = initialSettings.enforcementMode,
        connectionState = initialConnectionState,
    )

    private val activeSmsRuleCountFlow = smsRuleRepository
        ?.observeRules()
        ?.map { rules -> rules.count { it.enabled } }
        ?: flowOf(0)

    val uiState: StateFlow<DashboardUiState> = combine(
        settingsRepository.settings,
        telegramClient.connectionState,
        blockedEventRepository.observeAll(),
        activeSmsRuleCountFlow,
    ) { settings, connectionState, events, activeSmsRuleCount ->
        val weeklyCutoffMs = nowEpochMs() - WEEKLY_WINDOW_DAYS * BlockedEventRepository.MILLIS_PER_DAY
        var telegramBlockedThisWeek = 0
        var telegramBlockedTotal = 0
        var smsBlockedThisWeek = 0
        var smsBlockedTotal = 0

        for (event in events) {
            when (event.eventType) {
                EventType.STRANGER_DM, EventType.STRANGER_GROUP -> {
                    telegramBlockedTotal += 1
                    if (event.createdAtEpochMs >= weeklyCutoffMs) {
                        telegramBlockedThisWeek += 1
                    }
                }
                EventType.SMS_SPAM -> {
                    smsBlockedTotal += 1
                    if (event.createdAtEpochMs >= weeklyCutoffMs) {
                        smsBlockedThisWeek += 1
                    }
                }
            }
        }

        val status = deriveStatus(
            protectionEnabled = settings.protectionEnabled,
            enforcementMode = settings.enforcementMode,
            connectionState = connectionState,
        )
        DashboardUiState(
            protectionEnabled = settings.protectionEnabled,
            enforcementMode = settings.enforcementMode,
            connectionState = connectionState,
            status = status,
            statusLabel = status.label,
            weeklyBlockedCount = telegramBlockedThisWeek + smsBlockedThisWeek,
            totalBlockedCount = telegramBlockedTotal + smsBlockedTotal,
            telegramBlockedThisWeek = telegramBlockedThisWeek,
            telegramBlockedTotal = telegramBlockedTotal,
            smsBlockedThisWeek = smsBlockedThisWeek,
            smsBlockedTotal = smsBlockedTotal,
            smsProtectionEnabled = settings.smsProtectionEnabled,
            activeSmsRuleCount = activeSmsRuleCount,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = DashboardUiState(
            protectionEnabled = initialSettings.protectionEnabled,
            enforcementMode = initialSettings.enforcementMode,
            connectionState = initialConnectionState,
            status = initialStatus,
            statusLabel = initialStatus.label,
            smsProtectionEnabled = initialSettings.smsProtectionEnabled,
        ),
    )

    fun setProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setProtectionEnabled(enabled)
        }
    }

    fun setEnforcementMode(mode: EnforcementMode) {
        viewModelScope.launch {
            settingsRepository.setEnforcementMode(mode)
        }
    }

    fun setSmsProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSmsProtectionEnabled(enabled)
        }
    }

    companion object {
        private const val WEEKLY_WINDOW_DAYS = 7L

        fun deriveStatus(
            protectionEnabled: Boolean,
            enforcementMode: EnforcementMode,
            connectionState: ConnectionState,
        ): DashboardProtectionStatus {
            return when {
                !protectionEnabled -> DashboardProtectionStatus.PAUSED
                connectionState != ConnectionState.CONNECTED -> DashboardProtectionStatus.RECONNECTING
                enforcementMode == EnforcementMode.SHADOW -> DashboardProtectionStatus.SHADOW_MODE_ACTIVE
                else -> DashboardProtectionStatus.CONNECTED_PROTECTING
            }
        }

        fun factory(
            telegramClient: TelegramClient,
            settingsRepository: SettingsRepository,
            blockedEventRepository: BlockedEventRepository,
            nowEpochMs: () -> Long = System::currentTimeMillis,
            smsRuleRepository: SmsRuleRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return DashboardViewModel(
                    telegramClient = telegramClient,
                    settingsRepository = settingsRepository,
                    blockedEventRepository = blockedEventRepository,
                    nowEpochMs = nowEpochMs,
                    smsRuleRepository = smsRuleRepository,
                ) as T
            }
        }
    }
}
