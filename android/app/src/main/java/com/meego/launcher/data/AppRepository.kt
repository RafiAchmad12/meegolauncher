package com.meego.launcher.data

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.domain.model.OpenAppTask
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.ShizukuBridge
import com.meego.launcher.engine.TaskSnapshotCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class AppRepository(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    private val packageManager = context.packageManager
    private val prefs = context.getSharedPreferences("meego_launcher_prefs", Context.MODE_PRIVATE)

    private val _apps = MutableStateFlow<List<MeeGoAppItem>>(emptyList())
    val apps: StateFlow<List<MeeGoAppItem>> = _apps.asStateFlow()

    private val _openTasks = MutableStateFlow<List<OpenAppTask>>(emptyList())
    val openTasks: StateFlow<List<OpenAppTask>> = _openTasks.asStateFlow()

    private val activityInfoMap = ConcurrentHashMap<String, LauncherActivityInfo>()
    private val dismissedTaskTimestamps = ConcurrentHashMap<String, Long>()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps()
    }

    init {
        launcherApps.registerCallback(callback)
        reloadApps()
    }

    fun dispose() {
        runCatching { launcherApps.unregisterCallback(callback) }
    }

    fun getActivityInfo(appId: String): LauncherActivityInfo? = activityInfoMap[appId]

    fun reloadApps() {
        scope.launch(Dispatchers.IO) {
            val pinnedIds = prefs.getStringSet("pinned_apps", emptySet()).orEmpty()
            val savedOrder = prefs.getString("custom_app_order", "")
                ?.split("|")
                ?.filter { it.isNotBlank() }
                .orEmpty()
                .withIndex()
                .associate { it.value to it.index }

            val user = Process.myUserHandle()
            val activities = launcherApps.getActivityList(null, user)

            val items = activities
                .filter { it.componentName.packageName != context.packageName }
                .map { info ->
                    val id = "${info.componentName.packageName}/${info.componentName.className}"
                    activityInfoMap[id] = info
                    val pkgInfo = runCatching {
                        packageManager.getPackageInfo(info.componentName.packageName, 0)
                    }.getOrNull()
                    val versionCode = pkgInfo?.longVersionCode ?: 1L
                    val isSystem = ((pkgInfo?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0

                    MeeGoAppItem(
                        id = id,
                        label = info.label.toString(),
                        packageName = info.componentName.packageName,
                        componentName = info.componentName,
                        userHandle = user,
                        versionCode = versionCode,
                        iconCacheKey = IconPackEngine.buildCacheKey(
                            info.componentName.packageName,
                            info.componentName.className,
                            versionCode,
                        ),
                        pinned = pinnedIds.contains(id),
                        isSystemApp = isSystem,
                    )
                }
                .sortedWith(
                    compareByDescending<MeeGoAppItem> { it.pinned }
                        .thenBy { savedOrder[it.id] ?: Int.MAX_VALUE }
                        .thenBy { it.label.lowercase() },
                )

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
        _apps.value = list
        val serialized = list.joinToString("|") { it.id }
        scope.launch(Dispatchers.IO) {
            prefs.edit().putString("custom_app_order", serialized).apply()
        }
    }

    fun swapAppsOrder(fromId: String, toId: String) = moveApp(fromId, toId)

    fun refreshOpenTasks() {
        scope.launch(Dispatchers.IO) {
            refreshOpenTasksInternal(_apps.value)
        }
    }

    private suspend fun refreshOpenTasksInternal(allApps: List<MeeGoAppItem>) = withContext(Dispatchers.IO) {
        val appByPkg = allApps.associateBy { it.packageName }
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val now = System.currentTimeMillis()
        val stats = usageStatsManager
            ?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 1000L * 60 * 60 * 12, now)
            .orEmpty()
            .filter {
                val dismissedAt = dismissedTaskTimestamps[it.packageName] ?: 0L
                it.lastTimeUsed > 0L &&
                    it.lastTimeUsed > dismissedAt &&
                    it.packageName != context.packageName &&
                    appByPkg.containsKey(it.packageName)
            }
            .sortedByDescending { it.lastTimeUsed }
            .distinctBy { it.packageName }
            .take(12)

        val merged = LinkedHashMap<String, OpenAppTask>()
        for (existing in _openTasks.value) {
            val dismissedAt = dismissedTaskTimestamps[existing.packageName] ?: 0L
            if (existing.lastUsedMillis > dismissedAt) {
                merged[existing.packageName] = existing
            }
        }
        for (s in stats) {
            val app = appByPkg[s.packageName] ?: continue
            val existing = merged[s.packageName]
            if (existing == null || s.lastTimeUsed > existing.lastUsedMillis) {
                merged[s.packageName] = OpenAppTask(
                    id = "task_${app.packageName}",
                    packageName = app.packageName,
                    appName = app.label,
                    previewTitle = app.label,
                    previewDetail = app.packageName,
                    lastActiveLabel = formatAge(now - s.lastTimeUsed),
                    lastUsedMillis = s.lastTimeUsed,
                )
            }
        }

        _openTasks.value = merged.values.sortedByDescending { it.lastUsedMillis }
    }

    fun launchApp(
        app: MeeGoAppItem,
        sourceView: View? = null,
        sourceBounds: Rect? = null,
    ) {
        dismissedTaskTimestamps.remove(app.packageName)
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
            launcherApps.startMainActivity(app.componentName, app.userHandle, sourceBounds, optsBundle)
        }
        recordTaskLaunch(app)
    }

    fun launchPackage(
        packageName: String,
        sourceView: View? = null,
        sourceBounds: Rect? = null,
    ) {
        val match = _apps.value.firstOrNull { it.packageName == packageName } ?: return
        launchApp(match, sourceView, sourceBounds)
    }

    private fun recordTaskLaunch(app: MeeGoAppItem) {
        val now = System.currentTimeMillis()
        val newTask = OpenAppTask(
            id = "task_${app.packageName}",
            packageName = app.packageName,
            appName = app.label,
            previewTitle = app.label,
            previewDetail = app.packageName,
            lastActiveLabel = "Just now",
            lastUsedMillis = now,
        )
        _openTasks.value = listOf(newTask) + _openTasks.value.filterNot { it.packageName == app.packageName }
    }

    fun dismissTask(taskId: String) {
        val target = _openTasks.value.firstOrNull { it.id == taskId } ?: return
        dismissedTaskTimestamps[target.packageName] = System.currentTimeMillis()
        _openTasks.value = _openTasks.value.filterNot { it.id == taskId }
        TaskSnapshotCache.remove(target.packageName)
        scope.launch(Dispatchers.IO) {
            if (!ShizukuBridge.forceStopPackage(target.packageName)) {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                runCatching { am?.killBackgroundProcesses(target.packageName) }
            }
        }
    }

    fun clearAllTasks() {
        val now = System.currentTimeMillis()
        val packages = _openTasks.value.map { it.packageName }
        packages.forEach { dismissedTaskTimestamps[it] = now }
        _openTasks.value = emptyList()
        TaskSnapshotCache.clear()
        scope.launch(Dispatchers.IO) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            packages.forEach { pkg ->
                if (!ShizukuBridge.forceStopPackage(pkg)) {
                    runCatching { am?.killBackgroundProcesses(pkg) }
                }
            }
        }
    }

    fun togglePin(appId: String) {
        val current = prefs.getStringSet("pinned_apps", emptySet()).orEmpty().toMutableSet()
        if (current.contains(appId)) current.remove(appId) else current.add(appId)
        prefs.edit().putStringSet("pinned_apps", current).apply()
        reloadApps()
    }

    fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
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
