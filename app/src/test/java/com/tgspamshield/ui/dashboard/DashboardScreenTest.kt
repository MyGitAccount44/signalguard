package com.tgspamshield.ui.dashboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.theme.TgSpamShieldTheme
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
class DashboardScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var fakeTelegramClient: FakeTelegramClient
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var blockedEventRepository: InMemoryBlockedEventRepository

    private val fixedNowEpochMs = 10_000_000_000L

    @Before
    fun setUp() {
        fakeTelegramClient = FakeTelegramClient()
        settingsRepository = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                onboardingCompleted = true,
            ),
        )
        blockedEventRepository = InMemoryBlockedEventRepository()
    }

    @Test
    fun connectionStatusPillTransitionsAcrossAllStates() {
        fakeTelegramClient.connectionStateFlow.value = ConnectionState.CONNECTED
        val viewModel = DashboardViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            blockedEventRepository = blockedEventRepository,
            nowEpochMs = { fixedNowEpochMs },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                DashboardRoute(
                    viewModel = viewModel,
                    isBatteryExemptOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_status_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Connected & Protecting").assertIsDisplayed()

        composeRule.runOnIdle {
            runBlocking { settingsRepository.setEnforcementMode(EnforcementMode.SHADOW) }
        }
        composeRule.onNodeWithText("Shadow Mode Active").assertIsDisplayed()

        composeRule.runOnIdle {
            fakeTelegramClient.connectionStateFlow.value = ConnectionState.CONNECTING
        }
        composeRule.onNodeWithText("Reconnecting...").assertIsDisplayed()

        composeRule.runOnIdle {
            runBlocking { settingsRepository.setProtectionEnabled(false) }
        }
        composeRule.onNodeWithText("Paused").assertIsDisplayed()
    }

    @Test
    fun masterProtectionSwitchUpdatesSettingsRepository() {
        val viewModel = DashboardViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            blockedEventRepository = blockedEventRepository,
            nowEpochMs = { fixedNowEpochMs },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                DashboardRoute(
                    viewModel = viewModel,
                    isBatteryExemptOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_master_switch")
            .performScrollTo()
            .assertIsOn()
            .performClick()

        assertFalse(settingsRepository.settings.value.protectionEnabled)
        composeRule.onNodeWithTag("dashboard_master_switch").assertIsOff()

        composeRule.onNodeWithTag("dashboard_master_switch").performClick()

        assertTrue(settingsRepository.settings.value.protectionEnabled)
        composeRule.onNodeWithTag("dashboard_master_switch").assertIsOn()
    }

    @Test
    fun enforcementModeSelectorSwitchesBetweenAllModes() {
        val viewModel = DashboardViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            blockedEventRepository = blockedEventRepository,
            nowEpochMs = { fixedNowEpochMs },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                DashboardRoute(
                    viewModel = viewModel,
                    isBatteryExemptOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("mode_block_and_delete")
            .performScrollTo()
            .assertIsSelected()

        composeRule.onNodeWithTag("mode_archive_and_mute")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        assertEquals(
            EnforcementMode.ARCHIVE_AND_MUTE,
            settingsRepository.settings.value.enforcementMode,
        )

        composeRule.onNodeWithTag("mode_shadow")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        assertEquals(
            EnforcementMode.SHADOW,
            settingsRepository.settings.value.enforcementMode,
        )

        composeRule.onNodeWithTag("mode_block_and_delete")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        assertEquals(
            EnforcementMode.BLOCK_AND_DELETE,
            settingsRepository.settings.value.enforcementMode,
        )
    }

    @Test
    fun weeklyAndTotalStatsDisplayAccurateCounts() {
        runBlocking {
            blockedEventRepository.insert(
                sampleEvent(createdAtEpochMs = fixedNowEpochMs - 1_000L),
            )
            blockedEventRepository.insert(
                sampleEvent(createdAtEpochMs = fixedNowEpochMs - 2 * BlockedEventRepository.MILLIS_PER_DAY),
            )
            blockedEventRepository.insert(
                sampleEvent(createdAtEpochMs = fixedNowEpochMs - 10 * BlockedEventRepository.MILLIS_PER_DAY),
            )
        }

        val viewModel = DashboardViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            blockedEventRepository = blockedEventRepository,
            nowEpochMs = { fixedNowEpochMs },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                DashboardRoute(
                    viewModel = viewModel,
                    isBatteryExemptOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("stats_weekly_count")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("2")

        composeRule.onNodeWithTag("stats_total_count")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("3")
    }

    @Test
    fun batteryOptimizationBannerShowsWhenNotExemptInvokesFixAndHidesWhenExempt() {
        val viewModel = DashboardViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            blockedEventRepository = blockedEventRepository,
            nowEpochMs = { fixedNowEpochMs },
        )

        var isBatteryExempt by mutableStateOf(false)
        var fixClicks = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                DashboardRoute(
                    viewModel = viewModel,
                    isBatteryExemptOverride = isBatteryExempt,
                    onFixBatteryOptimizationOverride = {
                        fixClicks += 1
                    },
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_battery_banner")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("dashboard_battery_fix_button")
            .performScrollTo()
            .performClick()

        assertEquals(1, fixClicks)

        composeRule.runOnIdle {
            isBatteryExempt = true
        }

        assertEquals(
            0,
            composeRule.onAllNodesWithTag("dashboard_battery_banner").fetchSemanticsNodes().size,
        )
    }

    private fun sampleEvent(createdAtEpochMs: Long): BlockedEvent = BlockedEvent(
        eventType = EventType.STRANGER_DM,
        chatId = 5000L + createdAtEpochMs,
        senderUserId = 6000L + createdAtEpochMs,
        senderDisplayName = "Spammer",
        senderUsername = "spammer",
        chatTitle = null,
        messageSnippet = "Buy crypto now",
        actionTaken = ActionTaken.BLOCKED_AND_DELETED,
        reason = "stranger_dm",
        unblocked = false,
        createdAtEpochMs = createdAtEpochMs,
    )
}
