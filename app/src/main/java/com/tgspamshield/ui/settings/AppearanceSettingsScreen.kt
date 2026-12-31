package com.tgspamshield.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tgspamshield.domain.messaging.MessageDeliveryStatus
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ChatBackgroundPattern
import com.tgspamshield.domain.model.MAX_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.MAX_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.MIN_MESSAGE_CORNER_DP
import com.tgspamshield.domain.model.MIN_MESSAGE_TEXT_SIZE_SP
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.domain.model.clampMessageCornerRadiusDp
import com.tgspamshield.domain.model.clampMessageTextSizeSp
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.ui.common.ChatWallpaperBackground
import com.tgspamshield.ui.common.GalleryPhotoIcon
import com.tgspamshield.ui.common.MessageDeliveryStatusIcon
import com.tgspamshield.ui.common.formatChatTime
import com.tgspamshield.ui.common.modernBubbleShape
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.theme.ChatAppearanceConfig
import com.tgspamshield.ui.theme.ChatBubbleColors
import com.tgspamshield.ui.theme.LocalChatAppearance
import com.tgspamshield.ui.theme.bubbleColorsFor
import com.tgspamshield.ui.theme.effectiveIncomingGradient
import com.tgspamshield.ui.theme.effectiveOutgoingGradient
import com.tgspamshield.ui.theme.isDarkThemeFor
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val CarouselThemeOrder: List<AppColorTheme> = listOf(
    AppColorTheme.MIDNIGHT_CYBER,
    AppColorTheme.NEON_VAPOR,
    AppColorTheme.CYBER_PULSE,
    AppColorTheme.SUNSET_GLOW,
    AppColorTheme.CLASSIC_TELEGRAM,
    AppColorTheme.SUNSET_VIOLET,
    AppColorTheme.EMERALD_MATRIX,
    AppColorTheme.AMBER_GOLD,
    AppColorTheme.AMOLED_BLACK,
    AppColorTheme.DAYLIGHT_BLUE,
)

class AppearanceSettingsViewModel(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val settings: StateFlow<ShieldSettings> = settingsRepository.settings

    fun setColorTheme(theme: AppColorTheme) {
        viewModelScope.launch {
            settingsRepository.setColorTheme(theme)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
        }
    }

    fun setMessageTextSizeSp(sizeSp: Int) {
        viewModelScope.launch {
            settingsRepository.setMessageTextSizeSp(sizeSp)
        }
    }

    fun setMessageCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch {
            settingsRepository.setMessageCornerRadiusDp(radiusDp)
        }
    }

    fun setChatBackgroundPattern(pattern: ChatBackgroundPattern) {
        viewModelScope.launch {
            settingsRepository.setChatBackgroundPattern(pattern)
        }
    }

    fun setCustomWallpaper(path: String) {
        viewModelScope.launch {
            settingsRepository.setCustomWallpaperPath(path)
            settingsRepository.setChatBackgroundPattern(ChatBackgroundPattern.CUSTOM_PHOTO)
        }
    }

    fun setGradientBubblesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setGradientBubblesEnabled(enabled)
        }
    }

    companion object {
        fun factory(
            settingsRepository: SettingsRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(AppearanceSettingsViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return AppearanceSettingsViewModel(
                    settingsRepository = settingsRepository,
                ) as T
            }
        }
    }
}

@Composable
fun AppearanceSettingsRoute(
    viewModel: AppearanceSettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPickCustomWallpaperOverride: (((Uri?) -> Unit) -> Unit)? = null,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val handlePickedWallpaperUri: (Uri?) -> Unit = { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = copyWallpaperUriToFiles(context, uri)
                if (savedPath != null) {
                    viewModel.setCustomWallpaper(savedPath)
                }
            }
        }
    }
    val customWallpaperLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = handlePickedWallpaperUri,
    )

    AppearanceSettingsScreen(
        settings = settings,
        onBack = onBack,
        onMessageTextSizeChange = viewModel::setMessageTextSizeSp,
        onColorThemeChange = viewModel::setColorTheme,
        onThemeModeChange = viewModel::setThemeMode,
        onChatBackgroundPatternChange = viewModel::setChatBackgroundPattern,
        onMessageCornerRadiusChange = viewModel::setMessageCornerRadiusDp,
        onGradientBubblesEnabledChange = viewModel::setGradientBubblesEnabled,
        onPickCustomWallpaper = {
            if (onPickCustomWallpaperOverride != null) {
                onPickCustomWallpaperOverride(handlePickedWallpaperUri)
            } else {
                customWallpaperLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }
        },
        modifier = modifier,
    )
}

