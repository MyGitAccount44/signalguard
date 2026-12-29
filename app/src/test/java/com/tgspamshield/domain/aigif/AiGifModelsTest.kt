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

        assertFalse(AiGifProvider.HUGGINGFACE_FLUX.requiresAccountId)
        assertTrue(AiGifProvider.CLOUDFLARE_FLUX.requiresAccountId)
        assertFalse(AiGifProvider.GEMINI_SPRITE.requiresAccountId)
        assertFalse(AiGifProvider.FAL_VIDEO.requiresAccountId)

        assertEquals("Free tier", AiGifProvider.HUGGINGFACE_FLUX.badge)
        assertEquals("Free tier", AiGifProvider.CLOUDFLARE_FLUX.badge)
        assertEquals("Paid tier", AiGifProvider.GEMINI_SPRITE.badge)
        assertEquals("Paid tier", AiGifProvider.FAL_VIDEO.badge)
    }
}
