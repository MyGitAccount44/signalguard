package com.tgspamshield.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.service.ShieldServiceController
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var fakeTelegramClient: FakeTelegramClient
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var allowlistRepository: InMemoryAllowlistRepository
    private lateinit var serviceController: RecordingServiceController

    private class RecordingServiceController : ShieldServiceController {
        var startCalls = 0
        var stopCalls = 0

        override fun startProtectionService(): Boolean {
            startCalls += 1
            return true
        }

        override fun stopProtectionService() {
            stopCalls += 1
        }
    }

    @Before
    fun setUp() {
        fakeTelegramClient = FakeTelegramClient(
            currentUser = UserProfile(
                id = 1001L,
                firstName = "Alice",
                lastName = "Shield",
                username = "alice_shield",
                phoneNumber = "+15559876543",
            ),
            invitePrivacyContactsOnly = false,
        )
        fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
        fakeTelegramClient.connectionStateFlow.value = ConnectionState.CONNECTED

        settingsRepository = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                allowMutualGroupMembers = false,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = false,
                activatedAtEpochSec = 1_735_000_000L,
                lastProcessedMessageEpochSec = 1_735_000_500L,
                onboardingCompleted = true,
            ),
        )
        allowlistRepository = InMemoryAllowlistRepository()
        serviceController = RecordingServiceController()
    }

    @Test
    fun togglesUpdateSettingsRepository() {
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_mutual_groups_switch")
            .performScrollTo()
            .assertIsOff()
            .performClick()
        assertTrue(settingsRepository.settings.value.allowMutualGroupMembers)
        composeRule.onNodeWithTag("settings_mutual_groups_switch").assertIsOn()

        composeRule.onNodeWithTag("settings_auto_leave_groups_switch")
            .performScrollTo()
            .assertIsOn()
            .performClick()
        assertFalse(settingsRepository.settings.value.autoLeaveStrangerGroups)
        composeRule.onNodeWithTag("settings_auto_leave_groups_switch").assertIsOff()

        composeRule.onNodeWithTag("settings_block_inviter_switch")
            .performScrollTo()
            .assertIsOff()
            .performClick()
        assertTrue(settingsRepository.settings.value.blockStrangerGroupInviter)
        composeRule.onNodeWithTag("settings_block_inviter_switch").assertIsOn()
    }

    @Test
    fun nativeInvitePrivacyDisplaysStatusAndRestrictToContactsCallsClient() {
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        composeRule.onNodeWithText("Status: Not Restricted")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("settings_invite_privacy_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        assertTrue(fakeTelegramClient.callRecords.any { it.method == "setInvitePrivacyContactsOnly" })
        assertTrue(fakeTelegramClient.invitePrivacyContactsOnly)

        composeRule.onNodeWithText("Status: Contacts Only")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_invite_privacy_button")
            .performScrollTo()
            .assertIsNotEnabled()
    }

    @Test
    fun localAllowlistRouteDisplaysUsersRemovesEntriesAndShowsEmptyState() {
        val user1 = AllowedUser(
            userId = 201L,
            displayName = "Bob Builder",
            username = "bob_b",
            addedAtEpochMs = 2_000L,
        )
        val user2 = AllowedUser(
            userId = 202L,
            displayName = "Carol Danvers",
            username = "carol_d",
            addedAtEpochMs = 1_000L,
        )
        allowlistRepository = InMemoryAllowlistRepository(listOf(user1, user2))
        val viewModel = createViewModel()
        var backClicked = false

        composeRule.setContent {
            TgSpamShieldTheme {
                LocalAllowlistRoute(
                    viewModel = viewModel,
                    onBack = { backClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("Bob Builder").assertIsDisplayed()
        composeRule.onNodeWithText("@bob_b").assertIsDisplayed()
        composeRule.onNodeWithText("Carol Danvers").assertIsDisplayed()
        composeRule.onNodeWithText("@carol_d").assertIsDisplayed()

        composeRule.onNodeWithTag("allowlist_remove_${user1.userId}").performClick()

        runBlocking {
            assertFalse(allowlistRepository.isAllowed(user1.userId))
            assertTrue(allowlistRepository.isAllowed(user2.userId))
        }
        assertEquals(
            0,
            composeRule.onAllNodesWithText("Bob Builder").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithText("Carol Danvers").assertIsDisplayed()

        composeRule.onNodeWithTag("allowlist_remove_${user2.userId}").performClick()

        runBlocking {
            assertFalse(allowlistRepository.isAllowed(user2.userId))
        }
        composeRule.onNodeWithText("No manually allowed users yet").assertIsDisplayed()

        composeRule.onNodeWithTag("allowlist_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun accountAndDiagnosticsDisplayDetailsAndConfirmLogOutStopsServiceResetsOnboardingAndLogsOut() {
        val activatedEpochSec = 1_735_000_000L
        val expectedActivatedAt = Instant.ofEpochSecond(activatedEpochSec)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))

        val viewModel = createViewModel(appVersion = "1.2.3-test")

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        composeRule.onNodeWithText("Alice Shield").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("@alice_shield").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("+15559876543").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("1.2.3-test").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Connected").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(expectedActivatedAt).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_logout_button")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithText("Log Out?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_logout_button").performClick()

        assertEquals(1, serviceController.stopCalls)
        assertFalse(settingsRepository.settings.value.onboardingCompleted)
        assertEquals(0L, settingsRepository.settings.value.activatedAtEpochSec)
        assertEquals(0L, settingsRepository.settings.value.lastProcessedMessageEpochSec)
        assertTrue(fakeTelegramClient.callRecords.any { it.method == "logOut" })
    }

    @Test
    fun persistentNotificationToggleUpdatesRepositoryShowsBatteryNoteAndPreservesAcrossLogout() {
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        composeRule.onNodeWithTag("switch_persistent_notification")
            .performScrollTo()
            .assertIsOn()
            .performClick()

        assertFalse(settingsRepository.settings.value.showPersistentNotification)
        composeRule.onNodeWithTag("switch_persistent_notification")
            .performScrollTo()
            .assertIsOff()
        composeRule.onNodeWithTag("silent_mode_battery_note")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("settings_notification_channel_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithTag("settings_logout_button")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithText("Log Out?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_logout_button").performClick()

        assertFalse(settingsRepository.settings.value.showPersistentNotification)
        assertFalse(settingsRepository.settings.value.onboardingCompleted)
        assertEquals(0L, settingsRepository.settings.value.activatedAtEpochSec)
    }

    private fun createViewModel(appVersion: String = "0.1.1"): SettingsViewModel {
        return SettingsViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            allowlistRepository = allowlistRepository,
            serviceController = serviceController,
            appVersion = appVersion,
        )
    }
}
