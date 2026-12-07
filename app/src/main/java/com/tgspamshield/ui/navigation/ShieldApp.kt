package com.tgspamshield.ui.navigation

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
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
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.di.AppContainer
import com.tgspamshield.ui.auth.AuthOnboardingRoute
import com.tgspamshield.ui.auth.AuthViewModel
import com.tgspamshield.ui.dashboard.DashboardRoute
import com.tgspamshield.ui.dashboard.DashboardViewModel
import com.tgspamshield.ui.log.BlockedLogRoute
import com.tgspamshield.ui.log.BlockedLogViewModel
import com.tgspamshield.ui.settings.LocalAllowlistRoute
import com.tgspamshield.ui.settings.SettingsRoute
import com.tgspamshield.ui.settings.SettingsViewModel

enum class MainTab(val label: String, val testTag: String) {
    DASHBOARD("Dashboard", "nav_tab_dashboard"),
    BLOCKED_LOG("Blocked Log", "nav_tab_blocked_log"),
    SETTINGS("Settings", "nav_tab_settings"),
}

private const val LOCAL_ALLOWLIST_ROUTE = "local_allowlist"

private val MainTab.navRoute: String
    get() = when (this) {
        MainTab.DASHBOARD -> "dashboard"
        MainTab.BLOCKED_LOG -> "blocked_log"
        MainTab.SETTINGS -> "settings"
    }

private val MainTab.icon: ImageVector
    get() = when (this) {
        MainTab.DASHBOARD -> Icons.Default.Home
        MainTab.BLOCKED_LOG -> Icons.AutoMirrored.Filled.List
        MainTab.SETTINGS -> Icons.Default.Settings
    }

@Composable
fun ShieldApp(
    container: AppContainer,
    modifier: Modifier = Modifier,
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
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun MainShell(
    container: AppContainer,
    shellGeneration: Int,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: MainTab.DASHBOARD.navRoute
    val showBottomBar = currentRoute != LOCAL_ALLOWLIST_ROUTE

    val settingsViewModel: SettingsViewModel = viewModel(
        key = "settings_vm_$shellGeneration",
        factory = SettingsViewModel.factory(
            telegramClient = container.telegramClient,
            settingsRepository = container.settingsRepository,
            allowlistRepository = container.allowlistRepository,
            serviceController = container.serviceController,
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

            composable(MainTab.BLOCKED_LOG.navRoute) {
                val blockedLogViewModel: BlockedLogViewModel = viewModel(
                    key = "blocked_log_vm_$shellGeneration",
                    factory = BlockedLogViewModel.factory(
                        blockedEventRepository = container.blockedEventRepository,
                        eventProcessor = container.eventProcessor,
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
                )
            }

            composable(LOCAL_ALLOWLIST_ROUTE) {
                LocalAllowlistRoute(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
