package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 沉浸歌词字号自适应与单行横向缓滚：先实测整句宽度缩字号（下限 20sp），仍超宽不折行、不截断，交由行内横滚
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
        // 20sp 时整句宽 600px（>400 可用宽），已触到下限 → 保持单行，标记交给行内横滚
        val result = fit(widthAt20Sp = 600f)
        assertEquals(20f, result.fontSizeSp, 0.001f)
        assertEquals(1, result.lineCount)
        assertFalse(result.fitsSingleLine)
        assertEquals(400f, result.wrapWidthPx, 0.01f)
    }

    @Test
    fun `marquee stays static when line fits`() {
        assertEquals(0f, lyricMarqueeOffsetPx(0L, 0f, 100f), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(1234L, 0f, 100f), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(1234L, 120f, 0f), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(-500L, 120f, 100f), 0.001f)
    }

    @Test
    fun `marquee pans to tail holds then returns to start and loops`() {
        val overflow = 120f
        val speed = 100f // 100px/s → 单程 1200ms
        val hold = LyricMarqueeHoldMs
        val move = 1200L
        // 起点停留
        assertEquals(0f, lyricMarqueeOffsetPx(0L, overflow, speed), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(hold - 1L, overflow, speed), 0.001f)
        // 向行尾平移一半
        assertEquals(overflow / 2f, lyricMarqueeOffsetPx(hold + move / 2L, overflow, speed), 0.001f)
        // 行尾停留
        assertEquals(overflow, lyricMarqueeOffsetPx(hold + move, overflow, speed), 0.001f)
        assertEquals(overflow, lyricMarqueeOffsetPx(hold + move + hold / 2L, overflow, speed), 0.001f)
        // 回程一半
        assertEquals(
            overflow / 2f,
            lyricMarqueeOffsetPx(hold + move + hold + move / 2L, overflow, speed),
            0.001f
        )
        // 回起点并进入下一轮循环
        val cycle = 2L * (hold + move)
        assertEquals(0f, lyricMarqueeOffsetPx(cycle, overflow, speed), 0.001f)
        assertEquals(
            overflow / 2f,
            lyricMarqueeOffsetPx(cycle + hold + move / 2L, overflow, speed),
            0.001f
        )
    }

    @Test
    fun `marquee timing scales with density when pixels double`() {
        // DPI 翻倍：可用宽/文本宽/缓滚速度都按 px 翻倍 → 相同时间点位移翻倍，节奏一致
        val base = lyricMarqueeOffsetPx(
            elapsedMs = LyricMarqueeHoldMs + 600L,
            overflowPx = 120f,
            speedPxPerSec = 100f
        )
        val doubled = lyricMarqueeOffsetPx(
            elapsedMs = LyricMarqueeHoldMs + 600L,
            overflowPx = 240f,
            speedPxPerSec = 200f
        )
        assertEquals(base * 2f, doubled, 0.001f)
        assertEquals(60f, base, 0.001f)
    }
}
