package com.meego.launcher.ui.home

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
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
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOOP_BASE_CENTER = (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % 3)

@Composable
fun MeeGoHomeScreen(
    initialPane: Int,
    homeIntentGeneration: Int,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    systemController: SystemController,
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    usageAccessGranted: Boolean,
    writeSettingsGranted: Boolean,
    lockScreenOnWakeEnabled: Boolean,
    onToggleLockScreenOnWake: (Boolean) -> Unit,
    onDisableAccessibilityNow: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val startPage = LOOP_BASE_CENTER + initialPane.coerceIn(0, 2)
    val pagerState = rememberPagerState(
        initialPage = startPage,
        pageCount = { Int.MAX_VALUE },
    )

    var settingsOpen by remember { mutableStateOf(false) }
    var statusMenuOpen by remember { mutableStateOf(false) }
    val overlayHeightPx by MeeGoSystemOverlayService.overlayHeightPx.collectAsStateWithLifecycle()
    val overlayActive by MeeGoSystemOverlayService.isServiceActive.collectAsStateWithLifecycle()
    val a11yRunning = accessibilityOverlayEnabled || overlayActive

    // Pre-warm all squircle icons into RAM off-thread right on startup for 0ms scroll hits
    val appsForPrewarm by appRepository.apps.collectAsStateWithLifecycle()
    LaunchedEffect(appsForPrewarm) {
        if (appsForPrewarm.isNotEmpty()) {
            iconEngine.prewarmAll(appsForPrewarm) { appRepository.getActivityInfo(it) }
        }
    }

    val activeLogicalPane by remember {
        derivedStateOf { Math.floorMod(pagerState.currentPage, 3) }
    }

    // Pressing Home button or launching MainActivity with open_pane closes overlays & animates cleanly
    LaunchedEffect(initialPane, homeIntentGeneration) {
        if (homeIntentGeneration > 0) {
            settingsOpen = false
            statusMenuOpen = false
        }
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

    // Predictive Back compliance: Back closes overlays or returns from Events/Open Apps -> Applications (Pane 2)
    BackHandler(enabled = true) {
        when {
            settingsOpen -> settingsOpen = false
            statusMenuOpen -> statusMenuOpen = false
            activeLogicalPane != 1 -> {
                val delta = 1 - activeLogicalPane
                scope.launch {
                    pagerState.animateScrollToPage(
                        page = pagerState.currentPage + delta,
                        animationSpec = MeeGoMotion.harmattanSpring(),
                    )
                }
            }
            // Already on Applications grid: absorb Back cleanly rather than finishing Home Activity
            else -> Unit
        }
    }

    val cutoutTopDp = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val overlayTopDp = with(density) { overlayHeightPx.toDp() }
    val statusBarHeight = maxOf(cutoutTopDp, overlayTopDp, 32.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack),
    ) {
        // Full-bleed 3-Pane Circular Carousel: state collection is isolated inside each pane host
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
                    systemController = systemController,
                    notificationAccessEnabled = notificationAccessEnabled,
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

        // Isolated Native In-Tree Status Bar & Pull-Down Status Menu (event-driven, Zero-A11y)
        StatusBarAndMenuHost(
            statusBarHeight = statusBarHeight,
            systemController = systemController,
            statusMenuOpen = statusMenuOpen,
            accessibilityActive = a11yRunning,
            onStatusMenuOpenChange = { statusMenuOpen = it },
            onBankingSafeClick = {
                statusMenuOpen = false
                onDisableAccessibilityNow()
            },
        )

        // In-Tree Harmattan Settings Overlay (no Dialog window leak)
        if (settingsOpen) {
            HarmattanSettingsOverlay(
                notificationAccessEnabled = notificationAccessEnabled,
                accessibilityOverlayEnabled = a11yRunning,
                usageAccessGranted = usageAccessGranted,
                writeSettingsGranted = writeSettingsGranted,
                lockScreenOnWakeEnabled = lockScreenOnWakeEnabled,
                onToggleLockScreenOnWake = onToggleLockScreenOnWake,
                onDisableAccessibilityNow = onDisableAccessibilityNow,
                onDismiss = { settingsOpen = false },
                modifier = Modifier.zIndex(12f),
            )
        }
    }
}

