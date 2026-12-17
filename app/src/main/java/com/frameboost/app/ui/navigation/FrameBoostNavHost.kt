package com.frameboost.app.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.frameboost.app.R
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.ui.games.GameDetailsRoute
import com.frameboost.app.ui.games.GameDetailsViewModel
import com.frameboost.app.ui.games.GamesRoute
import com.frameboost.app.ui.home.HomeRoute
import com.frameboost.app.ui.onboarding.OnboardingRoute
import com.frameboost.app.ui.reports.CompareSessionsRoute
import com.frameboost.app.ui.reports.CompareSessionsViewModel
import com.frameboost.app.ui.reports.ReportsRoute
import com.frameboost.app.ui.reports.SessionDetailsRoute
import com.frameboost.app.ui.reports.SessionDetailsViewModel
import com.frameboost.app.ui.settings.SettingsRoute
import com.frameboost.app.ui.shizuku.ShizukuSetupScreen
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.NeonMintContainer
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.ObsidianSurface
import com.frameboost.app.ui.theme.TextSecondary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Top-level destinations in FrameBoost's 4-tab bottom navigation bar.
 */
enum class BottomTab(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(
        route = "home",
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Bolt,
        unselectedIcon = Icons.Outlined.Bolt,
    ),
    GAMES(
        route = "games",
        labelRes = R.string.nav_games,
        selectedIcon = Icons.Filled.SportsEsports,
        unselectedIcon = Icons.Outlined.SportsEsports,
    ),
    REPORTS(
        route = "reports",
        labelRes = R.string.nav_reports,
        selectedIcon = Icons.Filled.Assessment,
        unselectedIcon = Icons.Outlined.Assessment,
    ),
    SETTINGS(
        route = "settings",
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
}

private const val ROUTE_SHIZUKU_SETUP = "shizuku_setup"
private const val ROUTE_ONBOARDING = "onboarding"
private const val ROUTE_GAME_DETAILS = "games/{${GameDetailsViewModel.ARG_PACKAGE_NAME}}"
private const val ROUTE_SESSION_DETAILS = "reports/{${SessionDetailsViewModel.ARG_REPORT_ID}}"
private const val ROUTE_COMPARE_SESSIONS =
    "reports/compare/{${CompareSessionsViewModel.ARG_LEFT_ID}}/{${CompareSessionsViewModel.ARG_RIGHT_ID}}"

/**
 * Observes onboarding completion state once at startup without flickering.
 */
@HiltViewModel
class AppLaunchViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val onboardingCompleted: StateFlow<Boolean?> = settingsRepository.observeSettings()
        .map { it.onboardingCompleted }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null,
        )
}

@HiltViewModel
class ShizukuGuideViewModel @Inject constructor(
    private val shizukuGateway: ShizukuGateway,
) : ViewModel() {
    val connectionState: StateFlow<ShizukuConnectionState> = shizukuGateway.connectionState

    fun requestPermission() = shizukuGateway.requestPermission()
    fun openShizukuApp() = shizukuGateway.openShizukuApp()
    fun refreshStatus() = shizukuGateway.refreshState()
}

/**
 * Root navigation gate selecting between first-run [OnboardingRoute] and the main
 * 4-tab [MainAppNavShell].
 */
