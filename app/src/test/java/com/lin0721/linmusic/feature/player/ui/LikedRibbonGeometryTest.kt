package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

// 红心丝带几何：外侧长边贴封面边框内沿，带身朝封面内侧展开，端点不探出裁切区也不压圆角
class LikedRibbonGeometryTest {

    @Test
    fun `outer long edge hugs inner frame and band extends inward`() {
        val width = 300f
        val height = 300f
        val cornerRadius = 42f // 14dp * 3
        val frameInset = 3f // 1dp * 3
        val g = computeLikedRibbonGeometry(
            width = width,
            height = height,
            side = 300f,
            cornerRadiusPx = cornerRadius,
            frameInsetPx = frameInset
        )
        assertNotNull(g)
        g!!
        // 外侧长边两端分别落在顶边/右边框内沿（描边内侧 1dp）
        assertEquals(frameInset, g.outerStartY, 0.001f)
        assertEquals(width - frameInset, g.outerEndX, 0.001f)
        // 外沿两端距右上角沿直边距离相等，且不压圆角（>= 圆角半径）
        val startDistanceFromCorner = width - g.outerStartX
        val endDistanceFromCorner = g.outerEndY
        assertEquals(startDistanceFromCorner, endDistanceFromCorner, 0.001f)
        assertTrue(startDistanceFromCorner >= cornerRadius)
        // 外沿方向为 45° 斜切，法向指向封面内侧（dx>0, dy>0 时 nx<0, ny>0）
        assertEquals(-1f / sqrt(2f), g.inwardNormalX, 0.001f)
        assertEquals(1f / sqrt(2f), g.inwardNormalY, 0.001f)
        assertTrue(g.bandWidth > 0f)
        // 带身只向封面内侧展开：外侧长边固定，内侧长边沿法向偏移 bandWidth
        assertEquals(width - g.outerEndX, frameInset, 0.001f)
        forEachVertex(g) { x, y ->
            assertTrue("x=$x 应在边框内沿以内", x >= frameInset - 0.001f && x <= width - frameInset + 0.001f)
            assertTrue("y=$y 应在边框内沿以内", y >= frameInset - 0.001f && y <= height - frameInset + 0.001f)
        }
    }

    @Test
    fun `ribbon is shorter and shifted toward corner compared to old centerline`() {
        val g = computeLikedRibbonGeometry(
            width = 300f,
            height = 300f,
            side = 300f,
            cornerRadiusPx = 42f,
            frameInsetPx = 3f
        )!!
        // 基线中心线距角点 0.34*side=102；新外沿距角点 0.24*side=72，整体更靠近边角
        val span = 300f - g.outerStartX
        assertEquals(300f * LIKED_RIBBON_SPAN_RATIO, span, 0.001f)
        assertTrue(span < 300f * 0.34f)
        // 新丝带外沿对角线长度也比基线中心线长度 0.34*side*sqrt(2) 短
        val outerLength = hypot(g.outerEndX - g.outerStartX, g.outerEndY - g.outerStartY)
        assertTrue(outerLength < 300f * 0.34f * sqrt(2f))
        // 带身宽度比例保持不变
        assertEquals(300f * LIKED_RIBBON_WIDTH_RATIO, g.bandWidth, 0.001f)
    }

    @Test
    fun `small cover clamps span to stay outside rounded corner`() {
        // 极小封面：比例 span 小于圆角半径时，以圆角半径兜底，避免丝带压进圆角
        val width = 80f
        val g = computeLikedRibbonGeometry(
            width = width,
            height = width,
            side = width,
            cornerRadiusPx = 30f,
            frameInsetPx = 2f,
            spanRatio = 0.1f
        )!!
        val span = width - g.outerStartX
        assertTrue(span >= 30f)
        assertTrue(g.outerStartX >= 0f)
        assertTrue(g.outerEndY <= width)
        forEachVertex(g) { x, y ->
            assertTrue(x >= 0f && x <= width)
            assertTrue(y >= 0f && y <= width)
        }
    }

    @Test
    fun `non square canvas keeps every vertex inside the frame`() {
        for ((width, height) in listOf(360f to 300f, 300f to 360f)) {
            val g = computeLikedRibbonGeometry(
                width = width,
                height = height,
                side = minOf(width, height),
                cornerRadiusPx = 42f,
                frameInsetPx = 3f
            )!!
            forEachVertex(g) { x, y ->
                assertTrue("x=$x width=$width", x >= 3f - 0.001f && x <= width - 3f + 0.001f)
                assertTrue("y=$y height=$height", y >= 3f - 0.001f && y <= height - 3f + 0.001f)
            }
        }
    }

    @Test
    fun `degenerate size returns null`() {
        assertNull(computeLikedRibbonGeometry(0f, 300f, 0f, 42f, 3f))
        assertNull(computeLikedRibbonGeometry(300f, 0f, 0f, 42f, 3f))
        // 外沿被撑满到边框内沿、剩余空间不足以容纳带身时不绘制，避免顶点越过裁切区
        assertNull(computeLikedRibbonGeometry(40f, 40f, 40f, 20f, 3f, spanRatio = 1f))
    }

    private fun forEachVertex(g: LikedRibbonGeometry, assertVertex: (Float, Float) -> Unit) {
        val band = g.bandWidth
        assertVertex(g.outerStartX, g.outerStartY)
        assertVertex(g.outerEndX, g.outerEndY)
        assertVertex(
            g.outerStartX + g.inwardNormalX * band,
            g.outerStartY + g.inwardNormalY * band
        )
        assertVertex(
            g.outerEndX + g.inwardNormalX * band,
            g.outerEndY + g.inwardNormalY * band
        )
    }
}
