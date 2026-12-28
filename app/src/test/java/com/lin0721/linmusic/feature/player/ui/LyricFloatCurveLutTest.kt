package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

// 浮动曲线查表的精度与一致性：LUT 与解析曲线最大误差 < 0.001（观感零变化），且端点严格闭合
class LyricFloatCurveLutTest {

    private fun direct(progress: Float): Float {
        // 标准三次贝塞尔（0,0,.58,1）：x(t) = A t³ + B t² + C t 在 [0,1] 单调增，
        // 二分法解参数 t，再代入 y(t) = ay t³ + by t² + cy t
        val x = progress.toDouble()
        if (!(x > 0.0 && x < 1.0)) return x.coerceIn(0.0, 1.0).toFloat()
        val x1 = 0.0; val y1 = 0.0; val x2 = 0.58; val y2 = 1.0
        val a = 1.0 - 3.0 * x2 + 3.0 * x1
        val b = 3.0 * x2 - 6.0 * x1
        val c = 3.0 * x1
        var lo = 0.0; var hi = 1.0
        repeat(60) {
            val mid = (lo + hi) / 2.0
            if (((a * mid + b) * mid + c) * mid < x) lo = mid else hi = mid
        }
        val t = (lo + hi) / 2.0
        val ay = 1.0 - 3.0 * y2 + 3.0 * y1
        val by = 3.0 * y2 - 6.0 * y1
        val cy = 3.0 * y1
        return (((ay * t + by) * t + cy) * t).toFloat()
    }

    @Test
    fun `lut matches analytic curve within 0_001`() {
        var maxError = 0f
        var i = 0
        while (i <= 4096) {
            val p = i / 4096f
            maxError = maxOf(maxError, abs(lineEaseOut(p) - direct(p)))
            i += 7
        }
        assertTrue("maxError=$maxError", maxError < 0.001f)
        // 端点闭合：0 → 0、1 → 1
        assertTrue(abs(lineEaseOut(0f)) < 1e-4f)
        assertTrue(abs(lineEaseOut(1f) - 1f) < 1e-4f)
    }

    @Test
    fun `lut is monotonic non decreasing`() {
        var prev = -1f
        for (i in 0..FloatCurveLutSize) {
            assertTrue(FloatCurveLut[i] >= prev - 1e-6f)
            prev = FloatCurveLut[i]
        }
    }
}
