package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.UserType

class MutualGroupRule : MessageFilterRule {
    override val name: String = "mutual_group"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        if (!ctx.settings.allowMutualGroupMembers) {
            return RuleResult.Continue
        }
        if (ctx.senderProfile(event.senderUserId)?.type == UserType.BOT) {
            return RuleResult.Continue
        }
        return if (ctx.mutualGroupsCount(event.senderUserId) >= 1) {
            RuleResult.Allow("mutual_group")
        } else {
            RuleResult.Continue
        }
    }
}
