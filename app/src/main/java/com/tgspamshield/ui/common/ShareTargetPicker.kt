package com.tgspamshield.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgspamshield.PendingSharePayload
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.ui.telegram.DocumentDescriptionIcon
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.telegram.formatFileSize
import java.io.File

internal fun isImageMimeType(mimeType: String?): Boolean =
    mimeType?.trim()?.startsWith("image/", ignoreCase = true) == true

sealed interface ShareTarget {
    val title: String
    val lastMessagePreview: String

    data class Telegram(
        val chatId: Long,
        override val title: String,
        val avatarPath: String? = null,
        override val lastMessagePreview: String = "",
        val kind: TelegramChatKind = TelegramChatKind.PRIVATE,
        val peerUserId: Long? = null,
        val lastMessageEpochMs: Long = 0L,
    ) : ShareTarget

    data class Sms(
        val threadId: Long,
        val address: String,
        override val title: String,
        override val lastMessagePreview: String = "",
        val dateEpochMs: Long = 0L,
    ) : ShareTarget
}

@Composable
fun ShareTargetPickerDialog(
    payload: PendingSharePayload,
    telegramTargets: List<ShareTarget.Telegram>,
    smsTargets: List<ShareTarget.Sms>,
    onSelectTelegram: (Long) -> Unit,
    onSelectSms: (Long, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember(payload) { mutableStateOf("") }
    val trimmedQuery = searchQuery.trim()
    val allMediaItems = payload.allMediaItems
    val isDocumentShare = allMediaItems.any { !isImageMimeType(it.mimeType) }

    val filteredTargets = remember(telegramTargets, smsTargets, trimmedQuery, isDocumentShare) {
        val matchingTelegram = if (trimmedQuery.isEmpty()) {
            telegramTargets
        } else {
            telegramTargets.filter { target ->
                target.title.contains(trimmedQuery, ignoreCase = true)
            }
        }
        val matchingSms = if (isDocumentShare) {
            emptyList()
        } else if (trimmedQuery.isEmpty()) {
            smsTargets
        } else {
            smsTargets.filter { target ->
                target.title.contains(trimmedQuery, ignoreCase = true) ||
                    target.address.contains(trimmedQuery, ignoreCase = true)
            }
        }
        (matchingTelegram + matchingSms).sortedByDescending { target ->
            when (target) {
                is ShareTarget.Telegram -> target.lastMessageEpochMs
                is ShareTarget.Sms -> target.dateEpochMs
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = modifier
                .fillMaxSize()
                .testTag("share_target_picker"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Share to…",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_close_share_picker"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                        )
                    }
                }

                SharePayloadPreviewCard(
                    payload = payload,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("share_payload_preview"),
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search conversations") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("btn_clear_share_search"),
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("share_target_search"),
                )

                HorizontalDivider()

                if (filteredTargets.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (trimmedQuery.isEmpty()) {
                                "No conversations available."
                            } else {
                                "No matching conversations."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("share_target_list"),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        itemsIndexed(
                            items = filteredTargets,
                            key = { index, target ->
                                when (target) {
                                    is ShareTarget.Telegram -> "tg_${target.chatId}_$index"
                                    is ShareTarget.Sms -> "sms_${target.threadId}_${target.address}_$index"
                                }
                            },
                        ) { _, target ->
                            ShareTargetRow(
                                target = target,
                                onClick = {
                                    when (target) {
                                        is ShareTarget.Telegram -> onSelectTelegram(target.chatId)
                                        is ShareTarget.Sms -> onSelectSms(target.threadId, target.address)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharePayloadPreviewCard(
    payload: PendingSharePayload,
    modifier: Modifier = Modifier,
) {
    val allMediaItems = payload.allMediaItems
    val mediaPath = payload.mediaFilePath?.takeIf { it.isNotBlank() }
    val shareText = payload.text?.takeIf { it.isNotBlank() }
    val isMultiItem = allMediaItems.size > 1
    val previewPath = if (isMultiItem) allMediaItems.first().filePath else mediaPath
    val previewMime = if (isMultiItem) allMediaItems.first().mimeType else payload.mimeType
    val allImages = allMediaItems.all { isImageMimeType(it.mimeType) }
    val isDocument = previewPath != null && !isImageMimeType(previewMime)
    val isGif = previewPath != null && !isDocument && (
        previewMime?.contains("gif", ignoreCase = true) == true ||
            previewPath.endsWith(".gif", ignoreCase = true)
        )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (previewPath != null) {
                if (isDocument) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .testTag("share_preview_document_icon"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = DocumentDescriptionIcon,
                            contentDescription = "Shared document",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                } else if (isGif) {
                    AnimatedGifImage(
                        source = previewPath,
                        contentDescription = "Shared GIF",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .testTag("share_preview_thumbnail"),
                    )
                } else {
                    var previewBitmap by remember(previewPath) {
                        mutableStateOf<ImageBitmap?>(
                            LocalBitmapCache.getCached(previewPath, 256),
                        )
                    }
                    LaunchedEffect(previewPath) {
                        if (previewBitmap == null) {
                            previewBitmap = LocalBitmapCache.loadDownsampledBitmap(
                                path = previewPath,
                                maxDimensionPx = 256,
                            )
                        }
                    }
                    val loaded = previewBitmap
                    if (loaded != null) {
                        Image(
                            bitmap = loaded,
                            contentDescription = "Shared photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .testTag("share_preview_thumbnail"),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .testTag("share_preview_thumbnail"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "📷",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (isMultiItem) {
                    val countLabel = if (allImages) {
                        "${allMediaItems.size} photos"
                    } else {
                        "${allMediaItems.size} files"
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("share_preview_multi_count"),
                    )
                    if (shareText != null) {
                        Text(
                            text = shareText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!allImages) {
                        Text(
                            text = "Files & APKs can be shared to Telegram chats",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (mediaPath != null) {
                    if (isDocument) {
                        val displayFileName = payload.fileName?.takeIf { it.isNotBlank() }
                            ?: File(mediaPath).name.ifBlank { "Document" }
                        val resolvedSizeBytes = payload.fileSizeBytes?.takeIf { it > 0L }
                            ?: File(mediaPath).takeIf { it.exists() }?.length()?.takeIf { it > 0L }
                        Text(
                            text = displayFileName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("share_preview_document_name"),
                        )
                        if (resolvedSizeBytes != null) {
                            Text(
                                text = formatFileSize(resolvedSizeBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("share_preview_document_size"),
                            )
                        }
                        if (shareText != null) {
                            Text(
                                text = shareText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Files & APKs can be shared to Telegram chats",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = if (isGif) "GIF" else "Photo",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (shareText != null) {
                            Text(
                                text = shareText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else if (shareText != null) {
                    Text(
                        text = shareText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareTargetRow(
    target: ShareTarget,
    onClick: () -> Unit,
) {
    val source: MessageSource
    val displayTitle: String
    val avatarPath: String?
    val preview: String
    val rowTestTag: String

    when (target) {
        is ShareTarget.Telegram -> {
            source = MessageSource.TELEGRAM
            displayTitle = target.title.ifBlank { "Telegram Chat" }
            avatarPath = target.avatarPath?.takeIf { it.isNotBlank() }
            preview = target.lastMessagePreview.trim()
            rowTestTag = "share_target_tg_${target.chatId}"
        }
        is ShareTarget.Sms -> {
            source = MessageSource.SMS
            displayTitle = target.title.ifBlank { target.address.ifBlank { "SMS" } }
            avatarPath = null
            preview = target.lastMessagePreview.trim().ifBlank {
                if (target.address.isNotBlank() && target.address != displayTitle) {
                    target.address
                } else {
                    ""
                }
            }
            rowTestTag = "share_target_sms_${target.threadId}"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(rowTestTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConversationAvatar(
            title = displayTitle,
            source = source,
            avatarLocalPath = avatarPath,
            size = 44.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                ChannelIconBadge(source = source, size = 18.dp)
            }
            if (preview.isNotBlank()) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
