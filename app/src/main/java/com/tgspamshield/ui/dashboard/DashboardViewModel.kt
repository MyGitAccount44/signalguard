package com.tgspamshield.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
)

class DashboardViewModel(
    private val telegramClient: TelegramClient,
    private val settingsRepository: SettingsRepository,
    private val blockedEventRepository: BlockedEventRepository,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val initialSettings = settingsRepository.settings.value
    private val initialConnectionState = telegramClient.connectionState.value
    private val initialStatus = deriveStatus(
        protectionEnabled = initialSettings.protectionEnabled,
        enforcementMode = initialSettings.enforcementMode,
        connectionState = initialConnectionState,
    )

    val uiState: StateFlow<DashboardUiState> = combine(
        settingsRepository.settings,
        telegramClient.connectionState,
        blockedEventRepository.observeCountSince(
            nowEpochMs() - WEEKLY_WINDOW_DAYS * BlockedEventRepository.MILLIS_PER_DAY,
        ),
        blockedEventRepository.observeTotalCount(),
    ) { settings, connectionState, weeklyCount, totalCount ->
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
            weeklyBlockedCount = weeklyCount,
            totalBlockedCount = totalCount,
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
                ) as T
            }
        }
    }
}
