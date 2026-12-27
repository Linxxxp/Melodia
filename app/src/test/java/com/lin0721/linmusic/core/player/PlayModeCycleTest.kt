package com.lin0721.linmusic.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 播放顺序四态循环与心动模式统一状态
class PlayModeCycleTest {

    @Test
    fun `play mode cycles through four states in order`() {
        val cycle = mutableListOf(PlayMode.LIST_LOOP)
        var current = PlayMode.LIST_LOOP
        repeat(4) {
            current = PlayModePolicy.next(current)
            cycle += current
        }
        assertEquals(
            listOf(
                PlayMode.LIST_LOOP,
                PlayMode.INTELLIGENCE,
                PlayMode.SINGLE_LOOP,
                PlayMode.SHUFFLE,
                PlayMode.LIST_LOOP
            ),
            cycle
        )
        // 枚举顺序与展示/循环顺序一致：顺序 → 心动 → 单曲 → 随机
        assertEquals(
            listOf(
                PlayMode.LIST_LOOP,
                PlayMode.INTELLIGENCE,
                PlayMode.SINGLE_LOOP,
                PlayMode.SHUFFLE
            ),
            PlayMode.entries.toList()
        )
        // 持久化按枚举名读写，调整顺序后语义不变
        assertEquals(PlayMode.SHUFFLE, PlayMode.valueOf("SHUFFLE"))
        assertEquals(PlayMode.SINGLE_LOOP, PlayMode.valueOf("SINGLE_LOOP"))
        assertEquals(PlayMode.INTELLIGENCE, PlayMode.valueOf("INTELLIGENCE"))
        assertEquals(PlayMode.LIST_LOOP, PlayMode.valueOf("LIST_LOOP"))
        // 任意状态起跳都严格按 顺序 → 心动 → 单曲 → 随机 → 顺序 推进
        for (mode in PlayMode.entries) {
            assertEquals(mode.next(), PlayModePolicy.next(mode))
        }
    }

    @Test
    fun `heart mode active state mirrors play mode`() {
        for (mode in PlayMode.entries) {
            assertEquals(mode == PlayMode.INTELLIGENCE, PlayModePolicy.heartActive(mode))
            assertEquals(mode == PlayMode.INTELLIGENCE, mode.isHeartMode)
        }
    }

    @Test
    fun `independent heart button and four-state cycle share the same transition`() {
        // 从顺序进入心动：独立按钮与循环入口落到同一个 INTELLIGENCE 状态
        val fromCycle = PlayModePolicy.next(PlayMode.LIST_LOOP)
        val fromHeartButton = PlayModePolicy.toggleHeartTarget(PlayMode.LIST_LOOP)
        assertEquals(PlayMode.INTELLIGENCE, fromCycle)
        assertEquals(PlayMode.INTELLIGENCE, fromHeartButton)
        assertTrue(PlayModePolicy.heartActive(fromCycle))
        assertTrue(PlayModePolicy.heartActive(fromHeartButton))
        // 独立按钮再次点击熄灭，回到顺序
        assertEquals(PlayMode.LIST_LOOP, PlayModePolicy.toggleHeartTarget(PlayMode.INTELLIGENCE))
        // 从随机/单曲点亮心动按钮同样落到同一状态，熄灭回到列表
        assertEquals(PlayMode.INTELLIGENCE, PlayModePolicy.toggleHeartTarget(PlayMode.SHUFFLE))
        assertEquals(PlayMode.INTELLIGENCE, PlayModePolicy.toggleHeartTarget(PlayMode.SINGLE_LOOP))
        assertFalse(PlayModePolicy.heartActive(PlayMode.LIST_LOOP))
        assertFalse(PlayModePolicy.heartActive(PlayMode.SHUFFLE))
        assertFalse(PlayModePolicy.heartActive(PlayMode.SINGLE_LOOP))
    }

    @Test
    fun `shuffle and repeat shortcuts exit heart mode into the expected mode`() {
        assertEquals(PlayMode.SHUFFLE, PlayModePolicy.toggleShuffleTarget(PlayMode.INTELLIGENCE))
        assertEquals(PlayMode.SINGLE_LOOP, PlayModePolicy.toggleRepeatTarget(PlayMode.INTELLIGENCE))
        assertEquals(PlayMode.LIST_LOOP, PlayModePolicy.toggleShuffleTarget(PlayMode.SHUFFLE))
        assertEquals(PlayMode.LIST_LOOP, PlayModePolicy.toggleRepeatTarget(PlayMode.SINGLE_LOOP))
    }

    @Test
    fun `queue intelligence mode keeps original order and restores snapshot on exit`() {
        val queue = PlaybackQueue()
        val originals = listOf(
            QueueItem(songId = 1, title = "A", artist = "", coverUrl = ""),
            QueueItem(songId = 2, title = "B", artist = "", coverUrl = ""),
            QueueItem(songId = 3, title = "C", artist = "", coverUrl = "")
        )
        queue.replaceAll(originals, 0)
        queue.startContext("playlist")
        queue.takeSnapshot()

        val heartItems = listOf(
            QueueItem(songId = 10, title = "H1", artist = "", coverUrl = ""),
            QueueItem(songId = 11, title = "H2", artist = "", coverUrl = "")
        )
        queue.replaceAll(heartItems, 0)
        queue.setPlayContext(PlaybackController.CONTEXT_INTELLIGENCE)
        queue.applyMode(PlayMode.INTELLIGENCE, queue.currentItem())
        assertEquals(PlayMode.INTELLIGENCE, queue.playMode.value)
        assertEquals(listOf(10L, 11L), queue.items.value.map { it.songId })

        // 退出心动：还原快照队列并切回顺序播放
        queue.exitSpecialContext()
        queue.applyMode(PlayMode.LIST_LOOP, queue.currentItem())
        assertEquals(PlayMode.LIST_LOOP, queue.playMode.value)
        assertEquals(listOf(1L, 2L, 3L), queue.items.value.map { it.songId })
        assertEquals("playlist", queue.playContext.value)
    }
}
