package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.player.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

// 唱片架队列整体替换的分阶段动效：替换判定、逐卡汇聚进度与几何连续过渡
class QueueReplaceAnimationTest {

    private fun item(id: Long) = QueueItem(
        songId = id,
        title = "song-$id",
        artist = "artist",
        coverUrl = ""
    )

    private fun queue(vararg ids: Long) = ids.map(::item)

    @Test
    fun `wholesale queue replacement covers reorder and full swap but not incremental edits`() {
        val original = queue(1, 2, 3, 4)
        // 顺序 → 随机：同曲重排（非单次拖动）触发
        assertTrue(isWholesaleQueueChange(original, queue(1, 4, 3, 2)))
        // 反转同理触发
        assertTrue(isWholesaleQueueChange(original, queue(4, 3, 2, 1)))
        // 整表换成另一批曲目（如换歌单播放）触发
        assertTrue(isWholesaleQueueChange(queue(1, 2, 3), queue(4, 5, 6)))

        // 单次拖动排序不触发
        assertFalse(isWholesaleQueueChange(original, queue(1, 3, 4, 2)))
        // 追加 / 插播 / 播放下一首插入 / 移除 不触发
        assertFalse(isWholesaleQueueChange(queue(1, 2), queue(1, 2, 3)))
        assertFalse(isWholesaleQueueChange(queue(1, 2, 3), queue(1, 9, 2, 3)))
        assertFalse(isWholesaleQueueChange(queue(1, 2, 3), queue(1, 9, 10, 2, 3)))
        assertFalse(isWholesaleQueueChange(queue(1, 2, 3), queue(1, 3)))
        // 空队列 / 相同引用不触发
        assertFalse(isWholesaleQueueChange(emptyList(), queue(1, 2)))
        assertFalse(isWholesaleQueueChange(original, original))
    }

    @Test
    fun `heart to shuffle triggers even when random order looks like a single move`() {
        // 小队列从心动切随机：随机结果可能碰巧等同于单次拖动（如 1,3,2），
        // 但播放模式切换本身是整队重排，必须触发
        val heart = queue(1, 2, 3)
        val shuffledLooksSingleMove = queue(1, 3, 2)
        assertFalse(isWholesaleQueueChange(heart, shuffledLooksSingleMove))
        assertTrue(isWholesaleQueueChange(heart, shuffledLooksSingleMove, modeChanged = true))
        // 心动整表换成另一批曲目同样触发（无论模式是否变化）
        assertTrue(isWholesaleQueueChange(queue(1, 2, 3), queue(1, 4, 5)))
        // 模式切换但队列完全没变（如仅切单曲循环）仍不触发
        val same = queue(1, 2, 3, 4)
        assertFalse(isWholesaleQueueChange(same, queue(1, 2, 3, 4), modeChanged = true))
        // 普通切歌只有下标变化：队列内容一致时不触发
        assertFalse(isWholesaleQueueChange(same, queue(1, 2, 3, 4)))
    }

    @Test
    fun `replace animation timing is tightened`() {
        assertTrue(QUEUE_REPLACE_GATHER_MS in 120..220)
        assertTrue(QUEUE_REPLACE_SPREAD_MS in 220..320)
        assertTrue(QUEUE_REPLACE_MAX_STAGGER in 0.03f..0.10f)
        assertTrue(QUEUE_REPLACE_RECENTER_STIFFNESS > 140f)
    }

    @Test
    fun `card info lifts in equal steps per slot distance and caps at distance two`() {
        // 居中卡不抬
        assertEquals(0f, coverFlowLabelLift(0f).value, 0.001f)
        // 距离 1 抬一个步长
        assertEquals(CoverFlowLabelLiftStep.value, coverFlowLabelLift(1f).value, 0.001f)
        // 距离 2 再抬同样的一个步长：1、5 比 2、4 高出的差值与 2、4 比居中卡的差值相同
        assertEquals(
            CoverFlowLabelLiftStep.value * 2f,
            coverFlowLabelLift(2f).value,
            0.001f
        )
        assertEquals(
            coverFlowLabelLift(1f).value - coverFlowLabelLift(0f).value,
            coverFlowLabelLift(2f).value - coverFlowLabelLift(1f).value,
            0.001f
        )
        // 可见信息只有约 5 张：距离超过 2 封顶，不再继续抬
        assertEquals(coverFlowLabelLift(2f).value, coverFlowLabelLift(3f).value, 0.001f)
        assertEquals(coverFlowLabelLift(2f).value, coverFlowLabelLift(8f).value, 0.001f)
        // 半格拖动中按比例连续插值
        assertEquals(CoverFlowLabelLiftStep.value / 2f, coverFlowLabelLift(0.5f).value, 0.001f)
        // 负值防御：不产生向下位移
        assertEquals(0f, coverFlowLabelLift(-0.4f).value, 0.001f)
    }

    @Test
    fun `staggered converge progress keeps exact endpoints and lags farther cards`() {
        for (distance in listOf(1f, 2f, 3f, 4f, 8f)) {
            assertEquals(0f, queueReplaceCardConverge(0f, distance), 0f)
            assertEquals(1f, queueReplaceCardConverge(1f, distance), 0f)
            var previous = 0f
            for (step in 1..20) {
                val value = queueReplaceCardConverge(step / 20f, distance)
                assertTrue(value >= previous - 1e-6f)
                assertTrue(value <= step / 20f + 1e-6f)
                previous = value
            }
        }
        // 同一全局进度下，越靠后的唱片起势越晚（进度越小）
        val mid = 0.5f
        assertTrue(queueReplaceCardConverge(mid, 4f) < queueReplaceCardConverge(mid, 1f))
    }

    @Test
    fun `converge geometry stays continuous and collapses behind center without jump`() {
        val delta = 1.6f
        val coverSize = 260f
        val start = coverFlowConvergeTransform(delta, coverSize, 0f)
        assertEquals(1f, start.alphaFactor, 0f)
        assertTrue(abs(start.offsetDp) > 1f)
        var previous = start
        for (step in 1..40) {
            val cur = coverFlowConvergeTransform(delta, coverSize, step / 40f)
            assertTrue(abs(cur.offsetDp) <= abs(previous.offsetDp) + 1e-4f)
            assertTrue(abs(cur.rotationDeg) <= abs(previous.rotationDeg) + 1e-4f)
            assertTrue(cur.scale <= previous.scale + 1e-4f)
            assertTrue(cur.alphaFactor <= previous.alphaFactor + 1e-4f)
            // 相邻帧位移/透明度变化有界，不出现瞬移或闪断
            assertTrue(abs(cur.offsetDp - previous.offsetDp) <= coverSize * 0.12f)
            assertTrue(previous.alphaFactor - cur.alphaFactor <= 0.06f)
            previous = cur
        }
        assertEquals(0f, previous.offsetDp, 1e-4f)
        assertEquals(0f, previous.rotationDeg, 1e-4f)
        assertEquals(0f, previous.alphaFactor, 1e-4f)
        assertTrue(previous.scale <= QUEUE_REPLACE_CONVERGE_SCALE + 1e-4f)
        assertTrue(QUEUE_REPLACE_GATHER_MS > 0)
        assertTrue(QUEUE_REPLACE_SPREAD_MS > 0)
    }
}
