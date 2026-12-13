package com.meego.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    onToggleLockScreenOnWake: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val startPage = LOOP_BASE_CENTER + initialPane.coerceIn(0, 2)
    val pagerState = rememberPagerState(
        initialPage = startPage,
        pageCount = { Int.MAX_VALUE },
    )

    var settingsOpen by remember { mutableStateOf(false) }
    var statusMenuOpen by remember { mutableStateOf(false) }
    var quickState by remember { mutableStateOf(QuickSettingsState()) }
    var volumePercent by remember { mutableIntStateOf(60) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("") }
    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormat.format(Date())
            val (pct, charging) = systemController.readBatteryStatus()
            batteryPct = pct
            isCharging = charging
            quickState = systemController.readCurrentState()
            volumePercent = systemController.readMediaVolumePercent()
            delay(15_000L)
        }
    }

    LaunchedEffect(statusMenuOpen) {
        if (statusMenuOpen) {
            quickState = systemController.readCurrentState()
            volumePercent = systemController.readMediaVolumePercent()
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

    val apps by appRepository.apps.collectAsState()
    val openTasks by appRepository.openTasks.collectAsState()
    val notifications by MeeGoNotificationListener.notifications.collectAsState()
    val mediaState by MeeGoNotificationListener.mediaState.collectAsState()
    val overlayHeightPx by MeeGoSystemOverlayService.overlayHeightPx.collectAsState()
    val unreadCounts = remember(notifications) {
        notifications
            .filter { !it.isOngoing && it.isUnread }
            .groupingBy { it.packageName }
            .eachCount()
    }

    val cutoutTopDp = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val overlayTopDp = with(density) { overlayHeightPx.toDp() }
    val statusBarHeight = maxOf(cutoutTopDp, overlayTopDp, 32.dp)
    val activeLogicalPane = Math.floorMod(pagerState.currentPage, 3)
    val hasUnread = remember(notifications) { notifications.any { it.isUnread } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack),
    ) {
        // Main 3-Pane Circular Carousel beneath the pinned Status Bar
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusBarHeight)
                .navigationBarsPadding(),
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = MeeGoMotion.harmattanSpring(),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                when (Math.floorMod(page, 3)) {
                    0 -> EventsPane(
                        notifications = notifications,
                        mediaState = mediaState,
                        appRepository = appRepository,
                        notificationAccessEnabled = notificationAccessEnabled,
                        accessibilityOverlayEnabled = accessibilityOverlayEnabled,
                        onOpenSettings = { settingsOpen = true },
                        onDismissNotification = { key ->
                            MeeGoNotificationListener.dismissNotification(key)
                        },
                        onClearAll = {
                            MeeGoNotificationListener.clearAllNotifications()
                        },
                        onSendReply = { key, text ->
                            MeeGoNotificationListener.sendDirectReply(context, key, text)
                        },
                    )

                    1 -> ApplicationsPane(
                        apps = apps,
                        unreadCounts = unreadCounts,
                        appRepository = appRepository,
                        iconEngine = iconEngine,
                        onLaunchApp = { app -> appRepository.launchApp(app) },
                        onOpenSettings = { settingsOpen = true },
                    )

                    else -> OpenAppsPane(
                        tasks = openTasks,
                        notifications = notifications,
                        mediaState = mediaState,
                        appRepository = appRepository,
                        iconEngine = iconEngine,
                        usageAccessGranted = usageAccessGranted,
                        onFocusTask = { task -> appRepository.launchPackage(task.packageName) },
                        onDismissTask = { taskId -> appRepository.dismissTask(taskId) },
                        onClearAll = { appRepository.clearAllTasks() },
                    )
                }
            }

            // Ultra-minimal Nokia N9 carousel indicator
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MeeGoColors.CanvasPureBlack)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { idx ->
                    val active = activeLogicalPane == idx
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 5.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .clickable {
                                val delta = idx - activeLogicalPane
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        page = pagerState.currentPage + delta,
                                        animationSpec = MeeGoMotion.harmattanSpring(),
                                    )
                                }
                            }
                            .padding(3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(if (active) 16.dp else 5.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MeeGoColors.NokiaMeeGoBlue else Color(0xFF282828),
                                ),
                        )
                    }
                }
            }
        }

        // Pinned In-Tree MeeGo Status Bar (zIndex = 10f, always visible, zero One UI bleed-through)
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

        // In-Tree Pull-Down Status Menu (~35% height, layered directly beneath pinned Status Bar)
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
                statusMenuOpen = false
                systemController.openWifiPanel()
            },
            onMobileDataClick = {
                statusMenuOpen = false
                systemController.openMobileDataSettings()
            },
            onBluetoothClick = {
                statusMenuOpen = false
                systemController.openBluetoothSettings()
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

        // In-Tree Harmattan Settings Overlay (no Dialog window leak)
        if (settingsOpen) {
            HarmattanSettingsOverlay(
                notificationAccessEnabled = notificationAccessEnabled,
                accessibilityOverlayEnabled = accessibilityOverlayEnabled,
                usageAccessGranted = usageAccessGranted,
                writeSettingsGranted = writeSettingsGranted,
                lockScreenOnWakeEnabled = lockScreenOnWakeEnabled,
                onToggleLockScreenOnWake = onToggleLockScreenOnWake,
                onDismiss = { settingsOpen = false },
                modifier = Modifier.zIndex(12f),
            )
        }
    }
}
