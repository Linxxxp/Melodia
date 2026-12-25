package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveLyricPreviewLayoutTest {

    @Test
    fun `preview font never exceeds current font and follows smaller current`() {
        assertEquals(24f, resolvePreviewLyricFontSize(currentFontSizeSp = 24f, nextOwnFontSizeSp = 40f), 0.001f)
        assertEquals(18f, resolvePreviewLyricFontSize(currentFontSizeSp = 24f, nextOwnFontSizeSp = 18f), 0.001f)
        assertEquals(24f, resolvePreviewLyricFontSize(currentFontSizeSp = 24f, nextOwnFontSizeSp = null), 0.001f)
    }

    @Test
    fun `current font own size is not mutated by preview rule`() {
        val currentOwn = 32f
        val resolvedNext = resolvePreviewLyricFontSize(currentOwn, 18f)
        assertEquals(32f, currentOwn, 0.001f)
        assertEquals(18f, resolvedNext, 0.001f)
    }

    @Test
    fun `lyrics box center equals cover center in side dock and fullscreen`() {
        // 侧边停靠：封面在上、歌词盒在下，但歌词盒垂直中心必须对齐封面垂直中心
        val sideCoverTop = 68.dp
        val sideCoverSize = 260.dp
        val sideLyricsHeight = 308.dp
        val sideTop = alignedLyricsBoxTop(sideCoverTop, sideCoverSize, sideLyricsHeight)
        assertEquals(
            (sideCoverTop + sideCoverSize / 2).value,
            (sideTop + sideLyricsHeight / 2).value,
            0.001f
        )
        // 全屏：封面居中、歌词盒占满内容高，对齐后仍为 0 顶边
        val fullTop = alignedLyricsBoxTop(
            coverTargetTop = (700.dp - 180.dp) / 2,
            coverSize = 180.dp,
            lyricsBoxHeight = 700.dp
        )
        assertEquals(0f, fullTop.value, 0.001f)
    }
}
