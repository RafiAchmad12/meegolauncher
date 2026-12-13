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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Module B: Off-thread N9 squircle icon masking and two-tier (memory + disk) caching engine.
 * Implements micro-tactile shading: vertical base lighting, #40FFFFFF top rim specular highlight,
 * and subtle downward symbol depth.
 */
class IconPackEngine(private val context: Context) {

    companion object {
        private const val ICON_SIZE_PX = 128
        private const val FOREGROUND_SCALE = 1.15f
        private const val MEMORY_CACHE_COUNT = 200
    }

    private val cacheDir = File(context.cacheDir, "squircles_v2").apply { mkdirs() }
    private val memoryCache = object : LruCache<String, ImageBitmap>(MEMORY_CACHE_COUNT) {}
    private val accentColorCache = LruCache<String, Color>(MEMORY_CACHE_COUNT)

    private val clipPath = SquirclePath.buildAndroidPath(ICON_SIZE_PX.toFloat(), inset = 1f)
    private val specularPath = SquirclePath.buildAndroidPath(ICON_SIZE_PX.toFloat(), inset = 1.5f)

    fun getCachedFromMemory(cacheKey: String): ImageBitmap? = memoryCache.get(cacheKey)

    fun getCachedAccentColor(packageName: String): Color? = accentColorCache.get(packageName)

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
                cacheAccentColor(pkg, decoded)
                val img = decoded.asImageBitmap()
                memoryCache.put(cacheKey, img)
                return@withContext img
            }
        }

        val rawDrawable = activityInfo.getBadgedIcon(0)
        val squircleBitmap = renderSquircleBitmap(rawDrawable)
        cacheAccentColor(pkg, squircleBitmap)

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
            // Subtle vertical polycarbonate gradient base (10% lighter top, 10% darker bottom)
            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    ICON_SIZE_PX.toFloat(),
                    0xFF262626.toInt(),
                    0xFF101010.toInt(),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat(), basePaint)

            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                drawable.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                drawable.draw(canvas)
            } else {
                // Centered symbol occupying ~62% of squircle width with subtle downward shadow
                val inset = (ICON_SIZE_PX * 0.19f).toInt()
                canvas.save()
                canvas.translate(0f, 2f)
                drawable.alpha = 77 // ~30% downward shadow
                drawable.setBounds(inset, inset, ICON_SIZE_PX - inset, ICON_SIZE_PX - inset)
                drawable.draw(canvas)
                canvas.restore()

                drawable.alpha = 255
                drawable.setBounds(inset, inset, ICON_SIZE_PX - inset, ICON_SIZE_PX - inset)
                drawable.draw(canvas)
            }
        }

        // Subtle micro-tactile vertical sheen across the polycarbonate surface
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                ICON_SIZE_PX.toFloat(),
                0x1AFFFFFF,
                0x1A000000,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat(), sheenPaint)

        canvas.restoreToCount(saveCount)

        // Top rim specular highlight: #40FFFFFF fading to #00FFFFFF halfway down
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            shader = LinearGradient(
                0f,
                0f,
                0f,
                ICON_SIZE_PX * 0.50f,
                0x40FFFFFF,
                0x00FFFFFF,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(specularPath, highlightPaint)
        return output
    }

    private fun cacheAccentColor(pkg: String, bmp: Bitmap) {
        if (accentColorCache.get(pkg) != null) return
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val step = 12
        for (y in 20 until ICON_SIZE_PX - 20 step step) {
            for (x in 20 until ICON_SIZE_PX - 20 step step) {
                val pixel = bmp.getPixel(x, y)
                val a = (pixel ushr 24) and 0xFF
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                // Favor saturated/non-black pixels for mini header tinting
                if (a > 200 && (r + g + b) > 75 && (r + g + b) < 700) {
                    rSum += r
                    gSum += g
                    bSum += b
                    count++
                }
            }
        }
        val color = if (count > 0) {
            Color(
                red = ((rSum / count) / 255f).coerceIn(0.08f, 0.72f),
                green = ((gSum / count) / 255f).coerceIn(0.08f, 0.72f),
                blue = ((bSum / count) / 255f).coerceIn(0.08f, 0.72f),
                alpha = 1f,
            )
        } else {
            Color(0xFF1F1F1F)
        }
        accentColorCache.put(pkg, color)
    }
}
