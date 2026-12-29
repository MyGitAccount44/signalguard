package com.tgspamshield.domain.aigif

const val MIN_AI_GIF_COUNT = 2
const val MAX_AI_GIF_COUNT = 4
const val DEFAULT_AI_GIF_COUNT = 3

fun clampAiGifCount(count: Int): Int = count.coerceIn(MIN_AI_GIF_COUNT, MAX_AI_GIF_COUNT)

enum class AiGifProvider(
    val id: String,
    val displayName: String,
    val badge: String,
    val description: String,
    val apiKeyUrl: String,
    val requiresAccountId: Boolean = false,
) {
    CLOUDFLARE_FLUX(
        id = "cloudflare_flux",
        displayName = "Cloudflare AI (FLUX)",
        badge = "Free tier · ~230 imgs/day",
        description = "10,000 free Neurons/day (no card needed) — FLUX sprite-sheet GIFs",
        apiKeyUrl = "https://dash.cloudflare.com/profile/api-tokens",
        requiresAccountId = true,
    ),
    HUGGINGFACE_FLUX(
        id = "huggingface_flux",
        displayName = "Hugging Face (FLUX)",
        badge = "HF Pro / Paid",
        description = "Stable Diffusion 3 / FLUX via Hugging Face Inference Providers",
        apiKeyUrl = "https://huggingface.co/settings/tokens",
        requiresAccountId = false,
    ),
    GEMINI_SPRITE(
        id = "gemini_sprite",
        displayName = "Gemini (Sprite-Sheet)",
        badge = "Paid tier",
        description = "Fast 2×2 animated sprite-sheet GIFs (requires AI Studio billing)",
        apiKeyUrl = "https://aistudio.google.com/apikey",
        requiresAccountId = false,
    ),
    FAL_VIDEO(
        id = "fal_video",
        displayName = "fal.ai (AI Video)",
        badge = "Paid tier",
        description = "True AI video clips converted to looping GIFs",
        apiKeyUrl = "https://fal.ai/dashboard/keys",
        requiresAccountId = false,
    );

    companion object {
        fun fromId(id: String?): AiGifProvider =
            entries.firstOrNull { it.id == id?.trim() } ?: CLOUDFLARE_FLUX
    }
}

data class AiGifCandidate(
    val id: String,
    val localGifPath: String,
    val prompt: String,
    val provider: AiGifProvider,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
)

sealed interface AiGifGenerationState {
    data object Idle : AiGifGenerationState
    data class Ready(val prompt: String) : AiGifGenerationState
    data class Generating(val prompt: String, val completed: Int, val total: Int) : AiGifGenerationState
    data class Results(val prompt: String, val candidates: List<AiGifCandidate>) : AiGifGenerationState
    data class Error(
        val prompt: String,
        val message: String,
        val missingApiKey: Boolean = false,
    ) : AiGifGenerationState
}
