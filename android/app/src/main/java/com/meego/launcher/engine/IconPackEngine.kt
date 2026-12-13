package com.meego.launcher.engine

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import androidx.palette.graphics.Palette
import com.meego.launcher.domain.model.MeeGoAppItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Module B: Off-thread N9 squircle icon masking, white-background elimination,
 * startup memory pre-warming, and non-blocking Palette tint extraction.
 */
class IconPackEngine(private val context: Context) {

    companion object {
        private const val ICON_SIZE_PX = 128
        private const val FOREGROUND_ADAPTIVE_SCALE = 1.02f
        private const val LEGACY_GLYPH_RATIO = 0.62f
        private const val WHITE_LUMINANCE_THRESHOLD = 0.85f
        private const val MEMORY_CACHE_COUNT = 260

        private val UNSAFE_KEY_CHARS = Regex("[^a-zA-Z0-9._-]")

        fun buildCacheKey(packageName: String, className: String, versionCode: Long): String =
            "${packageName}_${className}_$versionCode"
                .replace(UNSAFE_KEY_CHARS, "_")
                .replace("..", "_")
    }

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cacheDir = File(context.cacheDir, "squircles_v3").apply { mkdirs() }
    private val memoryCache = object : LruCache<String, ImageBitmap>(MEMORY_CACHE_COUNT) {}
    private val cardTintCache = LruCache<String, Color>(MEMORY_CACHE_COUNT)

