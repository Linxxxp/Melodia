package com.lin0721.linmusic.feature.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSwipeVinylTest {

    private val coverHeight = 300f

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
    fun `rest frame hides vinyl for both liked and unliked states`() {
        for (liked in listOf(false, true)) {
            val frame = coverSwipeFrame(0f, liked, coverHeight)
            assertEquals(0f, frame.coverOffsetPx, 0.001f)
            assertEquals(0f, frame.vinylRevealPx, 0.001f)
            assertEquals(0f, frame.vinylTranslationYPx, 0.001f)
            assertEquals(0f, frame.reflectionOffsetPx, 0.001f)
        }
    }

    @Test
    fun `unliked swipe maps progress monotonically to lift reveal and reflection`() {
        val frames = (0..10).map { coverSwipeFrame(it / 10f, false, coverHeight) }
        for (i in 1 until frames.size) {
            assertTrue(frames[i].coverOffsetPx >= frames[i - 1].coverOffsetPx)
            assertTrue(frames[i].vinylRevealPx >= frames[i - 1].vinylRevealPx)
            assertTrue(frames[i].vinylTranslationYPx >= frames[i - 1].vinylTranslationYPx)
            assertTrue(frames[i].reflectionOffsetPx >= frames[i - 1].reflectionOffsetPx)
        }
        val end = frames.last()
        assertEquals(coverHeight / 3f, end.coverOffsetPx, 0.001f)
        assertEquals(end.coverOffsetPx, end.reflectionOffsetPx, 0.001f)
        // 直径 = 封面 × 0.85，进度到 1 时黑胶完全露出在封面下方，顶边贴住封面底边
        val vinylDiameter = coverHeight * COVER_VINYL_DIAMETER_RATIO
        val vinylTopAtEnd = (coverHeight - vinylDiameter) / 2f + end.vinylTranslationYPx
        val coverBottomAtEnd = coverHeight - end.coverOffsetPx
        assertEquals(coverBottomAtEnd, vinylTopAtEnd, 0.001f)
        assertEquals(vinylDiameter, end.vinylRevealPx, 0.001f)
    }

    @Test
    fun `liked swipe appears then retracts behind cover monotonically`() {
        val firstHalf = (0..5).map { coverSwipeFrame(it / 10f, true, coverHeight) }
        for (i in 1 until firstHalf.size) {
            assertTrue(firstHalf[i].coverOffsetPx >= firstHalf[i - 1].coverOffsetPx)
            assertTrue(firstHalf[i].vinylRevealPx >= firstHalf[i - 1].vinylRevealPx)
        }
        val secondHalf = (5..10).map { coverSwipeFrame(it / 10f, true, coverHeight) }
        for (i in 1 until secondHalf.size) {
            assertTrue(secondHalf[i].coverOffsetPx >= secondHalf[i - 1].coverOffsetPx)
            assertTrue(secondHalf[i].vinylRevealPx <= secondHalf[i - 1].vinylRevealPx)
            assertTrue(secondHalf[i].vinylTranslationYPx <= secondHalf[i - 1].vinylTranslationYPx)
        }
        assertTrue(firstHalf.last().vinylRevealPx > 0f)
        assertEquals(0f, secondHalf.last().vinylRevealPx, 0.001f)
        // 收回时黑胶随封面一起上移，始终在封面轮廓内
        assertEquals(-coverHeight / 3f, secondHalf.last().vinylTranslationYPx, 0.001f)
        assertEquals(
            secondHalf.last().coverOffsetPx,
            secondHalf.last().reflectionOffsetPx,
            0.001f
        )
    }
}
