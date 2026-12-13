package com.meego.launcher.ui.events

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.engine.IntentLauncher
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.components.HarmattanListScrollbar
import com.meego.launcher.ui.components.SquircleShape
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * View 1: Authentic Borderless Editorial Nokia N9 Events Feed (Walkthrough 04:12–04:30).
 * - Horizontal swipes NEVER get intercepted by row gestures so 3-pane carousel gliding is 100% fluid.
 * - Live-ticking, scrubbable media strip with crisp monochrome Canvas vectors (zero Samsung emojis).
 * - Real interactive notification action buttons (Mark as read, Archive, etc.) + inline direct-reply.
 */
@Composable
fun EventsPane(
    notifications: List<MeeGoNotificationItem>,
    mediaState: MediaPlaybackState?,
    appRepository: AppRepository,
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    onOpenSettings: () -> Unit,
    onDismissNotification: (String) -> Unit,
    onClearAll: () -> Unit,
    onSendReply: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var now by remember { mutableStateOf(Date()) }
    var ongoingExpanded by remember { mutableStateOf(false) }
    val dayFormat = remember { SimpleDateFormat("EEEE", Locale.getDefault()) }
    val fullDateFormat = remember { SimpleDateFormat("d MMMM yyyy", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(30_000L)
        }
    }

    val ongoingNotifications = remember(notifications) { notifications.filter { it.isOngoing } }
    val realNotifications = remember(notifications) { notifications.filterNot { it.isOngoing } }
    val listState = rememberLazyListState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        ) {
            // Editorial N9 Header: Large Light Day + Muted Full Date + Clear button
            item(key = "events_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenSettings),
                    ) {
                        BasicText(
                            text = dayFormat.format(now),
                            style = MeeGoTypography.SectionHeader.copy(
                                fontSize = 28.sp,
                                lineHeight = 32.sp,
                            ),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicText(
                            text = fullDateFormat.format(now),
                            style = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkSecondary),
                        )
                    }
                    if (realNotifications.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(MeeGoColors.CardElevated)
                                .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onClearAll()
                                }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            BasicText("Clear", style = MeeGoTypography.AppLabel)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF1F1F1F)),
                )
            }

            if (!notificationAccessEnabled || !accessibilityOverlayEnabled) {
                item(key = "setup_prompts") {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!notificationAccessEnabled) {
                            BorderlessPromptRow("Enable Notification & Media Access") {
                                IntentLauncher.startActivitySafely(
                                    context,
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                                )
                            }
                        }
                        if (!accessibilityOverlayEnabled) {
                            BorderlessPromptRow("Enable MeeGo Status Bar Overlay") {
                                IntentLauncher.startActivitySafely(
                                    context,
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible borderless single-line System Status Strip (Charging, USB, DND)
            if (ongoingNotifications.isNotEmpty()) {
                item(key = "ongoing_strip") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { ongoingExpanded = !ongoingExpanded }
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val summary = remember(ongoingNotifications) {
                                ongoingNotifications.joinToString(" · ") { it.title }
                            }
                            BasicText(
                                text = "System (${ongoingNotifications.size}) · $summary",
                                style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            BasicText(
                                text = if (ongoingExpanded) "▴" else "▾",
                                style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkMuted),
                            )
                        }

                        AnimatedVisibility(visible = ongoingExpanded) {
                            Column(
                                modifier = Modifier.padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ongoingNotifications.forEach { sys ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { IntentLauncher.sendNotificationIntent(context, sys.contentIntent) }
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        BasicText(
                                            text = sys.title,
                                            style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.InkSecondary),
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BasicText(sys.timeLabel, style = MeeGoTypography.CardBody)
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color(0xFF181818)),
                    )
                }
            }

            if (mediaState != null) {
                item(key = "media_strip") {
                    BorderlessMediaStrip(
                        mediaState = mediaState,
                        onOpenPlayer = { appRepository.launchPackage(mediaState.packageName) },
                        onStopAndDismiss = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            MeeGoNotificationListener.dismissCurrentMedia()
                        },
                    )
                }
            }

            if (realNotifications.isEmpty()) {
                item(key = "empty_events") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 44.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "No new notifications",
                            style = MeeGoTypography.SectionHeader.copy(
                                fontSize = 18.sp,
                                color = MeeGoColors.InkMuted,
                            ),
                        )
                    }
                }
            } else {
                items(items = realNotifications, key = { it.key }) { item ->
                    BorderlessNotificationRow(
                        item = item,
                        onLaunch = {
                            if (!item.isOngoing) {
                                onDismissNotification(item.key)
                            }
                            val sent = IntentLauncher.sendNotificationIntent(context, item.contentIntent)
                            if (!sent) appRepository.launchPackage(item.packageName)
                        },
                        onActionClick = { actionIntent ->
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            IntentLauncher.sendNotificationIntent(context, actionIntent)
                        },
                        onDismiss = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDismissNotification(item.key)
                        },
                        onReply = { text -> onSendReply(item.key, text) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        HarmattanListScrollbar(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun BorderlessPromptRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = MeeGoTypography.AppLabel)
        BasicText("Open →", style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.NokiaMeeGoBlue))
    }
}

