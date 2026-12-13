package com.meego.launcher.engine

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory LRU cache of recent app window snapshots (360x640) keyed by packageName.
 */
object TaskSnapshotCache {
    private const val MAX_SNAPSHOTS = 15

    private val cache = object : LruCache<String, ImageBitmap>(MAX_SNAPSHOTS) {}

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    operator fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun put(packageName: String, snapshot: ImageBitmap) {
        cache.put(packageName, snapshot)
        _revision.value = _revision.value + 1
    }

    fun remove(packageName: String) {
        if (cache.remove(packageName) != null) {
            _revision.value = _revision.value + 1
        }
    }

    fun clear() {
        cache.evictAll()
        _revision.value = _revision.value + 1
    }
}
