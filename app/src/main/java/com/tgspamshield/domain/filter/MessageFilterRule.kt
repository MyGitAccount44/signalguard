package com.tgspamshield.domain.filter

import com.tgspamshield.domain.model.PrivateMessageEvent

interface MessageFilterRule {
    val name: String
    suspend fun evaluate(event: PrivateMessageEvent, ctx: FilterContext): RuleResult
}

sealed interface RuleResult {
    data object Continue : RuleResult
    data class Allow(val reason: String) : RuleResult
    data class Enforce(val reason: String) : RuleResult
    // v2 extension hook: Challenge / AI classifier rule result can be added here
}
