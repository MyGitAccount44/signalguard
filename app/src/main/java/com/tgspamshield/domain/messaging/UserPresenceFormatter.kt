package com.tgspamshield.domain.messaging

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object UserPresenceFormatter {
    private val time12hFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val time24hFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d", Locale.US)

    fun formatPresenceSubtitle(
        presence: TelegramUserPresence,
        nowEpochSec: Long,
        is24Hour: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = when (presence) {
        TelegramUserPresence.Online -> "Online"
        is TelegramUserPresence.Offline -> {
            val wasOnline = presence.wasOnlineEpochSec
            if (wasOnline <= 0) {
                "last seen a long time ago"
            } else {
                val diff = nowEpochSec - wasOnline.toLong()
                when {
                    diff < 60L -> "last seen just now"
                    diff < 3600L -> "last seen ${diff / 60L}m ago"
                    else -> {
                        val wasZdt = Instant.ofEpochSecond(wasOnline.toLong()).atZone(zoneId)
                        val nowZdt = Instant.ofEpochSecond(nowEpochSec).atZone(zoneId)
                        val wasDate = wasZdt.toLocalDate()
                        val nowDate = nowZdt.toLocalDate()
                        val timeFormatter = if (is24Hour) time24hFormatter else time12hFormatter
                        when {
                            wasDate == nowDate -> "last seen today at ${timeFormatter.format(wasZdt)}"
                            wasDate == nowDate.minusDays(1L) -> "last seen yesterday at ${timeFormatter.format(wasZdt)}"
                            else -> "last seen ${dateFormatter.format(wasZdt)}"
                        }
                    }
                }
            }
        }
        TelegramUserPresence.Recently -> "last seen recently"
        TelegramUserPresence.LastWeek -> "last seen within a week"
        TelegramUserPresence.LastMonth -> "last seen within a month"
        TelegramUserPresence.Unknown -> "last seen a long time ago"
    }

    fun formatChatActionSubtitle(
        action: TelegramActiveChatAction,
        isGroup: Boolean,
    ): String {
        val actionLabel = when (action.action) {
            TelegramChatActionType.TYPING -> "typing…"
            TelegramChatActionType.RECORDING_VOICE -> "recording voice…"
            TelegramChatActionType.UPLOADING_PHOTO -> "sending photo…"
            TelegramChatActionType.UPLOADING_VIDEO -> "sending video…"
            TelegramChatActionType.CHOOSING_STICKER -> "choosing sticker…"
        }
        return if (isGroup) {
            val name = action.senderName.trim().ifBlank { "Someone" }
            "$name is $actionLabel"
        } else {
            actionLabel
        }
    }
}

fun formatPresenceSubtitle(
    presence: TelegramUserPresence,
    nowEpochSec: Long,
    is24Hour: Boolean = false,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = UserPresenceFormatter.formatPresenceSubtitle(
    presence = presence,
    nowEpochSec = nowEpochSec,
    is24Hour = is24Hour,
    zoneId = zoneId,
)

fun formatChatActionSubtitle(
    action: TelegramActiveChatAction,
    isGroup: Boolean,
): String = UserPresenceFormatter.formatChatActionSubtitle(
    action = action,
    isGroup = isGroup,
)
