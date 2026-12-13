package com.meego.launcher.ui.components

import android.content.pm.LauncherActivityInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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

private object SquircleComposeShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val side = minOf(size.width, size.height)
        val path = SquirclePath.buildAndroidPath(side, inset = 0f).asComposePath()
        return Outline.Generic(path)
    }
}

@Composable
fun SquircleAppIcon(
    activityInfo: LauncherActivityInfo?,
    versionCode: Long,
    iconEngine: IconPackEngine,
    size: Dp = 58.dp,
    modifier: Modifier = Modifier,
) {
    val cacheKey = if (activityInfo != null) {
        "${activityInfo.componentName.packageName}_${activityInfo.componentName.className}_$versionCode"
            .replace('/', '_')
            .replace(':', '_')
    } else {
        ""
    }

    val initial = if (cacheKey.isNotEmpty()) iconEngine.getCachedFromMemory(cacheKey) else null
    val bitmap by produceState<ImageBitmap?>(initialValue = initial, key1 = cacheKey) {
        if (value == null && activityInfo != null) {
            value = iconEngine.loadSquircleIcon(activityInfo, versionCode)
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
                .background(MeeGoColors.SurfaceCard, shape = SquircleComposeShape),
        )
    }
}