internal suspend fun copyWallpaperUriToFiles(
    context: Context,
    uri: Uri,
): String? = withContext(Dispatchers.IO) {
    try {
        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
        if (!dir.isDirectory) return@withContext null
        val target = File(dir, "custom_wallpaper.jpg")
        val inputStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
        inputStream.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        if (target.exists() && target.length() > 0L) {
            LocalBitmapCache.evictPath(target.absolutePath)
            target.absolutePath
        } else {
            null
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
    settings: ShieldSettings,
    onBack: () -> Unit,
    onMessageTextSizeChange: (Int) -> Unit,
    onColorThemeChange: (AppColorTheme) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onChatBackgroundPatternChange: (ChatBackgroundPattern) -> Unit,
    onMessageCornerRadiusChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onGradientBubblesEnabledChange: (Boolean) -> Unit = {},
    onPickCustomWallpaper: () -> Unit = {},
) {
    val systemDark = isSystemInDarkTheme()
    val clampedTextSize = clampMessageTextSizeSp(settings.messageTextSizeSp)
    val clampedCornerRadius = clampMessageCornerRadiusDp(settings.messageCornerRadiusDp)
    val previewDark = isDarkThemeFor(
        colorTheme = settings.colorTheme,
        themeMode = settings.themeMode,
        systemDark = systemDark,
    )
    val previewBubbleColors = bubbleColorsFor(settings.colorTheme, previewDark)
    val previewAppearance = ChatAppearanceConfig(
        colorTheme = settings.colorTheme,
        bubbleColors = previewBubbleColors,
        messageTextSizeSp = clampedTextSize,
        messageCornerRadiusDp = clampedCornerRadius,
        chatBackgroundPattern = settings.chatBackgroundPattern,
        customWallpaperPath = settings.customWallpaperPath,
        gradientBubblesEnabled = settings.gradientBubblesEnabled,
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "Appearance & Themes") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("appearance_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Section 1 — Message Text Size
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("section_message_text_size"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Message Text Size",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "$clampedTextSize sp",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("text_message_text_size"),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Slider(
                        value = clampedTextSize.toFloat(),
                        onValueChange = { value ->
                            onMessageTextSizeChange(value.roundToInt())
                        },
                        valueRange = MIN_MESSAGE_TEXT_SIZE_SP.toFloat()..MAX_MESSAGE_TEXT_SIZE_SP.toFloat(),
                        steps = (MAX_MESSAGE_TEXT_SIZE_SP - MIN_MESSAGE_TEXT_SIZE_SP - 1).coerceAtLeast(0),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("slider_message_text_size"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$MIN_MESSAGE_TEXT_SIZE_SP sp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "$MAX_MESSAGE_TEXT_SIZE_SP sp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Section 2 — Live Chat Preview Card
            CompositionLocalProvider(LocalChatAppearance provides previewAppearance) {
                LiveChatPreviewCard(
                    pattern = settings.chatBackgroundPattern,
                    customWallpaperPath = settings.customWallpaperPath,
                    bubbleColors = previewBubbleColors,
                    textSizeSp = clampedTextSize,
                    cornerRadiusDp = clampedCornerRadius,
                )
            }

            // Section 3 — Color Theme
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("section_color_theme"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                ) {
                    Text(
                        text = "Color Theme",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("color_theme_carousel"),
                    ) {
                        items(
                            items = CarouselThemeOrder,
                            key = { it.name },
                        ) { theme ->
                            val cardDark = isDarkThemeFor(
                                colorTheme = theme,
                                themeMode = settings.themeMode,
                                systemDark = systemDark,
                            )
                            val themeBubbles = bubbleColorsFor(theme, cardDark)
                            ThemePreviewCard(
                                theme = theme,
                                bubbleColors = themeBubbles,
                                gradientBubblesEnabled = settings.gradientBubblesEnabled,
                                selected = settings.colorTheme == theme,
                                onClick = { onColorThemeChange(theme) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Gradient Bubbles",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (settings.colorTheme.isGradientByDefault) {
                                    "Always active on ${settings.colorTheme.displayName}"
                                } else {
                                    "Apply multi-stop gradient to all chat bubbles"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.gradientBubblesEnabled,
                            onCheckedChange = onGradientBubblesEnabledChange,
                            modifier = Modifier.testTag("switch_gradient_bubbles"),
                        )
                    }
                }
            }

            // Section 4 — Display Mode
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("section_display_mode"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = "Display Mode",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("display_mode_segmented_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = {
                                    Text(
                                        text = mode.displayName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_chip_${mode.name}"),
                            )
                        }
                    }
                }
            }

            // Section 5 — Chat Wallpaper Pattern
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("section_chat_wallpaper"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = "Chat Wallpaper Pattern",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wallpaper_pattern_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ChatBackgroundPattern.entries.forEach { pattern ->
                            FilterChip(
                                selected = settings.chatBackgroundPattern == pattern,
                                onClick = {
                                    onChatBackgroundPatternChange(pattern)
                                    if (pattern == ChatBackgroundPattern.CUSTOM_PHOTO &&
                                        settings.customWallpaperPath.isBlank()
                                    ) {
                                        onPickCustomWallpaper()
                                    }
                                },
                                label = { Text(text = pattern.displayName) },
                                modifier = Modifier.testTag("wallpaper_chip_${pattern.name}"),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onPickCustomWallpaper,
                        modifier = Modifier.testTag("btn_pick_custom_wallpaper"),
                    ) {
                        Icon(
                            imageVector = GalleryPhotoIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (settings.customWallpaperPath.isNotBlank()) {
                                "Change Photo"
                            } else {
                                "Choose Photo"
                            },
                        )
                    }
                }
            }

            // Section 6 — Message Corners
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("section_message_corners"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Message Corners",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "$clampedCornerRadius dp",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("text_message_corner_radius"),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Slider(
                        value = clampedCornerRadius.toFloat(),
                        onValueChange = { value ->
                            onMessageCornerRadiusChange(value.roundToInt())
                        },
                        valueRange = MIN_MESSAGE_CORNER_DP.toFloat()..MAX_MESSAGE_CORNER_DP.toFloat(),
                        steps = (MAX_MESSAGE_CORNER_DP - MIN_MESSAGE_CORNER_DP - 1).coerceAtLeast(0),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("slider_message_corners"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$MIN_MESSAGE_CORNER_DP dp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "$MAX_MESSAGE_CORNER_DP dp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChatPreviewCard(
    pattern: ChatBackgroundPattern,
    customWallpaperPath: String,
    bubbleColors: ChatBubbleColors,
    textSizeSp: Int,
    cornerRadiusDp: Int,
) {
    val context = LocalContext.current
    val previewBaseMs = remember {
        LocalDate.of(2026, 1, 15)
            .atTime(9, 41)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }
    val previewIncomingTime = formatChatTime(context, previewBaseMs)
    val previewOutgoingTime = formatChatTime(context, previewBaseMs + 60_000L)
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = textSizeSp.sp,
        lineHeight = (textSizeSp * 1.32f).sp,
    )

    OutlinedCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_chat_preview_card"),
    ) {
        ChatWallpaperBackground(
            pattern = pattern,
            customWallpaperPath = customWallpaperPath,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val currentAppearance = LocalChatAppearance.current
                val incomingGradient = effectiveIncomingGradient(currentAppearance)
                val incomingBubbleShape = modernBubbleShape(
                    isOutgoing = false,
                    cornerRadiusDp = cornerRadiusDp,
                )

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .then(
                                if (incomingGradient != null) {
                                    Modifier.background(
                                        brush = Brush.linearGradient(colors = incomingGradient),
                                        shape = incomingBubbleShape,
                                    )
                                } else {
                                    Modifier.background(
                                        color = bubbleColors.incomingContainer,
                                        shape = incomingBubbleShape,
                                    )
                                },
                            )
                            .testTag("live_preview_incoming_bubble"),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides bubbleColors.incomingContent) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    color = bubbleColors.incomingContent.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .fillMaxHeight()
                                                .background(bubbleColors.accent),
                                        )
                                        Column(
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp,
                                                vertical = 4.dp,
                                            ),
                                        ) {
                                            Text(
                                                text = "You",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = bubbleColors.accent,
                                            )
                                            Text(
                                                text = "Good morning! 👋",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = bubbleColors.incomingContent.copy(alpha = 0.85f),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Do you know what time it is?",
                                    style = bodyStyle,
                                    color = bubbleColors.incomingContent,
                                )
                                Text(
                                    text = previewIncomingTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = bubbleColors.incomingContent.copy(alpha = 0.7f),
                                    modifier = Modifier.align(Alignment.End),
                                )
                            }
                        }
                    }
                }

                val outgoingGradient = effectiveOutgoingGradient(currentAppearance)
                val outgoingBubbleShape = modernBubbleShape(
                    isOutgoing = true,
                    cornerRadiusDp = cornerRadiusDp,
                )

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .then(
                                if (outgoingGradient != null) {
                                    Modifier.background(
                                        brush = Brush.linearGradient(colors = outgoingGradient),
                                        shape = outgoingBubbleShape,
                                    )
                                } else {
                                    Modifier.background(
                                        color = bubbleColors.outgoingContainer,
                                        shape = outgoingBubbleShape,
                                    )
                                },
                            )
                            .testTag("live_preview_outgoing_bubble"),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides bubbleColors.outgoingContent) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "It's morning in Tokyo 😎",
                                    style = bodyStyle,
                                    color = bubbleColors.outgoingContent,
                                )
                                Row(
                                    modifier = Modifier.align(Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = previewOutgoingTime,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = bubbleColors.outgoingContent.copy(alpha = 0.75f),
                                    )
                                    MessageDeliveryStatusIcon(
                                        status = MessageDeliveryStatus.READ,
                                        messageId = null,
                                        tint = bubbleColors.outgoingContent.copy(alpha = 0.78f),
                                        testTagOverride = "preview_receipt_read",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    theme: AppColorTheme,
    bubbleColors: ChatBubbleColors,
    gradientBubblesEnabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderStroke = if (selected) {
        BorderStroke(2.dp, bubbleColors.accent)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val isGradientActive = theme.isGradientByDefault ||
        bubbleColors.isGradientByDefault ||
        gradientBubblesEnabled
    val showIncomingGradientPill = isGradientActive && bubbleColors.incomingGradientColors.size >= 2
    val showOutgoingGradientPill = isGradientActive && bubbleColors.outgoingGradientColors.size >= 2

    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        border = borderStroke,
        modifier = Modifier
            .width(108.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("theme_card_${theme.name}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bubbleColors.wallpaperBase)
                    .padding(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .width(50.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (showIncomingGradientPill) {
                                Modifier.background(
                                    Brush.linearGradient(
                                        colors = bubbleColors.incomingGradientColors,
                                    ),
                                )
                            } else {
                                Modifier.background(bubbleColors.incomingContainer)
                            },
                        )
                        .testTag("theme_card_incoming_pill_${theme.name}"),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(56.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (showOutgoingGradientPill) {
                                Modifier.background(
                                    Brush.linearGradient(
                                        colors = bubbleColors.outgoingGradientColors,
                                    ),
                                )
                            } else {
                                Modifier.background(bubbleColors.outgoingContainer)
                            },
                        )
                        .testTag("theme_card_outgoing_pill_${theme.name}"),
                )
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(bubbleColors.accent)
                            .testTag("theme_card_check_${theme.name}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
            Text(
                text = theme.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
