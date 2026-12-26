package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

// 沉浸歌词字号固定按高度推算：歌词块高度 = 封面高度 3/4，当前句字号 = 下一句字号 × 1.8，
// 不再逐句按文本宽度自适应；超宽句仍沿用单行横向缓滚
class ImmersiveLyricSizingTest {

    @Test
    fun `lyric block height is three quarters of cover height`() {
        assertEquals(150.dp, immersiveLyricBlockHeight(200.dp))
        assertEquals(105.dp, immersiveLyricBlockHeight(140.dp))
    }

    @Test
    fun `font size is derived from block height and fills the two-line block`() {
        val blockHeight = 150.dp
        val currentSp = immersiveLyricMainFontSp(blockHeight)
        val nextSp = immersiveLyricNextFontSp(currentSp)
        // 当前句 + 行距 + 下一句的总高度恰好铺满歌词块
        val blockSp = currentSp * 1.32f + currentSp * 0.42f + nextSp * 1.32f
        assertEquals(blockHeight.value, blockSp, 0.01f)
        // 当前句字号 = 下一句字号 × 1.8
        assertEquals(1.8f, currentSp / nextSp, 0.0001f)
    }

    @Test
    fun `same block height always yields same font regardless of lyric text`() {
        val blockHeight = immersiveLyricBlockHeight(240.dp)
        val first = immersiveLyricMainFontSp(blockHeight)
        val second = immersiveLyricMainFontSp(blockHeight)
        assertEquals(first, second, 0.0001f)
        // 分辨率/系统字号缩放下按同一物理块高换算，渲染高度不变
        val scaled = immersiveLyricMainFontSp(blockHeight, fontScale = 1.5f)
        assertEquals(first, scaled * 1.5f, 0.01f)
    }

    @Test
    fun `font size keeps readable minimum on tiny cover`() {
        assertEquals(ImmersiveLyricMinFontSp, immersiveLyricMainFontSp(20.dp), 0.001f)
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
