package com.example.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.example.desktop.tray.DesktopNotifier
import com.example.desktop.ui.DesktopCalendarView
import com.example.desktop.ui.DesktopDashboardView
import com.example.desktop.ui.DesktopMarketView
import com.example.desktop.ui.DesktopNewsView
import com.example.desktop.ui.DesktopSettingsView
import com.example.desktop.ui.DesktopTimeFmt
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.XauCoreDesktopTheme
import java.awt.Dimension

private enum class DesktopTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Synthèse", Icons.Default.Dashboard),
    MARKET("Marché", Icons.Default.CandlestickChart),
    NEWS("News", Icons.Default.Newspaper),
    CALENDAR("Agenda", Icons.Default.CalendarMonth),
    SETTINGS("Réglages", Icons.Default.Tune)
}

fun main() = application {
    val controller = remember { XauDesktopController() }
    val state by controller.uiState.collectAsState()
    var windowVisible by remember { mutableStateOf(true) }
    val appIcon = remember { DesktopNotifier.loadAppImage().toPainter() }

    DisposableEffect(Unit) {
        DesktopNotifier.installTray(
            onOpen = { windowVisible = true },
            onRefresh = { controller.refreshAll(forceSynthesis = false) },
            onQuit = {
                controller.dispose()
                exitApplication()
            }
        )
        onDispose { controller.dispose() }
    }

    Window(
        onCloseRequest = {
            controller.dispose()
            exitApplication()
        },
        visible = windowVisible,
        title = "XauCore — Terminal XAUUSD",
        icon = appIcon,
        state = WindowState(size = DpSize(1200.dp, 780.dp))
    ) {
        window.minimumSize = Dimension(880, 620)
        XauCoreDesktopTheme(darkTheme = state.settings.darkTheme) {
            XauCoreDesktopApp(controller = controller, state = state)
        }
    }
}

@Composable
private fun XauCoreDesktopApp(
    controller: XauDesktopController,
    state: DesktopUiState
) {
    val mc = LocalMarketColors.current
    var currentTab by remember { mutableStateOf(DesktopTab.DASHBOARD) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.width(86.dp).fillMaxHeight()
            ) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(if (state.marketStatus.isClosed) mc.bearish else mc.bullish)
                )
                Spacer(Modifier.height(16.dp))
                DesktopTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    NavigationRailItem(
                        selected = selected,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = mc.bullish,
                            selectedTextColor = mc.bullish,
                            indicatorColor = mc.bullishContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(Modifier.weight(1f).fillMaxHeight()) {
                // Top Bar
                Surface(color = MaterialTheme.colorScheme.background) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "XauCore Desktop",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            val sync = state.lastRefreshMs?.let { " • Màj ${DesktopTimeFmt.clockHm(it)} EAT" }.orEmpty()
                            Text(
                                text = "${state.statusText}$sync",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.goldAccent
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.errorMessage?.let { err ->
                                Text(
                                    text = err.take(65),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.bearish
                                )
                            }
                            if (state.isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = mc.goldAccent
                                )
                            } else {
                                IconButton(onClick = { controller.refreshAll(forceSynthesis = false) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Actualiser", tint = mc.goldAccent)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Active screen
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (currentTab) {
                        DesktopTab.DASHBOARD -> DesktopDashboardView(
                            state = state,
                            onRefresh = { controller.refreshAll(forceSynthesis = it) },
                            onOpenNews = { currentTab = DesktopTab.NEWS },
                            onOpenCalendar = { currentTab = DesktopTab.CALENDAR },
                            onOpenMarket = { currentTab = DesktopTab.MARKET }
                        )
                        DesktopTab.MARKET -> DesktopMarketView(state = state)
                        DesktopTab.NEWS -> DesktopNewsView(state = state)
                        DesktopTab.CALENDAR -> DesktopCalendarView(
                            state = state,
                            onRefreshCalendar = controller::refreshCalendarOnly
                        )
                        DesktopTab.SETTINGS -> DesktopSettingsView(
                            state = state,
                            onUpdateSettings = controller::updateSettings,
                            onResetDataUsage = controller::resetDataUsage,
                            onClearCache = controller::clearCacheAndRefresh,
                            onTestNotification = {
                                DesktopNotifier.notify(
                                    title = "Test XauCore Desktop",
                                    body = "Les notifications bureau Windows fonctionnent correctement.",
                                    soundEnabled = state.settings.soundEnabled
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
