package com.tgspamshield.ui.settings

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.data.telegram.normalizeTelegramReactionEmoji
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.service.BatteryOptimizationHelper
import com.tgspamshield.sms.DefaultSmsRoleHelper
import com.tgspamshield.ui.common.ChannelIconBadge
import com.tgspamshield.ui.theme.bubbleColorsFor
import com.tgspamshield.ui.theme.isDarkThemeFor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    onOpenLocalAllowlist: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSmsFilterRules: () -> Unit = {},
    onOpenBlockedSmsSenders: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    updateCheckInProgress: Boolean = false,
    updateCheckStatusMessage: String? = null,
    onCheckForUpdates: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val status = uiState.statusMessage
        if (!status.isNullOrBlank()) {
            snackbarHostState.showSnackbar(status)
            viewModel.dismissStatusMessage()
        }
    }

    var isDefaultSmsApp by remember(context) {
        mutableStateOf(DefaultSmsRoleHelper.isDefaultSmsApp(context))
    }
    var isBatteryExempt by remember(context) {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
                isBatteryExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
    }

    SettingsContent(
        uiState = uiState,
        onAllowMutualGroupMembersChange = viewModel::setAllowMutualGroupMembers,
        onOpenLocalAllowlist = onOpenLocalAllowlist,
        onAutoLeaveStrangerGroupsChange = viewModel::setAutoLeaveStrangerGroups,
        onBlockStrangerGroupInviterChange = viewModel::setBlockStrangerGroupInviter,
        onRestrictInvitePrivacy = viewModel::enableContactsOnlyInvitePrivacy,
        onRequestLogOut = viewModel::requestLogOut,
        onDismissLogOutDialog = viewModel::dismissLogOutDialog,
        onConfirmLogOut = viewModel::confirmLogOut,
        modifier = modifier,
        onDismissError = viewModel::dismissError,
        onNotifyAllowedDmsChange = viewModel::setNotifyAllowedDms,
        onOpenAllowedDmChannelSettings = {
            runCatching {
                val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    putExtra(Settings.EXTRA_CHANNEL_ID, ShieldApplication.ALLOWED_DM_CHANNEL_ID)
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(intent)
            }.onFailure {
                runCatching {
                    val fallbackIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        if (context !is Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    context.startActivity(fallbackIntent)
                }
            }
        },
        isDefaultSmsApp = isDefaultSmsApp,
        onRequestDefaultSmsApp = {
            val intent = DefaultSmsRoleHelper.createRequestDefaultSmsIntent(context)
            if (intent != null) {
                runCatching { defaultSmsLauncher.launch(intent) }
            } else {
                isDefaultSmsApp = DefaultSmsRoleHelper.isDefaultSmsApp(context)
            }
        },
        onSmsProtectionEnabledChange = viewModel::setSmsProtectionEnabled,
        onSmsSkipSavedContactsChange = viewModel::setSmsSkipSavedContacts,
        onUnifiedInboxEnabledChange = viewModel::setUnifiedInboxEnabled,
        onOpenSmsFilterRules = onOpenSmsFilterRules,
        onOpenBlockedSmsSenders = onOpenBlockedSmsSenders,
        isBatteryExempt = isBatteryExempt,
        onRequestBatteryExemption = {
            BatteryOptimizationHelper.requestExemption(context)
        },
        onDefaultReactionEmojiChange = viewModel::setDefaultReactionEmoji,
        onOpenAppearance = onOpenAppearance,
        onAutoCheckUpdatesChange = viewModel::setAutoCheckUpdatesEnabled,
        onIncludeBetaUpdatesChange = viewModel::setIncludeBetaUpdates,
        updateCheckInProgress = updateCheckInProgress,
        updateCheckStatusMessage = updateCheckStatusMessage,
        onCheckForUpdates = onCheckForUpdates,
        onAiGifProviderChange = viewModel::setAiGifProvider,
        onAiGifCountChange = viewModel::setAiGifCount,
        onSaveAiGifApiKey = viewModel::setAiGifApiKey,
        onSaveAiGifAccountId = viewModel::setAiGifCloudflareAccountId,
        onSaveAiGifCredentials = viewModel::saveAiGifCredentials,
        snackbarHostState = snackbarHostState,
    )
}

