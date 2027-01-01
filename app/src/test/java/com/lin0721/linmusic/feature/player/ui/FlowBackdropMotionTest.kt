package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // 3.5.31 车机滑动优化（六项之 5 + 过渡冻结）：定格门生效期间相位保持不变，
    // 解除后与原 nextPhase 逐位一致——拖动/惯性/展开收起过渡期间背景定格，
    // 恢复后从定格相位零跳变续跑，静止/播放态推进行为与 3.5.30 完全一致
    @Test
    fun `phase hold keeps phase and resumes exactly like legacy path`() {
        // hold 期间无论 delta 多大，相位都定格
        assertEquals(4_200L, flowPhaseAdvance(hold = true, phaseMs = 4_200L, deltaMs = 66L))
        assertEquals(4_200L, flowPhaseAdvance(hold = true, phaseMs = 4_200L, deltaMs = 30_000L))
        assertEquals(4_200L, flowPhaseAdvance(hold = true, phaseMs = 4_200L, deltaMs = 0L))
        // 解除后与原路径逐位一致（含步进上限与倒退保护）
        assertEquals(FlowBackdropMotion.nextPhase(4_200L, 66L), flowPhaseAdvance(false, 4_200L, 66L))
        assertEquals(
            FlowBackdropMotion.nextPhase(0L, 30_000L),
            flowPhaseAdvance(hold = false, phaseMs = 0L, deltaMs = 30_000L)
        )
        assertEquals(1_000L, flowPhaseAdvance(hold = false, phaseMs = 1_000L, deltaMs = -50L))
        // 连续场景：定格若干个 tick 后恢复推进，相位恰好等于定格值 + 恢复后的步进
        var phase = 10_000L
        repeat(5) { phase = flowPhaseAdvance(hold = true, phaseMs = phase, deltaMs = 66L) }
        assertEquals(10_000L, phase)
        phase = flowPhaseAdvance(hold = false, phaseMs = phase, deltaMs = 66L)
        assertEquals(10_066L, phase)
    }

    // 3.5.32 回归降级：冻结总开关关闭后，过渡区间内也不冻结（整段过渡走 3.5.30 实时绘制路径）；
    // 几何带阈值（0.001/0.999）仍保留在 playerBackdropTransitionFrozen 内，供翻回开关时复用
    @Test
    fun `backdrop transition freeze disabled gate never freezes`() {
        assertFalse(BACKDROP_TRANSITION_FREEZE_ENABLED)
        val samples = floatArrayOf(0f, 0.001f, 0.0011f, 0.25f, 0.5f, 0.75f, 0.9989f, 0.999f, 1f)
        for (dockT in samples) {
            assertFalse(playerBackdropTransitionFrozen(dockT))
        }
        // 全区间采样（步长 1/64）无遗漏：任何 dockT 下都不进入冻结/快照路径
        var t = 0f
        repeat(65) {
            assertFalse(playerBackdropTransitionFrozen(t))
            t += 1f / 64f
        }
    }

    // 3.5.31 引入、3.5.32 保留（不受冻结开关影响）：拖动期相位定格。hold=true 定格、hold=false 逐位等同 nextPhase
    @Test
    fun `shelf drag phase hold stays enabled after freeze downgrade`() {
        val phase = 4_200L
        assertEquals(phase, flowPhaseAdvance(hold = true, phaseMs = phase, deltaMs = 66L))
        assertEquals(
            FlowBackdropMotion.nextPhase(phase, 66L),
            flowPhaseAdvance(hold = false, phaseMs = phase, deltaMs = 66L)
        )
    }

    @Test
    fun `draw parameters stay bounded over a full period`() {
        var phase = 0L
        repeat(600) {
            val frame = FlowBackdropMotion.frame(phaseMs = phase, crossfade = 1f)
            assertTrue(kotlin.math.abs(frame.baseOffsetX) <= FlowBackdropMotion.BASE_AMPLITUDE_X + 1e-6f)
            assertTrue(kotlin.math.abs(frame.baseOffsetY) <= FlowBackdropMotion.BASE_AMPLITUDE_Y + 1e-6f)
            // 3.5.53 起回到 2.9.0 观感：两枚光斑（旧断言的 3 光斑模型已废弃）
            assertEquals(2, frame.spots.size)
            for (spot in frame.spots) {
                assertTrue(spot.centerX in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(spot.centerY in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(spot.alpha in 0f..FlowBackdropMotion.SPOT_ALPHA_MAX)
                assertTrue(spot.colorSlot in 0..2)
                assertTrue(kotlin.math.abs(spot.hueShiftDeg) <= FlowBackdropMotion.HUE_SHIFT_MAX_DEG)
                assertTrue(spot.coreStop in 0.35f..0.55f)
            }
            assertEquals(0f, frame.baseWarmShiftDeg, 0f)
            assertEquals(0f, frame.baseCoolShiftDeg, 0f)
            assertEquals(0f, frame.sheenHueShiftDeg, 0f)
            assertEquals(0f, frame.sheenAlpha, 0f)
            assertTrue(frame.crossfade in 0f..1f)
            phase += FlowBackdropMotion.TICK_MS
        }
    }

    @Test
    fun `two spots share base hue slot with distinct bounded paths`() {
        val frame = FlowBackdropMotion.frame(phaseMs = 0L, crossfade = 1f)
        // 两枚光斑都取主色槽（3.5.53 起不再混入次色/互补槽位）
        assertEquals(listOf(0, 0), frame.spots.map { it.colorSlot })
        assertEquals(2, frame.spots.size)
        // 半径与透明度回到 2.9.0 口径：0.64/0.50、0.30/0.24
        assertEquals(FlowBackdropMotion.SPOT0_RADIUS_FRACTION, frame.spots[0].radiusFraction, 0f)
        assertEquals(FlowBackdropMotion.SPOT1_RADIUS_FRACTION, frame.spots[1].radiusFraction, 0f)
        assertEquals(0.30f, frame.spots[0].alpha, 0f)
        assertEquals(0.24f, frame.spots[1].alpha, 0f)
        // 位置/周期各自错开，画面有流动感而非同步呼吸
        assertNotEquals(frame.spots[0].centerX, frame.spots[1].centerX)
        assertNotEquals(frame.spots[0].centerY, frame.spots[1].centerY)
        // 位置持续有界且随相位变化
        var phase = 0L
        var moved = false
        repeat(200) {
            val f = FlowBackdropMotion.frame(phase, 1f)
            for (spot in f.spots) {
                assertTrue(spot.centerX in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(spot.centerY in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
            }
            if (f.spots[0].centerX != frame.spots[0].centerX) moved = true
            phase += FlowBackdropMotion.TICK_MS
        }
        assertTrue(moved)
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
    fun `settled backdrop draws single layer and crossfade draws two`() {
        val a = listOf(
            androidx.compose.ui.graphics.Color(0xFF884422),
            androidx.compose.ui.graphics.Color(0xFF225588),
            androidx.compose.ui.graphics.Color(0xFF448822)
        )
        val b = listOf(
            androidx.compose.ui.graphics.Color(0xFF2266AA),
            androidx.compose.ui.graphics.Color(0xFFAA3355),
            androidx.compose.ui.graphics.Color(0xFF55AA88)
        )
        // 淡化激活期（from != to 且进度未完成）：两层都画
        assertTrue(flowCrossfadeBlending(a, b, 0f))
        assertTrue(flowCrossfadeBlending(a, b, 0.5f))
        assertTrue(flowCrossfadeBlending(a, b, 0.9998f))
        // 过渡完成（进度 ≥ 0.9999）或静止（from == to）：只画单层，避免常态双倍填充
        assertFalse(flowCrossfadeBlending(a, b, 0.9999f))
        assertFalse(flowCrossfadeBlending(a, b, 1f))
        assertFalse(flowCrossfadeBlending(a, a, 0f))
        assertFalse(flowCrossfadeBlending(a, a, 0.5f))
        // 淡化期光斑半径为 2.9.0 口径的 0.64/0.50（整层 overscan 1.4 见常量定义处注释）
        val frame = FlowBackdropMotion.frame(phaseMs = 0L, crossfade = 1f)
        assertEquals(2, frame.spots.size)
        val spotArea = frame.spots.sumOf { (it.radiusFraction * it.radiusFraction).toDouble() }
        assertEquals(
            (FlowBackdropMotion.SPOT0_RADIUS_FRACTION * FlowBackdropMotion.SPOT0_RADIUS_FRACTION +
                FlowBackdropMotion.SPOT1_RADIUS_FRACTION * FlowBackdropMotion.SPOT1_RADIUS_FRACTION).toDouble(),
            spotArea,
            1e-6
        )
    }

    @Test
    fun `resolved flow palette picks distinct hues from cover palette`() {
        val base = androidx.compose.ui.graphics.Color(0xFFE53935) // 红
        val palette = listOf(
            androidx.compose.ui.graphics.Color(0xFFE53935),
            androidx.compose.ui.graphics.Color(0xFF43A047), // 绿
            androidx.compose.ui.graphics.Color(0xFF1E88E5)  // 蓝
        )
        val colors = resolveFlowPalette(base, palette)
        assertEquals(3, colors.size)
        val hues = colors.map { it.flowHueDegrees() }
        for (i in hues.indices) {
            for (j in i + 1 until hues.size) {
                val diff = kotlin.math.abs(hues[i] - hues[j]) % 360f
                val distance = minOf(diff, 360f - diff)
                assertTrue(distance >= 28f)
            }
        }
    }

    @Test
    fun `resolved flow palette falls back to complementary hues when palette is grayscale`() {
        val base = androidx.compose.ui.graphics.Color(0xFF336699)
        val colors = resolveFlowPalette(
            base,
            listOf(
                androidx.compose.ui.graphics.Color(0xFF777777),
                androidx.compose.ui.graphics.Color(0xFFBBBBBB)
            )
        )
        assertEquals(3, colors.size)
        val baseHue = base.flowHueDegrees()
        for (color in colors.drop(1)) {
            val diff = kotlin.math.abs(baseHue - color.flowHueDegrees()) % 360f
            assertTrue(minOf(diff, 360f - diff) >= 28f)
        }
    }

    @Test
    fun `flow advance gate stops when paused backgrounded or UiMotion off`() {
        assertTrue(FlowBackdropMotion.shouldAdvance(playing = true, motionEnabled = true, resumed = true))
        assertFalse(
            FlowBackdropMotion.shouldAdvance(playing = false, motionEnabled = true, resumed = true)
        )
        assertFalse(
            FlowBackdropMotion.shouldAdvance(playing = true, motionEnabled = true, resumed = false)
        )
        assertFalse(
            FlowBackdropMotion.shouldAdvance(playing = true, motionEnabled = false, resumed = true)
        )
    }

    @Test
    fun `shelf lyric skips 60fps sweep loop while immersive runs it`() {
        assertFalse(
            shouldRunLyricSweepFrameLoop(
                isCurrentSlot = true,
                isPlaying = true,
                motionEnabled = true,
                sweepFrameLoop = false
            )
        )
        assertTrue(
            shouldRunLyricSweepFrameLoop(
                isCurrentSlot = true,
                isPlaying = true,
                motionEnabled = true,
                sweepFrameLoop = true
            )
        )
    }

    @Test
    fun `track change crossfade keeps both opaque color layers`() {
        val old = listOf(
            androidx.compose.ui.graphics.Color(0xFF884422),
            androidx.compose.ui.graphics.Color(0xFF225588),
            androidx.compose.ui.graphics.Color(0xFF448822)
        )
        val new = listOf(
            androidx.compose.ui.graphics.Color(0xFF2266AA),
            androidx.compose.ui.graphics.Color(0xFFAA3355),
            androidx.compose.ui.graphics.Color(0xFF55AA88)
        )
        // 任何中间帧都保持三色槽完整、全不透明，不会出现空层/黑层
        for (step in 0..20) {
            val p = step / 20f
            val blended = blendFlowColors(old, new, p)
            assertEquals(3, blended.size)
            assertTrue(blended.all { it.alpha == 1f })
            assertEquals(old[0], blendFlowColors(old, new, 0f)[0])
            assertEquals(new[0], blendFlowColors(old, new, 1f)[0])
        }
        // 两套色层交叉淡入的中间值既不等于旧色也不等于新色，且始终落在两者明度范围内
        val mid = blendFlowColors(old, new, 0.5f)
        assertNotEquals(old, mid)
        assertNotEquals(new, mid)
        assertTrue(mid.all { it.alpha == 1f && it.red > 0.1f && it.blue > 0.1f })
    }

    @Test
    fun `dual layer track crossfade frame order is strictly old to new`() {
        val old = listOf(
            androidx.compose.ui.graphics.Color(0xFF884422),
            androidx.compose.ui.graphics.Color(0xFF225588),
            androidx.compose.ui.graphics.Color(0xFF448822)
        )
        val newColors = listOf(
            androidx.compose.ui.graphics.Color(0xFF2266AA),
            androidx.compose.ui.graphics.Color(0xFFAA3355),
            androidx.compose.ui.graphics.Color(0xFF55AA88)
        )
        // 新色板到达前先快照当前可见层作为不透明底层，上层从 alpha=0 开始叠加
        val (bottom, top) = beginNextFlowCrossfade(old, old, 1f, newColors)
        assertEquals(old, bottom)
        assertEquals(newColors, top)

        fun distance(a: List<androidx.compose.ui.graphics.Color>, b: List<androidx.compose.ui.graphics.Color>): Float =
            a.indices.sumOf { i ->
                val c1 = a[i]
                val c2 = b[i]
                (kotlin.math.abs(c1.red - c2.red) +
                    kotlin.math.abs(c1.green - c2.green) +
                    kotlin.math.abs(c1.blue - c2.blue)).toDouble()
            }.toFloat()

        val frames = (0..20).map { step ->
            val progress = FlowBackdropMotion.crossfadeProgress(
                0L,
                FlowBackdropMotion.CROSSFADE_MS * step / 20L
            )
            snapshotVisibleFlowColors(bottom, top, progress)
        }
        // 第一帧≈旧色、末帧≈新色
        assertTrue(distance(frames.first(), old) < 1e-4f)
        assertTrue(distance(frames.last(), newColors) < 1e-4f)
        // 中间逐帧只允许单向远离旧色、靠近新色：任何一帧都不能比上一帧更接近旧色（杜绝新→旧→新三段跳）
        var previousToOld = distance(frames.first(), old)
        var previousToNew = distance(frames.first(), newColors)
        for ((index, frame) in frames.withIndex().drop(1)) {
            val toOld = distance(frame, old)
            val toNew = distance(frame, newColors)
            assertTrue(
                "step=$index toOld=$toOld previous=$previousToOld frame=$frame",
                toOld >= previousToOld - 1e-5f
            )
            assertTrue(
                "step=$index toNew=$toNew previous=$previousToNew frame=$frame",
                toNew <= previousToNew + 1e-5f
            )
            previousToOld = toOld
            previousToNew = toNew
        }
        val mid = frames[frames.size / 2]
        assertNotEquals(old, mid)
        assertNotEquals(newColors, mid)
    }

    @Test
    fun `consecutive track changes start from current visible composite without jump`() {
        val a = listOf(
            androidx.compose.ui.graphics.Color(0xFF884422),
            androidx.compose.ui.graphics.Color(0xFF225588),
            androidx.compose.ui.graphics.Color(0xFF448822)
        )
        val b = listOf(
            androidx.compose.ui.graphics.Color(0xFF2266AA),
            androidx.compose.ui.graphics.Color(0xFFAA3355),
            androidx.compose.ui.graphics.Color(0xFF55AA88)
        )
        val c = listOf(
            androidx.compose.ui.graphics.Color(0xFFFFAA22),
            androidx.compose.ui.graphics.Color(0xFF22AA88),
            androidx.compose.ui.graphics.Color(0xFF8822CC)
        )
        // 第一首 A → B 进行到 40% 时又连切到 C
        val first = beginNextFlowCrossfade(a, a, 1f, b)
        val visibleBeforeSecondCut = snapshotVisibleFlowColors(first.first, first.second, 0.4f)
        val second = beginNextFlowCrossfade(first.first, first.second, 0.4f, c)

        // 第二次切歌的底层必须是当前屏幕可见的混合色，上层 C 从 alpha=0 起步
        assertEquals(visibleBeforeSecondCut, second.first)
        assertEquals(c, second.second)
        assertEquals(visibleBeforeSecondCut, snapshotVisibleFlowColors(second.first, second.second, 0f))
        assertNotEquals(a, second.first)
        assertNotEquals(b, second.first)
        // 切歌第一帧与切歌前最后一帧完全一致，没有闪色窗口
        assertEquals(
            snapshotVisibleFlowColors(first.first, first.second, 0.4f),
            snapshotVisibleFlowColors(second.first, second.second, 0f)
        )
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

    // ------------------------------------------------------------------
    // 4.4.2 A 组等价性断言
    // ------------------------------------------------------------------

    // 门控标量（motionScalars）与绘制帧（frame()）必须是同一套运动量：逐相位逐槽位精确相等，
    // 保证「标量门控」看到的运动与「绘制帧」完全一致
    @Test
    fun `motion scalars match frame extraction exactly`() {
        val scalars = FloatArray(FLOW_MOTION_SCALAR_COUNT)
        var phase = 0L
        repeat(400) {
            FlowBackdropMotion.motionScalars(phase, scalars)
            val frame = FlowBackdropMotion.frame(phase, 1f)
            assertEquals(frame.baseOffsetX, scalars[0], 0f)
            assertEquals(frame.baseOffsetY, scalars[1], 0f)
            assertEquals(frame.spots[0].centerX, scalars[2], 0f)
            assertEquals(frame.spots[0].centerY, scalars[3], 0f)
            assertEquals(frame.spots[0].radiusFraction, scalars[4], 0f)
            assertEquals(frame.spots[1].centerX, scalars[5], 0f)
            assertEquals(frame.spots[1].centerY, scalars[6], 0f)
            assertEquals(frame.spots[1].radiusFraction, scalars[7], 0f)
            phase += FlowBackdropMotion.TICK_MS
        }
    }

    // 4.4.1 的旧门控（frame 对象比较）作为参照实现：新标量门控在任意相位对/视口下
    // 必须给出逐位一致的判定（阈值与语义不变）
    @Test
    fun `scalar gate matches frame based gate semantics`() {
        val legacy: (FlowBackdropFrame, FlowBackdropFrame, Int, Int, Float) -> Boolean =
            { before, after, widthPx, heightPx, minPx ->
                if (widthPx <= 0 || heightPx <= 0) {
                    true
                } else {
                    val longEdge = maxOf(widthPx, heightPx).toFloat()
                    var moved = kotlin.math.abs((after.baseOffsetX - before.baseOffsetX) * widthPx) >= minPx
                    if (!moved) moved = kotlin.math.abs((after.baseOffsetY - before.baseOffsetY) * heightPx) >= minPx
                    if (!moved) {
                        val count = minOf(before.spots.size, after.spots.size)
                        for (index in 0 until count) {
                            val a = before.spots[index]
                            val b = after.spots[index]
                            if (kotlin.math.abs((b.centerX - a.centerX) * widthPx) >= minPx) { moved = true; break }
                            if (kotlin.math.abs((b.centerY - a.centerY) * heightPx) >= minPx) { moved = true; break }
                            if (kotlin.math.abs((b.radiusFraction - a.radiusFraction) * longEdge) >= minPx) { moved = true; break }
                        }
                    }
                    moved
                }
            }
        val before = FloatArray(FLOW_MOTION_SCALAR_COUNT)
        val after = FloatArray(FLOW_MOTION_SCALAR_COUNT)
        val viewports = listOf(0 to 0, 1 to 1, 720 to 1280, 1080 to 2400, 768 to 1024, 2000 to 860)
        var phase = 0L
        repeat(240) {
            val step = if (it % 3 == 0) 0L else FlowBackdropMotion.TICK_MS
            FlowBackdropMotion.motionScalars(phase, before)
            FlowBackdropMotion.motionScalars(phase + step, after)
            val legacyBefore = FlowBackdropMotion.frame(phase, 1f)
            val legacyAfter = FlowBackdropMotion.frame(phase + step, 1f)
            for ((w, h) in viewports) {
                val scalarResult = flowMotionScalarsMoveAtLeast(before, after, w, h, 0.6f)
                val legacyResult = legacy(legacyBefore, legacyAfter, w, h, 0.6f)
                assertEquals("phase=$phase step=$step viewport=${w}x$h", legacyResult, scalarResult)
            }
            phase += FlowBackdropMotion.TICK_MS
        }
        // 边界语义：视口未知（0 尺寸）一律重绘；半径是常量，永不触发半径档判定
        val stationary = FloatArray(FLOW_MOTION_SCALAR_COUNT).also {
            FlowBackdropMotion.motionScalars(12_345L, it)
        }
        assertFalse(flowMotionScalarsMoveAtLeast(stationary, stationary, 1080, 2400, 0.6f))
        assertTrue(flowMotionScalarsMoveAtLeast(stationary, stationary, 0, 0, 0.6f))
        assertTrue(flowMotionScalarsMoveAtLeast(stationary, stationary, 0, 2400, 0.6f))
        assertTrue(flowMotionScalarsMoveAtLeast(stationary, stationary, 1080, 0, 0.6f))
    }

    // A.3：交叉淡化起点必须按逻辑相位计。慢速流动时显示相位被亚像素门控冻结、落后逻辑相位
    // 100–200ms；旧实现取显示相位起步，第一 tick 就带 (落后量/900ms) ≈ 10–20% 不透明度；
    // 新实现取逻辑相位起步，首 tick 进度回到 ~0，首帧绘制（显示相位尚未追上）也为 0
    @Test
    fun `crossfade started from logical phase keeps first tick opacity near zero`() {
        val displayPhase = 10_000L
        val logicalPhase = displayPhase + 180L // 亚像素门控导致的 180ms 落后
        val firstTickPhase = logicalPhase + FlowBackdropMotion.TICK_MS

        val legacyFirstTick = FlowBackdropMotion.crossfadeProgress(displayPhase, firstTickPhase)
        val fixedFirstTick = FlowBackdropMotion.crossfadeProgress(logicalPhase, firstTickPhase)
        // 旧实现第一 tick 就有明显不透明度（bug）；新实现接近 0
        assertTrue("旧实现首 tick 进度应为正：$legacyFirstTick", legacyFirstTick > 0.15f)
        assertTrue(fixedFirstTick < legacyFirstTick)
        assertTrue(
            fixedFirstTick <= FlowBackdropMotion.TICK_MS / FlowBackdropMotion.CROSSFADE_MS.toFloat() + 1e-6f
        )
        // 起点相位处进度恒为 0：首帧绘制（新层 alpha=0）与旧视觉一致
        assertEquals(0f, FlowBackdropMotion.crossfadeProgress(logicalPhase, logicalPhase), 0f)
        assertEquals(0f, FlowBackdropMotion.crossfadeProgress(logicalPhase, displayPhase), 0f)
        // 全淡化期推进单调有界（起点改逻辑相位后语义不变）
        var previous = 0f
        for (step in 0..15) {
            val progress = FlowBackdropMotion.crossfadeProgress(
                logicalPhase,
                logicalPhase + FlowBackdropMotion.CROSSFADE_MS * step / 15L
            )
            assertTrue(progress in 0f..1f)
            assertTrue(progress >= previous)
            previous = progress
        }
    }
}
