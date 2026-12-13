package com.meego.launcher.ui.events

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pane 0: True Nokia N9 Events View.
 * Clean borderless list rows on #000000 separated by 1px hairlines,
 * real app squircle icons, sender avatars, and attached notification images.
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
    val dayFormat = remember { SimpleDateFormat("EEEE", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("d MMMM yyyy", Locale.getDefault()) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(15_000L)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 20.dp),
    ) {
        // N9 Header: Day + Full Date on left, Clock on right
        item(key = "n9_events_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSettings)
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    BasicText(
                        text = dayFormat.format(now),
                        style = MeeGoTypography.PaneTitle.copy(fontSize = 28.sp, lineHeight = 32.sp),
                    )
                    BasicText(
                        text = dateFormat.format(now),
                        style = MeeGoTypography.CardBody.copy(fontSize = 13.sp),
                    )
                }
                BasicText(
                    text = timeFormat.format(now),
                    style = MeeGoTypography.PaneTitle.copy(
                        fontSize = 28.sp,
                        color = MeeGoColors.TextSecondary,
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF1F1F1F)),
            )
        }

        // Minimal setup prompts only if system services aren't connected yet
        if (!notificationAccessEnabled || !accessibilityOverlayEnabled) {
            item(key = "setup_rows") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!notificationAccessEnabled) {
                        MinimalPromptRow("Enable Notification & Media Access") {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                    }
                    if (!accessibilityOverlayEnabled) {
                        MinimalPromptRow("Enable MeeGo Status Bar Overlay") {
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

        // Notifications Section Header (matches Nokia N9 "Notifications" + "Clear" button)
        item(key = "notif_section_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Notifications",
                    style = MeeGoTypography.CardBody.copy(fontSize = 13.sp, color = Color(0xFF888888)),
                )
                if (notifications.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1E1E1E))
                            .border(1.dp, Color(0xFF333333), RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearAll)
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            text = "Clear",
                            style = MeeGoTypography.AppLabel.copy(fontSize = 11.5.sp),
                        )
                    }
                }
            }
        }

        if (notifications.isEmpty()) {
            item(key = "empty_events") {
                BasicText(
                    text = "No new notifications",
                    style = MeeGoTypography.CardBody.copy(color = Color(0xFF555555)),
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
        } else {
            items(items = notifications, key = { it.key }) { item ->
                NotificationRow(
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
        }

        // Media Feed Section (if active media player exists)
        if (mediaState != null) {
            item(key = "feed_media_header") {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF1F1F1F)),
                )
                BasicText(
                    text = "Now Playing",
                    style = MeeGoTypography.CardBody.copy(fontSize = 13.sp, color = Color(0xFF888888)),
                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                )
            }
            item(key = "media_strip") {
                MinimalMediaRow(mediaState)
            }
        }
    }
}

@Composable
private fun MinimalPromptRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF121212))
            .border(1.dp, MeeGoColors.AccentBlue, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = MeeGoTypography.CardBody.copy(color = MeeGoColors.TextPrimary))
        BasicText("Open →", style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue))
    }
}

