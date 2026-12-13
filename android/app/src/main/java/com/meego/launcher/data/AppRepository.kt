package com.meego.launcher.data

import android.app.ActivityOptions
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import androidx.compose.runtime.Stable
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.domain.model.OpenAppTask
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.IntentLauncher
import com.meego.launcher.engine.ShizukuBridge
import com.meego.launcher.engine.TaskSnapshotCache
import com.meego.launcher.service.MeeGoNotificationListener
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

@Stable
class AppRepository(
    context: Context,
    private val scope: CoroutineScope,
) {
    companion object {
        private const val PREFS_NAME = "meego_launcher_prefs"
        private const val KEY_PINNED_APPS = "pinned_apps"
        private const val KEY_CUSTOM_ORDER = "custom_app_order"
        private const val KEY_DISMISSED_TASKS = "dismissed_task_timestamps"
        private const val KEY_LAST_CLEAR_ALL = "last_clear_all_timestamp"
        private const val USAGE_LOOKBACK_MS = 1000L * 60 * 60 * 6
        private const val DISMISS_RETENTION_MS = 1000L * 60 * 60 * 24
        private const val DISMISS_GRACE_MS = 1500L
        private const val MAX_OPEN_TASKS = 12
    }

    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
    private val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
    private val packageManager = appContext.packageManager
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _apps = MutableStateFlow<ImmutableList<MeeGoAppItem>>(persistentListOf())
    val apps: StateFlow<ImmutableList<MeeGoAppItem>> = _apps.asStateFlow()

    private val _openTasks = MutableStateFlow<ImmutableList<OpenAppTask>>(persistentListOf())
    val openTasks: StateFlow<ImmutableList<OpenAppTask>> = _openTasks.asStateFlow()

    private val activityInfoMap = ConcurrentHashMap<String, LauncherActivityInfo>()
    private val dismissedTaskTimestamps = ConcurrentHashMap<String, Long>()
    @Volatile
    private var lastClearAllTimestamp: Long = 0L

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps()
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadApps()
        }
    }

    init {
        loadDismissedTimestamps()
        runCatching { launcherApps?.registerCallback(callback) }
        val profileFilter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                profileReceiver,
                profileFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        reloadApps()
    }

    fun dispose() {
        runCatching { launcherApps?.unregisterCallback(callback) }
        runCatching { appContext.unregisterReceiver(profileReceiver) }
    }

    fun getActivityInfo(appId: String): LauncherActivityInfo? = activityInfoMap[appId]

    fun reloadApps() {
        scope.launch(Dispatchers.IO) {
            val pinnedIds = prefs.getStringSet(KEY_PINNED_APPS, emptySet()).orEmpty()
            val savedOrder = prefs.getString(KEY_CUSTOM_ORDER, "")
                ?.split("|")
                ?.filter { it.isNotBlank() }
                .orEmpty()
                .withIndex()
                .associate { it.value to it.index }

            val primaryUser = Process.myUserHandle()
            val profiles = runCatching { launcherApps?.profiles }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: listOf(primaryUser)

            val freshMap = HashMap<String, LauncherActivityInfo>()
            val items = profiles.flatMap { profile ->
                val serial = if (profile == primaryUser) {
                    0L
                } else {
                    runCatching { userManager?.getSerialNumberForUser(profile) ?: profile.hashCode().toLong() }
                        .getOrDefault(profile.hashCode().toLong())
                }
                val activities = runCatching {
                    launcherApps?.getActivityList(null, profile)
                }.getOrNull().orEmpty()

                activities
                    .filter { it.componentName.packageName != appContext.packageName }
                    .map { info ->
                        val id = if (profile == primaryUser) {
                            "${info.componentName.packageName}/${info.componentName.className}"
                        } else {
                            "${serial}:${info.componentName.packageName}/${info.componentName.className}"
                        }
                        freshMap[id] = info
                        val pkgInfo = runCatching {
                            packageManager.getPackageInfo(info.componentName.packageName, 0)
                        }.getOrNull()
                        val versionCode = pkgInfo?.longVersionCode ?: 1L
                        val isSystem = ((pkgInfo?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0

                        MeeGoAppItem(
                            id = id,
                            label = runCatching { info.label.toString() }.getOrDefault(info.componentName.packageName),
                            packageName = info.componentName.packageName,
                            componentName = info.componentName,
                            userHandle = profile,
                            versionCode = versionCode,
                            iconCacheKey = IconPackEngine.buildCacheKey(
                                "${serial}_${info.componentName.packageName}",
                                info.componentName.className,
                                versionCode,
                            ),
                            pinned = pinnedIds.contains(id),
                            isSystemApp = isSystem,
                        )
                    }
            }
                .sortedWith(
                    compareByDescending<MeeGoAppItem> { it.pinned }
                        .thenBy { savedOrder[it.id] ?: Int.MAX_VALUE }
                        .thenBy { it.label.lowercase() },
                )
                .toImmutableList()

            activityInfoMap.clear()
            activityInfoMap.putAll(freshMap)
            _apps.value = items
            refreshOpenTasksInternal(items)
        }
    }

    fun moveApp(fromId: String, toId: String) {
        val list = _apps.value.toMutableList()
        val fromIdx = list.indexOfFirst { it.id == fromId }
        val toIdx = list.indexOfFirst { it.id == toId }
        if (fromIdx == -1 || toIdx == -1 || fromIdx == toIdx) return
        val moved = list.removeAt(fromIdx)
        list.add(toIdx, moved)
        _apps.value = list.toImmutableList()
        val serialized = list.joinToString("|") { it.id }
        scope.launch(Dispatchers.IO) {
            prefs.edit { putString(KEY_CUSTOM_ORDER, serialized) }
        }
    }

    fun refreshOpenTasks() {
        scope.launch(Dispatchers.IO) {
            refreshOpenTasksInternal(_apps.value)
        }
    }

    /**
     * Queries exact millisecond-accurate ACTIVITY_RESUMED events via UsageStatsManager
     * (Zero-Accessibility architecture) so Open Applications orders recent apps cleanly without
     * requiring AccessibilityService or resurrecting dismissed apps.
     */
    private suspend fun refreshOpenTasksInternal(allApps: List<MeeGoAppItem>) = withContext(Dispatchers.IO) {
        val primaryUser = Process.myUserHandle()
        val appByPkg = LinkedHashMap<String, MeeGoAppItem>(allApps.size)
        allApps.forEach { app ->
            val existing = appByPkg[app.packageName]
            if (existing == null || app.userHandle == primaryUser) {
                appByPkg[app.packageName] = app
            }
        }
        val usageStatsManager = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val now = System.currentTimeMillis()

        val lastActivityByPkg = HashMap<String, Long>()
        runCatching {
            val events = usageStatsManager?.queryEvents(now - USAGE_LOOKBACK_MS, now) ?: return@runCatching
            val event = UsageEvents.Event()
            @Suppress("DEPRECATION")
            val legacyFg = UsageEvents.Event.MOVE_TO_FOREGROUND
            @Suppress("DEPRECATION")
            val legacyBg = UsageEvents.Event.MOVE_TO_BACKGROUND
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val type = event.eventType
                if (type == UsageEvents.Event.ACTIVITY_RESUMED ||
                    type == UsageEvents.Event.ACTIVITY_PAUSED ||
                    type == legacyFg ||
                    type == legacyBg
                ) {
                    val pkg = event.packageName ?: continue
                    if (pkg == appContext.packageName || !appByPkg.containsKey(pkg)) continue
                    val prev = lastActivityByPkg[pkg] ?: 0L
                    if (event.timeStamp > prev) {
                        lastActivityByPkg[pkg] = event.timeStamp
                    }
                }
            }
        }

        val merged = LinkedHashMap<String, OpenAppTask>()
        val clearCutoff = lastClearAllTimestamp
        for (existing in _openTasks.value) {
            val cutoff = maxOf(dismissedTaskTimestamps[existing.packageName] ?: 0L, clearCutoff)
            if (existing.lastUsedMillis > cutoff) {
                merged[existing.packageName] = existing.copy(
                    lastActiveLabel = formatAge(now - existing.lastUsedMillis),
                )
            }
        }

        lastActivityByPkg.entries
            .asSequence()
            .filter { (pkg, ts) ->
                val cutoff = maxOf(dismissedTaskTimestamps[pkg] ?: 0L, clearCutoff)
                ts > 0L && ts > cutoff
            }
            .sortedByDescending { it.value }
            .take(MAX_OPEN_TASKS)
            .forEach { (pkg, ts) ->
                val app = appByPkg[pkg] ?: return@forEach
                val existing = merged[pkg]
                if (existing == null || ts > existing.lastUsedMillis) {
                    merged[pkg] = OpenAppTask(
                        id = "task_${app.packageName}",
                        packageName = app.packageName,
                        appName = app.label,
                        lastActiveLabel = formatAge(now - ts),
                        lastUsedMillis = ts,
                    )
                }
            }

        _openTasks.value = merged.values
            .sortedByDescending { it.lastUsedMillis }
            .take(MAX_OPEN_TASKS)
            .toImmutableList()
    }

    /**
     * Checks via UsageStatsManager whether a third-party app has recently come to the foreground.
     */
    fun detectRecentForegroundPackage(windowMs: Long = 10_000L): String? {
        return runCatching {
            val usm = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return null
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - windowMs, now) ?: return null
            val ev = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTs = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED && ev.timeStamp >= latestTs) {
                    latestTs = ev.timeStamp
                    latestPkg = ev.packageName
                }
            }
            latestPkg?.takeIf { it != appContext.packageName }
        }.getOrNull()
    }

    fun notifyPackageForegrounded(packageName: String) {
        if (packageName.isBlank() || packageName == appContext.packageName) return
        if (dismissedTaskTimestamps.remove(packageName) != null) {
            persistDismissedTimestampsAsync()
        }
        val match = _apps.value.firstOrNull { it.packageName == packageName } ?: return
        recordTaskLaunch(match)
    }

    fun launchApp(
        app: MeeGoAppItem,
        sourceView: View? = null,
        sourceBounds: Rect? = null,
    ) {
        if (dismissedTaskTimestamps.remove(app.packageName) != null) {
            persistDismissedTimestampsAsync()
        }
        val optsBundle = if (sourceView != null && sourceBounds != null &&
            sourceBounds.width() > 0 && sourceBounds.height() > 0
        ) {
            runCatching {
                ActivityOptions.makeClipRevealAnimation(
                    sourceView,
                    sourceBounds.left,
                    sourceBounds.top,
                    sourceBounds.width(),
                    sourceBounds.height(),
                ).toBundle()
            }.getOrNull()
        } else {
            null
        }
        runCatching {
            launcherApps?.startMainActivity(app.componentName, app.userHandle, sourceBounds, optsBundle)
        }
        recordTaskLaunch(app)
    }

    fun launchPackage(
        packageName: String,
        sourceView: View? = null,
        sourceBounds: Rect? = null,
    ) {
        val match = _apps.value.firstOrNull { it.packageName == packageName }
        if (match != null) {
            launchApp(match, sourceView, sourceBounds)
        } else {
            runCatching {
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    IntentLauncher.startActivitySafely(appContext, it)
                }
            }
        }
    }

    private fun recordTaskLaunch(app: MeeGoAppItem) {
        val now = System.currentTimeMillis()
        val newTask = OpenAppTask(
            id = "task_${app.packageName}",
            packageName = app.packageName,
            appName = app.label,
            lastActiveLabel = "Just now",
            lastUsedMillis = now,
        )
        _openTasks.value = (listOf(newTask) + _openTasks.value.filterNot { it.packageName == app.packageName })
            .take(MAX_OPEN_TASKS)
            .toImmutableList()
    }

    fun dismissTask(taskId: String) {
        val target = _openTasks.value.firstOrNull { it.id == taskId } ?: return
        dismissedTaskTimestamps[target.packageName] = System.currentTimeMillis() + DISMISS_GRACE_MS
        _openTasks.value = _openTasks.value.filterNot { it.id == taskId }.toImmutableList()
        TaskSnapshotCache.remove(target.packageName)
        MeeGoNotificationListener.stopMediaForPackage(target.packageName)
        persistDismissedTimestampsAsync()
        scope.launch(Dispatchers.IO) {
            ShizukuBridge.forceStopPackage(target.packageName)
        }
    }

    fun clearAllTasks() {
        val stamp = System.currentTimeMillis() + DISMISS_GRACE_MS
        lastClearAllTimestamp = stamp
        val packages = _openTasks.value.map { it.packageName }
        packages.forEach { dismissedTaskTimestamps[it] = stamp }
        _openTasks.value = persistentListOf()
        TaskSnapshotCache.clear()
        packages.forEach { MeeGoNotificationListener.stopMediaForPackage(it) }
        persistDismissedTimestampsAsync()
        scope.launch(Dispatchers.IO) {
            prefs.edit { putLong(KEY_LAST_CLEAR_ALL, stamp) }
            packages.forEach { pkg ->
                ShizukuBridge.forceStopPackage(pkg)
            }
        }
    }

    private fun loadDismissedTimestamps() {
        val cutoff = System.currentTimeMillis() - DISMISS_RETENTION_MS
        lastClearAllTimestamp = prefs.getLong(KEY_LAST_CLEAR_ALL, 0L)
        val raw = prefs.getString(KEY_DISMISSED_TASKS, "").orEmpty()
        if (raw.isBlank()) return
        raw.split("|").forEach { entry ->
            val sep = entry.indexOf('=')
            if (sep > 0) {
                val pkg = entry.substring(0, sep)
                val ts = entry.substring(sep + 1).toLongOrNull() ?: 0L
                if (ts > cutoff) {
                    dismissedTaskTimestamps[pkg] = ts
                }
            }
        }
    }

    private fun persistDismissedTimestampsAsync() {
        val cutoff = System.currentTimeMillis() - DISMISS_RETENTION_MS
        val snapshot = dismissedTaskTimestamps.entries
            .filter { it.value > cutoff }
            .joinToString("|") { "${it.key}=${it.value}" }
        scope.launch(Dispatchers.IO) {
            prefs.edit { putString(KEY_DISMISSED_TASKS, snapshot) }
        }
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        IntentLauncher.startActivitySafely(appContext, intent)
    }

    private fun formatAge(deltaMs: Long): String {
        val mins = (deltaMs / 60_000L).coerceAtLeast(0L)
        return when {
            mins < 1L -> "Just now"
            mins < 60L -> "${mins}m ago"
            else -> "${mins / 60L}h ago"
        }
    }
}
