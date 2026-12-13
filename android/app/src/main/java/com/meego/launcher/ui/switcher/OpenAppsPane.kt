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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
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
import com.meego.launcher.engine.TaskSnapshotCache
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.launch

/**
 * View 3: Open Applications Switcher — Live Snapshot & Fallback Cards.
 * - Renders Android 11+ AccessibilityService snapshots from TaskSnapshotCache with top dark scrim.
 * - Falls back automatically to Palette-tinted cards + live notification/media/squircle content.
 * - Prevents accidental card flicks while scrolling: when the grid is scrollable, normal swipes
 *   scroll the grid freely and cards dismiss via hold-and-flick up or the top-right X button;
 *   when all cards fit on screen without scrolling, direct upward flick also dismisses immediately.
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
    var closingAllCascade by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val gridScrollable by remember {
        derivedStateOf { gridState.canScrollForward || gridState.canScrollBackward }
    }
    val snapshotRevision by TaskSnapshotCache.revision.collectAsState()

    val trueScreenAspectRatio = remember(context) {
        val dm = context.resources.displayMetrics
        (dm.widthPixels.toFloat() / dm.heightPixels.toFloat().coerceAtLeast(1f))
            .coerceIn(0.40f, 0.75f)
    }

    LaunchedEffect(closingAllCascade) {
        if (closingAllCascade) {
            delay((tasks.size * 20L) + 240L)
            onClearAll()
            closingAllCascade = false
        }
    }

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
                    state = gridState,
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
                        val snapshot = remember(task.packageName, snapshotRevision) {
                            TaskSnapshotCache[task.packageName]
                        }

                        OpenAppPreviewCard(
                            task = task,
                            cardIndex = idx,
                            closingAllCascade = closingAllCascade,
                            screenAspectRatio = trueScreenAspectRatio,
                            isMostRecent = idx == 0,
                            compact = columns == 3,
                            gridScrollable = gridScrollable,
                            snapshot = snapshot,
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
                                if (!closingAllCascade) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    closingAllCascade = true
                                }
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
    cardIndex: Int,
    closingAllCascade: Boolean,
    screenAspectRatio: Float,
    isMostRecent: Boolean,
    compact: Boolean,
    gridScrollable: Boolean,
    snapshot: ImageBitmap?,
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
    val cascadeOffsetPx = remember(density) { with(density) { -80.dp.toPx() } }

    val dragY = remember(task.id) { Animatable(0f) }
    val cascadeAlpha = remember(task.id) { Animatable(1f) }
    var armedForFlick by remember(task.id) { mutableStateOf(false) }
    val velocityTracker = remember { VelocityTracker() }

    LaunchedEffect(closingAllCascade) {
        if (closingAllCascade) {
            delay(cardIndex * 20L)
            launch {
                dragY.animateTo(
                    cascadeOffsetPx,
                    tween(220, easing = MeeGoMotion.MeeGoDecelerateEasing),
                )
            }
            cascadeAlpha.animateTo(
                0f,
                tween(220, easing = MeeGoMotion.MeeGoDecelerateEasing),
            )
        }
    }

    val matchingApp = remember(task.packageName) {
        appRepository.apps.value.firstOrNull { it.packageName == task.packageName }
    }
    val activityInfo = remember(matchingApp?.id) {
        matchingApp?.let { appRepository.getActivityInfo(it.id) }
    }

    val tintTop = remember(task.packageName) {
        iconEngine.getCachedCardTint(task.packageName) ?: Color(0xFF14181F)
    }
    val tintBottom = Color(0xFF090A0C)
    val cardShape = RoundedCornerShape(12.dp)

    val cardModifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            translationY = dragY.value
            val armedScale = if (armedForFlick) 1.04f else 1f
            val dragScale = (1f + dragY.value / 1100f).coerceIn(0.85f, 1f)
            val s = armedScale * dragScale
            scaleX = s
            scaleY = s
            alpha = ((1f + dragY.value / 340f).coerceIn(0.1f, 1f)) * cascadeAlpha.value
        }
        // When grid has many apps (scrollable), hold-to-flick avoids hijacking grid scroll!
        .pointerInput(task.id) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    armedForFlick = true
                    velocityTracker.resetTracking()
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                },
                onDragEnd = {
                    val vy = velocityTracker.calculateVelocity().y
                    val currentY = dragY.value
                    armedForFlick = false
                    scope.launch {
                        if (currentY < -90f || (currentY < -20f && vy < flickThresholdPxPerSec)) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            dragY.animateTo(-750f, tween(150, easing = MeeGoMotion.HarmattanEasing))
                            onDismiss()
                        } else {
                            dragY.animateTo(0f, MeeGoMotion.harmattanSpring())
                        }
                    }
                },
                onDragCancel = {
                    armedForFlick = false
                    scope.launch { dragY.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val next = (dragY.value + dragAmount.y).coerceAtMost(0f)
                    scope.launch { dragY.snapTo(next) }
                },
            )
        }
        // When all cards fit on screen (!gridScrollable), also support immediate upward flick
        .then(
            if (!gridScrollable) {
                Modifier.pointerInput(task.id, gridScrollable) {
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
                            if (next < -6f || dragY.value < -6f) {
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                scope.launch { dragY.snapTo(next) }
                            }
                        },
                    )
                }
            } else {
                Modifier
            },
        )

    Column(
        modifier = cardModifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(screenAspectRatio)
                .clip(cardShape)
                .background(Brush.verticalGradient(listOf(tintTop, tintBottom)))
                .border(
                    1.dp,
                    if (isMostRecent) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.DividerHairline,
                    cardShape,
                )
                .clickable(onClick = onFocus),
        ) {
            if (snapshot != null) {
                // Live Android 11+ AccessibilityService Screenshot Preview (1:1 true screen aspect)
                Image(
                    bitmap = snapshot,
                    contentDescription = task.appName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                // Top dark vertical scrim for app title & X legibility
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                            ),
                        ),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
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
            } else {
                // Automatic Fallback: Palette-tinted gradient + active media/notification or squircle
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (compact) 8.dp else 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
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
