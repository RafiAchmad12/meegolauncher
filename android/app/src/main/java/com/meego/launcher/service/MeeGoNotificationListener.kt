package com.meego.launcher.service

import android.app.Notification
import android.app.Person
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
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import android.view.KeyEvent
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.meego.launcher.MeeGoApplication
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.domain.model.NotificationActionItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.IntentLauncher
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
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
 * Module C: App-agnostic notification & media engine backed by NotificationListenerService.
 * - Monitors ALL active MediaSession tokens continuously so dismissing a paused/current card never
 *   deafens future playback or track changes from Spotify, YouTube, SoundCloud, VLC, browsers, etc.
 * - Supports MessagingStyle threads, InboxStyle, CallStyle, Download Progress bars, and any ongoing
 *   interactive prompt (RemoteInput / Actions, e.g. Shizuku pairing, calls, timers, auth prompts).
 * - Masks One UI internal media ghosts (`MediaOngoingActivity`, duplicate transport cards).
 */
class MeeGoNotificationListener : NotificationListenerService() {

    companion object {
        private const val DISMISS_TOMBSTONE_MS = 4000L
        private const val MEDIA_ECHO_GUARD_MS = 900L
        private const val SYNC_DEBOUNCE_MS = 90L
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        private val _notifications = MutableStateFlow<ImmutableList<MeeGoNotificationItem>>(persistentListOf())
        val notifications: StateFlow<ImmutableList<MeeGoNotificationItem>> = _notifications.asStateFlow()

        private val _mediaState = MutableStateFlow<MediaPlaybackState?>(null)
        val mediaState: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

        @Volatile
        private var instance: MeeGoNotificationListener? = null

        private val replyActions = ConcurrentHashMap<String, Pair<Notification.Action, RemoteInput>>()
        private val dismissedTombstones = ConcurrentHashMap<String, Long>()
        private val dismissedMediaByPkg = ConcurrentHashMap<String, DismissedMediaMarker>()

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
            _notifications.value = _notifications.value.filterNot { it.key == key }.toImmutableList()
            replyActions.remove(key)
            instance?.runCatching { cancelNotification(key) }
        }

        fun clearAllNotifications() {
            val expiry = System.currentTimeMillis() + DISMISS_TOMBSTONE_MS
            val clearable = _notifications.value.filterNot { it.isOngoing || it.isUrgentPrompt }
            clearable.forEach { item ->
                dismissedTombstones[item.key] = expiry
                replyActions.remove(item.key)
                instance?.runCatching { cancelNotification(item.key) }
            }
            _notifications.value = _notifications.value.filter { it.isOngoing || it.isUrgentPrompt }.toImmutableList()
        }

        /**
         * Called when user explicitly closes a media app from Open Applications:
         * stops playback hard, cancels its transport notifications, and suppresses paused leftovers.
         */
        fun stopMediaForPackage(packageName: String) {
            val currentSig = _mediaState.value?.takeIf { it.packageName == packageName }
                ?.let { "${it.title}|${it.artist}" }.orEmpty()
            dismissedMediaByPkg[packageName] = DismissedMediaMarker(
                dismissedAtMs = System.currentTimeMillis(),
                trackSignature = currentSig,
                hardStopped = true,
            )
            if (_mediaState.value?.packageName == packageName) {
                _mediaState.value = null
            }
            val service = instance ?: return
            service.stopControllersForPackage(packageName, hardStop = true)
            service.cancelMediaNotificationsForPackage(packageName)
            service.reselectMediaController()
        }

        /**
         * Called when user taps X on the Events media bar (wants to pause/hide the player UI
         * while leaving the app open): pauses playback without killing callbacks, so starting a
         * new track or pressing Play again immediately brings the Media Bar back!
         */
        fun dismissCurrentMedia() {
            val current = _mediaState.value ?: return
            dismissedMediaByPkg[current.packageName] = DismissedMediaMarker(
                dismissedAtMs = System.currentTimeMillis(),
                trackSignature = "${current.title}|${current.artist}",
                hardStopped = false,
            )
            _mediaState.value = null
            val service = instance ?: return
            service.stopControllersForPackage(current.packageName, hardStop = false)
            service.reselectMediaController()
        }

