package com.tgspamshield.domain.sms

import java.util.regex.PatternSyntaxException

class SmsFilterEngine {

    fun evaluate(
        sms: IncomingSms,
        rules: List<SmsFilterRule>,
        isSenderBlocked: Boolean,
        isSavedContact: Boolean,
        smsProtectionEnabled: Boolean,
        skipSavedContacts: Boolean,
        allowedSenders: Set<String> = emptySet(),
        blockedSenders: Set<String> = emptySet(),
    ): SmsFilterDecision {
        if (!smsProtectionEnabled) {
            return SmsFilterDecision.Allow("sms_protection_disabled")
        }
        if (isSmsSenderInList(sms.address, allowedSenders)) {
            return SmsFilterDecision.Allow("allowed_sender")
        }
        if (isSmsSenderInList(sms.address, blockedSenders)) {
            return SmsFilterDecision.Match(
                action = SmsAction.DELETE_AND_MUTE,
                reason = "Blocked sender",
            )
        }
        if (skipSavedContacts && isSavedContact) {
            return SmsFilterDecision.Allow("saved_contact")
        }
        if (isSenderBlocked) {
            return SmsFilterDecision.Match(
                action = SmsAction.DELETE_AND_MUTE,
                reason = "blocked_sender",
            )
        }

        for (rule in rules.sortedBy { it.id }) {
            if (!rule.enabled || rule.pattern.isBlank()) {
                continue
            }
            val matched = when (rule.matchType) {
                SmsMatchType.CONTAINS -> sms.body.contains(rule.pattern, ignoreCase = true)
                SmsMatchType.REGEX -> try {
                    val regex = Regex(
                        rule.pattern,
                        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
                    )
                    regex.containsMatchIn(sms.body)
                } catch (_: PatternSyntaxException) {
                    false
                } catch (_: IllegalArgumentException) {
                    false
                }
            }
            if (matched) {
                return SmsFilterDecision.Match(
                    action = rule.action,
                    reason = "sms_rule:${rule.matchType.name.lowercase()}",
                    ruleId = rule.id,
                    matchedPattern = rule.pattern,
                )
            }
        }

        return SmsFilterDecision.Allow("no_matching_rule")
    }

    fun validatePattern(pattern: String, matchType: SmsMatchType): String? {
        if (pattern.isBlank()) {
            return "Pattern cannot be empty."
        }
        if (matchType == SmsMatchType.REGEX) {
            return validateRegexPattern(pattern)
        }
        return null
    }
}

fun validateRegexPattern(pattern: String): String? {
    if (pattern.isBlank()) {
        return "Pattern cannot be empty."
    }
    return try {
        Regex(pattern)
        null
    } catch (e: PatternSyntaxException) {
        "Invalid regex: ${e.message ?: "syntax error"}"
    } catch (e: IllegalArgumentException) {
        "Invalid regex: ${e.message ?: "syntax error"}"
    }
}

