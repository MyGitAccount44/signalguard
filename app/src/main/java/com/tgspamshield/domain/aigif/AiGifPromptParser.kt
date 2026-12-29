package com.tgspamshield.domain.aigif

object AiGifPromptParser {
    private const val PREFIX = "@aigif"

    fun parsePrompt(input: String): String? {
        val trimmedStart = input.trimStart()
        if (!trimmedStart.startsWith(PREFIX, ignoreCase = true)) {
            return null
        }
        val afterPrefix = trimmedStart.substring(PREFIX.length)
        if (afterPrefix.isEmpty()) {
            return ""
        }
        if (!afterPrefix[0].isWhitespace()) {
            return null
        }
        return afterPrefix.trim()
    }
}
