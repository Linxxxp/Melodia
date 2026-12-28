package com.lin0721.linmusic.feature.player.ui

import com.lin0721.linmusic.core.player.PlayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 唱片架/沉浸浮动控制栏按钮可用性判定：
// 队列不足两首时上一首/下一首只会重放当前曲；心动不可用时模式四态循环「顺序→心动」那步无效
class QueueControlBarAvailabilityTest {

    @Test
    fun `prev and next are unavailable for empty or single item queue`() {
        assertFalse(queueBarCanPlayNeighbour(0))
        assertFalse(queueBarCanPlayNeighbour(1))
        assertTrue(queueBarCanPlayNeighbour(2))
        assertTrue(queueBarCanPlayNeighbour(50))
    }

    @Test
    fun `mode cycle is blocked only at the list loop to heart step`() {
        // 心动不可用：从「顺序」进入心动那步无效 → 灰
        assertFalse(queueBarCanCyclePlayMode(PlayMode.LIST_LOOP, heartModeAvailable = false))
        // 其余三态的循环步（心动→单曲、单曲→随机、随机→顺序）都不经过心动入口
        assertTrue(queueBarCanCyclePlayMode(PlayMode.INTELLIGENCE, heartModeAvailable = false))
        assertTrue(queueBarCanCyclePlayMode(PlayMode.SINGLE_LOOP, heartModeAvailable = false))
        assertTrue(queueBarCanCyclePlayMode(PlayMode.SHUFFLE, heartModeAvailable = false))
        // 心动可用时四态循环全部可用
        for (mode in PlayMode.entries) {
            assertTrue(queueBarCanCyclePlayMode(mode, heartModeAvailable = true))
        }
    }

    @Test
    fun `disabled buttons use the shared disabled alpha rule`() {
        // 与 MelodiaIconButton 的禁用内容透明度同一套规则（0.38）
        assertEquals(0.38f, ControlBarDisabledContentAlpha, 1e-6f)
    }
}
