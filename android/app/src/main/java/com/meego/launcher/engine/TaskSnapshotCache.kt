package com.meego.launcher.engine

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory LRU cache of recent app window snapshots scaled to true device aspect ratio,
 * keyed by packageName with capture timestamps for zero-latency Home edge-swipe checks.
 */
object TaskSnapshotCache {
    private const val MAX_SNAPSHOTS = 15

    private val cache = object : LruCache<String, ImageBitmap>(MAX_SNAPSHOTS) {}
    private val capturedAtMs = ConcurrentHashMap<String, Long>()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    operator fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun lastCapturedAt(packageName: String): Long = capturedAtMs[packageName] ?: 0L

    fun put(packageName: String, snapshot: ImageBitmap) {
        cache.put(packageName, snapshot)
        capturedAtMs[packageName] = System.currentTimeMillis()
        _revision.value = _revision.value + 1
    }

    fun remove(packageName: String) {
        capturedAtMs.remove(packageName)
        if (cache.remove(packageName) != null) {
            _revision.value = _revision.value + 1
        }
    }

    fun clear() {
        cache.evictAll()
        capturedAtMs.clear()
        _revision.value = _revision.value + 1
    }
}
