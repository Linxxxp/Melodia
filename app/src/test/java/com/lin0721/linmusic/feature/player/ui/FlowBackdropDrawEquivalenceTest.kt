package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

// 3.5.35 A/D 改前改后等价断言：
// - 光斑位图化后绘制矩形/层透明度与旧 drawCircle(center, radius) 完全一致（A）
// - 色相量化误差有界（≤ 步长一半，缓慢呼吸下不可分辨）（A/D）
// - 颜色模型在量化网格参数上与 3.5.34 旧内联公式逐位一致（独立重算比对）（D）
// - 薄层停靠点改为相对 alpha（1/0/0.6），绘制期乘 sheenAlpha × layerAlpha，合成结果一致（D）
// - 渲染器/模型/渲染器池按 key 复用同一实例：Brush 复用不改变颜色与位置（D）
class FlowBackdropDrawEquivalenceTest {

    private val colors = listOf(
        Color(0xFF884422),
        Color(0xFF225588),
        Color(0xFF448822)
    )

    // ---- 以下为 3.5.34 旧 drawLayer 内联公式的独立复刻（vivid/lighten/darken/hueShift 原实现）----
    private fun legacyVivid(color: Color, amount: Float): Color {
        val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
        return Color(
            red = (lum + (color.red - lum) * amount).coerceIn(0f, 1f),
            green = (lum + (color.green - lum) * amount).coerceIn(0f, 1f),
            blue = (lum + (color.blue - lum) * amount).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }

    private fun legacyLighten(color: Color, amount: Float): Color =
        lerp(color, Color.White, amount.coerceIn(0f, 1f))

    private fun legacyDarken(color: Color, amount: Float): Color =
        lerp(color, Color.Black, amount.coerceIn(0f, 1f))

    private fun legacyHueShift(color: Color, degrees: Float): Color {
        if (degrees == 0f) return color
        val rad = Math.toRadians(degrees.toDouble())
        val cosA = kotlin.math.cos(rad).toFloat()
        val sinA = kotlin.math.sin(rad).toFloat()
        val r = color.red
        val g = color.green
        val b = color.blue
        val nr = (0.213f + cosA * 0.787f - sinA * 0.213f) * r +
            (0.715f - cosA * 0.715f - sinA * 0.715f) * g +
            (0.072f - cosA * 0.072f + sinA * 0.928f) * b
        val ng = (0.213f - cosA * 0.213f + sinA * 0.143f) * r +
            (0.715f + cosA * 0.285f + sinA * 0.140f) * g +
            (0.072f - cosA * 0.072f - sinA * 0.283f) * b
        val nb = (0.213f - cosA * 0.213f - sinA * 0.787f) * r +
            (0.715f - cosA * 0.715f + sinA * 0.715f) * g +
            (0.072f + cosA * 0.928f + sinA * 0.072f) * b
        return Color(nr.coerceIn(0f, 1f), ng.coerceIn(0f, 1f), nb.coerceIn(0f, 1f), color.alpha)
    }

    @Test
    fun `spot placement rect and alpha match legacy drawCircle`() {
        val frame = FlowBackdropMotion.frame(phaseMs = 123_456L, crossfade = 1f)
        val canvasWidth = 1080f
        val canvasHeight = 2400f
        val longEdge = maxOf(canvasWidth, canvasHeight)
        for (layerAlpha in listOf(1f, 0.5f, 0.25f)) {
            frame.spots.forEach { spot ->
                val placement = spot.placement(canvasWidth, canvasHeight, longEdge, layerAlpha)
                // 旧实现：center = (spot.centerX*w, spot.centerY*h)，radius = longEdge*radiusFraction
                val legacyCenterX = spot.centerX * canvasWidth
                val legacyCenterY = spot.centerY * canvasHeight
                val legacyRadius = longEdge * spot.radiusFraction
                assertEquals(legacyCenterX, placement.center.x)
                assertEquals(legacyCenterY, placement.center.y)
                assertEquals(legacyRadius, placement.radius)
                assertEquals(legacyCenterX - legacyRadius, placement.left)
                assertEquals(legacyCenterY - legacyRadius, placement.top)
                assertEquals(legacyRadius * 2f, placement.diameter)
                // 旧实现停靠点 alpha 乘 layerA；现在整层在绘制期乘 → 层透明度一致
                assertEquals(spot.alpha * layerAlpha, placement.alpha)
            }
        }
    }

    @Test
    fun `hue quantization error stays within half step and lands on grid`() {
        for (step in listOf(FLOW_HUE_QUANTUM_DEG, FLOW_SPOT_HUE_QUANTUM_DEG)) {
            var deg = -60f
            while (deg <= 60f) {
                val quantized = quantizeHueShift(deg, step)
                assertTrue("deg=$deg quantized=$quantized", abs(quantized - deg) <= step / 2f + 1e-4f)
                deg += 0.37f
            }
        }
        // 量化后的值都落在步长网格上
        var deg = -60f
        while (deg <= 60f) {
            assertEquals(
                0f,
                quantizeHueShift(deg, FLOW_SPOT_HUE_QUANTUM_DEG) % FLOW_SPOT_HUE_QUANTUM_DEG,
                1e-4f
            )
            deg += 0.5f
        }
    }

    @Test
    fun `color model on-grid params reproduce legacy inline colors`() {
        // 全部取量化网格点（底图/薄层 1° 网格、光斑 2° 网格），模型应与旧公式逐位一致
        val warmShift = 8f
        val coolShift = -18f
        val sheenHue = 40f
        val spotHues = listOf(12f, 0f, 6f)
        val model = flowLayerColorModel(colors, warmShift, coolShift, sheenHue, spotHues)

        val primary = legacyVivid(colors[0], 1.45f)
        val secondary = legacyVivid(colors.getOrElse(1) { primary }, 1.55f)
        val third = legacyVivid(colors.getOrElse(2) { legacyHueShift(primary, 140f) }, 1.55f)
        val warm = legacyLighten(legacyHueShift(lerp(primary, secondary, 0.42f), warmShift), 0.12f)
        val cool = legacyDarken(legacyHueShift(lerp(primary, third, 0.48f), coolShift), 0.14f)
        val deep = legacyDarken(cool, 0.46f)
        val expectedBase = listOf(
            warm,
            lerp(warm, primary, 0.55f),
            primary,
            lerp(primary, cool, 0.72f),
            deep
        )
        assertEquals(5, model.baseStops.size)
        assertEquals(expectedBase, model.baseStops)

        val sheenTint = legacyHueShift(lerp(primary, secondary, 0.65f), sheenHue)
        val sheenEnd = legacyHueShift(lerp(primary, third, 0.70f), -sheenHue)
        assertEquals(
            listOf(
                legacyLighten(sheenTint, 0.10f).copy(alpha = 1f),
                Color.Transparent,
                sheenEnd.copy(alpha = 0.60f)
            ),
            model.sheenStops
        )

        for (index in 0..2) {
            val spotColor = legacyVivid(colors[index], 1.70f).let { legacyHueShift(it, spotHues[index]) }
            assertEquals(spotColor, model.spotMids[index])
            assertEquals(lerp(spotColor, Color.White, 0.10f), model.spotCores[index])
        }
    }

    @Test
    fun `color model off-grid params match legacy at quantized grid point`() {
        // 非网格参数先按 renderer 的规则吸附到网格，再喂给模型（量化在 modelFor 层完成）；
        // 结果必须与旧公式在网格点上的模型完全一致（量化误差仅 ≤ 半步长色相）
        val warmDeg = 8.4f
        val model = flowLayerColorModel(
            colors,
            quantizeHueShift(warmDeg, FLOW_HUE_QUANTUM_DEG),
            quantizeHueShift(-18.4f, FLOW_HUE_QUANTUM_DEG),
            quantizeHueShift(40.4f, FLOW_HUE_QUANTUM_DEG),
            listOf(12.9f, -0.9f, 6.5f).map { quantizeHueShift(it, FLOW_SPOT_HUE_QUANTUM_DEG) }
        )
        val legacyAtGrid = flowLayerColorModel(colors, 8f, -18f, 40f, listOf(12f, 0f, 6f))
        // 吸附正确
        assertEquals(8f, quantizeHueShift(warmDeg, FLOW_HUE_QUANTUM_DEG), 1e-4f)
        assertEquals(-18f, quantizeHueShift(-18.4f, FLOW_HUE_QUANTUM_DEG), 1e-4f)
        assertEquals(12f, quantizeHueShift(12.9f, FLOW_SPOT_HUE_QUANTUM_DEG), 1e-4f)
        assertEquals(0f, quantizeHueShift(-0.9f, FLOW_SPOT_HUE_QUANTUM_DEG), 1e-4f)
        // 吸附后的颜色与网格点模型完全一致
        assertEquals(legacyAtGrid.baseStops, model.baseStops)
        assertEquals(legacyAtGrid.sheenStops, model.sheenStops)
        assertEquals(legacyAtGrid.spotMids, model.spotMids)
    }

    @Test
    fun `sheen stops carry relative alphas for draw-time scaling`() {
        val model = flowLayerColorModel(colors, 8f, -18f, 40f, listOf(12f, 0f, 6f))
        assertEquals(1f, model.sheenStops[0].alpha)
        assertEquals(0f, model.sheenStops[1].alpha)
        assertEquals(0.60f, model.sheenStops[2].alpha)
        // 旧实现：停靠点烘焙 sheenAlpha、再乘层 alpha；相对 alpha × sheenAlpha × layerAlpha 相同
        val sheenAlpha = 0.2f
        val layerAlpha = 0.6f
        assertEquals(sheenAlpha * layerAlpha, model.sheenStops[0].alpha * sheenAlpha * layerAlpha, 1e-6f)
    }

    @Test
    fun `renderer reuses color models per quantized key`() {
        val renderer = FlowLayerRenderer(colors)
        val buffer = FlowFrameBuffer()
        buffer.reset()
        buffer.baseWarmShiftDeg = 8.4f
        buffer.baseCoolShiftDeg = -18.4f
        buffer.sheenHueShiftDeg = 40.4f
        buffer.spots[0].hueShiftDeg = 12.9f
        buffer.spots[1].hueShiftDeg = -0.9f
        buffer.spots[2].hueShiftDeg = 6.5f
        val first = renderer.modelFor(buffer)
        // 同一量化 key → 同一模型实例（渐变/位图按模型复用，颜色与几何均不变）
        val second = renderer.modelFor(buffer)
        assertSame(first, second)
        assertEquals(first.baseStops, second.baseStops)
        // 同一量化网格内的漂移（< 半步长）映射到同一模型 → 66ms tick 大部分帧零重建
        buffer.baseWarmShiftDeg = 8.49f
        buffer.baseCoolShiftDeg = -18.49f
        buffer.sheenHueShiftDeg = 40.49f
        buffer.spots[0].hueShiftDeg = 12.99f
        buffer.spots[1].hueShiftDeg = -0.99f
        buffer.spots[2].hueShiftDeg = 6.99f
        assertSame(first, renderer.modelFor(buffer))
        // 跨过量化边界 → 新模型（缓慢呼吸下约 1 次/秒，亚毫秒级重建）
        buffer.baseWarmShiftDeg = 8.6f
        val third = renderer.modelFor(buffer)
        assertNotSame(first, third)
        assertEquals(
            flowLayerColorModel(colors, 9f, -18f, 40f, listOf(12f, 0f, 6f)).baseStops,
            third.baseStops
        )
    }

    @Test
    fun `renderer pool reuses one renderer per palette`() {
        val pool = FlowRendererPool()
        val first = pool.rendererFor(colors)
        assertSame(first, pool.rendererFor(colors))
        val other = listOf(Color(0xFF3366AA), Color(0xFFAA3366), Color(0xFF66AA33))
        val second = pool.rendererFor(other)
        assertNotSame(first, second)
        assertSame(second, pool.rendererFor(other))
        assertSame(first, pool.rendererFor(colors))
    }
}
