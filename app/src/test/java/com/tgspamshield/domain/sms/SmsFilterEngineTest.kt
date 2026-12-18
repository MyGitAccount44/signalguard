package com.tgspamshield.domain.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsFilterEngineTest {

    private val engine = SmsFilterEngine()

    private fun sms(
        address: String = "+15550100",
        body: String = "Hello",
        timestampEpochMs: Long = 1_700_000_000_000L,
    ) = IncomingSms(
        address = address,
        body = body,
        timestampEpochMs = timestampEpochMs,
    )

    @Test
    fun addressNormalizerHandlesUsFormatsAlphanumericShortCodesAndInternational() {
        assertEquals("5551234567", SmsAddressNormalizer.normalize("(555) 123-4567"))
        assertEquals("5551234567", SmsAddressNormalizer.normalize("+15551234567"))
        assertEquals("5551234567", SmsAddressNormalizer.normalize("15551234567"))
        assertEquals("mybank", SmsAddressNormalizer.normalize("MyBank"))
        assertEquals("12345", SmsAddressNormalizer.normalize("12345"))
        assertEquals("", SmsAddressNormalizer.normalize("   "))
        assertEquals("", SmsAddressNormalizer.normalize(""))
        assertEquals("+442079460958", SmsAddressNormalizer.normalize("+442079460958"))
    }

    @Test
    fun protectionDisabledAllowsRegardlessOfBlockedSenderOrRules() {
        val rules = listOf(
            SmsFilterRule(id = 1L, pattern = "cash offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE),
        )

        val decision = engine.evaluate(
            sms = sms(body = "We have a cash offer for 123 Oak St"),
            rules = rules,
            isSenderBlocked = true,
            isSavedContact = false,
            smsProtectionEnabled = false,
            skipSavedContacts = false,
        )

        assertEquals(SmsFilterDecision.Allow("sms_protection_disabled"), decision)
    }

    @Test
    fun savedContactBypassRespectsToggleAndBeatsBlockedSenderWhenEnabled() {
        val rules = listOf(
            SmsFilterRule(id = 1L, pattern = "cash offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE),
        )

        val bypassed = engine.evaluate(
            sms = sms(body = "cash offer"),
            rules = rules,
            isSenderBlocked = true,
            isSavedContact = true,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )
        assertEquals(SmsFilterDecision.Allow("saved_contact"), bypassed)

        val evaluatedWhenSkipOff = engine.evaluate(
            sms = sms(body = "cash offer"),
            rules = rules,
            isSenderBlocked = false,
            isSavedContact = true,
            smsProtectionEnabled = true,
            skipSavedContacts = false,
        )
        assertEquals(
            SmsFilterDecision.Match(
                action = SmsAction.DELETE,
                reason = "sms_rule:contains",
                ruleId = 1L,
                matchedPattern = "cash offer",
            ),
            evaluatedWhenSkipOff,
        )

        val blockedWhenSkipOff = engine.evaluate(
            sms = sms(body = "Regular message"),
            rules = rules,
            isSenderBlocked = true,
            isSavedContact = true,
            smsProtectionEnabled = true,
            skipSavedContacts = false,
        )
        assertEquals(
            SmsFilterDecision.Match(
                action = SmsAction.DELETE_AND_MUTE,
                reason = "blocked_sender",
            ),
            blockedWhenSkipOff,
        )
    }

    @Test
    fun containsMatchesCaseInsensitively() {
        val rules = listOf(
            SmsFilterRule(id = 10L, pattern = "Cash Offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.MUTE),
        )

        val decision = engine.evaluate(
            sms = sms(body = "Interested in a CASH OFFER on 123 Oak St?"),
            rules = rules,
            isSenderBlocked = false,
            isSavedContact = false,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )

        assertEquals(
            SmsFilterDecision.Match(
                action = SmsAction.MUTE,
                reason = "sms_rule:contains",
                ruleId = 10L,
                matchedPattern = "Cash Offer",
            ),
            decision,
        )
    }

    @Test
    fun regexMatchesCaseInsensitivelyAndAcrossNewlines() {
        val rules = listOf(
            SmsFilterRule(
                id = 5L,
                pattern = "123 oak st.*cash offer",
                matchType = SmsMatchType.REGEX,
                action = SmsAction.DELETE_AND_MUTE,
            ),
        )

        val decision = engine.evaluate(
            sms = sms(body = "Hi,\nRegarding 123 OAK ST\nWe can make a CASH OFFER today."),
            rules = rules,
            isSenderBlocked = false,
            isSavedContact = false,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )

        assertEquals(
            SmsFilterDecision.Match(
                action = SmsAction.DELETE_AND_MUTE,
                reason = "sms_rule:regex",
                ruleId = 5L,
                matchedPattern = "123 oak st.*cash offer",
            ),
            decision,
        )
    }

    @Test
    fun invalidRegexDoesNotThrowAndFallsThroughToNextRuleOrAllow() {
        val invalidOnly = listOf(
            SmsFilterRule(id = 1L, pattern = "[unclosed", matchType = SmsMatchType.REGEX, action = SmsAction.DELETE),
        )
        val allowed = engine.evaluate(
            sms = sms(body = "[unclosed text"),
            rules = invalidOnly,
            isSenderBlocked = false,
            isSavedContact = false,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )
        assertEquals(SmsFilterDecision.Allow("no_matching_rule"), allowed)

        val invalidThenValid = listOf(
            SmsFilterRule(id = 1L, pattern = "(broken", matchType = SmsMatchType.REGEX, action = SmsAction.DELETE),
            SmsFilterRule(id = 2L, pattern = "cash offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.MUTE),
        )
        val matched = engine.evaluate(
            sms = sms(body = "Quick cash offer"),
            rules = invalidThenValid,
            isSenderBlocked = false,
            isSavedContact = false,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )
        assertEquals(
            SmsFilterDecision.Match(
                action = SmsAction.MUTE,
                reason = "sms_rule:contains",
                ruleId = 2L,
                matchedPattern = "cash offer",
            ),
            matched,
        )
    }

    @Test
    fun disabledAndBlankRulesAreSkippedAndFirstMatchByIdAscWins() {
        val rules = listOf(
            SmsFilterRule(id = 30L, pattern = "cash", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE_AND_MUTE),
            SmsFilterRule(id = 5L, pattern = "cash", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE, enabled = false),
            SmsFilterRule(id = 8L, pattern = "   ", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE, enabled = true),
            SmsFilterRule(id = 12L, pattern = "cash", matchType = SmsMatchType.CONTAINS, action = SmsAction.MUTE),
        )

        val decision = engine.evaluate(
            sms = sms(body = "Fast cash for 123 Oak St"),
            rules = rules,
            isSenderBlocked = false,
            isSavedContact = false,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )

        assertEquals(
            SmsFilterDecision.Match(
                action = SmsAction.MUTE,
                reason = "sms_rule:contains",
                ruleId = 12L,
                matchedPattern = "cash",
            ),
            decision,
        )
    }

    @Test
    fun allActionsAreReturnedAndNoMatchAllows() {
        for (action in SmsAction.entries) {
            val decision = engine.evaluate(
                sms = sms(body = "promo"),
                rules = listOf(SmsFilterRule(id = 1L, pattern = "promo", action = action)),
                isSenderBlocked = false,
                isSavedContact = false,
                smsProtectionEnabled = true,
                skipSavedContacts = true,
            )
            assertEquals(action, (decision as SmsFilterDecision.Match).action)
        }

        val noMatch = engine.evaluate(
            sms = sms(body = "Dinner at 7?"),
            rules = listOf(SmsFilterRule(id = 1L, pattern = "cash offer", action = SmsAction.DELETE)),
            isSenderBlocked = false,
            isSavedContact = false,
            smsProtectionEnabled = true,
            skipSavedContacts = true,
        )
        assertEquals(SmsFilterDecision.Allow("no_matching_rule"), noMatch)
    }

    @Test
    fun validatePatternChecksBlankAndRegexSyntax() {
        assertEquals("Pattern cannot be empty.", engine.validatePattern("", SmsMatchType.CONTAINS))
        assertEquals("Pattern cannot be empty.", engine.validatePattern("   ", SmsMatchType.REGEX))

        assertNull(engine.validatePattern("cash offer", SmsMatchType.CONTAINS))
        assertNull(engine.validatePattern("[unclosed", SmsMatchType.CONTAINS))
        assertNull(engine.validatePattern("""\b123\s+oak\s+st\b""", SmsMatchType.REGEX))

        val regexError = engine.validatePattern("[unclosed", SmsMatchType.REGEX)
        assertNotNull(regexError)
        assertTrue(regexError!!.startsWith("Invalid regex: "))
    }
}
