package com.lin0721.linmusic.feature.player.ui

import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 沉浸歌词字号自适应：先实测整句单行宽度并缩字号，只有 20sp 仍超宽才折行
class ImmersiveLyricSizingTest {

    // 假 measurer：整句宽度与字号成正比；给定满宽时行数 = ceil(totalWidth / contentWidth)
    private fun fit(
        widthAt20Sp: Float,
        contentWidthPx: Float = 400f,
        maxFontSp: Float = 80f
    ): LyricFitResult {
        val singleLineWidth: (String, Float) -> Float = { _, sp -> widthAt20Sp * (sp / 20f) }
        val lineCount: (String, Float, Float, Int) -> Int = { _, sp, widthPx, maxLines ->
            val total = widthAt20Sp * (sp / 20f)
            ceil(total / widthPx).toInt().coerceIn(1, maxLines)
        }
        return fitImmersiveLyricSize(
            text = "这是一句用于测试的歌词",
            contentWidthPx = contentWidthPx,
            maxFontSp = maxFontSp,
            minFontSp = ImmersiveLyricMinFontSp,
            maxLines = 6,
            measureSingleLineWidthPx = singleLineWidth,
            measureLineCount = lineCount
        )
    }

    @Test
    fun `wide line shrinks font size first and keeps single line`() {
        // 20sp 时宽 300px（<=400 可用宽），80sp 时 1200px 超宽 → 按实测比例缩到 26.67sp 单行放下
        val result = fit(widthAt20Sp = 300f)
        assertEquals(1, result.lineCount)
        assertEquals(400f, result.wrapWidthPx, 0.01f)
        assertTrue("字号应缩小", result.fontSizeSp < 80f)
        assertTrue("不应低于 20sp 下限", result.fontSizeSp >= 20f)
        assertEquals(26.666f, result.fontSizeSp, 0.05f)
        // 缩小后的单行实测宽度不超过可用宽
        assertTrue(300f * (result.fontSizeSp / 20f) <= 400.5f)
        assertEquals(ImmersiveLyricMinFontSp, 20f)
    }

    @Test
    fun `only wraps into two lines when line still overflows at 20sp`() {
        // 20sp 时整句宽 600px（>400 可用宽），已触到下限 → 允许折成 2 行
        val result = fit(widthAt20Sp = 600f)
        assertEquals(20f, result.fontSizeSp, 0.001f)
        assertEquals(2, result.lineCount)
        assertEquals(400f, result.wrapWidthPx, 0.01f)
    }

    @Test
    fun `wrapped lines all center on the same axis`() {
        val container = 400f
        val lineWidths = listOf(380f, 240f, 120f)
        val centers = lineWidths.map { width ->
            centeredLyricLineLeft(container, width) + width / 2f
        }
        for (center in centers) {
            assertEquals(container / 2f, center, 0.001f)
        }
    }
}
