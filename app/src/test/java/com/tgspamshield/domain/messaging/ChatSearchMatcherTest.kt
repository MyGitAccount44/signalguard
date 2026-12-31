package com.tgspamshield.domain.messaging

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatSearchMatcherTest {

    @Test
    fun findMatchingMessageIdsReturnsNewestFirstCaseInsensitiveMatches() {
        val messages = listOf(
            1L to "Hello world",
            2L to "Unrelated message",
            3L to "HELLO again",
            4L to "Another line",
            5L to "Say hello tomorrow",
        )

        val matches = ChatSearchMatcher.findMatchingMessageIds(messages, "hello")

        assertEquals(listOf(5L, 3L, 1L), matches)
    }

    @Test
    fun findMatchingMessageIdsReturnsEmptyListForBlankQueryOrNoMatches() {
        val messages = listOf(
            1L to "Alpha",
            2L to "Beta",
        )

        assertEquals(emptyList<Long>(), ChatSearchMatcher.findMatchingMessageIds(messages, ""))
        assertEquals(emptyList<Long>(), ChatSearchMatcher.findMatchingMessageIds(messages, "   \t\n "))
        assertEquals(emptyList<Long>(), ChatSearchMatcher.findMatchingMessageIds(messages, "gamma"))
        assertEquals(emptyList<Long>(), ChatSearchMatcher.findMatchingMessageIds(emptyList(), "alpha"))
    }

    @Test
    fun findMatchingMessageIdsTrimsQueryWhitespace() {
        val messages = listOf(
            10L to "Meeting at 9am",
            20L to "Lunch at noon",
        )

        assertEquals(listOf(10L), ChatSearchMatcher.findMatchingMessageIds(messages, "  meeting  "))
    }
}
