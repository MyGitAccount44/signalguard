package com.tgspamshield.domain.model

data class TelegramMentionSuggestion(
    val userId: Long,
    val username: String,
    val displayName: String,
    val avatarLocalPath: String? = null,
)

data class TelegramInlineResult(
    val queryId: Long,
    val id: String,
    val type: String,
    val title: String = "",
    val description: String = "",
    val thumbnailLocalPath: String? = null,
    val thumbnailFileId: Int? = null,
    val thumbnailIsMpeg4: Boolean = false,
    val mediaFileId: Int? = null,
    val mediaLocalPath: String? = null,
)

sealed class TelegramMentionQuery {
    data class MentionPrefix(
        val prefix: String,
        val startIndex: Int,
    ) : TelegramMentionQuery()

    data class InlineBotQuery(
        val botUsername: String,
        val query: String,
    ) : TelegramMentionQuery()

    data object None : TelegramMentionQuery()
}

fun parseTelegramAtQuery(text: String): TelegramMentionQuery {
    if (text.isEmpty()) return TelegramMentionQuery.None

    if (text.startsWith("@")) {
        val spaceIndex = text.indexOf(' ')
        if (spaceIndex > 1) {
            val botUsername = text.substring(1, spaceIndex)
            if (botUsername.all { it.isLetterOrDigit() || it == '_' }) {
                return TelegramMentionQuery.InlineBotQuery(
                    botUsername = botUsername,
                    query = text.substring(spaceIndex + 1),
                )
            }
        }
    }

    if (text.last().isWhitespace()) return TelegramMentionQuery.None

    var tokenStart = text.length - 1
    while (tokenStart > 0 && !text[tokenStart - 1].isWhitespace()) {
        tokenStart--
    }

    if (text[tokenStart] != '@') return TelegramMentionQuery.None

    val prefix = text.substring(tokenStart + 1)
    if (!prefix.all { it.isLetterOrDigit() || it == '_' }) {
        return TelegramMentionQuery.None
    }

    return TelegramMentionQuery.MentionPrefix(
        prefix = prefix,
        startIndex = tokenStart,
    )
}

fun applyMentionSuggestion(text: String, username: String): String {
    val cleanUsername = username.trim().removePrefix("@")
    if (cleanUsername.isEmpty()) return text
    return when (val parsed = parseTelegramAtQuery(text)) {
        is TelegramMentionQuery.MentionPrefix -> {
            text.substring(0, parsed.startIndex) + "@$cleanUsername "
        }
        else -> if (text.isEmpty()) "@$cleanUsername " else text
    }
}
