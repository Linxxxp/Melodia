package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 竖屏（横屏之外）唱片架/沉浸侧边布局的纯几何函数：
// 布局宽度按侧边栏状态连续收口、居中偏移对称，且不锁定 dockT。
class PortraitQueueLayoutTest {

    @Test
    fun `landscape keeps full width and no horizontal offset`() {
        for (dockT in listOf(0f, 0.3f, 0.5f, 1f)) {
            assertEquals(
                800.dp,
                queueLayoutWidth(isPortrait = false, maxWidth = 800.dp, sidebarWidth = 440.dp, dockT = dockT)
            )
            assertEquals(
                0.dp,
                queueLayoutLeft(isPortrait = false, maxWidth = 800.dp, layoutWidth = 800.dp)
            )
        }
    }

    @Test
    fun `portrait docked collapses to sidebar width and centers`() {
        val width = queueLayoutWidth(isPortrait = true, maxWidth = 388.dp, sidebarWidth = 380.dp, dockT = 0f)
        assertEquals(380.dp, width)
        assertEquals(4.dp, queueLayoutLeft(isPortrait = true, maxWidth = 388.dp, layoutWidth = width))
    }

    @Test
    fun `portrait phone without sidebar still uses sidebar width centered`() {
        // 手机竖屏无侧边栏，全屏进度为 1，仍按侧边栏宽度居中收口
        val width = queueLayoutWidth(isPortrait = true, maxWidth = 411.dp, sidebarWidth = 380.dp, dockT = 1f)
        assertEquals(380.dp, width)
        assertEquals(15.5.dp, queueLayoutLeft(isPortrait = true, maxWidth = 411.dp, layoutWidth = width))
    }

    @Test
    fun `portrait tablet fullscreen widens to the same column fraction as the player page`() {
        val maxWidth = 800.dp
        val width = queueLayoutWidth(isPortrait = true, maxWidth = maxWidth, sidebarWidth = 380.dp, dockT = 1f)
        assertEquals((maxWidth * PortraitFullscreenColumnFraction).value, width.value, 0.01f)
        assertEquals((maxWidth - width) / 2, queueLayoutLeft(isPortrait = true, maxWidth = maxWidth, layoutWidth = width))
    }

    @Test
    fun `portrait layout width follows dockT continuously without being locked`() {
        val maxWidth = 800.dp
        val sidebarWidth = 380.dp
        var previous = -1f
        for (step in 0..20) {
            val dockT = step / 20f
            val width = queueLayoutWidth(true, maxWidth, sidebarWidth, dockT)
            // 不锁 dockT：随宿主进度单调放宽
            assertTrue(width.value >= previous)
            assertTrue(width.value in sidebarWidth.value..maxWidth.value)
            val left = queueLayoutLeft(true, maxWidth, width)
            assertTrue(left.value >= 0f)
            // 居中对称
            assertEquals((maxWidth - width) / 2, left)
            previous = width.value
        }
        assertEquals(sidebarWidth.value, queueLayoutWidth(true, maxWidth, sidebarWidth, 0f).value, 0.01f)
        assertEquals(
            (maxWidth * PortraitFullscreenColumnFraction).value,
            queueLayoutWidth(true, maxWidth, sidebarWidth, 1f).value,
            0.01f
        )
    }

    @Test
    fun `portrait fullscreen immersive cover shifts down while landscape stays centered`() {
        val dockTop = 72.dp
        val maxHeight = 800.dp
        val cover = 260.dp
        assertEquals(32.dp, PortraitFullscreenImmersiveCoverShift)
        assertEquals(
            dockTop + PortraitFullscreenImmersiveCoverShift,
            queueFullscreenCoverTop(true, maxHeight, cover, dockTop)
        )
        assertEquals(
            (maxHeight - cover) / 2,
            queueFullscreenCoverTop(false, maxHeight, cover, dockTop)
        )
    }

    @Test
    fun `side docked immersive cover shifts down without touching portrait fullscreen base`() {
        // 侧边沉浸封面在停靠基准上再下移一点
        assertEquals(16.dp, SideDockedImmersiveCoverShift)
        val dockTop = 72.dp
        // 竖屏全屏仍以原停靠基准 + 32dp 计算，不叠加侧边沉浸位移
        assertEquals(
            dockTop + PortraitFullscreenImmersiveCoverShift,
            queueFullscreenCoverTop(true, 800.dp, 260.dp, dockTop)
        )
    }

