package com.tgspamshield.ui.settings

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.repository.InMemorySmsRuleRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsAddressNormalizer
import com.tgspamshield.domain.sms.SmsBlockedSender
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType
import com.tgspamshield.domain.sms.SmsProcessor
import com.tgspamshield.fakes.FakeIncomingSmsNotifier
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.service.ShieldServiceController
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
class SmsSettingsScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var smsRuleRepository: InMemorySmsRuleRepository
    private lateinit var fakeSmsStore: FakeSmsStore
    private lateinit var blockedEventRepository: InMemoryBlockedEventRepository
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var smsProcessor: SmsProcessor

    @Before
    fun setUp() {
        smsRuleRepository = InMemorySmsRuleRepository()
        fakeSmsStore = FakeSmsStore()
        blockedEventRepository = InMemoryBlockedEventRepository()
        settingsRepository = InMemorySettingsRepository(
            ShieldSettings(
                onboardingCompleted = true,
                smsProtectionEnabled = true,
                smsSkipSavedContacts = true,
            ),
        )
        smsProcessor = SmsProcessor(
            smsRuleRepository = smsRuleRepository,
            smsStore = fakeSmsStore,
            blockedEventRepository = blockedEventRepository,
            settingsRepository = settingsRepository,
            incomingSmsNotifier = FakeIncomingSmsNotifier(),
        )
    }

    @Test
    fun smsRulesScreenAddsRuleValidatesRegexTestsSampleMessageTogglesAndDeletes() {
        val viewModel = SmsRulesViewModel(
            smsRuleRepository = smsRuleRepository,
            smsProcessor = smsProcessor,
            nowEpochMs = { 1_735_000_000_000L },
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsRulesRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("sms_rules_list")
            .performScrollToNode(hasText("No SMS filter rules yet"))
        composeRule.onNodeWithText("No SMS filter rules yet").assertIsDisplayed()

        // Open Add Rule dialog, check invalid regex validation
        composeRule.onNodeWithTag("btn_add_sms_rule").performClick()
        composeRule.onNodeWithTag("btn_save_sms_rule").assertIsNotEnabled()

        composeRule.onNodeWithTag("chip_match_regex").performClick()
        composeRule.onNodeWithTag("input_sms_rule_pattern").performTextInput("[unclosed")
        composeRule.onNodeWithTag("text_regex_error", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_sms_rule").assertIsNotEnabled()

        // Switch to valid Contains rule and save
        composeRule.onNodeWithTag("chip_match_contains").performClick()
        composeRule.onNodeWithTag("input_sms_rule_pattern").performTextReplacement("cash offer")
        composeRule.onNodeWithTag("chip_action_delete_mute").performClick()
        composeRule.onNodeWithTag("btn_save_sms_rule").assertIsEnabled().performClick()

        val savedRule = runBlocking { smsRuleRepository.getRules().single() }
        assertEquals("cash offer", savedRule.pattern)
        assertEquals(SmsMatchType.CONTAINS, savedRule.matchType)
        assertEquals(SmsAction.DELETE_AND_MUTE, savedRule.action)
        assertTrue(savedRule.enabled)

        composeRule.onNodeWithTag("sms_rule_card_${savedRule.id}").assertIsDisplayed()

        // Live sample message tester: Allowed vs Would Delete & Mute
        composeRule.onNodeWithTag("sms_rules_list")
            .performScrollToNode(hasTestTag("card_sms_rule_tester"))
        composeRule.onNodeWithTag("input_sms_test_body").performTextInput("See you at 5pm")
        composeRule.onNodeWithTag("text_sms_test_verdict")
            .assertIsDisplayed()
            .assertTextEquals("Allowed")

        composeRule.onNodeWithTag("input_sms_test_body")
            .performTextReplacement("Instant cash offer for 123 Oak St")
        composeRule.onNodeWithTag("text_sms_test_verdict")
            .assertIsDisplayed()
            .assertTextEquals("Would Delete & Mute (Rule: cash offer)")

        // Toggle rule off -> sample message becomes Allowed
        composeRule.onNodeWithTag("sms_rules_list")
            .performScrollToNode(hasTestTag("sms_rule_card_${savedRule.id}"))
        composeRule.onNodeWithTag("switch_sms_rule_${savedRule.id}")
            .assertIsOn()
            .performClick()
        composeRule.onNodeWithTag("switch_sms_rule_${savedRule.id}").assertIsOff()
        assertFalse(runBlocking { smsRuleRepository.getRules().single().enabled })
        composeRule.onNodeWithTag("sms_rules_list")
            .performScrollToNode(hasTestTag("card_sms_rule_tester"))
        composeRule.onNodeWithTag("text_sms_test_verdict").assertTextEquals("Allowed")

        // Delete rule -> back to empty state
        composeRule.onNodeWithTag("sms_rules_list")
            .performScrollToNode(hasTestTag("sms_rule_card_${savedRule.id}"))
        composeRule.onNodeWithTag("btn_delete_sms_rule_${savedRule.id}").performClick()
        assertTrue(runBlocking { smsRuleRepository.getRules().isEmpty() })
        composeRule.onNodeWithTag("sms_rules_list")
            .performScrollToNode(hasText("No SMS filter rules yet"))
        composeRule.onNodeWithText("No SMS filter rules yet").assertIsDisplayed()
    }

    @Test
    fun blockedSmsSendersScreenListsUnblocksAndShowsEmptyState() {
        val normalized = SmsAddressNormalizer.normalize("+15550100")
        runBlocking {
            smsRuleRepository.blockSender(
                SmsBlockedSender(
                    normalizedAddress = normalized,
                    displayAddress = "+15550100",
                    reason = "Rule: cash offer",
                    blockedAtEpochMs = 1_735_000_000_000L,
                ),
            )
        }
        val viewModel = SmsRulesViewModel(
            smsRuleRepository = smsRuleRepository,
            smsProcessor = smsProcessor,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                BlockedSmsSendersRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("+15550100").assertIsDisplayed()
        composeRule.onNodeWithText("Rule: cash offer").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_unblock_sms_$normalized").performClick()

        assertFalse(runBlocking { smsRuleRepository.isSenderBlocked(normalized) })
        assertEquals(listOf("+15550100"), fakeSmsStore.systemBlockedRemoved)
        composeRule.onNodeWithText("No blocked SMS senders yet").assertIsDisplayed()
    }

    @Test
    fun settingsSmsProtectionSectionShowsDefaultStatusTogglesCountsAndCallbacks() {
        runBlocking {
            smsRuleRepository.upsert(SmsFilterRule(pattern = "cash offer"))
            smsRuleRepository.upsert(SmsFilterRule(pattern = "123 oak st"))
            smsRuleRepository.blockSender(
                SmsBlockedSender(
                    normalizedAddress = "5550199",
                    displayAddress = "+15550199",
                    reason = "Rule: cash offer",
                    blockedAtEpochMs = 1_735_000_000_000L,
                ),
            )
        }

        val fakeTelegramClient = FakeTelegramClient()
        fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
        fakeTelegramClient.connectionStateFlow.value = ConnectionState.CONNECTED

        val viewModel = SettingsViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            allowlistRepository = InMemoryAllowlistRepository(),
            serviceController = object : ShieldServiceController {
                override fun startProtectionService(): Boolean = true
                override fun stopProtectionService() = Unit
            },
            smsRuleRepository = smsRuleRepository,
        )

        var defaultClicked = 0
        var rulesClicked = 0
        var blockedClicked = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                val state by viewModel.uiState.collectAsState()
                SettingsContent(
                    uiState = state,
                    onAllowMutualGroupMembersChange = {},
                    onOpenLocalAllowlist = {},
                    onAutoLeaveStrangerGroupsChange = {},
                    onBlockStrangerGroupInviterChange = {},
                    onRestrictInvitePrivacy = {},
                    onRequestLogOut = {},
                    onDismissLogOutDialog = {},
                    onConfirmLogOut = {},
                    isDefaultSmsApp = false,
                    onRequestDefaultSmsApp = { defaultClicked += 1 },
                    onSmsProtectionEnabledChange = viewModel::setSmsProtectionEnabled,
                    onSmsSkipSavedContactsChange = viewModel::setSmsSkipSavedContacts,
                    onOpenSmsFilterRules = { rulesClicked += 1 },
                    onOpenBlockedSmsSenders = { blockedClicked += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("btn_settings_set_default_sms")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, defaultClicked)

        composeRule.onNodeWithTag("row_sms_filter_rules")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText("2 rules").assertIsDisplayed()
        assertEquals(1, rulesClicked)

        composeRule.onNodeWithTag("row_blocked_sms_senders")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText("1 blocked").assertIsDisplayed()
        assertEquals(1, blockedClicked)
    }

    @Test
    fun settingsRouteDisplaysActiveDefaultSmsAndTogglesSmsPreferences() {
        val fakeTelegramClient = FakeTelegramClient()
        fakeTelegramClient.authStateFlow.value = AuthState.Ready(fakeTelegramClient.currentUser)
        fakeTelegramClient.connectionStateFlow.value = ConnectionState.CONNECTED

        val viewModel = SettingsViewModel(
            telegramClient = fakeTelegramClient,
            settingsRepository = settingsRepository,
            allowlistRepository = InMemoryAllowlistRepository(),
            serviceController = object : ShieldServiceController {
                override fun startProtectionService(): Boolean = true
                override fun stopProtectionService() = Unit
            },
            smsRuleRepository = smsRuleRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                val state by viewModel.uiState.collectAsState()
                SettingsContent(
                    uiState = state,
                    onAllowMutualGroupMembersChange = {},
                    onOpenLocalAllowlist = {},
                    onAutoLeaveStrangerGroupsChange = {},
                    onBlockStrangerGroupInviterChange = {},
                    onRestrictInvitePrivacy = {},
                    onRequestLogOut = {},
                    onDismissLogOutDialog = {},
                    onConfirmLogOut = {},
                    isDefaultSmsApp = true,
                    onSmsProtectionEnabledChange = viewModel::setSmsProtectionEnabled,
                    onSmsSkipSavedContactsChange = viewModel::setSmsSkipSavedContacts,
                )
            }
        }

        assertEquals(
            0,
            composeRule.onAllNodesWithTag("btn_settings_set_default_sms").fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithText("Active").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("switch_sms_protection")
            .performScrollTo()
            .assertIsOn()
            .performClick()
        composeRule.onNodeWithTag("switch_sms_protection").assertIsOff()
        assertFalse(settingsRepository.settings.value.smsProtectionEnabled)

        composeRule.onNodeWithTag("switch_sms_skip_contacts")
            .performScrollTo()
            .assertIsOn()
            .performClick()
        composeRule.onNodeWithTag("switch_sms_skip_contacts").assertIsOff()
        assertFalse(settingsRepository.settings.value.smsSkipSavedContacts)
    }
}
