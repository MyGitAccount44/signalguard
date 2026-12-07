package com.tgspamshield.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AuthStep {
    data object Welcome : AuthStep
    data object Connecting : AuthStep
    data object PhoneInput : AuthStep
    data class OtpCode(val phoneNumber: String? = null) : AuthStep
    data class TwoFactorPassword(val hint: String = "") : AuthStep
    data object SetupChecklist : AuthStep
    data class ErrorState(val message: String) : AuthStep
}

data class AuthUiState(
    val step: AuthStep = AuthStep.Welcome,
    val authState: AuthState = AuthState.Uninitialized,
    val settings: ShieldSettings = ShieldSettings(),
    val hasStartedWelcome: Boolean = false,
    val countryCode: String = "+1",
    val phoneNumber: String = "",
    val otpCode: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val invitePrivacyContactsOnly: Boolean? = null,
    val isUpdatingInvitePrivacy: Boolean = false,
) {
    val selectedEnforcementMode: EnforcementMode
        get() = settings.enforcementMode
}

private data class LocalAuthFormState(
    val hasStartedWelcome: Boolean = false,
    val countryCode: String = "+1",
    val phoneNumber: String = "",
    val otpCode: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val invitePrivacyContactsOnly: Boolean? = null,
    val isUpdatingInvitePrivacy: Boolean = false,
)

