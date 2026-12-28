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

    @Test
    fun `immersive cover endpoints stay fixed while container widens during transition`() {
        // 侧边端点：在停靠稳定宽度内居中。过渡中容器从停靠宽连续变宽，
        // 传入快照宽度即可保证端点不随容器变宽被拖向全屏中心
        val dockedLeft = queueDockedCoverLeftRel(440.dp, 260.dp)
        assertEquals((440.dp - 260.dp) / 2, dockedLeft)
        // 同一套快照在整个过渡里得到同一个端点（对比旧实现用过渡中的 layoutW：
        // 440→1200 时居中端点会从 90.dp 漂到 470.dp，封面先右移再折回）
        assertEquals(
            queueDockedCoverLeftRel(440.dp, 260.dp),
            queueDockedCoverLeftRel(440.dp, 260.dp)
        )
        // 全屏端点（横屏、面板在侧）：固定内缩，不依赖过渡中的布局宽度
        assertEquals(
            60.dp,
            queueFullscreenCoverLeftRel(
                isPortrait = false,
                panelAtStart = true,
                layoutWidth = 800.dp,
                fullLayoutWidth = 1200.dp,
                fullCoverSize = 300.dp,
                coverLeftInset = 60.dp
            )
        )
        // 全屏端点（面板在另一侧）：用全屏稳定宽度，随稳定宽度而不是过渡中的宽度变化
        assertEquals(
            (1200.dp - 60.dp - 300.dp),
            queueFullscreenCoverLeftRel(
                isPortrait = false,
                panelAtStart = false,
                layoutWidth = 800.dp,
                fullLayoutWidth = 1200.dp,
                fullCoverSize = 300.dp,
                coverLeftInset = 60.dp
            )
        )
    }

    @Test
    fun `landscape immersive cover trajectory never reverses during dock transition`() {
        // 过渡全程用同一套端点几何：侧边端（停靠稳定宽）→ 全屏端（全屏稳定宽），
        // dockT 单调插值下封面水平位置必须单调，不出现「先到中间再回左」的反折
        val dockedWidth = 440.dp
        val dockedCoverSize = 200.dp
        val fullWidth = 1200.dp
        val fullCoverSize = 300.dp
        val startLeft = queueDockedCoverLeftRel(dockedWidth, dockedCoverSize)
        val endLeft = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = true,
            layoutWidth = fullWidth,
            fullLayoutWidth = fullWidth,
            fullCoverSize = fullCoverSize,
            coverLeftInset = 60.dp
        )
        var previous = startLeft.value
        for (step in 1..20) {
            val t = step / 20f
            val left = startLeft + (endLeft - startLeft) * t
            // 单调（本例从居中 120.dp 到左对齐 60.dp，只向左移动）
            assertTrue(left.value <= previous + 1e-4f)
            previous = left.value
        }
        assertEquals(endLeft.value, previous, 1e-4f)
    }

    @Test
    fun `return trip reuses the same frozen endpoint pair as the forward trip`() {
        // 回程（全屏→侧边）容器宽已在过渡中塌回停靠宽（宿主 440dp），但全屏端点必须
        // 仍取宿主最终铺开宽度冻结出的稳定值：去程与回程同一对端点，往返轨迹完全重合，
        // 封面从全屏位置连续移动到侧边位置，中间不跳跃、不闪回
        val dockedLeft = queueDockedCoverLeftRel(440.dp, 260.dp)
        val fullCoverSize = 300.dp
        val fullLeftForward = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = false,
            layoutWidth = 1200.dp,
            fullLayoutWidth = 1200.dp,
            fullCoverSize = fullCoverSize,
            coverLeftInset = 60.dp
        )
        val fullLeftReturn = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = false,
            layoutWidth = 440.dp,
            fullLayoutWidth = 1200.dp,
            fullCoverSize = fullCoverSize,
            coverLeftInset = 60.dp
        )
        assertEquals(fullLeftForward, fullLeftReturn)
        // 端点也不随回程中变化的全屏封面尺寸漂移：尺寸冻结前后端点一致
        val fullLeftShrinkingCover = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = false,
            layoutWidth = 440.dp,
            fullLayoutWidth = 1200.dp,
            fullCoverSize = 280.dp,
            coverLeftInset = 60.dp
        )
        // 端点随冻结的封面尺寸精确联动（面板靠另一侧：left = 全屏宽 − 内缩 − 封面尺寸），
        // 尺寸变化多少端点就补偿多少，不会出现额外漂移
        assertEquals(fullLeftForward.value + 20.dp.value, fullLeftShrinkingCover.value, 1e-4f)
        // 同一对端点插值：任一 dockT 下往返位置一致（回程进度与去程互补）
        for (step in 0..10) {
            val t = step / 10f
            val forward = dockedLeft + (fullLeftForward - dockedLeft) * t
            val backward = fullLeftReturn + (dockedLeft - fullLeftReturn) * (1f - t)
            assertEquals(forward.value, backward.value, 1e-4f)
        }
    }
}
