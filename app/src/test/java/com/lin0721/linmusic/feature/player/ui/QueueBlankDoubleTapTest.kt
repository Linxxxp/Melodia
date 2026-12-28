package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 空白处双击语义回归：首次直接以沉浸歌词态进入播放页时，唱片架从未组合上报「当前封面已居中」，
// currentCoverCentered 仍是初始 false——沉浸态必须靠 lyricsMode 单独判定为切换红心，否则双击红心失效
class QueueBlankDoubleTapTest {

    @Test
    fun immersiveFirstFrameTogglesLikeEvenWhenCoverNeverReportedCentered() {
        // 首帧即沉浸态：currentCoverCentered 保持初始 false，lyricsMode 为 true
        assertTrue(queueBlankDoubleTapTogglesLike(lyricsMode = true, currentCoverCentered = false))
    }

    @Test
    fun immersiveWithCenteredFlagStillTogglesLike() {
        assertTrue(queueBlankDoubleTapTogglesLike(lyricsMode = true, currentCoverCentered = true))
    }

    @Test
    fun shelfCenteredTogglesLike() {
        assertTrue(queueBlankDoubleTapTogglesLike(lyricsMode = false, currentCoverCentered = true))
    }

    @Test
    fun shelfNotYetCenteredRecentersInstead() {
        // 先进唱片架、当前封面未居中：双击是回中，不切红心
        assertFalse(queueBlankDoubleTapTogglesLike(lyricsMode = false, currentCoverCentered = false))
    }
}
