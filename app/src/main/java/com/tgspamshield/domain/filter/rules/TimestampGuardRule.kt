package com.tgspamshield.domain.filter.rules

import com.tgspamshield.domain.filter.FilterContext
import com.tgspamshield.domain.filter.MessageFilterRule
import com.tgspamshield.domain.filter.RuleResult
import com.tgspamshield.domain.model.PrivateMessageEvent

class TimestampGuardRule : MessageFilterRule {
    override val name: String = "timestamp_guard"

    override suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult {
        return if (ctx.settings.activatedAtEpochSec <= 0L ||
            event.messageEpochSec < ctx.settings.activatedAtEpochSec
        ) {
            RuleResult.Allow("pre_activation_message")
        } else {
            RuleResult.Continue
        }
    }
}
