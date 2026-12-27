package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

// 红心丝带几何：外侧长边贴封面边框内沿，带身朝封面内侧展开，两端沿顶边/右边框内沿切齐
class LikedRibbonGeometryTest {

    @Test
    fun `outer long edge hugs inner frame and band extends inward`() {
        val width = 900f
        val height = 900f
        val cornerRadius = 42f // 14dp * 3
        val frameInset = 3f // 1dp * 3
        val g = computeLikedRibbonGeometry(
            width = width,
            height = height,
            side = 900f,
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
        assertTrue(startDistanceFromCorner > cornerRadius)
        // 外沿方向为 45° 斜切，法向指向封面内侧（dx>0, dy>0 时 nx<0, ny>0）
        assertEquals(-1f / sqrt(2f), g.inwardNormalX, 0.001f)
        assertEquals(1f / sqrt(2f), g.inwardNormalY, 0.001f)
        // 带身宽度比例保持不变，且此尺寸下不受裁切钳制
        assertEquals(900f * LIKED_RIBBON_WIDTH_RATIO, g.bandWidth, 0.001f)
        // 内侧长边与外侧长边平行
        val outerDx = g.outerEndX - g.outerStartX
        val outerDy = g.outerEndY - g.outerStartY
        val innerDx = g.innerEndX - g.innerStartX
        val innerDy = g.innerEndY - g.innerStartY
        val outerLen = hypot(outerDx, outerDy)
        val innerLen = hypot(innerDx, innerDy)
        assertEquals(outerDx / outerLen, innerDx / innerLen, 0.001f)
        assertEquals(outerDy / outerLen, innerDy / innerLen, 0.001f)
        assertTrue(innerLen > 0f)
        forEachVertex(g) { x, y ->
            assertTrue("x=$x 应在边框内沿以内", x >= frameInset - 0.001f && x <= width - frameInset + 0.001f)
            assertTrue("y=$y 应在边框内沿以内", y >= frameInset - 0.001f && y <= height - frameInset + 0.001f)
        }
    }

    @Test
    fun `both ends terminate flush on frame inner edges without protruding`() {
        val width = 900f
        val height = 900f
        val frameInset = 3f
        val g = computeLikedRibbonGeometry(
            width = width,
            height = height,
            side = 900f,
            cornerRadiusPx = 42f,
            frameInsetPx = frameInset
        )!!
        // 顶边一端：内外端点都落在顶边框内沿 y=inset 上，端面沿边框方向铺开、不留空隙
        assertEquals(frameInset, g.outerStartY, 0.001f)
        assertEquals(frameInset, g.innerStartY, 0.001f)
        val topEndLength = g.outerStartX - g.innerStartX
        assertTrue("顶边端面应有长度", topEndLength > 0f)
        assertEquals(g.bandWidth * sqrt(2f), topEndLength, 0.001f)
        // 右边一端：内外端点都落在右边框内沿 x=width-inset 上
        assertEquals(width - frameInset, g.outerEndX, 0.001f)
        assertEquals(width - frameInset, g.innerEndX, 0.001f)
        val rightEndLength = g.innerEndY - g.outerEndY
        assertTrue("右边端面应有长度", rightEndLength > 0f)
        assertEquals(g.bandWidth * sqrt(2f), rightEndLength, 0.001f)
        // 端头不探出封面裁切区：顶边落点在封面内，右边落点也在封面内
        assertTrue(g.innerStartX >= frameInset)
        assertTrue(g.innerStartX < g.outerStartX)
        assertTrue(g.outerEndY < g.innerEndY)
        assertTrue(g.innerEndY <= height - frameInset)
    }

    @Test
    fun `ribbon is shorter and shifted toward corner compared to old centerline`() {
        val side = 900f
        val frameInset = 3f
        val g = computeLikedRibbonGeometry(
            width = side,
            height = side,
            side = side,
            cornerRadiusPx = 42f,
            frameInsetPx = frameInset
        )!!
        // 基线中心线距角点 0.34*side；新外沿距角点 0.14*side，整体更靠近边角
        val span = side - g.outerStartX
        assertEquals(side * LIKED_RIBBON_SPAN_RATIO, span, 0.001f)
        assertTrue(span < side * 0.24f)
        assertTrue(span < side * 0.34f)
        // 新丝带外沿对角线长度也比基线中心线长度 0.34*side*sqrt(2) 短
        val outerLength = hypot(g.outerEndX - g.outerStartX, g.outerEndY - g.outerStartY)
        assertTrue(outerLength < side * 0.34f * sqrt(2f))
        // 实际对角线长度占短边比例 = (spanRatio - inset/side) * sqrt(2)
        assertEquals(
            (LIKED_RIBBON_SPAN_RATIO - frameInset / side) * sqrt(2f),
            outerLength / side,
            0.001f
        )
        // 带宽比例保持不变
        assertEquals(side * LIKED_RIBBON_WIDTH_RATIO, g.bandWidth, 0.001f)
    }

    @Test
    fun `small cover clamps span to minimum that keeps ends on straight frame edges`() {
        // 小封面：0.14 比例小于圆角半径，端头会落进圆角弧里够不到直边，
        // 以圆角半径兜底取最小值，端头仍落在边框内沿且不压圆角
        val width = 80f
        val frameInset = 2f
        val g = computeLikedRibbonGeometry(
            width = width,
            height = width,
            side = width,
            cornerRadiusPx = 30f,
            frameInsetPx = frameInset
        )!!
        val span = width - g.outerStartX
        assertTrue(0.14f * width < 30f)
        assertEquals(30f, span, 0.001f)
        assertEquals(frameInset, g.outerStartY, 0.001f)
        assertEquals(frameInset, g.innerStartY, 0.001f)
        assertEquals(width - frameInset, g.outerEndX, 0.001f)
        assertEquals(width - frameInset, g.innerEndX, 0.001f)
        assertTrue(g.innerStartX >= frameInset)
        assertTrue(g.innerEndY <= width - frameInset)
        forEachVertex(g) { x, y ->
            assertTrue(x >= 0f && x <= width)
            assertTrue(y >= 0f && y <= width)
        }
    }

    @Test
    fun `non square canvas keeps every vertex inside the frame`() {
        for ((width, height) in listOf(900f to 760f, 760f to 900f)) {
            val g = computeLikedRibbonGeometry(
                width = width,
                height = height,
                side = minOf(width, height),
                cornerRadiusPx = 42f,
                frameInsetPx = 3f
            )!!
            assertEquals(3f, g.outerStartY, 0.001f)
            assertEquals(3f, g.innerStartY, 0.001f)
            assertEquals(width - 3f, g.outerEndX, 0.001f)
            assertEquals(width - 3f, g.innerEndX, 0.001f)
            forEachVertex(g) { x, y ->
                assertTrue("x=$x width=$width", x >= 3f - 0.001f && x <= width - 3f + 0.001f)
                assertTrue("y=$y height=$height", y >= 3f - 0.001f && y <= height - 3f + 0.001f)
            }
        }
    }

    @Test
    fun `ribbon outer edge is flush with cover outer border and semi transparent`() {
        val side = 900f
        val g = computeLikedRibbonGeometry(
            width = side,
            height = side,
            side = side,
            cornerRadiusPx = 42f,
            frameInsetPx = LIKED_RIBBON_FRAME_INSET_DP
        )!!
        // 外侧长边贴到封面最外沿（含描边外沿），不再内缩到边框内沿
        assertEquals(0f, g.outerStartY, 0.001f)
        assertEquals(side, g.outerEndX, 0.001f)
        assertEquals(0f, g.innerStartY, 0.001f)
        assertEquals(side, g.innerEndX, 0.001f)
        // 丝带半透明
        assertTrue(LIKED_RIBBON_ALPHA in 0.1f..0.95f)
    }

    @Test
    fun `ribbon gradient keeps shared alpha and uses cover main color with fallback red`() {
        val fallback = likedRibbonGradientColors(LikedRibbonFallbackBase)
        assertEquals(3, fallback.size)
        fallback.forEach { assertEquals(LIKED_RIBBON_ALPHA, it.alpha, 0.01f) }
        fun luminance(c: Color): Float = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
        // 外沿提亮、内沿压暗，带身横向呈连续明暗渐变
        assertTrue(luminance(fallback[0]) > luminance(fallback[1]))
        assertTrue(luminance(fallback[1]) > luminance(fallback[2]))
        // 取到封面主色时保留主色色相，不再固定红色
        val coverBlue = likedRibbonGradientColors(Color(0xFF1E88E5))
        assertEquals(LIKED_RIBBON_ALPHA, coverBlue[1].alpha, 0.01f)
        assertTrue(coverBlue[1].blue > coverBlue[1].red)
    }

    @Test
    fun `degenerate size returns null`() {
        assertNull(computeLikedRibbonGeometry(0f, 300f, 0f, 42f, 3f))
        assertNull(computeLikedRibbonGeometry(300f, 0f, 0f, 42f, 3f))
        // 外沿被撑满到边框内沿、剩余空间不足以容纳带身时不绘制，避免顶点越过裁切区
        assertNull(computeLikedRibbonGeometry(40f, 40f, 40f, 20f, 3f, spanRatio = 1f))
    }

    private fun forEachVertex(g: LikedRibbonGeometry, assertVertex: (Float, Float) -> Unit) {
        assertVertex(g.outerStartX, g.outerStartY)
        assertVertex(g.outerEndX, g.outerEndY)
        assertVertex(g.innerStartX, g.innerStartY)
        assertVertex(g.innerEndX, g.innerEndY)
    }
}
