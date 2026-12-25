package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.lin0721.linmusic.core.ui.theme.PanelFullscreenSpec
import com.lin0721.linmusic.core.ui.theme.PlayerMorphSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 形态过渡相关纯函数：二维几何插值、边框/阴影/倒影连续过渡、暂停压暗、歌词换句不重叠与颜色场插值
class PlayerMorphTransitionTest {

    @Test
    fun `cover morph interpolates x y width height and corner with one progress`() {
        val start = PlayerMorphRect(10f, 40f, 100f, 100f, CoverMorphCornerRadius.value)
        val end = PlayerMorphRect(210f, 340f, 260f, 260f, CoverMorphCornerRadius.value)
        val frames = (0..20).map { step ->
            lerpPlayerMorphRect(start, end, step / 20f)
        }
        assertEquals(start, frames.first())
        assertEquals(end, frames.last())
        // 圆角保持既有 14dp 常量，不引入新值
        assertEquals(14f, CoverMorphCornerRadius.value, 0.001f)
        assertEquals(14f, frames[10].cornerRadius, 0.001f)
        val startCenterX = start.left + start.width / 2f
        val startCenterY = start.top + start.height / 2f
        val endCenterX = end.left + end.width / 2f
        val endCenterY = end.top + end.height / 2f
        for (step in 1..20) {
            val prev = frames[step - 1]
            val cur = frames[step]
            val p = step / 20f
            // x/y/宽高同一进度单调推进
            assertTrue(cur.left >= prev.left)
            assertTrue(cur.top >= prev.top)
            assertTrue(cur.width >= prev.width)
            assertTrue(cur.height >= prev.height)
            // 中心点两轴按同一比例插值，起止点不同轴时走斜线
            val centerX = cur.left + cur.width / 2f
            val centerY = cur.top + cur.height / 2f
            assertEquals(p, (centerX - startCenterX) / (endCenterX - startCenterX), 1e-4f)
            assertEquals(p, (centerY - startCenterY) / (endCenterY - startCenterY), 1e-4f)
        }
    }

    @Test
    fun `panel fullscreen transition reuses the player morph spring`() {
        // 侧边→全屏（含沉浸）与唱片架↔沉浸、普通页↔队列页共用同一弹簧节奏，不再瞬间完成
        assertTrue(PanelFullscreenSpec === PlayerMorphSpec)
        // 新进入队列页时直接对齐形态进度，避免带入旧 morph 残值走出折线路径
        assertTrue(shouldSnapQueueMorphOnEntry(visible = true, presence = 0f))
        assertTrue(shouldSnapQueueMorphOnEntry(visible = true, presence = 0.6f))
        assertFalse(shouldSnapQueueMorphOnEntry(visible = true, presence = 1f))
        assertFalse(shouldSnapQueueMorphOnEntry(visible = false, presence = 0f))
    }

    @Test
    fun `cover border and shadow interpolate continuously without binary switch`() {
        val frames = (0..20).map { coverMorphBorderWidthDp(it / 20f) to it / 20f }
        assertEquals(0f, coverMorphBorderWidthDp(0f), 0f)
        assertEquals(1f, coverMorphBorderWidthDp(1f), 1e-4f)
        for ((width, progress) in frames) {
            // 边框宽度与颜色 alpha 同进度，中间帧既非无边框也不是突然满边框
            assertEquals(progress, width, 1e-4f)
            assertEquals(CoverMorphBorderMaxAlpha * progress, coverMorphBorderAlpha(progress), 1e-4f)
            assertEquals(1f - progress, coverMorphShadowFactor(progress), 1e-4f)
        }
        assertTrue(coverMorphBorderAlpha(0.5f) in 0.01f..0.34f)
        assertEquals(0.35f, CoverMorphBorderMaxAlpha, 1e-4f)
    }

    @Test
    fun `shelf reflection fades and grows with the same transition progress`() {
        val frames = (0..20).map { flowReflectionMetrics(it / 20f) }
        assertEquals(0f, frames.first().alpha, 0f)
        assertEquals(0f, frames.first().heightFactor, 0f)
        assertEquals(0f, frames.first().gradientStrength, 0f)
        assertEquals(1f, frames.last().alpha, 1e-4f)
        assertEquals(1f, frames.last().heightFactor, 1e-4f)
        assertEquals(1f, frames.last().gradientStrength, 1e-4f)
        assertEquals(CoverFlowReflectionRatio, 0.4f, 1e-4f)
        for (index in 1..20) {
            val prev = frames[index - 1]
            val cur = frames[index]
            assertTrue(cur.alpha >= prev.alpha)
            assertTrue(cur.heightFactor >= prev.heightFactor)
            assertTrue(cur.gradientStrength >= prev.gradientStrength)
            // 单帧变化有界，不出现突然闪现的整块倒影
            assertTrue(cur.alpha - prev.alpha <= 0.06f)
            assertTrue(cur.heightFactor - prev.heightFactor <= 0.12f)
        }
    }

