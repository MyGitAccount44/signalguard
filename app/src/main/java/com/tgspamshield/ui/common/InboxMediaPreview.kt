package com.tgspamshield.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.messaging.isMediaPreviewLabel
import com.tgspamshield.ui.telegram.LocalBitmapCache

@Composable
fun InboxMediaPreview(
    previewText: String,
    senderName: String? = null,
    thumbnailPath: String? = null,
    isMediaFlag: Boolean = false,
    hasUnread: Boolean = false,
    thumbnailTestTag: String? = null,
    modifier: Modifier = Modifier,
) {
    val cleanSender = senderName?.trim()?.takeIf { it.isNotEmpty() }
    val trimmedPreview = previewText.trim()
    val alreadyPrefixed = cleanSender != null && (
        trimmedPreview.startsWith("$cleanSender:", ignoreCase = true) ||
            trimmedPreview.startsWith("$cleanSender :", ignoreCase = true)
        )
    val showSenderPrefix = cleanSender != null && !alreadyPrefixed

    val baseTextColor = if (hasUnread) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val mediaLabelColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
    val isMedia = isMediaPreviewLabel(
        text = previewText,
        isMediaFlag = isMediaFlag,
        hasThumbnail = !thumbnailPath.isNullOrBlank(),
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (showSenderPrefix) {
            Text(
                text = "$cleanSender:",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (hasUnread) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
        }

        if (!thumbnailPath.isNullOrBlank()) {
            var thumbBitmap by remember(thumbnailPath) {
                mutableStateOf<ImageBitmap?>(
                    LocalBitmapCache.getCached(thumbnailPath, 128)
                        ?: LocalBitmapCache.getCached(
                            LocalBitmapCache.videoFrameCacheKey(thumbnailPath),
                            128,
                        ),
                )
            }
            LaunchedEffect(thumbnailPath) {
                if (thumbBitmap == null) {
                    thumbBitmap = LocalBitmapCache.loadDownsampledBitmap(
                        path = thumbnailPath,
                        maxDimensionPx = 128,
                    ) ?: LocalBitmapCache.loadVideoFrameBitmap(
                        path = thumbnailPath,
                        maxDimensionPx = 128,
                    )
                }
            }

            val loadedBitmap = thumbBitmap
            if (loadedBitmap != null) {
                Image(
                    bitmap = loadedBitmap,
                    contentDescription = "Media thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .then(
                            if (thumbnailTestTag != null) {
                                Modifier.testTag(thumbnailTestTag)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }

        val styledText = if (isMedia) {
            val captionSeparatorIndex = previewText.indexOf(" · ")
            if (captionSeparatorIndex > 0) {
                val mediaPart = previewText.substring(0, captionSeparatorIndex)
                val captionPart = previewText.substring(captionSeparatorIndex)
                buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = mediaLabelColor,
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append(mediaPart)
                    }
                    withStyle(SpanStyle(color = baseTextColor)) {
                        append(captionPart)
                    }
                }
            } else {
                buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = mediaLabelColor,
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append(previewText)
                    }
                }
            }
        } else {
            buildAnnotatedString {
                append(previewText)
            }
        }

        Text(
            text = styledText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (hasUnread) FontWeight.SemiBold else FontWeight.Normal,
            color = baseTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
fun InboxDraftPreview(
    draftText: String,
    draftKey: String,
    modifier: Modifier = Modifier,
) {
    val errorColor = MaterialTheme.colorScheme.error
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    val cleanDraft = draftText.trim().replace('\n', ' ')
    Text(
        text = buildAnnotatedString {
            withStyle(
                SpanStyle(
                    color = errorColor,
                    fontWeight = FontWeight.SemiBold,
                ),
            ) {
                append("Draft: ")
            }
            withStyle(SpanStyle(color = bodyColor)) {
                append(cleanDraft)
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.testTag("inbox_draft_$draftKey"),
    )
}

