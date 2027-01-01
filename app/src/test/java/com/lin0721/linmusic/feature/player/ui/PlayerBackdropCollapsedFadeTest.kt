package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.lin0721.linmusic.core.ui.theme.smoothVerticalGradient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

// 4.4.2 B 组：浅色播放页 Collapsed 背景的等价性断言。
// 进度读取下移到绘制期 + 渐变按 1/64 量化档位缓存后：
// 0/1 两端严格取端点色、量化偏差 ≤ 半档（每通道 ≤ 1/128）、动画期缓存的重建次数只随档位数走
class PlayerBackdropCollapsedFadeTest {

    private val headerTint = Color(0xFFF3C9B8) // 浅调头部色（模拟 coverHeaderTint 产物）
    private val base = Color(0xFF884422)       // 封面主色

    private fun exactLerp(fraction: Float): Color = lerp(headerTint, base, fraction.coerceIn(0f, 1f))

    // 端点严格：0 → headerTint，1 → base（与旧实现的 t<=0 / t>=1 分支一致）
    @Test
    fun `endpoints resolve exactly`() {
        assertEquals(headerTint, collapsedLightFadeFillColor(headerTint, base, 0f))
        assertEquals(headerTint, collapsedLightFadeFillColor(headerTint, base, -0.3f))
        assertEquals(base, collapsedLightFadeFillColor(headerTint, base, 1f))
        assertEquals(base, collapsedLightFadeFillColor(headerTint, base, 1.7f))
        assertEquals(0f, quantizedLightFadeFraction(0f), 0f)
        assertEquals(1f, quantizedLightFadeFraction(1f), 0f)
    }

    // 与逐帧精确插值不可分辨：任意进度下每通道偏差 ≤ 半档（1/128）+ 两次 sRGB 8-bit 舍入（2/255）
    @Test
    fun `quantized fill color deviates at most half bucket from exact interpolation`() {
        val maxDev = 1f / 128f + 2f / 255f + 1e-6f
        var fraction = 0f
        while (fraction <= 1f) {
            val quantized = collapsedLightFadeFillColor(headerTint, base, fraction)
            val exact = exactLerp(fraction)
            assertTrue(
                "fraction=$fraction red dev=${kotlin.math.abs(quantized.red - exact.red)}",
                kotlin.math.abs(quantized.red - exact.red) <= maxDev
            )
            assertTrue(
                "fraction=$fraction green dev=${kotlin.math.abs(quantized.green - exact.green)}",
                kotlin.math.abs(quantized.green - exact.green) <= maxDev
            )
            assertTrue(
                "fraction=$fraction blue dev=${kotlin.math.abs(quantized.blue - exact.blue)}",
                kotlin.math.abs(quantized.blue - exact.blue) <= maxDev
            )
            fraction += 1f / 512f
        }
    }

    // 量化函数单调不减、偏差 ≤ 半档
    @Test
    fun `quantized fraction is monotonic and within half bucket`() {
        var previous = -1f
        var fraction = 0f
        while (fraction <= 1f) {
            val q = quantizedLightFadeFraction(fraction)
            assertTrue(q in 0f..1f)
            assertTrue("fraction=$fraction q=$q", q >= previous)
            assertTrue(
                "fraction=$fraction deviation=${kotlin.math.abs(q - fraction)}",
                kotlin.math.abs(q - fraction) <= 1f / 128f + 1e-6f
            )
            previous = q
            fraction += 1f / 512f
        }
        // 过界输入钳制
        assertEquals(0f, quantizedLightFadeFraction(-1f), 0f)
        assertEquals(1f, quantizedLightFadeFraction(2f), 0f)
    }

    // 可见色随进度单向推进：任何一帧都不比上一帧更靠近旧色（杜绝量化导致的来回跳）
    @Test
    fun `fill color moves monotonically from header tint to base`() {
        var previous = collapsedLightFadeFillColor(headerTint, base, 0f)
        var fraction = 0f
        while (fraction <= 1f) {
            val current = collapsedLightFadeFillColor(headerTint, base, fraction)
            val distToTint = kotlin.math.abs(current.red - headerTint.red) +
                kotlin.math.abs(current.green - headerTint.green) +
                kotlin.math.abs(current.blue - headerTint.blue)
            val previousDist = kotlin.math.abs(previous.red - headerTint.red) +
                kotlin.math.abs(previous.green - headerTint.green) +
                kotlin.math.abs(previous.blue - headerTint.blue)
            assertTrue("fraction=$fraction", distToTint >= previousDist - 2f / 255f - 1e-6f)
            previous = current
            fraction += 1f / 256f
        }
    }

    // 渐变缓存命中行为：900ms@60fps 的线性动画扫过 ≤ 65 个档位，重建次数 = 档位数；
    // 动画结束后的静止期（滚动/静止帧）全部命中、零重建
    @Test
    fun `gradient cache rebuilds only on bucket changes and hits during stillness`() {
        val cache = LruKeyedCache<Brush>(COLLAPSED_LIGHT_FADE_STEPS + 1)
        var builds = 0
        fun brushFor(fraction: Float): Brush {
            val fillColor = collapsedLightFadeFillColor(headerTint, base, fraction)
            return cache.obtain("${fillColor.value}") {
                builds++
                Brush.smoothVerticalGradient(
                    from = fillColor,
                    to = Color.Transparent,
                    startY = 0f,
                    endY = 1100f,
                    fadeEndFraction = 0.8f,
                    steps = 64
                )
            }
        }
        // 900ms@60fps ≈ 54 帧 0→1 线性推进（模拟 dynamicCoverProgress 逐帧驱动）
        val frames = 54
        val visited = mutableSetOf<Int>()
        repeat(frames) { frame ->
            val fraction = frame / (frames - 1f)
            visited.add((quantizedLightFadeFraction(fraction) * COLLAPSED_LIGHT_FADE_STEPS).roundToInt())
            brushFor(fraction)
        }
        assertTrue("visited=${visited.size}", visited.size <= COLLAPSED_LIGHT_FADE_STEPS + 1)
        assertEquals("重建次数应等于扫过的档位数", visited.size, builds)
        // 动画结束后的静止/滚动期：进度不再变化，逐帧全部命中
        repeat(120) {
            brushFor(1f)
        }
        assertEquals("静止期不得再重建", visited.size, builds)
    }

    // LRU 容量覆盖全部档位：任意进度序列都不会把在用档位挤出缓存
    @Test
    fun `cache capacity covers all quantized buckets`() {
        val cache = LruKeyedCache<Brush>(COLLAPSED_LIGHT_FADE_STEPS + 1)
        var builds = 0
        fun keyFor(fraction: Float): String =
            "${collapsedLightFadeFillColor(headerTint, base, fraction).value}"
        var fraction = 0f
        while (fraction <= 1f) {
            cache.obtain(keyFor(fraction)) { builds++; Brush.verticalGradient(0f to Color.Black) }
            fraction += 1f / (COLLAPSED_LIGHT_FADE_STEPS * 4f)
        }
        assertEquals(COLLAPSED_LIGHT_FADE_STEPS + 1, builds)
        // 回扫全区间：全部命中
        fraction = 0f
        while (fraction <= 1f) {
            cache.obtain(keyFor(fraction)) { error("全档位应保留在缓存内") }
            fraction += 1f / (COLLAPSED_LIGHT_FADE_STEPS * 4f)
        }
        assertEquals(COLLAPSED_LIGHT_FADE_STEPS + 1, builds)
    }
}
