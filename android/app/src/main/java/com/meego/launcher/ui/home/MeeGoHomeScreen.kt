package com.meego.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.domain.model.QuickSettingsState
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.service.MeeGoSystemOverlayService
import com.meego.launcher.ui.apps.ApplicationsPane
import com.meego.launcher.ui.components.HarmattanStatusBar
import com.meego.launcher.ui.components.HarmattanStatusMenuOverlay
import com.meego.launcher.ui.events.EventsPane
import com.meego.launcher.ui.settings.HarmattanSettingsOverlay
import com.meego.launcher.ui.switcher.OpenAppsPane
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOOP_BASE_CENTER = (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % 3)

@Composable
fun MeeGoHomeScreen(
    initialPane: Int,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    systemController: SystemController,
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    usageAccessGranted: Boolean,
    writeSettingsGranted: Boolean,
    lockScreenOnWakeEnabled: Boolean,
    edgeSwipeHomeEnabled: Boolean,
    onToggleLockScreenOnWake: (Boolean) -> Unit,
    onToggleEdgeSwipeHome: (Boolean) -> Unit,
) {
    val density = LocalDensity.current

    val startPage = LOOP_BASE_CENTER + initialPane.coerceIn(0, 2)
    val pagerState = rememberPagerState(
        initialPage = startPage,
        pageCount = { Int.MAX_VALUE },
    )

    var settingsOpen by remember { mutableStateOf(false) }
    val overlayHeightPx by MeeGoSystemOverlayService.overlayHeightPx.collectAsState()

    // Pre-warm all squircle icons into RAM off-thread right on startup for 0ms scroll hits
    val appsForPrewarm by appRepository.apps.collectAsState()
    LaunchedEffect(appsForPrewarm) {
        if (appsForPrewarm.isNotEmpty()) {
            iconEngine.prewarmAll(appsForPrewarm) { appRepository.getActivityInfo(it) }
        }
    }

    LaunchedEffect(initialPane) {
        val targetLogical = initialPane.coerceIn(0, 2)
        val currentLogical = Math.floorMod(pagerState.currentPage, 3)
        if (currentLogical != targetLogical) {
            val delta = targetLogical - currentLogical
            pagerState.animateScrollToPage(
                page = pagerState.currentPage + delta,
                animationSpec = MeeGoMotion.harmattanSpring(),
            )
        }
    }

    val cutoutTopDp = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val overlayTopDp = with(density) { overlayHeightPx.toDp() }
    val statusBarHeight = maxOf(cutoutTopDp, overlayTopDp, 32.dp)
    val activeLogicalPane by remember {
        derivedStateOf { Math.floorMod(pagerState.currentPage, 3) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack),
    ) {
        // Full-bleed 3-Pane Circular Carousel: state collection is isolated inside each pane host
        // so status bar ticks or incoming notifications never recompose unrelated panes.
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapAnimationSpec = MeeGoMotion.harmattanSpring(),
            ),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusBarHeight)
                .navigationBarsPadding(),
        ) { page ->
            when (Math.floorMod(page, 3)) {
                0 -> EventsPaneHost(
                    appRepository = appRepository,
                    notificationAccessEnabled = notificationAccessEnabled,
                    accessibilityOverlayEnabled = accessibilityOverlayEnabled,
                    onOpenSettings = { settingsOpen = true },
                )

                1 -> ApplicationsPaneHost(
                    isActivePane = activeLogicalPane == 1,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    onOpenSettings = { settingsOpen = true },
                )

                else -> OpenAppsPaneHost(
                    isActivePane = activeLogicalPane == 2,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    usageAccessGranted = usageAccessGranted,
                )
            }
        }

        // Isolated Status Bar & Pull-Down Status Menu (off-main-thread system IPC polling)
        StatusBarAndMenuHost(
            statusBarHeight = statusBarHeight,
            systemController = systemController,
        )

        // In-Tree Harmattan Settings Overlay (no Dialog window leak)
        if (settingsOpen) {
            HarmattanSettingsOverlay(
                notificationAccessEnabled = notificationAccessEnabled,
                accessibilityOverlayEnabled = accessibilityOverlayEnabled,
                usageAccessGranted = usageAccessGranted,
                writeSettingsGranted = writeSettingsGranted,
                lockScreenOnWakeEnabled = lockScreenOnWakeEnabled,
                edgeSwipeHomeEnabled = edgeSwipeHomeEnabled,
                onToggleLockScreenOnWake = onToggleLockScreenOnWake,
                onToggleEdgeSwipeHome = onToggleEdgeSwipeHome,
                onDismiss = { settingsOpen = false },
                modifier = Modifier.zIndex(12f),
            )
        }
    }
}

@Composable
private fun EventsPaneHost(
    appRepository: AppRepository,
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val notifications by MeeGoNotificationListener.notifications.collectAsState()
    val mediaState by MeeGoNotificationListener.mediaState.collectAsState()

    EventsPane(
        notifications = notifications,
        mediaState = mediaState,
        appRepository = appRepository,
        notificationAccessEnabled = notificationAccessEnabled,
        accessibilityOverlayEnabled = accessibilityOverlayEnabled,
        onOpenSettings = onOpenSettings,
        onDismissNotification = { key -> MeeGoNotificationListener.dismissNotification(key) },
        onClearAll = { MeeGoNotificationListener.clearAllNotifications() },
        onSendReply = { key, text -> MeeGoNotificationListener.sendDirectReply(context, key, text) },
    )
}

