package com.lin0721.linmusic.core.player

import com.lin0721.linmusic.core.ui.theme.pickBaseColor
import com.lin0721.linmusic.core.ui.theme.vibrant.defaultVibrantFilter
import com.lin0721.linmusic.core.ui.theme.vibrant.medianCutQuantize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 4.4.2 D 组：内嵌封面降采样解码的采样档位与取色等价性。
// decodeByteArray 从整图解码改为按 480 档 inSampleSize 解码：
// 采样档位数学有界（解码长边落在 [target, 2·target)），且降采样不改变取色主色
class CoverDecodeSamplingTest {

    // 采样档位不变式：源长边 ≥ targetEdge 时，解码长边 = 源长边 / inSample 落在
    // [targetEdge, 2·targetEdge)；更小的源图原样解码（inSample = 1）；inSample 恒为 2 的幂
    @Test
    fun `sample size keeps decoded long edge within target band`() {
        val sources = listOf(
            3000 to 3000, // 典型内嵌封面（此前会整图解码 9MP）
            2048 to 2048,
            1400 to 1400,
            960 to 959,
            959 to 960,
            720 to 720,
            640 to 640,
            481 to 480,
            480 to 480,
            300 to 300,
            120 to 90,
            64 to 64
        )
        for ((w, h) in sources) {
            val sample = sampledInSampleSize(w, h, 480)
            assertTrue("inSampleSize 必须是 2 的幂：$sample", sample and (sample - 1) == 0 && sample >= 1)
            val longEdge = maxOf(w, h)
            if (longEdge >= 480) {
                val decoded = longEdge / sample
                assertTrue("w=$w h=$h sample=$sample decoded=$decoded", decoded >= 480)
                assertTrue("w=$w h=$h sample=$sample decoded=$decoded", decoded < 960)
            } else {
                assertEquals("小图不采样：w=$w h=$h", 1, sample)
            }
        }
        // 档位阶梯：960 长边恰好压到 480 档，越大图采样越深
        assertEquals(2, sampledInSampleSize(960, 960, 480))
        assertEquals(4, sampledInSampleSize(1920, 1080, 480))
        assertEquals(4, sampledInSampleSize(3000, 3000, 480))
        assertEquals(8, sampledInSampleSize(6000, 6000, 480))
        // 无效输入原样解码
        assertEquals(1, sampledInSampleSize(0, 0, 480))
        assertEquals(1, sampledInSampleSize(100, 100, 0))
    }

    private fun argb(r: Int, g: Int, b: Int, a: Int = 255): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    // 合成封面场景（比例固定，与分辨率无关）：
    // 70% 深红主色块 + 15% 蓝色次色块 + 15% 暗色渐变边，红色为最大色相组
    private fun scenePixels(width: Int, height: Int): IntArray {
        val pixels = IntArray(width * height)
        val blueStart = (width * 0.70f).toInt()
        val darkStart = (width * 0.85f).toInt()
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = when {
                    x >= darkStart -> argb((60 + (y * 40 / height)), 20, 20) // 暗红渐变边
                    x >= blueStart -> argb(30, 40, 200)                      // 蓝色次色块
                    else -> argb(190, 30, 30)                                // 深红主色块
                }
            }
        }
        return pixels
    }

    // 取色管线与生产一致：medianCutQuantize(64, defaultVibrantFilter) → pickBaseColor
    private fun baseColorOf(pixels: IntArray) = pickBaseColor(medianCutQuantize(pixels, 64, ::defaultVibrantFilter))

    // 降采样不改变取色主色：同一场景在「整图解码」（960×960）与「inSampleSize=2 降采样解码」
    // （480×480）两种尺寸下，取出的主色色相一致（红色主色、通道量级一致）
    @Test
    fun `downsampling keeps extracted base color hue`() {
        val fullRes = baseColorOf(scenePixels(960, 960))
        val sampled = baseColorOf(scenePixels(480, 480))
        assertEquals("主色应为红色系", fullRes.red, sampled.red, 0.02f)
        assertEquals(fullRes.green, sampled.green, 0.02f)
        assertEquals(fullRes.blue, sampled.blue, 0.02f)
        // 主色确实落在红色色相上（红通道显著大于绿/蓝），色度按 base 契约钳制（允许 8-bit 舍入越过 0.30 上界 1 LSB）
        assertTrue("red=${fullRes.red}", fullRes.red > fullRes.green && fullRes.red > fullRes.blue)
        val chroma = maxOf(fullRes.red, fullRes.green, fullRes.blue) - minOf(fullRes.red, fullRes.green, fullRes.blue)
        assertTrue("chroma=$chroma", chroma in 0.15f..0.32f)
        // 更深一档采样（inSampleSize=4）也不改变主色
        val sampled4 = baseColorOf(scenePixels(240, 240))
        assertEquals(fullRes.red, sampled4.red, 0.02f)
        assertEquals(fullRes.green, sampled4.green, 0.02f)
        assertEquals(fullRes.blue, sampled4.blue, 0.02f)
    }

    // 降采样不把彩色封面误判成灰阶：两种尺寸下的量化结果都保留色度信号
    @Test
    fun `downsampling keeps chroma signal for colorful covers`() {
        for (size in listOf(960, 480, 240)) {
            val swatches = medianCutQuantize(scenePixels(size, size), 64, ::defaultVibrantFilter)
            assertTrue(swatches.isNotEmpty())
            val chromatic = swatches.any {
                maxOf(it.rgb.red, it.rgb.green, it.rgb.blue) - minOf(it.rgb.red, it.rgb.green, it.rgb.blue) >= 0.06f
            }
            assertTrue("size=$size 应保留色度信号", chromatic)
        }
    }
}
