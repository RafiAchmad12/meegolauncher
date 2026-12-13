package com.meego.launcher.ui.events

import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.components.SquircleShape
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * View 1: Events (Left Pane) matching Design Bible Section 5.3.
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
    var now by remember { mutableStateOf(Date()) }
    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, d MMM", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(15_000L)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header Area: 56.sp Light clock + day & date
        item(key = "events_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSettings)
                    .padding(bottom = 6.dp),
            ) {
                BasicText(
                    text = clockFormat.format(now),
                    style = MeeGoTypography.ClockHero,
                )
                Spacer(modifier = Modifier.height(2.dp))
                BasicText(
                    text = dateFormat.format(now),
                    style = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkSecondary),
                )
            }
        }

        if (!notificationAccessEnabled || !accessibilityOverlayEnabled) {
            item(key = "setup_prompts") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!notificationAccessEnabled) {
                        SetupPromptCard("Enable Notification & Media Access") {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                    }
                    if (!accessibilityOverlayEnabled) {
                        SetupPromptCard("Enable MeeGo Status Bar & Curtain") {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Conditional Media Controller Card (48.dp album art squircle)
        if (mediaState != null) {
            item(key = "media_card") {
                MediaControllerCard(mediaState)
            }
        }

        // Chronological Notification Feed
        if (notifications.isEmpty()) {
            item(key = "empty_events") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "No new events",
                        style = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkMuted),
                    )
                }
            }
        } else {
            items(items = notifications, key = { it.key }) { item ->
                NotificationCard(
                    item = item,
                    onLaunch = {
                        val sent = runCatching {
                            item.contentIntent?.send()
                            item.contentIntent != null
                        }.getOrDefault(false)
                        if (!sent) appRepository.launchPackage(item.packageName)
                    },
                    onDismiss = { onDismissNotification(item.key) },
                    onReply = { text -> onSendReply(item.key, text) },
                )
            }

            // Minimal #1F1F1F "Clear" pill button at the bottom of the feed (Section 5.3)
            item(key = "clear_all_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(MeeGoColors.CardElevated)
                            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                            .clickable(onClick = onClearAll)
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    ) {
                        BasicText("Clear", style = MeeGoTypography.AppLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupPromptCard(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MeeGoColors.CardDarkSurface)
            .border(1.dp, MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = MeeGoTypography.AppLabel)
        BasicText("Open →", style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.NokiaMeeGoBlue))
    }
}

@Composable
private fun MediaControllerCard(mediaState: MediaPlaybackState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MeeGoColors.CardDarkSurface)
            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val art = mediaState.albumArt
        if (art != null) {
            Image(
                bitmap = art.asImageBitmap(),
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
                BasicText("♪", style = MeeGoTypography.ViewHeaderTitle)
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
                    style = MeeGoTypography.NotificationBody.copy(fontSize = 13.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MonoControlBtn("⏮") { MeeGoNotificationListener.skipPrevious() }
            MonoControlBtn(if (mediaState.isPlaying) "⏸" else "▶", active = true) {
                MeeGoNotificationListener.toggleMediaPlayPause()
            }
            MonoControlBtn("⏭") { MeeGoNotificationListener.skipNext() }
        }
    }
}

@Composable
private fun MonoControlBtn(symbol: String, active: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (active) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.CardElevated)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(symbol, style = MeeGoTypography.AppLabel)
    }
}

@Composable
private fun NotificationCard(
    item: MeeGoNotificationItem,
    onLaunch: () -> Unit,
    onDismiss: () -> Unit,
    onReply: (String) -> Unit,
) {
    val view = LocalView.current
    var dragX by remember(item.key) { mutableFloatStateOf(0f) }
    var showReplyBox by remember(item.key) { mutableStateOf(false) }
    var replyDraft by remember(item.key) { mutableStateOf("") }
    val velocityTracker = remember { VelocityTracker() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragX
                alpha = (1f - (kotlin.math.abs(dragX) / 420f)).coerceIn(0.2f, 1f)
            }
            .pointerInput(item.key) {
                detectHorizontalDragGestures(
                    onDragStart = { velocityTracker.resetTracking() },
                    onDragEnd = {
                        val vx = velocityTracker.calculateVelocity().x
                        if (kotlin.math.abs(dragX) > 180f ||
                            (kotlin.math.abs(dragX) > 65f && kotlin.math.abs(vx) > 700f)
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDismiss()
                        } else {
                            dragX = 0f
                        }
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        val next = dragX + dragAmount
                        if (kotlin.math.abs(next) > 10f) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            dragX = next
                        }
                    },
                )
            }
            .clip(RoundedCornerShape(14.dp))
            .background(MeeGoColors.CardDarkSurface)
            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onLaunch)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Left: 40.dp App Squircle or Sender Avatar + App Badge
            Box(modifier = Modifier.size(42.dp)) {
                val primaryBmp = item.avatarBitmap ?: item.appIconBitmap
                if (primaryBmp != null) {
                    Image(
                        bitmap = primaryBmp.asImageBitmap(),
                        contentDescription = item.appName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(SquircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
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
                if (item.avatarBitmap != null && item.appIconBitmap != null) {
                    Image(
                        bitmap = item.appIconBitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .align(Alignment.BottomEnd),
                    )
                }
            }

            // Center: Bold 15.sp title + Regular 14.sp #999999 2-line preview
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.title,
                        style = MeeGoTypography.NotificationTitle,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicText(
                        text = item.timeLabel,
                        style = MeeGoTypography.CardBody,
                    )
                }
                if (item.body.isNotBlank()) {
                    BasicText(
                        text = item.body,
                        style = MeeGoTypography.NotificationBody,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        // Attached Picture (EXTRA_PICTURE)
        item.pictureBitmap?.let { pic ->
            Image(
                bitmap = pic.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 150.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
        }

        item.replies.forEach { reply ->
            BasicText(
                text = "You: $reply",
                style = MeeGoTypography.CardBody.copy(color = MeeGoColors.MeeGoCyanGlow),
            )
        }

        if (item.canReply) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                BasicText(
                    text = if (showReplyBox) "Cancel" else "Reply",
                    style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.NokiaMeeGoBlue),
                    modifier = Modifier
                        .clickable { showReplyBox = !showReplyBox }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        if (showReplyBox) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeeGoColors.CanvasPureBlack)
                        .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    if (replyDraft.isEmpty()) {
                        BasicText("Direct reply...", style = MeeGoTypography.CardBody)
                    }
                    BasicTextField(
                        value = replyDraft,
                        onValueChange = { replyDraft = it },
                        singleLine = true,
                        textStyle = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkPrimary),
                        cursorBrush = SolidColor(MeeGoColors.NokiaMeeGoBlue),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeeGoColors.NokiaMeeGoBlue)
                        .clickable {
                            val trimmed = replyDraft.trim()
                            if (trimmed.isNotEmpty()) {
                                onReply(trimmed)
                                replyDraft = ""
                                showReplyBox = false
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicText("Send", style = MeeGoTypography.AppLabel)
                }
            }
        }
    }
}
