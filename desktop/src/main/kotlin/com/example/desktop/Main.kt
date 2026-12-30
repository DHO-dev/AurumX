package com.example.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.FlowPreview
import com.example.desktop.data.DesktopDataUsageTracker
import com.example.desktop.tray.DesktopNotifier
import com.example.desktop.ui.DesktopCalendarView
import com.example.desktop.ui.DesktopDashboardView
import com.example.desktop.ui.DesktopMacroView
import com.example.desktop.ui.DesktopMarketView
import com.example.desktop.ui.DesktopNewsView
import com.example.desktop.ui.DesktopSettingsView
import com.example.desktop.ui.DesktopTimeFmt
import com.example.desktop.ui.theme.LocalMarketColors
import com.example.desktop.ui.theme.MonoFontFamily
import com.example.desktop.ui.theme.XauCoreDesktopTheme
import com.example.model.MacroQuote
import java.awt.Dimension
import java.awt.Frame
import java.io.File
import java.util.Locale

private enum class DesktopTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Synthèse", Icons.Default.Dashboard),
    MARKET("Marché", Icons.Default.CandlestickChart),
    MACRO("Macro", Icons.Default.Public),
    NEWS("News", Icons.Default.Newspaper),
    CALENDAR("Agenda", Icons.Default.CalendarMonth),
    SETTINGS("Réglages", Icons.Default.Tune)
}

fun main() {
    val dataDir = File(System.getProperty("user.home"), ".xaucore")
    val crashFile = File(dataDir, "crash.log")
    Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
        DesktopNotifier.recordAndShowFatalError(crashFile, throwable)
    }

    if (!DesktopNotifier.tryAcquireInstanceLock(dataDir)) {
        DesktopNotifier.showAlreadyRunningNotice()
        return
    }

    try {
        application {
            val controller = remember { XauDesktopController() }
            val state by controller.uiState.collectAsState()
            var windowVisible by remember { mutableStateOf(true) }
            var restoreToken by remember { mutableStateOf(0) }
            var currentTab by remember { mutableStateOf(DesktopTab.DASHBOARD) }
            val appIcon = remember { DesktopNotifier.loadAppImage().toPainter() }

            val windowTitle = remember(state.goldQuote, state.quoteMeta, state.marketStatus) {
                when {
                    state.marketStatus.isClosed -> "XauCore — Marché fermé (${state.marketStatus.shortReasonFr})"
                    state.goldQuote != null -> {
                        val q = state.goldQuote!!
                        if (state.quoteMeta.hasRealChange) {
                            val sign = if (q.changePercent >= 0) "+" else ""
                            String.format(Locale.US, "XauCore — XAUUSD %,.2f $ (%s%.2f%%)", q.price, sign, q.changePercent)
                        } else {
                            String.format(Locale.US, "XauCore — XAUUSD %,.2f $", q.price)
                        }
                    }
                    else -> "XauCore — Terminal XAUUSD"
                }
            }

            DisposableEffect(Unit) {
                DesktopNotifier.installTray(
                    onOpen = {
                        windowVisible = true
                        restoreToken++
                    },
                    onRefresh = { controller.refreshAll(forceSynthesis = false) },
                    onQuit = {
                        controller.dispose()
                        exitApplication()
                    }
                )
                onDispose { controller.dispose() }
            }

            val initialSettings = remember { controller.storage.settings.value }
            val windowState = rememberWindowState(
                placement = if (initialSettings.windowMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
                position = WindowPosition.Aligned(Alignment.Center),
                size = DpSize(
                    initialSettings.windowWidthDp.coerceIn(880, 3840).dp,
                    initialSettings.windowHeightDp.coerceIn(620, 2160).dp
                )
            )
            var lastNormalPlacement by remember {
                mutableStateOf(
                    if (initialSettings.windowMaximized) WindowPlacement.Maximized else WindowPlacement.Floating
                )
            }

            fun toggleFullscreen() {
                if (windowState.placement == WindowPlacement.Fullscreen) {
                    windowState.placement = lastNormalPlacement
                } else {
                    lastNormalPlacement = if (windowState.placement == WindowPlacement.Maximized) {
                        WindowPlacement.Maximized
                    } else {
                        WindowPlacement.Floating
                    }
                    windowState.placement = WindowPlacement.Fullscreen
                }
            }

            PersistWindowGeometryEffect(
                windowState = windowState,
                onUpdateLastNormal = { lastNormalPlacement = it },
                onSave = { w, h, max ->
                    val fallbackW = controller.storage.settings.value.windowWidthDp
                    val fallbackH = controller.storage.settings.value.windowHeightDp
                    controller.saveWindowGeometry(w ?: fallbackW, h ?: fallbackH, maximized = max)
                }
            )

            Window(
                onCloseRequest = {
                    if (state.settings.minimizeToTray && java.awt.SystemTray.isSupported()) {
                        windowVisible = false
                        DesktopNotifier.notify(
                            title = "XauCore reste actif",
                            body = "Surveillance et alertes actives près de l'horloge Windows.",
                            soundEnabled = false
                        )
                    } else {
                        controller.dispose()
                        exitApplication()
                    }
                },
                visible = windowVisible,
                title = windowTitle,
                icon = appIcon,
                state = windowState,
                onPreviewKeyEvent = { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when {
                            ev.key == Key.F11 -> {
                                toggleFullscreen()
                                true
                            }
                            ev.key == Key.Escape && windowState.placement == WindowPlacement.Fullscreen -> {
                                windowState.placement = lastNormalPlacement
                                true
                            }
                            ev.key == Key.F5 || (ev.isCtrlPressed && ev.key == Key.R) -> {
                                controller.refreshAll(forceSynthesis = false)
                                true
                            }
                            ev.isCtrlPressed && ev.key == Key.One -> { currentTab = DesktopTab.DASHBOARD; true }
                            ev.isCtrlPressed && ev.key == Key.Two -> { currentTab = DesktopTab.MARKET; true }
                            ev.isCtrlPressed && ev.key == Key.Three -> { currentTab = DesktopTab.MACRO; true }
                            ev.isCtrlPressed && ev.key == Key.Four -> { currentTab = DesktopTab.NEWS; true }
                            ev.isCtrlPressed && ev.key == Key.Five -> { currentTab = DesktopTab.CALENDAR; true }
                            ev.isCtrlPressed && ev.key == Key.Six -> { currentTab = DesktopTab.SETTINGS; true }
                            else -> false
                        }
                    } else false
                }
            ) {
                LaunchedEffect(Unit) {
                    window.minimumSize = Dimension(880, 620)
                }
                LaunchedEffect(restoreToken) {
                    if (restoreToken > 0) {
                        windowState.isMinimized = false
                        val baseState = window.extendedState and Frame.ICONIFIED.inv()
                        window.extendedState = when (windowState.placement) {
                            WindowPlacement.Maximized -> baseState or Frame.MAXIMIZED_BOTH
                            else -> baseState
                        }
                        window.toFront()
                        window.requestFocus()
                    }
                }
                XauCoreDesktopTheme(darkTheme = state.settings.darkTheme) {
                    XauCoreDesktopApp(
                        controller = controller,
                        state = state,
                        currentTab = currentTab,
                        isFullscreen = windowState.placement == WindowPlacement.Fullscreen,
                        onToggleFullscreen = ::toggleFullscreen,
                        onSelectTab = { currentTab = it }
                    )
                }
            }
        }
    } catch (t: Throwable) {
        DesktopNotifier.releaseInstanceLock()
        DesktopNotifier.recordAndShowFatalError(crashFile, t)
    }
}

