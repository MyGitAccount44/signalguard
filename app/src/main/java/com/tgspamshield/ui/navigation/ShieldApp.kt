package com.tgspamshield.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tgspamshield.PendingSharePayload
import com.tgspamshield.R
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.di.AppContainer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.ui.auth.AuthOnboardingRoute
import com.tgspamshield.ui.auth.AuthViewModel
import com.tgspamshield.ui.common.ShareTarget
import com.tgspamshield.ui.common.ShareTargetPickerDialog
import com.tgspamshield.ui.common.isImageMimeType
import com.tgspamshield.ui.dashboard.DashboardRoute
import com.tgspamshield.ui.dashboard.DashboardViewModel
import com.tgspamshield.ui.inbox.UnifiedInboxRoute
import com.tgspamshield.ui.inbox.UnifiedInboxViewModel
import com.tgspamshield.ui.log.BlockedLogRoute
import com.tgspamshield.ui.log.BlockedLogViewModel
import com.tgspamshield.ui.settings.AppearanceSettingsRoute
import com.tgspamshield.ui.settings.AppearanceSettingsViewModel
import com.tgspamshield.ui.settings.BlockedSmsSendersRoute
import com.tgspamshield.ui.settings.LocalAllowlistRoute
import com.tgspamshield.ui.settings.SettingsRoute
import com.tgspamshield.ui.settings.SettingsViewModel
import com.tgspamshield.ui.settings.SmsRulesRoute
import com.tgspamshield.ui.settings.SmsRulesViewModel
import com.tgspamshield.ui.sms.SmsInboxRoute
import com.tgspamshield.ui.sms.SmsInboxViewModel
import com.tgspamshield.ui.sms.SmsThreadRoute
import com.tgspamshield.ui.sms.SmsThreadViewModel
import com.tgspamshield.ui.telegram.TelegramChatRoute
import com.tgspamshield.ui.telegram.TelegramChatViewModel
import com.tgspamshield.ui.telegram.TelegramInboxRoute
import com.tgspamshield.ui.telegram.TelegramInboxViewModel
import com.tgspamshield.ui.update.AppUpdateViewModel
import com.tgspamshield.ui.update.UpdateDialog
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class SmsDeepLink(
    val threadId: Long = 0L,
    val address: String = "",
    val draft: String = "",
)

data class TelegramDeepLink(
    val chatId: Long,
    val title: String = "",
    val peerUserId: Long? = null,
    val kind: TelegramChatKind = TelegramChatKind.PRIVATE,
)

enum class MainTab(val label: String, val testTag: String) {
    DASHBOARD("Dashboard", "nav_tab_dashboard"),
    TELEGRAM("Telegram", "nav_tab_telegram"),
    SMS("SMS", "nav_tab_sms"),
    MESSAGES("Messages", "nav_tab_messages"),
    BLOCKED_LOG("Blocked", "nav_tab_blocked_log"),
    SETTINGS("Settings", "nav_tab_settings"),
}

private const val LOCAL_ALLOWLIST_ROUTE = "local_allowlist"
private const val SMS_FILTER_RULES_ROUTE = "sms_filter_rules"
private const val BLOCKED_SMS_SENDERS_ROUTE = "blocked_sms_senders"
private const val APPEARANCE_ROUTE = "appearance"
private const val SMS_THREAD_ROUTE_PATTERN =
    "sms_thread/{threadId}?address={address}&draft={draft}&mediaPath={mediaPath}&mediaMimeType={mediaMimeType}&shareNonce={shareNonce}"
private const val TELEGRAM_CHAT_ROUTE_PATTERN =
    "telegram_chat/{chatId}?title={title}&kind={kind}&peerUserId={peerUserId}&draft={draft}&mediaPath={mediaPath}&mediaMimeType={mediaMimeType}&shareNonce={shareNonce}"

internal fun smsThreadRoute(
    threadId: Long,
    address: String,
    draft: String = "",
    mediaPath: String = "",
    mediaMimeType: String = "",
    shareNonce: Long = 0L,
): String = "sms_thread/$threadId?address=${Uri.encode(address)}" +
    "&draft=${Uri.encode(draft)}" +
    "&mediaPath=${Uri.encode(mediaPath)}" +
    "&mediaMimeType=${Uri.encode(mediaMimeType)}" +
    "&shareNonce=$shareNonce"

