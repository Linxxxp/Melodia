package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `full immersive long line shrinks three font sizes and never wraps`() {
        val fixed = 68f
        // 默认能单行放下：保持固定字号、不换行
        assertEquals(
            FullImmersiveLyricLayout(fontSizeSp = fixed, maxLines = 1),
            chooseFullImmersiveLyricLayout(fixed) { true }
        )
        // 固定字号放不下、缩 3 个字号后能放下：使用缩小后字号、仍单行
        val shrunkFit = chooseFullImmersiveLyricLayout(fixed) { it <= fixed - 3f }
        assertEquals(fixed - 3f, shrunkFit.fontSizeSp, 0.001f)
        assertEquals(1, shrunkFit.maxLines)
        // 缩小 3 个字号后仍放不下：保持缩小后字号与单行，交由跟随播放进度的横向缓滚
        val stillOverflow = chooseFullImmersiveLyricLayout(fixed) { false }
        assertEquals(fixed - 3f, stillOverflow.fontSizeSp, 0.001f)
        assertEquals(1, stillOverflow.maxLines)
        // 已到最小字号时不再低于下限，仍保持单行横向缓滚
        val atMin = chooseFullImmersiveLyricLayout(ImmersiveLyricMinFontSp) { false }
        assertEquals(ImmersiveLyricMinFontSp, atMin.fontSizeSp, 0.001f)
        assertEquals(1, atMin.maxLines)
    }

    @Test
    fun `marquee clock follows playback progress and stops when paused or disabled`() {
        // 播放进度推进：横滚时钟随当前句进度推进
        assertEquals(2_500L, lyricMarqueeElapsedMs(12_500L, 10_000L, motionEnabled = true, marqueeEnabled = true))
        // 暂停时进度不再推进：同一位置得到同一横滚位置，不自行循环
        assertEquals(
            lyricMarqueeElapsedMs(12_500L, 10_000L, motionEnabled = true, marqueeEnabled = true),
            lyricMarqueeElapsedMs(12_500L, 10_000L, motionEnabled = true, marqueeEnabled = true)
        )
        // 关闭动效或侧边不启用横滚：始终停在起点
        assertEquals(0L, lyricMarqueeElapsedMs(12_500L, 10_000L, motionEnabled = false, marqueeEnabled = true))
        assertEquals(0L, lyricMarqueeElapsedMs(12_500L, 10_000L, motionEnabled = true, marqueeEnabled = false))
        // 尚未唱到当前句时钳制到起点
        assertEquals(0L, lyricMarqueeElapsedMs(9_000L, 10_000L, motionEnabled = true, marqueeEnabled = true))
    }

    @Test
    fun `side adaptive font shrinks on wide text and stops at minimum`() {
        val result = fitImmersiveLyricSize(
            text = "超长歌词测试",
            contentWidthPx = 100f,
            maxFontSp = 48f,
            minFontSp = 20f,
            measureSingleLineWidthPx = { _, size -> size * 4f }
        )
        assertEquals(25f, result.fontSizeSp, 0.01f)
        val minResult = fitImmersiveLyricSize(
            text = "超长歌词测试",
            contentWidthPx = 20f,
            maxFontSp = 48f,
            minFontSp = 20f,
            measureSingleLineWidthPx = { _, size -> size * 4f }
        )
        assertEquals(20f, minResult.fontSizeSp, 0.001f)
        assertEquals(false, minResult.fitsSingleLine)
    }

    @Test
    fun `marquee stays static when line fits`() {
        assertEquals(0f, lyricMarqueeOffsetPx(0L, 0f, 100f), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(1234L, 0f, 100f), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(1234L, 120f, 0f), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(-500L, 120f, 100f), 0.001f)
    }

    @Test
    fun `marquee pans to tail then stays at tail without looping back`() {
        val overflow = 120f
        val speed = 100f // 100px/s → 单程 1200ms
        val hold = LyricMarqueeHoldMs
        val move = 1200L
        // 起点停留
        assertEquals(0f, lyricMarqueeOffsetPx(0L, overflow, speed), 0.001f)
        assertEquals(0f, lyricMarqueeOffsetPx(hold - 1L, overflow, speed), 0.001f)
        // 向行尾平移一半
        assertEquals(overflow / 2f, lyricMarqueeOffsetPx(hold + move / 2L, overflow, speed), 0.001f)
        // 到达行尾后一直停在行尾，不再回滚到开头
        assertEquals(overflow, lyricMarqueeOffsetPx(hold + move, overflow, speed), 0.001f)
        assertEquals(overflow, lyricMarqueeOffsetPx(hold + move + hold / 2L, overflow, speed), 0.001f)
        assertEquals(overflow, lyricMarqueeOffsetPx(hold + move + hold + move, overflow, speed), 0.001f)
        assertEquals(overflow, lyricMarqueeOffsetPx(10L * (hold + move), overflow, speed), 0.001f)
    }

    @Test
    fun `marquee restarts from start when switching to next line`() {
        val overflowAtTail = 120f
        // 上一句已滚到行尾
        val prevElapsed = lyricMarqueeElapsedMs(
            positionMs = 15_000L,
            lineStartMs = 10_000L,
            motionEnabled = true,
            marqueeEnabled = true
        )
        assertEquals(overflowAtTail, lyricMarqueeOffsetPx(prevElapsed, overflowAtTail, 100f), 0.001f)
        // 切到下一句：新句时间轴从 0 开始，横滚回到该句起点
        val nextElapsed = lyricMarqueeElapsedMs(
            positionMs = 15_000L,
            lineStartMs = 15_000L,
            motionEnabled = true,
            marqueeEnabled = true
        )
        assertEquals(0L, nextElapsed)
        assertEquals(0f, lyricMarqueeOffsetPx(nextElapsed, overflowAtTail, 100f), 0.001f)
    }

    @Test
    fun `width constraint keeps phone portrait and car sizes unchanged`() {
        val blockHeight = 195.dp
        val heightSp = immersiveLyricMainFontSp(blockHeight)
        // 手机竖屏可用宽约 348dp（块高 1.78 倍）：不触发宽度约束，维持高度推算字号
        assertEquals(heightSp, immersiveLyricFixedFontSp(blockHeight, 348.dp), 0.001f)
        // 车机横屏 16:9：宽度约束算出的字号仍大于高度字号，不缩小
        val carBlockHeight = 218.9.dp
        val carWidth = 876.dp
        assertEquals(
            immersiveLyricMainFontSp(carBlockHeight),
            immersiveLyricFixedFontSp(carBlockHeight, carWidth),
            0.001f
        )
    }

    @Test
    fun `tablet wide layout shrinks fixed font by available width and shows more chars`() {
        val blockHeight = 195.dp
        val heightSp = immersiveLyricMainFontSp(blockHeight)
        val portraitWidth = 464.dp
        val portraitSp = immersiveLyricFixedFontSp(blockHeight, portraitWidth)
        assertEquals(portraitWidth.value / ImmersiveLyricMaxCharsPerLine, portraitSp, 0.01f)
        assertTrue(portraitSp < heightSp)
        assertTrue(portraitWidth.value / portraitSp > portraitWidth.value / heightSp)
        // 横屏平板同样按可用宽度收紧，且仍是固定字号（与文本无关）
        val landscapeBlock = 240.dp
        val landscapeWidth = 848.dp
        val landscapeSp = immersiveLyricFixedFontSp(landscapeBlock, landscapeWidth)
        assertTrue(landscapeSp < immersiveLyricMainFontSp(landscapeBlock))
        assertEquals(landscapeSp, immersiveLyricFixedFontSp(landscapeBlock, landscapeWidth), 0.0001f)
        // 系统字号缩放时仍按同一物理宽度约束
        val scaled = immersiveLyricFixedFontSp(blockHeight, portraitWidth, fontScale = 1.5f)
        assertEquals(portraitSp / 1.5f, scaled, 0.01f)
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
