package com.meego.launcher.engine

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Module B: Off-thread N9 squircle icon masking and two-tier (memory + disk) caching engine.
 */
class IconPackEngine(private val context: Context) {

    companion object {
        private const val ICON_SIZE_PX = 128
        private const val FOREGROUND_SCALE = 1.15f
        private const val MEMORY_CACHE_COUNT = 180
    }

    private val cacheDir = File(context.cacheDir, "squircles").apply { mkdirs() }
    private val memoryCache = object : LruCache<String, ImageBitmap>(MEMORY_CACHE_COUNT) {}

    private val clipPath = SquirclePath.buildAndroidPath(ICON_SIZE_PX.toFloat(), inset = 1f)
    private val specularPath = SquirclePath.buildAndroidPath(ICON_SIZE_PX.toFloat(), inset = 1.5f)

    fun getCachedFromMemory(cacheKey: String): ImageBitmap? = memoryCache.get(cacheKey)

    suspend fun loadSquircleIcon(
        activityInfo: LauncherActivityInfo,
        versionCode: Long,
    ): ImageBitmap = withContext(Dispatchers.Default) {
        val pkg = activityInfo.componentName.packageName
        val cacheKey = "${pkg}_${activityInfo.componentName.className}_$versionCode"
            .replace('/', '_')
            .replace(':', '_')

        memoryCache.get(cacheKey)?.let { return@withContext it }

        val diskFile = File(cacheDir, "$cacheKey.png")
        if (diskFile.exists()) {
            BitmapFactory.decodeFile(diskFile.absolutePath)?.let { decoded ->
                val img = decoded.asImageBitmap()
                memoryCache.put(cacheKey, img)
                return@withContext img
            }
        }

        val rawDrawable = activityInfo.getBadgedIcon(0)
        val squircleBitmap = renderSquircleBitmap(rawDrawable)

        withContext(Dispatchers.IO) {
            runCatching {
                FileOutputStream(diskFile).use { out ->
                    squircleBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }

        val imageBitmap = squircleBitmap.asImageBitmap()
        memoryCache.put(cacheKey, imageBitmap)
        imageBitmap
    }

    fun renderSquircleBitmap(drawable: Drawable): Bitmap {
        val output = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val saveCount = canvas.save()

        canvas.clipPath(clipPath)

        if (drawable is AdaptiveIconDrawable) {
            drawable.background?.let { bg ->
                bg.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                bg.draw(canvas)
            }
            drawable.foreground?.let { fg ->
                val margin = ((ICON_SIZE_PX * (FOREGROUND_SCALE - 1f)) / 2f).toInt()
                fg.setBounds(-margin, -margin, ICON_SIZE_PX + margin, ICON_SIZE_PX + margin)
                fg.draw(canvas)
            }
        } else {
            // Fill dark base to eliminate alpha fringe on legacy icons
            canvas.drawColor(0xFF121212.toInt())
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                drawable.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                drawable.draw(canvas)
            } else {
                val inset = (ICON_SIZE_PX * 0.08f).toInt()
                drawable.setBounds(inset, inset, ICON_SIZE_PX - inset, ICON_SIZE_PX - inset)
                drawable.draw(canvas)
            }
        }

        canvas.restoreToCount(saveCount)

        // Subtle 1px top-edge specular inner highlight (#33FFFFFF -> #00FFFFFF)
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            shader = LinearGradient(
                0f,
                0f,
                0f,
                ICON_SIZE_PX * 0.55f,
                0x33FFFFFF,
                0x00FFFFFF,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(specularPath, highlightPaint)
        return output
    }
}
