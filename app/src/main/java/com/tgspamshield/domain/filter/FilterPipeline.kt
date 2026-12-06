package com.tgspamshield.domain.filter

import com.tgspamshield.domain.filter.rules.ContactRule
import com.tgspamshield.domain.filter.rules.LocalAllowlistRule
import com.tgspamshield.domain.filter.rules.MutualGroupRule
import com.tgspamshield.domain.filter.rules.PriorHistoryRule
import com.tgspamshield.domain.filter.rules.ProtectionEnabledRule
import com.tgspamshield.domain.filter.rules.StartedBotRule
import com.tgspamshield.domain.filter.rules.StrangerFallbackRule
import com.tgspamshield.domain.filter.rules.SystemAndSelfRule
import com.tgspamshield.domain.filter.rules.TimestampGuardRule
import com.tgspamshield.domain.model.FilterDecision
import com.tgspamshield.domain.model.PrivateMessageEvent

class FilterPipeline(
    val rules: List<MessageFilterRule> = defaultRules(),
) {
    suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): FilterDecision {
        for (rule in rules) {
            when (val result = rule.evaluate(event, ctx)) {
                RuleResult.Continue -> continue
                is RuleResult.Allow -> return FilterDecision.Allow(result.reason)
                is RuleResult.Enforce -> return FilterDecision.Enforce(
                    mode = ctx.settings.enforcementMode,
                    reason = result.reason,
                )
            }
        }
        return FilterDecision.Allow("no_matching_rule")
    }

    companion object {
        fun defaultRules(): List<MessageFilterRule> = listOf(
            ProtectionEnabledRule(),
            TimestampGuardRule(),
            SystemAndSelfRule(),
            LocalAllowlistRule(),
            ContactRule(),
            StartedBotRule(),
            PriorHistoryRule(),
            MutualGroupRule(),
            StrangerFallbackRule(),
        )
    }
}
