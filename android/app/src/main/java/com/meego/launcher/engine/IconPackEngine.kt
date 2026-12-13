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
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.withClip
import androidx.palette.graphics.Palette
import com.meego.launcher.domain.model.MeeGoAppItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Module B: Off-thread N9 squircle icon engine with dynamic heap-bounded LruCache (maxMemory / 16),
 * density-exact downsampling (64dp grid icons, 32dp event icons), prompt intermediate Bitmap
 * recycling, white-plate elimination, and Palette tint extraction.
 */
@Stable
class IconPackEngine(context: Context) {

    companion object {
        private const val GRID_ICON_DP = 64f
        private const val EVENT_ICON_DP = 32f
        private const val FOREGROUND_ADAPTIVE_SCALE = 1.02f
        private const val LEGACY_GLYPH_RATIO = 0.62f
        private const val WHITE_LUMINANCE_THRESHOLD = 0.85f
        private const val CARD_TINT_CACHE_COUNT = 260
        private val UNSAFE_KEY_CHARS = Regex("[^a-zA-Z0-9._-]")

        fun buildCacheKey(packageName: String, className: String, versionCode: Long): String =
            "${packageName}_${className}_$versionCode"
                .replace(UNSAFE_KEY_CHARS, "_")
                .replace("..", "_")
    }

    private val appContext = context.applicationContext
    private val density = appContext.resources.displayMetrics.density
    private val gridIconSizePx = (GRID_ICON_DP * density).roundToInt().coerceIn(96, 192)
    private val eventIconSizePx = (EVENT_ICON_DP * density).roundToInt().coerceIn(64, 128)

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cacheDir = File(appContext.cacheDir, "squircles_v4_$gridIconSizePx").apply { mkdirs() }

    // Memory-bounded LruCache calculated from Runtime.getRuntime().maxMemory() / 16 (in KiB)
    private val memoryCacheKb = ((Runtime.getRuntime().maxMemory() / 16L) / 1024L)
        .toInt()
        .coerceIn(4096, 32768)

    private val memoryCache = object : LruCache<String, ImageBitmap>(memoryCacheKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }
    private val cardTintCache = LruCache<String, Color>(CARD_TINT_CACHE_COUNT)

    private val gridResources = RenderProfile(gridIconSizePx)
    private val eventResources = RenderProfile(eventIconSizePx)

