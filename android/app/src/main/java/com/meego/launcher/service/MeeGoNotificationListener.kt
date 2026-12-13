package com.meego.launcher.service

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import com.meego.launcher.MeeGoApplication
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.domain.model.NotificationActionItem
import com.meego.launcher.engine.IconPackEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Module C: Off-main-thread live notification & media engine backed by NotificationListenerService.
 * Uses bounded LruCache, 120ms debounced sync, and 4s dismissal tombstones so notifications opened
 * from Lock Screen or Events vanish immediately and never flicker back.
 */
class MeeGoNotificationListener : NotificationListenerService() {

    companion object {
        private const val DISMISS_TOMBSTONE_MS = 4000L
        private const val SYNC_DEBOUNCE_MS = 120L

        private val _notifications = MutableStateFlow<List<MeeGoNotificationItem>>(emptyList())
        val notifications: StateFlow<List<MeeGoNotificationItem>> = _notifications.asStateFlow()

        private val _mediaState = MutableStateFlow<MediaPlaybackState?>(null)
        val mediaState: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

        @Volatile
        private var instance: MeeGoNotificationListener? = null

        private val replyActions = ConcurrentHashMap<String, Pair<Notification.Action, RemoteInput>>()
        private val dismissedTombstones = ConcurrentHashMap<String, Long>()
        private var activeMediaController: MediaController? = null

        fun dismissNotification(key: String) {
            dismissedTombstones[key] = System.currentTimeMillis() + DISMISS_TOMBSTONE_MS
            _notifications.value = _notifications.value.filterNot { it.key == key }
            replyActions.remove(key)
            instance?.runCatching { cancelNotification(key) }
        }

        fun clearAllNotifications() {
            val expiry = System.currentTimeMillis() + DISMISS_TOMBSTONE_MS
            val keys = _notifications.value.filterNot { it.isOngoing }.map { it.key }
            keys.forEach { key ->
                dismissedTombstones[key] = expiry
                replyActions.remove(key)
                instance?.runCatching { cancelNotification(key) }
            }
            _notifications.value = _notifications.value.filter { it.isOngoing }
        }

        fun sendDirectReply(context: Context, key: String, text: String) {
            val pair = replyActions[key] ?: return
            val (action, remoteInput) = pair
            val intent = Intent()
            val results = Bundle().apply { putCharSequence(remoteInput.resultKey, text) }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, results)
            runCatching { action.actionIntent.send(context, 0, intent) }

            _notifications.value = _notifications.value.map { item ->
                if (item.key == key) {
                    item.copy(isUnread = false, replies = item.replies + text)
                } else {
                    item
                }
            }
        }

        fun toggleMediaPlayPause() {
            val controller = activeMediaController ?: return
            val state = controller.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        }

        fun skipNext() {
            activeMediaController?.transportControls?.skipToNext()
        }

        fun skipPrevious() {
            activeMediaController?.transportControls?.skipToPrevious()
        }

        fun seekTo(positionMs: Long) {
            val clamped = positionMs.coerceAtLeast(0L)
            activeMediaController?.transportControls?.seekTo(clamped)
            _mediaState.value = _mediaState.value?.copy(
                positionMs = clamped,
                lastPositionUpdateElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
    }

    private var mediaSessionManager: MediaSessionManager? = null
    private lateinit var iconEngine: IconPackEngine
    private val pkgSquircleCache = object : LruCache<String, Bitmap>(64) {}
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindPrimaryController(controllers?.firstOrNull())
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishMediaState()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishMediaState()
    }

