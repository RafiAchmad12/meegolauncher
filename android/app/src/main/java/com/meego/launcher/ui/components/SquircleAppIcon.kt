package com.meego.launcher.ui.components

import android.content.pm.LauncherActivityInfo
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.SquirclePath
import com.meego.launcher.ui.theme.MeeGoColors
import kotlin.math.roundToInt

object SquircleShape : Shape {
    private val outlineCache = LruCache<Int, Outline.Generic>(24)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val sidePx = minOf(size.width, size.height).roundToInt().coerceAtLeast(2)
        outlineCache.get(sidePx)?.let { return it }
        val path = SquirclePath.buildAndroidPath(sidePx.toFloat(), inset = 0f).asComposePath()
        return Outline.Generic(path).also { outlineCache.put(sidePx, it) }
    }
}

@Composable
fun SquircleAppIcon(
    activityInfo: LauncherActivityInfo?,
    versionCode: Long,
    iconEngine: IconPackEngine,
    modifier: Modifier = Modifier,
    precomputedKey: String = "",
    size: Dp = 64.dp,
) {
    val cacheKey = precomputedKey.ifEmpty {
        if (activityInfo != null) {
            IconPackEngine.buildCacheKey(
                activityInfo.componentName.packageName,
                activityInfo.componentName.className,
                versionCode,
            )
        } else {
            ""
        }
    }

    val initial = remember(cacheKey) {
        if (cacheKey.isNotEmpty()) iconEngine.getCachedFromMemory(cacheKey) else null
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = initial, key1 = cacheKey) {
        if (value == null && activityInfo != null) {
            value = iconEngine.loadSquircleIcon(activityInfo, versionCode, cacheKey)
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .background(MeeGoColors.CardDarkSurface, shape = SquircleShape),
        )
    }
}