@Composable
private fun BorderlessMediaStrip(
    mediaState: MediaPlaybackState,
    onOpenPlayer: () -> Unit,
    onStopAndDismiss: () -> Unit,
) {
    val view = LocalView.current
    var livePositionMs by remember(mediaState) { mutableLongStateOf(mediaState.positionMs) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    // Real-time 500ms playback interpolation while playing so progress bar ticks smoothly
    LaunchedEffect(
        mediaState.isPlaying,
        mediaState.positionMs,
        mediaState.durationMs,
        mediaState.lastPositionUpdateElapsedMs,
        mediaState.playbackSpeed,
    ) {
        fun computePosition(): Long {
            val base = mediaState.positionMs.coerceAtLeast(0L)
            val est = if (mediaState.isPlaying && mediaState.lastPositionUpdateElapsedMs > 0L) {
                val deltaMs = (SystemClock.elapsedRealtime() - mediaState.lastPositionUpdateElapsedMs)
                    .coerceAtLeast(0L)
                base + (deltaMs * mediaState.playbackSpeed).toLong()
            } else {
                base
            }
            return if (mediaState.durationMs > 0L) est.coerceIn(0L, mediaState.durationMs) else est
        }

        livePositionMs = computePosition()
        while (mediaState.isPlaying) {
            delay(500L)
            livePositionMs = computePosition()
        }
    }

    val progress = if (mediaState.durationMs > 0L) {
        (livePositionMs.toFloat() / mediaState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenPlayer),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val art = mediaState.albumArt
                if (art != null) {
                    val artImage = remember(art) { art.asImageBitmap() }
                    Image(
                        bitmap = artImage,
                        contentDescription = mediaState.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(SquircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(SquircleShape)
                            .background(MeeGoColors.NokiaMeeGoBlue),
                        contentAlignment = Alignment.Center,
                    ) {
                        MusicNoteVector(modifier = Modifier.size(20.dp))
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = mediaState.title,
                        style = MeeGoTypography.NotificationTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (mediaState.artist.isNotBlank()) {
                        BasicText(
                            text = mediaState.artist,
                            style = MeeGoTypography.NotificationBody,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MediaVectorButton(
                    active = false,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        MeeGoNotificationListener.skipPrevious()
                    },
                ) {
                    MediaSkipVector(isNext = false, modifier = Modifier.size(13.dp))
                }
                MediaVectorButton(
                    active = true,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        MeeGoNotificationListener.toggleMediaPlayPause()
                    },
                ) {
                    if (mediaState.isPlaying) {
                        MediaPauseVector(modifier = Modifier.size(13.dp))
                    } else {
                        MediaPlayVector(modifier = Modifier.size(13.dp))
                    }
                }
                MediaVectorButton(
                    active = false,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        MeeGoNotificationListener.skipNext()
                    },
                ) {
                    MediaSkipVector(isNext = true, modifier = Modifier.size(13.dp))
                }
                MediaVectorButton(
                    active = false,
                    onClick = onStopAndDismiss,
                ) {
                    MediaCloseVector(modifier = Modifier.size(11.dp))
                }
            }
        }

        if (mediaState.durationMs > 0L) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .pointerInput(mediaState.durationMs) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / barWidthPx).coerceIn(0f, 1f)
                                val target = (frac * mediaState.durationMs).toLong()
                                livePositionMs = target
                                MeeGoNotificationListener.seekTo(target)
                            }
                        }
                        .pointerInput(mediaState.durationMs) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val frac = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                                val target = (frac * mediaState.durationMs).toLong()
                                livePositionMs = target
                                MeeGoNotificationListener.seekTo(target)
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0xFF242424)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(3.dp)
                                .background(MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(99.dp)),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = formatMediaTime(livePositionMs),
                        style = MeeGoTypography.CardBody.copy(fontSize = 10.5.sp, color = MeeGoColors.InkMuted),
                    )
                    BasicText(
                        text = formatMediaTime(mediaState.durationMs),
                        style = MeeGoTypography.CardBody.copy(fontSize = 10.5.sp, color = MeeGoColors.InkMuted),
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color(0xFF181818)),
    )
}

