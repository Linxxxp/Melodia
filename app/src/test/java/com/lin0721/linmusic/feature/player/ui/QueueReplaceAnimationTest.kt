package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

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
    fun `replace animation timing is relaxed to an elegant pace`() {
        // 节奏适度回调：收拢约 260ms、散开约 400ms，缓动平滑但不拖沓
        assertTrue(QUEUE_REPLACE_GATHER_MS in 240..300)
        assertTrue(QUEUE_REPLACE_SPREAD_MS in 360..440)
        assertTrue(QUEUE_REPLACE_SPREAD_MS > QUEUE_REPLACE_GATHER_MS)
        assertTrue(QUEUE_REPLACE_MAX_STAGGER in 0.03f..0.10f)
        assertTrue(QUEUE_REPLACE_RECENTER_STIFFNESS > 140f)
        // 预收拢等待替换事件的宽限期：给即时切换留足余量又不至于卡在收拢态
        assertTrue(QUEUE_REPLACE_PRE_COLLAPSE_EVENT_GRACE_MS in 400..1500)
    }

    @Test
    fun `only heart and shuffle related mode switches pre collapse the shelf`() {
        // 四态循环里涉及心动或随机的切换都会改队列 → 按下瞬间预收拢
        assertTrue(modeSwitchAffectsQueue(PlayMode.LIST_LOOP, PlayMode.INTELLIGENCE))
        assertTrue(modeSwitchAffectsQueue(PlayMode.INTELLIGENCE, PlayMode.SINGLE_LOOP))
        assertTrue(modeSwitchAffectsQueue(PlayMode.SINGLE_LOOP, PlayMode.SHUFFLE))
        assertTrue(modeSwitchAffectsQueue(PlayMode.SHUFFLE, PlayMode.LIST_LOOP))
        // 独立按钮的心动/随机进出同样预收拢
        assertTrue(modeSwitchAffectsQueue(PlayMode.SHUFFLE, PlayMode.INTELLIGENCE))
        assertTrue(modeSwitchAffectsQueue(PlayMode.INTELLIGENCE, PlayMode.SHUFFLE))
        // 顺序 ↔ 单曲循环互换不改队列 → 不播放收拢动画
        assertFalse(modeSwitchAffectsQueue(PlayMode.LIST_LOOP, PlayMode.SINGLE_LOOP))
        assertFalse(modeSwitchAffectsQueue(PlayMode.SINGLE_LOOP, PlayMode.LIST_LOOP))
        // 同模式点击不算切换
        assertFalse(modeSwitchAffectsQueue(PlayMode.LIST_LOOP, PlayMode.LIST_LOOP))
    }

    @Test
    fun `fling inertia glides one or two extra slots and settles exactly on nearest slot`() {
        // 目标格位 = 按指数衰减距离（初速/摩擦系数）投影后吸附最近格位
        // 轻扫（约 3 槽位/s）：多滑不到 1 格，落点在 1 格外
        assertEquals(1f, coverFlowFlingTarget(0f, 3f), 0.001f)
        // 快扫（8 槽位/s）：自然多滑约 2 格
        assertEquals(2f, coverFlowFlingTarget(0f, 8f), 0.001f)
        // 更快扫过：滑行更远但仍吸附到整数格位
        val far = coverFlowFlingTarget(2f, 16f)
        assertEquals(far.roundToInt().toFloat(), far, 0f)
        assertTrue(far > 3f)
        // 方向保持：负向初速向负向滑，从 5 回滑约 1.3 格吸附到 4
        assertEquals(4f, coverFlowFlingTarget(5f, -6f), 0.001f)
        assertTrue(coverFlowFlingTarget(5f, -6f) < 5f)
        // 极小速度不会滑过半格：落点仍是当前最近格位
        assertEquals(3f, coverFlowFlingTarget(3.2f, 0.2f), 0.001f)
        // 衰减规格与目标投影共用同一套参数：指数衰减率 = 4.2 * multiplier（槽位/秒），
        // 滑到速度阈值对应的投影终点即停在格位上，不出现甩过头再明显回弹
        assertTrue(COVER_FLOW_FLING_FRICTION_MULTIPLIER in 0.8f..1.3f)
        assertEquals(COVER_FLOW_DECAY_RATE_PER_SECOND, 4.2f * COVER_FLOW_FLING_FRICTION_MULTIPLIER, 0.01f)
        assertTrue(COVER_FLOW_FLING_ABS_VELOCITY_SLOTS in 0.1f..1f)
        assertTrue(COVER_FLOW_FLING_MAX_VELOCITY_SLOTS >= 3f * COVER_FLOW_FLING_FRICTION_MULTIPLIER)
        // 惯性滑行距离上界受初速上限约束：16 槽位/s 最远多滑约 3.7 格
        val maxTarget = coverFlowFlingTarget(0f, COVER_FLOW_FLING_MAX_VELOCITY_SLOTS)
        assertTrue(abs(maxTarget) <= COVER_FLOW_FLING_MAX_VELOCITY_SLOTS / COVER_FLOW_DECAY_RATE_PER_SECOND + 0.5f)
    }

    @Test
    fun `fling velocity keeps the gesture direction instead of reversing it`() {
        val coverPx = 320f
        // draggable 给的是屏幕像素速度（向右为正），page 与手指方向相反：
        // 手指左滑 → page 速度为正向增大，手指右滑 → 负向减小，绝不反向
        assertTrue(coverFlowFlingVelocitySlots(-2000f, coverPx) > 0f)
        assertTrue(coverFlowFlingVelocitySlots(2000f, coverPx) < 0f)
        // 换算口径与拖动阶段一致：|px| / (封面边长 * 拖动比)，仅符号取反
        assertEquals(
            900f / (coverPx * 0.34f),
            coverFlowFlingVelocitySlots(-900f, coverPx),
            0.001f
        )
        // 封面尺寸未知（首帧）时不动，避免除零放大出反向巨速
        assertEquals(0f, coverFlowFlingVelocitySlots(-900f, 0f), 0f)
        // 超快甩动被夹到上限，不会因为速度过大冲出可视范围
        assertEquals(
            COVER_FLOW_FLING_MAX_VELOCITY_SLOTS,
            coverFlowFlingVelocitySlots(-90000f, coverPx),
            0.001f
        )
        // 落点方向必须始终与滑行速度同向：任何页位/速度下都不出现反向目标
        val pages = listOf(0f, 0.15f, 0.5f, 2.35f, 3.9f, 7f, -1.4f)
        val velocities = listOf(-16f, -9f, -4f, -1f, 1f, 4f, 9f, 16f)
        for (page in pages) {
            for (v in velocities) {
                val target = coverFlowFlingTarget(page, v)
                assertTrue("page=$page v=$v target=$target", (target - page) * v >= 0f)
            }
        }
        // 贴着格位边界的反向回弹也要消除：3.9 格处向后轻滑落到 3（不是就近弹回 4），
        // 3.1 格处向前轻滑落到 4
        assertEquals(3f, coverFlowFlingTarget(3.9f, -1f), 0.001f)
        assertEquals(4f, coverFlowFlingTarget(3.1f, 1f), 0.001f)
        // 已经正好在格位上、速度又很小时不动，避免原地抖一下
        assertEquals(4f, coverFlowFlingTarget(4f, -0.5f), 0.001f)
    }

    @Test
    fun `fling glide distance grows with velocity from light to hard flicks`() {
        // 轻滑约 0.5–1 格、中等 1–2 格、用力快甩 2–4 格
        val light = coverFlowFlingTarget(0f, 3f)
        val medium = coverFlowFlingTarget(0f, 8f)
        val hard = coverFlowFlingTarget(0f, COVER_FLOW_FLING_MAX_VELOCITY_SLOTS)
        assertTrue("light=$light", light in 0.5f..1f)
        assertTrue("medium=$medium", medium in 1f..2f)
        assertTrue("hard=$hard", hard in 2f..4f)
        // 随速度单调不减：速度越大滑得越远，不能出现速度快反而滑得近
        var previous = coverFlowFlingTarget(0f, 0f)
        var v = 0.5f
        while (v <= COVER_FLOW_FLING_MAX_VELOCITY_SLOTS) {
            val current = coverFlowFlingTarget(0f, v)
            assertTrue("v=$v current=$current previous=$previous", current >= previous)
            previous = current
            v += 0.5f
        }
    }

    @Test
    fun `single decay with solved friction naturally stops exactly on the target slot`() {
        // 反解摩擦系数与落点投影同参互逆：以松手速度做单一指数衰减，
        // 衰减自然停止处（速度降到阈值）恰好落在目标格位，全程不换参、速度连续
        val cases = listOf(
            0f to 3f,     // 轻扫约 1 格
            0f to 8f,     // 快扫约 2 格
            2f to 16f,    // 快甩约 4 格
            5f to -6f,    // 反向回滑约 1 格
            1.4f to 2.5f  // 半格起点向前轻扫
        )
        for ((page, v) in cases) {
            val target = coverFlowFlingTarget(page, v)
            val friction = coverFlowFlingFrictionMultiplier(v, abs(target - page))
            // 轻扫/快扫/快甩都解在正常区间内，不触界（触界才有弹簧收尾段）
            assertTrue(
                "page=$page v=$v friction=$friction",
                friction in COVER_FLOW_FLING_MIN_FRICTION_MULTIPLIER..COVER_FLOW_FLING_MAX_FRICTION_MULTIPLIER
            )
            // 用正向速度验证衰减投影（衰减终点与方向无关），再按手势方向镜像回原页位
            val glide = coverFlowFlingDecaySpecFor(friction).calculateTargetValue(0f, abs(v))
            assertEquals("page=$page v=$v", target, page + sign(v) * glide, 0.01f)
        }
    }

    @Test
    fun `friction clamp keeps the tail velocity matched instead of snapping`() {
        // 慢速松手滑一整格解出过小的摩擦系数，触下界后衰减自然停在投影点、
        // 剩余亚格位距离交给速度连续的临界阻尼弹簧，接缝速度不跳变
        assertEquals(COVER_FLOW_FLING_MIN_FRICTION_MULTIPLIER, coverFlowFlingFrictionMultiplier(0.6f, 1f), 0f)
        val stop = coverFlowFlingDecaySpecFor(COVER_FLOW_FLING_MIN_FRICTION_MULTIPLIER)
            .calculateTargetValue(0f, 0.6f)
        assertTrue("stop=$stop", stop in 0.01f..0.99f)
        // 贴格位微距解出过大的摩擦系数，触上界防止衰减快到接近生硬对齐
        assertEquals(COVER_FLOW_FLING_MAX_FRICTION_MULTIPLIER, coverFlowFlingFrictionMultiplier(2f, 0.01f), 0f)
        // 零距离与无效输入退回基准摩擦系数
        assertEquals(COVER_FLOW_FLING_FRICTION_MULTIPLIER, coverFlowFlingFrictionMultiplier(3f, 0f), 0f)
        // 尾速限幅高于自然衰减末速阈值（衔接无感），且足够小（临界阻尼过冲远小于 0.1 格）
        assertTrue(COVER_FLOW_FLING_TAIL_VELOCITY_SLOTS > COVER_FLOW_FLING_ABS_VELOCITY_SLOTS)
        assertTrue(COVER_FLOW_FLING_TAIL_VELOCITY_SLOTS < 1.5f)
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
