package com.tgspamshield.data.aigif

internal class AiGifHttpException(
    val httpCode: Int?,
    message: String?,
) : IllegalStateException(message)

internal object AiGifSpritePromptBuilder {
    val VARIATION_CUES = listOf(
        "playful energetic motion, vibrant crisp illustration",
        "smooth expressive looping action, clean studio lighting",
        "cute dynamic character bounce, bold colorful style",
        "whimsical exaggerated movement, high-contrast clean art",
    )

    fun build2x2SpritePrompt(userPrompt: String, variationCue: String): String =
        "Create a single square image containing a clean 2x2 grid (4 equal-sized panels with no grid lines, borders, or text labels) " +
            "showing 4 sequential animation frames of a smooth looping motion for: \"$userPrompt\". " +
            "Top-left is frame 1, top-right is frame 2, bottom-left is frame 3, bottom-right is frame 4. " +
            "Keep the subject centered in each panel on a uniform solid background. " +
            "Style: $variationCue."

    fun sanitizeSecrets(message: String?, vararg secrets: String): String? {
        if (message.isNullOrBlank()) return null
        var sanitized = message.replace(Regex("key=[^&\\s]+"), "key=***")
        secrets.forEach { secret ->
            val trimmed = secret.trim()
            if (trimmed.isNotEmpty()) {
                sanitized = sanitized.replace(trimmed, "***")
            }
        }
        return sanitized
    }
}
