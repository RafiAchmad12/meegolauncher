package com.meego.launcher.ui.events

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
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
 * - Horizontal swipes NEVER get intercepted by row swipe gestures so 3-pane carousel gliding is 100% fluid.
 * - Notifications sit borderless on #000000 with crisp 1dp hairlines, inline photos, direct-reply,
 *   per-item dismiss on long-press (or subtle top-right "Clear" pill matching real Harmattan).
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
            // Editorial N9 Header: Large Light Day + Muted Full Date + Clear button when notifications exist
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
                                context.startActivity(
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        }
                        if (!accessibilityOverlayEnabled) {
                            BorderlessPromptRow("Enable MeeGo Status Bar Overlay") {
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
                                            .clickable { sendNotificationIntent(context, sys.contentIntent) }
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
                    BorderlessMediaStrip(mediaState)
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
                            val sent = sendNotificationIntent(context, item.contentIntent)
                            if (!sent) appRepository.launchPackage(item.packageName)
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

private fun sendNotificationIntent(context: Context, intent: PendingIntent?): Boolean {
    if (intent == null) return false
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val opts = ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
            intent.send(context, 0, null, null, null, null, opts)
        } else {
            intent.send()
        }
        true
    }.getOrDefault(false)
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
private fun BorderlessMediaStrip(mediaState: MediaPlaybackState) {
    val progress = if (mediaState.durationMs > 0L) {
        (mediaState.positionMs.toFloat() / mediaState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0.35f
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
                    BasicText("♪", style = MeeGoTypography.SectionHeader)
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

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoControlBtn("⏮") { MeeGoNotificationListener.skipPrevious() }
                MonoControlBtn(if (mediaState.isPlaying) "⏸" else "▶", active = true) {
                    MeeGoNotificationListener.toggleMediaPlayPause()
                }
                MonoControlBtn("⏭") { MeeGoNotificationListener.skipNext() }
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
                    .background(MeeGoColors.NokiaMeeGoBlue),
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color(0xFF181818)),
    )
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BorderlessNotificationRow(
    item: MeeGoNotificationItem,
    onLaunch: () -> Unit,
    onDismiss: () -> Unit,
    onReply: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showReplyBox by remember(item.key) { mutableStateOf(false) }
    var showActions by remember(item.key) { mutableStateOf(false) }
    var replyDraft by remember(item.key) { mutableStateOf("") }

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
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (item.canReply) {
                            BasicText(
                                text = if (showReplyBox) "Cancel" else "Reply",
                                style = MeeGoTypography.AppLabel.copy(
                                    fontSize = 11.5.sp,
                                    color = MeeGoColors.NokiaMeeGoBlue,
                                ),
                                modifier = Modifier
                                    .clickable { showReplyBox = !showReplyBox }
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
                                        text = "Write reply...",
                                        style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkMuted),
                                    )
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
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MeeGoColors.NokiaMeeGoBlue),
                            )
                        }
                        BasicText(
                            text = "Send",
                            style = MeeGoTypography.NotificationTitle.copy(color = MeeGoColors.NokiaMeeGoBlue),
                            modifier = Modifier
                                .clickable {
                                    val trimmed = replyDraft.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onReply(trimmed)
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

        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF1A1A1A)),
        )
    }
}
