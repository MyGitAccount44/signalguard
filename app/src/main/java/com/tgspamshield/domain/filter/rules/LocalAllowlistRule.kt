package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent

class LocalAllowlistRule : MessageFilterRule {
    override val name: String = "local_allowlist"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        return if (ctx.isLocallyAllowed(event.senderUserId)) {
            RuleResult.Allow("local_allowlist")
        } else {
            RuleResult.Continue
        }
    }
}
