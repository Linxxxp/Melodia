package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

// 红点缩放回归：切换红心的弹跳必须以圆心为原点等量放大——动画各帧圆心坐标恒定
//（距封面顶/右各 15.5dp），不再按动画半径回推导致圆心漂移；峰值 1.4 倍与总时长 240ms 保持不变
class CurrentTrackDotFrameTest {

    // 与 UI 测试环境无关：几何只依赖 density 与容器宽度，任取一组自洽值即可
    private val density = Density(density = 2.75f, fontScale = 1f)
    private val containerWidthPx = 1080f

    // 直接驱动生产用的同一份 keyframes 规格，逐帧采样真实动画曲线
    private val animation = TargetBasedAnimation(
        animationSpec = CoverDotBounceScaleSpec,
        typeConverter = Float.VectorConverter,
        initialValue = 1f,
        targetValue = 1f
    )

    private fun frameAt(millisecond: Long) = coverDotFrame(
        containerWidthPx = containerWidthPx,
        density = density,
        scale = animation.getValueFromNanos(millisecond * 1_000_000L)
    )

    @Test
    fun `dot center stays fixed across every animation frame`() {
        val rest = frameAt(0L)
        val centerInsetPx = with(density) { CoverDotCenterInset.toPx() }
        // 静止帧：圆心距右/顶各 15.5dp
        assertEquals(containerWidthPx - centerInsetPx, rest.centerX, 1e-3f)
        assertEquals(centerInsetPx, rest.centerY, 1e-3f)

        // 1ms 步进采样整个 240ms 动画：每一帧圆心坐标与静止帧完全一致
        var frames = 0
        for (ms in 0L..DOT_BOUNCE_TOTAL_MS.toLong()) {
            val frame = frameAt(ms)
            assertEquals("圆心 x 在 ${ms}ms 帧漂移", rest.centerX, frame.centerX, 0f)
            assertEquals("圆心 y 在 ${ms}ms 帧漂移", rest.centerY, frame.centerY, 0f)
            frames++
        }
        assertTrue(frames > DOT_BOUNCE_TOTAL_MS)
    }

    @Test
    fun `bounce peak and duration are unchanged`() {
        val peakMs = DOT_BOUNCE_TOTAL_MS.toLong() / 2
        assertEquals(DOT_BOUNCE_PEAK, animation.getValueFromNanos(peakMs * 1_000_000L), 1e-3f)
        // 峰值 1.4 倍不引入新值；结束帧回到 1f
        assertEquals(1.4f, DOT_BOUNCE_PEAK, 0f)
        assertEquals(DOT_BOUNCE_TOTAL_MS.toLong(), animation.durationNanos / 1_000_000L)
        assertEquals(1f, animation.getValueFromNanos(DOT_BOUNCE_TOTAL_MS.toLong() * 1_000_000L), 1e-4f)
    }

    @Test
    fun `outer edge stays inside the cover at every frame`() {
        for (ms in 0L..DOT_BOUNCE_TOTAL_MS.toLong()) {
            val frame = frameAt(ms)
            // 距右/顶外沿距离恒为 15.5dp − 半径，全程为正（红点不出封面、不贴边）
            val edgeDistancePx = with(density) { CoverDotCenterInset.toPx() } - frame.radius
            assertTrue("外沿在 ${ms}ms 帧超出封面", edgeDistancePx > 0f)
            val restRadius = with(density) { CoverDotRadius.toPx() }
            if (ms == 0L) {
                assertEquals(restRadius, frame.radius, 1e-3f)
            } else {
                assertTrue(frame.radius >= restRadius - 1e-3f)
            }
            // 峰值帧外沿 = 15.5dp − 4.9dp = 10.6dp，仍在封面内部
            if (ms == DOT_BOUNCE_TOTAL_MS.toLong() / 2) {
                assertEquals(
                    with(density) { (CoverDotCenterInset - CoverDotRadius * DOT_BOUNCE_PEAK).toPx() },
                    edgeDistancePx,
                    abs(with(density) { CoverDotRadius.toPx() }) * 1e-3f
                )
            }
        }
    }
}