class AuthViewModel(
    private val telegramClient: TelegramClient,
    private val settingsRepository: SettingsRepository,
    private val nowEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
) : ViewModel() {

    private val localState = MutableStateFlow(LocalAuthFormState())
    private var hasFetchedInvitePrivacyForCurrentReady: Boolean = false

    val uiState: StateFlow<AuthUiState> = combine(
        telegramClient.authState,
        settingsRepository.settings,
        localState,
    ) { authState, settings, local ->
        AuthUiState(
            step = deriveStep(authState = authState, hasStartedWelcome = local.hasStartedWelcome),
            authState = authState,
            settings = settings,
            hasStartedWelcome = local.hasStartedWelcome,
            countryCode = local.countryCode,
            phoneNumber = local.phoneNumber,
            otpCode = local.otpCode,
            password = local.password,
            isPasswordVisible = local.isPasswordVisible,
            isSubmitting = local.isSubmitting,
            errorMessage = local.errorMessage,
            invitePrivacyContactsOnly = local.invitePrivacyContactsOnly,
            isUpdatingInvitePrivacy = local.isUpdatingInvitePrivacy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AuthUiState(
            step = deriveStep(
                authState = telegramClient.authState.value,
                hasStartedWelcome = false,
            ),
            authState = telegramClient.authState.value,
            settings = settingsRepository.settings.value,
        ),
    )

    init {
        viewModelScope.launch {
            initializeTelegramClient()
        }
        viewModelScope.launch {
            telegramClient.authState.collect { authState ->
                when (authState) {
                    is AuthState.LoggingOut,
                    is AuthState.Closed,
                    -> {
                        hasFetchedInvitePrivacyForCurrentReady = false
                        localState.update {
                            it.copy(
                                hasStartedWelcome = false,
                                otpCode = "",
                                password = "",
                                isPasswordVisible = false,
                                isSubmitting = false,
                                errorMessage = null,
                                invitePrivacyContactsOnly = null,
                                isUpdatingInvitePrivacy = false,
                            )
                        }
                    }

                    is AuthState.Ready -> {
                        if (!hasFetchedInvitePrivacyForCurrentReady) {
                            hasFetchedInvitePrivacyForCurrentReady = true
                            fetchInvitePrivacyState()
                        }
                    }

                    else -> {
                        hasFetchedInvitePrivacyForCurrentReady = false
                    }
                }
            }
        }
    }

    fun onGetStarted() {
        localState.update { it.copy(hasStartedWelcome = true, errorMessage = null) }
        viewModelScope.launch {
            initializeTelegramClient()
        }
    }

    fun onCountryCodeChanged(value: String) {
        localState.update { it.copy(countryCode = value, errorMessage = null) }
    }

    fun onPhoneNumberChanged(value: String) {
        localState.update { it.copy(phoneNumber = value, errorMessage = null) }
    }

    fun submitPhoneNumber() {
        val snapshot = localState.value
        if (snapshot.isSubmitting) return

        val countryDigits = snapshot.countryCode.filter { it.isDigit() }
        val phoneDigits = snapshot.phoneNumber.filter { it.isDigit() }
        if (countryDigits.isEmpty() || phoneDigits.isEmpty()) {
            localState.update {
                it.copy(errorMessage = "Please enter a valid country code and phone number.")
            }
            return
        }

        val fullPhone = "+$countryDigits$phoneDigits"
        localState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                telegramClient.submitPhoneNumber(fullPhone)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                localState.update {
                    it.copy(errorMessage = t.message ?: "Failed to send verification code.")
                }
            } finally {
                localState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun onOtpCodeChanged(value: String) {
        localState.update { it.copy(otpCode = value, errorMessage = null) }
    }

    fun submitOtpCode() {
        val snapshot = localState.value
        if (snapshot.isSubmitting) return

        val code = snapshot.otpCode.trim()
        if (code.isBlank()) {
            localState.update {
                it.copy(errorMessage = "Please enter the verification code.")
            }
            return
        }

        localState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                telegramClient.submitAuthCode(code)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                localState.update {
                    it.copy(errorMessage = t.message ?: "Invalid verification code.")
                }
            } finally {
                localState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun onPasswordChanged(value: String) {
        localState.update { it.copy(password = value, errorMessage = null) }
    }

    fun togglePasswordVisibility() {
        localState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun submitPassword() {
        val snapshot = localState.value
        if (snapshot.isSubmitting) return

        val password = snapshot.password
        if (password.isEmpty()) {
            localState.update {
                it.copy(errorMessage = "Please enter your 2FA cloud password.")
            }
            return
        }

        localState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                telegramClient.submitPassword(password)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                localState.update {
                    it.copy(errorMessage = t.message ?: "Incorrect 2FA password.")
                }
            } finally {
                localState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun retryInitialization() {
        localState.update { it.copy(errorMessage = null) }
        viewModelScope.launch {
            initializeTelegramClient()
        }
    }

    fun enableInvitePrivacyContactsOnly() {
        if (localState.value.isUpdatingInvitePrivacy) return
        localState.update { it.copy(isUpdatingInvitePrivacy = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                telegramClient.setInvitePrivacyContactsOnly()
                localState.update { it.copy(invitePrivacyContactsOnly = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                localState.update {
                    it.copy(errorMessage = t.message ?: "Failed to update group invite privacy.")
                }
            } finally {
                localState.update { it.copy(isUpdatingInvitePrivacy = false) }
            }
        }
    }

    fun selectEnforcementMode(mode: EnforcementMode) {
        viewModelScope.launch {
            settingsRepository.setEnforcementMode(mode)
        }
    }

    fun finishSetup() {
        viewModelScope.launch {
            settingsRepository.updateSettings { current ->
                current.copy(
                    protectionEnabled = true,
                    activatedAtEpochSec = if (current.activatedAtEpochSec > 0L) {
                        current.activatedAtEpochSec
                    } else {
                        nowEpochSec()
                    },
                    onboardingCompleted = true,
                )
            }
        }
    }

    private suspend fun initializeTelegramClient() {
        try {
            telegramClient.initialize()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            localState.update {
                it.copy(errorMessage = t.message ?: "Failed to initialize Telegram client.")
            }
        }
    }

    private fun fetchInvitePrivacyState() {
        viewModelScope.launch {
            try {
                val contactsOnly = telegramClient.getInvitePrivacyContactsOnly()
                localState.update { it.copy(invitePrivacyContactsOnly = contactsOnly) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Non-fatal: checklist still lets the user tap the privacy helper button
            }
        }
    }

    private fun deriveStep(
        authState: AuthState,
        hasStartedWelcome: Boolean,
    ): AuthStep = when {
        authState is AuthState.Ready -> AuthStep.SetupChecklist
        authState is AuthState.WaitPassword -> AuthStep.TwoFactorPassword(hint = authState.passwordHint)
        authState is AuthState.WaitCode -> AuthStep.OtpCode(phoneNumber = authState.phoneNumber)
        !hasStartedWelcome -> AuthStep.Welcome
        authState is AuthState.WaitPhoneNumber -> AuthStep.PhoneInput
        authState is AuthState.Error -> AuthStep.ErrorState(message = authState.message)
        else -> AuthStep.Connecting
    }

    companion object {
        fun factory(
            telegramClient: TelegramClient,
            settingsRepository: SettingsRepository,
            nowEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(AuthViewModel::class.java)) {
                    return AuthViewModel(
                        telegramClient = telegramClient,
                        settingsRepository = settingsRepository,
                        nowEpochSec = nowEpochSec,
                    ) as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}
