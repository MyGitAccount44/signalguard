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
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.semantics.Role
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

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
    subtitleTestTag: String = "text_chat_subtitle",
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
                            modifier = Modifier.testTag(subtitleTestTag),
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
    customWallpaperPath: String = LocalChatAppearance.current.customWallpaperPath,
    content: @Composable BoxScope.() -> Unit,
) {
    val bubbleColors = LocalChatAppearance.current.bubbleColors
    val density = LocalDensity.current
    val doodlePath = remember { Path() }
    val patternPath = remember { Path() }
    val doodleStroke = remember(density) {
        Stroke(
            width = with(density) { 1.4.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val fineStroke = remember(density) {
        Stroke(
            width = with(density) { 1.0.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    val cachedCustomBitmap = if (
        pattern == ChatBackgroundPattern.CUSTOM_PHOTO && customWallpaperPath.isNotBlank()
    ) {
        LocalBitmapCache.getCached(customWallpaperPath, 1440)
    } else {
        null
    }
    var customBitmap by remember(pattern, customWallpaperPath, cachedCustomBitmap == null) {
        mutableStateOf(cachedCustomBitmap)
    }
    if (pattern == ChatBackgroundPattern.CUSTOM_PHOTO && customWallpaperPath.isNotBlank()) {
        LaunchedEffect(customWallpaperPath, cachedCustomBitmap == null) {
            if (customBitmap == null) {
                customBitmap = LocalBitmapCache.loadDownsampledBitmap(
                    path = customWallpaperPath,
                    maxDimensionPx = 1440,
                )
            }
        }
    }

    Box(
        modifier = modifier
            .background(bubbleColors.wallpaperBase)
            .clipToBounds(),
    ) {
        if (pattern == ChatBackgroundPattern.CUSTOM_PHOTO) {
            val loadedPhoto = customBitmap
            if (loadedPhoto != null) {
                val scrimColor = if (bubbleColors.wallpaperBase.luminance() < 0.5f) {
                    Color.Black.copy(alpha = 0.30f)
                } else {
                    Color.White.copy(alpha = 0.22f)
                }
                Image(
                    bitmap = loadedPhoto,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .testTag("chat_wallpaper_custom_photo"),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(scrimColor),
                )
            }
        } else if (pattern != ChatBackgroundPattern.NONE) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val tint = bubbleColors.patternTint
                when (pattern) {
                    ChatBackgroundPattern.NONE,
                    ChatBackgroundPattern.CUSTOM_PHOTO,
                    -> Unit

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

                    ChatBackgroundPattern.STARFIELD -> {
                        val tilePx = 96.dp.toPx()
                        val starDotColor = tint.copy(alpha = 0.20f)
                        val dimStarColor = tint.copy(alpha = 0.10f)
                        val lineColor = tint.copy(alpha = 0.06f)
                        val lineStrokePx = 0.8.dp.toPx()
                        val cols = (size.width / tilePx).toInt() + 1
                        val rows = (size.height / tilePx).toInt() + 1

                        fun starOffset(row: Int, col: Int, slot: Int): Offset {
                            val seed = ((row * 73856093) xor (col * 19349663) xor (slot * 83492791))
                            val fx = (((seed and 0xFF) / 255f) * 0.72f + 0.14f)
                            val fy = ((((seed ushr 8) and 0xFF) / 255f) * 0.72f + 0.14f)
                            return Offset(col * tilePx + fx * tilePx, row * tilePx + fy * tilePx)
                        }

                        for (row in 0..rows) {
                            for (col in 0..cols) {
                                val p0 = starOffset(row, col, 0)
                                val p1 = starOffset(row, col, 1)
                                val p2 = starOffset(row, col, 2)

                                if ((row + col) % 2 == 0) {
                                    drawLine(
                                        color = lineColor,
                                        start = p0,
                                        end = p1,
                                        strokeWidth = lineStrokePx,
                                    )
                                    drawLine(
                                        color = lineColor,
                                        start = p1,
                                        end = p2,
                                        strokeWidth = lineStrokePx,
                                    )
                                    if (col + 1 <= cols) {
                                        val nextStar = starOffset(row, col + 1, 0)
                                        drawLine(
                                            color = lineColor,
                                            start = p2,
                                            end = nextStar,
                                            strokeWidth = lineStrokePx,
                                        )
                                    }
                                }

                                drawCircle(
                                    color = dimStarColor,
                                    radius = 1.1.dp.toPx(),
                                    center = p1,
                                )
                                drawCircle(
                                    color = starDotColor,
                                    radius = 1.5.dp.toPx(),
                                    center = p2,
                                )

                                if ((row * 3 + col) % 3 == 0) {
                                    val r = 4.2.dp.toPx()
                                    val inner = r * 0.28f
                                    patternPath.reset()
                                    patternPath.moveTo(p0.x, p0.y - r)
                                    patternPath.lineTo(p0.x + inner, p0.y - inner)
                                    patternPath.lineTo(p0.x + r, p0.y)
                                    patternPath.lineTo(p0.x + inner, p0.y + inner)
                                    patternPath.lineTo(p0.x, p0.y + r)
                                    patternPath.lineTo(p0.x - inner, p0.y + inner)
                                    patternPath.lineTo(p0.x - r, p0.y)
                                    patternPath.lineTo(p0.x - inner, p0.y - inner)
                                    patternPath.close()
                                    drawPath(path = patternPath, color = starDotColor)
                                } else {
                                    drawCircle(
                                        color = starDotColor,
                                        radius = 1.8.dp.toPx(),
                                        center = p0,
                                    )
                                }
                            }
                        }
                    }

                    ChatBackgroundPattern.HEX_MESH -> {
                        val r = 22.dp.toPx()
                        val hexHeight = sqrt(3f) * r
                        val horizStep = 1.5f * r
                        val hexColor = tint.copy(alpha = 0.085f)
                        val nodeColor = tint.copy(alpha = 0.14f)
                        val nodeRadius = 1.3.dp.toPx()
                        val cols = (size.width / horizStep).toInt() + 2
                        val rows = (size.height / hexHeight).toInt() + 2

                        for (col in -1..cols) {
                            val cx = col * horizStep
                            val yOffset = if (col and 1 == 1) hexHeight * 0.5f else 0f
                            for (row in -1..rows) {
                                val cy = row * hexHeight + yOffset
                                patternPath.reset()
                                for (i in 0 until 6) {
                                    val angle = (PI / 3.0) * i
                                    val vx = cx + r * cos(angle).toFloat()
                                    val vy = cy + r * sin(angle).toFloat()
                                    if (i == 0) {
                                        patternPath.moveTo(vx, vy)
                                    } else {
                                        patternPath.lineTo(vx, vy)
                                    }
                                    if (i < 2) {
                                        drawCircle(
                                            color = nodeColor,
                                            radius = nodeRadius,
                                            center = Offset(vx, vy),
                                        )
                                    }
                                }
                                patternPath.close()
                                drawPath(
                                    path = patternPath,
                                    color = hexColor,
                                    style = fineStroke,
                                )
                            }
                        }
                    }

                    ChatBackgroundPattern.AURORA -> {
                        val accent = bubbleColors.accent
                        val glowTop = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.16f),
                                tint.copy(alpha = 0.07f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.25f, size.height * 0.22f),
                            radius = maxOf(size.width, size.height) * 0.65f,
                        )
                        drawRect(brush = glowTop)

                        val glowBottom = Brush.radialGradient(
                            colors = listOf(
                                tint.copy(alpha = 0.14f),
                                accent.copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.78f, size.height * 0.72f),
                            radius = maxOf(size.width, size.height) * 0.62f,
                        )
                        drawRect(brush = glowBottom)

                        val bandCount = 4
                        val segments = 12
                        val segWidth = size.width / segments.toFloat()
                        for (band in 0 until bandCount) {
                            val baseY = size.height * (0.16f + band * 0.21f)
                            val amp = (28f + band * 8f)
                            val phase = band * 1.15f
                            patternPath.reset()
                            patternPath.moveTo(0f, baseY)
                            for (seg in 1..segments) {
                                val x = seg * segWidth
                                val y = baseY + sin(seg * 0.55f + phase) * amp
                                val prevX = (seg - 1) * segWidth
                                val prevY = baseY + sin((seg - 1) * 0.55f + phase) * amp
                                patternPath.cubicTo(
                                    prevX + segWidth * 0.4f,
                                    prevY,
                                    x - segWidth * 0.4f,
                                    y,
                                    x,
                                    y,
                                )
                            }
                            patternPath.lineTo(size.width, baseY + size.height * 0.14f)
                            patternPath.lineTo(0f, baseY + size.height * 0.14f)
                            patternPath.close()
                            drawPath(
                                path = patternPath,
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        accent.copy(alpha = 0.05f),
                                        tint.copy(alpha = 0.10f),
                                        accent.copy(alpha = 0.07f),
                                    ),
                                ),
                            )
                        }
                    }

                    ChatBackgroundPattern.TOPOGRAPHY -> {
                        val bandStepPx = 24.dp.toPx()
                        val majorColor = tint.copy(alpha = 0.10f)
                        val minorColor = tint.copy(alpha = 0.055f)
                        val rows = (size.height / bandStepPx).toInt() + 4
                        val cols = 10
                        val segW = size.width / cols.toFloat()

                        for (row in -1..rows) {
                            val baseY = row * bandStepPx
                            val isMajor = row % 3 == 0
                            patternPath.reset()
                            for (col in 0..cols) {
                                val x = col * segW
                                val wave = sin(col * 0.72f + row * 0.45f) * 14.dp.toPx() +
                                    cos(col * 0.35f - row * 0.28f) * 7.dp.toPx()
                                val y = baseY + wave
                                if (col == 0) {
                                    patternPath.moveTo(x, y)
                                } else {
                                    val prevX = (col - 1) * segW
                                    val prevWave = sin((col - 1) * 0.72f + row * 0.45f) * 14.dp.toPx() +
                                        cos((col - 1) * 0.35f - row * 0.28f) * 7.dp.toPx()
                                    val prevY = baseY + prevWave
                                    patternPath.cubicTo(
                                        prevX + segW * 0.45f,
                                        prevY,
                                        x - segW * 0.45f,
                                        y,
                                        x,
                                        y,
                                    )
                                }
                            }
                            drawPath(
                                path = patternPath,
                                color = if (isMajor) majorColor else minorColor,
                                style = fineStroke,
                            )
                        }
                    }
                }
            }
        }
        content()
    }
}

