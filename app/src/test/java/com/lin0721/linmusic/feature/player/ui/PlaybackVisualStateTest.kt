package com.lin0721.linmusic.feature.player.ui

import com.lin0721.linmusic.core.player.PlaybackTerminalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 暂停视觉统一判定：播放意图立即生效、切歌/缓冲不误判、结束/错误走显式终态
class PlaybackVisualStateTest {

    @Test
    fun `user pause reflects immediately on the same frame without any debounce`() {
        // 用户点暂停 / 耳机键 / 通知栏 / 车机方控：playWhenReady 立即为 false，当帧就是 Paused
        val paused = resolvePlaybackVisualState(
            playWhenReady = false,
            terminalState = PlaybackTerminalState.NONE
        )
        assertEquals(PlaybackVisualState.Paused, paused)
        assertFalse(paused.isPlayingVisual)
    }

    @Test
    fun `track switch and buffering gaps never trigger pause visuals`() {
        // 切歌、缓冲、换源间隙：playWhenReady 保持 true，不再参考 isPlaying/playbackState
        val switching = resolvePlaybackVisualState(
            playWhenReady = true,
            terminalState = PlaybackTerminalState.NONE
        )
        assertEquals(PlaybackVisualState.Playing, switching)
        assertTrue(switching.isPlayingVisual)
        // 与真实出声无关：该判定输入里根本没有 isPlaying，只以播放意图为准
    }

    @Test
    fun `ended state is explicit terminal and not mixed into user pause`() {
        val ended = resolvePlaybackVisualState(
            playWhenReady = true,
            terminalState = PlaybackTerminalState.ENDED
        )
        assertEquals(PlaybackVisualState.Ended, ended)
        assertFalse(ended.isPlayingVisual)
        // 结束态优先于 playWhenReady=true，不会被当成仍在播放
        assertFalse(resolvePlaybackVisualState(true, PlaybackTerminalState.ENDED).isPlayingVisual)
        // 重新开始播放清除终态后恢复 Playing
        assertEquals(
            PlaybackVisualState.Playing,
            resolvePlaybackVisualState(true, PlaybackTerminalState.NONE)
        )
    }

    @Test
    fun `error state is explicit terminal even when playWhenReady stays true`() {
        val error = resolvePlaybackVisualState(
            playWhenReady = true,
            terminalState = PlaybackTerminalState.ERROR
        )
        assertEquals(PlaybackVisualState.Error, error)
        assertFalse(error.isPlayingVisual)
        // 错误终态优先级最高：plays intent 为 false 时仍明确是 Error 而非 Paused
        assertEquals(
            PlaybackVisualState.Error,
            resolvePlaybackVisualState(false, PlaybackTerminalState.ERROR)
        )
        // 用户重新播放清除终态后按意图展示
        assertEquals(
            PlaybackVisualState.Playing,
            resolvePlaybackVisualState(true, PlaybackTerminalState.NONE)
        )
    }

    @Test
    fun `paused state resumes immediately when play intent returns`() {
        val paused = resolvePlaybackVisualState(false, PlaybackTerminalState.NONE)
        val playing = resolvePlaybackVisualState(true, PlaybackTerminalState.NONE)
        assertEquals(PlaybackVisualState.Paused, paused)
        assertEquals(PlaybackVisualState.Playing, playing)
        assertFalse(paused.isPlayingVisual)
        assertTrue(playing.isPlayingVisual)
    }
}
