package com.tgspamshield.ui.navigation

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.service.ShieldServiceController
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShieldAppTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: ShieldDatabase
    private lateinit var fakeTelegramClient: FakeTelegramClient
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var allowlistRepository: InMemoryAllowlistRepository
    private lateinit var blockedEventRepository: InMemoryBlockedEventRepository
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = ShieldDatabase.createInMemory(context)
        fakeTelegramClient = FakeTelegramClient()
        settingsRepository = InMemorySettingsRepository()
        allowlistRepository = InMemoryAllowlistRepository()
        blockedEventRepository = InMemoryBlockedEventRepository()
        container = DefaultAppContainer(
            context = context,
            mainDispatcher = Dispatchers.Unconfined,
            database = database,
            settingsRepository = settingsRepository,
            allowlistRepository = allowlistRepository,
            blockedEventRepository = blockedEventRepository,
            telegramClient = fakeTelegramClient,
            serviceControllerOverride = object : ShieldServiceController {
                override fun startProtectionService(): Boolean = true
                override fun stopProtectionService() = Unit
            },
        )
    }

    @After
    fun tearDown() {
        container.close()
        database.close()
    }

    @Test
    fun mainTabDefinitionsMatchExpectedLabelsAndTestTags() {
        assertEquals(
            listOf(
                Triple(MainTab.DASHBOARD, "Dashboard", "nav_tab_dashboard"),
                Triple(MainTab.BLOCKED_LOG, "Blocked Log", "nav_tab_blocked_log"),
                Triple(MainTab.SETTINGS, "Settings", "nav_tab_settings"),
            ),
            MainTab.entries.map { Triple(it, it.label, it.testTag) },
        )
    }

    @Test
    fun launchesInitializeAndRoutesToOnboardingWhenNotCompleted() {
        composeRule.setContent {
            TgSpamShieldTheme {
                ShieldApp(container = container)
            }
        }

        composeRule.waitForIdle()
        assertTrue(fakeTelegramClient.callRecords.any { it.method == "initialize" })
        composeRule.onNodeWithTag("welcome_get_started_button").assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag(MainTab.DASHBOARD.testTag).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun staysInMainShellForReadyUninitializedAndWaitingParametersWhenOnboarded() {
        settingsRepository = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(settingsRepository)
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Uninitialized

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = onboardedContainer)
                }
            }

            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed().assertIsSelected()

            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.WaitingTdlibParameters
            }
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed()

            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.Ready()
            }
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed()

            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.WaitPhoneNumber
            }
            composeRule.onNodeWithTag("welcome_get_started_button").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.DASHBOARD.testTag).fetchSemanticsNodes().size,
            )
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun switchesTabsOpensLocalAllowlistHidesBottomBarAndResetsAfterLogout() {
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = onboardedContainer)
                }
            }

            // Starts on Dashboard
            composeRule.onNodeWithTag("dashboard_master_switch").assertIsDisplayed()

            // Switch to Blocked Log
            composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).assertIsSelected()
            composeRule.onNodeWithText("No blocked messages yet").assertIsDisplayed()

            // Switch to Settings
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).assertIsSelected()
            composeRule.onNodeWithTag("settings_open_local_allowlist").performScrollTo().assertIsDisplayed()

            // Open Local Allowlist -> bottom bar is hidden
            composeRule.onNodeWithTag("settings_open_local_allowlist").performClick()
            composeRule.onNodeWithTag("allowlist_back_button").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.SETTINGS.testTag).fetchSemanticsNodes().size,
            )

            // Back button returns to Settings and restores bottom bar
            composeRule.onNodeWithTag("allowlist_back_button").performClick()
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).assertIsDisplayed().assertIsSelected()

            // Open Local Allowlist again, then simulate logout (showMainShell true -> false)
            composeRule.onNodeWithTag("settings_open_local_allowlist").performScrollTo().performClick()
            composeRule.onNodeWithTag("allowlist_back_button").assertIsDisplayed()

            composeRule.runOnIdle {
                onboardedSettings.tryResetForLogout()
                fakeTelegramClient.authStateFlow.value = AuthState.LoggingOut
            }
            composeRule.onNodeWithTag("welcome_get_started_button").assertIsDisplayed()

            // Complete auth & onboarding again -> resets to DASHBOARD and closes LocalAllowlist
            composeRule.runOnIdle {
                onboardedSettings.tryCompleteOnboarding()
                fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
            }
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag("dashboard_master_switch").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("allowlist_back_button").fetchSemanticsNodes().size,
            )
        } finally {
            onboardedContainer.close()
        }
    }

    private fun createContainerWith(
        settingsRepo: InMemorySettingsRepository,
    ): DefaultAppContainer {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return DefaultAppContainer(
            context = context,
            mainDispatcher = Dispatchers.Unconfined,
            database = database,
            settingsRepository = settingsRepo,
            allowlistRepository = allowlistRepository,
            blockedEventRepository = blockedEventRepository,
            telegramClient = fakeTelegramClient,
            serviceControllerOverride = object : ShieldServiceController {
                override fun startProtectionService(): Boolean = true
                override fun stopProtectionService() = Unit
            },
        )
    }

    private fun InMemorySettingsRepository.tryResetForLogout() {
        kotlinx.coroutines.runBlocking {
            setOnboardingCompleted(false)
        }
    }

    private fun InMemorySettingsRepository.tryCompleteOnboarding() {
        kotlinx.coroutines.runBlocking {
            setOnboardingCompleted(true)
        }
    }
}
