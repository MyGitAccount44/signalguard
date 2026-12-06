package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent

class SystemAndSelfRule : MessageFilterRule {
    override val name: String = "system_and_self"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        if (event.isOutgoing) {
            return RuleResult.Allow("outgoing")
        }
        if (ctx.currentUserId > 0L && event.senderUserId == ctx.currentUserId) {
            return RuleResult.Allow("saved_messages")
        }
        if (event.senderUserId in OFFICIAL_TELEGRAM_USER_IDS) {
            return RuleResult.Allow("telegram_official")
        }
        if (ctx.senderProfile(event.senderUserId)?.isSupport == true) {
            return RuleResult.Allow("telegram_official")
        }
        if (ctx.currentUserId <= 0L) {
            return RuleResult.Allow("unverified_self_guard")
        }
        return RuleResult.Continue
    }

    companion object {
        val OFFICIAL_TELEGRAM_USER_IDS: Set<Long> = setOf(777000L, 42777L)
    }
}
