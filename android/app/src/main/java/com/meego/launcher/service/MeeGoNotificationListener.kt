package com.meego.launcher.service

import android.app.ActivityOptions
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
import android.view.KeyEvent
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
 * - Masks One UI internal media ghosts (`MediaOngoingActivity`, duplicate `EXTRA_MEDIA_SESSION` cards).
 * - Promotes interactive ongoing notifications (e.g. Shizuku Wireless Debugging pairing `RemoteInput`)
 *   into the Events feed with BAL-safe PendingIntent dispatch.
 * - Supports true MediaController stop/dismiss & tombstoning so closed media players never linger.
 */
class MeeGoNotificationListener : NotificationListenerService() {

    companion object {
        private const val DISMISS_TOMBSTONE_MS = 4000L
        private const val SYNC_DEBOUNCE_MS = 100L
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

        private val _notifications = MutableStateFlow<List<MeeGoNotificationItem>>(emptyList())
        val notifications: StateFlow<List<MeeGoNotificationItem>> = _notifications.asStateFlow()

        private val _mediaState = MutableStateFlow<MediaPlaybackState?>(null)
        val mediaState: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

        @Volatile
        private var instance: MeeGoNotificationListener? = null

        private val replyActions = ConcurrentHashMap<String, Pair<Notification.Action, RemoteInput>>()
        private val dismissedTombstones = ConcurrentHashMap<String, Long>()
        private val dismissedMediaPackages = ConcurrentHashMap<String, Long>()
        private var activeMediaController: MediaController? = null

        fun isSystemMediaNoise(
            pkg: String,
            title: String,
            channelId: String,
            tag: String,
            hasMediaSession: Boolean,
            category: String?,
        ): Boolean {
            if (hasMediaSession || category == Notification.CATEGORY_TRANSPORT) return true
            if (pkg == SYSTEM_UI_PACKAGE || pkg == "com.samsung.android.mdx") {
                val combined = "$title $channelId $tag".lowercase()
                if (combined.contains("mediaongoing") ||
                    combined.contains("now_bar") ||
                    combined.contains("nowbar")
                ) {
                    return true
                }
            }
            return false
        }

        fun dismissNotification(key: String) {
            dismissedTombstones[key] = System.currentTimeMillis() + DISMISS_TOMBSTONE_MS
            _notifications.value = _notifications.value.filterNot { it.key == key }
            replyActions.remove(key)
            instance?.runCatching { cancelNotification(key) }
        }

        fun clearAllNotifications() {
            val expiry = System.currentTimeMillis() + DISMISS_TOMBSTONE_MS
            val clearable = _notifications.value.filterNot { it.isOngoing }
            clearable.forEach { item ->
                dismissedTombstones[item.key] = expiry
                replyActions.remove(item.key)
                instance?.runCatching { cancelNotification(item.key) }
            }
            _notifications.value = _notifications.value.filter { it.isOngoing }
        }

        /**
         * Stops active media playback for [packageName] (e.g. Spotify closed in Open Apps or
         * swiped away in Events), cancels its transport notifications, and suppresses stale
         * paused sessions from lingering in the UI.
         */
        fun stopMediaForPackage(packageName: String) {
            dismissedMediaPackages[packageName] = System.currentTimeMillis()
            if (_mediaState.value?.packageName == packageName) {
                _mediaState.value = null
            }
            val service = instance ?: return
            service.stopControllersForPackage(packageName)
            service.cancelMediaNotificationsForPackage(packageName)
            service.reselectMediaController()
        }

        fun dismissCurrentMedia() {
            val pkg = _mediaState.value?.packageName ?: return
            stopMediaForPackage(pkg)
        }

        fun sendDirectReply(context: Context, key: String, text: String) {
            val pair = replyActions[key] ?: return
            val (action, remoteInput) = pair
            val intent = Intent()
            val results = Bundle().apply { putCharSequence(remoteInput.resultKey, text) }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, results)

            runCatching {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA -> {
                        val opts = ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS,
                            )
                            .toBundle()
                        action.actionIntent.send(context, 0, intent, null, null, null, opts)
                    }

                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                        @Suppress("DEPRECATION")
                        val opts = ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                            )
                            .toBundle()
                        action.actionIntent.send(context, 0, intent, null, null, null, opts)
                    }

                    else -> action.actionIntent.send(context, 0, intent)
                }
            }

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
                dismissedMediaPackages.remove(controller.packageName)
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
    private val appLabelCache = object : LruCache<String, String>(96) {}
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindPrimaryController(pickBestController(controllers))
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishMediaState()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishMediaState()
        override fun onSessionDestroyed() = reselectMediaController()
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
            bindPrimaryController(pickBestController(manager.getActiveSessions(component)))
        }
    }

    private fun reselectMediaController() {
        val manager = mediaSessionManager ?: return
        val component = ComponentName(this, MeeGoNotificationListener::class.java)
        val controllers = runCatching { manager.getActiveSessions(component) }.getOrNull()
        bindPrimaryController(pickBestController(controllers))
    }

    private fun pickBestController(controllers: List<MediaController>?): MediaController? {
        if (controllers.isNullOrEmpty()) return null
        val eligible = controllers.filter { ctrl ->
            val st = ctrl.playbackState?.state ?: PlaybackState.STATE_NONE
            if (st == PlaybackState.STATE_NONE || st == PlaybackState.STATE_STOPPED) return@filter false
            val dismissedAt = dismissedMediaPackages[ctrl.packageName]
            if (dismissedAt != null) {
                val activelyPlaying = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
                if (!activelyPlaying) return@filter false
                dismissedMediaPackages.remove(ctrl.packageName)
            }
            true
        }
        return eligible.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING ||
                it.playbackState?.state == PlaybackState.STATE_BUFFERING
        } ?: eligible.firstOrNull()
    }

    private fun stopControllersForPackage(targetPkg: String) {
        val manager = mediaSessionManager ?: return
        val component = ComponentName(this, MeeGoNotificationListener::class.java)
        val controllers = runCatching { manager.getActiveSessions(component) }.getOrNull().orEmpty()
        controllers.filter { it.packageName == targetPkg }.forEach { ctrl ->
            runCatching { ctrl.transportControls.stop() }
            runCatching { ctrl.transportControls.pause() }
            runCatching {
                ctrl.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP))
                ctrl.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP))
            }
        }
    }

    private fun cancelMediaNotificationsForPackage(targetPkg: String) {
        val raw = runCatching { activeNotifications }.getOrNull().orEmpty()
        val expiry = System.currentTimeMillis() + DISMISS_TOMBSTONE_MS
        raw.filter { sbn ->
            val n = sbn.notification
            val isMedia = n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
                n.category == Notification.CATEGORY_TRANSPORT
            isMedia && (sbn.packageName == targetPkg || sbn.packageName == SYSTEM_UI_PACKAGE)
        }.forEach { sbn ->
            dismissedTombstones[sbn.key] = expiry
            runCatching { cancelNotification(sbn.key) }
        }
    }

    private fun bindPrimaryController(controller: MediaController?) {
        if (activeMediaController?.sessionToken != controller?.sessionToken) {
            activeMediaController?.unregisterCallback(mediaCallback)
            activeMediaController = controller
            controller?.registerCallback(mediaCallback)
        }
        publishMediaState()
    }

    private fun publishMediaState() {
        val controller = activeMediaController
        val playback = controller?.playbackState
        val state = playback?.state ?: PlaybackState.STATE_NONE

        if (controller == null || state == PlaybackState.STATE_NONE || state == PlaybackState.STATE_STOPPED) {
            _mediaState.value = null
            return
        }

        val dismissedAt = dismissedMediaPackages[controller.packageName]
        val isPlaying = state == PlaybackState.STATE_PLAYING
        if (dismissedAt != null) {
            if (!isPlaying && state != PlaybackState.STATE_BUFFERING) {
                _mediaState.value = null
                return
            }
            dismissedMediaPackages.remove(controller.packageName)
        }

        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Playing Media"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val position = playback?.position?.coerceAtLeast(0L) ?: 0L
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
        val now = System.currentTimeMillis()
        dismissedTombstones.entries.removeIf { it.value < now }

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val existingReplies = _notifications.value.associate { it.key to it.replies }
        val nextReplyActions = HashMap<String, Pair<Notification.Action, RemoteInput>>()

        val items = raw
            .filter { sbn ->
                val flags = sbn.notification.flags
                val isSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
                val isSelf = sbn.packageName == packageName
                val tombstoneExpiry = dismissedTombstones[sbn.key]
                !isSummary && !isSelf && (tombstoneExpiry == null || tombstoneExpiry < now) && !shouldMaskSystemNoise(sbn)
            }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn ->
                val notification = sbn.notification
                val flags = notification.flags
                val rawOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                    (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
                val extras = notification.extras

                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                    ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                    ?: ""
                val text = extractNotificationBody(extras)
                if (title.isBlank() && text.isBlank()) return@mapNotNull null

                val replyResult = extractReplyAction(notification)
                val actionButtons = extractInteractiveActions(notification)
                val hasInteractiveControls = replyResult != null || actionButtons.isNotEmpty()
                val isUrgentPrompt = sbn.packageName == SHIZUKU_PACKAGE || replyResult != null

                // Interactive ongoing notifications (like Shizuku Wireless Debugging pairing RemoteInput)
                // stay in the main Events feed instead of being buried in the collapsed System bar.
                val treatAsPassiveOngoing = rawOngoing && !hasInteractiveControls

                if (replyResult != null) {
                    nextReplyActions[sbn.key] = replyResult.first to replyResult.second
                }

                val appLabel = resolveAppLabel(sbn.packageName)
                val appIcon = resolvePackageSquircleIcon(sbn.packageName, notification)
                val avatar = extractLargeIcon(notification, extras)
                val picture = extractPicture(extras)

                MeeGoNotificationItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appLabel,
                    title = title.ifBlank { appLabel },
                    body = text,
                    postTimeMillis = sbn.postTime,
                    timeLabel = timeFormat.format(Date(sbn.postTime)),
                    isUnread = !treatAsPassiveOngoing,
                    isOngoing = treatAsPassiveOngoing,
                    canReply = replyResult != null,
                    replyLabel = replyResult?.third ?: "Reply",
                    isUrgentPrompt = isUrgentPrompt,
                    contentIntent = notification.contentIntent,
                    appIconBitmap = appIcon,
                    avatarBitmap = avatar,
                    pictureBitmap = picture,
                    replies = existingReplies[sbn.key].orEmpty(),
                    actions = actionButtons,
                )
            }

        replyActions.clear()
        replyActions.putAll(nextReplyActions)
        _notifications.value = items
    }

    /**
     * Masks Samsung One UI internal Live Notification / Now Bar ghosts (`MediaOngoingActivity`)
     * and duplicate `MediaStyle` notifications already represented natively by BorderlessMediaStrip.
     */
    private fun shouldMaskSystemNoise(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        return isSystemMediaNoise(
            pkg = sbn.packageName.orEmpty(),
            title = title,
            channelId = notification.channelId.orEmpty(),
            tag = sbn.tag.orEmpty(),
            hasMediaSession = extras.containsKey(Notification.EXTRA_MEDIA_SESSION),
            category = notification.category,
        )
    }

    private fun resolveAppLabel(packageName: String): String {
        appLabelCache.get(packageName)?.let { return it }
        val resolved = runCatching {
            val ai = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(packageName)
        appLabelCache.put(packageName, resolved)
        return resolved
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

    private fun extractReplyAction(notification: Notification): Triple<Notification.Action, RemoteInput, String>? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            val input = remoteInputs.firstOrNull { it.allowFreeFormInput }
            if (input != null && action.actionIntent != null) {
                val label = input.label?.toString()?.trim()?.takeIf { it.isNotBlank() }
                    ?: action.title?.toString()?.trim()?.takeIf { it.isNotBlank() }
                    ?: "Reply"
                return Triple(action, input, label)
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
            .take(3)
            .map { action ->
                NotificationActionItem(
                    title = action.title.toString().trim(),
                    actionIntent = action.actionIntent,
                )
            }
            .toList()
    }
}