    private val clipPath = SquirclePath.buildAndroidPath(ICON_SIZE_PX.toFloat(), inset = 1f)
    private val specularPath = SquirclePath.buildAndroidPath(ICON_SIZE_PX.toFloat(), inset = 1.5f)
    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f,
            0f,
            0f,
            ICON_SIZE_PX.toFloat(),
            0xFF262A30.toInt(),
            0xFF121417.toInt(),
            Shader.TileMode.CLAMP,
        )
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        shader = LinearGradient(
            0f,
            0f,
            0f,
            ICON_SIZE_PX * 0.45f,
            0x2EFFFFFF,
            0x00FFFFFF,
            Shader.TileMode.CLAMP,
        )
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        alpha = 0x59
        maskFilter = BlurMaskFilter(3.0f, BlurMaskFilter.Blur.NORMAL)
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    fun getCachedFromMemory(cacheKey: String): ImageBitmap? = memoryCache.get(cacheKey)

    fun getCachedCardTint(packageName: String): Color? = cardTintCache.get(packageName)

    /**
     * Pre-warms in-memory LruCache off the main thread so ApplicationsGrid scrolling
     * hits memory synchronously with zero decode jank.
     */
    suspend fun prewarmAll(
        apps: List<MeeGoAppItem>,
        infoResolver: (String) -> LauncherActivityInfo?,
    ) = withContext(Dispatchers.Default) {
        for (app in apps) {
            val key = app.iconCacheKey.ifEmpty {
                buildCacheKey(app.packageName, app.componentName.className, app.versionCode)
            }
            if (memoryCache.get(key) != null) continue
            val info = infoResolver(app.id) ?: continue
            runCatching { loadSquircleIcon(info, app.versionCode, key) }
        }
    }

    suspend fun loadSquircleIcon(
        activityInfo: LauncherActivityInfo,
        versionCode: Long,
        precomputedKey: String = "",
    ): ImageBitmap = withContext(Dispatchers.Default) {
        val pkg = activityInfo.componentName.packageName
        val cacheKey = precomputedKey.ifEmpty {
            buildCacheKey(pkg, activityInfo.componentName.className, versionCode)
        }

        memoryCache.get(cacheKey)?.let { return@withContext it }

        val diskFile = File(cacheDir, "$cacheKey.png")
        val safePath = runCatching {
            diskFile.canonicalPath.startsWith(cacheDir.canonicalPath + File.separator)
        }.getOrDefault(false)
        if (safePath && diskFile.exists()) {
            BitmapFactory.decodeFile(diskFile.absolutePath)?.let { decoded ->
                val img = decoded.asImageBitmap()
                memoryCache.put(cacheKey, img)
                schedulePaletteExtraction(pkg, decoded)
                return@withContext img
            }
        }

        val rawDrawable = activityInfo.getBadgedIcon(0)
        val squircleBitmap = renderSquircleBitmap(rawDrawable)
        val imageBitmap = squircleBitmap.asImageBitmap()
        memoryCache.put(cacheKey, imageBitmap)

        // Persist PNG & compute Palette asynchronously so UI scroll never stalls
        if (safePath) {
            backgroundScope.launch(Dispatchers.IO) {
                runCatching {
                    FileOutputStream(diskFile).use { out ->
                        squircleBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            }
        }
        schedulePaletteExtraction(pkg, squircleBitmap)

        imageBitmap
    }

    fun renderSquircleBitmap(drawable: Drawable): Bitmap {
        val output = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val saveCount = canvas.save()

        canvas.clipPath(clipPath)

        if (drawable is AdaptiveIconDrawable) {
            val bgLuminance = drawable.background?.let { sampleDrawableLuminance(it) } ?: 0f
            val bgTransparent = drawable.background == null
            val replaceWithDarkPlate = bgTransparent || bgLuminance > WHITE_LUMINANCE_THRESHOLD

            if (replaceWithDarkPlate) {
                drawHarmattanDarkPlate(canvas)
            } else {
                drawable.background?.let { bg ->
                    bg.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                    bg.draw(canvas)
                }
            }

            drawable.foreground?.let { fg ->
                val margin = ((ICON_SIZE_PX * (FOREGROUND_ADAPTIVE_SCALE - 1f)) / 2f).toInt()
                if (replaceWithDarkPlate) {
                    drawForegroundWithDropShadow(
                        canvas,
                        fg,
                        -margin,
                        -margin,
                        ICON_SIZE_PX + margin,
                        ICON_SIZE_PX + margin,
                    )
                } else {
                    fg.setBounds(-margin, -margin, ICON_SIZE_PX + margin, ICON_SIZE_PX + margin)
                    fg.draw(canvas)
                }
            }
        } else {
            val legacyWhiteBg = isWhiteFilledLegacyIcon(drawable)
            if (legacyWhiteBg || drawable !is BitmapDrawable) {
                drawHarmattanDarkPlate(canvas)
                val inset = ((ICON_SIZE_PX * (1f - LEGACY_GLYPH_RATIO)) / 2f).toInt()
                drawForegroundWithDropShadow(
                    canvas,
                    drawable,
                    inset,
                    inset,
                    ICON_SIZE_PX - inset,
                    ICON_SIZE_PX - inset,
                )
            } else {
                drawHarmattanDarkPlate(canvas)
                drawable.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                drawable.draw(canvas)
            }
        }

        canvas.restoreToCount(saveCount)

        // 1px inner top-edge specular rim (#FFFFFF at 18% alpha -> 0% alpha)
        canvas.drawPath(specularPath, highlightPaint)
        return output
    }

    private fun drawHarmattanDarkPlate(canvas: Canvas) {
        canvas.drawRect(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat(), platePaint)
    }

    private fun drawForegroundWithDropShadow(
        canvas: Canvas,
        drawable: Drawable,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)
        val fgBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fgCanvas = Canvas(fgBitmap)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(fgCanvas)

        canvas.drawBitmap(fgBitmap, left.toFloat(), top + 3.0f, shadowPaint)
        canvas.drawBitmap(fgBitmap, left.toFloat(), top.toFloat(), null)
        fgBitmap.recycle()
    }

    private fun sampleDrawableLuminance(drawable: Drawable): Float {
        val sampleSize = 32
        val bmp = Bitmap.createBitmap(sampleSize, sampleSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, sampleSize, sampleSize)
        drawable.draw(c)

        var lumSum = 0f
        var count = 0
        for (y in 4 until sampleSize - 4 step 4) {
            for (x in 4 until sampleSize - 4 step 4) {
                val p = bmp.getPixel(x, y)
                val a = (p ushr 24) and 0xFF
                if (a > 128) {
                    val r = ((p ushr 16) and 0xFF) / 255f
                    val g = ((p ushr 8) and 0xFF) / 255f
                    val b = (p and 0xFF) / 255f
                    lumSum += (0.299f * r + 0.587f * g + 0.114f * b)
                    count++
                }
            }
        }
        bmp.recycle()
        return if (count == 0) 0f else lumSum / count
    }

    private fun isWhiteFilledLegacyIcon(drawable: Drawable): Boolean {
        val sampleSize = 32
        val bmp = Bitmap.createBitmap(sampleSize, sampleSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, sampleSize, sampleSize)
        drawable.draw(c)
        val corners = listOf(
            bmp.getPixel(2, 2),
            bmp.getPixel(sampleSize - 3, 2),
            bmp.getPixel(2, sampleSize - 3),
            bmp.getPixel(sampleSize - 3, sampleSize - 3),
        )
        bmp.recycle()
        val whiteCorners = corners.count { p ->
            val a = (p ushr 24) and 0xFF
            val r = ((p ushr 16) and 0xFF) / 255f
            val g = ((p ushr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            a > 200 && (0.299f * r + 0.587f * g + 0.114f * b) > WHITE_LUMINANCE_THRESHOLD
        }
        return whiteCorners >= 3
    }

    private fun schedulePaletteExtraction(pkg: String, bmp: Bitmap) {
        if (cardTintCache.get(pkg) != null) return
        backgroundScope.launch {
            if (cardTintCache.get(pkg) != null) return@launch
            runCatching {
                val palette = Palette.from(bmp).maximumColorCount(8).generate()
                val rawRgb = palette.getDarkMutedColor(
                    palette.getDarkVibrantColor(
                        palette.getMutedColor(
                            palette.getDominantColor(0xFF14181F.toInt()),
                        ),
                    ),
                )
                val r = (((rawRgb ushr 16) and 0xFF) / 255f * 0.24f).coerceIn(0.05f, 0.16f)
                val g = (((rawRgb ushr 8) and 0xFF) / 255f * 0.24f).coerceIn(0.05f, 0.16f)
                val b = ((rawRgb and 0xFF) / 255f * 0.24f).coerceIn(0.05f, 0.18f)
                cardTintCache.put(pkg, Color(red = r, green = g, blue = b, alpha = 1f))
            }
        }
    }
}
