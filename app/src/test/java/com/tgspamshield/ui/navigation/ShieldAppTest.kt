package com.tgspamshield.ui.navigation

import android.Manifest
import android.content.Context
import android.os.Looper
import android.os.PowerManager
import android.view.ViewGroup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.MainActivity
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.service.ShieldServiceController
import com.tgspamshield.ui.auth.AuthOnboardingRoute
import com.tgspamshield.ui.auth.AuthViewModel
import com.tgspamshield.ui.dashboard.DashboardRoute
import com.tgspamshield.ui.dashboard.DashboardViewModel
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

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
    fun mainActivityLaunchesCleanlyUnderRobolectric() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertFalse(activity.isFinishing)
            assertFalse(activity.isDestroyed)
            val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content)
            assertTrue(contentRoot.childCount > 0)
        } finally {
            controller.pause().stop().destroy()
        }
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

    @Test
    fun dashboardRouteRefreshesBatteryExemptionOnResume() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val powerManager = context.getSystemService(PowerManager::class.java)!!
        val shadowPowerManager = Shadows.shadowOf(powerManager)
        shadowPowerManager.setIgnoringBatteryOptimizations(context.packageName, false)

        val lifecycleOwner = TestLifecycleOwner()
        val viewModel = DashboardViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            blockedEventRepository = blockedEventRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    DashboardRoute(viewModel = viewModel)
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.onNodeWithTag("dashboard_battery_banner")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.runOnIdle {
            shadowPowerManager.setIgnoringBatteryOptimizations(context.packageName, true)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("dashboard_battery_banner").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun authOnboardingRouteRefreshesPermissionsAndBatteryExemptionOnResume() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        val powerManager = app.getSystemService(PowerManager::class.java)!!
        val shadowPowerManager = Shadows.shadowOf(powerManager)
        val shadowApp = Shadows.shadowOf(app)

        shadowPowerManager.setIgnoringBatteryOptimizations(app.packageName, false)
        shadowApp.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

        val lifecycleOwner = TestLifecycleOwner()
        val viewModel = AuthViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    AuthOnboardingRoute(viewModel = viewModel)
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.onNodeWithTag("checklist_notification_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("checklist_battery_button")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.runOnIdle {
            shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            shadowPowerManager.setIgnoringBatteryOptimizations(app.packageName, true)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        composeRule.onNodeWithTag("checklist_notification_status")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("checklist_battery_status")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun endToEndOnboardingThroughAuthDashboardAndLogoutFlow() {
        var stopServiceCalls = 0
        val recordingContainer = createContainerWith(
            settingsRepo = settingsRepository,
            serviceController = object : ShieldServiceController {
                override fun startProtectionService(): Boolean = true
                override fun stopProtectionService() {
                    stopServiceCalls += 1
                }
            },
        )
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.WaitPhoneNumber
            fakeTelegramClient.connectionStateFlow.value = ConnectionState.CONNECTED

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = recordingContainer)
                }
            }

            // 1. Welcome -> Phone Input
            composeRule.onNodeWithTag("welcome_get_started_button")
                .performScrollTo()
                .performClick()
            composeRule.onNodeWithTag("phone_country_code_input").performTextReplacement("1")
            composeRule.onNodeWithTag("phone_number_input").performTextInput("5550102030")
            composeRule.onNodeWithTag("phone_submit_button").performScrollTo().performClick()
            assertEquals(listOf("+15550102030"), fakeTelegramClient.submittedPhoneNumbers)

            // 2. OTP Code
            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.WaitCode(phoneNumber = "+15550102030")
            }
            composeRule.onNodeWithTag("otp_code_input").performTextInput("12345")
            composeRule.onNodeWithTag("otp_submit_button").performScrollTo().performClick()
            assertEquals(listOf("12345"), fakeTelegramClient.submittedAuthCodes)

            // 3. 2FA Password
            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.WaitPassword(passwordHint = "pet name")
            }
            composeRule.onNodeWithTag("password_hint_text").assertIsDisplayed()
            composeRule.onNodeWithTag("password_input").performTextInput("fluffy")
            composeRule.onNodeWithTag("password_submit_button").performScrollTo().performClick()
            assertEquals(listOf("fluffy"), fakeTelegramClient.submittedPasswords)

            // 4. Setup Checklist -> Dashboard
            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
            }
            composeRule.onNodeWithTag("checklist_invite_privacy_button")
                .performScrollTo()
                .performClick()
            assertTrue(fakeTelegramClient.invitePrivacyContactsOnly)

            composeRule.onNodeWithTag("checklist_mode_archive_and_mute")
                .performScrollTo()
                .performClick()
            composeRule.onNodeWithTag("checklist_finish_button")
                .performScrollTo()
                .performClick()

            // 5. Main Shell (Dashboard -> Blocked Log -> Settings -> Log Out)
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithText("Connected & Protecting").assertIsDisplayed()
            composeRule.onNodeWithTag("mode_archive_and_mute")
                .performScrollTo()
                .assertIsSelected()
            assertEquals(
                EnforcementMode.ARCHIVE_AND_MUTE,
                settingsRepository.settings.value.enforcementMode,
            )

            composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).performClick()
            composeRule.onNodeWithText("No blocked messages yet").assertIsDisplayed()

            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            composeRule.onNodeWithText("Test User").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("@test_user").performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithTag("settings_logout_button")
                .performScrollTo()
                .performClick()
            composeRule.onNodeWithTag("confirm_logout_button").performClick()

            assertEquals(1, stopServiceCalls)
            assertFalse(settingsRepository.settings.value.onboardingCompleted)
            assertTrue(fakeTelegramClient.callRecords.any { it.method == "logOut" })

            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.LoggingOut
                fakeTelegramClient.authStateFlow.value = AuthState.WaitPhoneNumber
            }
            composeRule.onNodeWithTag("welcome_get_started_button").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.DASHBOARD.testTag).fetchSemanticsNodes().size,
            )
        } finally {
            recordingContainer.close()
        }
    }

    private fun createContainerWith(
        settingsRepo: InMemorySettingsRepository,
        serviceController: ShieldServiceController = object : ShieldServiceController {
            override fun startProtectionService(): Boolean = true
            override fun stopProtectionService() = Unit
        },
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
            serviceControllerOverride = serviceController,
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

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry
    }
}
