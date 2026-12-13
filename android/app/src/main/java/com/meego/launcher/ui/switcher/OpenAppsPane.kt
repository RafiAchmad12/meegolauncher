package com.meego.launcher.ui.switcher

import android.content.Intent
import android.graphics.Rect
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.meego.launcher.ui.components.HarmattanGridScrollbar
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * View 3: True Edge-to-Edge Nokia N9 Open Applications Switcher (Walkthrough 03:56–04:12).
 * - Tight 2x2 / 3x3 edge-to-edge live app windows (6.dp gutters) at exact phone screen aspect ratio.
 * - Zero redundant icon+label footers and zero permanent X clutter during normal browsing.
 * - Long-press any card to enter Close Mode (red X badges + bottom "Close all" 20ms cascade & "Done").
 * - Effortless vertical scrolling with zero accidental flicks; clip-reveal spatial resume on tap.
 */
@Composable
fun OpenAppsPane(
    isActivePane: Boolean,
    tasks: List<OpenAppTask>,
    notifications: List<MeeGoNotificationItem>,
    mediaState: MediaPlaybackState?,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    usageAccessGranted: Boolean,
    onFocusTask: (OpenAppTask, View?, Rect?) -> Unit,
    onDismissTask: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var columns by remember { mutableIntStateOf(2) }
    var closeMode by remember { mutableStateOf(false) }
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

    LaunchedEffect(isActivePane) {
        if (!isActivePane) closeMode = false
    }

    LaunchedEffect(tasks.isEmpty()) {
        if (tasks.isEmpty()) closeMode = false
    }

    LaunchedEffect(closingAllCascade) {
        if (closingAllCascade) {
            delay((tasks.size * 20L) + 240L)
            onClearAll()
            closingAllCascade = false
            closeMode = false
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
        Column(modifier = Modifier.fillMaxSize()) {
            if (!usageAccessGranted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MeeGoColors.CardDarkSurface)
                        .border(1.dp, MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(10.dp))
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 6.dp,
                            end = 6.dp,
                            top = 6.dp,
                            bottom = if (closeMode) 76.dp else 14.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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

                            EdgeToEdgeTaskCard(
                                task = task,
                                cardIndex = idx,
                                closeMode = closeMode,
                                closingAllCascade = closingAllCascade,
                                screenAspectRatio = trueScreenAspectRatio,
                                isMostRecent = idx == 0,
                                compact = columns == 3,
                                allowDirectFlick = closeMode || !gridScrollable,
                                snapshot = snapshot,
                                latestNotif = latestNotif,
                                activeMedia = activeMedia,
                                appRepository = appRepository,
                                iconEngine = iconEngine,
                                onFocus = { bounds -> onFocusTask(task, view, bounds) },
                                onEnterCloseMode = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    closeMode = true
                                },
                                onDismiss = { onDismissTask(task.id) },
                                modifier = Modifier.animateItem(
                                    placementSpec = spring(
                                        dampingRatio = 0.88f,
                                        stiffness = Spring.StiffnessMedium,
                                    ),
                                ),
                            )
                        }
                    }

                    HarmattanGridScrollbar(
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // Bottom Close Mode Action Bar ("Close all" + "Done")
        AnimatedVisibility(
            visible = closeMode && tasks.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(MeeGoColors.AlertCrimson)
                        .clickable {
                            if (!closingAllCascade) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                closingAllCascade = true
                            }
                        }
                        .padding(horizontal = 22.dp, vertical = 9.dp),
                ) {
                    BasicText("Close all", style = MeeGoTypography.NotificationTitle)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(MeeGoColors.CardElevated)
                        .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            closeMode = false
                        }
                        .padding(horizontal = 22.dp, vertical = 9.dp),
                ) {
                    BasicText("Done", style = MeeGoTypography.NotificationTitle)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EdgeToEdgeTaskCard(
    task: OpenAppTask,
    cardIndex: Int,
    closeMode: Boolean,
    closingAllCascade: Boolean,
    screenAspectRatio: Float,
    isMostRecent: Boolean,
    compact: Boolean,
    allowDirectFlick: Boolean,
    snapshot: ImageBitmap?,
    latestNotif: MeeGoNotificationItem?,
    activeMedia: MediaPlaybackState?,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onFocus: (Rect?) -> Unit,
    onEnterCloseMode: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenHeightPx = remember(context) { context.resources.displayMetrics.heightPixels.toFloat() }
    val dismissDistancePx = remember(density) { with(density) { -72.dp.toPx() } }
    val flickThresholdPxPerSec = remember(density) { with(density) { -650.dp.toPx() } }
    val cascadeOffsetPx = remember(density) { with(density) { -80.dp.toPx() } }
    val dismissExitTargetPx = remember(screenHeightPx) { -(screenHeightPx * 0.52f) }

    val dragY = remember(task.id) { Animatable(0f) }
    val cascadeAlpha = remember(task.id) { Animatable(1f) }
    val velocityTracker = remember { VelocityTracker() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val coordsRef = remember { CardCoordsRef() }

    val baseScale by animateFloatAsState(
        targetValue = when {
            closeMode -> 0.96f
            isPressed -> 0.96f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "cardScale",
    )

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
    val cardShape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(screenAspectRatio)
            .onGloballyPositioned { coordsRef.coords = it }
            .graphicsLayer {
                translationY = dragY.value
                val dragScale = (1f + dragY.value / 1100f).coerceIn(0.85f, 1f)
                val s = baseScale * dragScale
                scaleX = s
                scaleY = s
                alpha = ((1f + dragY.value / 340f).coerceIn(0.1f, 1f)) * cascadeAlpha.value
            }
            .then(
                if (allowDirectFlick) {
                    Modifier.pointerInput(task.id, allowDirectFlick) {
                        detectVerticalDragGestures(
                            onDragStart = { velocityTracker.resetTracking() },
                            onDragEnd = {
                                val vy = velocityTracker.calculateVelocity().y
                                val currentY = dragY.value
                                scope.launch {
                                    if (currentY <= dismissDistancePx || (currentY < -20f && vy < flickThresholdPxPerSec)) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        dragY.animateTo(
                                            dismissExitTargetPx,
                                            tween(105, easing = FastOutLinearInEasing),
                                        )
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
            .clip(cardShape)
            .background(Brush.verticalGradient(listOf(tintTop, tintBottom)))
            .border(
                1.dp,
                if (isMostRecent && !closeMode) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.DividerHairline,
                cardShape,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (!closeMode) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        val b = coordsRef.coords?.takeIf { it.isAttached }?.boundsInWindow()
                        val rect = b?.let {
                            Rect(
                                it.left.roundToInt(),
                                it.top.roundToInt(),
                                it.right.roundToInt(),
                                it.bottom.roundToInt(),
                            )
                        }
                        onFocus(rect)
                    }
                },
                onLongClick = onEnterCloseMode,
            ),
    ) {
        if (snapshot != null) {
            // Pure full-bleed live N9 app window snapshot (zero text/scrim clutter in normal mode)
            Image(
                bitmap = snapshot,
                contentDescription = task.appName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Automatic Fallback for FLAG_SECURE / uncaptured apps
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 7.dp else 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = task.appName,
                    style = MeeGoTypography.NotificationTitle.copy(fontSize = if (compact) 10.5.sp else 13.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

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
                                val artImage = remember(art) { art.asImageBitmap() }
                                Image(
                                    bitmap = artImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            BasicText(
                                text = activeMedia.title,
                                style = MeeGoTypography.NotificationTitle.copy(fontSize = 11.5.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(
                                text = if (activeMedia.isPlaying) "Playing · ${activeMedia.artist}" else "Paused",
                                style = MeeGoTypography.CardBody.copy(fontSize = 10.sp),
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
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BasicText(
                                text = latestNotif.title,
                                style = MeeGoTypography.NotificationTitle.copy(fontSize = if (compact) 10.sp else 12.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(
                                text = latestNotif.body,
                                style = MeeGoTypography.NotificationBody.copy(
                                    fontSize = if (compact) 9.5.sp else 11.sp,
                                    color = Color(0xFFD0D0D0),
                                ),
                                maxLines = if (compact) 3 else 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                            latestNotif.pictureBitmap?.let { pic ->
                                val picImage = remember(pic) { pic.asImageBitmap() }
                                Image(
                                    bitmap = picImage,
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
                                precomputedKey = matchingApp?.iconCacheKey.orEmpty(),
                                size = if (compact) 36.dp else 56.dp,
                            )
                        }
                    }
                }

                BasicText(
                    text = task.lastActiveLabel,
                    style = MeeGoTypography.CardBody.copy(fontSize = 10.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Red X Close Badge ONLY in Close Mode (clean N9 multitasking look!)
        if (closeMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MeeGoColors.AlertCrimson)
                    .border(1.dp, MeeGoColors.CanvasPureBlack, CircleShape)
                    .clickable {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        scope.launch {
                            dragY.animateTo(
                                dismissExitTargetPx,
                                tween(105, easing = FastOutLinearInEasing),
                            )
                            onDismiss()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                BasicText("✕", style = MeeGoTypography.BadgeDigit)
            }
        }
    }
}

private class CardCoordsRef(var coords: LayoutCoordinates? = null)
