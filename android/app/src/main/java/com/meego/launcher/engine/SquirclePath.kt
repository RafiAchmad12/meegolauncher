package com.meego.launcher.engine

import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Generates Nokia N9 PR1.3 continuous superellipse squircle paths:
 * |x/a|^n + |y/b|^n = 1, where n = 4.15.
 */
object SquirclePath {
    const val DEFAULT_EXPONENT = 4.15

    fun samplePoints(
        size: Float,
        inset: Float = 0f,
        exponent: Double = DEFAULT_EXPONENT,
        steps: Int = 96,
    ): List<Pair<Float, Float>> {
        val half = size / 2f
        val radius = (half - inset).coerceAtLeast(1f)
        val power = 2.0 / exponent

        return List(steps) { i ->
            val theta = (i.toDouble() / steps) * 2.0 * PI
            val cosT = cos(theta)
            val sinT = sin(theta)
            val x = half + radius * (sign(cosT) * abs(cosT).pow(power)).toFloat()
            val y = half + radius * (sign(sinT) * abs(sinT).pow(power)).toFloat()
            x to y
        }
    }

    fun buildAndroidPath(
        size: Float,
        inset: Float = 0f,
        exponent: Double = DEFAULT_EXPONENT,
        steps: Int = 96,
    ): Path {
        val pts = samplePoints(size, inset, exponent, steps)
        return Path().apply {
            pts.forEachIndexed { index, (x, y) ->
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }
}
