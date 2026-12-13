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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EventsPane(
    notifications: List<MeeGoNotificationItem>,
    mediaState: MediaPlaybackState?,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    onOpenSettings: () -> Unit,
    onDismissNotification: (String) -> Unit,
    onSendReply: (String, String) -> Unit,
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }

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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header: Light-weight digital clock + date
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                BasicText(
                    text = clockFormat.format(now),
                    style = MeeGoTypography.ClockHero,
                )
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText(
                        text = dateFormat.format(now),
                        style = MeeGoTypography.CardTitle.copy(fontSize = 13.sp),
                    )
                    BasicText(
                        text = "Harmattan Settings ⚙",
                        style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue),
                        modifier = Modifier.clickable(onClick = onOpenSettings),
                    )
                }
            }
        }

        // One-tap permission prompts if not yet enabled on Galaxy A07
        if (!notificationAccessEnabled || !accessibilityOverlayEnabled) {
            item(key = "setup_prompts") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MeeGoColors.SurfaceCard)
                        .border(1.dp, MeeGoColors.AccentBlue, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText("Enable System Integration", style = MeeGoTypography.CardTitle)
                    if (!notificationAccessEnabled) {
                        SetupRow(
                            label = "Allow Notification & Media Access",
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            },
                        )
                    }
                    if (!accessibilityOverlayEnabled) {
                        SetupRow(
                            label = "Enable MeeGo Status Bar & Curtain Overlay",
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }

        // Media Playback Card
        if (mediaState != null) {
            item(key = "media_card") {
                MediaPlaybackCard(mediaState = mediaState)
            }
        }

        // Section Label
        item(key = "feed_label") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText("EVENTS FEED", style = MeeGoTypography.SectionLabel)
                BasicText("Swipe right to dismiss", style = MeeGoTypography.CardBody)
            }
        }

        if (notifications.isEmpty()) {
            item(key = "empty_events") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MeeGoColors.SurfaceCard)
                        .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(14.dp))
                        .padding(28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "No active notifications. Enjoy the silence.",
                        style = MeeGoTypography.CardBody,
                    )
                }
            }
        } else {
            items(items = notifications, key = { it.key }) { item ->
                NotificationFeedCard(
                    item = item,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    onDismiss = { onDismissNotification(item.key) },
                    onReply = { text -> onSendReply(item.key, text) },
                )
            }
        }
    }
}

@Composable
private fun SetupRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1D1D1D))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = MeeGoTypography.CardBody.copy(color = MeeGoColors.TextPrimary))
        BasicText("Open →", style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue))
    }
}

@Composable
private fun MediaPlaybackCard(mediaState: MediaPlaybackState) {
    val progressFraction = if (mediaState.durationMs > 0L) {
        (mediaState.positionMs.toFloat() / mediaState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0.35f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MeeGoColors.SurfaceCard)
            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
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
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(MeeGoColors.BorderCard),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction)
                    .height(3.dp)
                    .background(MeeGoColors.AccentBlue),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaControlButton("⏮") { MeeGoNotificationListener.skipPrevious() }
            Spacer(modifier = Modifier.width(8.dp))
            MediaControlButton(
                symbol = if (mediaState.isPlaying) "⏸" else "▶",
                primary = true,
            ) { MeeGoNotificationListener.toggleMediaPlayPause() }
            Spacer(modifier = Modifier.width(8.dp))
            MediaControlButton("⏭") { MeeGoNotificationListener.skipNext() }
        }
    }
}

@Composable
private fun MediaControlButton(
    symbol: String,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (primary) MeeGoColors.AccentBlue else MeeGoColors.SurfaceCardElevated)
            .border(
                1.dp,
                if (primary) MeeGoColors.AccentBlue else MeeGoColors.BorderCard,
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(symbol, style = MeeGoTypography.AppLabel)
    }
}

@Composable
private fun NotificationFeedCard(
    item: MeeGoNotificationItem,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onDismiss: () -> Unit,
    onReply: (String) -> Unit,
) {
    var dragX by remember(item.key) { mutableFloatStateOf(0f) }
    var showReplyInput by remember(item.key) { mutableStateOf(false) }
    var replyDraft by remember(item.key) { mutableStateOf("") }

    val matchingApp = remember(item.packageName) {
        appRepository.apps.value.firstOrNull { it.packageName == item.packageName }
    }
    val activityInfo = remember(matchingApp?.id) {
        matchingApp?.let { appRepository.getActivityInfo(it.id) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragX
                alpha = (1f - (dragX / 450f)).coerceIn(0.2f, 1f)
            }
            .pointerInput(item.key) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragX > 220f) {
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
                            dragX = next
                        }
                    },
                )
            }
            .clip(RoundedCornerShape(14.dp))
            .background(MeeGoColors.SurfaceCard)
            .border(
                1.dp,
                if (item.isUnread) MeeGoColors.AccentBlue else MeeGoColors.BorderCard,
                RoundedCornerShape(14.dp),
            )
            .clickable {
                val sent = runCatching {
                    item.contentIntent?.send()
                    item.contentIntent != null
                }.getOrDefault(false)
                if (!sent) appRepository.launchPackage(item.packageName)
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            SquircleAppIcon(
                activityInfo = activityInfo,
                versionCode = matchingApp?.versionCode ?: 1L,
                iconEngine = iconEngine,
                size = 38.dp,
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = item.title,
                        style = MeeGoTypography.CardTitle.copy(fontSize = 13.sp),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicText(item.timeLabel, style = MeeGoTypography.CardBody)
                }
                if (item.body.isNotBlank()) {
                    BasicText(
                        text = item.body,
                        style = MeeGoTypography.CardBody,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                item.replies.forEach { reply ->
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x330072C6))
                            .border(1.dp, MeeGoColors.AccentBlue, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        BasicText("You: $reply", style = MeeGoTypography.CardBody.copy(color = Color.White))
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.canReply) {
                SmallPillButton("Reply") { showReplyInput = !showReplyInput }
                Spacer(modifier = Modifier.width(8.dp))
            }
            SmallPillButton("Dismiss", subtle = true) { onDismiss() }
        }

        if (showReplyInput) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF090909))
                        .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    if (replyDraft.isEmpty()) {
                        BasicText("Direct reply...", style = MeeGoTypography.CardBody)
                    }
                    BasicTextField(
                        value = replyDraft,
                        onValueChange = { replyDraft = it },
                        singleLine = true,
                        textStyle = MeeGoTypography.CardBody.copy(color = MeeGoColors.TextPrimary),
                        cursorBrush = SolidColor(MeeGoColors.AccentBlue),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeeGoColors.AccentBlue)
                        .clickable {
                            val trimmed = replyDraft.trim()
                            if (trimmed.isNotEmpty()) {
                                onReply(trimmed)
                                replyDraft = ""
                                showReplyInput = false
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

@Composable
private fun SmallPillButton(
    label: String,
    subtle: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MeeGoColors.SurfaceCardElevated)
            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(
                color = if (subtle) MeeGoColors.TextSecondary else MeeGoColors.TextPrimary,
            ),
        )
    }
}
