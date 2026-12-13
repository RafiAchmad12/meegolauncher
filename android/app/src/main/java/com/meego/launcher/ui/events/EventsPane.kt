package com.meego.launcher.ui.events

import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
 * View 1: Events (Left Pane) — Directive Task 5:
 * - No giant duplicate clock; starts cleanly with "Today, [Day] [Date]".
 * - Ongoing system notifications collapsed into a single-line toggleable strip.
 * - Real notifications use 12dp corner radius, #121212 fill, 1dp #262626 hairline border,
 *   and SwipeToDismissBox horizontal swipe-to-dismiss.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val dateFormat = remember { SimpleDateFormat("EEEE d MMM", Locale.getDefault()) }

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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        // Section Header: "Today, Sunday 13 Dec" (22.sp Light #FFFFFF)
        item(key = "events_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSettings)
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Today, ${dateFormat.format(now)}",
                    style = MeeGoTypography.SectionHeader,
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
                        SetupPromptCard("Enable MeeGo Status Bar Overlay") {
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

        // Collapsible single-line strip for FLAG_ONGOING_EVENT system noise (Charging, USB, DND)
        if (ongoingNotifications.isNotEmpty()) {
            item(key = "ongoing_strip") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MeeGoColors.CardDarkSurface)
                        .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(12.dp))
                        .clickable { ongoingExpanded = !ongoingExpanded }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val summary = ongoingNotifications.joinToString(" · ") { it.title }
                        BasicText(
                            text = "System (${ongoingNotifications.size}) · $summary",
                            style = MeeGoTypography.CardBody,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicText(
                            text = if (ongoingExpanded) "▲" else "▼",
                            style = MeeGoTypography.CardBody.copy(fontSize = 10.sp),
                        )
                    }

                    AnimatedVisibility(visible = ongoingExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ongoingNotifications.forEach { sys ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            runCatching { sys.contentIntent?.send() }
                                        }
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    BasicText(
                                        text = sys.title,
                                        style = MeeGoTypography.AppLabel,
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
            }
        }

        // Conditional Media Controller Card
        if (mediaState != null) {
            item(key = "media_card") {
                MediaControllerCard(mediaState)
            }
        }

        // Real Notifications Feed
        if (realNotifications.isEmpty()) {
            item(key = "empty_events") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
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
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (value == SwipeToDismissBoxValue.StartToEnd ||
                            value == SwipeToDismissBoxValue.EndToStart
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDismissNotification(item.key)
                            true
                        } else {
                            false
                        }
                    },
                )

                SwipeToDismissBox(
                    state = dismissState,
                    backgroundContent = { Box(modifier = Modifier.fillMaxSize()) },
                    content = {
                        NotificationCard(
                            item = item,
                            onLaunch = {
                                val sent = runCatching {
                                    item.contentIntent?.send()
                                    item.contentIntent != null
                                }.getOrDefault(false)
                                if (!sent) appRepository.launchPackage(item.packageName)
                            },
                            onReply = { text -> onSendReply(item.key, text) },
                        )
                    },
                )
            }

            item(key = "clear_all_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 14.dp),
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

        HarmattanListScrollbar(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun SetupPromptCard(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MeeGoColors.CardDarkSurface)
            .border(1.dp, MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
            .clip(RoundedCornerShape(12.dp))
            .background(MeeGoColors.CardDarkSurface)
            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(12.dp))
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
    onReply: (String) -> Unit,
) {
    var showReplyBox by remember(item.key) { mutableStateOf(false) }
    var replyDraft by remember(item.key) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MeeGoColors.CardDarkSurface)
            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onLaunch)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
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
                    BasicText(text = item.timeLabel, style = MeeGoTypography.CardBody)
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

        item.pictureBitmap?.let { pic ->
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
