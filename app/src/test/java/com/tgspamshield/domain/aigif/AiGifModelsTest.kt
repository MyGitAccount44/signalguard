package com.tgspamshield.domain.aigif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiGifModelsTest {

    @Test
    fun allFourProvidersHaveCleanMetadataAndValidHttpsApiKeyUrls() {
        assertEquals(4, AiGifProvider.entries.size)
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

        assertFalse(AiGifProvider.HUGGINGFACE_FLUX.requiresAccountId)
        assertTrue(AiGifProvider.CLOUDFLARE_FLUX.requiresAccountId)
        assertFalse(AiGifProvider.GEMINI_SPRITE.requiresAccountId)
        assertFalse(AiGifProvider.FAL_VIDEO.requiresAccountId)

        assertEquals("Free tier · ~230 imgs/day", AiGifProvider.CLOUDFLARE_FLUX.badge)
        assertEquals("HF Pro / Paid", AiGifProvider.HUGGINGFACE_FLUX.badge)
        assertEquals("Paid tier", AiGifProvider.GEMINI_SPRITE.badge)
        assertEquals("Paid tier", AiGifProvider.FAL_VIDEO.badge)
    }
}
