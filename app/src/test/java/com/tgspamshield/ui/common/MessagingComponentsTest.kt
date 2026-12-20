package com.tgspamshield.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class MessagingComponentsTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    // Fixed anchor: Saturday, Dec 19, 2026 18:00:00 UTC
    private val nowMs: Long = Instant.parse("2026-12-19T18:00:00Z").toEpochMilli()

    @Test
    fun formatRelativeTimestampReturnsEmptyForNonPositiveEpoch() {
        assertEquals("", formatRelativeTimestamp(0L, nowMs = nowMs, zoneId = utc))
        assertEquals("", formatRelativeTimestamp(-1_000L, nowMs = nowMs, zoneId = utc))
    }

    @Test
    fun formatRelativeTimestampHandlesUnderOneMinuteMinutesAndHoursSameDay() {
        assertEquals(
            "Just now",
            formatRelativeTimestamp(nowMs, nowMs = nowMs, zoneId = utc),
        )
        assertEquals(
            "Just now",
            formatRelativeTimestamp(nowMs - 45_000L, nowMs = nowMs, zoneId = utc),
        )
        assertEquals(
            "5m",
            formatRelativeTimestamp(nowMs - 5 * 60_000L, nowMs = nowMs, zoneId = utc),
        )
        assertEquals(
            "2h",
            formatRelativeTimestamp(nowMs - 2 * 3_600_000L, nowMs = nowMs, zoneId = utc),
        )
    }

    @Test
    fun formatRelativeTimestampHandlesYesterdayShortWeekdayAndOlderDates() {
        val yesterdayMs = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()
        assertEquals("Yesterday", formatRelativeTimestamp(yesterdayMs, nowMs = nowMs, zoneId = utc))

        // Even <24h ago across midnight should resolve to "Yesterday" rather than hours
        val yesterdayLateMs = Instant.parse("2026-12-18T23:30:00Z").toEpochMilli()
        assertEquals(
            "Yesterday",
            formatRelativeTimestamp(yesterdayLateMs, nowMs = nowMs, zoneId = utc),
        )

        // 3 days before Saturday Dec 19, 2026 is Wednesday Dec 16, 2026
        val threeDaysAgoMs = Instant.parse("2026-12-16T12:00:00Z").toEpochMilli()
        assertEquals("Wed", formatRelativeTimestamp(threeDaysAgoMs, nowMs = nowMs, zoneId = utc))

        // 7+ days ago falls back to "MMM d"
        val sevenDaysAgoMs = Instant.parse("2026-12-12T12:00:00Z").toEpochMilli()
        assertEquals(
            "Dec 12",
            formatRelativeTimestamp(sevenDaysAgoMs, nowMs = nowMs, zoneId = utc),
        )

        val tenDaysAgoMs = Instant.parse("2026-12-09T12:00:00Z").toEpochMilli()
        assertEquals("Dec 9", formatRelativeTimestamp(tenDaysAgoMs, nowMs = nowMs, zoneId = utc))
    }

    @Test
    fun formatChatDateDividerReturnsEmptyForNonPositiveEpoch() {
        assertEquals("", formatChatDateDivider(0L, nowMs = nowMs, zoneId = utc))
        assertEquals("", formatChatDateDivider(-500L, nowMs = nowMs, zoneId = utc))
    }

    @Test
    fun formatChatDateDividerFormatsTodayYesterdaySameYearAndPreviousYear() {
        val sameDayMs = Instant.parse("2026-12-19T08:15:00Z").toEpochMilli()
        assertEquals("Today", formatChatDateDivider(sameDayMs, nowMs = nowMs, zoneId = utc))

        val yesterdayMs = Instant.parse("2026-12-18T20:00:00Z").toEpochMilli()
        assertEquals("Yesterday", formatChatDateDivider(yesterdayMs, nowMs = nowMs, zoneId = utc))

        val earlierSameYearMs = Instant.parse("2026-12-12T12:00:00Z").toEpochMilli()
        assertEquals(
            "Dec 12",
            formatChatDateDivider(earlierSameYearMs, nowMs = nowMs, zoneId = utc),
        )

        val previousYearMs = Instant.parse("2025-11-05T12:00:00Z").toEpochMilli()
        assertEquals(
            "Nov 5, 2025",
            formatChatDateDivider(previousYearMs, nowMs = nowMs, zoneId = utc),
        )
    }

    @Test
    fun extractLinkRangesDetectsUrlsAndTrimsTrailingPunctuation() {
        val text = "See https://example.com/docs?q=1, also (http://t.me/test)! And https://a.co/x.;?"
        val ranges = extractLinkRanges(text)

        assertEquals(3, ranges.size)
        assertEquals("https://example.com/docs?q=1", ranges[0].second)
        assertEquals("https://example.com/docs?q=1", text.substring(ranges[0].first))
        assertEquals("http://t.me/test", ranges[1].second)
        assertEquals("http://t.me/test", text.substring(ranges[1].first))
        assertEquals("https://a.co/x", ranges[2].second)
        assertEquals("https://a.co/x", text.substring(ranges[2].first))
    }

    @Test
    fun extractLinkRangesIgnoresEmptyOrBareSchemeStrings() {
        assertEquals(emptyList<Pair<IntRange, String>>(), extractLinkRanges(""))
        assertEquals(emptyList<Pair<IntRange, String>>(), extractLinkRanges("No links here"))
        assertEquals(emptyList<Pair<IntRange, String>>(), extractLinkRanges("Broken https://. and http://?"))
    }

    @Test
    fun extractHostFallbackStripsSchemePathAndWwwPrefix() {
        assertEquals("github.com", extractHostFallback("https://www.github.com/org/repo?tab=1"))
        assertEquals("youtu.be", extractHostFallback("https://youtu.be/abc123"))
        assertEquals("example.org", extractHostFallback("http://example.org:8080/test"))
        assertEquals("t.me", extractHostFallback("t.me/some_channel"))
        assertEquals("", extractHostFallback("   "))
    }
}