private fun formatMediaTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

@Composable
private fun MediaVectorButton(
    active: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.CardElevated)
            .border(
                1.dp,
                if (active) MeeGoColors.MeeGoCyanGlow.copy(alpha = 0.45f) else MeeGoColors.DividerHairline,
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
private fun MediaPlayVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.12f)
            lineTo(size.width * 0.88f, size.height * 0.50f)
            lineTo(size.width * 0.22f, size.height * 0.88f)
            close()
        }
        drawPath(path, color = MeeGoColors.InkPrimary)
    }
}

@Composable
private fun MediaPauseVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val barW = size.width * 0.24f
        val barH = size.height * 0.72f
        val top = (size.height - barH) / 2f
        drawRect(color = MeeGoColors.InkPrimary, topLeft = Offset(size.width * 0.20f, top), size = Size(barW, barH))
        drawRect(color = MeeGoColors.InkPrimary, topLeft = Offset(size.width * 0.56f, top), size = Size(barW, barH))
    }
}

@Composable
private fun MediaSkipVector(isNext: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val barW = size.width * 0.14f
        val h = size.height * 0.70f
        val top = (size.height - h) / 2f
        if (isNext) {
            val tri = Path().apply {
                moveTo(size.width * 0.14f, top)
                lineTo(size.width * 0.68f, size.height * 0.5f)
                lineTo(size.width * 0.14f, top + h)
                close()
            }
            drawPath(tri, color = MeeGoColors.InkPrimary)
            drawRect(color = MeeGoColors.InkPrimary, topLeft = Offset(size.width * 0.74f, top), size = Size(barW, h))
        } else {
            drawRect(color = MeeGoColors.InkPrimary, topLeft = Offset(size.width * 0.12f, top), size = Size(barW, h))
            val tri = Path().apply {
                moveTo(size.width * 0.86f, top)
                lineTo(size.width * 0.32f, size.height * 0.5f)
                lineTo(size.width * 0.86f, top + h)
                close()
            }
            drawPath(tri, color = MeeGoColors.InkPrimary)
        }
    }
}

