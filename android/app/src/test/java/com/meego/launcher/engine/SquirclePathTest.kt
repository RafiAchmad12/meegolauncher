package com.meego.launcher.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class SquirclePathTest {

    @Test
    fun samplePoints_satisfySuperellipseEquation() {
        val size = 100f
        val half = size / 2f
        val points = SquirclePath.samplePoints(size = size, inset = 0f, exponent = 4.2, steps = 64)

        assertEquals(64, points.size)
        for ((x, y) in points) {
            val nx = abs((x - half) / half).toDouble().pow(4.2)
            val ny = abs((y - half) / half).toDouble().pow(4.2)
            assertEquals(1.0, nx + ny, 0.005)
        }
    }

    @Test
    fun samplePoints_stayInsideBoundsWithInset() {
        val size = 128f
        val inset = 2f
        val points = SquirclePath.samplePoints(size = size, inset = inset)
        assertTrue(points.all { (x, y) -> x in inset..(size - inset) && y in inset..(size - inset) })
    }
}