internal val CameraAltIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "CameraAlt",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.0f, 2.0f)
            lineTo(7.17f, 4.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(6.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineToRelative(-3.17f)
            lineTo(15.0f, 2.0f)
            horizontalLineTo(9.0f)
            close()
            moveTo(12.0f, 17.0f)
            curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
            reflectiveCurveToRelative(2.24f, -5.0f, 5.0f, -5.0f)
            reflectiveCurveToRelative(5.0f, 2.24f, 5.0f, 5.0f)
            reflectiveCurveToRelative(-2.24f, 5.0f, -5.0f, 5.0f)
            close()
            moveTo(12.0f, 9.2f)
            curveToRelative(-1.55f, 0.0f, -2.8f, 1.25f, -2.8f, 2.8f)
            reflectiveCurveToRelative(1.25f, 2.8f, 2.8f, 2.8f)
            reflectiveCurveToRelative(2.8f, -1.25f, 2.8f, -2.8f)
            reflectiveCurveToRelative(-1.25f, -2.8f, -2.8f, -2.8f)
            close()
        }
    }.build()
}

internal val GalleryPhotoIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "GalleryPhoto",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(21.0f, 19.0f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineTo(5.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            close()
            moveTo(8.5f, 13.5f)
            lineToRelative(2.5f, 3.01f)
            lineTo(14.5f, 12.0f)
            lineToRelative(4.5f, 6.0f)
            horizontalLineTo(5.0f)
            lineToRelative(3.5f, -4.5f)
            close()
        }
    }.build()
}

