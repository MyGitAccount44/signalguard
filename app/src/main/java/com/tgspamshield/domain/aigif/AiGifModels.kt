package com.tgspamshield.domain.aigif

const val MIN_AI_GIF_COUNT = 2
const val MAX_AI_GIF_COUNT = 4
const val DEFAULT_AI_GIF_COUNT = 3

fun clampAiGifCount(count: Int): Int = count.coerceIn(MIN_AI_GIF_COUNT, MAX_AI_GIF_COUNT)

enum class AiGifProvider(
    val id: String,
    val displayName: String,
    val description: String,
) {
    GEMINI_SPRITE(
        id = "gemini_sprite",
        displayName = "Gemini (Fast)",
        description = "Fast 2×2 animated sprite-sheet GIFs",
    ),
    FAL_VIDEO(
        id = "fal_video",
        displayName = "fal.ai (AI Video)",
        description = "True AI video clips converted to looping GIFs",
    );

    companion object {
        fun fromId(id: String?): AiGifProvider =
            entries.firstOrNull { it.id == id?.trim() } ?: GEMINI_SPRITE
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
