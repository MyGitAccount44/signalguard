package com.tgspamshield.ui.telegram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.ui.common.ComposerQuickEmojis

enum class TelegramPickerTab {
    EMOJI,
    STICKERS,
}

@Composable
fun TelegramEmojiStickerPickerDrawer(
    recentStickers: List<TelegramStickerItem>,
    installedStickerPacks: List<TelegramStickerPackSummary>,
    loadedStickerSets: Map<Long, List<TelegramStickerItem>>,
    downloadedPaths: Map<Int, String>,
    isLoadingStickers: Boolean,
    onAppendEmoji: (String) -> Unit,
    onLoadStickerPacks: () -> Unit,
    onSelectStickerPack: (Long) -> Unit,
    onSendSticker: (TelegramStickerItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestMediaDownload: (Int) -> Unit = {},
    initialTab: TelegramPickerTab = TelegramPickerTab.EMOJI,
) {
    var selectedTab by remember { mutableStateOf(initialTab) }

    val drawerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    val drawerBorder = BorderStroke(
        width = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = drawerColor,
        border = drawerBorder,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("emoji_sticker_picker_drawer"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f),
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PickerSegmentedTabButton(
                            label = "Emoji",
                            selected = selectedTab == TelegramPickerTab.EMOJI,
                            onClick = { selectedTab = TelegramPickerTab.EMOJI },
                            testTag = "tab_picker_emoji",
                        )
                        PickerSegmentedTabButton(
                            label = "Stickers",
                            selected = selectedTab == TelegramPickerTab.STICKERS,
                            onClick = { selectedTab = TelegramPickerTab.STICKERS },
                            testTag = "tab_picker_stickers",
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("btn_close_emoji_sticker_picker"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close picker",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )

            when (selectedTab) {
                TelegramPickerTab.EMOJI -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(8),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .testTag("composer_emoji_strip"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(ComposerQuickEmojis, key = { it }) { emoji ->
                            IconButton(
                                onClick = { onAppendEmoji(emoji) },
                                modifier = Modifier
                                    .size(38.dp)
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

                TelegramPickerTab.STICKERS -> {
                    TelegramStickerPickerPanel(
                        recentStickers = recentStickers,
                        installedStickerPacks = installedStickerPacks,
                        loadedStickerSets = loadedStickerSets,
                        downloadedPaths = downloadedPaths,
                        isLoadingStickers = isLoadingStickers,
                        onLoadStickerPacks = onLoadStickerPacks,
                        onSelectStickerPack = onSelectStickerPack,
                        onSendSticker = onSendSticker,
                        onRequestMediaDownload = onRequestMediaDownload,
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerSegmentedTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.testTag(testTag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun TelegramStickerPickerPanel(
    recentStickers: List<TelegramStickerItem>,
    installedStickerPacks: List<TelegramStickerPackSummary>,
    loadedStickerSets: Map<Long, List<TelegramStickerItem>>,
    downloadedPaths: Map<Int, String>,
    isLoadingStickers: Boolean,
    onLoadStickerPacks: () -> Unit,
    onSelectStickerPack: (Long) -> Unit,
    onSendSticker: (TelegramStickerItem) -> Unit,
    modifier: Modifier = Modifier,
    onRequestMediaDownload: (Int) -> Unit = {},
) {
    var selectedPackId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        onLoadStickerPacks()
    }

    LaunchedEffect(installedStickerPacks) {
        val currentId = selectedPackId
        if (currentId != null && installedStickerPacks.none { it.setId == currentId }) {
            selectedPackId = null
        }
    }

    val selectedPack = selectedPackId?.let { id ->
        installedStickerPacks.firstOrNull { it.setId == id }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sticker_picker_panel"),
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .testTag("sticker_pack_strip"),
            contentPadding = PaddingValues(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "recent") {
                val isSelected = selectedPack == null
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                        )
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(10.dp),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable { selectedPackId = null }
                        .testTag("sticker_pack_tab_recent"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "🕒",
                        fontSize = 18.sp,
                    )
                }
            }

            items(installedStickerPacks, key = { it.setId }) { pack ->
                val isSelected = selectedPack?.setId == pack.setId
                StickerPackTabItem(
                    pack = pack,
                    isSelected = isSelected,
                    downloadedPaths = downloadedPaths,
                    onClick = {
                        selectedPackId = pack.setId
                        onSelectStickerPack(pack.setId)
                    },
                    onRequestMediaDownload = onRequestMediaDownload,
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
        )

        if (recentStickers.isEmpty() && installedStickerPacks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoadingStickers) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("sticker_picker_loading"),
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Text(
                        text = "No sticker packs installed on your Telegram account yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("sticker_picker_empty"),
                    )
                }
            }
        } else {
            val sectionTitle = selectedPack?.title?.ifBlank { selectedPack.name } ?: "Recently Used"
            val displayedStickers = if (selectedPack == null) {
                recentStickers
            } else {
                loadedStickerSets[selectedPack.setId] ?: selectedPack.stickers
            }

            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("sticker_section_title"),
            )

            if (displayedStickers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLoadingStickers || (selectedPack != null && selectedPack.setId !in loadedStickerSets)) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("sticker_picker_loading"),
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Text(
                            text = if (selectedPack == null) {
                                "No recent stickers yet"
                            } else {
                                "No stickers in this pack"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("sticker_section_empty"),
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .testTag("sticker_grid"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(
                        items = displayedStickers,
                        key = { index, sticker ->
                            "${selectedPack?.setId ?: -1L}_${index}_${sticker.stickerFileId}"
                        },
                    ) { _, sticker ->
                        StickerGridCell(
                            sticker = sticker,
                            downloadedPaths = downloadedPaths,
                            onSendSticker = onSendSticker,
                            onRequestMediaDownload = onRequestMediaDownload,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StickerPackTabItem(
    pack: TelegramStickerPackSummary,
    isSelected: Boolean,
    downloadedPaths: Map<Int, String>,
    onClick: () -> Unit,
    onRequestMediaDownload: (Int) -> Unit,
) {
    val iconPath = resolvePackIconPath(pack = pack, downloadedPaths = downloadedPaths)
    val downloadId = pack.thumbnailFileId?.takeIf { it > 0 }
        ?: pack.coverStickerFileId?.takeIf { it > 0 }
    if (iconPath == null && downloadId != null) {
        LaunchedEffect(downloadId) {
            onRequestMediaDownload(downloadId)
        }
    }

    val isVideoFrame = iconPath?.endsWith(".webm", ignoreCase = true) == true
    val cacheKey = if (iconPath != null && isVideoFrame) {
        LocalBitmapCache.videoFrameCacheKey(iconPath)
    } else {
        iconPath
    }
    var iconBitmap by remember(iconPath) {
        mutableStateOf<ImageBitmap?>(
            if (cacheKey != null) LocalBitmapCache.getCached(cacheKey, 160) else null,
        )
    }
    LaunchedEffect(iconPath) {
        if (iconPath != null && iconBitmap == null && !iconPath.endsWith(".tgs", ignoreCase = true)) {
            iconBitmap = if (isVideoFrame) {
                LocalBitmapCache.loadVideoFrameBitmap(iconPath, maxDimensionPx = 160)
            } else {
                LocalBitmapCache.loadDownsampledBitmap(iconPath, maxDimensionPx = 160)
            }
        }
    }

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                },
            )
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(10.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .testTag("sticker_pack_tab_${pack.setId}"),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = iconBitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = pack.title.ifBlank { pack.name },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
            )
        } else {
            val fallback = pack.stickers.firstOrNull()?.emoji?.takeIf { it.isNotBlank() }
                ?: pack.title.trim().take(1).ifBlank { "🎭" }
            Text(
                text = fallback,
                fontSize = 18.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StickerGridCell(
    sticker: TelegramStickerItem,
    downloadedPaths: Map<Int, String>,
    onSendSticker: (TelegramStickerItem) -> Unit,
    onRequestMediaDownload: (Int) -> Unit,
) {
    val displayPath = resolveStickerDisplayPath(sticker = sticker, downloadedPaths = downloadedPaths)
    val downloadId = sticker.thumbnailFileId?.takeIf { it > 0 }
        ?: sticker.stickerFileId.takeIf { it > 0 && sticker.format != TelegramStickerFormat.TGS }
    if (displayPath == null && downloadId != null) {
        LaunchedEffect(downloadId) {
            onRequestMediaDownload(downloadId)
        }
    }

    val isVideoFrame = displayPath?.endsWith(".webm", ignoreCase = true) == true
    val cacheKey = if (displayPath != null && isVideoFrame) {
        LocalBitmapCache.videoFrameCacheKey(displayPath)
    } else {
        displayPath
    }
    var stickerBitmap by remember(displayPath) {
        mutableStateOf<ImageBitmap?>(
            if (cacheKey != null) LocalBitmapCache.getCached(cacheKey, 256) else null,
        )
    }
    LaunchedEffect(displayPath) {
        if (displayPath != null && stickerBitmap == null && !displayPath.endsWith(".tgs", ignoreCase = true)) {
            stickerBitmap = if (isVideoFrame) {
                LocalBitmapCache.loadVideoFrameBitmap(displayPath, maxDimensionPx = 256)
            } else {
                LocalBitmapCache.loadDownsampledBitmap(displayPath, maxDimensionPx = 256)
            }
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onSendSticker(sticker) }
            .padding(4.dp)
            .testTag("sticker_item_${sticker.stickerFileId}"),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = stickerBitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = sticker.emoji.takeIf { it.isNotBlank() }?.let { "Sticker $it" } ?: "Sticker",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = sticker.emoji.takeIf { it.isNotBlank() } ?: "🎭",
                fontSize = 28.sp,
            )
        }
    }
}

private fun resolveStickerDisplayPath(
    sticker: TelegramStickerItem,
    downloadedPaths: Map<Int, String>,
): String? {
    val thumbPath = sticker.thumbnailLocalPath?.takeIf { it.isNotBlank() }
        ?: sticker.thumbnailFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
    val mainPath = sticker.localPath?.takeIf { it.isNotBlank() }
        ?: sticker.stickerFileId.takeIf { it > 0 }?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
    return when (sticker.format) {
        TelegramStickerFormat.TGS -> thumbPath
        TelegramStickerFormat.WEBM -> thumbPath ?: mainPath
        TelegramStickerFormat.WEBP -> thumbPath ?: mainPath
    }
}

private fun resolvePackIconPath(
    pack: TelegramStickerPackSummary,
    downloadedPaths: Map<Int, String>,
): String? {
    val thumbPath = pack.thumbnailLocalPath?.takeIf { it.isNotBlank() }
        ?: pack.thumbnailFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
    if (thumbPath != null && !thumbPath.endsWith(".tgs", ignoreCase = true)) {
        return thumbPath
    }
    val coverPath = pack.coverLocalPath?.takeIf { it.isNotBlank() }
        ?: pack.coverStickerFileId?.let { downloadedPaths[it] }?.takeIf { it.isNotBlank() }
    if (coverPath != null && !coverPath.endsWith(".tgs", ignoreCase = true)) {
        return coverPath
    }
    val firstSticker = pack.stickers.firstOrNull() ?: return null
    return resolveStickerDisplayPath(firstSticker, downloadedPaths)
        ?.takeIf { !it.endsWith(".tgs", ignoreCase = true) }
}
