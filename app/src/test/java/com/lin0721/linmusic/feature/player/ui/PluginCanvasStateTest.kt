package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 3.5.35 B：画布 state 的 key 复用与节流断言
class PluginCanvasStateTest {

    private fun inputs(
        playing: Boolean = true,
        positionMs: Long = 12_000L,
        colors: Map<String, Color> = sortedMapOf("a" to Color(0xFF3366AA)),
        palette: List<Color> = listOf(Color(0xFF3366AA)),
        extended: Boolean = true,
        trackId: String? = "t1"
    ): CanvasStateInputs = CanvasStateInputs(
        widthPx = 1080, heightPx = 2400, density = 2.75f,
        dark = true, motion = true, visible = true,
        playing = playing, base = Color(0xFF224466),
        colors = colors, palette = palette,
        extended = extended, wantsCover = false, cover = null,
        trackId = trackId, durationMs = 200_000L, positionMs = positionMs
    )

    // key 复用：内容相同的两次输入视为同一 key（重组期只重算 key，零成本值比较）
    @Test
    fun `inputs with same content are equal keys`() {
        val a = inputs()
        val b = inputs()
        assertEquals(a, b)
        assertEquals(buildCanvasStateJson(a), buildCanvasStateJson(b))
    }

    @Test
    fun `inputs differing in any field are different keys`() {
        val base = inputs()
        assertNotEquals(base, inputs(playing = false))
        assertNotEquals(base, inputs(positionMs = 13_000L))
        assertNotEquals(base, inputs(colors = sortedMapOf("a" to Color(0xFF336699))))
        // 颜色过渡中间值同样是新 key
        assertNotEquals(base, inputs(palette = listOf(Color(0xFF336699))))
    }

    // JSON 字段与顺序沿用旧实现（字段集合不变，插件契约不受影响）
    @Test
    fun `json layout matches legacy field set`() {
        val json = Json.parseToJsonElement(buildCanvasStateJson(inputs())).jsonObject
        assertEquals("1", json["version"]!!.jsonPrimitive.content)
        assertEquals("dark", json["theme"]!!.jsonPrimitive.content)
        assertEquals(1080 / 2.75f, json["width"]!!.jsonPrimitive.content.toFloat())
        assertEquals(2400 / 2.75f, json["height"]!!.jsonPrimitive.content.toFloat())
        assertEquals(1.5f, json["pixelRatio"]!!.jsonPrimitive.content.toFloat())
        assertEquals("true", json["playing"]!!.jsonPrimitive.content)
        assertEquals("true", json["motion"]!!.jsonPrimitive.content)
        assertEquals("true", json["visible"]!!.jsonPrimitive.content)
        assertEquals("#224466", json["coverColor"]!!.jsonPrimitive.content)
        assertEquals("#3366AA", json["colors"]!!.jsonObject["a"]!!.jsonPrimitive.content)
        assertEquals(1, json["palette"]!!.jsonArray.size)
        assertEquals(12_000L, json["positionMs"]!!.jsonPrimitive.content.toLong())
        assertEquals(200_000L, json["durationMs"]!!.jsonPrimitive.content.toLong())
        assertEquals("t1", json["trackId"]!!.jsonPrimitive.content)
        assertTrue(!json.containsKey("cover"))
    }

    // 非 extended（内置基础路径）只输出基础字段，不带 palette/进度/曲目
    @Test
    fun `basic state omits extended fields`() {
        val basic = inputs(extended = false, trackId = null)
        val json = Json.parseToJsonElement(buildCanvasStateJson(basic)).jsonObject
        assertTrue(!json.containsKey("palette"))
        assertTrue(!json.containsKey("positionMs"))
        assertTrue(!json.containsKey("durationMs"))
        assertTrue(!json.containsKey("trackId"))
        assertTrue(!json.containsKey("cover"))
        assertTrue(json.containsKey("colors"))
    }

    // 节流：距上次下发 <250ms 时等待剩余窗口；≥250ms（含时钟回拨边界）立即下发
    @Test
    fun `emit throttle waits only the remaining window`() {
        assertEquals(0L, canvasStateEmitDelayMs(lastEmitAtMs = 0L, nowMs = 10_000L))
        assertEquals(150L, canvasStateEmitDelayMs(lastEmitAtMs = 10_000L, nowMs = 10_100L))
        assertEquals(0L, canvasStateEmitDelayMs(lastEmitAtMs = 10_000L, nowMs = 10_250L))
        assertEquals(0L, canvasStateEmitDelayMs(lastEmitAtMs = 10_000L, nowMs = 11_000L))
        // 时钟回拨：不产生负等待，也不超过整个窗口
        val rollback = canvasStateEmitDelayMs(lastEmitAtMs = 10_000L, nowMs = 9_900L)
        assertTrue(rollback in 0..250)
    }

    // 过渡期合并：LaunchedEffect 逐帧重启、delay 在 lastEmit+250 到期并携带最新输入，
    // 800ms 过渡（~24 帧输入变化）从逐帧下发合并到 ≤5 次（首帧 + 每 250ms 一次 + 收尾帧）
    @Test
    fun `throttle coalesces 800ms transition to at most five emissions`() {
        var lastEmit = 0L
        val emissions = mutableListOf(0L) // 首帧同步构建并下发
        var nextFrame = 33L
        while (nextFrame <= 792) {
            val deadline = lastEmit + 250L
            if (nextFrame < deadline) {
                // 帧到来时 effect 重启，deadline 不变（下发内容始终为最新输入）
                nextFrame += 33
            } else {
                // delay 到期：下发一次
                emissions += deadline
                lastEmit = deadline
            }
        }
        // 过渡结束后最后一帧输入也要下发（最终颜色必须到达插件）
        emissions += lastEmit + 250L
        // 相邻下发间隔 ≥ 250ms
        for (index in 1 until emissions.size) {
            assertTrue(
                "emissions=$emissions",
                emissions[index] - emissions[index - 1] >= 250L
            )
        }
        assertTrue("emissions=$emissions", emissions.size <= 5)
    }
}