@Composable
private fun MediaCloseVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val pad = size.minDimension * 0.16f
        val strokeW = 1.8.dp.toPx()
        drawLine(
            color = MeeGoColors.InkSecondary,
            start = Offset(pad, pad),
            end = Offset(size.width - pad, size.height - pad),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = MeeGoColors.InkSecondary,
            start = Offset(size.width - pad, pad),
            end = Offset(pad, size.height - pad),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun MusicNoteVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        val path = Path().apply {
            moveTo(size.width * 0.38f, size.height * 0.74f)
            lineTo(size.width * 0.38f, size.height * 0.22f)
            lineTo(size.width * 0.82f, size.height * 0.14f)
            lineTo(size.width * 0.82f, size.height * 0.64f)
        }
        drawPath(path, color = MeeGoColors.InkPrimary, style = stroke)
        drawCircle(
            color = MeeGoColors.InkPrimary,
            radius = size.width * 0.13f,
            center = Offset(size.width * 0.28f, size.height * 0.76f),
        )
        drawCircle(
            color = MeeGoColors.InkPrimary,
            radius = size.width * 0.13f,
            center = Offset(size.width * 0.72f, size.height * 0.66f),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun BorderlessNotificationRow(
    item: MeeGoNotificationItem,
    onLaunch: () -> Unit,
    onActionClick: (android.app.PendingIntent) -> Unit,
    onDismiss: () -> Unit,
    onReply: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showReplyBox by remember(item.key) { mutableStateOf(item.isUrgentPrompt && item.canReply) }
    var showActions by remember(item.key) { mutableStateOf(false) }
    var replyDraft by remember(item.key) { mutableStateOf("") }
    var userOpenedReply by remember(item.key) { mutableStateOf(false) }
    val replyFocusRequester = remember(item.key) { FocusRequester() }

    LaunchedEffect(item.canReply, item.isUrgentPrompt) {
        if (item.canReply && item.isUrgentPrompt) {
            showReplyBox = true
        }
    }

    LaunchedEffect(showReplyBox, userOpenedReply) {
        if (showReplyBox && userOpenedReply) {
            replyFocusRequester.requestFocus()
        }
    }

    fun submitReply() {
        val trimmed = replyDraft.trim()
        if (trimmed.isNotEmpty()) {
            onReply(trimmed)
            replyDraft = ""
            showReplyBox = false
        }
    }

    val primaryBmp = item.avatarBitmap ?: item.appIconBitmap
    val primaryImage = remember(primaryBmp) { primaryBmp?.asImageBitmap() }
    val badgeImage = remember(item.avatarBitmap, item.appIconBitmap) {
        if (item.avatarBitmap != null) item.appIconBitmap?.asImageBitmap() else null
    }
    val pictureImage = remember(item.pictureBitmap) { item.pictureBitmap?.asImageBitmap() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MeeGoColors.CanvasPureBlack)
            .combinedClickable(
                onClick = onLaunch,
                onLongClick = { showActions = !showActions },
            )
            .padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.size(44.dp)) {
                if (primaryImage != null) {
                    Image(
                        bitmap = primaryImage,
                        contentDescription = item.appName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(SquircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(SquircleShape)
                            .background(MeeGoColors.CardElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = item.appName.take(1).uppercase(),
                            style = MeeGoTypography.NotificationTitle,
                        )
                    }
                }
                if (badgeImage != null) {
                    Image(
                        bitmap = badgeImage,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.BottomEnd),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.title,
                        style = MeeGoTypography.NotificationTitle.copy(fontSize = 15.sp),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicText(
                        text = item.timeLabel,
                        style = MeeGoTypography.CardBody.copy(color = Color(0xFF7A7A7A)),
                    )
                }

                if (item.body.isNotBlank()) {
                    BasicText(
                        text = item.body,
                        style = MeeGoTypography.NotificationBody.copy(
                            fontSize = 13.5.sp,
                            color = Color(0xFFD2D2D2),
                        ),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (pictureImage != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Image(
                        bitmap = pictureImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 165.dp)
                            .clip(RoundedCornerShape(6.dp)),
                    )
                }

                if (item.progressMax > 0 && item.progress >= 0) {
                    val progFrac = (item.progress.toFloat() / item.progressMax.toFloat()).coerceIn(0f, 1f)
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0xFF222222)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progFrac)
                                .height(2.5.dp)
                                .background(MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(99.dp)),
                        )
                    }
                }

                item.replies.forEach { reply ->
                    BasicText(
                        text = "You: $reply",
                        style = MeeGoTypography.CardBody.copy(color = MeeGoColors.MeeGoCyanGlow),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.appName,
                        style = MeeGoTypography.CardBody.copy(fontSize = 11.sp, color = MeeGoColors.InkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (item.canReply) {
                            BasicText(
                                text = if (showReplyBox) "Cancel" else item.replyLabel,
                                style = MeeGoTypography.AppLabel.copy(
                                    fontSize = 11.5.sp,
                                    color = MeeGoColors.NokiaMeeGoBlue,
                                ),
                                modifier = Modifier
                                    .clickable {
                                        val next = !showReplyBox
                                        showReplyBox = next
                                        userOpenedReply = next
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        item.actions.forEach { action ->
                            BasicText(
                                text = action.title,
                                style = MeeGoTypography.AppLabel.copy(
                                    fontSize = 11.5.sp,
                                    color = MeeGoColors.MeeGoCyanGlow,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clickable { onActionClick(action.actionIntent) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        if (showActions) {
                            BasicText(
                                text = "Remove",
                                style = MeeGoTypography.AppLabel.copy(
                                    fontSize = 11.5.sp,
                                    color = MeeGoColors.AlertCrimson,
                                ),
                                modifier = Modifier
                                    .clickable(onClick = onDismiss)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                if (showReplyBox) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Box(modifier = Modifier.padding(vertical = 6.dp)) {
                                if (replyDraft.isEmpty()) {
                                    BasicText(
                                        text = if (item.replyLabel.equals("Reply", ignoreCase = true)) {
                                            "Write reply..."
                                        } else {
                                            item.replyLabel
                                        },
                                        style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkMuted),
                                    )
                                }
                                BasicTextField(
                                    value = replyDraft,
                                    onValueChange = { replyDraft = it },
                                    singleLine = true,
                                    textStyle = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkPrimary),
                                    cursorBrush = SolidColor(MeeGoColors.NokiaMeeGoBlue),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { submitReply() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(replyFocusRequester),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MeeGoColors.NokiaMeeGoBlue),
                            )
                        }
                        BasicText(
                            text = "Send",
                            style = MeeGoTypography.NotificationTitle.copy(color = MeeGoColors.NokiaMeeGoBlue),
                            modifier = Modifier
                                .clickable { submitReply() }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF1A1A1A)),
        )
    }
}
