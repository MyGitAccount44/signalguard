package com.tgspamshield.ui.common

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.messaging.MessageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class MessagingComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun formatChatTimeHandles12HourAnd24HourFormatsAndInvalidEpoch() {
        val utcTz = TimeZone.getTimeZone("UTC")
        val eveningMs = Instant.parse("2026-12-19T19:43:00Z").toEpochMilli()
        val morningMs = Instant.parse("2026-12-19T10:03:00Z").toEpochMilli()
        val midnightMs = Instant.parse("2026-12-19T00:05:00Z").toEpochMilli()

        assertEquals("", formatChatTime(0L, is24Hour = false, locale = Locale.US, timeZone = utcTz))
        assertEquals("", formatChatTime(-100L, is24Hour = true, locale = Locale.US, timeZone = utcTz))

        assertEquals("7:43 PM", formatChatTime(eveningMs, is24Hour = false, locale = Locale.US, timeZone = utcTz))
        assertEquals("10:03 AM", formatChatTime(morningMs, is24Hour = false, locale = Locale.US, timeZone = utcTz))
        assertEquals("12:05 AM", formatChatTime(midnightMs, is24Hour = false, locale = Locale.US, timeZone = utcTz))

        assertEquals("19:43", formatChatTime(eveningMs, is24Hour = true, locale = Locale.US, timeZone = utcTz))
        assertEquals("10:03", formatChatTime(morningMs, is24Hour = true, locale = Locale.US, timeZone = utcTz))
        assertEquals("00:05", formatChatTime(midnightMs, is24Hour = true, locale = Locale.US, timeZone = utcTz))
    }

    @Test
    fun formatChatTimeWithContextDelegatesToSystem24HourSetting() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val originalSetting = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
        val originalTz = TimeZone.getDefault()
        val originalLocale = Locale.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            Locale.setDefault(Locale.US)
            val eveningMs = Instant.parse("2026-12-19T19:43:00Z").toEpochMilli()

            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
            assertEquals("7:43 PM", formatChatTime(context, eveningMs))

            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
            assertEquals("19:43", formatChatTime(context, eveningMs))
        } finally {
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, originalSetting)
            TimeZone.setDefault(originalTz)
            Locale.setDefault(originalLocale)
        }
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

    @Test
    fun interpolateGradientSliceReturnsFullPaletteForZeroToOne() {
        val magenta = Color(0xFFE040B0)
        val violet = Color(0xFF9C51E0)
        val blue = Color(0xFF4B84E8)
        val palette = listOf(magenta, violet, blue)

        val slice = interpolateGradientSlice(palette, topFraction = 0f, bottomFraction = 1f)
        assertEquals(listOf(magenta, violet, blue), slice)
    }

    @Test
    fun interpolateGradientSliceSamplesTopMiddleAndBottomViewportSlices() {
        val c0 = Color(0xFFE040B0)
        val c1 = Color(0xFF9C51E0)
        val c2 = Color(0xFF4B84E8)
        val palette = listOf(c0, c1, c2)

        val topHalf = interpolateGradientSlice(palette, topFraction = 0f, bottomFraction = 0.5f)
        assertEquals(listOf(c0, lerp(c0, c1, 0.5f), c1), topHalf)

        val bottomHalf = interpolateGradientSlice(palette, topFraction = 0.5f, bottomFraction = 1f)
        assertEquals(listOf(c1, lerp(c1, c2, 0.5f), c2), bottomHalf)

        val topEdge = interpolateGradientSlice(palette, topFraction = 0f, bottomFraction = 0f)
        assertEquals(listOf(c0, c0, c0), topEdge)

        val bottomEdge = interpolateGradientSlice(palette, topFraction = 1f, bottomFraction = 1f)
        assertEquals(listOf(c2, c2, c2), bottomEdge)
    }

    @Test
    fun interpolateGradientSliceClampsOutOfRangeAndInvertedBounds() {
        val c0 = Color(0xFF00B8D9)
        val c1 = Color(0xFF5B5BFF)
        val c2 = Color(0xFF9D4EDD)
        val palette = listOf(c0, c1, c2)

        val clamped = interpolateGradientSlice(palette, topFraction = -0.5f, bottomFraction = 1.8f)
        assertEquals(listOf(c0, c1, c2), clamped)

        val inverted = interpolateGradientSlice(palette, topFraction = 0.75f, bottomFraction = 0.25f)
        val expectedPoint = lerp(c1, c2, 0.5f)
        assertEquals(listOf(expectedPoint, expectedPoint, expectedPoint), inverted)

        val twoStop = interpolateGradientSlice(listOf(c0, c2), topFraction = 0.25f, bottomFraction = 0.75f)
        assertEquals(listOf(lerp(c0, c2, 0.25f), lerp(c0, c2, 0.75f)), twoStop)

        assertTrue(interpolateGradientSlice(emptyList(), 0f, 1f).isEmpty())
        assertEquals(listOf(c0, c0), interpolateGradientSlice(listOf(c0), 0.2f, 0.8f))
    }

    @Test
    fun computeVisibleGradientBoundsEnforcesMinimumSpanForSmallBubblesAndClampsEdges() {
        // Single-line bubble near middle of screen (~7% height) expands to 0.55f centered on bubble
        val (midStart, midEnd) = computeVisibleGradientBounds(rawTop = 0.45f, rawBottom = 0.52f)
        assertEquals(0.55f, midEnd - midStart, 1e-4f)
        assertEquals(0.21f, midStart, 1e-4f)
        assertEquals(0.76f, midEnd, 1e-4f)

        // Single-line bubble near top edge clamps start=0f while preserving >= 0.55f span
        val (topStart, topEnd) = computeVisibleGradientBounds(rawTop = 0.02f, rawBottom = 0.08f)
        assertEquals(0f, topStart, 1e-4f)
        assertEquals(0.55f, topEnd, 1e-4f)
        assertTrue((topEnd - topStart) >= MIN_BUBBLE_GRADIENT_SPAN - 1e-4f)

        // Single-line bubble near bottom edge clamps end=1f while preserving >= 0.55f span
        val (botStart, botEnd) = computeVisibleGradientBounds(rawTop = 0.93f, rawBottom = 0.99f)
        assertEquals(0.45f, botStart, 1e-4f)
        assertEquals(1f, botEnd, 1e-4f)
        assertTrue((botEnd - botStart) >= MIN_BUBBLE_GRADIENT_SPAN - 1e-4f)

        // Tall bubble (> 0.55f) keeps its natural span
        val (tallStart, tallEnd) = computeVisibleGradientBounds(rawTop = 0.1f, rawBottom = 0.85f)
        assertEquals(0.1f, tallStart, 1e-4f)
        assertEquals(0.85f, tallEnd, 1e-4f)
    }

    @Test
    fun chatBubbleBoxRendersIncomingAndOutgoingGradientsAndSolidFallback() {
        val incomingPalette = listOf(Color(0xFF3E1C4A), Color(0xFF2A1B47), Color(0xFF1B234A))
        val outgoingPalette = listOf(Color(0xFFE040B0), Color(0xFF9C51E0), Color(0xFF4B84E8))

        composeRule.setContent {
            Column(modifier = Modifier.padding(16.dp)) {
                ChatBubbleBox(
                    solidColor = Color.DarkGray,
                    gradientColors = incomingPalette,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("test_incoming_gradient_bubble"),
                ) {
                    Text(text = "Incoming gradient", modifier = Modifier.padding(12.dp))
                }
                ChatBubbleBox(
                    solidColor = Color.Blue,
                    gradientColors = outgoingPalette,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("test_outgoing_gradient_bubble"),
                ) {
                    Text(text = "Outgoing gradient", modifier = Modifier.padding(12.dp))
                }
                ChatBubbleBox(
                    solidColor = Color.Gray,
                    gradientColors = null,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("test_solid_bubble"),
                ) {
                    Text(text = "Solid bubble", modifier = Modifier.padding(12.dp))
                }
            }
        }

        composeRule.onNodeWithTag("test_incoming_gradient_bubble").assertIsDisplayed()
        composeRule.onNodeWithText("Incoming gradient").assertIsDisplayed()
        composeRule.onNodeWithTag("test_outgoing_gradient_bubble").assertIsDisplayed()
        composeRule.onNodeWithText("Outgoing gradient").assertIsDisplayed()
        composeRule.onNodeWithTag("test_solid_bubble").assertIsDisplayed()
        composeRule.onNodeWithText("Solid bubble").assertIsDisplayed()
    }

    @Test
    fun shouldUseInlineMessageMetaHandlesShortBoundaryMultilineAndBlankText() {
        assertTrue(shouldUseInlineMessageMeta("Got em"))
        assertTrue(shouldUseInlineMessageMeta("a".repeat(INLINE_MESSAGE_META_MAX_LENGTH)))
        assertFalse(shouldUseInlineMessageMeta("a".repeat(INLINE_MESSAGE_META_MAX_LENGTH + 1)))
        assertFalse(shouldUseInlineMessageMeta("Line 1\nLine 2"))
        assertFalse(shouldUseInlineMessageMeta("Line 1\rLine 2"))
        assertFalse(shouldUseInlineMessageMeta(""))
        assertFalse(shouldUseInlineMessageMeta("   "))
    }

    @Test
    fun compactMessageTextWithMetaPlacesShortSingleLineInlineAndLongOrMultilineBelow() {
        val longText = "This message is definitely longer than 28 characters"
        val multilineText = "Line 1\nLine 2"

        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    CompactMessageTextWithMeta(
                        text = "Got em",
                        textColor = Color.Black,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        showMeta = true,
                    ) {
                        Text(text = "16:51", modifier = Modifier.testTag("meta_short"))
                    }
                    CompactMessageTextWithMeta(
                        text = longText,
                        textColor = Color.Black,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        showMeta = true,
                    ) {
                        Text(text = "16:52", modifier = Modifier.testTag("meta_long"))
                    }
                    CompactMessageTextWithMeta(
                        text = multilineText,
                        textColor = Color.Black,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        showMeta = true,
                    ) {
                        Text(text = "16:53", modifier = Modifier.testTag("meta_multiline"))
                    }
                }
            }
        }

        val shortTextBounds = composeRule.onNodeWithText("Got em").fetchSemanticsNode().boundsInRoot
        val shortMetaBounds = composeRule.onNodeWithTag("meta_short").fetchSemanticsNode().boundsInRoot
        assertTrue(shortMetaBounds.left >= shortTextBounds.right)
        assertTrue(shortMetaBounds.top < shortTextBounds.bottom)

        val longTextBounds = composeRule.onNodeWithText(longText).fetchSemanticsNode().boundsInRoot
        val longMetaBounds = composeRule.onNodeWithTag("meta_long").fetchSemanticsNode().boundsInRoot
        assertTrue(longMetaBounds.top >= longTextBounds.bottom)

        val multilineTextBounds = composeRule.onNodeWithText(multilineText).fetchSemanticsNode().boundsInRoot
        val multilineMetaBounds = composeRule.onNodeWithTag("meta_multiline").fetchSemanticsNode().boundsInRoot
        assertTrue(multilineMetaBounds.top >= multilineTextBounds.bottom)
    }

    @Test
    fun extractMentionRangesDetectsMentionsAndExcludesEmailsUrlsAndShortNames() {
        val text = "@alice ping @bob_2 and (@carol99)! Email user@domain.com, " +
            "foo.bar+1@example.org, url https://example.com/@alice/post, " +
            "auth https://user@example.com/path, short @ab, double @@dave"

        val mentions = extractMentionRanges(text)

        assertEquals(
            listOf("@alice", "@bob_2", "@carol99"),
            mentions.map { it.second },
        )
        mentions.forEach { (range, expected) ->
            assertEquals(expected, text.substring(range))
        }
    }

    @Test
    fun buildLinkifiedAnnotatedStringStylesMentionsWithLinkColorAndClickableAnnotation() {
        val linkColor = Color(0xFF1D4ED8)
        val text = "Hey @alice, see https://example.com and email me@example.com"
        val clickedMentions = mutableListOf<String>()

        val annotated = buildLinkifiedAnnotatedString(
            text = text,
            linkColor = linkColor,
            onUrlClick = {},
            onMentionClick = { clickedMentions.add(it) },
        )

        val mentionAnnotations = annotated.getStringAnnotations(
            tag = MENTION_ANNOTATION_TAG,
            start = 0,
            end = text.length,
        )
        assertEquals(1, mentionAnnotations.size)
        assertEquals("@alice", mentionAnnotations.single().item)
        assertEquals(4, mentionAnnotations.single().start)
        assertEquals(10, mentionAnnotations.single().end)

        val linkAnnotations = annotated.getLinkAnnotations(start = 0, end = text.length)
        val mentionLinks = linkAnnotations.filter { it.item is LinkAnnotation.Clickable }
        assertEquals(1, mentionLinks.size)
        val clickable = mentionLinks.single().item as LinkAnnotation.Clickable
        assertEquals(MENTION_ANNOTATION_TAG, clickable.tag)
        assertEquals(linkColor, clickable.styles?.style?.color)
        assertEquals(TextDecoration.None, clickable.styles?.style?.textDecoration)

        val urlLinks = linkAnnotations.filter { it.item is LinkAnnotation.Url }
        assertEquals(1, urlLinks.size)
        assertEquals(TextDecoration.Underline, urlLinks.single().item.styles?.style?.textDecoration)
    }

    @Test
    fun linkifiedMessageTextInvokesOnMentionClickWhenMentionTapped() {
        val clickedMentions = mutableListOf<String>()

        composeRule.setContent {
            MaterialTheme {
                LinkifiedMessageText(
                    text = "@alice",
                    color = Color.Black,
                    style = MaterialTheme.typography.bodyMedium,
                    onMentionClick = { clickedMentions.add(it) },
                    modifier = Modifier.testTag("mention_text"),
                )
            }
        }

        composeRule.onNodeWithTag("mention_text").performClick()
        assertEquals(listOf("@alice"), clickedMentions)
    }

    @Test
    fun computeBoundedMediaSizeDpHandlesPortraitSquareAndLandscapeAspectRatios() {
        // Portrait 9:16 (720x1280)
        val (portraitW, portraitH) = computeBoundedMediaSizeDp(720, 1280)
        assertTrue(portraitW in 140f..240f)
        assertTrue(portraitH in 110f..260f)
        assertTrue(portraitW < portraitH)
        assertEquals(9f / 16f, portraitW / portraitH, 0.001f)

        // Square 1:1 (500x500)
        val (squareW, squareH) = computeBoundedMediaSizeDp(500, 500)
        assertTrue(squareW in 140f..240f)
        assertTrue(squareH in 110f..260f)
        assertEquals(squareW, squareH, 0.001f)

        // Landscape 16:9 (1920x1080)
        val (landW, landH) = computeBoundedMediaSizeDp(1920, 1080)
        assertTrue(landW in 140f..240f)
        assertTrue(landH in 110f..260f)
        assertTrue(landW > landH)
        assertEquals(16f / 9f, landW / landH, 0.001f)
    }

    @Test
    fun computeBoundedMediaSizeDpClampsExtremeAspectRatiosWithinBounds() {
        val (tallW, tallH) = computeBoundedMediaSizeDp(100, 2000)
        assertTrue(tallW in 140f..240f)
        assertTrue(tallH in 110f..260f)
        assertEquals(140f, tallW, 0.001f)
        assertEquals(260f, tallH, 0.001f)

        val (wideW, wideH) = computeBoundedMediaSizeDp(2000, 100)
        assertTrue(wideW in 140f..240f)
        assertTrue(wideH in 110f..260f)
        assertEquals(240f, wideW, 0.001f)
        assertEquals(110f, wideH, 0.001f)
    }

    @Test
    fun computeBoundedMediaSizeDpReturnsBoundedFallbackForNullZeroOrNegativeDimensions() {
        val invalidInputs = listOf(
            null to null,
            null to 720,
            1280 to null,
            0 to 0,
            0 to 480,
            640 to 0,
            -320 to 240,
            320 to -240,
            -100 to -200,
        )
        invalidInputs.forEach { (w, h) ->
            val (outW, outH) = computeBoundedMediaSizeDp(w, h)
            assertTrue("Width $outW out of bounds for ($w, $h)", outW in 140f..240f)
            assertTrue("Height $outH out of bounds for ($w, $h)", outH in 110f..260f)
        }
    }

    @Test
    fun conversationAvatarShowsFullSizeOnlineRingOnlyWhenOnlineWithoutBlockingChannelBadge() {
        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    ConversationAvatar(
                        title = "Alice TG",
                        source = MessageSource.TELEGRAM,
                        size = 46.dp,
                        showOnlineIndicator = true,
                        modifier = Modifier.testTag("avatar_online"),
                    )
                    ConversationAvatar(
                        title = "Bob TG",
                        source = MessageSource.TELEGRAM,
                        size = 46.dp,
                        showOnlineIndicator = false,
                        modifier = Modifier.testTag("avatar_offline"),
                    )
                }
            }
        }

        composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithTag("online_indicator", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(46.dp)
            .assertHeightIsEqualTo(46.dp)
        composeRule.onNodeWithTag("avatar_online").assertIsDisplayed()
        composeRule.onNodeWithTag("avatar_offline").assertIsDisplayed()
    }

    @Test
    fun senderAccentColorIsDeterministicForUserIdAndNormalizedKey() {
        val firstById = senderAccentColor(senderKey = "Bob Builder", senderUserId = 8002L, isDarkTheme = true)
        val secondById = senderAccentColor(senderKey = "Bob Builder", senderUserId = 8002L, isDarkTheme = true)
        val renamedById = senderAccentColor(senderKey = "Different Display Name", senderUserId = 8002L, isDarkTheme = true)
        assertEquals(firstById, secondById)
        assertEquals(firstById, renamedById)

        val firstByKey = senderAccentColor(senderKey = "  Alice TG ", senderUserId = null, isDarkTheme = true)
        val secondByKey = senderAccentColor(senderKey = "alice tg", senderUserId = null, isDarkTheme = true)
        val zeroIdFallback = senderAccentColor(senderKey = "ALICE TG", senderUserId = 0L, isDarkTheme = true)
        val negativeIdFallback = senderAccentColor(senderKey = "alice tg", senderUserId = -42L, isDarkTheme = true)
        assertEquals(firstByKey, secondByKey)
        assertEquals(firstByKey, zeroIdFallback)
        assertEquals(firstByKey, negativeIdFallback)
    }

    @Test
    fun senderAccentColorReturnsDarkAndLightHighContrastVariantsAndMultipleHues() {
        val darkPalette = setOf(
            Color(0xFFFF7066),
            Color(0xFFF5A623),
            Color(0xFF4EA8DE),
            Color(0xFFB07CFF),
            Color(0xFF34D399),
            Color(0xFFF472B6),
            Color(0xFF22D3EE),
        )
        val lightPalette = setOf(
            Color(0xFFD9382E),
            Color(0xFFC27803),
            Color(0xFF1D74B3),
            Color(0xFF7C3AED),
            Color(0xFF059669),
            Color(0xFFDB2777),
            Color(0xFF0891B2),
        )

        val distinctDarkColors = mutableSetOf<Color>()
        val distinctLightColors = mutableSetOf<Color>()
        (1L..50L).forEach { userId ->
            val darkColor = senderAccentColor(senderKey = "User $userId", senderUserId = userId, isDarkTheme = true)
            val lightColor = senderAccentColor(senderKey = "User $userId", senderUserId = userId, isDarkTheme = false)
            assertTrue("Unexpected dark color $darkColor", darkColor in darkPalette)
            assertTrue("Unexpected light color $lightColor", lightColor in lightPalette)
            assertNotEquals(darkColor, lightColor)
            assertTrue(
                "Expected light variant $lightColor to have lower luminance than dark variant $darkColor",
                lightColor.luminance() < darkColor.luminance(),
            )
            distinctDarkColors.add(darkColor)
            distinctLightColors.add(lightColor)
        }
        assertEquals(7, distinctDarkColors.size)
        assertEquals(7, distinctLightColors.size)
    }

    @Test
    fun modernBubbleShapeAppliesPointedTailWhenStandaloneOrLastAndSoftGroupedCornersWhenGroupedWithNext() {
        val density = Density(1f)
        val size = Size(200f, 100f)

        val outgoingTail = modernBubbleShape(isOutgoing = true, cornerRadiusDp = 18, isGroupedWithNext = false)
        assertEquals(18f, outgoingTail.topStart.toPx(size, density), 0.01f)
        assertEquals(18f, outgoingTail.topEnd.toPx(size, density), 0.01f)
        assertEquals(18f, outgoingTail.bottomStart.toPx(size, density), 0.01f)
        assertEquals(4f, outgoingTail.bottomEnd.toPx(size, density), 0.01f)

        val incomingTail = modernBubbleShape(isOutgoing = false, cornerRadiusDp = 18, isGroupedWithNext = false)
        assertEquals(18f, incomingTail.topStart.toPx(size, density), 0.01f)
        assertEquals(18f, incomingTail.topEnd.toPx(size, density), 0.01f)
        assertEquals(4f, incomingTail.bottomStart.toPx(size, density), 0.01f)
        assertEquals(18f, incomingTail.bottomEnd.toPx(size, density), 0.01f)

        val outgoingGrouped = modernBubbleShape(isOutgoing = true, cornerRadiusDp = 18, isGroupedWithNext = true)
        assertEquals(18f, outgoingGrouped.topStart.toPx(size, density), 0.01f)
        assertEquals(10f, outgoingGrouped.topEnd.toPx(size, density), 0.01f)
        assertEquals(18f, outgoingGrouped.bottomStart.toPx(size, density), 0.01f)
        assertEquals(10f, outgoingGrouped.bottomEnd.toPx(size, density), 0.01f)

        val incomingGrouped = modernBubbleShape(isOutgoing = false, cornerRadiusDp = 18, isGroupedWithNext = true)
        assertEquals(10f, incomingGrouped.topStart.toPx(size, density), 0.01f)
        assertEquals(18f, incomingGrouped.topEnd.toPx(size, density), 0.01f)
        assertEquals(10f, incomingGrouped.bottomStart.toPx(size, density), 0.01f)
        assertEquals(18f, incomingGrouped.bottomEnd.toPx(size, density), 0.01f)

        val customOutgoingTail = modernBubbleShape(isOutgoing = true, cornerRadiusDp = 14, isGroupedWithNext = false)
        assertEquals(14f, customOutgoingTail.topStart.toPx(size, density), 0.01f)
        assertEquals(4f, customOutgoingTail.bottomEnd.toPx(size, density), 0.01f)

        val customIncomingGrouped = modernBubbleShape(isOutgoing = false, cornerRadiusDp = 14, isGroupedWithNext = true)
        assertEquals(10f, customIncomingGrouped.topStart.toPx(size, density), 0.01f)
        assertEquals(14f, customIncomingGrouped.topEnd.toPx(size, density), 0.01f)
        assertEquals(10f, customIncomingGrouped.bottomStart.toPx(size, density), 0.01f)
        assertEquals(14f, customIncomingGrouped.bottomEnd.toPx(size, density), 0.01f)
    }

    @Test
    fun floatingChatTopBarDisplaysBackPillAvatarTitleSubtitleAndTrailingAction() {
        var backClicks = 0
        var actionClicks = 0

        composeRule.setContent {
            MaterialTheme {
                FloatingChatTopBar(
                    title = "Alice TG",
                    subtitle = "Online",
                    subtitleColor = Color(0xFF22C55E),
                    avatarTestTag = "test_topbar_avatar",
                    showOnlineIndicator = true,
                    onBack = { backClicks++ },
                    backButtonTestTag = "test_topbar_back",
                    barTestTag = "test_floating_bar",
                    trailingAction = { pillColor, _ ->
                        Surface(
                            onClick = { actionClicks++ },
                            shape = CircleShape,
                            color = pillColor,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("test_topbar_action"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Open in Telegram",
                                )
                            }
                        }
                    },
                )
            }
        }

        composeRule.onNodeWithTag("test_floating_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("test_topbar_back")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(42.dp)
            .assertHeightIsEqualTo(42.dp)
            .performClick()
        composeRule.onNodeWithTag("test_topbar_avatar", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(36.dp)
            .assertHeightIsEqualTo(36.dp)
        composeRule.onNodeWithTag("online_indicator", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
        composeRule.onNodeWithText("Online").assertIsDisplayed()
        composeRule.onNodeWithTag("test_topbar_action")
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, backClicks)
        assertEquals(1, actionClicks)
    }

    @Test
    fun floatingComposerBarEmojiToggleShowsStripAndInsertsEmojiIntoDraft() {
        var latestDraft = ""

        composeRule.setContent {
            MaterialTheme {
                var draft by remember { mutableStateOf("Hi ") }
                FloatingComposerBar(
                    draft = draft,
                    onDraftChange = {
                        draft = it
                        latestDraft = it
                    },
                    placeholder = "Message",
                    sendEnabled = draft.isNotBlank(),
                    onSend = {},
                    inputTestTag = "test_composer_input",
                    sendButtonTestTag = "test_composer_send",
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("composer_emoji_strip").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("btn_composer_emoji").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("composer_emoji_strip").assertIsDisplayed()

        composeRule.onNodeWithTag("composer_emoji_🔥").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("Hi 🔥", latestDraft)

        composeRule.onNodeWithTag("btn_composer_emoji").performClick()
        assertEquals(0, composeRule.onAllNodesWithTag("composer_emoji_strip").fetchSemanticsNodes().size)
    }

    @Test
    fun floatingComposerBarEmojiStripAlsoUpdatesBasicTextFieldDraftPath() {
        var latestDraft = ""

        composeRule.setContent {
            MaterialTheme {
                var draft by remember { mutableStateOf("") }
                FloatingComposerBar(
                    draft = draft,
                    onDraftChange = {
                        draft = it
                        latestDraft = it
                    },
                    placeholder = "Text message",
                    sendEnabled = draft.isNotBlank(),
                    onSend = {},
                    inputTestTag = "test_basic_input",
                    sendButtonTestTag = "test_basic_send",
                    onReceiveMediaUri = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("btn_composer_emoji").performClick()
        composeRule.onNodeWithTag("composer_emoji_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("composer_emoji_😀").performClick()
        composeRule.waitForIdle()

        assertEquals("😀", latestDraft)
        composeRule.onNodeWithTag("test_basic_input").assertIsDisplayed().assertTextContains("😀")
    }

    @Test
    fun floatingComposerBarPaperclipAttachButtonIsDisplayedAndClickable() {
        var attachClicks = 0

        composeRule.setContent {
            MaterialTheme {
                FloatingComposerBar(
                    draft = "",
                    onDraftChange = {},
                    placeholder = "Text message",
                    sendEnabled = false,
                    onSend = {},
                    inputTestTag = "test_attach_input",
                    sendButtonTestTag = "test_attach_send",
                    onAttachClick = { attachClicks++ },
                )
            }
        }

        composeRule.onNodeWithTag("btn_attach_media")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(38.dp)
            .assertHeightIsEqualTo(38.dp)
            .performClick()
        composeRule.onNodeWithContentDescription("Attach media", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, attachClicks)
    }

    @Test
    fun floatingComposerBarEditingModeShowsSaveEditActionAndSendModeShowsSendMessage() {
        var isEditing by mutableStateOf(true)
        var actionClicks = 0

        composeRule.setContent {
            MaterialTheme {
                FloatingComposerBar(
                    draft = "Edited text",
                    onDraftChange = {},
                    placeholder = "Edit message",
                    sendEnabled = true,
                    onSend = { actionClicks++ },
                    inputTestTag = "test_edit_input",
                    sendButtonTestTag = "test_edit_send",
                    isEditing = isEditing,
                )
            }
        }

        composeRule.onNodeWithTag("test_edit_send")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(40.dp)
            .assertHeightIsEqualTo(40.dp)
        composeRule.onNodeWithContentDescription("Save edit", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("test_edit_send").performClick()
        assertEquals(1, actionClicks)

        isEditing = false
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Send message", useUnmergedTree = true)
            .assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_attach_media").fetchSemanticsNodes().size)
    }

    @Test
    fun floatingComposerBarProgrammaticReplacementPlacesCursorAtEndAndAppendsSubsequentInput() {
        var draft by mutableStateOf("@g")

        composeRule.setContent {
            MaterialTheme {
                FloatingComposerBar(
                    draft = draft,
                    onDraftChange = { draft = it },
                    placeholder = "Message",
                    sendEnabled = draft.isNotBlank(),
                    onSend = {},
                    inputTestTag = "test_cursor_input",
                    sendButtonTestTag = "test_cursor_send",
                )
            }
        }

        // Simulate user having typed "@g" (selection at end = 2)
        composeRule.onNodeWithTag("test_cursor_input").performClick()
        composeRule.waitForIdle()

        // Programmatically replace draft from "@g" -> "@gif " (simulating tapping @gif chip)
        composeRule.runOnUiThread {
            draft = "@gif "
        }
        composeRule.waitForIdle()

        val nodeAfterChip = composeRule.onNodeWithTag("test_cursor_input").fetchSemanticsNode()
        assertEquals(TextRange(5, 5), nodeAfterChip.config[SemanticsProperties.TextSelectionRange])
        composeRule.onNodeWithTag("test_cursor_input").assertTextEquals("@gif ")

        // Typing "cat" must append to the end ("@gif cat"), NOT in the middle ("@gcatif ")
        composeRule.onNodeWithTag("test_cursor_input").performTextInput("cat")
        composeRule.waitForIdle()
        assertEquals("@gif cat", draft)
        composeRule.onNodeWithTag("test_cursor_input").assertTextEquals("@gif cat")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun floatingComposerBarPreservesMiddleOfSentenceEditingAndResetsCursorOnClearOrEmoji() {
        var draft by mutableStateOf("hello")

        composeRule.setContent {
            MaterialTheme {
                FloatingComposerBar(
                    draft = draft,
                    onDraftChange = { draft = it },
                    placeholder = "Message",
                    sendEnabled = draft.isNotBlank(),
                    onSend = {},
                    inputTestTag = "test_mid_input",
                    sendButtonTestTag = "test_mid_send",
                )
            }
        }

        // Move cursor to index 2 ("he|llo") and insert "X"
        composeRule.onNodeWithTag("test_mid_input").performClick()
        composeRule.onNodeWithTag("test_mid_input").performTextInputSelection(TextRange(2))
        composeRule.onNodeWithTag("test_mid_input").performTextInput("X")
        composeRule.waitForIdle()
        assertEquals("heXllo", draft)

        // Programmatic emoji append jumps cursor to very end
        composeRule.onNodeWithTag("btn_composer_emoji").performClick()
        composeRule.onNodeWithTag("composer_emoji_🔥").performClick()
        composeRule.waitForIdle()
        assertEquals("heXllo🔥", draft)
        val selectionAfterEmoji = composeRule.onNodeWithTag("test_mid_input")
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]
        assertEquals(TextRange(draft.length, draft.length), selectionAfterEmoji)

        // Programmatic clear resets selection to (0, 0)
        composeRule.runOnUiThread {
            draft = ""
        }
        composeRule.waitForIdle()
        val selectionAfterClear = composeRule.onNodeWithTag("test_mid_input")
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]
        assertEquals(TextRange(0, 0), selectionAfterClear)
    }

    @Test
    fun floatingComposerBarBasicTextFieldPathPlacesCursorAtEndAfterProgrammaticTag() {
        var draft by mutableStateOf("@")

        composeRule.setContent {
            MaterialTheme {
                FloatingComposerBar(
                    draft = draft,
                    onDraftChange = { draft = it },
                    placeholder = "Text message",
                    sendEnabled = draft.isNotBlank(),
                    onSend = {},
                    inputTestTag = "test_basic_cursor_input",
                    sendButtonTestTag = "test_basic_cursor_send",
                    onReceiveMediaUri = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("test_basic_cursor_input").performClick()
        composeRule.runOnUiThread {
            draft = "@aigif "
        }
        composeRule.waitForIdle()

        val nodeAfterChip = composeRule.onNodeWithTag("test_basic_cursor_input").fetchSemanticsNode()
        assertEquals(TextRange(7, 7), nodeAfterChip.config[SemanticsProperties.TextSelectionRange])

        composeRule.onNodeWithTag("test_basic_cursor_input").performTextInput("cat")
        composeRule.waitForIdle()
        assertEquals("@aigif cat", draft)
    }
}

