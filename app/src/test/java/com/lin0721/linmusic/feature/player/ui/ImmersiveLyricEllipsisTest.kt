package com.lin0721.linmusic.feature.player.ui

import com.lin0721.linmusic.core.player.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 沉浸歌词动态省略号状态机：空白/间奏/无歌词时显示，有实际歌词时隐藏
class ImmersiveLyricEllipsisTest {

    private fun line(text: String) = LyricLine(timeMs = 0L, text = text)

    @Test
    fun `blank interlude line shows dynamic ellipsis`() {
        val lyrics = listOf(line("前一句"), line(""), line("后一句"))
        assertEquals(
            LyricEllipsisState.Dynamic,
            resolveLyricEllipsisState(lyrics, 1)
        )
    }

    @Test
    fun `whitespace only line shows dynamic ellipsis`() {
        val lyrics = listOf(line("   "))
        assertEquals(
            LyricEllipsisState.Dynamic,
            resolveLyricEllipsisState(lyrics, 0)
        )
        assertTrue(lyricTextNeedsEllipsis("   "))
    }

    @Test
    fun `actual lyric hides dynamic ellipsis`() {
        val lyrics = listOf(line("这是一句歌词"))
        assertEquals(
            LyricEllipsisState.Hidden,
            resolveLyricEllipsisState(lyrics, 0)
        )
        assertFalse(lyricTextNeedsEllipsis("这是一句歌词"))
    }

    @Test
    fun `no lyrics shows dynamic ellipsis`() {
        assertEquals(
            LyricEllipsisState.Dynamic,
            resolveLyricEllipsisState(emptyList(), 0)
        )
    }

    @Test
    fun `missing current line for prelude or outro shows dynamic ellipsis`() {
        val lyrics = listOf(line("第一句"))
        assertEquals(
            LyricEllipsisState.Dynamic,
            resolveLyricEllipsisState(lyrics, -1)
        )
        assertEquals(
            LyricEllipsisState.Dynamic,
            resolveLyricEllipsisState(lyrics, 3)
        )
    }
}
