package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

// 背景漂移的不依赖设备自检：只测相位累加与绘制参数的纯函数部分
class FlowDriftPhaseTest {

    private fun frame(
        phaseMs: Long,
        maxRotationDeg: Float = FLOW_DRIFT_MAX_ROTATION_DEG,
        scaleFrom: Float = 1.22f,
        scaleTo: Float = FLOW_DRIFT_MAX_SCALE,
        translateX: Float = FLOW_DRIFT_MAX_TRANSLATE,
        translateY: Float = 0.17f,
        rotationPeriodMs: Long = 9_000L,
        scalePeriodMs: Long = 12_000L,
        translatePeriodX: Long = 10_500L,
        translatePeriodY: Long = 9_000L
    ): FlowDriftFrame = flowDriftFrame(
        phaseMs = phaseMs,
        maxRotationDeg = maxRotationDeg,
        scaleFrom = scaleFrom,
        scaleTo = scaleTo,
        translateX = translateX,
        translateY = translateY,
        rotationPeriodMs = rotationPeriodMs,
        scalePeriodMs = scalePeriodMs,
        translatePeriodX = translatePeriodX,
        translatePeriodY = translatePeriodY
    )

    @Test
    fun `相位推进确实改变绘制参数`() {
        val start = frame(0L)
        val later = frame(3_200L)
        val changed = start.rotationDeg != later.rotationDeg ||
            start.scale != later.scale ||
            start.translationX != later.translationX ||
            start.translationY != later.translationY
        assertTrue("相位推进后绘制参数必须变化", changed)
    }

    @Test
    fun `漂移幅度始终在设定区间内`() {
        for (phase in 0L..120_000L step 250L) {
            val f = frame(phase)
            assertTrue("旋转超界: ${f.rotationDeg}", abs(f.rotationDeg) <= FLOW_DRIFT_MAX_ROTATION_DEG + 0.001f)
            assertTrue("缩放下界: ${f.scale}", f.scale >= FLOW_DRIFT_MIN_SCALE - 0.001f)
            assertTrue("缩放上界: ${f.scale}", f.scale <= FLOW_DRIFT_MAX_SCALE + 0.001f)
            assertTrue("横向位移超界: ${f.translationX}", abs(f.translationX) <= FLOW_DRIFT_MAX_TRANSLATE + 0.001f)
            assertTrue("纵向位移超界: ${f.translationY}", abs(f.translationY) <= FLOW_DRIFT_MAX_TRANSLATE + 0.001f)
        }
    }

    @Test
    fun `暂停冻结后恢复从当前相位连续续跑`() {
        val phase = FlowDriftPhase()
        phase.advance(16L)
        val beforePause = phase.phaseMs
        // 暂停期间没有帧推进：相位保持不变，绘制参数也随之定格
        assertEquals(beforePause, phase.advance(0L))
        assertEquals(beforePause, phase.advance(-32L))
        val pausedFrame = frame(beforePause)
        assertEquals(pausedFrame, frame(phase.phaseMs))
        // 恢复后从当前相位继续累加，不回到 0 也不跳段
        val resumed = phase.advance(16L)
        assertEquals(beforePause + 16L, resumed)
    }

    @Test
    fun `单帧步进有上限不跳位`() {
        val phase = FlowDriftPhase()
        phase.advance(16L)
        val beforeJank = phase.phaseMs
        phase.advance(5_000L)
        assertTrue("单帧推进必须被夹住", phase.phaseMs - beforeJank <= 96L)
    }

    @Test
    fun `越界的幅度参数被夹回设计区间`() {
        val f = frame(
            phaseMs = 1_000L,
            maxRotationDeg = 45f,
            scaleFrom = 0.4f,
            scaleTo = 9f,
            translateX = 0.9f,
            translateY = 0.01f
        )
        assertTrue(abs(f.rotationDeg) <= FLOW_DRIFT_MAX_ROTATION_DEG + 0.001f)
        assertTrue(f.scale in FLOW_DRIFT_MIN_SCALE..FLOW_DRIFT_MAX_SCALE)
        assertTrue(abs(f.translationX) <= FLOW_DRIFT_MAX_TRANSLATE + 0.001f)
        assertTrue(abs(f.translationY) <= FLOW_DRIFT_MAX_TRANSLATE + 0.001f)
    }
}