@Composable
fun FrameBoostNavHost(
    onOpenDebugScreen: () -> Unit,
    modifier: Modifier = Modifier,
    launchViewModel: AppLaunchViewModel = hiltViewModel(),
) {
    val onboardingCompleted by launchViewModel.onboardingCompleted.collectAsStateWithLifecycle()

    when (onboardingCompleted) {
        null -> {
            Surface(
                modifier = modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(modifier = Modifier.fillMaxSize())
            }
        }

        false -> {
            OnboardingNavShell(modifier = modifier)
        }

        true -> {
            MainAppNavShell(
                onOpenDebugScreen = onOpenDebugScreen,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun OnboardingNavShell(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = ROUTE_ONBOARDING,
        modifier = modifier.fillMaxSize(),
    ) {
        composable(ROUTE_ONBOARDING) {
            OnboardingRoute(
                onOpenShizukuSetup = {
                    navController.navigate(ROUTE_SHIZUKU_SETUP) { launchSingleTop = true }
                },
            )
        }
        composable(ROUTE_SHIZUKU_SETUP) {
            val shizukuVm: ShizukuGuideViewModel = hiltViewModel()
            val connectionState by shizukuVm.connectionState.collectAsStateWithLifecycle()
            ShizukuSetupScreen(
                connectionState = connectionState,
                onRequestPermission = shizukuVm::requestPermission,
                onOpenShizukuApp = shizukuVm::openShizukuApp,
                onRefreshStatus = shizukuVm::refreshStatus,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainAppNavShell(
    onOpenDebugScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevelRoute = BottomTab.entries.any { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.route } == true
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (isTopLevelRoute || currentDestination == null) {
                Column {
                    HorizontalDivider(color = ObsidianOutlineSubtle)
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        tonalElevation = 0.dp,
                    ) {
                        BottomTab.entries.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == tab.route
                            } == true
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(text = label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = NeonMint,
                                    selectedTextColor = NeonMint,
                                    indicatorColor = NeonMintContainer,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable(BottomTab.HOME.route) {
                HomeRoute(
                    onOpenShizukuSetup = {
                        navController.navigate(ROUTE_SHIZUKU_SETUP) { launchSingleTop = true }
                    },
                    onOpenGamesTab = {
                        navController.navigate(BottomTab.GAMES.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenDebugScreen = onOpenDebugScreen,
                )
            }
            composable(BottomTab.GAMES.route) {
                GamesRoute(
                    onOpenGameDetails = { pkg ->
                        navController.navigate("games/${Uri.encode(pkg)}") { launchSingleTop = true }
                    },
                )
            }
            composable(
                route = ROUTE_GAME_DETAILS,
                arguments = listOf(
                    navArgument(GameDetailsViewModel.ARG_PACKAGE_NAME) {
                        type = NavType.StringType
                    },
                ),
            ) {
                GameDetailsRoute(
                    onBack = { navController.popBackStack() },
                    onOpenShizukuSetup = {
                        navController.navigate(ROUTE_SHIZUKU_SETUP) { launchSingleTop = true }
                    },
                )
            }
            composable(BottomTab.REPORTS.route) {
                ReportsRoute(
                    onOpenSessionDetails = { reportId ->
                        navController.navigate("reports/$reportId") { launchSingleTop = true }
                    },
                    onCompareSessions = { leftId, rightId ->
                        navController.navigate("reports/compare/$leftId/$rightId") {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(
                route = ROUTE_SESSION_DETAILS,
                arguments = listOf(
                    navArgument(SessionDetailsViewModel.ARG_REPORT_ID) {
                        type = NavType.LongType
                    },
                ),
            ) {
                SessionDetailsRoute(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = ROUTE_COMPARE_SESSIONS,
                arguments = listOf(
                    navArgument(CompareSessionsViewModel.ARG_LEFT_ID) {
                        type = NavType.LongType
                    },
                    navArgument(CompareSessionsViewModel.ARG_RIGHT_ID) {
                        type = NavType.LongType
                    },
                ),
            ) {
                CompareSessionsRoute(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(BottomTab.SETTINGS.route) {
                SettingsRoute(
                    onOpenShizukuSetup = {
                        navController.navigate(ROUTE_SHIZUKU_SETUP) { launchSingleTop = true }
                    },
                )
            }
            composable(ROUTE_SHIZUKU_SETUP) {
                val shizukuVm: ShizukuGuideViewModel = hiltViewModel()
                val connectionState by shizukuVm.connectionState.collectAsStateWithLifecycle()
                ShizukuSetupScreen(
                    connectionState = connectionState,
                    onRequestPermission = shizukuVm::requestPermission,
                    onOpenShizukuApp = shizukuVm::openShizukuApp,
                    onRefreshStatus = shizukuVm::refreshStatus,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
