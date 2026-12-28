package com.lin0721.linmusic.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AuroraCard 的 15fps 相位模式：往返进度与原 infiniteRepeatable(tween, Reverse) 等效
class AuroraCardTest {

    @Test
    fun `aurora ping pong progress goes up and back down over the cycle`() {
        // 单程中点前单调上升，中点后对称下降；周期边界严格落在 0/1
        assertEquals(0f, auroraPingPongProgress(0L, 9000L), 1e-4f)
        assertEquals(1f, auroraPingPongProgress(9000L, 9000L), 1e-4f)
        assertEquals(0f, auroraPingPongProgress(18000L, 9000L), 1e-4f)
        assertEquals(1f, auroraPingPongProgress(27000L, 9000L), 1e-4f)
        var previous = 0f
        for (step in 1..9) {
            val p = auroraPingPongProgress(step * 1000L, 9000L)
            assertTrue("rising step=$step p=$p", p >= previous)
            previous = p
        }
        // 最后一跳（相位 9000）恰好是单程终点
        assertEquals(1f, previous, 1e-4f)
        previous = 1f
        for (step in 1..9) {
            val p = auroraPingPongProgress(9000L + step * 1000L, 9000L)
            assertTrue("falling step=$step p=$p", p <= previous)
            previous = p
        }
    }

    @Test
    fun `aurora secondary phase starts at its original initial value`() {
        // 原动画 phaseSecondary 初值 0.65（0.65 × (1 - ease(0))），相位 0 处换算结果一致
        assertEquals(0.65f, 0.65f * (1f - auroraPingPongProgress(0L, 10500L)), 1e-4f)
    }
}
