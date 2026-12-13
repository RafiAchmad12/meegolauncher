package com.meego.launcher.ui.switcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.OpenAppTask
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.launch

/**
 * Pane 2: True Nokia N9 Open Applications Switcher.
 * - Uses 2-finger-only pinch detection so 1-finger horizontal swipes back to Applications work 100%.
 * - Uses VelocityTracker for upward flick-to-dismiss with smooth off-screen fly-out animation.
 */
@Composable
fun OpenAppsPane(
    tasks: List<OpenAppTask>,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    usageAccessGranted: Boolean,
    onFocusTask: (OpenAppTask) -> Unit,
    onDismissTask: (String) -> Unit,
) {
    val context = LocalContext.current
    var columns by remember { mutableIntStateOf(2) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary)
            // 2-finger pinch ONLY; never consumes 1-finger horizontal pager swipes!
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoomAcc = 1f
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            val zoom = event.calculateZoom()
                            zoomAcc *= zoom
                            if (zoomAcc < 0.85f && columns != 3) {
                                columns = 3
                                zoomAcc = 1f
                            } else if (zoomAcc > 1.15f && columns != 2) {
                                columns = 2
                                zoomAcc = 1f
                            }
                            event.changes.forEach {
                                if (it.positionChanged()) it.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (!usageAccessGranted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeeGoColors.SurfaceCard)
                        .border(1.dp, MeeGoColors.AccentBlue, RoundedCornerShape(8.dp))
                        .clickable {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = "Grant Usage Access for recent apps",
                        style = MeeGoTypography.CardBody.copy(color = MeeGoColors.TextPrimary),
                        modifier = Modifier.weight(1f),
                    )
                    BasicText(
                        text = "Grant →",
                        style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue),
                    )
                }
            }

            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "No open applications",
                        style = MeeGoTypography.PaneTitle.copy(color = Color(0xFF555555)),
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        items = tasks,
                        key = { _, it -> it.id },
                    ) { idx, task ->
                        OpenAppTaskCard(
                            task = task,
                            isMostRecent = idx == 0,
                            compact = columns == 3,
                            appRepository = appRepository,
                            iconEngine = iconEngine,
                            onFocus = { onFocusTask(task) },
                            onDismiss = { onDismissTask(task.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenAppTaskCard(
    task: OpenAppTask,
    isMostRecent: Boolean,
    compact: Boolean,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onFocus: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val dragY = remember(task.id) { Animatable(0f) }
    val velocityTracker = remember { VelocityTracker() }

    val matchingApp = remember(task.packageName) {
        appRepository.apps.value.firstOrNull { it.packageName == task.packageName }
    }
    val activityInfo = remember(matchingApp?.id) {
        matchingApp?.let { appRepository.getActivityInfo(it.id) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(if (compact) 0.70f else 0.66f)
            .graphicsLayer {
                translationY = dragY.value
                val scale = (1f + dragY.value / 1100f).coerceIn(0.85f, 1f)
                scaleX = scale
                scaleY = scale
                alpha = (1f + dragY.value / 340f).coerceIn(0.1f, 1f)
            }
            .pointerInput(task.id) {
                detectVerticalDragGestures(
                    onDragStart = { velocityTracker.resetTracking() },
                    onDragEnd = {
                        val vy = velocityTracker.calculateVelocity().y
                        val currentY = dragY.value
                        scope.launch {
                            // Responsive upward flick: distance > 90px OR fast upward flick velocity
                            if (currentY < -90f || (currentY < -28f && vy < -550f)) {
                                dragY.animateTo(-700f, tween(150))
                                onDismiss()
                            } else {
                                dragY.animateTo(0f, tween(180))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragY.animateTo(0f, tween(180)) }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        val next = (dragY.value + dragAmount).coerceAtMost(0f)
                        if (next < -4f || dragY.value < -4f) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            scope.launch { dragY.snapTo(next) }
                        }
                    },
                )
            }
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0E0E0E))
            .border(
                1.dp,
                if (isMostRecent) MeeGoColors.AccentBlue else Color(0xFF222222),
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onFocus)
            .padding(10.dp),
    ) {
        // Close × badge top-right
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0x991E1E1E))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("×", style = MeeGoTypography.CardBody.copy(fontSize = 14.sp, color = Color.White))
        }

        // Centered Squircle + App Name (clean, spacious N9 card aesthetic)
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SquircleAppIcon(
                activityInfo = activityInfo,
                versionCode = matchingApp?.versionCode ?: 1L,
                iconEngine = iconEngine,
                size = if (compact) 46.dp else 64.dp,
            )
            BasicText(
                text = task.appName,
                style = MeeGoTypography.CardTitle.copy(fontSize = if (compact) 11.5.sp else 13.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Subtle footer timestamp
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (isMostRecent) MeeGoColors.AccentBlue else Color(0xFF444444)),
            )
            Spacer(modifier = Modifier.width(6.dp))
            BasicText(
                text = task.lastActiveLabel,
                style = MeeGoTypography.CardBody.copy(fontSize = 10.sp, color = Color(0xFF666666)),
                maxLines = 1,
            )
        }
    }
}
