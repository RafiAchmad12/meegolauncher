package com.meego.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.apps.ApplicationsPane
import com.meego.launcher.ui.events.EventsPane
import com.meego.launcher.ui.switcher.OpenAppsPane
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.launch

@Composable
fun MeeGoHomeScreen(
    initialPane: Int,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    usageAccessGranted: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialPane.coerceIn(0, 2), pageCount = { 3 })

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary)
            .statusBarsPadding()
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
                    iconEngine = iconEngine,
                    notificationAccessEnabled = notificationAccessEnabled,
                    accessibilityOverlayEnabled = accessibilityOverlayEnabled,
                    onDismissNotification = { key ->
                        MeeGoNotificationListener.dismissNotification(key)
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
                )

                else -> OpenAppsPane(
                    tasks = openTasks,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    usageAccessGranted = usageAccessGranted,
                    onFocusTask = { task -> appRepository.launchPackage(task.packageName) },
                    onDismissTask = { taskId -> appRepository.dismissTask(taskId) },
                    onClearAll = { appRepository.clearAllTasks() },
                )
            }
        }

        // Bottom Pane Indicator Strip (Events / Applications / Open Apps)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MeeGoColors.BackgroundPrimary)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("Events", "Applications", "Open Apps").forEachIndexed { idx, label ->
                val active = pagerState.currentPage == idx
                BasicText(
                    text = label,
                    style = MeeGoTypography.AppLabel.copy(
                        color = if (active) MeeGoColors.AccentBlue else Color(0xFF666666),
                    ),
                    modifier = Modifier
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}