    @Test
    fun `portrait layout width never exceeds available width`() {
        val cases = listOf(
            300.dp to 380.dp,
            380.dp to 380.dp,
            411.dp to 380.dp,
            800.dp to 380.dp
        )
        for ((maxWidth, sidebarWidth) in cases) {
            for (step in 0..10) {
                val width = queueLayoutWidth(true, maxWidth, sidebarWidth, step / 10f)
                assertTrue(width.value > 0f)
                assertTrue(width.value <= maxWidth.value + 0.001f)
            }
        }
    }

    @Test
    fun `immersive cover endpoints stay fixed while container widens during transition`() {
        // 侧边端点：在停靠稳定宽度内居中。过渡中容器从停靠宽连续变宽，
        // 传入快照宽度即可保证端点不随容器变宽被拖向全屏中心
        val dockedLeft = queueDockedCoverLeftRel(440.dp, 260.dp)
        assertEquals((440.dp - 260.dp) / 2, dockedLeft)
        // 同一套快照在整个过渡里得到同一个端点（对比旧实现用过渡中的 layoutW：
        // 440→1200 时居中端点会从 90.dp 漂到 470.dp，封面先右移再折回）
        assertEquals(
            queueDockedCoverLeftRel(440.dp, 260.dp),
            queueDockedCoverLeftRel(440.dp, 260.dp)
        )
        // 全屏端点（横屏、面板在侧）：固定内缩，不依赖过渡中的布局宽度
        assertEquals(
            60.dp,
            queueFullscreenCoverLeftRel(
                isPortrait = false,
                panelAtStart = true,
                layoutWidth = 800.dp,
                fullLayoutWidth = 1200.dp,
                fullCoverSize = 300.dp,
                coverLeftInset = 60.dp
            )
        )
        // 全屏端点（面板在另一侧）：用全屏稳定宽度，随稳定宽度而不是过渡中的宽度变化
        assertEquals(
            (1200.dp - 60.dp - 300.dp),
            queueFullscreenCoverLeftRel(
                isPortrait = false,
                panelAtStart = false,
                layoutWidth = 800.dp,
                fullLayoutWidth = 1200.dp,
                fullCoverSize = 300.dp,
                coverLeftInset = 60.dp
            )
        )
    }

