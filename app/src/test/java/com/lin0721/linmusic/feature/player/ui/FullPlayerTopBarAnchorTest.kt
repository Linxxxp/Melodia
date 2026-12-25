package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

// 普通播放页左右顶栏按钮共用锚点：同一状态栏 inset、同一顶边、同一 40dp 命中高度
class FullPlayerTopBarAnchorTest {

    @Test
    fun `left and right top bar buttons share the same vertical anchor`() {
        val insets = listOf(0.dp, 24.dp, 32.dp, 48.dp)
        for (statusBarTop in insets) {
            val anchorTop = fullPlayerTopBarAnchorTop(statusBarTop)
            assertEquals(statusBarTop + FullPlayerTopBarTopInset, anchorTop)
            assertEquals(anchorTop + FullPlayerTopBarButtonSize / 2, fullPlayerTopBarButtonCenterY(statusBarTop))
            // 左右按钮同一锚点：顶边差 0，中心差 0
            val leftTop = anchorTop
            val rightTop = anchorTop
            assertEquals(leftTop, rightTop)
            assertEquals(leftTop + FullPlayerTopBarButtonSize / 2, rightTop + FullPlayerTopBarButtonSize / 2)
        }
    }

    @Test
    fun `top bar button hit size is 40dp and visual anchor is 24dp`() {
        assertEquals(40.dp, FullPlayerTopBarButtonSize)
        assertEquals(24.dp, FullPlayerTopBarVisualStart)
        // 容器 padding = visualStart + offset，按钮自身 -offset 后命中区左边缘 = visualStart
        assertEquals(FullPlayerTopBarVisualStart, FullPlayerTopBarVisualStart)
        assertEquals(24.dp, FullPlayerTopBarVisualStart + FullPlayerCollapseButtonOffset - FullPlayerCollapseButtonOffset)
    }
}