internal fun telegramChatRoute(
    chatId: Long,
    title: String = "",
    kind: TelegramChatKind = TelegramChatKind.PRIVATE,
    peerUserId: Long? = null,
    draft: String = "",
    mediaPath: String = "",
    mediaMimeType: String = "",
    shareNonce: Long = 0L,
): String {
    val encodedTitle = Uri.encode(title)
    val peerIdArg = peerUserId?.takeIf { it > 0L } ?: -1L
    return "telegram_chat/$chatId?title=$encodedTitle" +
        "&kind=${kind.name}" +
        "&peerUserId=$peerIdArg" +
        "&draft=${Uri.encode(draft)}" +
        "&mediaPath=${Uri.encode(mediaPath)}" +
        "&mediaMimeType=${Uri.encode(mediaMimeType)}" +
        "&shareNonce=$shareNonce"
}

private val MainTab.navRoute: String
    get() = when (this) {
        MainTab.DASHBOARD -> "dashboard"
        MainTab.TELEGRAM -> "telegram"
        MainTab.SMS -> "sms"
        MainTab.MESSAGES -> "messages"
        MainTab.BLOCKED_LOG -> "blocked_log"
        MainTab.SETTINGS -> "settings"
    }

private val MainTab.icon: ImageVector
    get() = when (this) {
        MainTab.DASHBOARD -> Icons.Default.Home
        MainTab.TELEGRAM -> Icons.AutoMirrored.Filled.Send
        MainTab.SMS -> Icons.Default.Email
        MainTab.MESSAGES -> Icons.Default.Email
        MainTab.BLOCKED_LOG -> Icons.AutoMirrored.Filled.List
        MainTab.SETTINGS -> Icons.Default.Settings
    }

@Composable
fun ShieldApp(
    container: AppContainer,
    modifier: Modifier = Modifier,
    pendingSmsDeepLink: SmsDeepLink? = null,
    onConsumeSmsDeepLink: () -> Unit = {},
    pendingTelegramDeepLink: TelegramDeepLink? = null,
    onConsumeTelegramDeepLink: () -> Unit = {},
    pendingSharePayload: PendingSharePayload? = null,
    onConsumeSharePayload: () -> Unit = {},
) {
    LaunchedEffect(container.telegramClient) {
        container.telegramClient.initialize()
    }

    val appUpdateViewModel: AppUpdateViewModel = viewModel(
        key = "app_update_vm",
        factory = AppUpdateViewModel.factory(
            updateRepository = container.updateRepository,
            apkInstaller = container.apkInstaller,
            settingsRepository = container.settingsRepository,
        ),
    )
    val updateUiState by appUpdateViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(appUpdateViewModel) {
        appUpdateViewModel.checkForUpdates(manual = false)
    }

    val rootLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(rootLifecycleOwner, updateUiState.needsInstallPermission, appUpdateViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && updateUiState.needsInstallPermission) {
                appUpdateViewModel.retryInstallAfterPermission()
            }
        }
        rootLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            rootLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val authState by container.telegramClient.authState.collectAsStateWithLifecycle()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()

    val showMainShell = settings.onboardingCompleted && (
        authState is AuthState.Ready ||
            authState is AuthState.Uninitialized ||
            authState is AuthState.WaitingTdlibParameters
        )

    var shellGeneration by remember { mutableIntStateOf(0) }
    var wasShowingMainShell by remember { mutableStateOf(showMainShell) }
    LaunchedEffect(showMainShell) {
        if (wasShowingMainShell && !showMainShell) {
            shellGeneration++
        }
        wasShowingMainShell = showMainShell
    }

    if (!showMainShell) {
        AuthOnboardingRoute(
            viewModel = viewModel(
                key = "auth_vm",
                factory = AuthViewModel.factory(
                    telegramClient = container.telegramClient,
                    settingsRepository = container.settingsRepository,
                ),
            ),
            modifier = modifier,
        )
    } else {
        key(shellGeneration) {
            MainShell(
                container = container,
                shellGeneration = shellGeneration,
                unifiedInboxEnabled = settings.unifiedInboxEnabled,
                pendingSmsDeepLink = pendingSmsDeepLink,
                onConsumeSmsDeepLink = onConsumeSmsDeepLink,
                pendingTelegramDeepLink = pendingTelegramDeepLink,
                onConsumeTelegramDeepLink = onConsumeTelegramDeepLink,
                pendingSharePayload = pendingSharePayload,
                onConsumeSharePayload = onConsumeSharePayload,
                updateCheckInProgress = updateUiState.isChecking,
                updateCheckStatusMessage = updateUiState.checkStatusMessage,
                onCheckForUpdates = { appUpdateViewModel.checkForUpdates(manual = true) },
                modifier = modifier,
            )
        }
    }

    val availableRelease = updateUiState.availableRelease
    if (updateUiState.showDialog && availableRelease != null) {
        UpdateDialog(
            release = availableRelease,
            downloadState = updateUiState.downloadState,
            needsInstallPermission = updateUiState.needsInstallPermission,
            onUpdateNow = appUpdateViewModel::startDownloadAndInstall,
            onLater = appUpdateViewModel::dismissUpdateDialog,
            onSkip = appUpdateViewModel::skipVersion,
            onOpenInstallPermissionSettings = appUpdateViewModel::openInstallPermissionSettings,
            onRetryInstallAfterPermission = appUpdateViewModel::retryInstallAfterPermission,
        )
    }
}

