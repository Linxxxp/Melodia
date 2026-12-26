package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmersiveLyricPreviewLayoutTest {

    @Test
    fun `preview font uses next own size independently of current`() {
        assertEquals(40f, resolvePreviewLyricFontSize(currentFontSizeSp = 24f, nextOwnFontSizeSp = 40f), 0.001f)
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
    fun `lyrics box vertical center aligns to cover center in both fullscreen and side layouts`() {
        // 全屏：封面居中、歌词盒占满内容高，对齐后仍为 0 顶边
        val fullTop = alignedLyricsBoxTop(
            coverTargetTop = (700.dp - 180.dp) / 2,
            coverSize = 180.dp,
            lyricsBoxHeight = 700.dp
        )
        assertEquals(0f, fullTop.value, 0.001f)
        // 侧边：歌词盒垂直中心同样对齐侧边封面垂直中心
        val sideCoverTop = 68.dp
        val sideCoverSize = 260.dp
        val sideLyricsHeight = 400.dp
        val sideLyricsTop = alignedLyricsBoxTop(
            coverTargetTop = sideCoverTop,
            coverSize = sideCoverSize,
            lyricsBoxHeight = sideLyricsHeight
        )
        val coverCenter = sideCoverTop.value + sideCoverSize.value / 2f
        val lyricsCenter = sideLyricsTop.value + sideLyricsHeight.value / 2f
        assertEquals(coverCenter, lyricsCenter, 0.001f)
    }

    @Test
    fun `shared cover reflection appears only near landing and hides in immersive`() {
        assertEquals(0f, sharedCoverReflectionProgress(presence = 0.5f, morph = 0f), 0.001f)
        assertTrue(sharedCoverReflectionProgress(presence = 0.95f, morph = 0f) > 0f)
        assertEquals(1f, sharedCoverReflectionProgress(presence = 1f, morph = 0f), 0.001f)
        // 沉浸歌词（全屏/侧边 morph=1）不显示倒影
        assertEquals(0f, sharedCoverReflectionProgress(presence = 1f, morph = 1f), 0.001f)
    }
}
