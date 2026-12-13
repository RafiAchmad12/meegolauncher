package com.meego.launcher.ui.switcher

import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.domain.model.OpenAppTask
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.launch

/**
 * View 3: Open Applications Switcher — Directive Task 7:
 * - Uses Palette-extracted dominant dark/muted color vertical gradient tint on each card body
 * - Renders actual active notifications or media metadata from NotificationListenerService
 * - Supports vertical upward flick-to-close + top-right X + 2-finger pinch density toggle
 */
@Composable
fun OpenAppsPane(
    tasks: List<OpenAppTask>,
    notifications: List<MeeGoNotificationItem>,
    mediaState: MediaPlaybackState?,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    usageAccessGranted: Boolean,
    onFocusTask: (OpenAppTask) -> Unit,
    onDismissTask: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var columns by remember { mutableIntStateOf(2) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoomAcc = 1f
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            zoomAcc *= event.calculateZoom()
                            if (zoomAcc < 0.85f && columns != 3) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                columns = 3
                                zoomAcc = 1f
                            } else if (zoomAcc > 1.15f && columns != 2) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                columns = 2
                                zoomAcc = 1f
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            if (!usageAccessGranted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MeeGoColors.CardDarkSurface)
                        .border(1.dp, MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(12.dp))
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
                        text = "Grant Usage Access for live app cards",
                        style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkPrimary),
                        modifier = Modifier.weight(1f),
                    )
                    BasicText(
                        text = "Grant →",
                        style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.NokiaMeeGoBlue),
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
                        style = MeeGoTypography.SectionHeader.copy(
                            fontSize = 18.sp,
                            color = MeeGoColors.InkMuted,
                        ),
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(
                        items = tasks,
                        key = { _, it -> it.id },
                    ) { idx, task ->
                        val latestNotif = remember(notifications, task.packageName) {
                            notifications.firstOrNull {
                                it.packageName == task.packageName && !it.isOngoing
                            } ?: notifications.firstOrNull { it.packageName == task.packageName }
                        }
                        val activeMedia = remember(mediaState, task.packageName) {
                            mediaState?.takeIf { it.packageName == task.packageName }
                        }

                        OpenAppPreviewCard(
                            task = task,
                            isMostRecent = idx == 0,
                            compact = columns == 3,
                            latestNotif = latestNotif,
                            activeMedia = activeMedia,
                            appRepository = appRepository,
                            iconEngine = iconEngine,
                            onFocus = { onFocusTask(task) },
                            onDismiss = { onDismissTask(task.id) },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(MeeGoColors.CardElevated)
                            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onClearAll()
                            }
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    ) {
                        BasicText("Close all", style = MeeGoTypography.AppLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenAppPreviewCard(
    task: OpenAppTask,
    isMostRecent: Boolean,
    compact: Boolean,
    latestNotif: MeeGoNotificationItem?,
    activeMedia: MediaPlaybackState?,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onFocus: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val flickThresholdPxPerSec = remember(density) { with(density) { -1000.dp.toPx() } }

    val dragY = remember(task.id) { Animatable(0f) }
    val velocityTracker = remember { VelocityTracker() }

    val matchingApp = remember(task.packageName) {
        appRepository.apps.value.firstOrNull { it.packageName == task.packageName }
    }
    val activityInfo = remember(matchingApp?.id) {
        matchingApp?.let { appRepository.getActivityInfo(it.id) }
    }

    // Palette-extracted dark/muted color tint for vertical card body gradient
    val tintTop = remember(task.packageName) {
        iconEngine.getCachedCardTint(task.packageName) ?: Color(0xFF14181F)
    }
    val tintBottom = Color(0xFF090A0C)

    Column(
        modifier = Modifier
            .fillMaxWidth()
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
                            if (currentY < -100f || (currentY < -24f && vy < flickThresholdPxPerSec)) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                dragY.animateTo(-750f, tween(150, easing = MeeGoMotion.HarmattanEasing))
                                onDismiss()
                            } else {
                                dragY.animateTo(0f, MeeGoMotion.harmattanSpring())
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragY.animateTo(0f, MeeGoMotion.harmattanSpring()) }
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
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.verticalGradient(listOf(tintTop, tintBottom)))
                .border(
                    1.dp,
                    if (isMostRecent) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.DividerHairline,
                    RoundedCornerShape(14.dp),
                )
                .clickable(onClick = onFocus),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 8.dp else 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Header row inside card
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = task.appName,
                        style = MeeGoTypography.NotificationTitle.copy(fontSize = if (compact) 11.sp else 13.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(22.dp))
                }

                // Live activity content: Media -> Real notification snippet -> Clean centered squircle
                when {
                    activeMedia != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            activeMedia.albumArt?.let { art ->
                                Image(
                                    bitmap = art.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            BasicText(
                                text = activeMedia.title,
                                style = MeeGoTypography.NotificationTitle.copy(fontSize = 12.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(
                                text = if (activeMedia.isPlaying) "Playing · ${activeMedia.artist}" else "Paused",
                                style = MeeGoTypography.CardBody.copy(fontSize = 10.5.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    latestNotif != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            BasicText(
                                text = latestNotif.title,
                                style = MeeGoTypography.NotificationTitle.copy(fontSize = if (compact) 10.5.sp else 12.5.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(
                                text = latestNotif.body,
                                style = MeeGoTypography.NotificationBody.copy(
                                    fontSize = if (compact) 10.sp else 11.5.sp,
                                    color = Color(0xFFD0D0D0),
                                ),
                                maxLines = if (compact) 3 else 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                            latestNotif.pictureBitmap?.let { pic ->
                                Image(
                                    bitmap = pic.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                            }
                        }
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            SquircleAppIcon(
                                activityInfo = activityInfo,
                                versionCode = matchingApp?.versionCode ?: 1L,
                                iconEngine = iconEngine,
                                size = if (compact) 38.dp else 56.dp,
                            )
                        }
                    }
                }

                BasicText(
                    text = "Active ${task.lastActiveLabel}",
                    style = MeeGoTypography.CardBody.copy(
                        fontSize = 10.sp,
                        color = MeeGoColors.InkSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Top-right X close button
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(0xB3000000))
                    .clickable {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onDismiss()
                    },
                contentAlignment = Alignment.Center,
            ) {
                BasicText("✕", style = MeeGoTypography.AppLabel.copy(fontSize = 10.sp))
            }
        }

        Spacer(modifier = Modifier.height(7.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            SquircleAppIcon(
                activityInfo = activityInfo,
                versionCode = matchingApp?.versionCode ?: 1L,
                iconEngine = iconEngine,
                size = 18.dp,
            )
            Spacer(modifier = Modifier.width(6.dp))
            BasicText(
                text = task.appName,
                style = MeeGoTypography.AppLabel.copy(fontSize = 12.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
