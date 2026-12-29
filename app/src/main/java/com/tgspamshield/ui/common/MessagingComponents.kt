package com.tgspamshield.ui.common

import android.content.Context
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgspamshield.R
import com.tgspamshield.domain.messaging.MessageDeliveryStatus
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramLinkPreview
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.DEFAULT_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.clampMessageCornerRadiusDp
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.theme.LocalChatAppearance
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor

private val AvatarPalette = listOf(
    Color(0xFF0284C7),
    Color(0xFF059669),
    Color(0xFF7C3AED),
    Color(0xFFDB2777),
    Color(0xFFD97706),
    Color(0xFF0D9488),
    Color(0xFF4F46E5),
    Color(0xFFE11D48),
)

private val SenderAccentDarkPalette = listOf(
    Color(0xFFFF7066), // Coral Red
    Color(0xFFF5A623), // Warm Amber
    Color(0xFF4EA8DE), // Sky Blue
    Color(0xFFB07CFF), // Soft Violet
    Color(0xFF34D399), // Emerald
    Color(0xFFF472B6), // Rose Pink
    Color(0xFF22D3EE), // Cyan
)

private val SenderAccentLightPalette = listOf(
    Color(0xFFD9382E), // Coral Red (light-mode contrast)
    Color(0xFFC27803), // Warm Amber (light-mode contrast)
    Color(0xFF1D74B3), // Sky Blue (light-mode contrast)
    Color(0xFF7C3AED), // Soft Violet (light-mode contrast)
    Color(0xFF059669), // Emerald (light-mode contrast)
    Color(0xFFDB2777), // Rose Pink (light-mode contrast)
    Color(0xFF0891B2), // Cyan (light-mode contrast)
)

fun senderAccentColor(
    senderKey: String,
    senderUserId: Long? = null,
    isDarkTheme: Boolean = true,
): Color {
    val palette = if (isDarkTheme) SenderAccentDarkPalette else SenderAccentLightPalette
    val index = if (senderUserId != null && senderUserId > 0L) {
        ((senderUserId xor (senderUserId ushr 32)).toInt() and 0x7fffffff) % palette.size
    } else {
        val key = senderKey.trim().lowercase(Locale.ROOT)
        (key.hashCode() and 0x7fffffff) % palette.size
    }
    return palette[index]
}

private val DayOfWeekFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE", Locale.US)

private val MonthDayFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.US)

private val MonthDayYearFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

