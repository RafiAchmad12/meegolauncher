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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.meego.launcher.data.AppRepository
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.service.MeeGoSystemOverlayService
import com.meego.launcher.ui.apps.ApplicationsPane
import com.meego.launcher.ui.events.EventsPane
import com.meego.launcher.ui.settings.HarmattanSettingsDialog
import com.meego.launcher.ui.switcher.OpenAppsPane
import com.meego.launcher.ui.theme.MeeGoColors
import kotlinx.coroutines.launch

@Composable
fun MeeGoHomeScreen(
    initialPane: Int,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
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
    val pagerState = rememberPagerState(initialPage = initialPane.coerceIn(0, 2), pageCount = { 3 })
    var settingsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(initialPane) {
        val target = initialPane.coerceIn(0, 2)
        if (pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    val apps by appRepository.apps.collectAsState()
    val openTasks by appRepository.openTasks.collectAsState()
    val notifications by MeeGoNotificationListener.notifications.collectAsState()
    val mediaState by MeeGoNotificationListener.mediaState.collectAsState()
    val overlayHeightPx by MeeGoSystemOverlayService.overlayHeightPx.collectAsState()

    val systemTopDp = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding()
    val overlayTopDp = with(density) { overlayHeightPx.toDp() }
    val safeTopPadding = maxOf(systemTopDp, overlayTopDp, 36.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary)
            .padding(top = safeTopPadding)
            .navigationBarsPadding(),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 2,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            when (page) {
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
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    onLaunchApp = { app -> appRepository.launchApp(app) },
                    onOpenSettings = { settingsOpen = true },
                )

                else -> OpenAppsPane(
                    tasks = openTasks,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    usageAccessGranted = usageAccessGranted,
                    onFocusTask = { task -> appRepository.launchPackage(task.packageName) },
                    onDismissTask = { taskId -> appRepository.dismissTask(taskId) },
                )
            }
        }

        // Ultra-minimal Nokia N9 bottom indicator (zero text tabs)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MeeGoColors.BackgroundPrimary)
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .padding(horizontal = 5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                        .padding(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (active) 16.dp else 5.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (active) MeeGoColors.AccentBlue else Color(0xFF282828)),
                    )
                }
            }
        }
    }

    if (settingsOpen) {
        HarmattanSettingsDialog(
            notificationAccessEnabled = notificationAccessEnabled,
            accessibilityOverlayEnabled = accessibilityOverlayEnabled,
            usageAccessGranted = usageAccessGranted,
            writeSettingsGranted = writeSettingsGranted,
            lockScreenOnWakeEnabled = lockScreenOnWakeEnabled,
            onToggleLockScreenOnWake = onToggleLockScreenOnWake,
            onDismiss = { settingsOpen = false },
        )
    }
}
