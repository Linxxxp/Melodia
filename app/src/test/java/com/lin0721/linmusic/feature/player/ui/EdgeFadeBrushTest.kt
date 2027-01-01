package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 4.4.2 C 组：歌词视口边缘羽化按尺寸缓存 Brush 的等价性断言。
// 停靠点构造与 4.4.1 之前逐帧 buildList + toTypedArray 的行为逐条一致；
// 尺寸不变时逐帧复用同一 Brush，尺寸变化才重建
class EdgeFadeBrushTest {

    // 旧实现参照（4.4.1 之前的内联逻辑）：改前改后停靠点完全一致
    private fun legacyStops(topFraction: Float, bottomFraction: Float): Array<Pair<Float, Color>> {
        val stops = buildList {
            add(0f to if (topFraction > 0f) Color.Transparent else Color.Black)
            if (topFraction > 0f) add(topFraction to Color.Black)
            add(1f - bottomFraction to Color.Black)
            add(1f to if (bottomFraction > 0f) Color.Transparent else Color.Black)
        }
        return stops.toTypedArray()
    }

    // 与旧实现逐条一致（含 0 羽化高度的退化分支）
    @Test
    fun `edge fade stops match legacy construction`() {
        val samples = listOf(0f, 0.001f, 0.02f, 0.1f, 0.25f, 0.5f)
        for (top in samples) {
            for (bottom in samples) {
                val legacy = legacyStops(top, bottom)
                val current = edgeFadeStops(top, bottom)
                assertEquals("top=$top bottom=$bottom", legacy.size, current.size)
                for (index in legacy.indices) {
                    assertEquals(legacy[index].first, current[index].first, 0f)
                    assertEquals(legacy[index].second, current[index].second)
                }
            }
        }
        // 典型播放页：32dp / 800px 视口 → 0.04 上下羽化
        val typical = edgeFadeStops(0.04f, 0.04f)
        assertEquals(4, typical.size)
        assertEquals(0f, typical[0].first, 0f)
        assertEquals(Color.Transparent, typical[0].second)
        assertEquals(0.04f, typical[1].first, 0f)
        assertEquals(Color.Black, typical[1].second)
        assertEquals(0.96f, typical[2].first, 0f)
        assertEquals(1f, typical[3].first, 0f)
        assertEquals(Color.Transparent, typical[3].second)
    }

    // 尺寸不变（比例不变）→ 键不变 → 逐帧命中零重建；尺寸变化 → 键变化 → 重建一次
    @Test
    fun `brush cache hits while viewport keeps size and rebuilds on resize`() {
        val cache = LruKeyedCache<Brush>(EDGE_FADE_BRUSH_CACHE_ENTRIES)
        var builds = 0
        fun brushFor(topFraction: Float, bottomFraction: Float): Brush =
            cache.obtain(edgeFadeBrushCacheKey(topFraction, bottomFraction)) {
                builds++
                Brush.verticalGradient(colorStops = edgeFadeStops(topFraction, bottomFraction))
            }

        val viewportHeightPx = 800
        val edgeDp = 32f
        val density = 2.75f
        val fraction = ((edgeDp * density) / viewportHeightPx).coerceIn(0f, 0.5f)
        // 滚动 300 帧：视口尺寸不变，逐帧复用
        brushFor(fraction, fraction)
        assertEquals(1, builds)
        repeat(300) {
            brushFor(fraction, fraction)
        }
        assertEquals("同尺寸逐帧不得重建", 1, builds)
        // 视口高度变化（转屏/分屏）→ 比例变化 → 重建一次，随后又稳定复用
        val newFraction = ((edgeDp * density) / 400).coerceIn(0f, 0.5f)
        assertTrue(newFraction != fraction)
        brushFor(newFraction, newFraction)
        assertEquals(2, builds)
        repeat(60) {
            brushFor(newFraction, newFraction)
        }
        assertEquals(2, builds)
        // 键以比例区分：不同比例不同键
        assertTrue(edgeFadeBrushCacheKey(fraction, fraction) != edgeFadeBrushCacheKey(newFraction, newFraction))
    }

    // LRU 容量足够覆盖同屏几种典型视口（手机竖屏/横屏/平板/分屏），不会互相挤出
    @Test
    fun `cache capacity covers typical viewport sizes`() {
        val cache = LruKeyedCache<Brush>(EDGE_FADE_BRUSH_CACHE_ENTRIES)
        var builds = 0
        val edgePx = 88f
        val heights = listOf(800, 1280, 400, 2400, 1080, 720, 600, 1600, 900, 1440, 320, 2000, 500, 960, 640, 1120)
        assertTrue(heights.size <= EDGE_FADE_BRUSH_CACHE_ENTRIES)
        val fractions = heights.map { (edgePx / it).coerceIn(0f, 0.5f) }
        for (f in fractions) {
            cache.obtain(edgeFadeBrushCacheKey(f, f)) { builds++; Brush.verticalGradient(0f to Color.Black) }
        }
        assertEquals(heights.size, builds)
        // 逐个回访：全部命中（容量未被挤出）
        for (f in fractions) {
            cache.obtain(edgeFadeBrushCacheKey(f, f)) { error("典型视口档位不应被挤出") }
        }
        assertEquals(heights.size, builds)
    }
}
