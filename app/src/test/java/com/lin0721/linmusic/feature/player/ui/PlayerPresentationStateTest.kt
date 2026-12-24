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
    fun `floating control bar follows touch side with clamped margins`() {
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = false))
        assertEquals(120.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = true))
        // 可用宽度不足时仍夹在 0，不产生负偏移
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = (-8).dp, controlsOnRight = true))
    }
}
