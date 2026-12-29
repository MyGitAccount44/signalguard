package com.tgspamshield.ui.settings

import android.content.Context
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.AppColorTheme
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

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
    fun telegramNotificationsToggleDisplaysUpdatedLabelsAndFiresChannelSettingsIntent() {
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        assertTrue(settingsRepository.settings.value.notifyAllowedDms)
        composeRule.onNodeWithText("Telegram Message Notifications")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Notify on incoming Telegram DMs and group messages (spam stays silent)")
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Smart Notifications").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Notify for Allowed DMs").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("switch_notify_allowed_dms")
            .performScrollTo()
            .assertIsOn()
        composeRule.onNodeWithText("1. In Official Telegram: Settings → Notifications and Sounds → Private Chats → Off.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("2. Keep the 'Allowed Messages' channel enabled in Android settings (you can still keep 'Spam Shield Protection' muted).")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("btn_allowed_dm_channel_settings")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, startedIntent!!.action)
        assertEquals(app.packageName, startedIntent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(
            ShieldApplication.ALLOWED_DM_CHANNEL_ID,
            startedIntent.getStringExtra(Settings.EXTRA_CHANNEL_ID),
        )

        composeRule.onNodeWithTag("switch_notify_allowed_dms")
            .performScrollTo()
            .performClick()

        assertFalse(settingsRepository.settings.value.notifyAllowedDms)
        composeRule.onNodeWithTag("switch_notify_allowed_dms").assertIsOff()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("btn_allowed_dm_channel_settings")
                .fetchSemanticsNodes()
                .size,
        )

        composeRule.onNodeWithTag("switch_notify_allowed_dms").performClick()
        assertTrue(settingsRepository.settings.value.notifyAllowedDms)
        composeRule.onNodeWithTag("switch_notify_allowed_dms").assertIsOn()
    }

    @Test
    fun confirmLogOutPreservesNotifyAllowedDmsWhileResettingOnboarding() {
        runBlocking {
            settingsRepository.setNotifyAllowedDms(false)
        }
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_logout_button")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("confirm_logout_button").performClick()

        assertFalse(settingsRepository.settings.value.notifyAllowedDms)
        assertFalse(settingsRepository.settings.value.onboardingCompleted)
        assertEquals(0L, settingsRepository.settings.value.activatedAtEpochSec)
        assertEquals(0L, settingsRepository.settings.value.lastProcessedMessageEpochSec)
    }

    @Test
    fun unifiedInboxToggleRendersAndUpdatesSettingsRepository() {
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        assertFalse(settingsRepository.settings.value.unifiedInboxEnabled)
        composeRule.onNodeWithTag("switch_unified_inbox")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()

        assertTrue(settingsRepository.settings.value.unifiedInboxEnabled)
        composeRule.onNodeWithTag("switch_unified_inbox").assertIsOn()

        composeRule.onNodeWithTag("switch_unified_inbox").performClick()

        assertFalse(settingsRepository.settings.value.unifiedInboxEnabled)
        composeRule.onNodeWithTag("switch_unified_inbox").assertIsOff()
    }

    @Test
    fun globalTelegramAndSmsSectionHeadersDisplayWithExpectedControlsAndOrder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val powerManager = context.getSystemService(PowerManager::class.java)!!
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, true)

        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        // Global section header & controls
        composeRule.onNodeWithTag("section_header_global")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Global")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("switch_unified_inbox")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Battery Optimization")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Unrestricted")
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("btn_battery_optimization_fix").fetchSemanticsNodes().size,
        )

        // Telegram section header & controls
        composeRule.onNodeWithTag("section_header_telegram")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Telegram")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_mutual_groups_switch")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_open_local_allowlist")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_auto_leave_groups_switch")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_block_inviter_switch")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_invite_privacy_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("switch_notify_allowed_dms")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_logout_button")
            .performScrollTo()
            .assertIsDisplayed()

        // SMS section header & controls
        composeRule.onNodeWithTag("section_header_sms")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("SMS")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("switch_sms_protection")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOn()
            .performClick()
        assertFalse(settingsRepository.settings.value.smsProtectionEnabled)
        composeRule.onNodeWithTag("switch_sms_protection").assertIsOff()

        composeRule.onNodeWithTag("switch_sms_skip_contacts")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("row_sms_filter_rules")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("row_blocked_sms_senders")
            .performScrollTo()
            .assertIsDisplayed()

        // Verify section ordering: Global < Telegram < SMS
        val globalTop = composeRule.onNodeWithTag("section_header_global")
            .fetchSemanticsNode()
            .positionInRoot.y
        val telegramTop = composeRule.onNodeWithTag("section_header_telegram")
            .fetchSemanticsNode()
            .positionInRoot.y
        val smsTop = composeRule.onNodeWithTag("section_header_sms")
            .fetchSemanticsNode()
            .positionInRoot.y
        assertTrue(globalTop < telegramTop)
        assertTrue(telegramTop < smsTop)
    }

    @Test
    fun batteryOptimizationRowDisplaysOptimizedStateFiresExemptionIntentAndRefreshesOnResume() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        val powerManager = app.getSystemService(PowerManager::class.java)!!
        val shadowPowerManager = Shadows.shadowOf(powerManager)
        shadowPowerManager.setIgnoringBatteryOptimizations(app.packageName, false)

        val lifecycleOwner = TestLifecycleOwner()
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    SettingsRoute(
                        viewModel = viewModel,
                        onOpenLocalAllowlist = {},
                    )
                }
            }
        }

        composeRule.runOnIdle {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        composeRule.onNodeWithText("Battery Optimization")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Optimized")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("btn_battery_optimization_fix")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, startedIntent!!.action)
        assertEquals("package:${app.packageName}", startedIntent.dataString)

        composeRule.runOnIdle {
            shadowPowerManager.setIgnoringBatteryOptimizations(app.packageName, true)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        composeRule.onNodeWithText("Unrestricted")
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("btn_battery_optimization_fix").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun defaultReactionEmojiCardRendersUnderGlobalAndChipUpdatesSetting() {
        val viewModel = createViewModel()

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_default_reaction_card")
            .performScrollTo()
            .assertIsDisplayed()

        val globalTop = composeRule.onNodeWithTag("section_header_global")
            .fetchSemanticsNode()
            .positionInRoot.y
        val reactionCardTop = composeRule.onNodeWithTag("settings_default_reaction_card")
            .fetchSemanticsNode()
            .positionInRoot.y
        val telegramTop = composeRule.onNodeWithTag("section_header_telegram")
            .fetchSemanticsNode()
            .positionInRoot.y
        assertTrue(globalTop < reactionCardTop)
        assertTrue(reactionCardTop < telegramTop)

        assertEquals("❤️", settingsRepository.settings.value.defaultReactionEmoji)
        listOf("❤️", "👍", "🔥", "🎉", "😁", "😱", "👎", "🙏").forEach { emoji ->
            composeRule.onNodeWithTag("chip_default_reaction_$emoji")
                .performScrollTo()
                .assertIsDisplayed()
        }
        composeRule.onNodeWithTag("chip_default_reaction_🔥")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertEquals("🔥", settingsRepository.settings.value.defaultReactionEmoji)
    }

    @Test
    fun appearanceAndThemesRowRendersUnderGlobalAndInvokesCallback() {
        runBlocking {
            settingsRepository.setColorTheme(AppColorTheme.SUNSET_VIOLET)
        }
        val viewModel = createViewModel()
        var openedAppearance = false

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                    onOpenAppearance = { openedAppearance = true },
                )
            }
        }

        composeRule.onNodeWithTag("row_appearance_settings")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Appearance & Themes").assertIsDisplayed()
        composeRule.onNodeWithText(AppColorTheme.SUNSET_VIOLET.displayName).assertIsDisplayed()
        composeRule.onNodeWithTag("appearance_theme_preview_dot", useUnmergedTree = true)
            .assertIsDisplayed()

        val globalTop = composeRule.onNodeWithTag("section_header_global")
            .fetchSemanticsNode()
            .positionInRoot.y
        val appearanceTop = composeRule.onNodeWithTag("row_appearance_settings")
            .fetchSemanticsNode()
            .positionInRoot.y
        val telegramTop = composeRule.onNodeWithTag("section_header_telegram")
            .fetchSemanticsNode()
            .positionInRoot.y
        assertTrue(globalTop < appearanceTop)
        assertTrue(appearanceTop < telegramTop)

        composeRule.onNodeWithTag("row_appearance_settings").performClick()
        assertTrue(openedAppearance)
    }

    @Test
    fun appUpdatesSectionDisplaysVersionToggleCheckButtonAndStatusUnderGlobal() {
        val viewModel = SettingsViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            allowlistRepository = allowlistRepository,
            serviceController = serviceController,
            appVersion = "1.8.0",
            appVersionCode = 29,
        )
        var checkClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                SettingsRoute(
                    viewModel = viewModel,
                    onOpenLocalAllowlist = {},
                    updateCheckInProgress = false,
                    updateCheckStatusMessage = "You're up to date",
                    onCheckForUpdates = { checkClicks += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("settings_app_updates_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("App Updates").assertIsDisplayed()
        composeRule.onNodeWithText("SignalGuard v1.8.0 (29)").assertIsDisplayed()

        val globalTop = composeRule.onNodeWithTag("section_header_global")
            .fetchSemanticsNode()
            .positionInRoot.y
        val appUpdatesTop = composeRule.onNodeWithTag("settings_app_updates_card")
            .fetchSemanticsNode()
            .positionInRoot.y
        val telegramTop = composeRule.onNodeWithTag("section_header_telegram")
            .fetchSemanticsNode()
            .positionInRoot.y
        assertTrue(globalTop < appUpdatesTop)
        assertTrue(appUpdatesTop < telegramTop)

        composeRule.onNodeWithTag("switch_auto_update")
            .performScrollTo()
            .assertIsOn()
            .performClick()
        assertFalse(settingsRepository.settings.value.autoCheckUpdatesEnabled)
        composeRule.onNodeWithTag("switch_auto_update").assertIsOff()

        composeRule.onNodeWithText("Beta updates")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Opt in to pre-release builds with experimental features")
            .performScrollTo()
            .assertIsDisplayed()
        assertFalse(settingsRepository.settings.value.includeBetaUpdates)
        composeRule.onNodeWithTag("switch_beta_updates")
            .performScrollTo()
            .assertIsOff()
            .performClick()
        assertTrue(settingsRepository.settings.value.includeBetaUpdates)
        composeRule.onNodeWithTag("switch_beta_updates").assertIsOn()

        composeRule.onNodeWithTag("text_update_check_status")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("You're up to date").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_check_updates")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, checkClicks)
    }

    @Test
    fun aiGifGeneratorSettingsCardUpdatesProviderCountAndApiKeyWithSaveConfirmation() {
        val viewModel = createViewModel()
        val openedUrls = mutableListOf<String>()
        val testUriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUrls.add(uri)
            }
        }

        composeRule.setContent {
            TgSpamShieldTheme {
                CompositionLocalProvider(LocalUriHandler provides testUriHandler) {
                    SettingsRoute(
                        viewModel = viewModel,
                        onOpenLocalAllowlist = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settings_ai_gif_card")
            .performScrollTo()
            .assertIsDisplayed()

        // All 7 provider chips are displayed; Cloudflare is default Free tier
        composeRule.onNodeWithTag("chip_aigif_cloudflare").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chip_aigif_nvidia").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chip_aigif_pollinations").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chip_aigif_aihorde").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chip_aigif_huggingface").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chip_aigif_gemini").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("chip_aigif_fal").performScrollTo().assertIsDisplayed()

        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithTag("badge_aigif_tier").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Free tier · ~230 imgs/day").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("text_aigif_key_status").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No key saved yet").performScrollTo().assertIsDisplayed()

        // Clickable Get API Key button opens Cloudflare URL by default
        composeRule.onNodeWithTag("btn_aigif_get_api_key")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf(AiGifProvider.CLOUDFLARE_FLUX.apiKeyUrl), openedUrls)

        // Save Cloudflare Account ID + API token in one click
        composeRule.onNodeWithTag("input_aigif_account_id")
            .performScrollTo()
            .assertIsDisplayed()
            .performTextReplacement("cf-account-001")
        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("cf-token-002")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals("cf-account-001", settingsRepository.settings.value.aiGifCloudflareAccountId)
        assertEquals("cf-token-002", settingsRepository.settings.value.aiGifCloudflareApiKey)

        // Immediate inline confirmation banner + masked key status + Saved button state
        composeRule.onNodeWithTag("text_aigif_key_saved")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("text_aigif_key_status")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("✓ Key saved (••••-002)")
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("cf-token-002").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Saved ✓")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .assertIsNotEnabled()

        // Editing Account ID re-enables Save button
        composeRule.onNodeWithTag("input_aigif_account_id")
            .performScrollTo()
            .performTextReplacement("cf-account-999")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .assertIsEnabled()
        composeRule.onNodeWithText("Save")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .performClick()
        assertEquals("cf-account-999", settingsRepository.settings.value.aiGifCloudflareAccountId)
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .assertIsNotEnabled()

        // Switch to Hugging Face (HF Pro / Paid) and save token + test Get API Key URL
        composeRule.onNodeWithTag("chip_aigif_huggingface")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.HUGGINGFACE_FLUX, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithTag("badge_aigif_tier").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("HF Pro / Paid").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No key saved yet").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_get_api_key").performScrollTo().performClick()
        assertEquals(AiGifProvider.HUGGINGFACE_FLUX.apiKeyUrl, openedUrls.last())
        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("hf-token-789")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals("hf-token-789", settingsRepository.settings.value.aiGifHuggingFaceApiKey)
        composeRule.onNodeWithTag("text_aigif_key_saved").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ Key saved (••••-789)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_aigif_key").performScrollTo().assertIsNotEnabled()

        // Editing Hugging Face key re-enables Save
        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("hf-token-890")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .assertIsEnabled()

        // Switch to Gemini and save Gemini key
        composeRule.onNodeWithTag("chip_aigif_gemini")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.GEMINI_SPRITE, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithTag("btn_aigif_get_api_key").performScrollTo().performClick()
        assertEquals(AiGifProvider.GEMINI_SPRITE.apiKeyUrl, openedUrls.last())
        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("gemini-key-123")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .performClick()
        assertEquals("gemini-key-123", settingsRepository.settings.value.aiGifGeminiApiKey)
        composeRule.onNodeWithTag("text_aigif_key_saved").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ Key saved (••••-123)").performScrollTo().assertIsDisplayed()

        // Switch count to 4 GIFs
        composeRule.onNodeWithTag("chip_aigif_count_4")
            .performScrollTo()
            .performClick()
        assertEquals(4, settingsRepository.settings.value.aiGifCount)

        // Switch provider to fal.ai and save fal key
        composeRule.onNodeWithTag("chip_aigif_fal")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.FAL_VIDEO, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithTag("btn_aigif_get_api_key").performScrollTo().performClick()
        assertEquals(AiGifProvider.FAL_VIDEO.apiKeyUrl, openedUrls.last())

        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("fal-key-456")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .performClick()
        assertEquals("fal-key-456", settingsRepository.settings.value.aiGifFalApiKey)
        composeRule.onNodeWithTag("text_aigif_key_saved").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ Key saved (••••-456)").performScrollTo().assertIsDisplayed()

        // Switch count back to 3 and provider back to Cloudflare -> saved state persists
        composeRule.onNodeWithTag("chip_aigif_count_3")
            .performScrollTo()
            .performClick()
        assertEquals(3, settingsRepository.settings.value.aiGifCount)

        composeRule.onNodeWithTag("chip_aigif_cloudflare")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithText("✓ Key saved (••••-002)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_aigif_key").performScrollTo().assertIsNotEnabled()

        // Switch to NVIDIA NIM (Free tier · 40 RPM) and save key
        composeRule.onNodeWithTag("chip_aigif_nvidia")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.NVIDIA_FLUX, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithText("Free tier · 40 RPM").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No key saved yet").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_get_api_key").performScrollTo().performClick()
        assertEquals(AiGifProvider.NVIDIA_FLUX.apiKeyUrl, openedUrls.last())
        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("nvapi-token-321")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .performClick()
        assertEquals("nvapi-token-321", settingsRepository.settings.value.aiGifNvidiaApiKey)
        composeRule.onNodeWithText("✓ Key saved (••••-321)").performScrollTo().assertIsDisplayed()

        // Switch to Pollinations (Zero-Key) -> ready status & optional label when blank
        composeRule.onNodeWithTag("chip_aigif_pollinations")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.POLLINATIONS_FREE, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithText("Free · No key needed").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ Ready to use (no API key required)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Optional API Key (works without one)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_get_api_key").performScrollTo().performClick()
        assertEquals(AiGifProvider.POLLINATIONS_FREE.apiKeyUrl, openedUrls.last())

        // Switch to AI Horde (Zero-Key) -> ready status & optional label when blank, plus optional save
        composeRule.onNodeWithTag("chip_aigif_aihorde")
            .performScrollTo()
            .performClick()
        assertEquals(AiGifProvider.AI_HORDE_FREE, settingsRepository.settings.value.aiGifProvider)
        composeRule.onNodeWithText("Free · No key needed").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("✓ Ready to use (no API key required)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Optional API Key (works without one)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_aigif_get_api_key").performScrollTo().performClick()
        assertEquals(AiGifProvider.AI_HORDE_FREE.apiKeyUrl, openedUrls.last())
        composeRule.onNodeWithTag("input_aigif_api_key")
            .performScrollTo()
            .performTextReplacement("horde-key-654")
        composeRule.onNodeWithTag("btn_save_aigif_key")
            .performScrollTo()
            .performClick()
        assertEquals("horde-key-654", settingsRepository.settings.value.aiGifAiHordeApiKey)
        composeRule.onNodeWithText("✓ Key saved (••••-654)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun formatAiGifSavedKeyStatusMasksShortAndLongKeys() {
        assertEquals("No key saved yet", formatAiGifSavedKeyStatus(""))
        assertEquals("No key saved yet", formatAiGifSavedKeyStatus("   "))
        assertEquals(
            "✓ Ready to use (no API key required)",
            formatAiGifSavedKeyStatus("", requiresApiKey = false),
        )
        assertEquals(
            "✓ Ready to use (no API key required)",
            formatAiGifSavedKeyStatus("   ", requiresApiKey = false),
        )
        assertEquals("✓ Key saved (••••)", formatAiGifSavedKeyStatus("abc"))
        assertEquals("✓ Key saved (••••)", formatAiGifSavedKeyStatus("abcd"))
        assertEquals("✓ Key saved (••••5678)", formatAiGifSavedKeyStatus("sk-12345678"))
        assertEquals(
            "✓ Key saved (••••5678)",
            formatAiGifSavedKeyStatus("sk-12345678", requiresApiKey = false),
        )
    }

    @Test
    fun viewModelSaveAiGifCredentialsUpdatesSettingsAndEmitsStatusMessage() {
        val viewModel = createViewModel()
        viewModel.saveAiGifCredentials(
            provider = AiGifProvider.CLOUDFLARE_FLUX,
            apiKey = "  cf-secret-1234  ",
            cloudflareAccountId = "  acct-999  ",
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("acct-999", settingsRepository.settings.value.aiGifCloudflareAccountId)
        assertEquals("cf-secret-1234", settingsRepository.settings.value.aiGifCloudflareApiKey)
        assertEquals("✓ Saved Cloudflare AI (FLUX) API key", viewModel.uiState.value.statusMessage)

        viewModel.dismissStatusMessage()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(null, viewModel.uiState.value.statusMessage)
    }

    private fun createViewModel(appVersion: String = "0.1.0"): SettingsViewModel {
        return SettingsViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            allowlistRepository = allowlistRepository,
            serviceController = serviceController,
            appVersion = appVersion,
        )
    }

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry
    }
}
