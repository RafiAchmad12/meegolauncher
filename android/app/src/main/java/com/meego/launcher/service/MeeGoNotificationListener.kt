package com.meego.launcher.service

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.meego.launcher.domain.model.MediaPlaybackState
import com.meego.launcher.domain.model.MeeGoNotificationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Module C: Live notification & media playback engine backed by NotificationListenerService.
 */
class MeeGoNotificationListener : NotificationListenerService() {

    companion object {
        private val _notifications = MutableStateFlow<List<MeeGoNotificationItem>>(emptyList())
        val notifications: StateFlow<List<MeeGoNotificationItem>> = _notifications.asStateFlow()

        private val _mediaState = MutableStateFlow<MediaPlaybackState?>(null)
        val mediaState: StateFlow<MediaPlaybackState?> = _mediaState.asStateFlow()

        @Volatile
        private var instance: MeeGoNotificationListener? = null

        private val replyActions = ConcurrentHashMap<String, Pair<Notification.Action, RemoteInput>>()
        private var activeMediaController: MediaController? = null

        fun dismissNotification(key: String) {
            instance?.runCatching { cancelNotification(key) }
            _notifications.value = _notifications.value.filterNot { it.key == key }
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
    }

    private var mediaSessionManager: MediaSessionManager? = null
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindPrimaryController(controllers?.firstOrNull())
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishMediaState()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishMediaState()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        syncActiveNotifications()
        setupMediaSessionListener()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
        activeMediaController?.unregisterCallback(mediaCallback)
        activeMediaController = null
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        syncActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        syncActiveNotifications()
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
        val position = playback?.position ?: 0L
        val isPlaying = playback?.state == PlaybackState.STATE_PLAYING

        _mediaState.value = MediaPlaybackState(
            packageName = controller.packageName,
            title = title,
            artist = artist,
            album = album,
            isPlaying = isPlaying,
            positionMs = position,
            durationMs = duration,
            albumArt = art,
        )
    }

    private fun syncActiveNotifications() {
        val raw = runCatching { activeNotifications }.getOrNull() ?: return
        val pm = packageManager
        val existingReplies = _notifications.value.associate { it.key to it.replies }

        replyActions.clear()

        val items = raw
            .filter { sbn ->
                val flags = sbn.notification.flags
                val isSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
                val isSelf = sbn.packageName == packageName
                !isSummary && !isSelf
            }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                    ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null

                val appLabel = runCatching {
                    val ai = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(sbn.packageName)

                val replyPair = extractReplyAction(sbn.notification)
                if (replyPair != null) {
                    replyActions[sbn.key] = replyPair
                }

                MeeGoNotificationItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appLabel,
                    title = title.ifBlank { appLabel },
                    body = text,
                    postTimeMillis = sbn.postTime,
                    timeLabel = timeFormat.format(Date(sbn.postTime)),
                    isUnread = true,
                    canReply = replyPair != null,
                    contentIntent = sbn.notification.contentIntent,
                    replies = existingReplies[sbn.key].orEmpty(),
                )
            }

        _notifications.value = items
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
}
