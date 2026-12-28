package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 沉浸歌词字号固定：高度上限来自歌词块（封面高度 2/3），当前句字号 = 下一句字号 × 1.8；
// 宽度上限 = 可用宽度 ÷ 11（单行最多约 11 个当前字号宽汉字），与高度上限取较小值；
// 分屏/拖拽改变宽度时随可用宽度即时重算，超宽句仍沿用单行横向缓滚
class ImmersiveLyricSizingTest {

    @Test
    fun `lyric block height is two thirds of cover height`() {
        assertEquals(200.dp.value * 2f / 3f, immersiveLyricBlockHeight(200.dp).value, 0.01f)
        assertEquals(140.dp.value * 2f / 3f, immersiveLyricBlockHeight(140.dp).value, 0.01f)
        assertEquals(2f / 3f, ImmersiveLyricBlockHeightRatio, 0.0001f)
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
    fun `width cap keeps single line at about eleven chars on phone and car layouts`() {
        val blockHeight = 195.dp
        val heightSp = immersiveLyricMainFontSp(blockHeight)
        // 手机竖屏可用宽约 348dp：宽度上限低于高度上限，字号按 348 ÷ 11 收紧，单行放得下约 11 字
        val phoneWidth = 348.dp
        val phoneSp = immersiveLyricFixedFontSp(blockHeight, phoneWidth)
        val phoneCap = immersiveLyricWidthCapSp(phoneWidth)
        assertTrue(phoneCap < heightSp)
        assertEquals(phoneCap, phoneSp, 0.001f)
        assertEquals(ImmersiveLyricMaxCharsPerLine, phoneWidth.value / phoneSp, 0.0001f)
        // 车机横屏 16:9：同样受宽度上限约束，单行不超过约 11 字
        val carBlockHeight = 218.9.dp
        val carWidth = 876.dp
        val carSp = immersiveLyricFixedFontSp(carBlockHeight, carWidth)
        assertEquals(immersiveLyricWidthCapSp(carWidth), carSp, 0.001f)
        assertEquals(ImmersiveLyricMaxCharsPerLine, carWidth.value / carSp, 0.0001f)
    }

    @Test
    fun `split screen width change recomputes font from available width immediately`() {
        val blockHeight = 100.dp
        val heightSp = immersiveLyricMainFontSp(blockHeight)
        // 全屏可用宽 660dp：宽度上限高于高度上限，字号由歌词块高度封顶
        val fullWidth = 660.dp
        val fullSp = immersiveLyricFixedFontSp(blockHeight, fullWidth)
        assertEquals(heightSp, fullSp, 0.001f)
        // 同一台设备切到分屏后可用宽收窄到 315dp：不沿用高度字号，立即按 315 ÷ 11 重算变小
        val splitWidth = 315.dp
        val splitSp = immersiveLyricFixedFontSp(blockHeight, splitWidth)
        assertTrue(splitSp < fullSp)
        assertEquals(immersiveLyricWidthCapSp(splitWidth), splitSp, 0.001f)
        assertEquals(ImmersiveLyricMaxCharsPerLine, splitWidth.value / splitSp, 0.0001f)
        // 拖拽分隔条继续收窄：字号连续跟随可用宽度变化
        val narrowerSp = immersiveLyricFixedFontSp(blockHeight, 264.dp)
        assertTrue(narrowerSp < splitSp)
        assertEquals(24f, narrowerSp, 0.001f)
    }

    @Test
    fun `wide layout is capped by block height and narrow layout stops at min font`() {
        val blockHeight = 195.dp
        val heightSp = immersiveLyricMainFontSp(blockHeight)
        // 超宽可用宽：字号不再随宽度无限放大，仍由歌词块高度上限封顶
        val wideWidth = 2000.dp
        val wideSp = immersiveLyricFixedFontSp(blockHeight, wideWidth)
        assertTrue(immersiveLyricWidthCapSp(wideWidth) > heightSp)
        assertEquals(heightSp, wideSp, 0.001f)
        // 圆角小窗极窄：触到最小字号后不再继续缩小
        assertEquals(
            ImmersiveLyricMinFontSp,
            immersiveLyricFixedFontSp(blockHeight, 110.dp),
            0.001f
        )
        // 系统字号缩放时按同一物理宽度换算宽度上限
        val normal = immersiveLyricFixedFontSp(blockHeight, 660.dp)
        val scaled = immersiveLyricFixedFontSp(blockHeight, 660.dp, fontScale = 2f)
        assertTrue(immersiveLyricWidthCapSp(660.dp) < heightSp)
        assertEquals(normal / 2f, scaled, 0.01f)
    }

    @Test
    fun `portrait fullscreen lyric block is half cover and font shrinks one more notch`() {
        val cover = 260.dp
        val genericBlock = immersiveLyricBlockHeight(cover)
        val portraitBlock = portraitFullscreenImmersiveLyricBlockHeight(cover)
        assertEquals(0.5f, PortraitFullscreenLyricBlockHeightRatio, 0.0001f)
        assertEquals(cover.value * 0.5f, portraitBlock.value, 0.01f)
        assertTrue(portraitBlock < genericBlock)
        val genericFont = immersiveLyricMainFontSp(genericBlock)
        val portraitFont = immersiveLyricMainFontSp(portraitBlock)
        assertEquals(genericFont * 0.75f, portraitFont, 0.01f)
        // 宽度上限与最小字号仍生效
        assertEquals(
            minOf(portraitFont, immersiveLyricWidthCapSp(348.dp))
                .coerceAtLeast(ImmersiveLyricMinFontSp),
            immersiveLyricFixedFontSp(portraitBlock, 348.dp),
            0.001f
        )
    }

    @Test
    fun `long line shrink never goes below min font`() {
        val fixed = 54f
        val floor = 42f
        // 缩 3 个字号后仍高于下限：使用缩小后字号
        val shrunk = chooseFullImmersiveLyricLayout(fixed, minFontSp = floor, singleLineFitsAt = { false })
        assertEquals(fixed - 3f, shrunk.fontSizeSp, 0.001f)
        assertEquals(1, shrunk.maxLines)
        // 固定字号已等于下限：不再继续缩小，保持下限并交由横向缓滚
        val atFloor = chooseFullImmersiveLyricLayout(floor, minFontSp = floor, singleLineFitsAt = { false })
        assertEquals(floor, atFloor.fontSizeSp, 0.001f)
        assertEquals(1, atFloor.maxLines)
    }

    @Test
    fun `marquee frame clock ends at tail and needs no loop when line fits`() {
        assertEquals(0L, lyricMarqueeEndElapsedMs(0f, 100f))
        assertEquals(0L, lyricMarqueeEndElapsedMs(120f, 0f))
        val end = lyricMarqueeEndElapsedMs(120f, 100f)
        assertEquals(LyricMarqueeHoldMs + 1200L, end)
        // 到达终点时已经停在行尾，之后无需再逐帧推进
        assertEquals(120f, lyricMarqueeOffsetPx(end, 120f, 100f), 0.001f)
        assertEquals(120f, lyricMarqueeOffsetPx(end + 5_000L, 120f, 100f), 0.001f)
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

    @Test
    fun `word marquee keeps highlighted char inside view and never exceeds line tail`() {
        val visibleWidth = 300f
        val overflow = 220f
        val textWidth = visibleWidth + overflow
        val margin = LyricMarqueeKeepInViewMargin.value
        // 唱到的字还在可视区内：不滚动
        assertEquals(0f, lyricWordMarqueeOffsetPx(0f, overflow, visibleWidth, margin), 0.001f)
        assertEquals(0f, lyricWordMarqueeOffsetPx(visibleWidth - margin, overflow, visibleWidth, margin), 0.001f)
        // 唱到的字逼近右缘：平移把它保持在可视区内（距右缘一个边距）
        val sung = visibleWidth - margin + 60f
        assertEquals(60f, lyricWordMarqueeOffsetPx(sung, overflow, visibleWidth, margin), 0.001f)
        // 行尾：平移封顶在溢出量，整句全部露出后停住
        assertEquals(overflow, lyricWordMarqueeOffsetPx(textWidth, overflow, visibleWidth, margin), 0.001f)
        assertEquals(overflow, lyricWordMarqueeOffsetPx(textWidth + 500f, overflow, visibleWidth, margin), 0.001f)
        // 未超宽行不滚
        assertEquals(0f, lyricWordMarqueeOffsetPx(800f, 0f, visibleWidth, margin), 0.001f)
    }

    @Test
    fun `word marquee moves monotonically with sung progress and tracks it without fixed speed`() {
        val visibleWidth = 300f
        val overflow = 400f
        val margin = LyricMarqueeKeepInViewMargin.value
        // 逐字进度单调推进 → 位移单调不减，永不回滚
        var previous = 0f
        for (step in 0..40) {
            val sung = step * 18f
            val offset = lyricWordMarqueeOffsetPx(sung, overflow, visibleWidth, margin)
            assertTrue(offset >= previous - 1e-4f)
            previous = offset
        }
        // 与匀速时间轴脱钩：同样“时间过了 1 秒”，唱得快滚得快、唱得慢滚得慢
        // （位移只由唱到的字位置决定，本测试用不同 sung 值表达同一时刻的两种演唱速度）
        val fastSung = 400f
        val slowSung = 340f
        val fast = lyricWordMarqueeOffsetPx(fastSung, overflow, visibleWidth, margin)
        val slow = lyricWordMarqueeOffsetPx(slowSung, overflow, visibleWidth, margin)
        assertTrue(fast > slow)
        // 正在高亮的字（sung 前沿）减去位移后始终留在可视区内
        assertTrue(fastSung - fast <= visibleWidth - margin + 1e-3f)
        assertTrue(slowSung - slow <= visibleWidth - margin + 1e-3f)
    }
}
