package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

// 4.4.2 A 组：流光层缓存复用的等价性与命中行为。
// 位图缓存在交叉淡化序列下只在首帧各建一次、其后全部命中；光斑渐变键在淡化期不漂移，
// 复用不改变颜色/半径（中心经画布平移映射，绘制几何与逐帧新建一致）
class FlowBackdropCacheTest {

    // 计数包装：create 走 obtain 的工厂参数，builds 记录真实重建次数
    private class CountingCache(maxEntries: Int) {
        var builds = 0
        val cache = LruKeyedCache<String>(maxEntries)
        fun obtain(key: String, tag: String = "v"): String = cache.obtain(key) {
            builds++
            "$tag#${builds}"
        }
    }

    // A.1：交叉淡化 900ms（约 14 个 tick）每帧以 from/to 两个色值各取一次底图：
    // LRU-2 只在首帧各重建一次，之后全部命中
    @Test
    fun `base bitmap cache builds once per color during crossfade then always hits`() {
        val counted = CountingCache(FLOW_BASE_CACHE_ENTRIES)
        val fromKey = flowBaseBitmapCacheKey(Color(0xFF884422), 1344, 1344)
        val toKey = flowBaseBitmapCacheKey(Color(0xFF2266AA), 1344, 1344)
        assertNotEquals(fromKey, toKey)
        // 真实首帧：两种色各建一次
        counted.obtain(fromKey, "from")
        counted.obtain(toKey, "to")
        assertEquals(2, counted.builds)
        // 淡化期其余帧：全部命中
        val crossfadeTicks = (FlowBackdropMotion.CROSSFADE_MS / FlowBackdropMotion.TICK_MS).toInt() + 1
        repeat(crossfadeTicks) {
            assertEquals("from#1", counted.obtain(fromKey, "must-hit"))
            assertEquals("to#2", counted.obtain(toKey, "must-hit"))
        }
        assertEquals(2, counted.builds)
    }

    // A.1：同色同尺寸键稳定；尺寸/色变才换键；第 3 种色（下一次切歌）只踢最久未访问一条
    @Test
    fun `base bitmap cache is keyed by color and size and evicts least recent`() {
        val counted = CountingCache(FLOW_BASE_CACHE_ENTRIES)
        val colorA = Color(0xFF884422)
        val colorB = Color(0xFF2266AA)
        // 同色同尺寸 → 同键（Color 打包值确定）
        assertEquals(flowBaseBitmapCacheKey(colorA, 100, 100), flowBaseBitmapCacheKey(colorA, 100, 100))
        assertEquals(flowBaseBitmapCacheKey(colorA, 100, 100), flowBaseBitmapCacheKey(Color(0xFF884422), 100, 100))
        assertNotEquals(flowBaseBitmapCacheKey(colorA, 100, 100), flowBaseBitmapCacheKey(colorA, 200, 100))
        assertNotEquals(flowBaseBitmapCacheKey(colorA, 100, 100), flowBaseBitmapCacheKey(colorB, 100, 100))

        val keyA = flowBaseBitmapCacheKey(colorA, 100, 100)
        val keyB = flowBaseBitmapCacheKey(colorB, 100, 100)
        counted.obtain(keyA, "A")
        counted.obtain(keyB, "B")
        counted.obtain(keyA, "hit") // 访问 A 后 B 成为最旧
        assertEquals(2, counted.builds)
        // 第三种色（快照/切歌）：踢掉最久未访问的 B
        counted.obtain(flowBaseBitmapCacheKey(Color(0xFFCC5599), 100, 100), "C")
        assertEquals(3, counted.builds)
        counted.obtain(keyA, "hit") // A 仍命中
        assertEquals(3, counted.builds)
        counted.obtain(keyB, "B-rebuilt") // B 被挤出后允许重建一次
        assertEquals(4, counted.builds)
    }

    // A.1：切歌产生的淡化色对恰好两个（当前可见合成色 + 新目标色），LRU-2 覆盖整个淡化期
    @Test
    fun `crossfade color pair yields exactly two distinct base cache keys`() {
        val base = Color(0xFFE53935)
        val oldColors = resolveFlowPalette(base, listOf(Color(0xFF43A047)))
        val newColors = resolveFlowPalette(Color(0xFF1E88E5), emptyList())
        val fromColor = beginNextFlowCrossfade(oldColors, oldColors, 1f, newColors).first[0]
        val toColor = newColors[0]
        val size = (1344f * 1.4f).roundToInt()
        val keys = listOf(fromColor, toColor).map { flowBaseBitmapCacheKey(it, size, size) }
        assertEquals(2, keys.distinct().size)
    }

