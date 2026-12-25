package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPresentationStateTest {

    @Test
    fun `six states map to isolated persisted modes`() {
        val player = PlayerLayerState()
        assertFalse(player.queuePageOpen)
        assertFalse(player.immersiveLyricsMode)
        assertFalse(player.lyricsFullScreen)
        assertEquals("player", player.persistedMode)

        val shelf = PlayerLayerState(queuePageOpen = true)
        assertTrue(shelf.queuePageOpen)
        assertFalse(shelf.immersiveLyricsMode)
        assertFalse(shelf.lyricsFullScreen)
        assertEquals("shelf", shelf.persistedMode)

        val immersive = PlayerLayerState(
            queuePageOpen = true,
            queueMode = PlayerQueueMode.IMMERSIVE
        )
        assertTrue(immersive.queuePageOpen)
        assertTrue(immersive.immersiveLyricsMode)
        assertTrue(immersive.lyricsFullScreen)
        assertEquals("immersive", immersive.persistedMode)
    }

    @Test
    fun `persisted state round trips without composing illegal flags`() {
        for (mode in listOf("player", "shelf", "immersive")) {
            val restored = PlayerLayerState.fromPersisted(mode)
            assertEquals(mode, restored.persistedMode)
            // 沉浸歌词必须同时是队列页打开且处于 IMMERSIVE，歌词全屏只在此时为真
            if (restored.lyricsFullScreen) {
                assertTrue(restored.queuePageOpen)
                assertEquals(PlayerQueueMode.IMMERSIVE, restored.queueMode)
            }
        }
    }

    @Test
    fun `shelf and immersive are isolated across two layers`() {
        var docked = PlayerLayerState()
        var fullscreen = PlayerLayerState()
        docked = docked.copy(queuePageOpen = true, queueMode = PlayerQueueMode.SHELF)
        fullscreen = fullscreen.copy(queuePageOpen = true, queueMode = PlayerQueueMode.IMMERSIVE)

        assertEquals(PlayerQueueMode.SHELF, docked.queueMode)
        assertTrue(fullscreen.immersiveLyricsMode)
        assertFalse(docked.lyricsFullScreen)
        assertTrue(fullscreen.lyricsFullScreen)

        // 关闭全屏层队列页不影响侧边层；形态记忆保留在各自层内
        fullscreen = fullscreen.copy(queuePageOpen = false)
        assertFalse(fullscreen.lyricsFullScreen)
        assertTrue(docked.queuePageOpen)
        assertEquals("shelf", docked.persistedMode)
        assertEquals("immersive", fullscreen.copy(queuePageOpen = true).persistedMode)
    }

    @Test
    fun `side immersive enters from shelf and exits back to side shelf`() {
        // 侧边层完整链路：普通 → 唱片架 → 沉浸 → 退回唱片架 → 收起回普通；每一步都只写侧边层
        var docked = PlayerLayerState()
        var fullscreen = PlayerLayerState().enterShelf().enterImmersive()
        assertEquals(PlayerLayerState(), docked)
        assertEquals(PlayerQueueMode.IMMERSIVE, fullscreen.queueMode)

        docked = docked.enterShelf()
        assertTrue(docked.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, docked.queueMode)

        // 点击顶部歌词进入侧边沉浸：不能写成全屏层状态
        docked = docked.enterImmersive()
        assertTrue(docked.queuePageOpen)
        assertTrue(docked.immersiveLyricsMode)
        assertTrue(docked.lyricsFullScreen)
        assertEquals(PlayerQueueMode.IMMERSIVE, fullscreen.queueMode)

        // 侧边沉浸收起回到侧边唱片架（同模式上一级，不是全屏、不是普通播放页）
        docked = docked.exitImmersive()
        assertTrue(docked.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, docked.queueMode)
        assertFalse(docked.lyricsFullScreen)
        assertEquals("shelf", docked.persistedMode)

        // 侧边唱片架收起才回侧边普通页
        docked = docked.exitQueuePage()
        assertFalse(docked.queuePageOpen)
        assertEquals("player", docked.persistedMode)
        // 全程没有改写全屏层
        assertEquals(PlayerQueueMode.IMMERSIVE, fullscreen.queueMode)
    }

    @Test
    fun `fullscreen immersive collapse walks down one level within the same mode`() {
        var fullscreen = PlayerLayerState().enterShelf().enterImmersive()
        // 沉浸先收起到全屏唱片架（不跳普通页、也不切侧边层）
        fullscreen = fullscreen.exitImmersive()
        assertTrue(fullscreen.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, fullscreen.queueMode)
        assertFalse(fullscreen.immersiveLyricsMode || fullscreen.lyricsFullScreen)
        assertEquals("shelf", fullscreen.persistedMode)

        // 唱片架再收起才回全屏普通页
        fullscreen = fullscreen.exitQueuePage()
        assertFalse(fullscreen.queuePageOpen)
        assertEquals("player", fullscreen.persistedMode)

        // 插件歌词覆盖层收起同样回播放页
        val legacy = PlayerLayerState(queuePageOpen = false, legacyLyricsFullScreen = true)
        val closed = legacy.exitImmersive()
        assertFalse(closed.queuePageOpen)
        assertFalse(closed.legacyLyricsFullScreen)
        assertFalse(closed.lyricsFullScreen)
    }

    @Test
    fun `explicit fullscreen toggle mirrors content level and never drops to player`() {
        // 全屏唱片架 → 侧边必须还是唱片架，不能掉成侧边普通
        val fullscreenShelf = PlayerLayerState().enterShelf()
        val dockedAfter = PlayerLayerState().withContentLevelOf(fullscreenShelf)
        assertTrue(dockedAfter.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, dockedAfter.queueMode)
        assertEquals("shelf", dockedAfter.persistedMode)

        // 侧边沉浸 → 全屏也保持沉浸，不能掉成全屏普通
        val sideImmersive = PlayerLayerState().enterShelf().enterImmersive()
        val fullscreenAfter = PlayerLayerState().withContentLevelOf(sideImmersive)
        assertTrue(fullscreenAfter.immersiveLyricsMode)
        assertEquals("immersive", fullscreenAfter.persistedMode)
    }

    @Test
    fun `side immersive keeps docked container width while fullscreen immersive is edge to edge`() {
        val sideImmersive = PlayerLayerState().enterShelf().enterImmersive()
        assertFalse(panelUsesFullscreenEdgeToEdge(isPanelFullscreen = false, sideImmersive))
        // 侧边沉浸宽度进度恒为 0，只使用停靠宽度，绝不借用全屏宽度
        assertEquals(0f, panelContainerWidthProgress(false, 0.8f, false), 0f)
        assertEquals(0f, panelContainerWidthProgress(false, 1f, false), 0f)

        val fullImmersive = sideImmersive
        assertTrue(panelUsesFullscreenEdgeToEdge(isPanelFullscreen = true, fullImmersive))
        assertEquals(1f, panelContainerWidthProgress(true, 0.3f, true), 0f)
        // 全屏唱片架仍跟随全屏切换动画
        val fullShelf = PlayerLayerState().enterShelf()
        assertFalse(panelUsesFullscreenEdgeToEdge(isPanelFullscreen = true, fullShelf))
        assertEquals(0.3f, panelContainerWidthProgress(true, 0.3f, false), 0f)
    }

    @Test
    fun `floating control bar shares one margin for left right and bottom`() {
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = false))
        assertEquals(120.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = true))
        // 可用宽度不足时仍夹在 0，不产生负偏移
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = (-8).dp, controlsOnRight = true))
        // 侧边停靠层直接居中
        assertEquals(60.dp, floatingControlBarCenteredOffset(maxOffset = 120.dp))
        assertEquals(0.dp, floatingControlBarCenteredOffset(maxOffset = (-8).dp))
        // 左、右、底边距同一来源：宽屏 68dp / 窄屏 52dp
        assertEquals(68.dp, queueControlBarMargin(wide = true))
        assertEquals(52.dp, queueControlBarMargin(wide = false))
    }
}
