package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 竖屏（横屏之外）唱片架/沉浸侧边布局的纯几何函数：
// 布局宽度按侧边栏状态连续收口、居中偏移对称，且不锁定 dockT。
class PortraitQueueLayoutTest {

    @Test
    fun `landscape keeps full width and no horizontal offset`() {
        for (dockT in listOf(0f, 0.3f, 0.5f, 1f)) {
            assertEquals(
                800.dp,
                queueLayoutWidth(isPortrait = false, maxWidth = 800.dp, sidebarWidth = 440.dp, dockT = dockT)
            )
            assertEquals(
                0.dp,
                queueLayoutLeft(isPortrait = false, maxWidth = 800.dp, layoutWidth = 800.dp)
            )
        }
    }

    @Test
    fun `portrait docked collapses to sidebar width and centers`() {
        val width = queueLayoutWidth(isPortrait = true, maxWidth = 388.dp, sidebarWidth = 380.dp, dockT = 0f)
        assertEquals(380.dp, width)
        assertEquals(4.dp, queueLayoutLeft(isPortrait = true, maxWidth = 388.dp, layoutWidth = width))
    }

    @Test
    fun `portrait phone without sidebar still uses sidebar width centered`() {
        // 手机竖屏无侧边栏，全屏进度为 1，仍按侧边栏宽度居中收口
        val width = queueLayoutWidth(isPortrait = true, maxWidth = 411.dp, sidebarWidth = 380.dp, dockT = 1f)
        assertEquals(380.dp, width)
        assertEquals(15.5.dp, queueLayoutLeft(isPortrait = true, maxWidth = 411.dp, layoutWidth = width))
    }

    @Test
    fun `portrait tablet fullscreen widens to the same column fraction as the player page`() {
        val maxWidth = 800.dp
        val width = queueLayoutWidth(isPortrait = true, maxWidth = maxWidth, sidebarWidth = 380.dp, dockT = 1f)
        assertEquals((maxWidth * PortraitFullscreenColumnFraction).value, width.value, 0.01f)
        assertEquals((maxWidth - width) / 2, queueLayoutLeft(isPortrait = true, maxWidth = maxWidth, layoutWidth = width))
    }

    @Test
    fun `portrait layout width follows dockT continuously without being locked`() {
        val maxWidth = 800.dp
        val sidebarWidth = 380.dp
        var previous = -1f
        for (step in 0..20) {
            val dockT = step / 20f
            val width = queueLayoutWidth(true, maxWidth, sidebarWidth, dockT)
            // 不锁 dockT：随宿主进度单调放宽
            assertTrue(width.value >= previous)
            assertTrue(width.value in sidebarWidth.value..maxWidth.value)
            val left = queueLayoutLeft(true, maxWidth, width)
            assertTrue(left.value >= 0f)
            // 居中对称
            assertEquals((maxWidth - width) / 2, left)
            previous = width.value
        }
        assertEquals(sidebarWidth.value, queueLayoutWidth(true, maxWidth, sidebarWidth, 0f).value, 0.01f)
        assertEquals(
            (maxWidth * PortraitFullscreenColumnFraction).value,
            queueLayoutWidth(true, maxWidth, sidebarWidth, 1f).value,
            0.01f
        )
    }

    @Test
    fun `portrait fullscreen immersive cover shifts down while landscape stays centered`() {
        val dockTop = 72.dp
        val maxHeight = 800.dp
        val cover = 260.dp
        assertEquals(32.dp, PortraitFullscreenImmersiveCoverShift)
        assertEquals(
            dockTop + PortraitFullscreenImmersiveCoverShift,
            queueFullscreenCoverTop(true, maxHeight, cover, dockTop)
        )
        assertEquals(
            (maxHeight - cover) / 2,
            queueFullscreenCoverTop(false, maxHeight, cover, dockTop)
        )
    }

    @Test
    fun `side docked immersive cover shifts down without touching portrait fullscreen base`() {
        // 侧边沉浸封面在停靠基准上再下移一点
        assertEquals(16.dp, SideDockedImmersiveCoverShift)
        val dockTop = 72.dp
        // 竖屏全屏仍以原停靠基准 + 32dp 计算，不叠加侧边沉浸位移
        assertEquals(
            dockTop + PortraitFullscreenImmersiveCoverShift,
            queueFullscreenCoverTop(true, 800.dp, 260.dp, dockTop)
        )
    }

    @Test
    fun `portrait layout width never exceeds available width`() {
        val cases = listOf(
            300.dp to 380.dp,
            380.dp to 380.dp,
            411.dp to 380.dp,
            800.dp to 380.dp
        )
        for ((maxWidth, sidebarWidth) in cases) {
            for (step in 0..10) {
                val width = queueLayoutWidth(true, maxWidth, sidebarWidth, step / 10f)
                assertTrue(width.value > 0f)
                assertTrue(width.value <= maxWidth.value + 0.001f)
            }
        }
    }
}