    private class RenderProfile(val sizePx: Int) {
        val clipPath: Path = SquirclePath.buildAndroidPath(sizePx.toFloat(), inset = 1f)
        val specularPath: Path = SquirclePath.buildAndroidPath(sizePx.toFloat(), inset = 1.5f)
        val platePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                sizePx.toFloat(),
                0xFF262A30.toInt(),
                0xFF121417.toInt(),
                Shader.TileMode.CLAMP,
            )
        }
        val highlightPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            shader = LinearGradient(
                0f,
                0f,
                0f,
                sizePx * 0.45f,
                0x2EFFFFFF,
                0x00FFFFFF,
                Shader.TileMode.CLAMP,
            )
        }
        val shadowPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    }

    fun getMemoryCacheMaxKb(): Int = memoryCacheKb

    fun getCachedFromMemory(cacheKey: String): ImageBitmap? = memoryCache.get(cacheKey)

    fun getCachedCardTint(packageName: String): Color? = cardTintCache.get(packageName)

    /**
     * Pre-warms in-memory LruCache off the main thread so ApplicationsGrid scrolling
     * hits RAM synchronously with zero decode jank.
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
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null) {
                val img = decoded.asImageBitmap()
                memoryCache.put(cacheKey, img)
                schedulePaletteExtraction(pkg, decoded)
                return@withContext img
            }
        }

        val rawDrawable = runCatching { activityInfo.getBadgedIcon(0) }.getOrNull()
        val squircleBitmap = if (rawDrawable != null) {
            renderSquircleBitmap(rawDrawable, gridResources)
        } else {
            renderFallbackPlate(gridResources)
        }
        val imageBitmap = squircleBitmap.asImageBitmap()
        memoryCache.put(cacheKey, imageBitmap)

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

    fun renderEventSquircleBitmap(drawable: Drawable): Bitmap =
        renderSquircleBitmap(drawable, eventResources)

    fun renderSquircleBitmap(drawable: Drawable): Bitmap =
        renderSquircleBitmap(drawable, gridResources)

    private fun renderFallbackPlate(profile: RenderProfile): Bitmap {
        val output = createBitmap(profile.sizePx, profile.sizePx)
        val canvas = Canvas(output)
        canvas.withClip(profile.clipPath) {
            drawRect(0f, 0f, profile.sizePx.toFloat(), profile.sizePx.toFloat(), profile.platePaint)
        }
        canvas.drawPath(profile.specularPath, profile.highlightPaint)
        return output
    }

    private fun renderSquircleBitmap(drawable: Drawable, profile: RenderProfile): Bitmap {
        val sizePx = profile.sizePx
        val output = createBitmap(sizePx, sizePx)
        val canvas = Canvas(output)

        canvas.withClip(profile.clipPath) {
            if (drawable is AdaptiveIconDrawable) {
                val bgLuminance = drawable.background?.let { sampleDrawableLuminance(it) } ?: 0f
                val bgTransparent = drawable.background == null
                val replaceWithDarkPlate = bgTransparent || bgLuminance > WHITE_LUMINANCE_THRESHOLD

                if (replaceWithDarkPlate) {
                    drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), profile.platePaint)
                } else {
                    drawable.background?.let { bg ->
                        bg.setBounds(0, 0, sizePx, sizePx)
                        bg.draw(this)
                    }
                }

                drawable.foreground?.let { fg ->
                    val margin = ((sizePx * (FOREGROUND_ADAPTIVE_SCALE - 1f)) / 2f).toInt()
                    if (replaceWithDarkPlate) {
                        drawForegroundWithDropShadow(
                            canvas = this,
                            drawable = fg,
                            shadowPaint = profile.shadowPaint,
                            left = -margin,
                            top = -margin,
                            right = sizePx + margin,
                            bottom = sizePx + margin,
                        )
                    } else {
                        fg.setBounds(-margin, -margin, sizePx + margin, sizePx + margin)
                        fg.draw(this)
                    }
                }
            } else {
                val legacyWhiteBg = isWhiteFilledLegacyIcon(drawable)
                drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), profile.platePaint)
                if (legacyWhiteBg || drawable !is BitmapDrawable) {
                    val inset = ((sizePx * (1f - LEGACY_GLYPH_RATIO)) / 2f).toInt()
                    drawForegroundWithDropShadow(
                        canvas = this,
                        drawable = drawable,
                        shadowPaint = profile.shadowPaint,
                        left = inset,
                        top = inset,
                        right = sizePx - inset,
                        bottom = sizePx - inset,
                    )
                } else {
                    drawable.setBounds(0, 0, sizePx, sizePx)
                    drawable.draw(this)
                }
            }
        }

        canvas.drawPath(profile.specularPath, profile.highlightPaint)
        return output
    }

    private fun drawForegroundWithDropShadow(
        canvas: Canvas,
        drawable: Drawable,
        shadowPaint: Paint,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)
        val fgBitmap = createBitmap(w, h)
        try {
            val fgCanvas = Canvas(fgBitmap)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(fgCanvas)
            canvas.drawBitmap(fgBitmap, left.toFloat(), top + 3.0f, shadowPaint)
            canvas.drawBitmap(fgBitmap, left.toFloat(), top.toFloat(), null)
        } finally {
            fgBitmap.recycle()
        }
    }

    private fun sampleDrawableLuminance(drawable: Drawable): Float {
        val sampleSize = 32
        val bmp = createBitmap(sampleSize, sampleSize)
        return try {
            val c = Canvas(bmp)
            drawable.setBounds(0, 0, sampleSize, sampleSize)
            drawable.draw(c)

            var lumSum = 0f
            var count = 0
            for (y in 4 until sampleSize - 4 step 4) {
                for (x in 4 until sampleSize - 4 step 4) {
                    val p = bmp[x, y]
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
            if (count == 0) 0f else lumSum / count
        } finally {
            bmp.recycle()
        }
    }

    private fun isWhiteFilledLegacyIcon(drawable: Drawable): Boolean {
        val sampleSize = 32
        val bmp = createBitmap(sampleSize, sampleSize)
        return try {
            val c = Canvas(bmp)
            drawable.setBounds(0, 0, sampleSize, sampleSize)
            drawable.draw(c)
            val corners = listOf(
                bmp[2, 2],
                bmp[sampleSize - 3, 2],
                bmp[2, sampleSize - 3],
                bmp[sampleSize - 3, sampleSize - 3],
            )
            val whiteCorners = corners.count { p ->
                val a = (p ushr 24) and 0xFF
                val r = ((p ushr 16) and 0xFF) / 255f
                val g = ((p ushr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                a > 200 && (0.299f * r + 0.587f * g + 0.114f * b) > WHITE_LUMINANCE_THRESHOLD
            }
            whiteCorners >= 3
        } finally {
            bmp.recycle()
        }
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
