package com.tgspamshield.ui.auth

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AuthOnboardingScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var fakeTelegramClient: FakeTelegramClient
    private lateinit var settingsRepository: InMemorySettingsRepository

    @Before
    fun setUp() {
        fakeTelegramClient = FakeTelegramClient()
        settingsRepository = InMemorySettingsRepository()
    }

    @Test
    fun welcomeScreenRendersCopyAndGetStartedTransitionsToPhoneInput() {
        fakeTelegramClient.authStateFlow.value = AuthState.WaitPhoneNumber
        val viewModel = AuthViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                AuthOnboardingRoute(
                    viewModel = viewModel,
                    isNotificationPermissionGrantedOverride = true,
                    isBatteryExemptOverride = true,
                )
            }
        }

        composeRule.onNodeWithText("TG Spam Shield").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Your quiet companion that keeps unsolicited stranger messages and spam group invites out of Telegram.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            "100% on-device privacy",
            substring = true,
        ).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("welcome_get_started_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag("phone_country_code_input").assertIsDisplayed()
        composeRule.onNodeWithTag("phone_number_input").assertIsDisplayed()
        composeRule.onNodeWithTag("phone_submit_button").assertIsDisplayed()
    }

    @Test
    fun phoneInputSubmitsNormalizedNumberAndDisplaysInlineErrorOnFailure() {
        fakeTelegramClient.authStateFlow.value = AuthState.WaitPhoneNumber
        val viewModel = AuthViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                AuthOnboardingRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithTag("welcome_get_started_button")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithTag("phone_country_code_input").performTextReplacement("44")
        composeRule.onNodeWithTag("phone_number_input").performTextInput("(207) 946-0958")

        fakeTelegramClient.failNextSubmitPhoneNumber = IllegalStateException("PHONE_NUMBER_INVALID")
        composeRule.onNodeWithTag("phone_submit_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("auth_error_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("PHONE_NUMBER_INVALID")
        assertTrue(fakeTelegramClient.submittedPhoneNumbers.isEmpty())

        composeRule.onNodeWithTag("phone_submit_button").performScrollTo().performClick()

        assertEquals(listOf("+442079460958"), fakeTelegramClient.submittedPhoneNumbers)
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("auth_error_text").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun otpCodeStepSubmitsCodeAndShowsInlineErrorOnFailure() {
        fakeTelegramClient.authStateFlow.value = AuthState.WaitCode(phoneNumber = "+15551234567")
        val viewModel = AuthViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                AuthOnboardingRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("Enter Verification Code").assertIsDisplayed()
        composeRule.onNodeWithText("+15551234567", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("otp_code_input").performTextInput(" 98765 ")
        fakeTelegramClient.failNextSubmitAuthCode = IllegalArgumentException("PHONE_CODE_INVALID")

        composeRule.onNodeWithTag("otp_submit_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("auth_error_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("PHONE_CODE_INVALID")
        assertTrue(fakeTelegramClient.submittedAuthCodes.isEmpty())

        composeRule.onNodeWithTag("otp_submit_button").performScrollTo().performClick()

        assertEquals(listOf("98765"), fakeTelegramClient.submittedAuthCodes)
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("auth_error_text").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun twoFactorPasswordStepDisplaysHintTogglesShowHideAndSubmitsPassword() {
        fakeTelegramClient.authStateFlow.value = AuthState.WaitPassword(passwordHint = "first pet")
        val viewModel = AuthViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                AuthOnboardingRoute(viewModel = viewModel)
            }
        }

        composeRule.onNodeWithTag("password_hint_text")
            .assertIsDisplayed()
            .assertTextEquals("Hint: first pet")

        composeRule.onNodeWithTag("password_input").performTextInput("super-secret")

        composeRule.onNodeWithText("Show").assertIsDisplayed()
        composeRule.onNodeWithTag("password_input").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Password),
        )

        composeRule.onNodeWithTag("password_visibility_toggle").performClick()
        composeRule.onNodeWithText("Hide").assertIsDisplayed()
        composeRule.onNodeWithTag("password_input").assert(
            SemanticsMatcher.keyNotDefined(SemanticsProperties.Password),
        )

        composeRule.onNodeWithTag("password_visibility_toggle").performClick()
        composeRule.onNodeWithText("Show").assertIsDisplayed()
        composeRule.onNodeWithTag("password_input").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Password),
        )

        composeRule.onNodeWithTag("password_submit_button").performScrollTo().performClick()

        assertEquals(listOf("super-secret"), fakeTelegramClient.submittedPasswords)
    }

    @Test
    fun setupChecklistUpdatesInvitePrivacyEnforcementModeAndFinishesSetup() {
        fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
        val fixedEpochSec = 1_735_000_000L
        val viewModel = AuthViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            nowEpochSec = { fixedEpochSec },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                AuthOnboardingRoute(
                    viewModel = viewModel,
                    isNotificationPermissionGrantedOverride = true,
                    isBatteryExemptOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("checklist_invite_privacy_button")
            .performScrollTo()
            .performClick()

        assertTrue(fakeTelegramClient.callRecords.any { it.method == "setInvitePrivacyContactsOnly" })
        assertTrue(fakeTelegramClient.invitePrivacyContactsOnly)
        composeRule.onNodeWithTag("checklist_invite_privacy_status")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("checklist_mode_archive_and_mute")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        assertEquals(
            EnforcementMode.ARCHIVE_AND_MUTE,
            settingsRepository.settings.value.enforcementMode,
        )

        composeRule.onNodeWithTag("checklist_mode_shadow")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        assertEquals(
            EnforcementMode.SHADOW,
            settingsRepository.settings.value.enforcementMode,
        )

        composeRule.onNodeWithTag("checklist_finish_button")
            .performScrollTo()
            .performClick()

        val updatedSettings = settingsRepository.settings.value
        assertTrue(updatedSettings.onboardingCompleted)
        assertTrue(updatedSettings.protectionEnabled)
        assertTrue(updatedSettings.activatedAtEpochSec > 0L)
        assertEquals(fixedEpochSec, updatedSettings.activatedAtEpochSec)
    }
}
