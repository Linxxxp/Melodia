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
            assertEquals(3, frame.spots.size)
            for (spot in frame.spots) {
                assertTrue(spot.centerX in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(spot.centerY in FlowBackdropMotion.SPOT_MIN..FlowBackdropMotion.SPOT_MAX)
                assertTrue(
                    spot.radiusFraction in FlowBackdropMotion.SPOT_RADIUS_MIN..FlowBackdropMotion.SPOT_RADIUS_MAX
                )
                assertTrue(spot.alpha in 0f..FlowBackdropMotion.SPOT_ALPHA_MAX)
                assertTrue(spot.colorSlot in 0..2)
                assertTrue(kotlin.math.abs(spot.hueShiftDeg) <= FlowBackdropMotion.HUE_SHIFT_MAX_DEG)
                assertTrue(spot.coreStop in 0.35f..0.55f)
            }
            assertTrue(kotlin.math.abs(frame.baseWarmShiftDeg) <= FlowBackdropMotion.HUE_SHIFT_MAX_DEG)
            assertTrue(kotlin.math.abs(frame.baseCoolShiftDeg) <= FlowBackdropMotion.HUE_SHIFT_MAX_DEG)
            assertTrue(kotlin.math.abs(frame.sheenHueShiftDeg) <= FlowBackdropMotion.HUE_SHIFT_MAX_DEG)
            assertTrue(frame.sheenAlpha in 0.14f..0.26f)
            assertTrue(frame.crossfade in 0f..1f)
            phase += FlowBackdropMotion.TICK_MS
        }
    }

    @Test
    fun `three spots use distinct palette slots with bounded fill`() {
        val frame = FlowBackdropMotion.frame(phaseMs = 0L, crossfade = 1f)
        // 三枚光斑分别取主色/次色/互补色槽，不再对同一色做明暗变化
        assertEquals(listOf(0, 1, 2), frame.spots.map { it.colorSlot })
        assertEquals(3, frame.spots.map { it.colorSlot }.distinct().size)
        // 位置/周期各自错开，画面有流动感而非同步呼吸
        assertEquals(3, frame.spots.map { it.centerX }.distinct().size)
        assertEquals(3, frame.spots.map { it.centerY }.distinct().size)
        // 轻量预算：三枚光斑半径总和受控，填充量仍低于旧双大光斑实现
        val area = frame.spots.sumOf { (it.radiusFraction * it.radiusFraction).toDouble() }
        assertTrue(area < 0.36)
        // 渐变底冷暖漂移方向相反，让画面有明确层次
        assertTrue(frame.baseCoolShiftDeg < 0f)
        assertTrue(frame.sheenAlpha > 0f)
        // 色相随时间缓慢漂移，但单帧变化很小（不闪烁）
        val later = FlowBackdropMotion.frame(
            phaseMs = FlowBackdropMotion.TICK_MS * 2,
            crossfade = 1f
        )
        assertTrue(later.spots[0].hueShiftDeg != frame.spots[0].hueShiftDeg)
        assertTrue(
            kotlin.math.abs(later.spots[0].hueShiftDeg - frame.spots[0].hueShiftDeg) < 2f
        )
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
    fun `new layered backdrop stays below previous fill budget`() {
        val frame = FlowBackdropMotion.frame(phaseMs = 0L, crossfade = 1f)
        val pi = kotlin.math.PI.toFloat()
        // 旧实现：2 层 1.4x overscan 渐变底 + 半径 0.64/0.50 两枚光斑
        val oldFill = 2f * 1.4f * 1.4f + pi * (0.64f * 0.64f + 0.50f * 0.50f)
        // 新实现：2 层 1.36x 渐变底 + 半径 0.40/0.33/0.25 三枚光斑
        val spotArea = frame.spots.sumOf { (it.radiusFraction * it.radiusFraction).toDouble() }
            .toFloat()
        val newFill = 2f * 1.36f * 1.36f + pi * spotArea
        assertTrue(newFill < oldFill)
        // 实测模型填充量仍显著下降；多层色彩靠调色板色相与三光斑而非堆面积
        assertTrue(newFill <= oldFill * 0.90f)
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

    // 3.5.35 D：绘制路径改走可复用帧缓冲（fillFrameBuffer 原地写参），帧参数必须与
    // frame() 逐位一致——66ms tick 零分配的同时观感不变
    @Test
    fun `reusable frame buffer matches frame exactly`() {
        val buffer = FlowFrameBuffer()
        val crossfades = listOf(1f, 0.35f, 0f)
        var phase = 0L
        repeat(120) {
            for (crossfade in crossfades) {
                buffer.reset()
                FlowBackdropMotion.fillFrameBuffer(phase, crossfade, buffer)
                val frame = FlowBackdropMotion.frame(phase, crossfade)
                assertEquals(frame.baseOffsetX, buffer.baseOffsetX)
                assertEquals(frame.baseOffsetY, buffer.baseOffsetY)
                assertEquals(frame.crossfade, buffer.crossfade)
                assertEquals(frame.baseWarmShiftDeg, buffer.baseWarmShiftDeg)
                assertEquals(frame.baseCoolShiftDeg, buffer.baseCoolShiftDeg)
                assertEquals(frame.sheenHueShiftDeg, buffer.sheenHueShiftDeg)
                assertEquals(frame.sheenAlpha, buffer.sheenAlpha)
                assertEquals(3, buffer.spots.size)
                for (index in 0..2) {
                    assertEquals(frame.spots[index], buffer.spots[index])
                }
            }
            phase += FlowBackdropMotion.TICK_MS
        }
    }

    // 3.5.35 D：缓冲复用同一组 Spot 实例（原地写参，不逐 tick 新建 Frame + 3 Spot + List）
    @Test
    fun `frame buffer reuses the same spot instances across ticks`() {
        val buffer = FlowFrameBuffer()
        val identityBefore = buffer.spots.map { System.identityHashCode(it) }
        repeat(50) {
            FlowBackdropMotion.fillFrameBuffer(it * FlowBackdropMotion.TICK_MS, 1f, buffer)
        }
        assertEquals(identityBefore, buffer.spots.map { System.identityHashCode(it) })
    }
}
