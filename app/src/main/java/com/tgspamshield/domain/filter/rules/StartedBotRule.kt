package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.UserType

class StartedBotRule : MessageFilterRule {
    override val name: String = "started_bot"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        val user = ctx.senderProfile(event.senderUserId)
        return if (user?.type == UserType.BOT &&
            ctx.hasPriorOutgoingMessage(event.chatId, event.hasReadOutboxHistory)
        ) {
            RuleResult.Allow("started_bot")
        } else {
            RuleResult.Continue
        }
    }
}