@Composable
private fun XauCoreDesktopApp(
    controller: XauDesktopController,
    state: DesktopUiState,
    currentTab: DesktopTab,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onSelectTab: (DesktopTab) -> Unit
) {
    val mc = LocalMarketColors.current
    val pendingNewsCount = remember(state.articles) { state.articles.count { !it.isAnalyzed } }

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
                        onClick = { onSelectTab(tab) },
                        icon = {
                            if (tab == DesktopTab.NEWS && pendingNewsCount > 0 && state.settings.geminiApiKey.isNotBlank()) {
                                BadgedBox(badge = {
                                    Badge(
                                        containerColor = mc.goldAccent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ) {
                                        Text(pendingNewsCount.coerceAtMost(99).toString())
                                    }
                                }) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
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
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "XauCore Desktop",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            val sync = state.lastRefreshMs?.let {
                                val tag = if (state.isFromLocalCache) "Cache" else "Màj"
                                " • $tag ${DesktopTimeFmt.clockHm(it)} EAT"
                            }.orEmpty()
                            Text(
                                text = "${state.statusText}$sync",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.goldAccent,
                                maxLines = 1
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.errorMessage?.let { err ->
                                Text(
                                    text = "${err.take(55)} ×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.bearish,
                                    maxLines = 1,
                                    modifier = Modifier.clickable { controller.dismissError() }
                                )
                            }
                            FilterChip(
                                selected = state.settings.ecoMode4G,
                                onClick = controller::toggleEcoMode4G,
                                label = {
                                    Text(
                                        text = if (state.settings.ecoMode4G) {
                                            "Éco 4G • ${DesktopDataUsageTracker.formatBytes(state.todayDataBytes)}"
                                        } else {
                                            DesktopDataUsageTracker.formatBytes(state.todayDataBytes)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    selectedContainerColor = mc.bullishContainer,
                                    selectedLabelColor = mc.bullish
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = state.settings.ecoMode4G,
                                    borderColor = MaterialTheme.colorScheme.outline,
                                    selectedBorderColor = mc.bullish.copy(alpha = 0.6f)
                                )
                            )
                            if (state.isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = mc.goldAccent
                                )
                            } else {
                                IconButton(onClick = { controller.refreshAll(forceSynthesis = false) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Actualiser (F5)", tint = mc.goldAccent)
                                }
                            }
                            IconButton(onClick = onToggleFullscreen) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = if (isFullscreen) "Quitter le plein écran (F11)" else "Plein écran (F11)",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MacroTickerTapeBar(state = state, onClick = { onSelectTab(DesktopTab.MARKET) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Active screen
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (currentTab) {
                        DesktopTab.DASHBOARD -> DesktopDashboardView(
                            state = state,
                            onRefresh = { controller.refreshAll(forceSynthesis = it) },
                            onOpenNews = { onSelectTab(DesktopTab.NEWS) },
                            onOpenCalendar = { onSelectTab(DesktopTab.CALENDAR) },
                            onOpenMarket = { onSelectTab(DesktopTab.MARKET) },
                            onOpenMacro = { onSelectTab(DesktopTab.MACRO) },
                            onOpenSettings = { onSelectTab(DesktopTab.SETTINGS) }
                        )
                        DesktopTab.MARKET -> DesktopMarketView(state = state)
                        DesktopTab.MACRO -> DesktopMacroView(
                            state = state,
                            onRefreshMacro = { controller.refreshMacroBundle(forceRefresh = true) },
                            onOpenNews = { onSelectTab(DesktopTab.NEWS) }
                        )
                        DesktopTab.NEWS -> DesktopNewsView(
                            state = state,
                            onAnalyzePendingNews = controller::analyzePendingNewsOnly
                        )
                        DesktopTab.CALENDAR -> DesktopCalendarView(
                            state = state,
                            onRefreshCalendar = controller::refreshCalendarOnly,
                            onAnalyzeEvent = controller::analyzeCalendarEvent
                        )
                        DesktopTab.SETTINGS -> DesktopSettingsView(
                            state = state,
                            hasCrashLog = controller.hasCrashLog(),
                            onUpdateSettings = controller::updateSettings,
                            onResetDataUsage = controller::resetDataUsage,
                            onClearCache = controller::clearCacheAndRefresh,
                            onOpenDataDir = controller::openDataDirectory,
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

@Composable
private fun MacroTickerTapeBar(state: DesktopUiState, onClick: () -> Unit) {
    val mc = LocalMarketColors.current
    val scroll = rememberScrollState()
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.goldQuote?.let { q ->
                val pctStr = if (state.quoteMeta.hasRealChange) {
                    val sign = if (q.changePercent >= 0) "+" else ""
                    String.format(Locale.US, " %s%.2f%%", sign, q.changePercent)
                } else ""
                val col = when {
                    !state.quoteMeta.hasRealChange -> mc.goldAccent
                    q.changePercent >= 0 -> mc.bullish
                    else -> mc.bearish
                }
                TickerCell("XAUUSD", String.format(Locale.US, "%,.2f$%s", q.price, pctStr), col)
                q.spreadUsd?.let { sp ->
                    TickerCell("SPREAD", String.format(Locale.US, "%.2f$", sp), if (sp <= 0.65) mc.goldAccent else mc.bearish)
                }
            } ?: TickerCell("XAUUSD", "—", MaterialTheme.colorScheme.onSurfaceVariant)

            TickerMacroCell("DXY", state.confluence?.dxy)
            TickerMacroCell("US10Y", state.confluence?.us10y)
            TickerMacroCell("XAG", state.confluence?.xagUsd)
            TickerMacroCell("VIX", state.confluence?.vix)

            state.confluence?.goldSilverRatio?.let { r ->
                TickerCell("AU/AG", String.format(Locale.US, "%.1f", r), mc.goldAccent)
            }
            if (state.isSniperActive) {
                TickerCell("SNIPER", "ACTIF", mc.bearish)
            }
        }
    }
}

@Composable
private fun TickerMacroCell(symbol: String, q: MacroQuote?) {
    val mc = LocalMarketColors.current
    if (q == null) {
        TickerCell(symbol, "—", MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        val sign = if (q.changePercent >= 0) "+" else ""
        val col = if (q.changePercent >= 0) mc.bullish else mc.bearish
        TickerCell(symbol, String.format(Locale.US, "%.2f%s (%s%.2f%%)", q.value, q.unitSuffix.trim(), sign, q.changePercent), col)
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun PersistWindowGeometryEffect(
    windowState: WindowState,
    onUpdateLastNormal: (WindowPlacement) -> Unit,
    onSave: (widthDp: Int?, heightDp: Int?, maximized: Boolean) -> Unit
) {
    LaunchedEffect(windowState) {
        snapshotFlow {
            val w = if (windowState.size.width.isSpecified) windowState.size.width.value.toInt() else null
            val h = if (windowState.size.height.isSpecified) windowState.size.height.value.toInt() else null
            Triple(w, h, windowState.placement)
        }
            .distinctUntilChanged()
            .debounce(500L)
            .collect { (w, h, placement) ->
                when (placement) {
                    WindowPlacement.Maximized -> {
                        onUpdateLastNormal(WindowPlacement.Maximized)
                        onSave(null, null, true)
                    }
                    WindowPlacement.Floating -> {
                        if (w != null && h != null && w >= 880 && h >= 620) {
                            onUpdateLastNormal(WindowPlacement.Floating)
                            onSave(w, h, false)
                        }
                    }
                    WindowPlacement.Fullscreen -> Unit
                }
            }
    }
}

@Composable
private fun TickerCell(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold), color = valueColor, maxLines = 1)
    }
}
