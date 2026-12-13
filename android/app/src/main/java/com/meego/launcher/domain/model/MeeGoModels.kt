package com.meego.launcher.domain.model

import android.app.PendingIntent
import android.content.ComponentName
import android.graphics.Bitmap
import android.os.UserHandle
import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class MeeGoAppItem(
    val id: String,
    val label: String,
    val packageName: String,
    val componentName: ComponentName,
    val userHandle: UserHandle,
    val versionCode: Long,
    val iconCacheKey: String = "",
    val pinned: Boolean = false,
    val isSystemApp: Boolean = false,
)

@Immutable
data class NotificationActionItem(
    val title: String,
    val actionIntent: PendingIntent,
)

@Immutable
data class MeeGoNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val body: String,
    val postTimeMillis: Long,
    val timeLabel: String,
    val isUnread: Boolean = true,
    val isOngoing: Boolean = false,
    val canReply: Boolean = false,
    val replyLabel: String = "Reply",
    val isUrgentPrompt: Boolean = false,
    val progress: Int = -1,
    val progressMax: Int = 0,
    val progressIndeterminate: Boolean = false,
    val contentIntent: PendingIntent? = null,
    val appIconBitmap: Bitmap? = null,
    val avatarBitmap: Bitmap? = null,
    val pictureBitmap: Bitmap? = null,
    val replies: ImmutableList<String> = persistentListOf(),
    val actions: ImmutableList<NotificationActionItem> = persistentListOf(),
)

@Immutable
data class MediaPlaybackState(
    val packageName: String,
    val title: String,
    val artist: String,
    val album: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val playbackSpeed: Float = 1f,
    val lastPositionUpdateElapsedMs: Long = 0L,
    val albumArt: Bitmap? = null,
)

@Immutable
data class OpenAppTask(
    val id: String,
    val packageName: String,
    val appName: String,
    val lastActiveLabel: String,
    val lastUsedMillis: Long,
)

enum class RingerModeState {
    GENERAL,
    SILENT,
    BEEP,
}

@Immutable
data class QuickSettingsState(
    val ringer: RingerModeState = RingerModeState.GENERAL,
    val wifiEnabled: Boolean = false,
    val wifiSsid: String? = null,
    val mobileDataActive: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val brightnessPercent: Int = 80,
)

@Immutable
data class SystemStatusState(
    val clockText: String = "",
    val dayHeaderText: String = "",
    val fullDateText: String = "",
    val lockDateText: String = "",
    val batteryPct: Int = 100,
    val isCharging: Boolean = false,
    val quickState: QuickSettingsState = QuickSettingsState(),
    val volumePercent: Int = 60,
    val minuteTick: Int = 0,
)
