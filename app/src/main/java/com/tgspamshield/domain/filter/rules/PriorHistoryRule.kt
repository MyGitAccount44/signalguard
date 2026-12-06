package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent

class PriorHistoryRule : MessageFilterRule {
    override val name: String = "prior_history"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        return if (ctx.hasPriorOutgoingMessage(event.chatId, event.hasReadOutboxHistory)) {
            RuleResult.Allow("prior_history")
        } else {
            RuleResult.Continue
        }
    }
}