    // A.2：光斑渐变键由（色调, 半径档）决定，与层 alpha 无关——淡化期 layerA 逐帧变化，
    // 键与缓存的停靠色保持不变，逐帧全部命中
    @Test
    fun `spot brush key stays constant across layer alpha sweep`() {
        val color = Color(0xFF884422)
        val spotTint = lerp(color, Color.White, 0.32f)
        val radiusPx = flowSpotRadiusBucket(1080f * 0.64f)
        val key = flowSpotBrushCacheKey(spotTint, radiusPx)
        val counted = CountingCache(FLOW_SPOT_BRUSH_CACHE_ENTRIES)
        counted.obtain(key, "spot")
        for (step in 0..20) {
            // 生产绘制路径：键只由（色调, 半径档）构成，层 alpha 经 drawCircle 参数调制
            assertEquals(key, flowSpotBrushCacheKey(spotTint, radiusPx))
            // 停靠色不随层 alpha 变化（旧实现每帧把 layerA 乘进首停靠点，键与渐变都逐帧新建）
            val stops = flowSpotGradientStops(spotTint, 0.30f)
            assertEquals(spotTint.copy(alpha = 0.30f), stops[0])
            assertEquals(Color.Transparent, stops[1])
            assertEquals("spot#1", counted.obtain(key, "must-hit"))
        }
        assertEquals(1, counted.builds)
        // 半径档变化（换视口）才换键
        assertNotEquals(key, flowSpotBrushCacheKey(spotTint, flowSpotRadiusBucket(1080f * 0.50f)))
    }

    // A.2：光斑渐变与旧实现等价——首停靠点 = spotTint（有效 alpha = 光斑自身 alpha × 层 alpha），
    // 末停靠点透明；半径档与精确半径差 < 0.5px
    @Test
    fun `spot gradient stops and radius bucket match legacy rendering`() {
        val color = Color(0xFF884422)
        val tint0 = lerp(color, Color.White, 0.32f)
        val tint1 = lerp(color, Color.White, 0.52f)
        val spotAlpha0 = 0.30f
        val spotAlpha1 = 0.24f
        for (step in 0..20) {
            val layerA = step / 20f
            // 旧：首停靠点 alpha = spot.alpha * layerA（逐帧烘焙进 shader）
            // 新：停靠点 alpha = spot.alpha，层 alpha 经 paint 调制。
            // 两条路径都经 sRGB 8-bit 分量舍入，有效 alpha 差 ≤ 1 LSB（1/255），观感不可分辨
            val legacyCenterAlpha0 = spotAlpha0 * layerA
            val newStops0 = flowSpotGradientStops(tint0, spotAlpha0)
            assertEquals(tint0.copy(alpha = legacyCenterAlpha0).red, newStops0[0].red, 0f)
            assertEquals(tint0.copy(alpha = legacyCenterAlpha0).green, newStops0[0].green, 0f)
            assertEquals(tint0.copy(alpha = legacyCenterAlpha0).blue, newStops0[0].blue, 0f)
            assertEquals(legacyCenterAlpha0, newStops0[0].alpha * layerA, 1f / 255f + 1e-6f)
            assertEquals(Color.Transparent, newStops0[1])
            val newStops1 = flowSpotGradientStops(tint1, spotAlpha1)
            assertEquals(spotAlpha1 * layerA, newStops1[0].alpha * layerA, 1f / 255f + 1e-6f)
            assertEquals(Color.Transparent, newStops1[1])
        }
        // 半径档：与精确半径偏差 < 0.5px，且不小于 1
        for (longEdge in listOf(360f, 720f, 1080f, 2400f)) {
            for (fraction in listOf(0.64f, 0.50f)) {
                val exact = longEdge * fraction
                val bucket = flowSpotRadiusBucket(exact)
                assertTrue("exact=$exact bucket=$bucket", kotlin.math.abs(bucket - exact) < 0.5f)
                assertTrue(bucket >= 1)
            }
        }
        assertEquals(1, flowSpotRadiusBucket(0.2f))
    }

    // A.2：淡化期 4 条在用渐变（2 枚光斑 × 2 套色调）在 LRU 容量内逐帧命中
    @Test
    fun `spot brush cache holds both layers across crossfade then always hits`() {
        val counted = CountingCache(FLOW_SPOT_BRUSH_CACHE_ENTRIES)
        val fromColor = Color(0xFF884422)
        val toColor = Color(0xFF2266AA)
        val longEdge = 1080f
        repeat(2) { index ->
            for (color in listOf(fromColor, toColor)) {
                val tint = lerp(color, Color.White, if (index == 0) 0.32f else 0.52f)
                val radiusPx = flowSpotRadiusBucket(longEdge * if (index == 0) 0.64f else 0.50f)
                counted.obtain(flowSpotBrushCacheKey(tint, radiusPx), "build")
            }
        }
        assertEquals(4, counted.builds)
        val crossfadeTicks = (FlowBackdropMotion.CROSSFADE_MS / FlowBackdropMotion.TICK_MS).toInt() + 1
        repeat(crossfadeTicks) {
            for (index in 0..1) {
                for (color in listOf(fromColor, toColor)) {
                    val tint = lerp(color, Color.White, if (index == 0) 0.32f else 0.52f)
                    val radiusPx = flowSpotRadiusBucket(longEdge * if (index == 0) 0.64f else 0.50f)
                    counted.obtain(flowSpotBrushCacheKey(tint, radiusPx), "must-hit")
                }
            }
        }
        assertEquals(4, counted.builds)
    }
}
