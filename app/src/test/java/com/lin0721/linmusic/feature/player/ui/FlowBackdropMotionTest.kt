package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 流光背景的相位推进与绘制参数只依赖纯计算模型，不需要设备即可断言：
// 相位推进确实改变绘制参数、幅度有界、暂停冻结后恢复连续、切歌交叉淡入中间值不越界
class FlowBackdropMotionTest {

    @Test
    fun `phase advance changes draw parameters`() {
        val start = FlowBackdropMotion.frame(phaseMs = 0L, crossfade = 1f)
        val moved = FlowBackdropMotion.frame(phaseMs = FlowBackdropMotion.TICK_MS, crossfade = 1f)
        assertNotEquals(start.baseOffsetX, moved.baseOffsetX)
        assertNotEquals(start.spots[0].centerX, moved.spots[0].centerX)
        // 低频推进：一帧的位移变化远小于整个幅度区间，不会出现跳位
        assertTrue(kotlin.math.abs(moved.baseOffsetX - start.baseOffsetX) < 0.01f)
    }

    @Test
    fun `single tick advance is clamped`() {
        val tick = FlowBackdropMotion.TICK_MS
        assertEquals(tick, FlowBackdropMotion.nextPhase(0L, tick))
        // 进程被挂起后回来的超大间隔只推进一步上限，不跳相位
        assertEquals(
            FlowBackdropMotion.MAX_STEP_MS,
            FlowBackdropMotion.nextPhase(0L, 30_000L)
        )
        // 时间倒退/停住时相位不动
        assertEquals(1_000L, FlowBackdropMotion.nextPhase(1_000L, 0L))
        assertEquals(1_000L, FlowBackdropMotion.nextPhase(1_000L, -50L))
    }

    @Test
    fun `draw parameters stay bounded over a full period`() {
        var phase = 0L
        repeat(600) {
            val frame = FlowBackdropMotion.frame(phaseMs = phase, crossfade = 1f)
            assertTrue(kotlin.math.abs(frame.baseOffsetX) <= FlowBackdropMotion.BASE_AMPLITUDE_X + 1e-6f)
            assertTrue(kotlin.math.abs(frame.baseOffsetY) <= FlowBackdropMotion.BASE_AMPLITUDE_Y + 1e-6f)
            assertTrue(frame.spots.size in 1..2)
            for (spot in frame.spots) {
                assertTrue(spot.centerX in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(spot.centerY in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(spot.radiusFraction > 0f && spot.radiusFraction < 1f)
                assertTrue(spot.alpha in 0f..0.35f)
            }
            assertTrue(frame.crossfade in 0f..1f)
            phase += FlowBackdropMotion.TICK_MS
        }
    }

    @Test
    fun `pause freezes phase and resume continues from it`() {
        // 播放：推进若干帧
        var phase = 0L
        repeat(20) { phase = FlowBackdropMotion.nextPhase(phase, FlowBackdropMotion.TICK_MS) }
        val frozen = phase
        // 暂停：循环不再推进，相位与绘制参数都停住
        repeat(20) { phase = frozen }
        assertEquals(frozen, phase)
        assertEquals(
            FlowBackdropMotion.frame(frozen, 1f),
            FlowBackdropMotion.frame(phase, 1f)
        )
        // 恢复：从冻结处继续推进（相位连续，不重新计时），且下一帧的变化量仍在单帧上界之内
        val resumed = FlowBackdropMotion.nextPhase(phase, FlowBackdropMotion.TICK_MS)
        assertEquals(phase + FlowBackdropMotion.TICK_MS, resumed)
        val before = FlowBackdropMotion.frame(phase, 1f)
        val after = FlowBackdropMotion.frame(resumed, 1f)
        val step = kotlin.math.abs(after.baseOffsetX - before.baseOffsetX)
        assertTrue(step > 0f)
        assertTrue(step < 0.01f)
    }

    @Test
    fun `crossfade progress is bounded and monotonic`() {
        val start = 1_000L
        assertEquals(0f, FlowBackdropMotion.crossfadeProgress(start, start), 0f)
        // 中间值一定在 (0,1) 内，不会闪黑也不会提前跳色
        val mid = FlowBackdropMotion.crossfadeProgress(
            start,
            start + FlowBackdropMotion.CROSSFADE_MS / 2
        )
        assertTrue(mid > 0f && mid < 1f)
        assertEquals(1f, FlowBackdropMotion.crossfadeProgress(start, start + 5_000L), 0f)
        var previous = 0f
        var phase = start
        repeat(30) {
            phase += FlowBackdropMotion.TICK_MS
            val progress = FlowBackdropMotion.crossfadeProgress(start, phase)
            assertTrue(progress in 0f..1f)
            assertTrue(progress >= previous)
            previous = progress
            // 过渡期间照样在推进，只是幅度同样有界
            val frame = FlowBackdropMotion.frame(phase, progress)
            assertTrue(kotlin.math.abs(frame.baseOffsetX) <= FlowBackdropMotion.BASE_AMPLITUDE_X + 1e-6f)
        }
    }
}
