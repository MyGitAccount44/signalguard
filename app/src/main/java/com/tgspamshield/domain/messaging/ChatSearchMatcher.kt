package com.tgspamshield.domain.messaging

object ChatSearchMatcher {
    fun findMatchingMessageIds(
        messages: List<Pair<Long, String>>,
        query: String,
    ): List<Long> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return emptyList()
        return messages
            .asReversed()
            .asSequence()
            .filter { (_, text) -> text.contains(trimmedQuery, ignoreCase = true) }
            .map { (id, _) -> id }
            .toList()
    }
}
