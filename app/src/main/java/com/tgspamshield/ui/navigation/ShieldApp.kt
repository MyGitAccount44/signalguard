package com.tgspamshield.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.di.AppContainer
import com.tgspamshield.ui.auth.AuthOnboardingRoute
import com.tgspamshield.ui.auth.AuthViewModel
import com.tgspamshield.ui.dashboard.DashboardRoute
import com.tgspamshield.ui.dashboard.DashboardViewModel
import com.tgspamshield.ui.log.BlockedLogRoute
import com.tgspamshield.ui.log.BlockedLogViewModel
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

data class SmsDeepLink(
    val threadId: Long = 0L,
    val address: String = "",
    val draft: String = "",
)

enum class MainTab(val label: String, val testTag: String) {
    DASHBOARD("Dashboard", "nav_tab_dashboard"),
    MESSAGES("Messages", "nav_tab_messages"),
    BLOCKED_LOG("Blocked Log", "nav_tab_blocked_log"),
    SETTINGS("Settings", "nav_tab_settings"),
}

private const val LOCAL_ALLOWLIST_ROUTE = "local_allowlist"
private const val SMS_FILTER_RULES_ROUTE = "sms_filter_rules"
private const val BLOCKED_SMS_SENDERS_ROUTE = "blocked_sms_senders"
private const val SMS_THREAD_ROUTE_PATTERN = "sms_thread/{threadId}?address={address}&draft={draft}"

internal fun smsThreadRoute(
    threadId: Long,
    address: String,
    draft: String = "",
): String = "sms_thread/$threadId?address=${Uri.encode(address)}&draft=${Uri.encode(draft)}"

private val MainTab.navRoute: String
    get() = when (this) {
        MainTab.DASHBOARD -> "dashboard"
        MainTab.MESSAGES -> "messages"
        MainTab.BLOCKED_LOG -> "blocked_log"
        MainTab.SETTINGS -> "settings"
    }

private val TOP_LEVEL_ROUTES: Set<String> = MainTab.entries.map { it.navRoute }.toSet()

private val MainTab.icon: ImageVector
    get() = when (this) {
        MainTab.DASHBOARD -> Icons.Default.Home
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
) {
    LaunchedEffect(container.telegramClient) {
        container.telegramClient.initialize()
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
                pendingSmsDeepLink = pendingSmsDeepLink,
                onConsumeSmsDeepLink = onConsumeSmsDeepLink,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun MainShell(
    container: AppContainer,
    shellGeneration: Int,
    pendingSmsDeepLink: SmsDeepLink?,
    onConsumeSmsDeepLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val hasNavGraph = navBackStackEntry != null
    val currentRoute = navBackStackEntry?.destination?.route ?: MainTab.DASHBOARD.navRoute
    val showBottomBar = currentRoute in TOP_LEVEL_ROUTES

    LaunchedEffect(pendingSmsDeepLink, hasNavGraph) {
        if (!hasNavGraph) return@LaunchedEffect
        val link = pendingSmsDeepLink ?: return@LaunchedEffect
        navController.navigate(smsThreadRoute(link.threadId, link.address, link.draft)) {
            launchSingleTop = true
        }
        onConsumeSmsDeepLink()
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
        ),
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    MainTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.navRoute
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (currentRoute != tab.navRoute) {
                                    navController.navigate(tab.navRoute) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                )
                            },
                            label = { Text(text = tab.label) },
                            modifier = Modifier.testTag(tab.testTag),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MainTab.DASHBOARD.navRoute,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable(MainTab.DASHBOARD.navRoute) {
                val dashboardViewModel: DashboardViewModel = viewModel(
                    key = "dashboard_vm_$shellGeneration",
                    factory = DashboardViewModel.factory(
                        telegramClient = container.telegramClient,
                        settingsRepository = container.settingsRepository,
                        blockedEventRepository = container.blockedEventRepository,
                    ),
                )
                DashboardRoute(viewModel = dashboardViewModel)
            }

            composable(MainTab.MESSAGES.navRoute) {
                val smsInboxViewModel: SmsInboxViewModel = viewModel(
                    key = "sms_inbox_vm_$shellGeneration",
                    factory = SmsInboxViewModel.factory(smsStore = container.smsStore),
                )
                SmsInboxRoute(
                    viewModel = smsInboxViewModel,
                    onOpenThread = { threadId, address ->
                        navController.navigate(smsThreadRoute(threadId, address)) {
                            launchSingleTop = true
                        }
                    },
                )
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
                ),
            ) { backStackEntry ->
                val threadId = backStackEntry.arguments?.getLong("threadId") ?: 0L
                val address = backStackEntry.arguments?.getString("address").orEmpty()
                val draft = backStackEntry.arguments?.getString("draft").orEmpty()
                val smsThreadViewModel: SmsThreadViewModel = viewModel(
                    key = "sms_thread_${threadId}_${address}_${backStackEntry.id}",
                    factory = SmsThreadViewModel.factory(
                        smsStore = container.smsStore,
                        initialThreadId = threadId,
                        initialAddress = address,
                        initialDraft = draft,
                    ),
                )
                SmsThreadRoute(
                    viewModel = smsThreadViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(MainTab.BLOCKED_LOG.navRoute) {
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

            composable(MainTab.SETTINGS.navRoute) {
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
                )
            }

            composable(LOCAL_ALLOWLIST_ROUTE) {
                LocalAllowlistRoute(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(SMS_FILTER_RULES_ROUTE) {
                SmsRulesRoute(
                    viewModel = smsRulesViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(BLOCKED_SMS_SENDERS_ROUTE) {
                BlockedSmsSendersRoute(
                    viewModel = smsRulesViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

