package com.tgspamshield.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TelegramMentionModelsTest {

    @Test
    fun parseTelegramAtQuery_emptyOrPlainText_returnsNone() {
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery(""))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("hello world"))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("hello @alice "))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("   "))
    }

    @Test
    fun parseTelegramAtQuery_emailOrMidWordAt_returnsNone() {
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("user@example.com"))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("contact me at foo@bar"))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("@@"))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("@ "))
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("@alice!"))
    }

    @Test
    fun parseTelegramAtQuery_atStartOrAfterWhitespace_returnsMentionPrefix() {
        assertEquals(
            TelegramMentionQuery.MentionPrefix(prefix = "", startIndex = 0),
            parseTelegramAtQuery("@"),
        )
        assertEquals(
            TelegramMentionQuery.MentionPrefix(prefix = "al", startIndex = 0),
            parseTelegramAtQuery("@al"),
        )
        assertEquals(
            TelegramMentionQuery.MentionPrefix(prefix = "", startIndex = 6),
            parseTelegramAtQuery("hello @"),
        )
        assertEquals(
            TelegramMentionQuery.MentionPrefix(prefix = "bob_1", startIndex = 4),
            parseTelegramAtQuery("hey @bob_1"),
        )
        assertEquals(
            TelegramMentionQuery.MentionPrefix(prefix = "carol", startIndex = 6),
            parseTelegramAtQuery("hello\n@carol"),
        )
    }

    @Test
    fun parseTelegramAtQuery_inlineBotCommandAtStart_returnsInlineBotQuery() {
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "gif", query = ""),
            parseTelegramAtQuery("@gif "),
        )
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "gif", query = "cat"),
            parseTelegramAtQuery("@gif cat"),
        )
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "gif", query = "funny cat"),
            parseTelegramAtQuery("@gif funny cat"),
        )
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "pic", query = "sunset"),
            parseTelegramAtQuery("@pic sunset"),
        )
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "vid", query = ""),
            parseTelegramAtQuery("@vid "),
        )
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "my_bot", query = "search term"),
            parseTelegramAtQuery("@my_bot search term"),
        )
    }

    @Test
    fun parseTelegramAtQuery_botLikeTokenInMiddleOfSentence_returnsNone() {
        assertEquals(TelegramMentionQuery.None, parseTelegramAtQuery("try @gif cat"))
    }

    @Test
    fun applyMentionSuggestion_replacesTrailingAtPrefixWithUsernameAndSpace() {
        assertEquals("@alice ", applyMentionSuggestion("@", "alice"))
        assertEquals("@alice ", applyMentionSuggestion("@al", "alice"))
        assertEquals("Hey @alice ", applyMentionSuggestion("Hey @al", "alice"))
        assertEquals("Hey @alice ", applyMentionSuggestion("Hey @", "@alice"))
        assertEquals("Line 1\n@bob ", applyMentionSuggestion("Line 1\n@b", "bob"))
        assertEquals("unchanged text", applyMentionSuggestion("unchanged text", "alice"))
    }

    @Test
    fun parseTelegramAtQuery_inlineBotWithAtInQueryAndMalformedAtTokens() {
        assertEquals(
            TelegramMentionQuery.InlineBotQuery(botUsername = "gif", query = "@alice"),
            parseTelegramAtQuery("@gif @alice"),
        )
        assertEquals(
            TelegramMentionQuery.None,
            parseTelegramAtQuery("@bad!bot query"),
        )
        assertEquals(
            TelegramMentionQuery.None,
            parseTelegramAtQuery("hi,@bob"),
        )
    }

    @Test
    fun applyMentionSuggestion_handlesEmptyUsernameAndEmptyDraft() {
        assertEquals("@al", applyMentionSuggestion("@al", ""))
        assertEquals("@al", applyMentionSuggestion("@al", "@"))
        assertEquals("@al", applyMentionSuggestion("@al", "   "))
        assertEquals("@alice ", applyMentionSuggestion("", "alice"))
    }
}