@Composable
fun ChannelIconBadge(
    source: MessageSource,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    val (bgColor, iconRes, description) = when (source) {
        MessageSource.TELEGRAM -> Triple(
            Color(0xFF2AABEE),
            R.drawable.ic_channel_telegram,
            "Telegram",
        )
        MessageSource.SMS -> Triple(
            Color(0xFF10B981),
            R.drawable.ic_channel_sms,
            "SMS",
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

@Composable
fun ConversationAvatar(
    title: String,
    source: MessageSource? = null,
    modifier: Modifier = Modifier,
    avatarLocalPath: String? = null,
    size: Dp = 46.dp,
    showOnlineIndicator: Boolean = false,
) {
    val normalized = title.trim().lowercase(Locale.ROOT)
    val paletteIndex = ((normalized.hashCode().toLong() and 0x7FFFFFFFL) % AvatarPalette.size).toInt()
    val avatarColor = AvatarPalette[paletteIndex]
    val initials = extractAvatarInitials(title)

    var avatarBitmap by remember(avatarLocalPath) {
        mutableStateOf(
            if (!avatarLocalPath.isNullOrBlank()) {
                LocalBitmapCache.getCached(avatarLocalPath, 256)
            } else {
                null
            },
        )
    }
    if (!avatarLocalPath.isNullOrBlank()) {
        LaunchedEffect(avatarLocalPath) {
            if (avatarBitmap == null) {
                avatarBitmap = LocalBitmapCache.loadDownsampledBitmap(
                    path = avatarLocalPath,
                    maxDimensionPx = 256,
                )
            }
        }
    }

    Box(modifier = modifier.size(size)) {
        val loadedBitmap = avatarBitmap
        if (loadedBitmap != null) {
            Image(
                bitmap = loadedBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(avatarColor),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials,
                    color = Color.White,
                    style = when {
                        size <= 22.dp -> MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                        )
                        size < 40.dp -> MaterialTheme.typography.labelMedium
                        else -> MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        if (showOnlineIndicator) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(2.5.dp, Color(0xFF22C55E), CircleShape)
                    .testTag("online_indicator"),
            )
        }

        if (source != null) {
            ChannelIconBadge(
                source = source,
                size = 18.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
    }
}

internal fun extractAvatarInitials(title: String): String {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return "#"
    val firstChar = trimmed.first()
    if (firstChar == '+' || firstChar.isDigit()) return "#"

    val words = trimmed.split(Regex("\\s+")).filter { word ->
        word.any { it.isLetter() }
    }
    if (words.isEmpty()) return "#"

    val firstInitial = words.first().first { it.isLetter() }.uppercaseChar()
    return if (words.size >= 2) {
        val secondInitial = words[1].first { it.isLetter() }.uppercaseChar()
        "$firstInitial$secondInitial"
    } else {
        firstInitial.toString()
    }
}

fun formatRelativeTimestamp(
    epochMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (epochMs <= 0L) return ""

    val diffMs = nowMs - epochMs
    if (diffMs < 60_000L) return "Just now"
    if (diffMs < 3_600_000L) return "${diffMs / 60_000L}m"

    val date = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
    val nowDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

    if (date == nowDate && diffMs < 86_400_000L) {
        return "${diffMs / 3_600_000L}h"
    }
    if (date == nowDate.minusDays(1)) {
        return "Yesterday"
    }
    val daysBetween = ChronoUnit.DAYS.between(date, nowDate)
    if (daysBetween in 2..6) {
        return DayOfWeekFormatter.format(date)
    }
    return MonthDayFormatter.format(date)
}

fun formatChatDateDivider(
    epochMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (epochMs <= 0L) return ""

    val date = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
    val nowDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

    return when {
        date == nowDate -> "Today"
        date == nowDate.minusDays(1) -> "Yesterday"
        date.year == nowDate.year -> MonthDayFormatter.format(date)
        else -> MonthDayYearFormatter.format(date)
    }
}

fun formatChatTime(
    context: Context,
    epochMs: Long,
): String = formatChatTime(
    epochMs = epochMs,
    is24Hour = DateFormat.is24HourFormat(context),
)

fun formatChatTime(
    epochMs: Long,
    is24Hour: Boolean,
    locale: Locale = Locale.getDefault(),
    timeZone: TimeZone = TimeZone.getDefault(),
): String {
    if (epochMs <= 0L) return ""
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern, locale)
        .withZone(timeZone.toZoneId())
        .format(Instant.ofEpochMilli(epochMs))
}

@Composable
fun ChatDateDivider(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("chat_date_divider"),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun InboxSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
) {
    val fieldModifier = if (focusRequester != null) {
        modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .testTag("inbox_search_field")
    } else {
        modifier
            .fillMaxWidth()
            .testTag("inbox_search_field")
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        leadingIcon = if (onClose != null) {
            {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("btn_close_inbox_search"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close search",
                    )
                }
            }
        } else {
            {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                )
            }
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("btn_clear_inbox_search"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                    )
                }
            }
        } else {
            null
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = fieldModifier,
    )
}

@Composable
fun FloatingChatTopBar(
    title: String,
    subtitle: String?,
    avatarTestTag: String,
    onBack: () -> Unit,
    backButtonTestTag: String,
    barTestTag: String,
    modifier: Modifier = Modifier,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    avatarLocalPath: String? = null,
    showOnlineIndicator: Boolean = false,
    backContentDescription: String = "Back",
    trailingAction: (@Composable (pillColor: Color, borderColor: Color) -> Unit)? = null,
) {
    val pillColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val borderStroke = BorderStroke(0.5.dp, borderColor)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(barTestTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onBack,
            shape = CircleShape,
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = borderStroke,
            modifier = Modifier
                .size(42.dp)
                .testTag(backButtonTestTag),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = backContentDescription,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = borderStroke,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 42.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConversationAvatar(
                    title = title,
                    avatarLocalPath = avatarLocalPath,
                    size = 36.dp,
                    showOnlineIndicator = showOnlineIndicator,
                    modifier = Modifier.testTag(avatarTestTag),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (trailingAction != null) {
            trailingAction(pillColor, borderColor)
        }
    }
}

fun modernBubbleShape(
    isOutgoing: Boolean,
    cornerRadiusDp: Int = DEFAULT_MESSAGE_CORNER_DP,
    isGroupedWithNext: Boolean = false,
): RoundedCornerShape {
    val radius = clampMessageCornerRadiusDp(cornerRadiusDp)
    val fullRadius = radius.dp
    val tailRadius = minOf(4, radius).dp
    val groupedRadius = minOf(10, radius).dp
    return if (isGroupedWithNext) {
        RoundedCornerShape(
            topStart = if (isOutgoing) fullRadius else groupedRadius,
            topEnd = if (isOutgoing) groupedRadius else fullRadius,
            bottomStart = if (isOutgoing) fullRadius else groupedRadius,
            bottomEnd = if (isOutgoing) groupedRadius else fullRadius,
        )
    } else {
        RoundedCornerShape(
            topStart = fullRadius,
            topEnd = fullRadius,
            bottomStart = if (isOutgoing) fullRadius else tailRadius,
            bottomEnd = if (isOutgoing) tailRadius else fullRadius,
        )
    }
}

internal fun samplePaletteColor(
    palette: List<Color>,
    fraction: Float,
): Color {
    if (palette.isEmpty()) return Color.Transparent
    if (palette.size == 1) return palette.first()
    val clamped = fraction.coerceIn(0f, 1f)
    val maxIndex = palette.lastIndex
    val scaled = clamped * maxIndex
    val lowerIndex = floor(scaled).toInt().coerceIn(0, maxIndex - 1)
    val localT = (scaled - lowerIndex).coerceIn(0f, 1f)
    return lerp(palette[lowerIndex], palette[lowerIndex + 1], localT)
}

internal const val MIN_BUBBLE_GRADIENT_SPAN = 0.55f

internal fun computeVisibleGradientBounds(
    rawTop: Float,
    rawBottom: Float,
    minSpan: Float = MIN_BUBBLE_GRADIENT_SPAN,
): Pair<Float, Float> {
    val clampedMinSpan = minSpan.coerceIn(0f, 1f)
    val clampedTop = rawTop.coerceIn(0f, 1f)
    val clampedBottom = rawBottom.coerceIn(clampedTop, 1f)
    val span = maxOf(clampedBottom - clampedTop, clampedMinSpan).coerceAtMost(1f)
    val center = (clampedTop + clampedBottom) * 0.5f
    val half = span * 0.5f
    var start = center - half
    var end = center + half
    if (start < 0f) {
        start = 0f
        end = span.coerceAtMost(1f)
    } else if (end > 1f) {
        end = 1f
        start = (1f - span).coerceAtLeast(0f)
    }
    return start to end
}

fun interpolateGradientSlice(
    palette: List<Color>,
    topFraction: Float,
    bottomFraction: Float,
): List<Color> {
    if (palette.isEmpty()) return emptyList()
    if (palette.size == 1) return listOf(palette.first(), palette.first())
    val start = topFraction.coerceIn(0f, 1f)
    val end = bottomFraction.coerceIn(start, 1f)
    val topColor = samplePaletteColor(palette, start)
    val bottomColor = samplePaletteColor(palette, end)
    return if (palette.size >= 3) {
        val midColor = samplePaletteColor(palette, (start + end) * 0.5f)
        listOf(topColor, midColor, bottomColor)
    } else {
        listOf(topColor, bottomColor)
    }
}

@Composable
fun ChatBubbleBox(
    solidColor: Color,
    gradientColors: List<Color>?,
    shape: Shape,
    modifier: Modifier = Modifier,
    afterBackgroundModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val backgroundModifier = if (gradientColors == null || gradientColors.size < 2) {
        Modifier.background(color = solidColor, shape = shape)
    } else {
        val density = LocalDensity.current
        val configuration = LocalConfiguration.current
        val screenHeightPx = remember(configuration.screenHeightDp, density) {
            with(density) { configuration.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
        }
        var topFraction by remember { mutableFloatStateOf(0f) }
        var bottomFraction by remember { mutableFloatStateOf(1f) }
        val sliceColors = remember(gradientColors, topFraction, bottomFraction) {
            interpolateGradientSlice(
                palette = gradientColors,
                topFraction = topFraction,
                bottomFraction = bottomFraction,
            )
        }
        val brush = remember(sliceColors) {
            Brush.linearGradient(colors = sliceColors)
        }
        Modifier
            .onGloballyPositioned { coords ->
                if (!coords.isAttached) return@onGloballyPositioned
                val windowY = coords.positionInWindow().y
                val height = coords.size.height.toFloat().coerceAtLeast(0f)
                val rawTop = (windowY / screenHeightPx).coerceIn(0f, 1f)
                val rawBottom = ((windowY + height) / screenHeightPx).coerceIn(rawTop, 1f)
                val (newTop, newBottom) = computeVisibleGradientBounds(rawTop, rawBottom)
                if (abs(newTop - topFraction) > 0.002f || abs(newBottom - bottomFraction) > 0.002f) {
                    topFraction = newTop
                    bottomFraction = newBottom
                }
            }
            .background(brush = brush, shape = shape)
    }
    Box(
        modifier = modifier
            .then(backgroundModifier)
            .then(afterBackgroundModifier),
        content = content,
    )
}

@Composable
fun ChatWallpaperBackground(
    pattern: ChatBackgroundPattern,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val bubbleColors = LocalChatAppearance.current.bubbleColors
    val density = LocalDensity.current
    val doodlePath = remember { Path() }
    val doodleStroke = remember(density) {
        Stroke(
            width = with(density) { 1.4.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    Box(
        modifier = modifier
            .background(bubbleColors.wallpaperBase)
            .clipToBounds(),
    ) {
        if (pattern != ChatBackgroundPattern.NONE) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val tint = bubbleColors.patternTint
                when (pattern) {
                    ChatBackgroundPattern.NONE -> Unit

                    ChatBackgroundPattern.SUBTLE_DOTS -> {
                        val spacingPx = 28.dp.toPx()
                        val dotRadiusPx = 1.6.dp.toPx()
                        val dotColor = tint.copy(alpha = 0.11f)
                        val rows = (size.height / spacingPx).toInt() + 2
                        val cols = (size.width / spacingPx).toInt() + 2
                        for (row in 0..rows) {
                            val y = row * spacingPx + spacingPx * 0.5f
                            val staggerX = if (row % 2 == 1) spacingPx * 0.5f else 0f
                            for (col in -1..cols) {
                                val x = col * spacingPx + staggerX
                                drawCircle(
                                    color = dotColor,
                                    radius = dotRadiusPx,
                                    center = Offset(x, y),
                                )
                            }
                        }
                    }

                    ChatBackgroundPattern.CYBER_GRID -> {
                        val stepPx = 36.dp.toPx()
                        val lineStrokePx = 1.dp.toPx()
                        val lineColor = tint.copy(alpha = 0.07f)
                        val accentColor = tint.copy(alpha = 0.14f)
                        val accentRadiusPx = 1.8.dp.toPx()
                        val cols = (size.width / stepPx).toInt() + 1
                        val rows = (size.height / stepPx).toInt() + 1
                        for (col in 0..cols) {
                            val x = col * stepPx
                            drawLine(
                                color = lineColor,
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = lineStrokePx,
                            )
                        }
                        for (row in 0..rows) {
                            val y = row * stepPx
                            drawLine(
                                color = lineColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = lineStrokePx,
                            )
                        }
                        for (row in 0..rows) {
                            val y = row * stepPx
                            for (col in 0..cols) {
                                val x = col * stepPx
                                drawCircle(
                                    color = accentColor,
                                    radius = accentRadiusPx,
                                    center = Offset(x, y),
                                )
                            }
                        }
                    }

                    ChatBackgroundPattern.TELEGRAM_DOODLES -> {
                        val tilePx = 88.dp.toPx()
                        val iconSize = 20.dp.toPx()
                        val half = iconSize * 0.5f
                        val doodleColor = tint.copy(alpha = 0.09f)
                        val rows = (size.height / tilePx).toInt() + 2
                        val cols = (size.width / tilePx).toInt() + 2
                        for (row in 0..rows) {
                            val cy = row * tilePx + tilePx * 0.5f
                            val staggerX = if (row % 2 == 1) tilePx * 0.5f else 0f
                            for (col in -1..cols) {
                                val cx = col * tilePx + tilePx * 0.5f + staggerX
                                val motif = ((row * 3 + col) and 3)
                                when (motif) {
                                    0 -> {
                                        // Paper plane
                                        doodlePath.reset()
                                        doodlePath.moveTo(cx - half, cy)
                                        doodlePath.lineTo(cx + half, cy - half * 0.85f)
                                        doodlePath.lineTo(cx + half * 0.3f, cy + half * 0.85f)
                                        doodlePath.lineTo(cx - half * 0.1f, cy + half * 0.25f)
                                        doodlePath.close()
                                        drawPath(
                                            path = doodlePath,
                                            color = doodleColor,
                                            style = doodleStroke,
                                        )
                                        drawLine(
                                            color = doodleColor,
                                            start = Offset(cx - half * 0.1f, cy + half * 0.25f),
                                            end = Offset(cx + half, cy - half * 0.85f),
                                            strokeWidth = doodleStroke.width,
                                        )
                                    }

                                    1 -> {
                                        // Speech bubble
                                        val w = iconSize
                                        val h = iconSize * 0.72f
                                        drawRoundRect(
                                            color = doodleColor,
                                            topLeft = Offset(cx - w * 0.5f, cy - h * 0.55f),
                                            size = Size(w, h),
                                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                                            style = doodleStroke,
                                        )
                                        drawLine(
                                            color = doodleColor,
                                            start = Offset(cx - w * 0.25f, cy - h * 0.2f),
                                            end = Offset(cx + w * 0.25f, cy - h * 0.2f),
                                            strokeWidth = doodleStroke.width,
                                        )
                                        drawLine(
                                            color = doodleColor,
                                            start = Offset(cx - w * 0.25f, cy + h * 0.05f),
                                            end = Offset(cx + w * 0.1f, cy + h * 0.05f),
                                            strokeWidth = doodleStroke.width,
                                        )
                                    }

                                    2 -> {
                                        // Shield emblem
                                        doodlePath.reset()
                                        doodlePath.moveTo(cx, cy - half * 0.9f)
                                        doodlePath.lineTo(cx + half * 0.75f, cy - half * 0.55f)
                                        doodlePath.lineTo(cx + half * 0.7f, cy + half * 0.2f)
                                        doodlePath.lineTo(cx, cy + half * 0.95f)
                                        doodlePath.lineTo(cx - half * 0.7f, cy + half * 0.2f)
                                        doodlePath.lineTo(cx - half * 0.75f, cy - half * 0.55f)
                                        doodlePath.close()
                                        drawPath(
                                            path = doodlePath,
                                            color = doodleColor,
                                            style = doodleStroke,
                                        )
                                    }

                                    else -> {
                                        // 4-point star
                                        val inner = half * 0.3f
                                        doodlePath.reset()
                                        doodlePath.moveTo(cx, cy - half)
                                        doodlePath.lineTo(cx + inner, cy - inner)
                                        doodlePath.lineTo(cx + half, cy)
                                        doodlePath.lineTo(cx + inner, cy + inner)
                                        doodlePath.lineTo(cx, cy + half)
                                        doodlePath.lineTo(cx - inner, cy + inner)
                                        doodlePath.lineTo(cx - half, cy)
                                        doodlePath.lineTo(cx - inner, cy - inner)
                                        doodlePath.close()
                                        drawPath(
                                            path = doodlePath,
                                            color = doodleColor,
                                            style = doodleStroke,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        content()
    }
}

private val ComposerQuickEmojis = listOf(
    "😀", "😂", "🤣", "❤️", "👍", "🔥", "🎉", "😍",
    "🤔", "😭", "🙌", "🙏", "😎", "🥺", "💯", "✨",
)

internal val SentimentSatisfiedIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "SentimentSatisfied",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11.99f, 2.0f)
            curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.47f, 10.0f, 9.99f, 10.0f)
            curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
            reflectiveCurveTo(17.52f, 2.0f, 11.99f, 2.0f)
            close()
            moveTo(12.0f, 20.0f)
            curveToRelative(-4.42f, 0.0f, -8.0f, -3.58f, -8.0f, -8.0f)
            reflectiveCurveToRelative(3.58f, -8.0f, 8.0f, -8.0f)
            reflectiveCurveToRelative(8.0f, 3.58f, 8.0f, 8.0f)
            reflectiveCurveToRelative(-3.58f, 8.0f, -8.0f, 8.0f)
            close()
            moveTo(15.5f, 8.0f)
            curveToRelative(0.83f, 0.0f, 1.5f, 0.67f, 1.5f, 1.5f)
            reflectiveCurveToRelative(-0.67f, 1.5f, -1.5f, 1.5f)
            reflectiveCurveToRelative(-1.5f, -0.67f, -1.5f, -1.5f)
            reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f)
            close()
            moveTo(8.5f, 8.0f)
            curveToRelative(0.83f, 0.0f, 1.5f, 0.67f, 1.5f, 1.5f)
            reflectiveCurveToRelative(-0.67f, 1.5f, -1.5f, 1.5f)
            reflectiveCurveToRelative(-1.5f, -0.67f, -1.5f, -1.5f)
            reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f)
            close()
            moveTo(12.0f, 16.0f)
            curveToRelative(-1.48f, 0.0f, -2.75f, -0.81f, -3.45f, -2.0f)
            horizontalLineTo(6.88f)
            curveToRelative(0.8f, 2.05f, 2.79f, 3.5f, 5.12f, 3.5f)
            reflectiveCurveToRelative(4.32f, -1.45f, 5.12f, -3.5f)
            horizontalLineToRelative(-1.67f)
            curveToRelative(-0.7f, 1.19f, -1.97f, 2.0f, -3.45f, 2.0f)
            close()
        }
    }.build()
}

internal val AttachFileIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AttachFile",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.5f, 6.0f)
            verticalLineToRelative(11.5f)
            curveToRelative(0.0f, 2.21f, -1.79f, 4.0f, -4.0f, 4.0f)
            reflectiveCurveToRelative(-4.0f, -1.79f, -4.0f, -4.0f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -1.38f, 1.12f, -2.5f, 2.5f, -2.5f)
            reflectiveCurveToRelative(2.5f, 1.12f, 2.5f, 2.5f)
            verticalLineToRelative(10.5f)
            curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
            reflectiveCurveToRelative(-1.0f, -0.45f, -1.0f, -1.0f)
            verticalLineTo(6.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(9.5f)
            curveToRelative(0.0f, 1.38f, 1.12f, 2.5f, 2.5f, 2.5f)
            reflectiveCurveToRelative(2.5f, -1.12f, 2.5f, -2.5f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -2.21f, -1.79f, -4.0f, -4.0f, -4.0f)
            reflectiveCurveTo(7.0f, 2.79f, 7.0f, 5.0f)
            verticalLineToRelative(12.5f)
            curveToRelative(0.0f, 3.04f, 2.46f, 5.5f, 5.5f, 5.5f)
            reflectiveCurveToRelative(5.5f, -2.46f, 5.5f, -5.5f)
            verticalLineTo(6.0f)
            horizontalLineToRelative(-1.5f)
            close()
        }
    }.build()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingComposerBar(
    draft: String,
    onDraftChange: (String) -> Unit,
    placeholder: String,
    sendEnabled: Boolean,
    onSend: () -> Unit,
    inputTestTag: String,
    sendButtonTestTag: String,
    modifier: Modifier = Modifier,
    leadingAction: (@Composable () -> Unit)? = null,
    onAttachClick: (() -> Unit)? = null,
    onReceiveMediaUri: ((uri: Uri, mimeType: String) -> Unit)? = null,
    hasStagedMedia: Boolean = false,
    isEditing: Boolean = false,
) {
    val context = LocalContext.current
    val latestDraft by rememberUpdatedState(draft)
    val latestOnDraftChange by rememberUpdatedState(onDraftChange)
    val latestOnReceiveMediaUri by rememberUpdatedState(onReceiveMediaUri)
    val effectiveSendEnabled = sendEnabled || hasStagedMedia
    var showEmojiStrip by remember { mutableStateOf(false) }

    val pillColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    val pillBorder = BorderStroke(
        width = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (showEmojiStrip) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = pillColor,
                border = pillBorder,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .testTag("composer_emoji_strip"),
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(ComposerQuickEmojis, key = { it }) { emoji ->
                        IconButton(
                            onClick = { latestOnDraftChange(latestDraft + emoji) },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("composer_emoji_$emoji"),
                        ) {
                            Text(
                                text = emoji,
                                fontSize = 20.sp,
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = pillColor,
            border = pillBorder,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { showEmojiStrip = !showEmojiStrip },
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("btn_composer_emoji"),
                ) {
                    Icon(
                        imageVector = SentimentSatisfiedIcon,
                        contentDescription = "Emoji",
                        tint = if (showEmojiStrip) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                if (onReceiveMediaUri != null) {
                    val textFieldState = rememberTextFieldState(initialText = draft)

                    LaunchedEffect(textFieldState) {
                        snapshotFlow { textFieldState.text.toString() }
                            .collect { currentText ->
                                if (currentText != latestDraft) {
                                    latestOnDraftChange(currentText)
                                }
                            }
                    }
                    LaunchedEffect(draft) {
                        if (textFieldState.text.toString() != draft) {
                            textFieldState.setTextAndPlaceCursorAtEnd(draft)
                        }
                    }

                    val receiveContentListener = remember(context) {
                        object : ReceiveContentListener {
                            override fun onReceive(
                                transferableContent: TransferableContent,
                            ): TransferableContent? {
                                val callback = latestOnReceiveMediaUri
                                    ?: return transferableContent
                                if (!transferableContent.hasMediaType(MediaType.Image)) {
                                    return transferableContent
                                }
                                return transferableContent.consume { item ->
                                    val uri = item.uri
                                    if (uri != null) {
                                        val resolvedMime = context.contentResolver.getType(uri)
                                            ?.takeIf { it.isNotBlank() && it != "image/*" }
                                            ?: transferableContent.clipEntry.clipData.description.let { desc ->
                                                (0 until desc.mimeTypeCount)
                                                    .asSequence()
                                                    .map { idx -> desc.getMimeType(idx) }
                                                    .firstOrNull {
                                                        it.startsWith("image/", ignoreCase = true) &&
                                                            it != "image/*"
                                                    }
                                            }
                                            ?: "image/gif"
                                        callback(uri, resolvedMime)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            }
                        }
                    }

                    BasicTextField(
                        state = textFieldState,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorator = TextFieldDecorator { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (textFieldState.text.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .contentReceiver(receiveContentListener)
                            .testTag(inputTestTag),
                    )
                } else {
                    var textFieldValue by remember {
                        mutableStateOf(
                            TextFieldValue(
                                text = draft,
                                selection = TextRange(draft.length),
                            ),
                        )
                    }
                    val currentTextFieldValue = if (textFieldValue.text != draft) {
                        TextFieldValue(
                            text = draft,
                            selection = TextRange(draft.length),
                        ).also { textFieldValue = it }
                    } else {
                        textFieldValue
                    }

                    TextField(
                        value = currentTextFieldValue,
                        onValueChange = { updated ->
                            textFieldValue = updated
                            if (updated.text != draft) {
                                onDraftChange(updated.text)
                            }
                        },
                        placeholder = { Text(placeholder) },
                        maxLines = 4,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(inputTestTag),
                    )
                }

                if (leadingAction != null) {
                    leadingAction()
                } else if (onAttachClick != null) {
                    IconButton(
                        onClick = onAttachClick,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("btn_attach_media"),
                    ) {
                        Icon(
                            imageVector = AttachFileIcon,
                            contentDescription = "Attach media",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(-45f),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = onSend,
                    enabled = effectiveSendEnabled,
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = if (effectiveSendEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                            },
                            shape = CircleShape,
                        )
                        .testTag(sendButtonTestTag),
                ) {
                    Icon(
                        imageVector = if (isEditing) {
                            Icons.Rounded.Check
                        } else {
                            Icons.AutoMirrored.Rounded.Send
                        },
                        contentDescription = if (isEditing) "Save edit" else "Send message",
                        tint = if (effectiveSendEnabled) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private val UrlRegex = Regex("https?://[^\\s<>()]+")
private val TrailingUrlPunctuation = charArrayOf('.', ',', ')', ';', '!', '?')
private val MentionRegex = Regex("(?<![A-Za-z0-9_@])@([A-Za-z0-9_]{3,})")
internal const val MENTION_ANNOTATION_TAG = "MENTION"

internal fun extractLinkRanges(text: String): List<Pair<IntRange, String>> {
    if (text.isEmpty()) return emptyList()
    val results = mutableListOf<Pair<IntRange, String>>()
    for (match in UrlRegex.findAll(text)) {
        val trimmed = match.value.trimEnd(*TrailingUrlPunctuation)
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd >= 0 && trimmed.length > schemeEnd + 3) {
            val start = match.range.first
            val endInclusive = start + trimmed.length - 1
            results.add(IntRange(start, endInclusive) to trimmed)
        }
    }
    return results
}

internal fun extractMentionRanges(
    text: String,
    linkRanges: List<Pair<IntRange, String>> = extractLinkRanges(text),
): List<Pair<IntRange, String>> {
    if (text.isEmpty()) return emptyList()
    val results = mutableListOf<Pair<IntRange, String>>()
    for (match in MentionRegex.findAll(text)) {
        val range = match.range
        val overlapsUrl = linkRanges.any { (urlRange, _) ->
            range.first <= urlRange.last && range.last >= urlRange.first
        }
        if (!overlapsUrl) {
            results.add(range to match.value)
        }
    }
    return results
}

internal fun buildLinkifiedAnnotatedString(
    text: String,
    linkColor: Color,
    onUrlClick: (String) -> Unit,
    onMentionClick: ((String) -> Unit)? = null,
): AnnotatedString {
    val linkRanges = extractLinkRanges(text)
    val mentionRanges = extractMentionRanges(text, linkRanges)
    return buildAnnotatedString {
        append(text)
        val linkStyles = TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                textDecoration = TextDecoration.Underline,
            ),
        )
        linkRanges.forEach { (range, matchedUrl) ->
            addLink(
                url = LinkAnnotation.Url(
                    url = matchedUrl,
                    styles = linkStyles,
                    linkInteractionListener = {
                        onUrlClick(matchedUrl)
                    },
                ),
                start = range.first,
                end = range.last + 1,
            )
        }
        val mentionSpanStyle = SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.None,
        )
        val mentionStyles = TextLinkStyles(style = mentionSpanStyle)
        mentionRanges.forEach { (range, mention) ->
            addStringAnnotation(
                tag = MENTION_ANNOTATION_TAG,
                annotation = mention,
                start = range.first,
                end = range.last + 1,
            )
            if (onMentionClick != null) {
                addLink(
                    clickable = LinkAnnotation.Clickable(
                        tag = MENTION_ANNOTATION_TAG,
                        styles = mentionStyles,
                        linkInteractionListener = {
                            onMentionClick(mention)
                        },
                    ),
                    start = range.first,
                    end = range.last + 1,
                )
            } else {
                addStyle(
                    style = mentionSpanStyle,
                    start = range.first,
                    end = range.last + 1,
                )
            }
        }
    }
}

internal fun extractHostFallback(url: String): String {
    if (url.isBlank()) return ""
    return runCatching {
        URI(url.trim()).host?.removePrefix("www.")?.takeIf { it.isNotBlank() }
    }.getOrNull() ?: url.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .removePrefix("www.")
}

@Composable
fun LinkifiedMessageText(
    text: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onMentionClick: ((String) -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated = remember(text, linkColor, uriHandler, onMentionClick) {
        buildLinkifiedAnnotatedString(
            text = text,
            linkColor = linkColor,
            onUrlClick = { matchedUrl -> runCatching { uriHandler.openUri(matchedUrl) } },
            onMentionClick = onMentionClick,
        )
    }
    Text(
        text = annotated,
        color = color,
        style = style,
        modifier = modifier,
    )
}

internal const val INLINE_MESSAGE_META_MAX_LENGTH = 28

fun shouldUseInlineMessageMeta(text: String): Boolean {
    return text.isNotBlank() &&
        text.length <= INLINE_MESSAGE_META_MAX_LENGTH &&
        '\n' !in text &&
        '\r' !in text
}

@Composable
fun CompactMessageTextWithMeta(
    text: String,
    textColor: Color,
    textStyle: TextStyle,
    showMeta: Boolean,
    modifier: Modifier = Modifier,
    onMentionClick: ((String) -> Unit)? = null,
    metaContent: @Composable () -> Unit,
) {
    if (showMeta && shouldUseInlineMessageMeta(text)) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            LinkifiedMessageText(
                text = text,
                color = textColor,
                style = textStyle,
                onMentionClick = onMentionClick,
                modifier = Modifier.weight(1f, fill = false),
            )
            metaContent()
        }
    } else {
        Column(
            modifier = modifier.width(IntrinsicSize.Max),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            LinkifiedMessageText(
                text = text,
                color = textColor,
                style = textStyle,
                onMentionClick = onMentionClick,
                modifier = Modifier.fillMaxWidth(),
            )
            if (showMeta) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    metaContent()
                }
            }
        }
    }
}

@Composable
fun TelegramLinkPreviewCard(
    preview: TelegramLinkPreview,
    thumbnailPath: String?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val siteLabel = preview.siteName.ifBlank { extractHostFallback(preview.url) }
    var decodedBitmap by remember(thumbnailPath) {
        mutableStateOf(
            if (!thumbnailPath.isNullOrBlank()) {
                LocalBitmapCache.getCached(thumbnailPath, 600)
            } else {
                null
            },
        )
    }
    if (!thumbnailPath.isNullOrBlank()) {
        LaunchedEffect(thumbnailPath) {
            if (decodedBitmap == null) {
                decodedBitmap = LocalBitmapCache.loadDownsampledBitmap(
                    path = thumbnailPath,
                    maxDimensionPx = 600,
                )
            }
        }
    }

    val accent = LocalChatAppearance.current.bubbleColors.accent
    Surface(
        onClick = { onOpenUrl(preview.url) },
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.12f),
        contentColor = LocalContentColor.current,
        modifier = modifier.testTag("telegram_link_preview_card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(accent),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (siteLabel.isNotBlank()) {
                    Text(
                        text = siteLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (preview.title.isNotBlank()) {
                    Text(
                        text = preview.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (preview.description.isNotBlank()) {
                    Text(
                        text = preview.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalContentColor.current.copy(alpha = 0.78f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val bitmap = decodedBitmap
                if (bitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    ) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = preview.title.ifBlank { "Link preview" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (preview.isVideo) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play video",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("link_preview_video_play_icon"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class DeliveryStatusIconSpec(
    val icon: ImageVector,
    val size: Dp,
    val contentDescription: String,
    val tag: String?,
)

@Composable
fun MessageDeliveryStatusIcon(
    status: MessageDeliveryStatus,
    messageId: Long?,
    tint: Color,
    modifier: Modifier = Modifier,
    testTagOverride: String? = null,
) {
    val spec = when (status) {
        MessageDeliveryStatus.SENDING -> DeliveryStatusIconSpec(
            icon = ReceiptScheduleIcon,
            size = 14.dp,
            contentDescription = "Sending",
            tag = messageId?.let { "receipt_sending_$it" },
        )
        MessageDeliveryStatus.SENT -> DeliveryStatusIconSpec(
            icon = Icons.Rounded.Check,
            size = 15.dp,
            contentDescription = "Sent",
            tag = messageId?.let { "receipt_sent_$it" },
        )
        MessageDeliveryStatus.READ -> DeliveryStatusIconSpec(
            icon = ReceiptDoneAllIcon,
            size = 15.dp,
            contentDescription = "Read",
            tag = messageId?.let { "receipt_read_$it" },
        )
    }
    val resolvedTag = testTagOverride ?: spec.tag
    Icon(
        imageVector = spec.icon,
        contentDescription = spec.contentDescription,
        tint = tint,
        modifier = modifier
            .size(spec.size)
            .then(if (resolvedTag != null) Modifier.testTag(resolvedTag) else Modifier),
    )
}

private val ReceiptDoneAllIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ReceiptDoneAll",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(17.3f, 6.3f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0.0f)
            lineToRelative(-5.64f, 5.64f)
            lineToRelative(1.41f, 1.41f)
            lineTo(17.3f, 7.7f)
            curveToRelative(0.38f, -0.38f, 0.38f, -1.02f, 0.0f, -1.4f)
            close()
            moveTo(21.54f, 6.29f)
            lineToRelative(-9.88f, 9.88f)
            lineToRelative(-3.48f, -3.47f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0.0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0.0f, 1.41f)
            lineToRelative(4.18f, 4.18f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
            lineTo(22.95f, 7.71f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0.0f, -1.41f)
            curveToRelative(-0.38f, -0.39f, -1.02f, -0.39f, -1.41f, -0.01f)
            close()
            moveTo(1.12f, 14.12f)
            lineTo(5.3f, 18.3f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
            lineToRelative(0.7f, -0.7f)
            lineToRelative(-4.88f, -4.9f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0.0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.42f)
            close()
        }
    }.build()
}

private val ReceiptScheduleIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ReceiptSchedule",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11.99f, 2.0f)
            curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.47f, 10.0f, 9.99f, 10.0f)
            curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
            reflectiveCurveTo(17.52f, 2.0f, 11.99f, 2.0f)
            close()
            moveTo(12.0f, 20.0f)
            curveToRelative(-4.42f, 0.0f, -8.0f, -3.58f, -8.0f, -8.0f)
            reflectiveCurveToRelative(3.58f, -8.0f, 8.0f, -8.0f)
            reflectiveCurveToRelative(8.0f, 3.58f, 8.0f, 8.0f)
            reflectiveCurveToRelative(-3.58f, 8.0f, -8.0f, 8.0f)
            close()
            moveTo(11.75f, 7.0f)
            curveToRelative(-0.41f, 0.0f, -0.75f, 0.34f, -0.75f, 0.75f)
            verticalLineToRelative(4.68f)
            curveToRelative(0.0f, 0.35f, 0.18f, 0.68f, 0.49f, 0.86f)
            lineToRelative(4.15f, 2.49f)
            curveToRelative(0.36f, 0.21f, 0.82f, 0.1f, 1.03f, -0.26f)
            curveToRelative(0.21f, -0.36f, 0.1f, -0.82f, -0.26f, -1.03f)
            lineToRelative(-3.91f, -2.34f)
            verticalLineTo(7.75f)
            curveTo(12.5f, 7.34f, 12.16f, 7.0f, 11.75f, 7.0f)
            close()
        }
    }.build()
}

fun computeBoundedMediaSizeDp(
    widthPx: Int?,
    heightPx: Int?,
    maxWidthDp: Float = 240f,
    maxHeightDp: Float = 260f,
    minWidthDp: Float = 140f,
    minHeightDp: Float = 110f,
): Pair<Float, Float> {
    val safeMinWidth = minWidthDp.coerceAtMost(maxWidthDp)
    val safeMinHeight = minHeightDp.coerceAtMost(maxHeightDp)
    if (widthPx == null || heightPx == null || widthPx <= 0 || heightPx <= 0) {
        val defaultWidth = 220f.coerceIn(safeMinWidth, maxWidthDp)
        val defaultHeight = (defaultWidth * 3f / 4f).coerceIn(safeMinHeight, maxHeightDp)
        return defaultWidth to defaultHeight
    }
    val aspect = widthPx.toFloat() / heightPx.toFloat()
    var w = maxWidthDp
    var h = w / aspect
    if (h > maxHeightDp) {
        h = maxHeightDp
        w = h * aspect
    }
    return w.coerceIn(safeMinWidth, maxWidthDp) to h.coerceIn(safeMinHeight, maxHeightDp)
}
