package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent

class ContactRule : MessageFilterRule {
    override val name: String = "contact"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        val user = ctx.senderProfile(event.senderUserId)
        return if (user != null && (user.isContact || user.isMutualContact)) {
            RuleResult.Allow("telegram_contact")
        } else {
            RuleResult.Continue
        }
    }
}
