package com.tgspamshield.domain.aigif

object AiGifErrorFormatter {
    private const val MAX_SUMMARY_LENGTH = 160
    private val URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun formatFriendlyError(
        provider: AiGifProvider,
        httpCode: Int?,
        rawMessage: String?,
    ): String {
        val raw = rawMessage.orEmpty()
        if (raw.contains("limit: 0", ignoreCase = true) ||
            raw.contains("free_tier", ignoreCase = true)
        ) {
            return "Gemini image generation requires a paid billing account (Free Tier quota is 0). " +
                "Link billing in AI Studio or switch to Hugging Face / Cloudflare in Settings → AI GIF."
        }

        if (httpCode == 410 ||
            raw.contains("deprecated", ignoreCase = true) ||
            raw.contains("no longer supported", ignoreCase = true)
        ) {
            return "${provider.displayName} model endpoint is deprecated. Switch provider in Settings → AI GIF or update the app."
        }

        if (httpCode == 401 || httpCode == 403) {
            return "Invalid or unauthorized ${provider.displayName} API key. Check your key in Settings → AI GIF."
        }

        if (httpCode == 429) {
            return "Rate limit reached on ${provider.displayName}. Please wait a moment and try again."
        }

        val cleaned = raw
            .replace(URL_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .trimEnd('.', ',', ';', ':')
            .trim()

        if (cleaned.isEmpty()) {
            return if (httpCode != null) {
                "${provider.displayName} error (HTTP $httpCode). Please try again."
            } else {
                "${provider.displayName} failed to generate GIFs. Please try again."
            }
        }

        return if (cleaned.length <= MAX_SUMMARY_LENGTH) {
            cleaned
        } else {
            cleaned.take(MAX_SUMMARY_LENGTH - 3).trimEnd() + "..."
        }
    }
}
