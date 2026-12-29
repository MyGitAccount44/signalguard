package com.tgspamshield.domain.aigif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiGifPromptParserTest {

    @Test
    fun parsesExactAtAiGifWithEmptyPrompt() {
        assertEquals("", AiGifPromptParser.parsePrompt("@aigif"))
        assertEquals("", AiGifPromptParser.parsePrompt("   @aigif   "))
        assertEquals("", AiGifPromptParser.parsePrompt("@AIGIF\t"))
    }

    @Test
    fun parsesCaseInsensitivePromptWithTrimmedWhitespace() {
        assertEquals("dancing cat", AiGifPromptParser.parsePrompt("@aigif dancing cat"))
        assertEquals("happy puppy", AiGifPromptParser.parsePrompt("@AiGiF   happy puppy  "))
        assertEquals("rocket launch", AiGifPromptParser.parsePrompt("  @aigif\nrocket launch "))
    }

    @Test
    fun ignoresGifBotAndOtherAtMentionsOrRegularText() {
        assertNull(AiGifPromptParser.parsePrompt("@gif cat"))
        assertNull(AiGifPromptParser.parsePrompt("@gif"))
        assertNull(AiGifPromptParser.parsePrompt("@aigifs cat"))
        assertNull(AiGifPromptParser.parsePrompt("@aigif_bot cat"))
        assertNull(AiGifPromptParser.parsePrompt("hello @aigif cat"))
        assertNull(AiGifPromptParser.parsePrompt("regular message"))
        assertNull(AiGifPromptParser.parsePrompt(""))
        assertNull(AiGifPromptParser.parsePrompt("   "))
    }
}