@Composable
private fun NotificationRow(
    item: MeeGoNotificationItem,
    onLaunch: () -> Unit,
    onDismiss: () -> Unit,
    onReply: (String) -> Unit,
) {
    var dragX by remember(item.key) { mutableFloatStateOf(0f) }
    var showReplyBox by remember(item.key) { mutableStateOf(false) }
    var replyDraft by remember(item.key) { mutableStateOf("") }
    val velocityTracker = remember { VelocityTracker() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragX
                alpha = (1f - (dragX / 420f)).coerceIn(0.2f, 1f)
            }
            .pointerInput(item.key) {
                detectHorizontalDragGestures(
                    onDragStart = { velocityTracker.resetTracking() },
                    onDragEnd = {
                        val vx = velocityTracker.calculateVelocity().x
                        if (dragX > 180f || (dragX > 65f && vx > 700f)) {
                            onDismiss()
                        } else {
                            dragX = 0f
                        }
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        val next = (dragX + dragAmount).coerceAtLeast(0f)
                        if (next > 8f) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            dragX = next
                        }
                    },
                )
            }
            .clickable(onClick = onLaunch)
            .padding(vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Left Icon: Sender Avatar with small squircle badge, OR App Squircle Icon
            Box(modifier = Modifier.size(42.dp)) {
                val primaryBmp = item.avatarBitmap ?: item.appIconBitmap
                if (primaryBmp != null) {
                    Image(
                        bitmap = primaryBmp.asImageBitmap(),
                        contentDescription = item.appName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1E1E1E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = item.appName.take(1).uppercase(),
                            style = MeeGoTypography.CardTitle,
                        )
                    }
                }

                // If showing contact avatar, overlay small app squircle badge in bottom-right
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

            // Notification Content
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.title,
                        style = MeeGoTypography.CardTitle.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicText(
                        text = item.appName,
                        style = MeeGoTypography.CardBody.copy(fontSize = 11.sp, color = Color(0xFF6E6E6E)),
                    )
                }

                if (item.body.isNotBlank()) {
                    BasicText(
                        text = item.body,
                        style = MeeGoTypography.CardBody.copy(
                            fontSize = 13.sp,
                            color = Color(0xFFD0D0D0),
                        ),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Attached picture sent in notification (BigPictureStyle)
                item.pictureBitmap?.let { pic ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Image(
                        bitmap = pic.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                }

                // Sent inline replies
                item.replies.forEach { reply ->
                    BasicText(
                        text = "You: $reply",
                        style = MeeGoTypography.CardBody.copy(color = MeeGoColors.AccentBlue),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.timeLabel,
                        style = MeeGoTypography.CardBody.copy(fontSize = 11.sp, color = Color(0xFF707070)),
                    )
                    if (item.canReply) {
                        BasicText(
                            text = if (showReplyBox) "Cancel" else "Reply",
                            style = MeeGoTypography.AppLabel.copy(
                                fontSize = 11.sp,
                                color = MeeGoColors.AccentBlue,
                            ),
                            modifier = Modifier
                                .clickable { showReplyBox = !showReplyBox }
                                .padding(horizontal = 4.dp),
                        )
                    }
                }

                if (showReplyBox) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(Color(0xFF141414), RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            if (replyDraft.isEmpty()) {
                                BasicText("Write reply...", style = MeeGoTypography.CardBody)
                            }
                            BasicTextField(
                                value = replyDraft,
                                onValueChange = { replyDraft = it },
                                singleLine = true,
                                textStyle = MeeGoTypography.CardBody.copy(color = Color.White),
                                cursorBrush = SolidColor(MeeGoColors.AccentBlue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        BasicText(
                            text = "Send",
                            style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue),
                            modifier = Modifier
                                .clickable {
                                    val t = replyDraft.trim()
                                    if (t.isNotEmpty()) {
                                        onReply(t)
                                        replyDraft = ""
                                        showReplyBox = false
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF171717)),
        )
    }
}

@Composable
private fun MinimalMediaRow(mediaState: MediaPlaybackState) {
    val progress = if (mediaState.durationMs > 0L) {
        (mediaState.positionMs.toFloat() / mediaState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0.35f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val art = mediaState.albumArt
            if (art != null) {
                Image(
                    bitmap = art.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeeGoColors.AccentBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("♪", style = MeeGoTypography.PaneTitle)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = mediaState.title,
                    style = MeeGoTypography.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (mediaState.artist.isNotBlank()) {
                    BasicText(
                        text = mediaState.artist,
                        style = MeeGoTypography.CardBody,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MediaGlyph("⏮") { MeeGoNotificationListener.skipPrevious() }
                MediaGlyph(if (mediaState.isPlaying) "⏸" else "▶", primary = true) {
                    MeeGoNotificationListener.toggleMediaPlayPause()
                }
                MediaGlyph("⏭") { MeeGoNotificationListener.skipNext() }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color(0xFF1F1F1F)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .background(MeeGoColors.AccentBlue),
            )
        }
    }
}

@Composable
private fun MediaGlyph(symbol: String, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (primary) MeeGoColors.AccentBlue else Color(0xFF1A1A1A))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(symbol, style = MeeGoTypography.AppLabel)
    }
}
