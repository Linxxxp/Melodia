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

    // 3.5.27：取消红心动画（直接驱动生产同一份 keyframes）：
    // 半径序列 1 → 峰值(1.4) → 0 单调（先增后减），圆心各帧恒定，外沿不出封面，
    // 时长 280ms 与加红心动效（240ms）同量级（240–300ms 区间内）
    private val cancelAnimation = TargetBasedAnimation(
        animationSpec = CoverDotCancelScaleSpec,
        typeConverter = Float.VectorConverter,
        initialValue = 1f,
        targetValue = 0f
    )

    private fun cancelFrameAt(millisecond: Long) = coverDotFrame(
        containerWidthPx = containerWidthPx,
        density = density,
        scale = cancelAnimation.getValueFromNanos(millisecond * 1_000_000L)
    )

    @Test
    fun `cancel animation duration matches like bounce magnitude and ends at zero`() {
        assertEquals(DOT_CANCEL_TOTAL_MS.toLong(), cancelAnimation.durationNanos / 1_000_000L)
        assertTrue(DOT_CANCEL_TOTAL_MS in 240..300)
        // 起始为常态半径（缩放 1），峰值与加红心同量级（1.4 倍），终点 0（不再绘制）
        assertEquals(1f, cancelAnimation.getValueFromNanos(0L), 1e-4f)
        assertEquals(DOT_BOUNCE_PEAK, cancelAnimation.getValueFromNanos(DOT_CANCEL_TOTAL_MS.toLong() / 2 * 1_000_000L), 1e-3f)
        assertEquals(0f, cancelAnimation.getValueFromNanos(DOT_CANCEL_TOTAL_MS.toLong() * 1_000_000L), 1e-4f)
    }

    @Test
    fun `cancel animation radius is monotonic up to peak then down to zero`() {
        val peakMs = DOT_CANCEL_TOTAL_MS.toLong() / 2
        var previous = 0f
        for (ms in 0L..peakMs) {
            val radius = cancelFrameAt(ms).radius
            assertTrue("半径在 ${ms}ms 帧未单调递增（$previous → $radius）", radius >= previous - 1e-6f)
            previous = radius
        }
        for (ms in peakMs..DOT_CANCEL_TOTAL_MS.toLong()) {
            val radius = cancelFrameAt(ms).radius
            assertTrue("半径在 ${ms}ms 帧未单调递减（$previous → $radius）", radius <= previous + 1e-6f)
            previous = radius
        }
    }

    @Test
    fun `cancel animation keeps center fixed and inside the cover at every frame`() {
        val rest = cancelFrameAt(0L)
        val centerInsetPx = with(density) { CoverDotCenterInset.toPx() }
        assertEquals(containerWidthPx - centerInsetPx, rest.centerX, 1e-3f)
        assertEquals(centerInsetPx, rest.centerY, 1e-3f)
        for (ms in 0L..DOT_CANCEL_TOTAL_MS.toLong()) {
            val frame = cancelFrameAt(ms)
            assertEquals("取消动画圆心 x 在 ${ms}ms 帧漂移", rest.centerX, frame.centerX, 0f)
            assertEquals("取消动画圆心 y 在 ${ms}ms 帧漂移", rest.centerY, frame.centerY, 0f)
            val edgeDistancePx = centerInsetPx - frame.radius
            assertTrue("取消动画外沿在 ${ms}ms 帧超出封面", edgeDistancePx > 0f)
        }
    }

    @Test
    fun `unlike reaction only animates for the currently playing song`() {
        // 当前播放的这首歌取消红心：播「放大再缩没」
        assertEquals(
            CoverDotLikeReaction.UNLIKE_CANCEL,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = false,
                liked = false,
                likedFellOff = true,
                currentlyPlaying = true,
                motionEnabled = true
            )
        )
        // 动效关闭：snap 直接消失（无中间帧，绝不进入动画规格）
        assertEquals(
            CoverDotLikeReaction.UNLIKE_SNAP,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = false,
                liked = false,
                likedFellOff = true,
                currentlyPlaying = true,
                motionEnabled = false
            )
        )
        // 非当前播放取消红心：不播动画直接消失
        assertEquals(
            CoverDotLikeReaction.UNLIKE_IDLE,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = false,
                liked = false,
                likedFellOff = true,
                currentlyPlaying = false,
                motionEnabled = true
            )
        )
        // 红心状态没变（停留在未红心）：不播任何动画
        assertEquals(
            CoverDotLikeReaction.UNLIKE_IDLE,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = false,
                liked = false,
                likedFellOff = false,
                currentlyPlaying = true,
                motionEnabled = true
            )
        )
    }

    @Test
    fun `track switch and first composition never animate the dot`() {
        // 切歌（trackKey 变化）：一律复位，不播取消/弹跳动画
        assertEquals(
            CoverDotLikeReaction.RESET,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = true,
                liked = false,
                likedFellOff = true,
                currentlyPlaying = true,
                motionEnabled = true
            )
        )
        // 首次组合：静默落位
        assertEquals(
            CoverDotLikeReaction.INITIAL,
            coverDotLikeReaction(
                firstRun = true,
                trackChanged = false,
                liked = false,
                likedFellOff = false,
                currentlyPlaying = true,
                motionEnabled = true
            )
        )
        // 加红心路径保持 3.5.21–3.5.26 行为：动效开弹跳、动效关直接落位
        assertEquals(
            CoverDotLikeReaction.LIKE_BOUNCE,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = false,
                liked = true,
                likedFellOff = false,
                currentlyPlaying = true,
                motionEnabled = true
            )
        )
        assertEquals(
            CoverDotLikeReaction.LIKE_SNAP,
            coverDotLikeReaction(
                firstRun = false,
                trackChanged = false,
                liked = true,
                likedFellOff = false,
                currentlyPlaying = true,
                motionEnabled = false
            )
        )
    }
}