internal val ComposerQuickEmojis = listOf(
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

internal val MicIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Mic",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 14.0f)
            curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
            lineTo(15.0f, 5.0f)
            curveToRelative(0.0f, -1.66f, -1.34f, -3.0f, -3.0f, -3.0f)
            reflectiveCurveTo(9.0f, 3.34f, 9.0f, 5.0f)
            verticalLineToRelative(6.0f)
            curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(17.3f, 11.0f)
            curveToRelative(0.0f, 3.0f, -2.54f, 5.1f, -5.3f, 5.1f)
            reflectiveCurveTo(6.7f, 14.0f, 6.7f, 11.0f)
            horizontalLineTo(5.0f)
            curveToRelative(0.0f, 3.41f, 2.72f, 6.23f, 6.0f, 6.72f)
            verticalLineTo(21.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-3.28f)
            curveToRelative(3.28f, -0.48f, 6.0f, -3.3f, 6.0f, -6.72f)
            horizontalLineToRelative(-1.7f)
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
    isEmojiPickerOpen: Boolean? = null,
    onToggleEmojiPicker: (() -> Unit)? = null,
    onLongClickSend: (() -> Unit)? = null,
    showMicWhenEmpty: Boolean = false,
    onStartVoiceRecord: () -> Unit = {},
) {
    val context = LocalContext.current
    val latestDraft by rememberUpdatedState(draft)
    val latestOnDraftChange by rememberUpdatedState(onDraftChange)
    val latestOnReceiveMediaUri by rememberUpdatedState(onReceiveMediaUri)
    val effectiveSendEnabled = sendEnabled || hasStagedMedia
    var showEmojiStrip by remember { mutableStateOf(false) }
    val useInternalEmojiStrip = onToggleEmojiPicker == null
    val emojiButtonActive = isEmojiPickerOpen ?: showEmojiStrip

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
        if (useInternalEmojiStrip && showEmojiStrip) {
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
                    onClick = {
                        if (onToggleEmojiPicker != null) {
                            onToggleEmojiPicker()
                        } else {
                            showEmojiStrip = !showEmojiStrip
                        }
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("btn_composer_emoji"),
                ) {
                    Icon(
                        imageVector = SentimentSatisfiedIcon,
                        contentDescription = "Emoji",
                        tint = if (emojiButtonActive) {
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

                val showMicButton = showMicWhenEmpty && draft.isBlank() && !isEditing && !hasStagedMedia
                if (showMicButton) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape,
                            )
                            .combinedClickable(
                                role = Role.Button,
                                onClick = onStartVoiceRecord,
                            )
                            .testTag("btn_voice_record"),
                    ) {
                        Icon(
                            imageVector = MicIcon,
                            contentDescription = "Record voice message",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                color = if (effectiveSendEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                                },
                                shape = CircleShape,
                            )
                            .combinedClickable(
                                enabled = effectiveSendEnabled,
                                role = Role.Button,
                                onClick = onSend,
                                onLongClick = if (effectiveSendEnabled && onLongClickSend != null) {
                                    onLongClickSend
                                } else {
                                    null
                                },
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

internal val ReceiptScheduleIcon: ImageVector by lazy {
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

val MutedBellIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "MutedBell",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20.0f, 18.69f)
            lineTo(7.84f, 6.14f)
            lineTo(5.27f, 3.49f)
            lineTo(4.0f, 4.76f)
            lineToRelative(2.8f, 2.8f)
            verticalLineToRelative(0.01f)
            curveToRelative(-0.52f, 0.99f, -0.8f, 2.16f, -0.8f, 3.42f)
            verticalLineToRelative(5.0f)
            lineToRelative(-2.0f, 2.0f)
            verticalLineToRelative(1.0f)
            horizontalLineToRelative(13.73f)
            lineToRelative(2.0f, 2.0f)
            lineTo(21.0f, 19.72f)
            lineToRelative(-1.0f, -1.03f)
            close()
            moveTo(12.0f, 22.0f)
            curveToRelative(1.11f, 0.0f, 2.0f, -0.89f, 2.0f, -2.0f)
            horizontalLineToRelative(-4.0f)
            curveToRelative(0.0f, 1.11f, 0.89f, 2.0f, 2.0f, 2.0f)
            close()
            moveTo(18.0f, 14.68f)
            verticalLineTo(11.0f)
            curveToRelative(0.0f, -3.08f, -1.64f, -5.64f, -4.5f, -6.32f)
            verticalLineTo(4.0f)
            curveToRelative(0.0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f)
            reflectiveCurveToRelative(-1.5f, 0.67f, -1.5f, 1.5f)
            verticalLineToRelative(0.68f)
            curveToRelative(-0.15f, 0.03f, -0.29f, 0.08f, -0.42f, 0.12f)
            curveToRelative(-0.1f, 0.03f, -0.2f, 0.07f, -0.3f, 0.11f)
            horizontalLineToRelative(-0.01f)
            curveToRelative(-0.01f, 0.0f, -0.01f, 0.0f, -0.02f, 0.01f)
            curveToRelative(-0.23f, 0.09f, -0.46f, 0.2f, -0.68f, 0.31f)
            curveToRelative(0.0f, 0.0f, -0.01f, 0.0f, -0.01f, 0.01f)
            lineTo(18.0f, 14.68f)
            close()
        }
    }.build()
}