private val DEFAULT_REACTION_EMOJIS = listOf("❤️", "👍", "🔥", "🎉", "😁", "😱", "👎", "🙏")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onAllowMutualGroupMembersChange: (Boolean) -> Unit,
    onOpenLocalAllowlist: () -> Unit,
    onAutoLeaveStrangerGroupsChange: (Boolean) -> Unit,
    onBlockStrangerGroupInviterChange: (Boolean) -> Unit,
    onRestrictInvitePrivacy: () -> Unit,
    onRequestLogOut: () -> Unit,
    onDismissLogOutDialog: () -> Unit,
    onConfirmLogOut: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissError: () -> Unit = {},
    onNotifyAllowedDmsChange: (Boolean) -> Unit = {},
    onOpenAllowedDmChannelSettings: () -> Unit = {},
    isDefaultSmsApp: Boolean = false,
    onRequestDefaultSmsApp: () -> Unit = {},
    onSmsProtectionEnabledChange: (Boolean) -> Unit = {},
    onSmsSkipSavedContactsChange: (Boolean) -> Unit = {},
    onUnifiedInboxEnabledChange: (Boolean) -> Unit = {},
    onOpenSmsFilterRules: () -> Unit = {},
    onOpenBlockedSmsSenders: () -> Unit = {},
    isBatteryExempt: Boolean = true,
    onRequestBatteryExemption: () -> Unit = {},
    onDefaultReactionEmojiChange: (String) -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onAutoCheckUpdatesChange: (Boolean) -> Unit = {},
    onIncludeBetaUpdatesChange: (Boolean) -> Unit = {},
    updateCheckInProgress: Boolean = false,
    updateCheckStatusMessage: String? = null,
    onCheckForUpdates: () -> Unit = {},
    onAiGifProviderChange: (AiGifProvider) -> Unit = {},
    onAiGifCountChange: (Int) -> Unit = {},
    onSaveAiGifApiKey: (AiGifProvider, String) -> Unit = { _, _ -> },
    onSaveAiGifAccountId: (String) -> Unit = {},
    onSaveAiGifCredentials: ((AiGifProvider, String, String) -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        if (!uiState.errorMessage.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissError) {
                        Text(text = "Dismiss")
                    }
                }
            }
        }

        SettingsSectionHeader(
            title = "Global",
            subtitle = "App layout, background reliability & diagnostics",
            icon = Icons.Default.Settings,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.testTag("section_header_global"),
        )

        AppearanceSettingsRowCard(
            colorTheme = uiState.settings.colorTheme,
            themeMode = uiState.settings.themeMode,
            onClick = onOpenAppearance,
        )

        SettingsSectionCard(title = "Inbox Layout") {
            SettingsToggleRow(
                title = "Combine Telegram & SMS in one inbox",
                subtitle = "Off: Separate Telegram and SMS tabs (recommended). On: Single combined Messages tab.",
                checked = uiState.settings.unifiedInboxEnabled,
                onCheckedChange = onUnifiedInboxEnabledChange,
                switchTestTag = "switch_unified_inbox",
            )
        }

        SettingsSectionCard(
            title = "Double-Tap Reaction",
            modifier = Modifier.testTag("settings_default_reaction_card"),
        ) {
            Text(
                text = "Emoji sent when you double-tap a message in Telegram or SMS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DEFAULT_REACTION_EMOJIS.forEach { emoji ->
                    FilterChip(
                        selected = normalizeTelegramReactionEmoji(uiState.settings.defaultReactionEmoji) ==
                            normalizeTelegramReactionEmoji(emoji),
                        onClick = { onDefaultReactionEmojiChange(emoji) },
                        label = {
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        modifier = Modifier.testTag("chip_default_reaction_$emoji"),
                    )
                }
            }
        }

        SettingsSectionCard(
            title = "AI GIF Generator (@aigif)",
            modifier = Modifier.testTag("settings_ai_gif_card"),
        ) {
            val uriHandler = LocalUriHandler.current
            val activeProvider = uiState.settings.aiGifProvider
            val savedApiKey = uiState.settings.apiKeyFor(activeProvider)
            val savedAccountId = uiState.settings.aiGifCloudflareAccountId
            var apiKeyInput by remember(activeProvider, savedApiKey) {
                mutableStateOf(savedApiKey)
            }
            var accountIdInput by remember(activeProvider, savedAccountId) {
                mutableStateOf(savedAccountId)
            }
            var showApiKey by remember(activeProvider) { mutableStateOf(false) }
            var savedFeedbackProvider by remember(activeProvider) {
                mutableStateOf<AiGifProvider?>(null)
            }

            val trimmedKeyInput = apiKeyInput.trim()
            val trimmedAccountIdInput = accountIdInput.trim()
            val hasSavedKey = savedApiKey.isNotBlank()
            val isMatchingSaved = if (activeProvider.requiresAccountId) {
                trimmedKeyInput == savedApiKey && trimmedAccountIdInput == savedAccountId
            } else {
                trimmedKeyInput == savedApiKey
            }
            val isSavedState = hasSavedKey && isMatchingSaved

            val isDarkTheme = isDarkThemeFor(
                colorTheme = uiState.settings.colorTheme,
                themeMode = uiState.settings.themeMode,
                systemDark = isSystemInDarkTheme(),
            )
            val savedGreenColor = if (isDarkTheme) Color(0xFF4ADE80) else Color(0xFF1B873F)
            val savedBannerContainer = if (isDarkTheme) Color(0xFF143522) else Color(0xFFE6F4EA)

            Text(
                text = "Type @aigif <prompt> in any Telegram or SMS chat to generate custom GIFs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Provider",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiGifProvider.entries.forEach { provider ->
                    val tag = when (provider) {
                        AiGifProvider.CLOUDFLARE_FLUX -> "chip_aigif_cloudflare"
                        AiGifProvider.NVIDIA_FLUX -> "chip_aigif_nvidia"
                        AiGifProvider.POLLINATIONS_FREE -> "chip_aigif_pollinations"
                        AiGifProvider.AI_HORDE_FREE -> "chip_aigif_aihorde"
                        AiGifProvider.HUGGINGFACE_FLUX -> "chip_aigif_huggingface"
                        AiGifProvider.GEMINI_SPRITE -> "chip_aigif_gemini"
                        AiGifProvider.FAL_VIDEO -> "chip_aigif_fal"
                    }
                    FilterChip(
                        selected = activeProvider == provider,
                        onClick = { onAiGifProviderChange(provider) },
                        label = { Text(text = provider.displayName) },
                        modifier = Modifier.testTag(tag),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            val isFreeTier = activeProvider.badge.contains("Free", ignoreCase = true)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isFreeTier) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (isFreeTier) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.testTag("badge_aigif_tier"),
                ) {
                    Text(
                        text = activeProvider.badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = activeProvider.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "GIFs per prompt",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = uiState.settings.aiGifCount == 3,
                    onClick = { onAiGifCountChange(3) },
                    label = { Text(text = "3 GIFs") },
                    modifier = Modifier.testTag("chip_aigif_count_3"),
                )
                FilterChip(
                    selected = uiState.settings.aiGifCount == 4,
                    onClick = { onAiGifCountChange(4) },
                    label = { Text(text = "4 GIFs") },
                    modifier = Modifier.testTag("chip_aigif_count_4"),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "API Key Status",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                val isReadyStatus = hasSavedKey || !activeProvider.requiresApiKey
                Text(
                    text = formatAiGifSavedKeyStatus(
                        savedKey = savedApiKey,
                        requiresApiKey = activeProvider.requiresApiKey,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isReadyStatus) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isReadyStatus) {
                        savedGreenColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("text_aigif_key_status"),
                )
            }

            if (activeProvider.requiresAccountId) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = accountIdInput,
                    onValueChange = {
                        accountIdInput = it
                        savedFeedbackProvider = null
                    },
                    singleLine = true,
                    label = { Text(text = "Cloudflare Account ID") },
                    placeholder = { Text(text = "Account ID from Cloudflare Workers AI") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_aigif_account_id"),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = {
                    apiKeyInput = it
                    savedFeedbackProvider = null
                },
                singleLine = true,
                label = {
                    Text(
                        text = if (!activeProvider.requiresApiKey) {
                            "Optional API Key (works without one)"
                        } else {
                            when (activeProvider) {
                                AiGifProvider.HUGGINGFACE_FLUX -> "Hugging Face Access Token"
                                AiGifProvider.CLOUDFLARE_FLUX -> "Cloudflare API Token"
                                AiGifProvider.NVIDIA_FLUX -> "NVIDIA NIM API Key"
                                AiGifProvider.GEMINI_SPRITE -> "Gemini API Key"
                                AiGifProvider.FAL_VIDEO -> "fal.ai API Key"
                                AiGifProvider.POLLINATIONS_FREE,
                                AiGifProvider.AI_HORDE_FREE -> "Optional API Key (works without one)"
                            }
                        },
                    )
                },
                visualTransformation = if (showApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    TextButton(
                        onClick = { showApiKey = !showApiKey },
                        modifier = Modifier.testTag("btn_toggle_aigif_key_visibility"),
                    ) {
                        Text(text = if (showApiKey) "Hide" else "Show")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_aigif_api_key"),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    runCatching { uriHandler.openUri(activeProvider.apiKeyUrl) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_aigif_get_api_key"),
            ) {
                Text(text = "Get ${activeProvider.displayName} API Key ↗")
            }

            if (savedFeedbackProvider == activeProvider && trimmedKeyInput.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = savedBannerContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "✓ Saved ${activeProvider.displayName} API key",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = savedGreenColor,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("text_aigif_key_saved"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        val cleanKey = apiKeyInput.trim()
                        val cleanAccountId = accountIdInput.trim()
                        if (onSaveAiGifCredentials != null) {
                            onSaveAiGifCredentials(activeProvider, cleanKey, cleanAccountId)
                        } else {
                            if (activeProvider.requiresAccountId) {
                                onSaveAiGifAccountId(cleanAccountId)
                            }
                            onSaveAiGifApiKey(activeProvider, cleanKey)
                        }
                        savedFeedbackProvider = activeProvider
                    },
                    enabled = !isSavedState,
                    modifier = Modifier.testTag("btn_save_aigif_key"),
                ) {
                    Text(text = if (isSavedState) "Saved ✓" else "Save")
                }
            }
        }

        SettingsSectionCard(title = "App & Diagnostics") {
            DiagnosticRow(
                label = "Version",
                value = uiState.appVersion,
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            BatteryOptimizationRow(
                isBatteryExempt = isBatteryExempt,
                onRequestBatteryExemption = onRequestBatteryExemption,
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            DiagnosticRow(
                label = "Connection",
                value = formatConnectionState(uiState.connectionState),
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            DiagnosticRow(
                label = "Activated",
                value = formatActivatedAt(uiState.settings.activatedAtEpochSec),
            )
        }

        SettingsSectionCard(
            title = "App Updates",
            modifier = Modifier.testTag("settings_app_updates_card"),
        ) {
            val normalizedVersion = uiState.appVersion.trim().removePrefix("v").removePrefix("V")
            Text(
                text = "SignalGuard v$normalizedVersion (${uiState.appVersionCode})",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SettingsToggleRow(
                title = "Auto-check for updates",
                subtitle = "Periodically check GitHub Releases for newer SignalGuard versions.",
                checked = uiState.settings.autoCheckUpdatesEnabled,
                onCheckedChange = onAutoCheckUpdatesChange,
                switchTestTag = "switch_auto_update",
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SettingsToggleRow(
                title = "Beta updates",
                subtitle = "Opt in to pre-release builds with experimental features",
                checked = uiState.settings.includeBetaUpdates,
                onCheckedChange = onIncludeBetaUpdatesChange,
                switchTestTag = "switch_beta_updates",
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onCheckForUpdates,
                enabled = !updateCheckInProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_check_updates"),
            ) {
                if (updateCheckInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Check for Updates")
            }
            if (!updateCheckStatusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = updateCheckStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("text_update_check_status"),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        SettingsSectionHeader(
            title = "Telegram",
            subtitle = "DM & group spam rules, notifications & account",
            badgeContent = {
                ChannelIconBadge(
                    source = MessageSource.TELEGRAM,
                    size = 22.dp,
                )
            },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.testTag("section_header_telegram"),
        )

        SettingsSectionCard(title = "Allowlist Rules") {
            SettingsToggleRow(
                title = "Allow mutual group members",
                subtitle = "Allow DMs from people who share at least one Telegram group with you.",
                checked = uiState.settings.allowMutualGroupMembers,
                onCheckedChange = onAllowMutualGroupMembersChange,
                switchTestTag = "settings_mutual_groups_switch",
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            OutlinedButton(
                onClick = onOpenLocalAllowlist,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_local_allowlist"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "Local Allowlist")
                    Text(
                        text = "${uiState.allowedUsers.size} allowed",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SettingsSectionCard(title = "Group Protection") {
            SettingsToggleRow(
                title = "Auto-leave stranger groups",
                subtitle = "Automatically leave and delete groups when added by someone not in your contacts.",
                checked = uiState.settings.autoLeaveStrangerGroups,
                onCheckedChange = onAutoLeaveStrangerGroupsChange,
                switchTestTag = "settings_auto_leave_groups_switch",
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            SettingsToggleRow(
                title = "Also block stranger who added me",
                subtitle = "Block the inviter after leaving a stranger-created group.",
                checked = uiState.settings.blockStrangerGroupInviter,
                onCheckedChange = onBlockStrangerGroupInviterChange,
                switchTestTag = "settings_block_inviter_switch",
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Text(
                text = "Telegram Native Invite Privacy (My Contacts)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Status: ${formatInvitePrivacyStatus(uiState.invitePrivacyContactsOnly, uiState.connectionState)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onRestrictInvitePrivacy,
                enabled = uiState.invitePrivacyContactsOnly != true && !uiState.isUpdatingInvitePrivacy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_invite_privacy_button"),
            ) {
                if (uiState.isUpdatingInvitePrivacy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Restrict to Contacts")
            }
        }

        SettingsSectionCard(title = "Notifications") {
            SettingsToggleRow(
                title = "Telegram Message Notifications",
                subtitle = "Notify on incoming Telegram DMs and group messages (spam stays silent)",
                checked = uiState.settings.notifyAllowedDms,
                onCheckedChange = onNotifyAllowedDmsChange,
                switchTestTag = "switch_notify_allowed_dms",
            )

            if (uiState.settings.notifyAllowedDms) {
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "1. In Official Telegram: Settings → Notifications and Sounds → Private Chats → Off.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "2. Keep the 'Allowed Messages' channel enabled in Android settings (you can still keep 'Spam Shield Protection' muted).",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = onOpenAllowedDmChannelSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_allowed_dm_channel_settings"),
                        ) {
                            Text(text = "Allowed Messages Channel Settings")
                        }
                    }
                }
            }
        }

        SettingsSectionCard(title = "Account & Session") {
            val currentUser = uiState.currentUser
            if (currentUser != null) {
                Text(
                    text = currentUser.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                val username = currentUser.username?.trim()?.removePrefix("@")
                if (!username.isNullOrBlank()) {
                    Text(
                        text = "@$username",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val phone = currentUser.phoneNumber?.trim()
                if (!phone.isNullOrBlank()) {
                    val formattedPhone = if (phone.startsWith("+")) phone else "+$phone"
                    Text(
                        text = formattedPhone,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "Not signed in",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onRequestLogOut,
                enabled = !uiState.isLoggingOut,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_logout_button"),
            ) {
                Text(text = if (uiState.isLoggingOut) "Logging Out..." else "Log Out")
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        SettingsSectionHeader(
            title = "SMS",
            subtitle = "Default SMS handler, keyword rules & blocked senders",
            badgeContent = {
                ChannelIconBadge(
                    source = MessageSource.SMS,
                    size = 22.dp,
                )
            },
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.testTag("section_header_sms"),
        )

        SettingsSectionCard(title = "SMS Protection") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Default SMS App",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isDefaultSmsApp) {
                            "SignalGuard handles incoming texts."
                        } else {
                            "Required to filter incoming SMS messages."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                if (isDefaultSmsApp) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onRequestDefaultSmsApp,
                        modifier = Modifier.testTag("btn_settings_set_default_sms"),
                    ) {
                        Text(text = "Set as Default")
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            SettingsToggleRow(
                title = "Enable SMS spam filtering",
                subtitle = "Evaluate incoming texts against your custom rules and blocked senders.",
                checked = uiState.settings.smsProtectionEnabled,
                onCheckedChange = onSmsProtectionEnabledChange,
                switchTestTag = "switch_sms_protection",
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            SettingsToggleRow(
                title = "Skip rules for saved contacts",
                subtitle = "Never drop texts from people in your phone contacts.",
                checked = uiState.settings.smsSkipSavedContacts,
                onCheckedChange = onSmsSkipSavedContactsChange,
                switchTestTag = "switch_sms_skip_contacts",
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            OutlinedButton(
                onClick = onOpenSmsFilterRules,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("row_sms_filter_rules"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "SMS Filter Rules")
                    Text(
                        text = "${uiState.smsRuleCount} rules",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onOpenBlockedSmsSenders,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("row_blocked_sms_senders"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "Blocked SMS Senders")
                    Text(
                        text = "${uiState.blockedSmsSenderCount} blocked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        }

        if (snackbarHostState != null) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (uiState.showLogoutConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissLogOutDialog,
            title = { Text(text = "Log Out?") },
            text = {
                Text(
                    text = "This will sign out of Telegram on this device and stop background spam protection.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmLogOut,
                    modifier = Modifier.testTag("confirm_logout_button"),
                ) {
                    Text(
                        text = "Confirm Log Out",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissLogOutDialog) {
                    Text(text = "Cancel")
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    badgeContent: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = containerColor.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (badgeContent != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = containerColor,
                    contentColor = contentColor,
                ) {
                    Box(
                        modifier = Modifier.padding(7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        badgeContent()
                    }
                }
            } else if (icon != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = containerColor,
                    contentColor = contentColor,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BatteryOptimizationRow(
    isBatteryExempt: Boolean,
    onRequestBatteryExemption: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Battery Optimization",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isBatteryExempt) "Unrestricted" else "Optimized",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (isBatteryExempt) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        if (!isBatteryExempt) {
            Spacer(modifier = Modifier.width(12.dp))
            OutlinedButton(
                onClick = onRequestBatteryExemption,
                modifier = Modifier.testTag("btn_battery_optimization_fix"),
            ) {
                Text(text = "Fix")
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(switchTestTag),
        )
    }
}

@Composable
private fun AppearanceSettingsRowCard(
    colorTheme: AppColorTheme,
    themeMode: ThemeMode,
    onClick: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = isDarkThemeFor(
        colorTheme = colorTheme,
        themeMode = themeMode,
        systemDark = systemDark,
    )
    val accentColor = bubbleColorsFor(colorTheme, useDark).accent

    OutlinedCard(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("row_appearance_settings"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Appearance & Themes",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(color = accentColor, shape = CircleShape)
                            .testTag("appearance_theme_preview_dot"),
                    )
                    Text(
                        text = colorTheme.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open Appearance & Themes",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun formatInvitePrivacyStatus(
    contactsOnly: Boolean?,
    connectionState: ConnectionState,
): String = when (contactsOnly) {
    true -> "Contacts Only"
    false -> "Not Restricted"
    null -> if (connectionState == ConnectionState.CONNECTED) {
        "Checking..."
    } else {
        "Unavailable"
    }
}

private fun formatConnectionState(connectionState: ConnectionState): String =
    when (connectionState) {
        ConnectionState.WAITING_FOR_NETWORK -> "Waiting for Network"
        ConnectionState.CONNECTING_TO_PROXY -> "Connecting to Proxy"
        ConnectionState.CONNECTING -> "Connecting"
        ConnectionState.UPDATING -> "Updating"
        ConnectionState.CONNECTED -> "Connected"
    }

private val activatedAtFormatter: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

private fun formatActivatedAt(epochSec: Long): String {
    if (epochSec <= 0L) return "Not yet activated"
    return Instant.ofEpochSecond(epochSec)
        .atZone(ZoneId.systemDefault())
        .format(activatedAtFormatter)
}

internal fun formatAiGifSavedKeyStatus(
    savedKey: String,
    requiresApiKey: Boolean = true,
): String {
    val trimmed = savedKey.trim()
    if (trimmed.isEmpty()) {
        return if (requiresApiKey) {
            "No key saved yet"
        } else {
            "✓ Ready to use (no API key required)"
        }
    }
    return if (trimmed.length <= 4) {
        "✓ Key saved (••••)"
    } else {
        "✓ Key saved (••••${trimmed.takeLast(4)})"
    }
}
