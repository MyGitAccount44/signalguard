package com.tgspamshield.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.IncomingSms
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsAddressNormalizer
import com.tgspamshield.domain.sms.SmsBlockedSender
import com.tgspamshield.domain.sms.SmsFilterDecision
import com.tgspamshield.domain.sms.SmsFilterEngine
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType
import com.tgspamshield.domain.sms.SmsProcessor
import com.tgspamshield.domain.sms.SmsRuleRepository
import com.tgspamshield.domain.sms.normalizeSmsSenderKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SmsRulesUiState(
    val rules: List<SmsFilterRule> = emptyList(),
    val blockedSenders: List<SmsBlockedSender> = emptyList(),
    val smsAllowedSenders: Set<String> = emptySet(),
    val smsBlockedSenders: Set<String> = emptySet(),
    val sampleSender: String = "",
    val sampleMessage: String = "",
    val sampleDecision: SmsFilterDecision? = null,
    val errorMessage: String? = null,
)

private data class LocalSmsRulesState(
    val sampleSender: String = "",
    val sampleMessage: String = "",
    val errorMessage: String? = null,
)

class SmsRulesViewModel(
    private val smsRuleRepository: SmsRuleRepository,
    private val smsProcessor: SmsProcessor,
    private val settingsRepository: SettingsRepository? = null,
    private val filterEngine: SmsFilterEngine = SmsFilterEngine(),
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val localState = MutableStateFlow(LocalSmsRulesState())
    private val fallbackSettingsFlow = MutableStateFlow(ShieldSettings())

    val uiState: StateFlow<SmsRulesUiState> = combine(
        smsRuleRepository.observeRules(),
        smsRuleRepository.observeBlockedSenders(),
        settingsRepository?.settings ?: fallbackSettingsFlow,
        localState,
    ) { rules, blockedSenders, settings, local ->
        val sampleDecision = if (local.sampleMessage.isNotBlank() || local.sampleSender.isNotBlank()) {
            val testAddress = local.sampleSender.trim().ifEmpty { SAMPLE_PLACEHOLDER_ADDRESS }
            val normalizedTestAddress = SmsAddressNormalizer.normalize(testAddress)
            val isRuleBlocked = normalizedTestAddress.isNotEmpty() &&
                blockedSenders.any { it.normalizedAddress == normalizedTestAddress }
            filterEngine.evaluate(
                sms = IncomingSms(
                    address = testAddress,
                    body = local.sampleMessage,
                    timestampEpochMs = 0L,
                ),
                rules = rules,
                isSenderBlocked = isRuleBlocked,
                isSavedContact = false,
                smsProtectionEnabled = true,
                skipSavedContacts = false,
                allowedSenders = settings.smsAllowedSenders,
                blockedSenders = settings.smsBlockedSenders,
            )
        } else {
            null
        }
        SmsRulesUiState(
            rules = rules,
            blockedSenders = blockedSenders,
            smsAllowedSenders = settings.smsAllowedSenders,
            smsBlockedSenders = settings.smsBlockedSenders,
            sampleSender = local.sampleSender,
            sampleMessage = local.sampleMessage,
            sampleDecision = sampleDecision,
            errorMessage = local.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = SmsRulesUiState(),
    )

    fun validatePattern(pattern: String, matchType: SmsMatchType): String? =
        filterEngine.validatePattern(pattern, matchType)

    fun saveRule(
        existingId: Long = 0L,
        pattern: String,
        matchType: SmsMatchType,
        action: SmsAction,
        enabled: Boolean = true,
    ) {
        val trimmedPattern = pattern.trim()
        val validationError = validatePattern(trimmedPattern, matchType)
        if (validationError != null) {
            localState.update { it.copy(errorMessage = validationError) }
            return
        }

        val createdAtEpochMs = if (existingId > 0L) {
            uiState.value.rules.firstOrNull { it.id == existingId }?.createdAtEpochMs ?: nowEpochMs()
        } else {
            nowEpochMs()
        }

        viewModelScope.launch {
            runAction("Failed to save SMS filter rule.") {
                smsRuleRepository.upsert(
                    SmsFilterRule(
                        id = existingId,
                        pattern = trimmedPattern,
                        matchType = matchType,
                        action = action,
                        enabled = enabled,
                        createdAtEpochMs = createdAtEpochMs,
                    ),
                )
            }
        }
    }

    fun setRuleEnabled(ruleId: Long, enabled: Boolean) {
        viewModelScope.launch {
            runAction("Failed to update SMS filter rule.") {
                smsRuleRepository.setEnabled(ruleId, enabled)
            }
        }
    }

    fun deleteRule(ruleId: Long) {
        viewModelScope.launch {
            runAction("Failed to delete SMS filter rule.") {
                smsRuleRepository.delete(ruleId)
            }
        }
    }

    fun onSampleSenderChange(text: String) {
        localState.update { it.copy(sampleSender = text) }
    }

    fun onSampleMessageChange(text: String) {
        localState.update { it.copy(sampleMessage = text) }
    }

    fun addAllowedSender(sender: String) {
        val repo = settingsRepository ?: return
        val normalized = normalizeSmsSenderKey(sender)
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            runAction("Failed to add allowed SMS sender.") {
                repo.removeSmsBlockedSender(normalized)
                repo.addSmsAllowedSender(normalized)
            }
        }
    }

    fun removeAllowedSender(sender: String) {
        val repo = settingsRepository ?: return
        viewModelScope.launch {
            runAction("Failed to remove allowed SMS sender.") {
                repo.removeSmsAllowedSender(sender)
            }
        }
    }

    fun addBlockedSender(sender: String) {
        val repo = settingsRepository ?: return
        val normalized = normalizeSmsSenderKey(sender)
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            runAction("Failed to add blocked SMS sender.") {
                repo.removeSmsAllowedSender(normalized)
                repo.addSmsBlockedSender(normalized)
            }
        }
    }

    fun removeBlockedSender(sender: String) {
        val repo = settingsRepository ?: return
        viewModelScope.launch {
            runAction("Failed to remove blocked SMS sender.") {
                repo.removeSmsBlockedSender(sender)
            }
        }
    }

    fun unblockSender(displayAddress: String) {
        viewModelScope.launch {
            runAction("Failed to unblock SMS sender.") {
                smsProcessor.unblockSmsSender(displayAddress)
            }
        }
    }

    fun dismissError() {
        localState.update { it.copy(errorMessage = null) }
    }

    private suspend inline fun runAction(
        fallbackMessage: String,
        block: () -> Unit,
    ) {
        try {
            localState.update { it.copy(errorMessage = null) }
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            localState.update {
                it.copy(errorMessage = e.message ?: fallbackMessage)
            }
        }
    }

    companion object {
        private const val SAMPLE_PLACEHOLDER_ADDRESS = "+15550100"

        fun factory(
            smsRuleRepository: SmsRuleRepository,
            smsProcessor: SmsProcessor,
            settingsRepository: SettingsRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SmsRulesViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return SmsRulesViewModel(
                    smsRuleRepository = smsRuleRepository,
                    smsProcessor = smsProcessor,
                    settingsRepository = settingsRepository,
                ) as T
            }
        }
    }
}

