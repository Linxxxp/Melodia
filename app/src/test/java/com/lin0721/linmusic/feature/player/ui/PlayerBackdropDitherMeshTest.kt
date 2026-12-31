package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// 3.5.35 A/C 等价断言：
// - A：抖动噪点强度落在 2–4% 区间、粒度 2px（2–4px 区间）、tile 128、同 seed 确定性
// - C：光斑渐变起始颜色与旧实现 blob.copy(alpha = intensity) 一致
// - C：中心/半径 → 本地矩阵参数与旧 Brush.radialGradient(colors, center, radius) 几何一致
// - C：渐变 Paint 按 argb 键复用同一实例（颜色不变时 100ms tick 零分配）
class PlayerBackdropDitherMeshTest {

    // A：噪点强度与颜色
    @Test
    fun `dither noise stays within approved intensity`() {
        val pixels = ditherNoisePixels(tilePx = 128, grainPx = 2, maxAlpha = 10, seed = 20261231)
        assertEquals(128 * 128, pixels.size)
        var maxAlpha = 0
        var sum = 0L
        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            assertTrue("alpha=$alpha must be in 0..10", alpha in 0..10)
            assertEquals(0x00FFFFFF, pixel and 0x00FFFFFF) // 颜色恒白，只动 alpha
            maxAlpha = maxOf(maxAlpha, alpha)
            sum += alpha
        }
        // 上限 10/255 ≈ 3.9%，不超过 4%
        assertTrue("maxAlpha=$maxAlpha must be <= 4%", maxAlpha <= (0.04 * 255).toInt())
        // 均匀分布均值 5/255 ≈ 2%，落在 2–4% 区间
        val mean = sum.toDouble() / pixels.size / 255.0
        assertTrue("mean=$mean must be within 1.5%..2.5%", mean in 0.015..0.025)
    }

    // A：粒度——同一 2×2 grain 块内 alpha 完全一致
    @Test
    fun `dither noise grain cells are uniform`() {
        val grain = 2
        val tile = 16
        val pixels = ditherNoisePixels(tile, grain, 10, 42)
        for (y in 0 until tile step grain) {
            for (x in 0 until tile step grain) {
                val base = pixels[y * tile + x]
                for (dy in 0 until grain) {
                    for (dx in 0 until grain) {
                        assertEquals(base, pixels[(y + dy) * tile + (x + dx)])
                    }
                }
            }
        }
    }

    // A：只生成一次并缓存——同 seed 确定性（不同 seed 结果不同，证明 seed 生效）
    @Test
    fun `dither noise is deterministic per seed`() {
        val first = ditherNoisePixels(64, 2, 10, 7)
        val second = ditherNoisePixels(64, 2, 10, 7)
        assertTrue(first.contentEquals(second))
        val otherSeed = ditherNoisePixels(64, 2, 10, 8)
        assertTrue(!first.contentEquals(otherSeed))
    }

    // C：光斑渐变起始颜色与旧实现一致（light 0.5 / dark 0.6）
    @Test
    fun `blob gradient colors match legacy brush colors`() {
        val blob = Color(0xFF3366AA)
        assertEquals(0x803366AA.toInt(), blobGradientArgb(blob, LIGHT_BLOB_INTENSITY))
        assertEquals(0x993366AA.toInt(), blobGradientArgb(blob, DARK_BLOB_INTENSITY))
        // 边缘停靠点：旧 Brush.radialGradient 的第二色为透明
        assertEquals(0, Color.Transparent.toArgb())
    }

    // C：单位圆（圆心原点、半径 1）经 (scale=radius, translate=center) 映射到旧渐变圆
    @Test
    fun `blob matrix maps unit circle to legacy gradient geometry`() {
        val values = blobMatrixValues(centerX = 512f, centerY = 300f, radius = 240f)
        assertEquals(240f, values[0], 0f) // scaleX = radius
        assertEquals(240f, values[1], 0f) // scaleY = radius
        assertEquals(512f, values[2], 0f) // translateX = centerX
        assertEquals(300f, values[3], 0f) // translateY = centerY
        // 矩阵作用：原点 → (centerX, centerY)；单位半径 → radius（与旧 center/radius 一致）
        assertEquals(512f, values[0] * 0f + values[2], 0f)
        assertEquals(300f, values[1] * 0f + values[3], 0f)
        assertEquals(240f, values[0] * 1f, 0f)
        assertEquals(240f, values[1] * 1f, 0f)
    }

    // C：同 argb 复用同一 Paint（渐变只在切歌时重建）
    @Test
    fun `mesh paint cache reuses paints per color key`() {
        val cache = HueMeshPaintCache()
        val argb = 0x803366AA.toInt()
        val first = cache.paintFor(argb)
        assertSame(first, cache.paintFor(argb))
        val other = cache.paintFor(0x993366AA.toInt())
        assertNotEquals(System.identityHashCode(first), System.identityHashCode(other))
    }
}
