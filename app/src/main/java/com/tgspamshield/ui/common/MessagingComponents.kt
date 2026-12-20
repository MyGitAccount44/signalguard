package com.tgspamshield.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tgspamshield.R
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.ui.telegram.LocalBitmapCache
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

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
    source: MessageSource?,
    modifier: Modifier = Modifier,
    avatarLocalPath: String? = null,
    size: Dp = 46.dp,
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
                    style = if (size < 40.dp) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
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
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
            )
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
        modifier = modifier
            .fillMaxWidth()
            .testTag("inbox_search_field"),
    )
}

fun modernBubbleShape(isOutgoing: Boolean): RoundedCornerShape = RoundedCornerShape(
    topStart = 18.dp,
    topEnd = 18.dp,
    bottomStart = if (isOutgoing) 18.dp else 4.dp,
    bottomEnd = if (isOutgoing) 4.dp else 18.dp,
)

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
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            tonalElevation = 3.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingAction != null) {
                    leadingAction()
                }
                TextField(
                    value = draft,
                    onValueChange = onDraftChange,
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
                IconButton(
                    onClick = onSend,
                    enabled = sendEnabled,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(40.dp)
                        .background(
                            color = if (sendEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = CircleShape,
                        )
                        .testTag(sendButtonTestTag),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = if (sendEnabled) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}
