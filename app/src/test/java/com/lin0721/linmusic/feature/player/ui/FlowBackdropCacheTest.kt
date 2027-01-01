package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.math.roundToInt

// 4.4.3 A 组：流光底色位图缓存的等价性与命中行为。
// 4.4.2 里光斑渐变的「缓存 Brush + translate」路径与浅色渐进进度量化在真机上都出现观感回归，
// 已整体撤回 4.4.1 写法，对应的键/停靠色用例一并删除；这里只保留底色位图缓存（LRU-2）的用例。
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
}
