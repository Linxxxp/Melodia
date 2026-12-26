package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 沉浸歌词字号自适应：单行显示，先实测整句宽度并缩字号，20sp 仍超宽时不折行、交由行内省略
class ImmersiveLyricSizingTest {

    private fun fit(
        widthAt20Sp: Float,
        contentWidthPx: Float = 400f,
        maxFontSp: Float = 80f
    ): LyricFitResult {
        val singleLineWidth: (String, Float) -> Float = { _, sp -> widthAt20Sp * (sp / 20f) }
        return fitImmersiveLyricSize(
            text = "这是一句用于测试的歌词",
            contentWidthPx = contentWidthPx,
            maxFontSp = maxFontSp,
            minFontSp = ImmersiveLyricMinFontSp,
            measureSingleLineWidthPx = singleLineWidth
        )
    }

    @Test
    fun `wide line shrinks font size first and keeps single line`() {
        // 20sp 时宽 300px（<=400 可用宽），80sp 时 1200px 超宽 → 按实测比例缩到 26.67sp 单行放下
        val result = fit(widthAt20Sp = 300f)
        assertEquals(1, result.lineCount)
        assertTrue(result.fitsSingleLine)
        assertEquals(400f, result.wrapWidthPx, 0.01f)
        assertTrue("字号应缩小", result.fontSizeSp < 80f)
        assertTrue("不应低于 20sp 下限", result.fontSizeSp >= 20f)
        assertEquals(26.666f, result.fontSizeSp, 0.05f)
        // 缩小后的单行实测宽度不超过可用宽
        assertTrue(300f * (result.fontSizeSp / 20f) <= 400.5f)
        assertEquals(ImmersiveLyricMinFontSp, 20f)
    }

    @Test
    fun `never wraps when line still overflows at min font`() {
        // 20sp 时整句宽 600px（>400 可用宽），已触到下限 → 不折行，标记交给行内省略
        val result = fit(widthAt20Sp = 600f)
        assertEquals(20f, result.fontSizeSp, 0.001f)
        assertEquals(1, result.lineCount)
        assertFalse(result.fitsSingleLine)
        assertEquals(400f, result.wrapWidthPx, 0.01f)
    }

    @Test
    fun `ellipsized inline text keeps whole grapheme clusters`() {
        // 每个字素簇宽 1 单位，可用宽度 5.4 → 能放下 4 个完整字符 + 省略号（5 单位）
        val widthOf: (String) -> Float = { s ->
            var units = 0f
            val breaker = java.text.BreakIterator.getCharacterInstance()
            breaker.setText(s)
            var start = breaker.first()
            var end = breaker.next()
            while (end != java.text.BreakIterator.DONE) {
                units += 1f
                start = end
                end = breaker.next()
            }
            units
        }
        val text = "一二三四五六"
        val ellipsized = ellipsizeLyricText(text, 5.4f, widthOf)
        assertEquals("一二三四…", ellipsized)
        assertTrue(widthOf(ellipsized) <= 5.4f)
        // 不超宽时保持原文
        assertEquals(text, ellipsizeLyricText(text, 100f, widthOf))

        // emoji 代理对按字素簇整体保留，不裁掉半个
        val emojiText = "🎵🎶🎵🎶🎵"
        val clipped = ellipsizeLyricText(emojiText, 3.4f, widthOf)
        assertEquals("🎵🎶…", clipped)
        assertEquals(3, clipped.codePointCount(0, clipped.length))
    }

    @Test
    fun `scroll anchor centers current block in shelf and current line in immersive`() {
        val heights = floatArrayOf(40f, 80f, 50f, 60f)
        val gap = 10f
        val prefixes = floatArrayOf(0f, 50f, 140f, 200f)
        // 沉浸：当前句 pos=1 居中 → translation = V/2 - (prefix + h/2)
        val immersive = lyricScrollAnchorTranslation(
            viewportHeightPx = 400f,
            prefixesPx = prefixes,
            contentHeightsPx = heights,
            currentPos = 1,
            nextPos = 2,
            lineGapPx = gap,
            immersiveProgress = 1f
        )
        assertEquals(200f - (50f + 40f), immersive, 0.001f)
        // 唱片架：当前句 + 行距 + 下一句整块居中
        val shelf = lyricScrollAnchorTranslation(
            viewportHeightPx = 400f,
            prefixesPx = prefixes,
            contentHeightsPx = heights,
            currentPos = 1,
            nextPos = 2,
            lineGapPx = gap,
            immersiveProgress = 0f
        )
        val blockHeight = 80f + gap + 50f
        assertEquals(200f - (50f + blockHeight / 2f), shelf, 0.001f)
    }

    @Test
    fun `scroll bounds keep first and last line reachable and scale with density`() {
        val heights = floatArrayOf(40f, 80f, 50f)
        val gap = 10f
        val prefixes = floatArrayOf(0f, 50f, 140f, 0f)
        fun bounds(scale: Float): ClosedFloatingPointRange<Float> =
            lyricScrollTranslationBounds(
                viewportHeightPx = 400f * scale,
                prefixesPx = prefixes.copyOf(3).map { it * scale }.toFloatArray(),
                contentHeightsPx = heights.map { it * scale }.toFloatArray()
            )
        val b1 = bounds(1f)
        val b2 = bounds(2f)
        // 首句中心对齐视口中心 = 上界（translation 最大）
        assertEquals(200f - 20f, b1.endInclusive, 0.001f)
        // 末句中心对齐视口中心 = 下界
        assertEquals(200f - (140f + 25f), b1.start, 0.001f)
        // DPI 变化（整体像素等比放大）后相对几何一致，不产生错位
        assertEquals(b1.start * 2f, b2.start, 0.001f)
        assertEquals(b1.endInclusive * 2f, b2.endInclusive, 0.001f)
        // 当前句居中值应落在可滚动范围内
        val anchor = lyricScrollAnchorTranslation(400f, prefixes, heights, 1, 2, gap, 1f)
        assertTrue(anchor in b1)
    }
}