        fun sendDirectReply(context: Context, key: String, text: String) {
            val pair = replyActions[key] ?: return
            val (action, remoteInput) = pair
            val intent = Intent()
            val results = Bundle().apply { putCharSequence(remoteInput.resultKey, text) }
            RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, results)

            IntentLauncher.sendNotificationIntent(context, action.actionIntent, intent)

            _notifications.value = _notifications.value.map { item ->
                if (item.key == key) {
                    item.copy(isUnread = false, replies = (item.replies + text).toImmutableList())
                } else {
                    item
                }
            }.toImmutableList()
        }

        fun toggleMediaPlayPause() {
            val controller = instance?.resolveCurrentController() ?: return
            val state = controller.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING) {
                controller.transportControls.pause()
            } else {
                dismissedMediaByPkg.remove(controller.packageName)
                controller.transportControls.play()
            }
        }

        fun skipNext() {
            val controller = instance?.resolveCurrentController() ?: return
            dismissedMediaByPkg.remove(controller.packageName)
            controller.transportControls.skipToNext()
        }

        fun skipPrevious() {
            val controller = instance?.resolveCurrentController() ?: return
            dismissedMediaByPkg.remove(controller.packageName)
            controller.transportControls.skipToPrevious()
        }

        fun seekTo(positionMs: Long) {
            val controller = instance?.resolveCurrentController() ?: return
            val clamped = positionMs.coerceAtLeast(0L)
            controller.transportControls.seekTo(clamped)
            _mediaState.value = _mediaState.value?.copy(
                positionMs = clamped,
                lastPositionUpdateElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
    }

    private data class DismissedMediaMarker(
        val dismissedAtMs: Long,
        val trackSignature: String,
        val hardStopped: Boolean,
    )

    private var mediaSessionManager: MediaSessionManager? = null
    private lateinit var iconEngine: IconPackEngine
    private val pkgSquircleCache = object : LruCache<String, Bitmap>(64) {}
    private val appLabelCache = object : LruCache<String, String>(96) {}
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    // Monitored callbacks stay attached to ALL active sessions even when UI hides the card,
    // so next-track changes or resume-play from ANY player wake the UI cleanly.
    private val monitoredControllers = ConcurrentHashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    @Volatile
    private var currentSelectedController: MediaController? = null

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncMonitoredControllers(controllers.orEmpty())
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
        clearMonitoredControllers()
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        syncJob?.cancel()
        serviceScope.cancel()
        clearMonitoredControllers()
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
            syncMonitoredControllers(manager.getActiveSessions(component))
        }
    }

    private fun resolveCurrentController(): MediaController? {
        currentSelectedController?.let { return it }
        reselectMediaController()
        return currentSelectedController
    }

    private fun syncMonitoredControllers(controllers: List<MediaController>) {
        val activeTokens = controllers.mapTo(HashSet()) { it.sessionToken }

        monitoredControllers.keys.toList().forEach { token ->
            if (!activeTokens.contains(token)) {
                monitoredControllers.remove(token)?.let { (ctrl, cb) ->
                    runCatching { ctrl.unregisterCallback(cb) }
                }
            }
        }

        controllers.forEach { ctrl ->
            if (!monitoredControllers.containsKey(ctrl.sessionToken)) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        val st = state?.state ?: PlaybackState.STATE_NONE
                        val marker = dismissedMediaByPkg[ctrl.packageName]
                        if (marker != null &&
                            (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) &&
                            (System.currentTimeMillis() - marker.dismissedAtMs) > MEDIA_ECHO_GUARD_MS
                        ) {
                            dismissedMediaByPkg.remove(ctrl.packageName)
                        }
                        reselectMediaController()
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        val newSig = extractTrackSignature(metadata)
                        val marker = dismissedMediaByPkg[ctrl.packageName]
                        if (marker != null &&
                            newSig.isNotBlank() &&
                            newSig != marker.trackSignature &&
                            (System.currentTimeMillis() - marker.dismissedAtMs) > MEDIA_ECHO_GUARD_MS
                        ) {
                            dismissedMediaByPkg.remove(ctrl.packageName)
                        }
                        reselectMediaController()
                    }

                    override fun onSessionDestroyed() {
                        monitoredControllers.remove(ctrl.sessionToken)
                        if (currentSelectedController?.sessionToken == ctrl.sessionToken) {
                            currentSelectedController = null
                        }
                        reselectMediaController()
                    }
                }
                runCatching {
                    ctrl.registerCallback(cb)
                    monitoredControllers[ctrl.sessionToken] = ctrl to cb
                }
            }
        }

        reselectMediaController()
    }

    private fun clearMonitoredControllers() {
        monitoredControllers.values.forEach { (ctrl, cb) ->
            runCatching { ctrl.unregisterCallback(cb) }
        }
        monitoredControllers.clear()
        currentSelectedController = null
    }

    private fun reselectMediaController() {
        val manager = mediaSessionManager ?: return
        val component = ComponentName(this, MeeGoNotificationListener::class.java)
        val controllers = runCatching { manager.getActiveSessions(component) }.getOrNull().orEmpty()
        val chosen = pickBestController(controllers)
        currentSelectedController = chosen
        publishMediaState(chosen)
    }

    private fun pickBestController(controllers: List<MediaController>): MediaController? {
        if (controllers.isEmpty()) return null
        val now = System.currentTimeMillis()
        val eligible = controllers.filter { ctrl ->
            val st = ctrl.playbackState?.state ?: PlaybackState.STATE_NONE
            if (st == PlaybackState.STATE_NONE || st == PlaybackState.STATE_STOPPED || st == PlaybackState.STATE_ERROR) {
                return@filter false
            }
            val marker = dismissedMediaByPkg[ctrl.packageName]
            if (marker != null) {
                val sigNow = extractTrackSignature(ctrl.metadata)
                val activelyPlaying = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
                val trackChanged = sigNow.isNotBlank() && sigNow != marker.trackSignature
                val pastEchoGuard = (now - marker.dismissedAtMs) > MEDIA_ECHO_GUARD_MS
                val shouldWake = pastEchoGuard && (activelyPlaying || trackChanged)
                if (!shouldWake) return@filter false
                dismissedMediaByPkg.remove(ctrl.packageName)
            }
            true
        }
        return eligible.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING ||
                it.playbackState?.state == PlaybackState.STATE_BUFFERING
        } ?: eligible.firstOrNull()
    }

    private fun stopControllersForPackage(targetPkg: String, hardStop: Boolean) {
        val manager = mediaSessionManager ?: return
        val component = ComponentName(this, MeeGoNotificationListener::class.java)
        val controllers = runCatching { manager.getActiveSessions(component) }.getOrNull().orEmpty()
        controllers.filter { it.packageName == targetPkg }.forEach { ctrl ->
            runCatching { ctrl.transportControls.pause() }
            if (hardStop) {
                runCatching { ctrl.transportControls.stop() }
                runCatching {
                    ctrl.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP))
                    ctrl.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP))
                }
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

    private fun extractTrackSignature(meta: MediaMetadata?): String {
        if (meta == null) return ""
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        return "$title|$artist"
    }

    private fun publishMediaState(controller: MediaController?) {
        val playback = controller?.playbackState
        val state = playback?.state ?: PlaybackState.STATE_NONE

        if (controller == null || state == PlaybackState.STATE_NONE || state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_ERROR) {
            _mediaState.value = null
            return
        }

        val isPlaying = state == PlaybackState.STATE_PLAYING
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

        val nonSummaryGroupKeys = raw
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .mapNotNull { it.groupKey }
            .toHashSet()

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val existingReplies = _notifications.value.associate { it.key to it.replies }
        val nextReplyActions = HashMap<String, Pair<Notification.Action, RemoteInput>>()

        val items = raw
            .filter { sbn ->
                val flags = sbn.notification.flags
                val isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
                val dropSummary = isGroupSummary && nonSummaryGroupKeys.contains(sbn.groupKey)
                val isSelf = sbn.packageName == packageName
                val tombstoneExpiry = dismissedTombstones[sbn.key]
                !dropSummary && !isSelf && (tombstoneExpiry == null || tombstoneExpiry < now) && !shouldMaskSystemNoise(sbn)
            }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn ->
                val notification = sbn.notification
                val flags = notification.flags
                val rawOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                    (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
                val extras = notification.extras

                val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                val title = convTitle
                    ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                    ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()
                    ?: ""
                val text = extractNotificationBody(extras, convTitle)
                if (title.isBlank() && text.isBlank()) return@mapNotNull null

                val replyResult = extractReplyAction(notification)
                val actionButtons = extractInteractiveActions(notification)
                val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
                val progressVal = extras.getInt(Notification.EXTRA_PROGRESS, -1)
                val progressIndet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
                val hasActiveProgress = progressMax > 0 || progressIndet

                val isCallOrAlarm = notification.category == Notification.CATEGORY_CALL ||
                    notification.category == Notification.CATEGORY_ALARM
                val hasInteractiveControls = replyResult != null || actionButtons.isNotEmpty()
                val isUrgentPrompt = (rawOngoing && replyResult != null) || isCallOrAlarm

                // Any ongoing notification with real controls, active download/sync progress,
                // incoming calls, or interactive prompts is promoted to the Events feed generically.
                val treatAsPassiveOngoing = rawOngoing && !hasInteractiveControls && !hasActiveProgress && !isCallOrAlarm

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
                    progress = progressVal,
                    progressMax = progressMax,
                    progressIndeterminate = progressIndet,
                    contentIntent = notification.contentIntent,
                    appIconBitmap = appIcon,
                    avatarBitmap = avatar,
                    pictureBitmap = picture,
                    replies = existingReplies[sbn.key].orEmpty().toImmutableList(),
                    actions = actionButtons.toImmutableList(),
                )
            }
            .toImmutableList()

        replyActions.clear()
        replyActions.putAll(nextReplyActions)
        _notifications.value = items
    }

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

    /**
     * App-agnostic body extraction: MessagingStyle (WhatsApp/Signal/Telegram/Slack/SMS),
     * InboxStyle (`EXTRA_TEXT_LINES`), BigTextStyle, and standard text.
     */
    private fun extractNotificationBody(extras: Bundle, conversationTitle: String?): String {
        extractMessagingStyleText(extras, conversationTitle)?.let { return it }

        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!lines.isNullOrEmpty()) {
            return lines.takeLast(3).joinToString("\n") { it.toString() }
        }
        return extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            ?: ""
    }

    private fun extractMessagingStyleText(extras: Bundle, conversationTitle: String?): String? {
        @Suppress("DEPRECATION")
        val rawMessages: Array<out Parcelable>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }
        if (rawMessages.isNullOrEmpty()) return null

        val lines = rawMessages
            .mapNotNull { it as? Bundle }
            .takeLast(2)
            .mapNotNull { msg ->
                val msgText = msg.getCharSequence("text")?.toString()?.trim().orEmpty()
                if (msgText.isEmpty()) return@mapNotNull null
                val senderPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    msg.getParcelable("sender_person", Person::class.java)?.name?.toString()?.trim().orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    (msg.getParcelable("sender_person") as? Person)?.name?.toString()?.trim().orEmpty()
                }
                val sender = senderPerson.ifEmpty {
                    msg.getCharSequence("sender")?.toString()?.trim().orEmpty()
                }
                if (sender.isNotEmpty() && !conversationTitle.isNullOrBlank()) {
                    "$sender: $msgText"
                } else {
                    msgText
                }
            }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun resolvePackageSquircleIcon(pkg: String, notification: Notification): Bitmap? {
        pkgSquircleCache.get(pkg)?.let { return it }
        val appDrawable = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
            ?: runCatching { notification.smallIcon?.loadDrawable(this) }.getOrNull()
            ?: return null

        val squircle = runCatching { iconEngine.renderEventSquircleBitmap(appDrawable) }.getOrNull()
        if (squircle != null) {
            pkgSquircleCache.put(pkg, squircle)
        }
        return squircle
    }

    private fun extractLargeIcon(notification: Notification, extras: Bundle): Bitmap? {
        val targetPx = (42f * resources.displayMetrics.density).toInt().coerceIn(72, 128)
        val iconBitmap = runCatching {
            notification.getLargeIcon()?.loadDrawable(this)?.let { drawableToBitmap(it, targetPx) }
        }.getOrNull()
        if (iconBitmap != null) return iconBitmap

        @Suppress("DEPRECATION")
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
                    ?.let { downscaleIfNeeded(it, targetPx) }
                    ?: extras.getParcelable(Notification.EXTRA_LARGE_ICON, Icon::class.java)
                        ?.loadDrawable(this)?.let { drawableToBitmap(it, targetPx) }
            } else {
                (extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap)
                    ?.let { downscaleIfNeeded(it, targetPx) }
            }
        }.getOrNull()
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
        val bmp = createBitmap(targetW, targetH)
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
        return source.scale(w, h)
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