@Composable
private fun ApplicationsPaneHost(
    isActivePane: Boolean,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onOpenSettings: () -> Unit,
) {
    val apps by appRepository.apps.collectAsState()
    val notifications by MeeGoNotificationListener.notifications.collectAsState()
    val unreadCounts = remember(notifications) {
        notifications
            .filter { !it.isOngoing && it.isUnread }
            .groupingBy { it.packageName }
            .eachCount()
    }

    ApplicationsPane(
        isActivePane = isActivePane,
        apps = apps,
        unreadCounts = unreadCounts,
        appRepository = appRepository,
        iconEngine = iconEngine,
        onLaunchApp = { app, sourceView, sourceBounds ->
            appRepository.launchApp(app, sourceView, sourceBounds)
        },
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun OpenAppsPaneHost(
    isActivePane: Boolean,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    usageAccessGranted: Boolean,
) {
    val openTasks by appRepository.openTasks.collectAsState()
    val notifications by MeeGoNotificationListener.notifications.collectAsState()
    val mediaState by MeeGoNotificationListener.mediaState.collectAsState()

    OpenAppsPane(
        isActivePane = isActivePane,
        tasks = openTasks,
        notifications = notifications,
        mediaState = mediaState,
        appRepository = appRepository,
        iconEngine = iconEngine,
        usageAccessGranted = usageAccessGranted,
        onFocusTask = { task, sourceView, sourceBounds ->
            appRepository.launchPackage(task.packageName, sourceView, sourceBounds)
        },
        onDismissTask = { taskId -> appRepository.dismissTask(taskId) },
        onClearAll = { appRepository.clearAllTasks() },
    )
}

@Composable
private fun StatusBarAndMenuHost(
    statusBarHeight: Dp,
    systemController: SystemController,
) {
    val scope = rememberCoroutineScope()
    var statusMenuOpen by remember { mutableStateOf(false) }
    var quickState by remember { mutableStateOf(QuickSettingsState()) }
    var volumePercent by remember { mutableIntStateOf(60) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("") }
    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val notifications by MeeGoNotificationListener.notifications.collectAsState()
    val hasUnread = remember(notifications) { notifications.any { it.isUnread } }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormat.format(Date())
            val snapshot = withContext(Dispatchers.IO) {
                val (pct, charging) = systemController.readBatteryStatus()
                val qs = systemController.readCurrentState()
                val vol = systemController.readMediaVolumePercent()
                Triple(pct to charging, qs, vol)
            }
            batteryPct = snapshot.first.first
            isCharging = snapshot.first.second
            quickState = snapshot.second
            volumePercent = snapshot.third
            delay(20_000L)
        }
    }

    LaunchedEffect(statusMenuOpen) {
        if (statusMenuOpen) {
            val (qs, vol) = withContext(Dispatchers.IO) {
                systemController.readCurrentState() to systemController.readMediaVolumePercent()
            }
            quickState = qs
            volumePercent = vol
        }
    }

    HarmattanStatusBar(
        barHeight = statusBarHeight,
        clockText = clockText,
        batteryPct = batteryPct,
        isCharging = isCharging,
        hasUnread = hasUnread,
        quickState = quickState,
        onToggleMenu = { statusMenuOpen = !statusMenuOpen },
        onPullDownMenu = { statusMenuOpen = true },
    )

    HarmattanStatusMenuOverlay(
        visible = statusMenuOpen,
        topOffset = statusBarHeight,
        quickState = quickState,
        volumePercent = volumePercent,
        onDismiss = { statusMenuOpen = false },
        onSelectProfile = { target ->
            val actual = systemController.setRingerMode(target)
            quickState = quickState.copy(ringer = actual)
        },
        onWifiClick = {
            scope.launch {
                val toggledSilently = withContext(Dispatchers.IO) {
                    systemController.toggleWifiOrOpenPanel(quickState.wifiEnabled)
                }
                if (toggledSilently) {
                    delay(350L)
                    quickState = withContext(Dispatchers.IO) { systemController.readCurrentState() }
                } else {
                    statusMenuOpen = false
                }
            }
        },
        onMobileDataClick = {
            scope.launch {
                val toggledSilently = withContext(Dispatchers.IO) {
                    systemController.toggleMobileDataOrOpenSettings(quickState.mobileDataActive)
                }
                if (toggledSilently) {
                    delay(350L)
                    quickState = withContext(Dispatchers.IO) { systemController.readCurrentState() }
                } else {
                    statusMenuOpen = false
                }
            }
        },
        onBluetoothClick = {
            scope.launch {
                val toggledSilently = withContext(Dispatchers.IO) {
                    systemController.toggleBluetoothOrOpenSettings(quickState.bluetoothEnabled)
                }
                if (toggledSilently) {
                    delay(350L)
                    quickState = withContext(Dispatchers.IO) { systemController.readCurrentState() }
                } else {
                    statusMenuOpen = false
                }
            }
        },
        onBrightnessChange = { pct ->
            quickState = quickState.copy(brightnessPercent = pct)
            systemController.setBrightnessPercent(pct)
        },
        onVolumeChange = { pct ->
            volumePercent = pct
            systemController.setMediaVolumePercent(pct)
        },
    )
}