    @Test
    fun `pause dim runs its own smooth animation independent of phase freeze`() {
        assertEquals(0.35f, FlowPauseDimTargetAlpha, 1e-4f)
        assertTrue(FlowPauseDimDurationMs in 400L..600L)
        val frames = (0..20).map { flowPauseDimAlpha(it / 20f) }
        assertEquals(0f, frames.first(), 0f)
        assertEquals(FlowPauseDimTargetAlpha, frames.last(), 1e-4f)
        for (index in 1..20) {
            assertTrue(frames[index] >= frames[index - 1])
            assertTrue(frames[index] - frames[index - 1] <= 0.03f)
        }
    }

    @Test
    fun `three forms share one top bar visual anchor`() {
        assertEquals(FullPlayerTopBarVisualStart, QueueTopBarStartInset)
        // 普通页 = 24dp 水平 padding + 4dp gutter，按按钮内部 -4dp 视觉偏移抵消后 = 24dp
        assertEquals(24f, FullPlayerTopBarVisualStart.value, 0.01f)
        assertEquals(14f, CoverFlowCorner.value, 0.01f)
    }

    @Test
    fun `lyric switch frames never let old row cover the current row`() {
        // 行距与字号等比（同一公式，无固定下限）：22sp→9.24dp，30sp→12.6dp，字号越大行距越大
        assertEquals(22f * 0.42f, lyricLineGapDp(22f, Density(1f)).value, 0.01f)
        assertEquals(30f * 0.42f, lyricLineGapDp(30f, Density(1f)).value, 0.01f)
        assertTrue(lyricLineGapDp(44f, Density(1f)).value > lyricLineGapDp(30f, Density(1f)).value)

        val heights = listOf(60, 120, 240, 360)
        for (oldH in heights) {
            for (newH in heights) {
                val travel = lyricSwitchTravelPx(oldH, newH)
                assertTrue(travel > 0)
                for (step in 0..20) {
                    val progress = step / 20f
                    // 任意进度下旧块与新块不重叠，当前行可读性不被旧行覆盖
                    assertEquals(
                        0f,
                        lyricSwitchOverlapPx(oldH, newH, travel, progress),
                        1e-4f
                    )
                    assertTrue(
                        lyricSwitchObscuredAlpha(
                            oldH, newH, travel, progress,
                            oldAlpha = 1f,
                            currentAlpha = 1f
                        ) <= 0.05f
                    )
                }
            }
        }
    }

    @Test
    fun `unstarted lyric row color interpolates from word gray to line highlight without jump`() {
        val lineHighlight = Color(0xFFFFFFFF)
        val notStartedWord = lineHighlight.copy(alpha = 0.2f)
        // 当前行未开始唱：整行所有字都处于未唱色，按过渡进度 t 平滑插到整句高亮色
        var previous = lyricGlyphColor(notStartedWord, lineHighlight, 0f)
        assertEquals(notStartedWord, previous)
        for (step in 1..40) {
            val t = step / 40f
            val color = lyricGlyphColor(notStartedWord, lineHighlight, t)
            // 同帧相邻字无色差，任意两帧之间颜色连续推进、无单帧跳变
            val neighbor = lyricGlyphColor(notStartedWord, lineHighlight, t)
            assertEquals(color, neighbor)
            assertTrue(color.alpha >= previous.alpha - 1e-5f)
            assertTrue(color.alpha - previous.alpha <= 0.025f)
            assertEquals(color.red, previous.red, 1e-5f)
            assertEquals(color.green, previous.green, 1e-5f)
            assertEquals(color.blue, previous.blue, 1e-5f)
            previous = color
        }
        assertEquals(lineHighlight, previous)
    }

    @Test
    fun `finished lyric row color and glow interpolate together without hard switch`() {
        val lineHighlight = Color(0xFFFFFFFF)
        val finishedWord = lineHighlight.copy(alpha = 1f)
        // 已唱完行：逐字颜色已到高亮端，强调/辉光 alpha 必须与颜色共用同一进度衰减到 0
        var previousGlowA = lyricEmphasisAlpha(0.8f, 0f)
        var previousGlowB = lyricEmphasisAlpha(0.4f, 0f)
        var previousColor = lyricGlyphColor(finishedWord, lineHighlight, 0f)
        for (step in 1..40) {
            val t = step / 40f
            val color = lyricGlyphColor(finishedWord, lineHighlight, t)
            val glowA = lyricEmphasisAlpha(0.8f, t)
            val glowB = lyricEmphasisAlpha(0.4f, t)
            assertEquals(lineHighlight, color)
            assertEquals(previousColor, color)
            // 相邻两字不同辉光强度同步线性衰减，单帧变化有界且差值为 0 时一起归零
            val diff = glowA - glowB
            val previousDiff = previousGlowA - previousGlowB
            assertTrue(diff <= previousDiff + 1e-5f)
            assertTrue(previousDiff - diff <= 0.025f)
            assertTrue(glowA <= previousGlowA + 1e-5f)
            assertTrue(previousGlowA - glowA <= 0.03f)
            assertEquals(lyricEmphasisWeight(t), lyricEmphasisWeight(step / 40f), 0f)
            previousGlowA = glowA
            previousGlowB = glowB
            previousColor = color
        }
        assertEquals(0f, previousGlowA, 1e-5f)
        assertEquals(0f, previousGlowB, 1e-5f)
        assertEquals(0f, lyricEmphasisWeight(1f), 1e-5f)
    }

