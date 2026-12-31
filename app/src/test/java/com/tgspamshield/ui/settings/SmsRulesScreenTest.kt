package com.tgspamshield.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.repository.InMemorySmsRuleRepository
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType
import com.tgspamshield.domain.sms.SmsProcessor
import com.tgspamshield.fakes.FakeIncomingSmsNotifier
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SmsRulesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var smsRuleRepository: InMemorySmsRuleRepository
    private lateinit var settingsRepository: InMemorySettingsRepository
    private lateinit var smsProcessor: SmsProcessor

    @Before
    fun setUp() {
        smsRuleRepository = InMemorySmsRuleRepository()
        settingsRepository = InMemorySettingsRepository(
            ShieldSettings(
                onboardingCompleted = true,
                smsProtectionEnabled = true,
                smsSkipSavedContacts = true,
            ),
        )
        smsProcessor = SmsProcessor(
            smsRuleRepository = smsRuleRepository,
            smsStore = FakeSmsStore(),
            blockedEventRepository = InMemoryBlockedEventRepository(),
            settingsRepository = settingsRepository,
            incomingSmsNotifier = FakeIncomingSmsNotifier(),
        )
    }

    @Test
    fun liveRuleTesterShowsWouldDeleteAndAllowedAndRespectsAllowAndBlockLists() {
        runBlocking {
            smsRuleRepository.upsert(
                SmsFilterRule(
                    pattern = "free prize",
                    matchType = SmsMatchType.CONTAINS,
                    action = SmsAction.DELETE,
                    enabled = true,
                ),
            )
        }
        val viewModel = SmsRulesViewModel(
            smsRuleRepository = smsRuleRepository,
            smsProcessor = smsProcessor,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsRulesRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("card_sms_rule_tester").assertIsDisplayed()

        // Non-matching message -> Allowed
        composeRule.onNodeWithTag("input_sms_test_body").performTextInput("Dinner at 7pm")
        composeRule.onNodeWithTag("text_sms_test_verdict")
            .assertIsDisplayed()
            .assertTextContains("Allowed")

        // Matching Delete rule -> Would Delete
        composeRule.onNodeWithTag("input_sms_test_body").performTextReplacement("Claim your free prize now")
        composeRule.onNodeWithTag("text_sms_test_verdict")
            .assertIsDisplayed()
            .assertTextContains("Would Delete", substring = true)

        // Add sender to Always Allow -> overrides rule -> Allowed
        runBlocking { settingsRepository.addSmsAllowedSender("5551234567") }
        composeRule.onNodeWithTag("input_sms_test_sender").performTextInput("+1 (555) 123-4567")
        composeRule.onNodeWithTag("text_sms_test_verdict")
            .assertIsDisplayed()
            .assertTextContains("Allowed", substring = true)

        // Switch sender to blocked sender with benign message -> Would Delete & Mute
        runBlocking { settingsRepository.addSmsBlockedSender("+15559990000") }
        composeRule.onNodeWithTag("input_sms_test_sender").performTextReplacement("5559990000")
        composeRule.onNodeWithTag("input_sms_test_body").performTextReplacement("Normal text")
        composeRule.onNodeWithTag("text_sms_test_verdict")
            .assertIsDisplayed()
            .assertTextContains("Would Delete & Mute", substring = true)
    }

    @Test
    fun invalidRegexShowsTextRegexErrorAndDisablesSave() {
        val viewModel = SmsRulesViewModel(
            smsRuleRepository = smsRuleRepository,
            smsProcessor = smsProcessor,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsRulesRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("btn_add_sms_rule").performClick()
        composeRule.onNodeWithTag("chip_match_regex").performClick()
        composeRule.onNodeWithTag("input_sms_rule_pattern").performTextInput("[unclosed(")

        composeRule.onNodeWithTag("text_regex_error", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_sms_rule").assertIsNotEnabled()

        composeRule.onNodeWithTag("input_sms_rule_pattern").performTextReplacement("""\bpromo\b""")
        assertEquals(0, composeRule.onAllNodesWithTag("text_regex_error", useUnmergedTree = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("btn_save_sms_rule").assertIsEnabled().performClick()

        val saved = runBlocking { smsRuleRepository.getRules().single() }
        assertEquals(SmsMatchType.REGEX, saved.matchType)
        assertEquals("""\bpromo\b""", saved.pattern)
    }

    @Test
    fun senderListsSectionAddsAndRemovesAllowedAndBlockedSenders() {
        val viewModel = SmsRulesViewModel(
            smsRuleRepository = smsRuleRepository,
            smsProcessor = smsProcessor,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                SmsRulesRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("section_sms_sender_lists").performScrollTo().assertIsDisplayed()

        // Add allowed sender
        composeRule.onNodeWithTag("btn_add_allowed_sender").performClick()
        composeRule.onNodeWithTag("input_sms_sender_entry").performTextInput("MyBank")
        composeRule.onNodeWithTag("btn_confirm_sms_sender").assertIsEnabled().performClick()

        assertEquals(setOf("MYBANK"), settingsRepository.settings.value.smsAllowedSenders)
        composeRule.onNodeWithTag("chip_allowed_sender_MYBANK").assertIsDisplayed()

        // Add blocked sender
        composeRule.onNodeWithTag("btn_add_blocked_sender").performClick()
        composeRule.onNodeWithTag("input_sms_sender_entry").performTextInput("+1 (555) 888-7777")
        composeRule.onNodeWithTag("btn_confirm_sms_sender").assertIsEnabled().performClick()

        assertEquals(setOf("+15558887777"), settingsRepository.settings.value.smsBlockedSenders)
        composeRule.onNodeWithTag("chip_blocked_sender_+15558887777").assertIsDisplayed()

        // Remove allowed and blocked senders
        composeRule.onNodeWithTag("chip_allowed_sender_MYBANK").performClick()
        composeRule.onNodeWithTag("chip_blocked_sender_+15558887777").performClick()

        assertTrue(settingsRepository.settings.value.smsAllowedSenders.isEmpty())
        assertTrue(settingsRepository.settings.value.smsBlockedSenders.isEmpty())
    }
}
