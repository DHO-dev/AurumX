package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.repository.SyncProgress
import com.example.ui.components.TimeFormatters
import com.example.ui.screens.ArticleDetailScreen
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.DashboardScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.screens.MarketScreen
import com.example.ui.screens.NewsFeedScreen
import com.example.ui.screens.SettingsSubTab
import com.example.ui.screens.SourcesConfigScreen
import com.example.ui.theme.LocalMarketColors

private enum class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("dashboard", R.string.nav_dashboard, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    MARKET("market", R.string.nav_market, Icons.Filled.CandlestickChart, Icons.Outlined.CandlestickChart, "nav_market"),
    NEWS("news", R.string.nav_news, Icons.Filled.Newspaper, Icons.Outlined.Newspaper, "nav_news"),
    CALENDAR("calendar", R.string.nav_calendar, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_calendar"),
    SOURCES("sources", R.string.nav_sources, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_sources")
}

private const val ROUTE_DETAIL = "detail/{articleId}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AurumXApp(
    viewModel: XauViewModel,
    uiState: AurumUiState
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isDetailRoute = currentDestination?.route?.startsWith("detail/") == true
    val marketColors = LocalMarketColors.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var pendingSettingsTab by remember { mutableStateOf<SettingsSubTab?>(null) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setAppForeground(true)
                Lifecycle.Event.ON_STOP -> viewModel.setAppForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val isExpandedDashboard = maxWidth >= 840.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (!isDetailRoute) {
                    Column {
                        TopAppBar(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                            title = {
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(marketColors.bullish)
                                        )
                                        Text(
                                            text = stringResource(R.string.app_name),
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                    val syncLabel = uiState.lastRefreshEpochMs?.let {
                                        "XAUUSD • Màj ${TimeFormatters.formatClockTime(it)} EAT"
                                    } ?: stringResource(R.string.app_subtitle_xau)
                                    Text(
                                        text = syncLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = marketColors.goldAccent
                                    )
                                }
                            },
                            actions = {
                                if (uiState.syncProgress != SyncProgress.Idle) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 12.dp)
                                            .size(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = marketColors.goldAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = { viewModel.refresh(forceSynthesis = false) },
                                        modifier = Modifier.testTag("topbar_refresh_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = stringResource(R.string.action_refresh),
                                            tint = marketColors.goldAccent
                                        )
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            },
            bottomBar = {
                if (!useRail && !isDetailRoute) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            TopDestination.entries.forEach { dest ->
                                val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = marketColors.bullish,
                                        selectedTextColor = marketColors.bullish,
                                        indicatorColor = marketColors.bullishContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isDetailRoute) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TopDestination.entries.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = marketColors.bullish,
                                    selectedTextColor = marketColors.bullish,
                                    indicatorColor = marketColors.bullishContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                NavHost(
                    navController = navController,
                    startDestination = TopDestination.DASHBOARD.route,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(TopDestination.DASHBOARD.route) {
                        DashboardScreen(
                            uiState = uiState,
                            isExpandedWidth = isExpandedDashboard,
                            onRefresh = { viewModel.refresh(forceSynthesis = false) },
                            onForceReanalyze = { viewModel.refresh(forceSynthesis = true) },
                            onDismissError = viewModel::dismissError,
                            onOpenArticle = { id -> navController.navigate("detail/$id") },
                            onOpenMarket = { navigateTopLevel(TopDestination.MARKET.route) },
                            onOpenAllNews = { navigateTopLevel(TopDestination.NEWS.route) },
                            onOpenCalendar = { navigateTopLevel(TopDestination.CALENDAR.route) },
                            onOpenSources = {
                                pendingSettingsTab = SettingsSubTab.SOURCES
                                navigateTopLevel(TopDestination.SOURCES.route)
                            },
                            onOpenEcoSettings = {
                                pendingSettingsTab = SettingsSubTab.DATA
                                navigateTopLevel(TopDestination.SOURCES.route)
                            }
                        )
                    }

                    composable(TopDestination.MARKET.route) {
                        MarketScreen(
                            uiState = uiState,
                            isExpandedWidth = isExpandedDashboard,
                            onRefresh = { viewModel.refresh(forceSynthesis = false) },
                            onRefreshMacro = { viewModel.refreshMacroBundle(forceRefresh = true) },
                            onOpenArticle = { id -> navController.navigate("detail/$id") }
                        )
                    }

                    composable(TopDestination.NEWS.route) {
                        NewsFeedScreen(
                            uiState = uiState,
                            onBiasSelected = viewModel::updateBiasFilter,
                            onFactorSelected = viewModel::updateFactorFilter,
                            onToggleHighImpact = viewModel::toggleHighImpactOnly,
                            onSearchChanged = viewModel::updateSearchQuery,
                            onOpenArticle = { id -> navController.navigate("detail/$id") },
                            onRefresh = { viewModel.refresh(forceSynthesis = false) },
                            onDismissError = viewModel::dismissError,
                            onOpenSources = {
                                pendingSettingsTab = SettingsSubTab.SOURCES
                                navigateTopLevel(TopDestination.SOURCES.route)
                            }
                        )
                    }

                    composable(TopDestination.CALENDAR.route) {
                        CalendarScreen(
                            uiState = uiState,
                            onRefresh = viewModel::refreshCalendarOnly
                        )
                    }

                    composable(TopDestination.SOURCES.route) {
                        SourcesConfigScreen(
                            uiState = uiState,
                            initialSubTab = pendingSettingsTab,
                            onConsumeInitialSubTab = { pendingSettingsTab = null },
                            onSaveGeminiApiKey = viewModel::saveGeminiApiKey,
                            onToggleDarkTheme = viewModel::setDarkTheme,
                            onToggleKeepScreenOn = viewModel::setKeepScreenOn,
                            onSelectAutoRefreshMinutes = viewModel::setAutoRefreshMinutes,
                            onSelectSpotPollingSeconds = viewModel::setSpotPollingSeconds,
                            onToggleMacroAlerts = viewModel::setMacroAlertsEnabled,
                            onToggleHighImpactNewsAlerts = viewModel::setHighImpactNewsAlertsEnabled,
                            onToggleSessionBriefingAlerts = viewModel::setSessionBriefingAlertsEnabled,
                            onToggleLevelBreakAlerts = viewModel::setLevelBreakAlertsEnabled,
                            onToggleSpikeAlerts = viewModel::setSpikeAlertsEnabled,
                            onSelectSpikeThreshold = viewModel::setSpikeAlertThresholdUsd,
                            onToggleSpreadAlerts = viewModel::setSpreadAlertsEnabled,
                            onSelectSpreadThreshold = viewModel::setSpreadAlertThresholdUsd,
                            onToggleReopenAlerts = viewModel::setReopenAlertsEnabled,
                            onToggleEcoMobileData = viewModel::setEcoMobileDataEnabled,
                            onSaveCustomPriceAlert = viewModel::setCustomPriceAlert,
                            onSetNotificationSound = viewModel::setNotificationSound,
                            onSetNotificationVolume = viewModel::setNotificationVolumePercent,
                            onToggleWidgetAutoRefresh = viewModel::setWidgetAutoRefreshEnabled,
                            onResetDataUsage = viewModel::resetDataUsage,
                            onToggleSource = viewModel::toggleSourceEnabled,
                            onClearCacheAndRefresh = viewModel::clearCache
                        )
                    }

                    composable(
                        route = ROUTE_DETAIL,
                        arguments = listOf(navArgument("articleId") { type = NavType.StringType })
                    ) { entry ->
                        val articleId = entry.arguments?.getString("articleId").orEmpty()
                        val article by viewModel.observeArticle(articleId)
                            .collectAsStateWithLifecycle(initialValue = null)
                        ArticleDetailScreen(
                            article = article,
                            isBusy = uiState.syncProgress != SyncProgress.Idle,
                            onBack = { navController.popBackStack() },
                            onRetryAnalysis = viewModel::retryArticleAnalysis
                        )
                    }
                }
            }
        }
    }
}