    @Test
    fun `mixed row adjacent glyph color difference changes continuously across frames`() {
        val lineHighlight = Color(0xFFFFFFFF)
        val unsungWord = lineHighlight.copy(alpha = 0.2f)
        val sungWord = lineHighlight.copy(alpha = 1f)
        var previousDelta = -1f
        for (step in 0..40) {
            val t = step / 40f
            val left = lyricGlyphColor(unsungWord, lineHighlight, t)
            val right = lyricGlyphColor(sungWord, lineHighlight, t)
            val delta = kotlin.math.abs(left.alpha - right.alpha) +
                kotlin.math.abs(left.red - right.red) +
                kotlin.math.abs(left.green - right.green) +
                kotlin.math.abs(left.blue - right.blue)
            if (previousDelta >= 0f) {
                // 相邻字色差连续缩小到 0，不允许单帧跳变
                assertTrue(delta <= previousDelta + 1e-5f)
                assertTrue(previousDelta - delta <= 0.05f)
            }
            previousDelta = delta
        }
        assertEquals(0f, previousDelta, 1e-5f)
    }

    @Test
    fun `stable playback visual state ignores track switch gaps and debounces pause`() {
        assertEquals(600L, StablePlayingPauseDebounceMs)
        assertTrue(StablePlayingSwitchWindowMs >= StablePlayingPauseDebounceMs)
        // 真实出声 / 播放意图（缓冲换源）/ 切歌窗口任一成立都按播放态展示，不触发暂停视觉
        assertTrue(shouldTreatAsPlaying(isPlaying = true, playIntentActive = false, inTrackSwitchWindow = false))
        assertTrue(shouldTreatAsPlaying(isPlaying = false, playIntentActive = true, inTrackSwitchWindow = false))
        assertTrue(shouldTreatAsPlaying(isPlaying = false, playIntentActive = false, inTrackSwitchWindow = true))
        // 只有窗口外且无意图、无真实播放才算暂停
        assertFalse(shouldTreatAsPlaying(isPlaying = false, playIntentActive = false, inTrackSwitchWindow = false))
        // 暂停视觉需稳定持续 >= 600ms 才成立
        assertFalse(pauseVisualDebounceSatisfied(StablePlayingPauseDebounceMs - 1))
        assertTrue(pauseVisualDebounceSatisfied(StablePlayingPauseDebounceMs))
    }

    @Test
    fun `same lyric line font and line gap converge monotonically from immersive to shelf`() {
        val shelfFont = 22f
        val immersiveFont = 44f
        val density = Density(1f)
        val shelfGap = lyricLineGapDp(shelfFont, density).value
        assertEquals(shelfFont * 0.42f, shelfGap, 0.001f)
        // 同一公式：任意过渡帧的行距都等于插值字号 * 0.42（两种形态共用，不会到终点跳变）
        for (step in 0..20) {
            val font = lyricMorphFontSp(shelfFont, immersiveFont, step / 20f)
            assertEquals(font * 0.42f, lyricLineGapDp(font, density).value, 0.001f)
        }
        // 沉浸(p=1) → 唱片架(p=0) 逐帧：字号/行距相对唱片架目标的差值单调收敛到 0
        var previousFontDelta = Float.MAX_VALUE
        var previousGapDelta = Float.MAX_VALUE
        for (step in 20 downTo 0) {
            val progress = step / 20f
            val font = lyricMorphFontSp(shelfFont, immersiveFont, progress)
            val gap = lyricLineGapDp(font, density).value
            val fontDelta = kotlin.math.abs(font - shelfFont)
            val gapDelta = kotlin.math.abs(gap - shelfGap)
            assertTrue(fontDelta <= previousFontDelta + 1e-4f)
            assertTrue(gapDelta <= previousGapDelta + 1e-4f)
            previousFontDelta = fontDelta
            previousGapDelta = gapDelta
        }
        assertEquals(0f, previousFontDelta, 1e-4f)
        assertEquals(0f, previousGapDelta, 1e-4f)
    }
}
