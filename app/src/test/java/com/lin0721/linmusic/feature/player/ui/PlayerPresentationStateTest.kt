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

        // 侧边沉浸退出必须回到侧边唱片架（不是全屏、不是普通播放页）
        docked = docked.exitImmersive(sideDocked = true)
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
    fun `fullscreen immersive collapse stays in fullscreen player state`() {
        var fullscreen = PlayerLayerState().enterShelf().enterImmersive()
        fullscreen = fullscreen.exitImmersive(sideDocked = false)
        assertFalse(fullscreen.queuePageOpen)
        assertFalse(fullscreen.immersiveLyricsMode || fullscreen.lyricsFullScreen)
        assertEquals("player", fullscreen.persistedMode)

        // 插件歌词覆盖层收起同样回播放页
        val legacy = PlayerLayerState(queuePageOpen = false, legacyLyricsFullScreen = true)
        val closed = legacy.exitImmersive(sideDocked = false)
        assertFalse(closed.queuePageOpen)
        assertFalse(closed.legacyLyricsFullScreen)
        assertFalse(closed.lyricsFullScreen)
    }

    @Test
    fun `floating control bar placement follows layer semantics`() {
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = false))
        assertEquals(120.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = true))
        // 可用宽度不足时仍夹在 0，不产生负偏移
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = (-8).dp, controlsOnRight = true))
        // 侧边停靠层直接居中
        assertEquals(60.dp, floatingControlBarCenteredOffset(maxOffset = 120.dp))
        assertEquals(0.dp, floatingControlBarCenteredOffset(maxOffset = (-8).dp))
        // 只有全屏层沉浸且封面宽度足够才铺满封面左右边界；侧边层/窄屏/非沉浸不铺
        assertTrue(shouldSpreadControlBarToImmersiveCover(sideDocked = false, immersive = true, coverWidth = 280.dp))
        assertTrue(shouldSpreadControlBarToImmersiveCover(sideDocked = false, immersive = true, coverWidth = 162.dp))
        assertFalse(shouldSpreadControlBarToImmersiveCover(sideDocked = true, immersive = true, coverWidth = 280.dp))
        assertFalse(shouldSpreadControlBarToImmersiveCover(sideDocked = false, immersive = false, coverWidth = 280.dp))
        assertFalse(shouldSpreadControlBarToImmersiveCover(sideDocked = false, immersive = true, coverWidth = 120.dp))
    }
}
