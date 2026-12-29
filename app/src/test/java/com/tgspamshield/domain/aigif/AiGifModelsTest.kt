package com.tgspamshield.domain.aigif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiGifModelsTest {

    @Test
    fun allSevenProvidersHaveCleanMetadataAndValidHttpsApiKeyUrls() {
        assertEquals(7, AiGifProvider.entries.size)
        assertEquals(
            listOf(
                AiGifProvider.CLOUDFLARE_FLUX,
                AiGifProvider.NVIDIA_FLUX,
                AiGifProvider.POLLINATIONS_FREE,
                AiGifProvider.AI_HORDE_FREE,
                AiGifProvider.HUGGINGFACE_FLUX,
                AiGifProvider.GEMINI_SPRITE,
                AiGifProvider.FAL_VIDEO,
            ),
            AiGifProvider.entries,
        )

        AiGifProvider.entries.forEach { provider ->
            assertTrue(provider.id.isNotBlank())
            assertTrue(provider.displayName.isNotBlank())
            assertTrue(provider.badge.isNotBlank())
            assertTrue(provider.description.isNotBlank())
            assertTrue(
                "Expected HTTPS apiKeyUrl for ${provider.name}, got ${provider.apiKeyUrl}",
                provider.apiKeyUrl.startsWith("https://"),
            )
            assertEquals(provider, AiGifProvider.fromId(provider.id))
        }

        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, AiGifProvider.entries.first())
        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, AiGifProvider.fromId(null))
        assertEquals(AiGifProvider.CLOUDFLARE_FLUX, AiGifProvider.fromId("unknown_provider"))

        assertTrue(AiGifProvider.CLOUDFLARE_FLUX.requiresAccountId)
        assertFalse(AiGifProvider.NVIDIA_FLUX.requiresAccountId)
        assertFalse(AiGifProvider.POLLINATIONS_FREE.requiresAccountId)
        assertFalse(AiGifProvider.AI_HORDE_FREE.requiresAccountId)
        assertFalse(AiGifProvider.HUGGINGFACE_FLUX.requiresAccountId)
        assertFalse(AiGifProvider.GEMINI_SPRITE.requiresAccountId)
        assertFalse(AiGifProvider.FAL_VIDEO.requiresAccountId)

        assertTrue(AiGifProvider.CLOUDFLARE_FLUX.requiresApiKey)
        assertTrue(AiGifProvider.NVIDIA_FLUX.requiresApiKey)
        assertFalse(AiGifProvider.POLLINATIONS_FREE.requiresApiKey)
        assertFalse(AiGifProvider.AI_HORDE_FREE.requiresApiKey)
        assertTrue(AiGifProvider.HUGGINGFACE_FLUX.requiresApiKey)
        assertTrue(AiGifProvider.GEMINI_SPRITE.requiresApiKey)
        assertTrue(AiGifProvider.FAL_VIDEO.requiresApiKey)

        assertEquals("Free tier · ~230 imgs/day", AiGifProvider.CLOUDFLARE_FLUX.badge)
        assertEquals("Free tier · 40 RPM", AiGifProvider.NVIDIA_FLUX.badge)
        assertEquals("Free · No key needed", AiGifProvider.POLLINATIONS_FREE.badge)
        assertEquals("Free · No key needed", AiGifProvider.AI_HORDE_FREE.badge)
        assertEquals("HF Pro / Paid", AiGifProvider.HUGGINGFACE_FLUX.badge)
        assertEquals("Paid tier", AiGifProvider.GEMINI_SPRITE.badge)
        assertEquals("Paid tier", AiGifProvider.FAL_VIDEO.badge)
    }
}
