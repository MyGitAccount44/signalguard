package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent

class ProtectionEnabledRule : MessageFilterRule {
    override val name: String = "protection_enabled"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        return if (!ctx.settings.protectionEnabled) {
            RuleResult.Allow("protection_disabled")
        } else {
            RuleResult.Continue
        }
    }
}
