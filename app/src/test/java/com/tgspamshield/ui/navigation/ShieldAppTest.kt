package com.tgspamshield.ui.navigation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.view.ViewGroup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import com.tgspamshield.data.repository.InMemorySmsRuleRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeIncomingSmsNotifier
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.PendingSharePayload
import com.tgspamshield.SharedMediaItem
import com.tgspamshield.parseSmsDeepLink
import com.tgspamshield.parseTelegramDeepLink
import com.tgspamshield.service.AndroidAllowedMessageNotifier
import com.tgspamshield.service.ShieldServiceController
import com.tgspamshield.sms.AndroidIncomingSmsNotifier
import com.tgspamshield.ui.auth.AuthOnboardingRoute
import com.tgspamshield.ui.auth.AuthViewModel
import com.tgspamshield.ui.dashboard.DashboardRoute
import com.tgspamshield.ui.dashboard.DashboardViewModel
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ShieldAppTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: ShieldDatabase
    private lateinit var fakeTelegramClient: FakeTelegramClient
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var allowlistRepository: InMemoryAllowlistRepository
    private lateinit var blockedEventRepository: InMemoryBlockedEventRepository
    private lateinit var smsRuleRepository: InMemorySmsRuleRepository
    private lateinit var fakeSmsStore: FakeSmsStore
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = ShieldDatabase.createInMemory(context)
        fakeTelegramClient = FakeTelegramClient()
        settingsRepository = InMemorySettingsRepository()
        allowlistRepository = InMemoryAllowlistRepository()
        blockedEventRepository = InMemoryBlockedEventRepository()
        smsRuleRepository = InMemorySmsRuleRepository()
        fakeSmsStore = FakeSmsStore()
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
            smsRuleRepositoryOverride = smsRuleRepository,
            smsStoreOverride = fakeSmsStore,
            incomingSmsNotifierOverride = FakeIncomingSmsNotifier(),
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
                Triple(MainTab.TELEGRAM, "Telegram", "nav_tab_telegram"),
                Triple(MainTab.SMS, "SMS", "nav_tab_sms"),
                Triple(MainTab.MESSAGES, "Messages", "nav_tab_messages"),
                Triple(MainTab.BLOCKED_LOG, "Blocked", "nav_tab_blocked_log"),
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

            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed()

            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.WaitingTdlibParameters
            }
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed()

            composeRule.runOnIdle {
                fakeTelegramClient.authStateFlow.value = AuthState.Ready()
            }
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed()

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

            // Starts on Telegram (separate mode) with Dashboard accessible in bottom bar
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsSelected()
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

            // Complete auth & onboarding again -> resets to TELEGRAM and closes LocalAllowlist
            composeRule.runOnIdle {
                onboardedSettings.tryCompleteOnboarding()
                fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
            }
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed()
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

            // 5. Main Shell (Messages-first -> Dashboard -> Blocked Log -> Settings -> Log Out)
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed().performClick()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsSelected()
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

    @Test
    fun switchesToMessagesTabAndNavigatesToSmsSettingsRoutesHidingBottomBar() {
        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Hey from Telegram",
                lastMessageEpochMs = 1_735_000_005_000L,
                unreadCount = 1,
            ),
        )
        fakeTelegramClient.messagesByChat[701L] = mutableListOf(
            TelegramChatMessage(
                id = 11L,
                chatId = 701L,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Hey from Telegram",
                timestampEpochMs = 1_735_000_005_000L,
                isOutgoing = false,
            ),
        )
        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Ping me later",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 1,
            ),
        )
        fakeSmsStore.messagesByThread[55L] = mutableListOf(
            SmsMessageRecord(
                id = 1L,
                threadId = 55L,
                address = "+15550100",
                body = "Ping me later",
                dateEpochMs = 1_735_000_000_000L,
                isIncoming = true,
                isRead = false,
            ),
        )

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

            // Default 5-tab Separate layout: Telegram & SMS visible with vector icons & labels, combined Messages hidden
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).assertIsDisplayed()
            composeRule.onNode(
                hasAnyAncestor(hasTestTag(MainTab.TELEGRAM.testTag)) and hasContentDescription("Telegram"),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNode(
                hasAnyAncestor(hasTestTag(MainTab.SMS.testTag)) and hasContentDescription("SMS"),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNode(
                hasAnyAncestor(hasTestTag(MainTab.TELEGRAM.testTag)) and hasText("Telegram"),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNode(
                hasAnyAncestor(hasTestTag(MainTab.SMS.testTag)) and hasText("SMS"),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.MESSAGES.testTag).fetchSemanticsNodes().size,
            )

            // Switch to Telegram tab and open TelegramChatRoute -> bottom bar hidden
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsSelected()
            composeRule.onNodeWithText("Alice TG").assertIsDisplayed()

            composeRule.onNodeWithTag("tg_chat_row_701").performClick()
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            composeRule.onNodeWithText("Hey from Telegram").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.TELEGRAM.testTag).fetchSemanticsNodes().size,
            )
            composeRule.onNodeWithTag("btn_tg_chat_back").performClick()
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()

            // Switch to SMS tab -> SmsInboxRoute
            composeRule.onNodeWithTag(MainTab.SMS.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).assertIsSelected()
            composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()

            // Open SMS thread -> bottom bar hidden
            composeRule.onNodeWithTag("sms_thread_row_55").performClick()
            composeRule.onNodeWithTag("btn_sms_thread_back").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.SMS.testTag).fetchSemanticsNodes().size,
            )
            composeRule.onNodeWithTag("btn_sms_thread_back").performClick()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).assertIsDisplayed().assertIsSelected()

            // Switch to Settings -> open sms_filter_rules -> bottom bar hidden
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            composeRule.onNodeWithTag("row_sms_filter_rules").performScrollTo().performClick()
            composeRule.onNodeWithTag("btn_sms_rules_back").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.SETTINGS.testTag).fetchSemanticsNodes().size,
            )
            composeRule.onNodeWithTag("btn_sms_rules_back").performClick()
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).assertIsDisplayed().assertIsSelected()

            // Open blocked_sms_senders -> bottom bar hidden
            composeRule.onNodeWithTag("row_blocked_sms_senders").performScrollTo().performClick()
            composeRule.onNodeWithTag("btn_blocked_sms_back").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.SETTINGS.testTag).fetchSemanticsNodes().size,
            )
            composeRule.onNodeWithTag("btn_blocked_sms_back").performClick()
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).assertIsDisplayed().assertIsSelected()
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun togglingUnifiedInboxInSettingsSwitchesBetweenSeparateAndCombinedTabsWithoutCrashing() {
        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Unified TG message",
                lastMessageEpochMs = 1_735_000_005_000L,
            ),
        )
        fakeTelegramClient.messagesByChat[701L] = mutableListOf(
            TelegramChatMessage(
                id = 11L,
                chatId = 701L,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Unified TG message",
                timestampEpochMs = 1_735_000_005_000L,
                isOutgoing = false,
            ),
        )
        fakeSmsStore.displayNames["+15550100"] = "Alex Neighbor"
        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Unified SMS message",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )

        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true, unifiedInboxEnabled = false),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = onboardedContainer)
                }
            }

            // Initially 5-tab Separate layout
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.MESSAGES.testTag).fetchSemanticsNodes().size,
            )

            // Toggle switch_unified_inbox ON in Settings
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            composeRule.onNodeWithTag("switch_unified_inbox")
                .performScrollTo()
                .assertIsOff()
                .performClick()

            assertTrue(onboardedSettings.settings.value.unifiedInboxEnabled)
            composeRule.onNodeWithTag("switch_unified_inbox").assertIsOn()

            // Bottom bar switches to 4-tab Combined layout cleanly
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.TELEGRAM.testTag).fetchSemanticsNodes().size,
            )
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.SMS.testTag).fetchSemanticsNodes().size,
            )

            // Combined Messages tab renders both sources and opens TelegramChatRoute
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsSelected()
            composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
            composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()

            composeRule.onNodeWithTag("unified_row_tg:701").performClick()
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            composeRule.onNodeWithText("Unified TG message").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_tg_chat_back").performClick()
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsDisplayed().assertIsSelected()

            composeRule.onNodeWithTag("unified_row_sms:55").performClick()
            composeRule.onNodeWithTag("btn_sms_thread_back").assertIsDisplayed()
            composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_sms_thread_back").performClick()
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsDisplayed().assertIsSelected()

            // Toggle switch_unified_inbox OFF -> restores 5-tab Separate layout
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            composeRule.onNodeWithTag("switch_unified_inbox")
                .performScrollTo()
                .assertIsOn()
                .performClick()

            assertFalse(onboardedSettings.settings.value.unifiedInboxEnabled)
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.MESSAGES.testTag).fetchSemanticsNodes().size,
            )
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun shieldAppConsumesPendingSmsDeepLinkAndOpensThread() {
        fakeSmsStore.messagesByThread[88L] = mutableListOf(
            SmsMessageRecord(
                id = 1L,
                threadId = 88L,
                address = "+15550199",
                body = "Deep linked SMS",
                dateEpochMs = 1_735_000_000_000L,
                isIncoming = true,
                isRead = false,
            ),
        )
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingSmsDeepLink = SmsDeepLink(
                            threadId = 88L,
                            address = "+15550199",
                            draft = "Reply draft",
                        ),
                        onConsumeSmsDeepLink = { consumed += 1 },
                    )
                }
            }

            composeRule.onNodeWithText("Deep linked SMS").assertIsDisplayed()
            composeRule.onNodeWithText("Reply draft").assertIsDisplayed()
            assertEquals(1, consumed)
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun parseSmsDeepLinkParsesNotificationSendToSendAndIgnoresUnrelated() {
        val notificationIntent = Intent().apply {
            putExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_THREAD_ID, 42L)
            putExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_ADDRESS, "+15550100")
        }
        assertEquals(
            SmsDeepLink(threadId = 42L, address = "+15550100", draft = ""),
            parseSmsDeepLink(notificationIntent),
        )

        val sendToIntent = Intent(
            Intent.ACTION_SENDTO,
            Uri.parse("smsto:+15550100?body=Hello"),
        )
        assertEquals(
            SmsDeepLink(threadId = 0L, address = "+15550100", draft = "Hello"),
            parseSmsDeepLink(sendToIntent),
        )

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            data = Uri.parse("sms:+15550199")
            putExtra("sms_body", "Preset draft")
        }
        assertEquals(
            SmsDeepLink(threadId = 0L, address = "+15550199", draft = "Preset draft"),
            parseSmsDeepLink(sendIntent),
        )

        assertNull(parseSmsDeepLink(null))
        assertNull(parseSmsDeepLink(Intent(Intent.ACTION_MAIN)))
        assertNull(parseSmsDeepLink(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))))
    }

    @Test
    fun shieldAppConsumesPendingTelegramDeepLinkAndOpensChat() {
        fakeTelegramClient.messagesByChat[707L] = mutableListOf(
            TelegramChatMessage(
                id = 1L,
                chatId = 707L,
                senderName = "Bob TG",
                senderUserId = 9002L,
                text = "Deep linked Telegram",
                timestampEpochMs = 1_735_000_000_000L,
                isOutgoing = false,
            ),
        )
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingTelegramDeepLink = TelegramDeepLink(
                            chatId = 707L,
                            title = "Bob TG",
                            peerUserId = 9002L,
                        ),
                        onConsumeTelegramDeepLink = { consumed += 1 },
                    )
                }
            }

            composeRule.onNodeWithText("Bob TG").assertIsDisplayed()
            composeRule.onNodeWithText("Deep linked Telegram").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(MainTab.DASHBOARD.testTag).fetchSemanticsNodes().size,
            )
            assertEquals(1, consumed)
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun parseTelegramDeepLinkParsesExtrasAndIgnoresInvalidOrUnrelated() {
        val dmIntent = Intent().apply {
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID, 707L)
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE, "  Bob TG  ")
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_PEER_ID, 9002L)
        }
        assertEquals(
            TelegramDeepLink(chatId = 707L, title = "Bob TG", peerUserId = 9002L),
            parseTelegramDeepLink(dmIntent),
        )

        val groupIntent = Intent().apply {
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID, -100123456L)
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE, "Group Chat")
        }
        assertEquals(
            TelegramDeepLink(chatId = -100123456L, title = "Group Chat", peerUserId = null),
            parseTelegramDeepLink(groupIntent),
        )

        val supergroupIntent = Intent().apply {
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID, -100999888L)
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE, "Engineering")
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_KIND, TelegramChatKind.SUPERGROUP.name)
        }
        assertEquals(
            TelegramDeepLink(
                chatId = -100999888L,
                title = "Engineering",
                peerUserId = null,
                kind = TelegramChatKind.SUPERGROUP,
            ),
            parseTelegramDeepLink(supergroupIntent),
        )

        val zeroChatIntent = Intent().apply {
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID, 0L)
            putExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE, "Invalid")
        }
        assertNull(parseTelegramDeepLink(zeroChatIntent))
        assertNull(parseTelegramDeepLink(null))
        assertNull(parseTelegramDeepLink(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun launchesMessagesFirstInUnifiedModeWithDashboardAccessibleInBottomBar() {
        val unifiedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true, unifiedInboxEnabled = true),
        )
        val unifiedContainer = createContainerWith(unifiedSettings)
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = unifiedContainer)
                }
            }

            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed().performClick()
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsSelected()
            composeRule.onNodeWithTag("dashboard_master_switch").assertIsDisplayed()
        } finally {
            unifiedContainer.close()
        }
    }

    @Test
    fun openingAndLeavingChatsInShieldAppTracksActiveIdsAndCancelsNotifications() {
        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Hey",
                lastMessageEpochMs = 1_735_000_005_000L,
            ),
        )
        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Ping",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )
        val recordingTgNotifier = object : AllowedMessageNotifier {
            override var activeChatId: Long? = null
            val cancelled = mutableListOf<Long>()
            override fun notifyAllowedMessage(notification: AllowedMessageNotification) = Unit
            override fun cancelChatNotification(chatId: Long) {
                cancelled += chatId
            }
        }
        val fakeSmsNotifier = FakeIncomingSmsNotifier()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val unifiedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true, unifiedInboxEnabled = true),
        )
        val customContainer = DefaultAppContainer(
            context = context,
            mainDispatcher = Dispatchers.Unconfined,
            database = database,
            settingsRepository = unifiedSettings,
            allowlistRepository = allowlistRepository,
            blockedEventRepository = blockedEventRepository,
            telegramClient = fakeTelegramClient,
            serviceControllerOverride = object : ShieldServiceController {
                override fun startProtectionService(): Boolean = true
                override fun stopProtectionService() = Unit
            },
            allowedMessageNotifierOverride = recordingTgNotifier,
            smsRuleRepositoryOverride = smsRuleRepository,
            smsStoreOverride = fakeSmsStore,
            incomingSmsNotifierOverride = fakeSmsNotifier,
        )
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = customContainer)
                }
            }

            composeRule.onNodeWithTag("unified_row_tg:701").performClick()
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            assertEquals(701L, recordingTgNotifier.activeChatId)
            assertTrue(701L in recordingTgNotifier.cancelled)

            composeRule.onNodeWithTag("btn_tg_chat_back").performClick()
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsDisplayed()
            assertNull(recordingTgNotifier.activeChatId)

            composeRule.onNodeWithTag("unified_row_sms:55").performClick()
            composeRule.onNodeWithTag("btn_sms_thread_back").assertIsDisplayed()
            assertEquals(55L, fakeSmsNotifier.activeThreadId)
            assertTrue(55L in fakeSmsNotifier.cancelledThreadIds)

            composeRule.onNodeWithTag("btn_sms_thread_back").performClick()
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).assertIsDisplayed()
            assertNull(fakeSmsNotifier.activeThreadId)
        } finally {
            customContainer.close()
        }
    }

    @Test
    fun shieldAppShowsShareTargetPickerAndNavigatesToTelegramWithPrefilledText() {
        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Hey from Telegram",
                lastMessageEpochMs = 1_735_000_005_000L,
            ),
        )
        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Ping me later",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var sharePayload by mutableStateOf<PendingSharePayload?>(
            PendingSharePayload(
                text = "https://example.com/shared",
                mimeType = "text/plain",
            ),
        )
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingSharePayload = sharePayload,
                        onConsumeSharePayload = {
                            consumed += 1
                            sharePayload = null
                        },
                    )
                }
            }

            composeRule.onNodeWithTag("share_target_picker").assertIsDisplayed()
            composeRule.onNodeWithText("Share to…").assertIsDisplayed()
            composeRule.onNodeWithTag("share_target_tg_701").performClick()

            assertEquals(1, consumed)
            assertEquals(0, composeRule.onAllNodesWithTag("share_target_picker").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            composeRule.onNodeWithText("https://example.com/shared").assertIsDisplayed()
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun shieldAppShowsShareTargetPickerAndNavigatesToSmsWithStagedMedia() {
        val tempGif = File.createTempFile("shield_app_share_", ".gif")
        tempGif.deleteOnExit()
        tempGif.writeBytes("GIF89a\u0001\u0000\u0001\u0000\u0000\u0000\u0000;".toByteArray())

        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Ping me later",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )
        fakeSmsStore.displayNames["+15550100"] = "Alex Neighbor"
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var sharePayload by mutableStateOf<PendingSharePayload?>(
            PendingSharePayload(
                text = "Check this GIF",
                mediaFilePath = tempGif.absolutePath,
                mimeType = "image/gif",
            ),
        )
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingSharePayload = sharePayload,
                        onConsumeSharePayload = {
                            consumed += 1
                            sharePayload = null
                        },
                    )
                }
            }

            composeRule.onNodeWithTag("share_target_picker").assertIsDisplayed()
            composeRule.onNodeWithTag("share_target_sms_55").performClick()

            assertEquals(1, consumed)
            assertEquals(0, composeRule.onAllNodesWithTag("share_target_picker").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("btn_sms_thread_back").assertIsDisplayed()
            composeRule.onNodeWithTag("sms_staged_media_preview").assertIsDisplayed()
            composeRule.onNodeWithText("Check this GIF").assertIsDisplayed()
        } finally {
            onboardedContainer.close()
        }
    }

    @Test
    fun shieldAppShowsShareTargetPickerForApkFiltersSmsAndInvokesSendDocument() {
        val tempDir = kotlin.io.path.createTempDirectory("shield_app_apk_").toFile()
        val tempApk = File(tempDir, "signalguard-v1.5.0.apk").apply {
            writeBytes(ByteArray(1536) { 0x50 })
        }

        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Send me the build",
                lastMessageEpochMs = 1_735_000_005_000L,
            ),
        )
        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Ping me later",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var sharePayload by mutableStateOf<PendingSharePayload?>(
            PendingSharePayload(
                mediaFilePath = tempApk.absolutePath,
                mimeType = "application/vnd.android.package-archive",
                fileName = "signalguard-v1.5.0.apk",
                fileSizeBytes = tempApk.length(),
            ),
        )
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingSharePayload = sharePayload,
                        onConsumeSharePayload = {
                            consumed += 1
                            sharePayload = null
                        },
                    )
                }
            }

            composeRule.onNodeWithTag("share_target_picker").assertIsDisplayed()
            composeRule.onNodeWithText("signalguard-v1.5.0.apk").assertIsDisplayed()
            composeRule.onNodeWithText("Files & APKs can be shared to Telegram chats").assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithTag("share_target_sms_55").fetchSemanticsNodes().size)

            composeRule.onNodeWithTag("share_target_tg_701").performClick()
            composeRule.waitForIdle()

            assertEquals(1, consumed)
            assertEquals(0, composeRule.onAllNodesWithTag("share_target_picker").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            assertEquals(1, fakeTelegramClient.sentDocuments.size)
            val sentDoc = fakeTelegramClient.sentDocuments.single()
            assertEquals(701L, sentDoc.chatId)
            assertEquals(tempApk.absolutePath, sentDoc.filePath)
            composeRule.onNodeWithText("signalguard-v1.5.0.apk").assertIsDisplayed()
        } finally {
            onboardedContainer.close()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun shieldAppDispatchesMultiPhotoShareToTelegramAsAlbum() {
        val tempDir = kotlin.io.path.createTempDirectory("shield_app_multi_tg_").toFile()
        val img1 = File(tempDir, "p1.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val img2 = File(tempDir, "p2.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Hey",
                lastMessageEpochMs = 1_735_000_005_000L,
            ),
        )
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var sharePayload by mutableStateOf<PendingSharePayload?>(
            PendingSharePayload(
                text = "Two photos",
                mediaFilePath = img1.absolutePath,
                mimeType = "image/png",
                mediaItems = listOf(
                    SharedMediaItem(img1.absolutePath, "image/png"),
                    SharedMediaItem(img2.absolutePath, "image/png"),
                ),
            ),
        )
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingSharePayload = sharePayload,
                        onConsumeSharePayload = {
                            consumed += 1
                            sharePayload = null
                        },
                    )
                }
            }

            composeRule.onNodeWithText("2 photos").assertIsDisplayed()
            composeRule.onNodeWithTag("share_target_tg_701").performClick()
            composeRule.waitForIdle()

            assertEquals(1, consumed)
            assertEquals(1, fakeTelegramClient.sentPhotoAlbums.size)
            val album = fakeTelegramClient.sentPhotoAlbums.single()
            assertEquals(701L, album.chatId)
            assertEquals(listOf(img1.absolutePath, img2.absolutePath), album.filePaths)
            assertEquals("Two photos", album.caption)
        } finally {
            onboardedContainer.close()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun shieldAppDispatchesMultiPhotoShareToSmsSequentially() {
        val tempDir = kotlin.io.path.createTempDirectory("shield_app_multi_sms_").toFile()
        val img1 = File(tempDir, "s1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val img2 = File(tempDir, "s2.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Ping",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )
        val onboardedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true),
        )
        val onboardedContainer = createContainerWith(onboardedSettings)
        var sharePayload by mutableStateOf<PendingSharePayload?>(
            PendingSharePayload(
                text = "MMS batch",
                mediaFilePath = img1.absolutePath,
                mimeType = "image/jpeg",
                mediaItems = listOf(
                    SharedMediaItem(img1.absolutePath, "image/jpeg"),
                    SharedMediaItem(img2.absolutePath, "image/jpeg"),
                ),
            ),
        )
        var consumed = 0
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(
                        container = onboardedContainer,
                        pendingSharePayload = sharePayload,
                        onConsumeSharePayload = {
                            consumed += 1
                            sharePayload = null
                        },
                    )
                }
            }

            composeRule.onNodeWithText("2 photos").assertIsDisplayed()
            composeRule.onNodeWithTag("share_target_sms_55").performClick()
            composeRule.waitForIdle()

            assertEquals(1, consumed)
            assertEquals(
                listOf(
                    FakeSmsStore.SentMmsRecord("+15550100", img1.absolutePath, "image/jpeg", "MMS batch"),
                    FakeSmsStore.SentMmsRecord("+15550100", img2.absolutePath, "image/jpeg", ""),
                ),
                fakeSmsStore.sentMms,
            )
        } finally {
            onboardedContainer.close()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun messagesInboxDetailRoutesHideBottomBarAndReturnCleanlyToAllTopLevelTabs() {
        fakeTelegramClient.chats.add(
            TelegramChatSummary(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastMessageText = "Hey from unified TG",
                lastMessageEpochMs = 1_735_000_005_000L,
            ),
        )
        fakeTelegramClient.messagesByChat[701L] = mutableListOf(
            TelegramChatMessage(
                id = 11L,
                chatId = 701L,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Hey from unified TG",
                timestampEpochMs = 1_735_000_005_000L,
                isOutgoing = false,
            ),
        )
        fakeSmsStore.displayNames["+15550100"] = "Alex Neighbor"
        fakeSmsStore.threads.add(
            SmsThreadSummary(
                threadId = 55L,
                address = "+15550100",
                displayName = "Alex Neighbor",
                snippet = "Hey from unified SMS",
                dateEpochMs = 1_735_000_000_000L,
                unreadCount = 0,
            ),
        )
        fakeSmsStore.messagesByThread[55L] = mutableListOf(
            SmsMessageRecord(
                id = 1L,
                threadId = 55L,
                address = "+15550100",
                body = "Hey from unified SMS",
                dateEpochMs = 1_735_000_000_000L,
                isIncoming = true,
                isRead = false,
            ),
        )

        val unifiedSettings = InMemorySettingsRepository(
            ShieldSettings(onboardingCompleted = true, unifiedInboxEnabled = true),
        )
        val unifiedContainer = createContainerWith(unifiedSettings)
        try {
            fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)

            composeRule.setContent {
                TgSpamShieldTheme {
                    ShieldApp(container = unifiedContainer)
                }
            }

            fun assertUnifiedBottomBarVisible(selected: MainTab) {
                listOf(
                    MainTab.DASHBOARD,
                    MainTab.MESSAGES,
                    MainTab.BLOCKED_LOG,
                    MainTab.SETTINGS,
                ).forEach { tab ->
                    composeRule.onNodeWithTag(tab.testTag).assertIsDisplayed()
                }
                composeRule.onNodeWithTag(selected.testTag).assertIsSelected()
            }

            fun assertBottomBarHidden() {
                MainTab.entries.forEach { tab ->
                    assertEquals(
                        0,
                        composeRule.onAllNodesWithTag(tab.testTag).fetchSemanticsNodes().size,
                    )
                }
            }

            // Bottom bar present across all unified top-level tabs
            assertUnifiedBottomBarVisible(MainTab.MESSAGES)
            composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).performClick()
            assertUnifiedBottomBarVisible(MainTab.DASHBOARD)
            composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).performClick()
            assertUnifiedBottomBarVisible(MainTab.BLOCKED_LOG)
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            assertUnifiedBottomBarVisible(MainTab.SETTINGS)

            // Return to Messages inbox -> Telegram chat -> Back to Messages inbox
            composeRule.onNodeWithTag(MainTab.MESSAGES.testTag).performClick()
            assertUnifiedBottomBarVisible(MainTab.MESSAGES)

            composeRule.onNodeWithTag("unified_row_tg:701").performClick()
            composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
            composeRule.onNodeWithText("Hey from unified TG").assertIsDisplayed()
            assertBottomBarHidden()

            composeRule.onNodeWithTag("btn_tg_chat_back").performClick()
            assertUnifiedBottomBarVisible(MainTab.MESSAGES)
            composeRule.onNodeWithTag("unified_row_tg:701").assertIsDisplayed()

            // Messages inbox -> SMS thread -> Back to Messages inbox
            composeRule.onNodeWithTag("unified_row_sms:55").performClick()
            composeRule.onNodeWithTag("btn_sms_thread_back").assertIsDisplayed()
            composeRule.onNodeWithText("Hey from unified SMS").assertIsDisplayed()
            assertBottomBarHidden()

            composeRule.onNodeWithTag("btn_sms_thread_back").performClick()
            assertUnifiedBottomBarVisible(MainTab.MESSAGES)
            composeRule.onNodeWithTag("unified_row_sms:55").assertIsDisplayed()

            // Switch to separate mode -> verify TELEGRAM & SMS top-level tabs also show bottom bar
            composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
            composeRule.onNodeWithTag("switch_unified_inbox")
                .performScrollTo()
                .assertIsOn()
                .performClick()

            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).performClick()
            composeRule.onNodeWithTag(MainTab.SMS.testTag).assertIsDisplayed().assertIsSelected()
        } finally {
            unifiedContainer.close()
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
            smsRuleRepositoryOverride = smsRuleRepository,
            smsStoreOverride = fakeSmsStore,
            incomingSmsNotifierOverride = FakeIncomingSmsNotifier(),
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
