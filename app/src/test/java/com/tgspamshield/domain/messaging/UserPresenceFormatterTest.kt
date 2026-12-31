package com.tgspamshield.domain.messaging

import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class UserPresenceFormatterTest {

    @Test
    fun formatPresenceSubtitleFormatsOnlineAndPrivacyBuckets() {
        val now = 1_713_000_000L
        assertEquals(
            "Online",
            UserPresenceFormatter.formatPresenceSubtitle(TelegramUserPresence.Online, now, zoneId = ZoneOffset.UTC),
        )
        assertEquals(
            "last seen recently",
            UserPresenceFormatter.formatPresenceSubtitle(TelegramUserPresence.Recently, now, zoneId = ZoneOffset.UTC),
        )
        assertEquals(
            "last seen within a week",
            UserPresenceFormatter.formatPresenceSubtitle(TelegramUserPresence.LastWeek, now, zoneId = ZoneOffset.UTC),
        )
        assertEquals(
            "last seen within a month",
            UserPresenceFormatter.formatPresenceSubtitle(TelegramUserPresence.LastMonth, now, zoneId = ZoneOffset.UTC),
        )
        assertEquals(
            "last seen a long time ago",
            UserPresenceFormatter.formatPresenceSubtitle(TelegramUserPresence.Unknown, now, zoneId = ZoneOffset.UTC),
        )
    }

    @Test
    fun formatPresenceSubtitleFormatsOfflineRangesAndClockModes() {
        val nowZdt = ZonedDateTime.of(2026, 4, 15, 14, 30, 0, 0, ZoneOffset.UTC)
        val nowEpoch = nowZdt.toEpochSecond()

        // <= 0
        assertEquals(
            "last seen a long time ago",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(0),
                nowEpoch,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            "last seen a long time ago",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(-10),
                nowEpoch,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // < 60s -> just now
        assertEquals(
            "last seen just now",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline((nowEpoch - 45).toInt()),
                nowEpoch,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // < 3600s -> minutes ago
        assertEquals(
            "last seen 1m ago",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline((nowEpoch - 60).toInt()),
                nowEpoch,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            "last seen 25m ago",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline((nowEpoch - 25 * 60).toInt()),
                nowEpoch,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Today (same calendar day in UTC)
        val earlierTodayEpoch = ZonedDateTime.of(2026, 4, 15, 9, 5, 0, 0, ZoneOffset.UTC).toEpochSecond().toInt()
        assertEquals(
            "last seen today at 9:05 AM",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(earlierTodayEpoch),
                nowEpoch,
                is24Hour = false,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            "last seen today at 09:05",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(earlierTodayEpoch),
                nowEpoch,
                is24Hour = true,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Yesterday
        val yesterdayEpoch = ZonedDateTime.of(2026, 4, 14, 21, 15, 0, 0, ZoneOffset.UTC).toEpochSecond().toInt()
        assertEquals(
            "last seen yesterday at 9:15 PM",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(yesterdayEpoch),
                nowEpoch,
                is24Hour = false,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            "last seen yesterday at 21:15",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(yesterdayEpoch),
                nowEpoch,
                is24Hour = true,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Older date
        val olderEpoch = ZonedDateTime.of(2026, 4, 12, 11, 0, 0, 0, ZoneOffset.UTC).toEpochSecond().toInt()
        assertEquals(
            "last seen Apr 12",
            UserPresenceFormatter.formatPresenceSubtitle(
                TelegramUserPresence.Offline(olderEpoch),
                nowEpoch,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun formatChatActionSubtitleFormatsDmAndGroupActions() {
        val dmTyping = TelegramActiveChatAction(1L, 10L, "Remy", TelegramChatActionType.TYPING)
        val dmVoice = TelegramActiveChatAction(1L, 10L, "Remy", TelegramChatActionType.RECORDING_VOICE)
        val dmPhoto = TelegramActiveChatAction(1L, 10L, "Remy", TelegramChatActionType.UPLOADING_PHOTO)
        val dmVideo = TelegramActiveChatAction(1L, 10L, "Remy", TelegramChatActionType.UPLOADING_VIDEO)
        val dmSticker = TelegramActiveChatAction(1L, 10L, "Remy", TelegramChatActionType.CHOOSING_STICKER)

        assertEquals("typing…", UserPresenceFormatter.formatChatActionSubtitle(dmTyping, isGroup = false))
        assertEquals("recording voice…", UserPresenceFormatter.formatChatActionSubtitle(dmVoice, isGroup = false))
        assertEquals("sending photo…", UserPresenceFormatter.formatChatActionSubtitle(dmPhoto, isGroup = false))
        assertEquals("sending video…", UserPresenceFormatter.formatChatActionSubtitle(dmVideo, isGroup = false))
        assertEquals("choosing sticker…", UserPresenceFormatter.formatChatActionSubtitle(dmSticker, isGroup = false))

        assertEquals("Remy is typing…", UserPresenceFormatter.formatChatActionSubtitle(dmTyping, isGroup = true))
        assertEquals("Remy is recording voice…", UserPresenceFormatter.formatChatActionSubtitle(dmVoice, isGroup = true))
        assertEquals("Remy is sending photo…", UserPresenceFormatter.formatChatActionSubtitle(dmPhoto, isGroup = true))
        assertEquals("Remy is sending video…", UserPresenceFormatter.formatChatActionSubtitle(dmVideo, isGroup = true))
        assertEquals("Remy is choosing sticker…", UserPresenceFormatter.formatChatActionSubtitle(dmSticker, isGroup = true))

        val blankName = TelegramActiveChatAction(1L, 10L, "  ", TelegramChatActionType.TYPING)
        assertEquals("Someone is typing…", UserPresenceFormatter.formatChatActionSubtitle(blankName, isGroup = true))
    }
}
