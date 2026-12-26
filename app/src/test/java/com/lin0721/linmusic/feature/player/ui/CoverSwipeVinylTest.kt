package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSwipeVinylTest {

    private val coverHeight = 300f
    private val vinylDiameter = coverHeight * COVER_VINYL_DIAMETER_RATIO

    private fun vinylBottom(frame: CoverSwipeFrame): Float =
        coverHeight / 2f + frame.vinylTranslationYPx + vinylDiameter / 2f

    @Test
    fun `threshold uses half of max travel and does not trigger before it`() {
        val maxTravel = coverHeight * COVER_SWIPE_MAX_TRAVEL_RATIO
        assertEquals(0f, coverSwipeProgressFromDrag(0f, coverHeight), 0.001f)
        assertEquals(0.5f, coverSwipeProgressFromDrag(maxTravel * 0.5f, coverHeight), 0.001f)
        assertEquals(1f, coverSwipeProgressFromDrag(maxTravel * 2f, coverHeight), 0.001f)
        assertFalse(isCoverSwipeTriggered(0.49f))
        assertTrue(isCoverSwipeTriggered(0.5f))
        assertTrue(isCoverSwipeTriggered(1f))
    }

    @Test
    fun `heart action toggles according to previous liked state`() {
        assertEquals(CoverSwipeHeartAction.Like, resolveCoverSwipeHeartAction(false))
        assertEquals(CoverSwipeHeartAction.Unlike, resolveCoverSwipeHeartAction(true))
    }

    @Test
    fun `rest frame positions vinyl bottom by liked state`() {
        val unliked = coverSwipeFrame(0f, false, coverHeight)
        assertEquals(0f, unliked.coverOffsetPx, 0.001f)
        assertEquals(0f, unliked.vinylRevealPx, 0.001f)
        assertEquals(0f, unliked.reflectionOffsetPx, 0.001f)
        // 未红心默认底部在 14/15 H
        assertEquals(coverHeight * 14f / 15f, vinylBottom(unliked), 0.01f)

        val liked = coverSwipeFrame(0f, true, coverHeight)
        assertEquals(0f, liked.coverOffsetPx, 0.001f)
        assertEquals(0f, liked.vinylRevealPx, 0.001f)
        assertEquals(0f, liked.reflectionOffsetPx, 0.001f)
        // 已红心默认底部触「地」(H)
        assertEquals(coverHeight, vinylBottom(liked), 0.01f)
    }

    @Test
    fun `unliked swipe stays hidden for first half then reveals to ground`() {
        val frames = (0..20).map { coverSwipeFrame(it / 20f, false, coverHeight) }
        for (i in 1 until frames.size) {
            assertTrue(frames[i].coverOffsetPx >= frames[i - 1].coverOffsetPx)
            assertEquals(frames[i].coverOffsetPx, frames[i].reflectionOffsetPx, 0.001f)
        }
        // 前一半行程黑胶完全被挡住
        for (step in 0..10) {
            assertEquals(0f, frames[step].vinylRevealPx, 0.001f)
        }
        // 1/2 开始从封面底边露出，并单调增大
        for (step in 11..20) {
            assertTrue(frames[step].vinylRevealPx >= frames[step - 1].vinylRevealPx)
            assertTrue(frames[step].vinylRevealPx > 0f)
        }
        val end = frames.last()
        assertEquals(coverHeight / 3f, end.coverOffsetPx, 0.001f)
        // 最大行程底部正好落到「地」
        assertEquals(coverHeight, vinylBottom(end), 0.01f)
        assertEquals(coverHeight / 3f, end.vinylRevealPx, 0.01f)
    }

    @Test
    fun `liked swipe holds vinyl then retracts fully behind cover`() {
        val firstHalf = (0..10).map { coverSwipeFrame(it / 20f, true, coverHeight) }
        val restTranslation = firstHalf.first().vinylTranslationYPx
        // 前半程黑胶不动、靠封面移开露出
        for (frame in firstHalf) {
            assertEquals(restTranslation, frame.vinylTranslationYPx, 0.001f)
            assertTrue(frame.coverOffsetPx >= 0f)
        }
        for (i in 1 until firstHalf.size) {
            assertTrue(firstHalf[i].coverOffsetPx >= firstHalf[i - 1].coverOffsetPx)
            assertTrue(firstHalf[i].vinylRevealPx >= firstHalf[i - 1].vinylRevealPx)
        }
        assertTrue(firstHalf.last().vinylRevealPx > 0f)

        val secondHalf = (10..20).map { coverSwipeFrame(it / 20f, true, coverHeight) }
        for (i in 1 until secondHalf.size) {
            assertTrue(secondHalf[i].coverOffsetPx >= secondHalf[i - 1].coverOffsetPx)
            assertTrue(secondHalf[i].vinylTranslationYPx <= secondHalf[i - 1].vinylTranslationYPx)
            assertTrue(secondHalf[i].vinylRevealPx <= secondHalf[i - 1].vinylRevealPx)
        }
        val end = secondHalf.last()
        // 最大行程时黑胶完全缩回封面背后（底部与封面底边对齐）
        assertEquals(0f, end.vinylRevealPx, 0.001f)
        assertEquals(coverHeight - end.coverOffsetPx, vinylBottom(end), 0.01f)
        assertEquals(end.coverOffsetPx, end.reflectionOffsetPx, 0.001f)
    }
}