    override fun onCreate() {
        super.onCreate()
        iconEngine = MeeGoApplication.instance.iconEngine
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        scheduleSync(immediate = true)
        setupMediaSessionListener()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
        activeMediaController?.unregisterCallback(mediaCallback)
        activeMediaController = null
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        syncJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = scheduleSync()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = scheduleSync()

    private fun scheduleSync(immediate: Boolean = false) {
        syncJob?.cancel()
        syncJob = serviceScope.launch {
            if (!immediate) delay(SYNC_DEBOUNCE_MS)
            syncActiveNotifications()
        }
    }

    private fun setupMediaSessionListener() {
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        mediaSessionManager = manager
        val component = ComponentName(this, MeeGoNotificationListener::class.java)
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionListener, component)
            bindPrimaryController(manager.getActiveSessions(component).firstOrNull())
        }
    }

    private fun bindPrimaryController(controller: MediaController?) {
        activeMediaController?.unregisterCallback(mediaCallback)
        activeMediaController = controller
        controller?.registerCallback(mediaCallback)
        publishMediaState()
    }

    private fun publishMediaState() {
        val controller = activeMediaController
        if (controller == null) {
            _mediaState.value = null
            return
        }
        val meta = controller.metadata
        val playback = controller.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Playing Media"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val position = (playback?.position ?: 0L).coerceAtLeast(0L)
        val isPlaying = playback?.state == PlaybackState.STATE_PLAYING
        val speed = playback?.playbackSpeed?.takeIf { it > 0f } ?: if (isPlaying) 1f else 0f
        val updatedElapsed = playback?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()

        _mediaState.value = MediaPlaybackState(
            packageName = controller.packageName,
            title = title,
            artist = artist,
            album = album,
            isPlaying = isPlaying,
            positionMs = position,
            durationMs = duration,
            playbackSpeed = speed,
            lastPositionUpdateElapsedMs = updatedElapsed,
            albumArt = art,
        )
    }

    private fun syncActiveNotifications() {
        val raw = runCatching { activeNotifications }.getOrNull() ?: return
        val pm = packageManager
        val now = System.currentTimeMillis()
        dismissedTombstones.entries.removeIf { it.value < now }

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val existingReplies = _notifications.value.associate { it.key to it.replies }

        replyActions.clear()

        val items = raw
            .filter { sbn ->
                val flags = sbn.notification.flags
                val isSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
                val isSelf = sbn.packageName == packageName
                val tombstoneExpiry = dismissedTombstones[sbn.key]
                !isSummary && !isSelf && (tombstoneExpiry == null || tombstoneExpiry < now)
            }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn ->
                val notification = sbn.notification
                val flags = notification.flags
                val isOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                    (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
                val extras = notification.extras

                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                    ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                    ?: ""
                val text = extractNotificationBody(extras)
                if (title.isBlank() && text.isBlank()) return@mapNotNull null

                val appLabel = runCatching {
                    val ai = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(sbn.packageName)

                val appIcon = resolvePackageSquircleIcon(sbn.packageName, notification)
                val avatar = extractLargeIcon(notification, extras)
                val picture = extractPicture(extras)

                val replyPair = extractReplyAction(notification)
                if (replyPair != null) {
                    replyActions[sbn.key] = replyPair
                }
                val actionButtons = extractInteractiveActions(notification)

                MeeGoNotificationItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appLabel,
                    title = title.ifBlank { appLabel },
                    body = text,
                    postTimeMillis = sbn.postTime,
                    timeLabel = timeFormat.format(Date(sbn.postTime)),
                    isUnread = !isOngoing,
                    isOngoing = isOngoing,
                    canReply = replyPair != null,
                    contentIntent = notification.contentIntent,
                    appIconBitmap = appIcon,
                    avatarBitmap = avatar,
                    pictureBitmap = picture,
                    replies = existingReplies[sbn.key].orEmpty(),
                    actions = actionButtons,
                )
            }

        _notifications.value = items
    }

    private fun extractNotificationBody(extras: Bundle): String {
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!lines.isNullOrEmpty()) {
            return lines.takeLast(3).joinToString("\n") { it.toString() }
        }
        return extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            ?: ""
    }

    private fun resolvePackageSquircleIcon(pkg: String, notification: Notification): Bitmap? {
        pkgSquircleCache.get(pkg)?.let { return it }
        val appDrawable = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
            ?: runCatching { notification.smallIcon?.loadDrawable(this) }.getOrNull()
            ?: return null

        val squircle = runCatching { iconEngine.renderSquircleBitmap(appDrawable) }.getOrNull()
        if (squircle != null) {
            pkgSquircleCache.put(pkg, squircle)
        }
        return squircle
    }

    private fun extractLargeIcon(notification: Notification, extras: Bundle): Bitmap? {
        val iconBitmap = runCatching {
            notification.getLargeIcon()?.loadDrawable(this)?.let { drawableToBitmap(it, 128) }
        }.getOrNull()
        if (iconBitmap != null) return iconBitmap

        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
                ?: extras.getParcelable(Notification.EXTRA_LARGE_ICON, Icon::class.java)
                    ?.loadDrawable(this)?.let { drawableToBitmap(it, 128) }
        } else {
            extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap
        }
    }

    private fun extractPicture(extras: Bundle): Bitmap? {
        @Suppress("DEPRECATION")
        val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_PICTURE) as? Bitmap
        }
        if (rawBitmap != null) return downscaleIfNeeded(rawBitmap, 640)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val icon = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon::class.java)
            } else {
                extras.getParcelable(Notification.EXTRA_PICTURE_ICON) as? Icon
            }
            val drawable = runCatching { icon?.loadDrawable(this) }.getOrNull()
            if (drawable != null) return drawableToBitmap(drawable, 480)
        }
        return null
    }

    private fun drawableToBitmap(drawable: Drawable, maxSize: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return downscaleIfNeeded(drawable.bitmap, maxSize)
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSize
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSize
        val scale = minOf(1f, maxSize.toFloat() / maxOf(w, h))
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, targetW, targetH)
        drawable.draw(canvas)
        return bmp
    }

    private fun downscaleIfNeeded(source: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxDim) return source
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    private fun extractReplyAction(notification: Notification): Pair<Notification.Action, RemoteInput>? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            val input = remoteInputs.firstOrNull { it.allowFreeFormInput }
            if (input != null && action.actionIntent != null) {
                return action to input
            }
        }
        return null
    }

    private fun extractInteractiveActions(notification: Notification): List<NotificationActionItem> {
        val actions = notification.actions ?: return emptyList()
        return actions
            .asSequence()
            .filter { action ->
                val hasReply = action.remoteInputs?.any { it.allowFreeFormInput } == true
                !hasReply && action.actionIntent != null && !action.title.isNullOrBlank()
            }
            .take(2)
            .map { action ->
                NotificationActionItem(
                    title = action.title.toString().trim(),
                    actionIntent = action.actionIntent,
                )
            }
            .toList()
    }
}