@Composable
private fun MainShell(
    container: AppContainer,
    shellGeneration: Int,
    unifiedInboxEnabled: Boolean,
    pendingSmsDeepLink: SmsDeepLink?,
    onConsumeSmsDeepLink: () -> Unit,
    pendingTelegramDeepLink: TelegramDeepLink?,
    onConsumeTelegramDeepLink: () -> Unit,
    pendingSharePayload: PendingSharePayload?,
    onConsumeSharePayload: () -> Unit,
    updateCheckInProgress: Boolean,
    updateCheckStatusMessage: String?,
    onCheckForUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialStartTab = remember(shellGeneration) {
        if (unifiedInboxEnabled) MainTab.MESSAGES else MainTab.TELEGRAM
    }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val hasNavGraph = navBackStackEntry != null
    val currentRoute = navBackStackEntry?.destination?.route ?: initialStartTab.navRoute

    val visibleTabs = if (unifiedInboxEnabled) {
        listOf(
            MainTab.DASHBOARD,
            MainTab.MESSAGES,
            MainTab.BLOCKED_LOG,
            MainTab.SETTINGS,
        )
    } else {
        listOf(
            MainTab.DASHBOARD,
            MainTab.TELEGRAM,
            MainTab.SMS,
            MainTab.BLOCKED_LOG,
            MainTab.SETTINGS,
        )
    }

    LaunchedEffect(pendingSmsDeepLink, hasNavGraph) {
        if (!hasNavGraph) return@LaunchedEffect
        val link = pendingSmsDeepLink ?: return@LaunchedEffect
        navController.navigate(smsThreadRoute(link.threadId, link.address, link.draft)) {
            launchSingleTop = true
        }
        onConsumeSmsDeepLink()
    }

    var nextShareNonce by remember { mutableLongStateOf(1L) }
    val pendingMultiSharePayloads = remember { mutableMapOf<Long, PendingSharePayload>() }
    var loadedTelegramChats by remember { mutableStateOf<List<TelegramChatSummary>>(emptyList()) }
    var loadedSmsThreads by remember { mutableStateOf<List<SmsThreadSummary>>(emptyList()) }
    val cachedTelegramChats by container.telegramClient.cachedChats.collectAsStateWithLifecycle()
    val cachedSmsThreads by container.smsStore.cachedThreads.collectAsStateWithLifecycle()
    val drafts by container.draftRepository.drafts.collectAsStateWithLifecycle()

    LaunchedEffect(pendingSharePayload) {
        if (pendingSharePayload != null) {
            coroutineScope {
                val tgDeferred = async {
                    runCatching { container.telegramClient.getChats(50) }.getOrDefault(emptyList())
                }
                val smsDeferred = async {
                    runCatching { container.smsStore.getThreads() }.getOrDefault(emptyList())
                }
                loadedTelegramChats = tgDeferred.await()
                loadedSmsThreads = smsDeferred.await()
            }
        } else {
            loadedTelegramChats = emptyList()
            loadedSmsThreads = emptyList()
        }
    }

    LaunchedEffect(pendingTelegramDeepLink, hasNavGraph) {
        if (!hasNavGraph) return@LaunchedEffect
        val link = pendingTelegramDeepLink ?: return@LaunchedEffect
        navController.navigate(
            telegramChatRoute(
                chatId = link.chatId,
                title = link.title,
                kind = link.kind,
                peerUserId = link.peerUserId,
            ),
        ) {
            launchSingleTop = true
        }
        onConsumeTelegramDeepLink()
    }

    val settingsViewModel: SettingsViewModel = viewModel(
        key = "settings_vm_$shellGeneration",
        factory = SettingsViewModel.factory(
            telegramClient = container.telegramClient,
            settingsRepository = container.settingsRepository,
            allowlistRepository = container.allowlistRepository,
            serviceController = container.serviceController,
            smsRuleRepository = container.smsRuleRepository,
        ),
    )

    val smsRulesViewModel: SmsRulesViewModel = viewModel(
        key = "sms_rules_vm_$shellGeneration",
        factory = SmsRulesViewModel.factory(
            smsRuleRepository = container.smsRuleRepository,
            smsProcessor = container.smsProcessor,
            settingsRepository = container.settingsRepository,
        ),
    )

    val onSelectTab: (MainTab) -> Unit = { tab ->
        if (currentRoute != tab.navRoute) {
            navController.navigate(tab.navRoute) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = initialStartTab.navRoute,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(animationSpec = tween(150)) },
            exitTransition = { fadeOut(animationSpec = tween(150)) },
            popEnterTransition = { fadeIn(animationSpec = tween(150)) },
            popExitTransition = { fadeOut(animationSpec = tween(150)) },
        ) {
            composable(MainTab.DASHBOARD.navRoute) {
                TopLevelTabScaffold(
                    visibleTabs = visibleTabs,
                    selectedTab = MainTab.DASHBOARD,
                    onSelectTab = onSelectTab,
                ) {
                    val dashboardViewModel: DashboardViewModel = viewModel(
                        key = "dashboard_vm_$shellGeneration",
                        factory = DashboardViewModel.factory(
                            telegramClient = container.telegramClient,
                            settingsRepository = container.settingsRepository,
                            blockedEventRepository = container.blockedEventRepository,
                            smsRuleRepository = container.smsRuleRepository,
                        ),
                    )
                    DashboardRoute(viewModel = dashboardViewModel)
                }
            }

            composable(MainTab.TELEGRAM.navRoute) {
                TopLevelTabScaffold(
                    visibleTabs = visibleTabs,
                    selectedTab = MainTab.TELEGRAM,
                    onSelectTab = onSelectTab,
                ) {
                    val telegramInboxViewModel: TelegramInboxViewModel = viewModel(
                        key = "tg_inbox_vm_$shellGeneration",
                        factory = TelegramInboxViewModel.factory(
                            telegramClient = container.telegramClient,
                        ),
                    )
                    TelegramInboxRoute(
                        viewModel = telegramInboxViewModel,
                        drafts = drafts,
                        onOpenChat = { chat ->
                            navController.navigate(
                                telegramChatRoute(
                                    chatId = chat.chatId,
                                    title = chat.title,
                                    kind = chat.kind,
                                    peerUserId = chat.peerUserId,
                                ),
                            ) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }

            composable(MainTab.SMS.navRoute) {
                TopLevelTabScaffold(
                    visibleTabs = visibleTabs,
                    selectedTab = MainTab.SMS,
                    onSelectTab = onSelectTab,
                ) {
                    val smsInboxViewModel: SmsInboxViewModel = viewModel(
                        key = "sms_inbox_vm_$shellGeneration",
                        factory = SmsInboxViewModel.factory(
                            smsStore = container.smsStore,
                            settingsRepository = container.settingsRepository,
                        ),
                    )
                    SmsInboxRoute(
                        viewModel = smsInboxViewModel,
                        drafts = drafts,
                        onOpenThread = { threadId, address ->
                            navController.navigate(smsThreadRoute(threadId, address)) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }

            composable(MainTab.MESSAGES.navRoute) {
                TopLevelTabScaffold(
                    visibleTabs = visibleTabs,
                    selectedTab = MainTab.MESSAGES,
                    onSelectTab = onSelectTab,
                ) {
                    val unifiedInboxViewModel: UnifiedInboxViewModel = viewModel(
                        key = "unified_inbox_vm_$shellGeneration",
                        factory = UnifiedInboxViewModel.factory(
                            telegramClient = container.telegramClient,
                            smsStore = container.smsStore,
                            settingsRepository = container.settingsRepository,
                        ),
                    )
                    UnifiedInboxRoute(
                        viewModel = unifiedInboxViewModel,
                        drafts = drafts,
                        onOpenTelegramChat = { chatId, title, kind, peerUserId ->
                            navController.navigate(
                                telegramChatRoute(
                                    chatId = chatId,
                                    title = title,
                                    kind = kind,
                                    peerUserId = peerUserId,
                                ),
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onOpenSmsThread = { threadId, address ->
                            navController.navigate(smsThreadRoute(threadId, address)) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }

            composable(
                route = TELEGRAM_CHAT_ROUTE_PATTERN,
                arguments = listOf(
                    navArgument("chatId") {
                        type = NavType.LongType
                    },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("kind") {
                        type = NavType.StringType
                        defaultValue = TelegramChatKind.PRIVATE.name
                    },
                    navArgument("peerUserId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("draft") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mediaPath") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mediaMimeType") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("shareNonce") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                ),
                enterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
                exitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popEnterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popExitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
            ) { backStackEntry ->
                val chatId = backStackEntry.arguments?.getLong("chatId") ?: 0L
                val title = backStackEntry.arguments?.getString("title").orEmpty()
                val kindName = backStackEntry.arguments?.getString("kind")
                    ?: TelegramChatKind.PRIVATE.name
                val kind = TelegramChatKind.entries.firstOrNull { it.name == kindName }
                    ?: TelegramChatKind.PRIVATE
                val peerUserId = backStackEntry.arguments?.getLong("peerUserId")
                    ?.takeIf { it > 0L }
                val draft = backStackEntry.arguments?.getString("draft").orEmpty()
                val mediaPath = backStackEntry.arguments?.getString("mediaPath").orEmpty()
                val mediaMimeType = backStackEntry.arguments?.getString("mediaMimeType").orEmpty()
                val shareNonce = backStackEntry.arguments?.getLong("shareNonce") ?: 0L
                val isSharedDocument = mediaPath.isNotBlank() && !isImageMimeType(mediaMimeType)
                val isMultiShare = remember(backStackEntry.id, shareNonce) {
                    shareNonce > 0L && pendingMultiSharePayloads.containsKey(shareNonce)
                }
                val telegramChatViewModel: TelegramChatViewModel = viewModel(
                    key = "tg_chat_${chatId}_${backStackEntry.id}",
                    factory = TelegramChatViewModel.factory(
                        telegramClient = container.telegramClient,
                        chatId = chatId,
                        title = title,
                        kind = kind,
                        peerUserId = peerUserId,
                        settingsRepository = container.settingsRepository,
                        allowedMessageNotifier = container.allowedMessageNotifier,
                        initialDraft = if (isSharedDocument || isMultiShare) "" else draft,
                        initialPhotoPath = if (isSharedDocument || isMultiShare) null else mediaPath.ifBlank { null },
                        initialShareNonce = if (isSharedDocument || isMultiShare) 0L else shareNonce,
                        draftRepository = container.draftRepository,
                    ),
                )
                LaunchedEffect(shareNonce) {
                    if (shareNonce > 0L) {
                        val multiPayload = pendingMultiSharePayloads.remove(shareNonce)
                        if (multiPayload != null) {
                            telegramChatViewModel.applySharedMultipleMedia(
                                items = multiPayload.allMediaItems,
                                caption = multiPayload.text,
                                shareNonce = shareNonce,
                            )
                        } else {
                            telegramChatViewModel.applySharedMedia(
                                filePath = mediaPath.takeIf { it.isNotBlank() },
                                mimeType = mediaMimeType.takeIf { it.isNotBlank() },
                                caption = draft.takeIf { it.isNotBlank() },
                                shareNonce = shareNonce,
                            )
                        }
                    }
                }
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, chatId, container.allowedMessageNotifier) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (chatId == 0L) return@LifecycleEventObserver
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                container.allowedMessageNotifier.activeChatId = chatId
                                container.allowedMessageNotifier.cancelChatNotification(chatId)
                            }
                            Lifecycle.Event.ON_PAUSE -> {
                                if (container.allowedMessageNotifier.activeChatId == chatId) {
                                    container.allowedMessageNotifier.activeChatId = null
                                }
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        if (chatId != 0L && container.allowedMessageNotifier.activeChatId == chatId) {
                            container.allowedMessageNotifier.activeChatId = null
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    TelegramChatRoute(
                        viewModel = telegramChatViewModel,
                        onBack = { navController.popBackStack() },
                        onOpenChat = { summary ->
                            navController.navigate(
                                telegramChatRoute(
                                    chatId = summary.chatId,
                                    title = summary.title,
                                    kind = summary.kind,
                                    peerUserId = summary.peerUserId,
                                ),
                            ) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }

            composable(
                route = SMS_THREAD_ROUTE_PATTERN,
                arguments = listOf(
                    navArgument("threadId") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("address") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("draft") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mediaPath") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mediaMimeType") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("shareNonce") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                ),
                enterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
                exitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popEnterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popExitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
            ) { backStackEntry ->
                val threadId = backStackEntry.arguments?.getLong("threadId") ?: 0L
                val address = backStackEntry.arguments?.getString("address").orEmpty()
                val draft = backStackEntry.arguments?.getString("draft").orEmpty()
                val mediaPath = backStackEntry.arguments?.getString("mediaPath").orEmpty()
                val mediaMimeType = backStackEntry.arguments?.getString("mediaMimeType").orEmpty()
                val shareNonce = backStackEntry.arguments?.getLong("shareNonce") ?: 0L
                val isMultiShare = remember(backStackEntry.id, shareNonce) {
                    shareNonce > 0L && pendingMultiSharePayloads.containsKey(shareNonce)
                }
                val smsThreadViewModel: SmsThreadViewModel = viewModel(
                    key = "sms_thread_${threadId}_${address}_${backStackEntry.id}",
                    factory = SmsThreadViewModel.factory(
                        smsStore = container.smsStore,
                        initialThreadId = threadId,
                        initialAddress = address,
                        initialDraft = if (isMultiShare) "" else draft,
                        settingsRepository = container.settingsRepository,
                        incomingSmsNotifier = container.incomingSmsNotifier,
                        initialMediaPath = if (isMultiShare) null else mediaPath.ifBlank { null },
                        initialMediaMimeType = if (isMultiShare) null else mediaMimeType.ifBlank { null },
                        initialShareNonce = if (isMultiShare) 0L else shareNonce,
                        draftRepository = container.draftRepository,
                    ),
                )
                LaunchedEffect(shareNonce) {
                    if (shareNonce > 0L) {
                        val multiPayload = pendingMultiSharePayloads.remove(shareNonce)
                        if (multiPayload != null) {
                            smsThreadViewModel.applySharedMultipleMedia(
                                items = multiPayload.allMediaItems,
                                caption = multiPayload.text,
                                shareNonce = shareNonce,
                            )
                        } else {
                            smsThreadViewModel.stageSharedContent(
                                text = draft.takeIf { it.isNotBlank() },
                                mediaFilePath = mediaPath.takeIf { it.isNotBlank() },
                                mimeType = mediaMimeType.takeIf { it.isNotBlank() },
                                shareNonce = shareNonce,
                            )
                        }
                    }
                }
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, threadId, container.incomingSmsNotifier) {
                    val observer = LifecycleEventObserver { _, event ->
                        val activeId = smsThreadViewModel.uiState.value.threadId.takeIf { it > 0L }
                            ?: return@LifecycleEventObserver
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                container.incomingSmsNotifier.activeThreadId = activeId
                                container.incomingSmsNotifier.cancelThreadNotification(activeId)
                            }
                            Lifecycle.Event.ON_PAUSE -> {
                                if (container.incomingSmsNotifier.activeThreadId == activeId) {
                                    container.incomingSmsNotifier.activeThreadId = null
                                }
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        val activeId = smsThreadViewModel.uiState.value.threadId
                        if (activeId > 0L && container.incomingSmsNotifier.activeThreadId == activeId) {
                            container.incomingSmsNotifier.activeThreadId = null
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    SmsThreadRoute(
                        viewModel = smsThreadViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }

            composable(MainTab.BLOCKED_LOG.navRoute) {
                TopLevelTabScaffold(
                    visibleTabs = visibleTabs,
                    selectedTab = MainTab.BLOCKED_LOG,
                    onSelectTab = onSelectTab,
                ) {
                    val blockedLogViewModel: BlockedLogViewModel = viewModel(
                        key = "blocked_log_vm_$shellGeneration",
                        factory = BlockedLogViewModel.factory(
                            blockedEventRepository = container.blockedEventRepository,
                            eventProcessor = container.eventProcessor,
                            smsProcessor = container.smsProcessor,
                        ),
                    )
                    BlockedLogRoute(viewModel = blockedLogViewModel)
                }
            }

            composable(MainTab.SETTINGS.navRoute) {
                TopLevelTabScaffold(
                    visibleTabs = visibleTabs,
                    selectedTab = MainTab.SETTINGS,
                    onSelectTab = onSelectTab,
                ) {
                    SettingsRoute(
                        viewModel = settingsViewModel,
                        onOpenLocalAllowlist = {
                            navController.navigate(LOCAL_ALLOWLIST_ROUTE) {
                                launchSingleTop = true
                            }
                        },
                        onOpenSmsFilterRules = {
                            navController.navigate(SMS_FILTER_RULES_ROUTE) {
                                launchSingleTop = true
                            }
                        },
                        onOpenBlockedSmsSenders = {
                            navController.navigate(BLOCKED_SMS_SENDERS_ROUTE) {
                                launchSingleTop = true
                            }
                        },
                        onOpenAppearance = {
                            navController.navigate(APPEARANCE_ROUTE) {
                                launchSingleTop = true
                            }
                        },
                        updateCheckInProgress = updateCheckInProgress,
                        updateCheckStatusMessage = updateCheckStatusMessage,
                        onCheckForUpdates = onCheckForUpdates,
                    )
                }
            }

            composable(
                route = APPEARANCE_ROUTE,
                enterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
                exitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popEnterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popExitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
            ) {
                val appearanceViewModel: AppearanceSettingsViewModel = viewModel(
                    key = "appearance_vm_$shellGeneration",
                    factory = AppearanceSettingsViewModel.factory(
                        settingsRepository = container.settingsRepository,
                    ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    AppearanceSettingsRoute(
                        viewModel = appearanceViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }

            composable(
                route = LOCAL_ALLOWLIST_ROUTE,
                enterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
                exitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popEnterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popExitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    LocalAllowlistRoute(
                        viewModel = settingsViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }

            composable(
                route = SMS_FILTER_RULES_ROUTE,
                enterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
                exitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popEnterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popExitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    SmsRulesRoute(
                        viewModel = smsRulesViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }

            composable(
                route = BLOCKED_SMS_SENDERS_ROUTE,
                enterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
                exitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popEnterTransition = { slideInHorizontally(animationSpec = tween(220)) { fullWidth -> -fullWidth / 4 } },
                popExitTransition = { slideOutHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth } },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    BlockedSmsSendersRoute(
                        viewModel = smsRulesViewModel,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }

    if (pendingSharePayload != null && hasNavGraph) {
        val effectiveTelegramChats = loadedTelegramChats.ifEmpty { cachedTelegramChats }
        val effectiveSmsThreads = loadedSmsThreads.ifEmpty { cachedSmsThreads }
        val telegramTargets = remember(effectiveTelegramChats) {
            effectiveTelegramChats
                .filter { it.kind != TelegramChatKind.CHANNEL }
                .map { chat ->
                    ShareTarget.Telegram(
                        chatId = chat.chatId,
                        title = chat.title,
                        avatarPath = chat.avatarLocalPath,
                        lastMessagePreview = chat.lastMessageText,
                        kind = chat.kind,
                        peerUserId = chat.peerUserId,
                        lastMessageEpochMs = chat.lastMessageEpochMs,
                    )
                }
        }
        val smsTargets = remember(effectiveSmsThreads) {
            effectiveSmsThreads.map { thread ->
                ShareTarget.Sms(
                    threadId = thread.threadId,
                    address = thread.address,
                    title = thread.displayName?.takeIf { it.isNotBlank() } ?: thread.address,
                    lastMessagePreview = thread.snippet,
                    dateEpochMs = thread.dateEpochMs,
                )
            }
        }
        ShareTargetPickerDialog(
            payload = pendingSharePayload,
            telegramTargets = telegramTargets,
            smsTargets = smsTargets,
            onSelectTelegram = { selectedChatId ->
                val selectedChat = telegramTargets.firstOrNull { it.chatId == selectedChatId }
                val nonce = nextShareNonce++
                val allItems = pendingSharePayload.allMediaItems
                if (allItems.size > 1) {
                    pendingMultiSharePayloads[nonce] = pendingSharePayload
                    navController.navigate(
                        telegramChatRoute(
                            chatId = selectedChatId,
                            title = selectedChat?.title.orEmpty(),
                            kind = selectedChat?.kind ?: TelegramChatKind.PRIVATE,
                            peerUserId = selectedChat?.peerUserId,
                            shareNonce = nonce,
                        ),
                    ) {
                        launchSingleTop = true
                    }
                } else {
                    navController.navigate(
                        telegramChatRoute(
                            chatId = selectedChatId,
                            title = selectedChat?.title.orEmpty(),
                            kind = selectedChat?.kind ?: TelegramChatKind.PRIVATE,
                            peerUserId = selectedChat?.peerUserId,
                            draft = pendingSharePayload.text.orEmpty(),
                            mediaPath = pendingSharePayload.mediaFilePath.orEmpty(),
                            mediaMimeType = pendingSharePayload.mimeType.orEmpty(),
                            shareNonce = nonce,
                        ),
                    ) {
                        launchSingleTop = true
                    }
                }
                onConsumeSharePayload()
            },
            onSelectSms = { selectedThreadId, selectedAddress ->
                val nonce = nextShareNonce++
                val allItems = pendingSharePayload.allMediaItems
                if (allItems.size > 1) {
                    pendingMultiSharePayloads[nonce] = pendingSharePayload
                    navController.navigate(
                        smsThreadRoute(
                            threadId = selectedThreadId,
                            address = selectedAddress,
                            shareNonce = nonce,
                        ),
                    ) {
                        launchSingleTop = true
                    }
                } else {
                    navController.navigate(
                        smsThreadRoute(
                            threadId = selectedThreadId,
                            address = selectedAddress,
                            draft = pendingSharePayload.text.orEmpty(),
                            mediaPath = pendingSharePayload.mediaFilePath.orEmpty(),
                            mediaMimeType = pendingSharePayload.mimeType.orEmpty(),
                            shareNonce = nonce,
                        ),
                    ) {
                        launchSingleTop = true
                    }
                }
                onConsumeSharePayload()
            },
            onDismiss = onConsumeSharePayload,
        )
    }
}

@Composable
private fun TopLevelTabScaffold(
    visibleTabs: List<MainTab>,
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        bottomBar = {
            NavigationBar {
                visibleTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = (tab == selectedTab),
                        onClick = { onSelectTab(tab) },
                        icon = {
                            when (tab) {
                                MainTab.TELEGRAM -> Icon(
                                    painter = painterResource(R.drawable.ic_channel_telegram),
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(24.dp),
                                )
                                MainTab.SMS -> Icon(
                                    painter = painterResource(R.drawable.ic_channel_sms),
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(24.dp),
                                )
                                else -> Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                )
                            }
                        },
                        label = { Text(text = tab.label, maxLines = 1) },
                        modifier = Modifier.testTag(tab.testTag),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            content()
        }
    }
}