    @Test
    fun `landscape immersive cover trajectory never reverses during dock transition`() {
        // 过渡全程用同一套端点几何：侧边端（停靠稳定宽）→ 全屏端（全屏稳定宽），
        // dockT 单调插值下封面水平位置必须单调，不出现「先到中间再回左」的反折
        val dockedWidth = 440.dp
        val dockedCoverSize = 200.dp
        val fullWidth = 1200.dp
        val fullCoverSize = 300.dp
        val startLeft = queueDockedCoverLeftRel(dockedWidth, dockedCoverSize)
        val endLeft = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = true,
            layoutWidth = fullWidth,
            fullLayoutWidth = fullWidth,
            fullCoverSize = fullCoverSize,
            coverLeftInset = 60.dp
        )
        var previous = startLeft.value
        for (step in 1..20) {
            val t = step / 20f
            val left = startLeft + (endLeft - startLeft) * t
            // 单调（本例从居中 120.dp 到左对齐 60.dp，只向左移动）
            assertTrue(left.value <= previous + 1e-4f)
            previous = left.value
        }
        assertEquals(endLeft.value, previous, 1e-4f)
    }

    @Test
    fun `return trip first frame coincides with the frozen fullscreen rect`() {
        // 车机横屏：全屏 1920×1080、停靠面板 440、全屏封面 300（左侧内缩 68）、停靠封面 260 居中、侧边沉浸 top=88
        val fullRect = queueFullscreenCoverRect(false, true, 1920.dp, 300.dp, 390.dp, 68.dp)
        val sideRect = queueDockedCoverRect(440.dp, 260.dp, 88.dp)
        // 全屏态自身渲染用的矩形与过渡插值的全屏端点是同一份冻结矩形（同一来源计算一次）
        assertEquals(fullRect, queueFullscreenCoverRect(false, true, 1920.dp, 300.dp, 390.dp, 68.dp))
        assertEquals(68.dp.value, fullRect.left.value, 1e-4f)
        assertEquals(390.dp.value, fullRect.top.value, 1e-4f)
        assertEquals(300.dp.value, fullRect.size.value, 1e-4f)
        // 回程第 0 帧（dockT=1）与全屏静止矩形完全一致（误差 < 0.5dp）
        val frame0 = queueCoverRectAt(sideRect, fullRect, 1f)
        assertEquals(fullRect.left.value, frame0.left.value, 0.5f)
        assertEquals(fullRect.top.value, frame0.top.value, 0.5f)
        assertEquals(fullRect.size.value, frame0.size.value, 0.5f)
        // 随后单调移动到侧边位置：全程不离开两端矩形的包络，不出现先反向再折回的额外位移
        var prevDx = 0f
        for (step in 1..20) {
            val frame = queueCoverRectAt(sideRect, fullRect, 1f - step / 20f)
            val dx = frame.left.value - fullRect.left.value
            assertTrue("step=$step dx=$dx", dx >= prevDx - 1e-4f)
            prevDx = dx
            assertTrue(frame.left.value >= minOf(sideRect.left.value, fullRect.left.value) - 0.5f)
            assertTrue(frame.left.value <= maxOf(sideRect.left.value, fullRect.left.value) + 0.5f)
        }
        // 末帧（dockT=0）与侧边矩形完全一致
        val frameEnd = queueCoverRectAt(sideRect, fullRect, 0f)
        assertEquals(sideRect.left.value, frameEnd.left.value, 0.5f)
        assertEquals(sideRect.top.value, frameEnd.top.value, 0.5f)
        assertEquals(sideRect.size.value, frameEnd.size.value, 0.5f)
        // 面板靠另一侧：left = 全屏宽 − 内缩 − 封面尺寸，首帧同样重合
        val fullRectEnd = queueFullscreenCoverRect(false, false, 1920.dp, 300.dp, 390.dp, 68.dp)
        assertEquals(
            (1920 - 68 - 300).dp.value,
            queueCoverRectAt(sideRect, fullRectEnd, 1f).left.value,
            0.5f
        )
        // 竖屏：全屏端点同源，首帧同样重合
        val portraitFull = queueFullscreenCoverRect(true, true, 800.dp, 260.dp, 104.dp, 68.dp)
        assertEquals(270.dp.value, portraitFull.left.value, 0.5f)
        assertEquals(
            portraitFull.left.value,
            queueCoverRectAt(sideRect, portraitFull, 1f).left.value,
            0.5f
        )
    }

    @Test
    fun `forward and return trajectories are symmetric around the same frozen endpoints`() {
        // 去程与回程共用同一对冻结矩形、同一条插值函数：
        // 回程进度 r 处的位置必须等于去程在互补进度（1 - r）处的位置——回程就是去程的逆放；
        // dockT 越界夹取保证过渡中不产生包络外的过冲
        val fullRect = queueFullscreenCoverRect(false, false, 1920.dp, 300.dp, 390.dp, 68.dp)
        val sideRect = queueDockedCoverRect(440.dp, 260.dp, 88.dp)
        val forwardFrames = (0..10).map { step -> queueCoverRectAt(sideRect, fullRect, step / 10f) }
        for (step in 0..10) {
            val returnFrame = queueCoverRectAt(sideRect, fullRect, 1f - step / 10f)
            val mirroredForward = forwardFrames[10 - step]
            assertEquals(mirroredForward.left.value, returnFrame.left.value, 1e-4f)
            assertEquals(mirroredForward.top.value, returnFrame.top.value, 1e-4f)
            assertEquals(mirroredForward.size.value, returnFrame.size.value, 1e-4f)
        }
        // dockT 越界（弹簧过冲）时夹在两端矩形上，不会冲出包络
        val overshoot = queueCoverRectAt(sideRect, fullRect, 1.3f)
        assertEquals(fullRect.left.value, overshoot.left.value, 1e-4f)
        val under = queueCoverRectAt(sideRect, fullRect, -0.3f)
        assertEquals(sideRect.left.value, under.left.value, 1e-4f)
    }

    @Test
    fun `first immersive entry without docked snapshot resolves the docked width from host hint`() {
        // 首次以全屏态组合队列层：停靠快照尚未写入（SideEffect 只在 dockT≈0 冻结），
        // 解析顺序必须取宿主停靠宽提示（车机面板 440），而不是全屏实时容器宽（1920）
        assertEquals(440.dp, resolveDockedLayoutWidth(null, 440.dp, 1920.dp))
        // 往返一次后快照已冻结：与首次（提示路径）结果完全一致
        assertEquals(440.dp, resolveDockedLayoutWidth(440.dp, 440.dp, 1920.dp))
        // 无提示（手机全屏无面板）或提示无效时维持旧行为退回实时宽
        assertEquals(1920.dp, resolveDockedLayoutWidth(null, Dp.Unspecified, 1920.dp))
        assertEquals(1920.dp, resolveDockedLayoutWidth(null, 0.dp, 1920.dp))
        // 首次（提示路径）与往返后（快照路径）推出的侧边端点矩形完全一致：
        // 车机横屏 440 面板、封面 260、侧边沉浸 top=88 → 居中 left=90
        val dockedWidth = resolveDockedLayoutWidth(null, 440.dp, 1920.dp)
        val dockedFromHint = queueDockedCoverRect(
            dockedWidth,
            queueDockedCoverSize(dockedWidth, 800.dp),
            88.dp
        )
        val dockedAfterRoundTrip = queueDockedCoverRect(440.dp, 260.dp, 88.dp)
        assertEquals(dockedAfterRoundTrip.left.value, dockedFromHint.left.value, 1e-4f)
        assertEquals(dockedAfterRoundTrip.size.value, dockedFromHint.size.value, 1e-4f)
        // 修复前若退回全屏实时宽，侧边端点会偏到 (1920-260)/2=830——回程「先向右飘再折回」的来源
        assertTrue(dockedFromHint.left.value < 500f)
    }

    @Test
    fun `docked cover size follows the live formula from the docked width`() {
        // 与实时 dockCoverSize 同一公式：minOf(停靠宽 - 边距*2, 高*0.36, 260)，下限 72
        assertEquals(minOf((440 - 2 * 10).dp, 800.dp * 0.36f, 260.dp), queueDockedCoverSize(440.dp, 800.dp))
        // 窄面板上必须按停靠宽算：250 宽 → 230，而误用全屏宽永远是 260 封顶
        assertEquals(230.dp, queueDockedCoverSize(250.dp, 800.dp))
        assertEquals(72.dp, queueDockedCoverSize(80.dp, 800.dp))
        // 宽 >= 600dp 时边距分支取 16
        assertEquals(minOf((1920 - 2 * 16).dp, 800.dp * 0.36f, 260.dp), queueDockedCoverSize(1920.dp, 800.dp))
    }

    @Test
    fun `portrait transition keeps cover within frozen endpoint envelope and never centers mid flight`() {
        // 竖屏 800dp 铺开宽、停靠面板 388、停靠列 380、侧边封面 260、全屏封面 300
        val panelWidth = 388.dp
        val columnWidth = 380.dp
        val fullWidth = 800.dp
        val sidebar = 380.dp
        val dockedCover = 260.dp
        val dockedAbs = queuePortraitLayoutLeftAt(panelWidth, columnWidth, fullWidth, sidebar, 0f) +
            queueDockedCoverLeftRel(columnWidth, dockedCover)
        val fullLeft = queuePortraitLayoutLeftAt(panelWidth, columnWidth, fullWidth, sidebar, 1f)
        val fullAbs = fullLeft + (fullWidth - 300.dp) / 2
        // 首帧（全屏沉浸 edge-to-edge 让容器瞬间变满、dockT 仍≈0.02）：封面必须还贴在侧边端，
        // 不能像旧公式那样按实时容器宽居中（旧值 layoutLeft=(800−380)/2=210 → abs≈270 ≈ 屏中）
        val firstFrameAbs = queuePortraitLayoutLeftAt(panelWidth, columnWidth, fullWidth, sidebar, 0.02f) +
            queueDockedCoverLeftRel(columnWidth, dockedCover)
        val span = fullAbs - dockedAbs
        assertTrue(firstFrameAbs - dockedAbs <= span * 0.1f)
        // 全程包络：任意 dockT 的封面绝对 left 落在两端矩形包络内，且随 dockT 单调
        var previous = dockedAbs.value - 1f
        for (step in 0..20) {
            val t = step / 20f
            val abs = queuePortraitLayoutLeftAt(panelWidth, columnWidth, fullWidth, sidebar, t) +
                queueCoverRectAt(
                    queueDockedCoverRect(columnWidth, dockedCover, 88.dp),
                    queueFullscreenCoverRect(true, false, fullWidth, 300.dp, 390.dp, 68.dp),
                    t
                ).left
            assertTrue(abs.value >= minOf(dockedAbs.value, fullAbs.value) - 0.5f)
            assertTrue(abs.value <= maxOf(dockedAbs.value, fullAbs.value) + 0.5f)
            assertTrue(abs.value >= previous - 1e-3f)
            previous = abs.value
        }
    }

    @Test
    fun `portrait side endpoint uses frozen docked width not live layout width`() {
        // 侧边端横竖屏同一公式，只依赖冻结停靠列宽；过渡中无论实时容器多宽，端点都是 60
        assertEquals(60.dp, queueDockedCoverLeftRel(380.dp, 260.dp))
        // 与停靠列快照/提示回退链配合：解析出的列宽喂给同一函数，不读实时容器宽
        assertEquals(60.dp, queueDockedCoverLeftRel(resolveDockedLayoutWidth(null, 380.dp, 800.dp), 260.dp))
    }
}
