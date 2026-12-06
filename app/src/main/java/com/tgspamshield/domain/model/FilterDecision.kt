package com.tgspamshield.domain.model

sealed interface FilterDecision {
    val reason: String

    data class Allow(override val reason: String) : FilterDecision

    data class Enforce(
        val mode: EnforcementMode,
        override val reason: String,
    ) : FilterDecision
}
