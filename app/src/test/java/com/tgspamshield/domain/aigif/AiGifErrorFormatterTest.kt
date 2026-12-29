package com.tgspamshield.domain.aigif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiGifErrorFormatterTest {

    @Test
    fun geminiFreeTierZeroQuota429ProducesFriendlyBillingMessage() {
        val raw = """
            You exceeded your current quota, please check your plan and billing details.
            Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 0, model: gemini-2.5-flash-image
            https://ai.google.dev/gemini-api/docs/rate-limits
        """.trimIndent()

        val formatted = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.GEMINI_SPRITE,
            httpCode = 429,
            rawMessage = raw,
        )

        assertEquals(
            "Gemini image generation requires a paid billing account (Free Tier quota is 0). " +
                "Link billing in AI Studio or switch to Hugging Face / Cloudflare in Settings → AI GIF.",
            formatted,
        )
    }

    @Test
    fun freeTierKeywordCaseInsensitiveProducesFriendlyBillingMessage() {
        val formatted = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.GEMINI_SPRITE,
            httpCode = 429,
            rawMessage = "Quota FREE_TIER exhausted",
        )

        assertTrue(formatted.contains("Free Tier quota is 0"))
        assertTrue(formatted.contains("Hugging Face / Cloudflare"))
    }

    @Test
    fun http401And403ReturnAuthMessageWithProviderName() {
        val msg401 = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.HUGGINGFACE_FLUX,
            httpCode = 401,
            rawMessage = "Unauthorized token",
        )
        assertEquals(
            "Invalid or unauthorized Hugging Face (FLUX) API key. Check your key in Settings → AI GIF.",
            msg401,
        )

        val msg403 = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.CLOUDFLARE_FLUX,
            httpCode = 403,
            rawMessage = "Authentication error",
        )
        assertEquals(
            "Invalid or unauthorized Cloudflare AI (FLUX) API key. Check your key in Settings → AI GIF.",
            msg403,
        )
    }

    @Test
    fun http429WithoutFreeTierReturnsRateLimitMessage() {
        val msg = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.FAL_VIDEO,
            httpCode = 429,
            rawMessage = "Too many requests",
        )

        assertEquals(
            "Rate limit reached on fal.ai (AI Video). Please wait a moment and try again.",
            msg,
        )
    }

    @Test
    fun genericLongMultiParagraphErrorWithUrlsIsSingleLineAndTruncatedTo160Chars() {
        val longRaw = buildString {
            append("Model inference failed due to upstream timeout.\n\n")
            append("See https://example.com/docs/very-long-troubleshooting-link for details.\n")
            append("Additional diagnostic details: ")
            repeat(200) { append("x") }
        }

        val formatted = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.HUGGINGFACE_FLUX,
            httpCode = 500,
            rawMessage = longRaw,
        )

        assertTrue("Expected <= 160 chars, got ${formatted.length}", formatted.length <= 160)
        assertFalse(formatted.contains('\n'))
        assertFalse(formatted.contains("https://"))
        assertTrue(formatted.endsWith("..."))
    }

    @Test
    fun blankErrorFallsBackCleanly() {
        val msg = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.CLOUDFLARE_FLUX,
            httpCode = 502,
            rawMessage = "   \n  ",
        )

        assertEquals("Cloudflare AI (FLUX) error (HTTP 502). Please try again.", msg)
        assertTrue(msg.length <= 160)
    }

    @Test
    fun http410DeprecatedAndNoLongerSupportedReturnActionableMessage() {
        val msg410 = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.HUGGINGFACE_FLUX,
            httpCode = 410,
            rawMessage = "Gone",
        )
        assertEquals(
            "Hugging Face (FLUX) model endpoint is deprecated. Switch provider in Settings → AI GIF or update the app.",
            msg410,
        )
        assertTrue(msg410.length <= 160)

        val msgDeprecated = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.HUGGINGFACE_FLUX,
            httpCode = 404,
            rawMessage = "https://api-inference.huggingface.co is deprecated, please migrate",
        )
        assertEquals(msg410, msgDeprecated)

        val msgNoLongerSupported = AiGifErrorFormatter.formatFriendlyError(
            provider = AiGifProvider.HUGGINGFACE_FLUX,
            httpCode = null,
            rawMessage = "Model endpoint is no longer supported",
        )
        assertEquals(msg410, msgNoLongerSupported)
    }
}