@Composable
private fun EventsPaneHost(
    appRepository: AppRepository,
    systemController: SystemController,
    notificationAccessEnabled: Boolean,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val statusState by systemController.statusState.collectAsStateWithLifecycle()
    val notifications by MeeGoNotificationListener.notifications.collectAsStateWithLifecycle()
    val mediaState by MeeGoNotificationListener.mediaState.collectAsStateWithLifecycle()

    EventsPane(
        dayHeaderText = statusState.dayHeaderText,
        fullDateText = statusState.fullDateText,
        notifications = notifications,
        mediaState = mediaState,
        appRepository = appRepository,
        notificationAccessEnabled = notificationAccessEnabled,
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
    val apps by appRepository.apps.collectAsStateWithLifecycle()
    val notifications by MeeGoNotificationListener.notifications.collectAsStateWithLifecycle()
    val unreadCounts = remember(notifications) {
        notifications
            .filter { !it.isOngoing && it.isUnread }
            .groupingBy { it.packageName }
            .eachCount()
            .toImmutableMap()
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
    val openTasks by appRepository.openTasks.collectAsStateWithLifecycle()
    val notifications by MeeGoNotificationListener.notifications.collectAsStateWithLifecycle()
    val mediaState by MeeGoNotificationListener.mediaState.collectAsStateWithLifecycle()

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
    statusMenuOpen: Boolean,
    accessibilityActive: Boolean,
    onStatusMenuOpenChange: (Boolean) -> Unit,
    onBankingSafeClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val statusState by systemController.statusState.collectAsStateWithLifecycle()
    val notifications by MeeGoNotificationListener.notifications.collectAsStateWithLifecycle()
    val hasUnread = remember(notifications) { notifications.any { it.isUnread } }

    LaunchedEffect(statusMenuOpen) {
        if (statusMenuOpen) {
            systemController.refreshSnapshotAsync()
        }
    }

    HarmattanStatusBar(
        barHeight = statusBarHeight,
        clockText = statusState.clockText,
        batteryPct = statusState.batteryPct,
        isCharging = statusState.isCharging,
        hasUnread = hasUnread,
        quickState = statusState.quickState,
        onToggleMenu = { onStatusMenuOpenChange(!statusMenuOpen) },
        onPullDownMenu = { onStatusMenuOpenChange(true) },
    )

    HarmattanStatusMenuOverlay(
        visible = statusMenuOpen,
        topOffset = statusBarHeight,
        quickState = statusState.quickState,
        volumePercent = statusState.volumePercent,
        accessibilityActive = accessibilityActive,
        onDismiss = { onStatusMenuOpenChange(false) },
        onSelectProfile = { target -> systemController.setRingerMode(target) },
        onWifiClick = {
            scope.launch {
                val toggledSilently = withContext(Dispatchers.IO) {
                    systemController.toggleWifiOrOpenPanel(statusState.quickState.wifiEnabled)
                }
                if (toggledSilently) {
                    delay(350L)
                    systemController.refreshSnapshotAsync()
                } else {
                    onStatusMenuOpenChange(false)
                }
            }
        },
        onMobileDataClick = {
            scope.launch {
                val toggledSilently = withContext(Dispatchers.IO) {
                    systemController.toggleMobileDataOrOpenSettings(statusState.quickState.mobileDataActive)
                }
                if (toggledSilently) {
                    delay(350L)
                    systemController.refreshSnapshotAsync()
                } else {
                    onStatusMenuOpenChange(false)
                }
            }
        },
        onBluetoothClick = {
            scope.launch {
                val toggledSilently = withContext(Dispatchers.IO) {
                    systemController.toggleBluetoothOrOpenSettings(statusState.quickState.bluetoothEnabled)
                }
                if (toggledSilently) {
                    delay(350L)
                    systemController.refreshSnapshotAsync()
                } else {
                    onStatusMenuOpenChange(false)
                }
            }
        },
        onBrightnessChange = { pct -> systemController.setBrightnessPercent(pct) },
        onVolumeChange = { pct -> systemController.setMediaVolumePercent(pct) },
        onBankingSafeClick = onBankingSafeClick,
    )
}
