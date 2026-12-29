package com.tgspamshield.domain.aigif

interface AiGifGenerator {
    suspend fun generate(
        prompt: String,
        provider: AiGifProvider,
        apiKey: String,
        count: Int = DEFAULT_AI_GIF_COUNT,
        accountId: String = "",
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<List<AiGifCandidate>>
}
