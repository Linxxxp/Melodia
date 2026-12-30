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
        // 首次以全屏态组合队列层：停靠快照尚未写入（SideEffect 只在真侧边停靠时冻结），
        // 解析顺序必须取宿主停靠宽提示（车机面板 440），而不是全屏实时容器宽（1920）
        assertEquals(440.dp, resolveDockedLayoutWidth(null, 0.dp, 440.dp, 1920.dp, 440.dp))
        // 往返一次后快照已冻结：与首次（提示路径）结果完全一致
        assertEquals(440.dp, resolveDockedLayoutWidth(440.dp, 0.dp, 440.dp, 1920.dp, 440.dp))
        // 无提示（手机全屏无面板）或提示无效时落到面板默认停靠宽兜底，绝不退回全屏实时宽
        assertEquals(440.dp, resolveDockedLayoutWidth(null, 0.dp, Dp.Unspecified, 1920.dp, 440.dp))
        assertEquals(440.dp, resolveDockedLayoutWidth(null, 0.dp, 0.dp, 1920.dp, 440.dp))
        // 首次（提示路径）与往返后（快照路径）推出的侧边端点矩形完全一致：
        // 车机横屏 440 面板、封面 260、侧边沉浸 top=88 → 居中 left=90
        val dockedWidth = resolveDockedLayoutWidth(null, 0.dp, 440.dp, 1920.dp, 440.dp)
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
    fun `poisoned full-width snapshot is rejected at every container width`() {
        // 3.5.15 装机复现的真凶（量化结论）：进入全屏沉浸的首帧，宿主容器因 edge-to-edge 沉浸
        // 直接钉在全屏宽（panelContainerWidthProgress 置 1），而 dockT 仍≈0——旧 SideEffect 在
        // 该帧把 dockT≤0.001 的快照写成全屏宽 1920。此后兜底链第 1 级（快照）每次都返回 1920，
        // 侧边端宽 = 1920（不是 hint 出错，是快照被污染），回程封面被按全屏宽居中 = 「闪到屏幕中间」
        val poisonedSnapshot = 1920.dp
        val sidebar = 440.dp
        // 回程起点（容器仍是全屏宽）：污染快照必须被拒，落到提示 440
        assertEquals(440.dp, resolveDockedLayoutWidth(poisonedSnapshot, 0.dp, sidebar, 1920.dp, 440.dp))
        // 回程中途/末尾（容器已塌回停靠宽 448）：污染快照同样必须被拒（1920 > 440+16 上界）
        assertEquals(440.dp, resolveDockedLayoutWidth(poisonedSnapshot, 0.dp, sidebar, 448.dp, 440.dp))
        // 持久化停靠宽第二级兜底：快照污染且无 hint 时取上次记录的停靠宽
        assertEquals(388.dp, resolveDockedLayoutWidth(poisonedSnapshot, 388.dp, Dp.Unspecified, 1920.dp, 440.dp))
        // hint 本身误传全屏宽时同样拒收
        assertEquals(440.dp, resolveDockedLayoutWidth(null, 0.dp, 1920.dp, 1920.dp, 440.dp))
        // 真停靠宽快照在停靠容器宽下必须原样通过（444 = 面板 440 + 容器间隙，444 ≤ 440+16）
        assertEquals(444.dp, resolveDockedLayoutWidth(444.dp, 0.dp, 440.dp, 444.dp, 440.dp))
    }

    @Test
    fun `first fullscreen immersive composition without snapshot and with fullscreen-width hint lands at side position`() {
        // 任务要求的组合：首次以全屏沉浸态组合 + 无停靠快照 + hint 等于全屏宽。
        // 侧边端宽度不得取到全屏宽：落到持久化/默认停靠宽，回程首帧封面 left 必须在侧边位置
        // （车机横屏 1920 全屏、面板默认 440、封面 260 → 侧边居中 left=90，绝不是 (1920-260)/2=830）
        val fullSpread = 1920.dp
        val sidebar = 440.dp
        for (persisted in listOf(0.dp, 388.dp)) {
            val width = resolveDockedLayoutWidth(null, persisted, fullSpread, fullSpread, 440.dp)
            assertTrue("persisted=$persisted width=$width", width.value <= 456f)
            val cover = queueDockedCoverSize(width, 800.dp)
            val sideLeft = queueLayoutLeft(false, fullSpread, width) + queueDockedCoverLeftRel(width, cover)
            // 全屏居中位置 = (1920-260)/2 = 830；侧边端 left 必须远小于它
            assertTrue("persisted=$persisted sideLeft=$sideLeft", sideLeft.value < 200f)
        }
        // 过渡全程（dockT 1→0 采样）无居中极值：left 单调从全屏端点走向侧边端点，
        // 中途不出现「先到全屏居中再折回」的包络外极值
        val width = resolveDockedLayoutWidth(null, 0.dp, fullSpread, fullSpread, 440.dp)
        val cover = queueDockedCoverSize(width, 800.dp)
        val sideRect = queueDockedCoverRect(width, cover, 88.dp)
        val fullRect = queueFullscreenCoverRect(false, true, fullSpread, 300.dp, 390.dp, 68.dp)
        val sideAbs = sideRect.left
        val fullAbs = fullRect.left
        val centerOfScreen = (fullSpread - cover) / 2
        // 与侧边端点的距离单调收窄（本例侧边端 left=90 在全屏端 left=68 右侧，方向取距离）
        var previous = kotlin.math.abs(fullAbs.value - sideAbs.value)
        for (step in 1..20) {
            val t = 1f - step / 20f
            val left = queueCoverRectAt(sideRect, fullRect, t).left
            val distance = kotlin.math.abs(left.value - sideAbs.value)
            assertTrue("t=$t left=$left", distance <= previous + 1e-4f)
            // 不得越过侧边端点跑到比它更小的位置，也不得在任何 t 停在屏幕居中
            assertTrue(left.value >= minOf(sideAbs.value, fullAbs.value) - 0.5f)
            if (t > 0f && t < 1f) {
                assertTrue(
                    "t=$t left=$left not near screen center",
                    kotlin.math.abs(left.value - centerOfScreen.value) > 100f
                )
            }
            previous = distance
        }
        // 末帧（dockT=0）恰好落在侧边端点上：与侧边端点距离归零
        assertEquals(0f, previous, 1e-4f)
        // 静止侧边态与 3.5.12 逐 dp 一致：侧边端 left = 列内居中（440−260)/2 = 90
        assertEquals(90.dp.value, queueDockedCoverLeftRel(width, 260.dp).value, 1e-4f)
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
    fun `portrait first frame centers the cover inside the host panel width`() {
        // 竖屏停靠态（dockT≈0.02）侧边端分母固定用宿主停靠面板宽（388），不是全屏实时容器宽：
        // hint=388、封面 260 → left = (388−260)/2 = 64，而不是 (800−260)/2 = 270
        val hint = 388.dp
        val liveMaxWidth = 800.dp
        // 快照缺失（首帧）走提示路径，快照已有走快照路径——两者同值
        assertEquals(388.dp, resolveDockedLayoutWidth(null, 0.dp, hint, liveMaxWidth, 380.dp))
        assertEquals(388.dp, resolveDockedLayoutWidth(388.dp, 0.dp, hint, liveMaxWidth, 380.dp))
        val cover = queueDockedCoverSize(388.dp, 800.dp)
        assertEquals(260.dp, cover)
        val left = queueDockedCoverLeftRel(388.dp, cover)
        assertEquals(64.dp.value, left.value, 1f)
        // 明确不是按全屏实时宽居中
        assertTrue(left.value < (liveMaxWidth - cover).value / 2f)
        // 端点与实时容器宽无关：容器 600/800/1200 时首帧同为一个位置（不先闪向屏幕中心）
        for (live in listOf(600.dp, 800.dp, 1200.dp)) {
            val width = resolveDockedLayoutWidth(null, 0.dp, hint, live, 380.dp)
            assertEquals(64.dp.value, queueDockedCoverLeftRel(width, cover).value, 1f)
        }
    }

    @Test
    fun `portrait docked rest state matches the 3_5_12 formula dp for dp`() {
        // 静止停靠态逐 dp 一致：新公式（冻结停靠宽）与 3.5.12 旧公式（实时 layoutW 居中）
        // 在静止态输入（maxW == layoutW == 停靠面板宽）下结果完全相等
        for (panel in listOf(300.dp, 388.dp, 440.dp)) {
            val maxHeight = 800.dp
            val layoutW = queueLayoutWidth(true, panel, panel, 0f)
            val legacyLeft = (layoutW - queueDockedCoverSize(layoutW, maxHeight)) / 2
            val dockedWidth = resolveDockedLayoutWidth(panel, 0.dp, panel, panel, panel)
            val currentLeft = queueDockedCoverLeftRel(dockedWidth, queueDockedCoverSize(dockedWidth, maxHeight))
            assertEquals(panel.value, layoutW.value, 0.01f)
            assertEquals(legacyLeft.value, currentLeft.value, 1e-4f)
        }
    }

    @Test
    fun `fullscreen and docked endpoints each use only their own side width`() {
        // 侧边端只用停靠面板宽：388 面板、260 封面 → 64，换更大的全屏宽输入不产生任何影响
        val dockedLeft = queueDockedCoverLeftRel(388.dp, 260.dp)
        assertEquals(64.dp.value, dockedLeft.value, 1e-4f)
        assertEquals(dockedLeft, queueDockedCoverLeftRel(resolveDockedLayoutWidth(null, 0.dp, 388.dp, 1920.dp, 380.dp), 260.dp))
        // 竖屏全屏端只用全屏布局宽：800 → (800−260)/2=270；1200 → 470；不随停靠宽变化
        assertEquals(
            (800.dp - 260.dp) / 2,
            queueFullscreenCoverLeftRel(
                isPortrait = true, panelAtStart = true,
                layoutWidth = 800.dp, fullLayoutWidth = 800.dp,
                fullCoverSize = 260.dp, coverLeftInset = 68.dp
            )
        )
        assertEquals(
            (1200.dp - 260.dp) / 2,
            queueFullscreenCoverLeftRel(
                isPortrait = true, panelAtStart = true,
                layoutWidth = 1200.dp, fullLayoutWidth = 1200.dp,
                fullCoverSize = 260.dp, coverLeftInset = 68.dp
            )
        )
    }

    @Test
    fun `immersive side endpoint equals the shelf side endpoint for the same width inputs`() {
        // 同一宽度输入（停靠容器宽 / 侧边栏宽 / 封面尺寸）下，沉浸侧边端与唱片架侧边端
        // 最终位置逐 dp 相等：唱片架列 = queueLayoutWidth(...,0f) 由容器内居中（TopCenter）摆放、
        // 封面在列内居中；沉浸用同一套 queueLayoutWidth/queueLayoutLeft 规则冻结端点
        val cover = 260.dp
        val cases = listOf(
            388.dp to 380.dp, // 竖屏面板：容器 388 = 面板 380 + 间隙，列收口到 380
            448.dp to 440.dp, // 横屏面板：容器 448 = 面板 440 + 间隙，列 == 容器宽
            440.dp to 440.dp, // 横屏面板：列 == 容器宽
            300.dp to 380.dp  // 容器比面板窄：列收口到容器宽
        )
        for ((panel, sidebar) in cases) {
            for (isPortrait in listOf(true, false)) {
                val column = queueLayoutWidth(isPortrait, panel, sidebar, 0f)
                // 唱片架参照实现：列在停靠容器内居中 + 封面在列内居中
                val shelfLeft = queueLayoutLeft(isPortrait, panel, column) +
                    queueDockedCoverLeftRel(column, cover)
                // 沉浸路径（快照已冻结，静止态/过渡共用）：列位置与列内居中用同一套规则
                val dockedPanel = resolveDockedLayoutWidth(
                    panel, 0.dp, sidebar, panel, queueDockedColumnWidthFallback(panel, sidebar)
                )
                val dockedColumn = resolveDockedLayoutWidth(
                    column, 0.dp, sidebar, panel, queueDockedColumnWidthFallback(panel, sidebar)
                )
                val immersiveLeft = queueLayoutLeft(isPortrait, dockedPanel, dockedColumn) +
                    queueDockedCoverLeftRel(dockedColumn, cover)
                assertEquals(
                    "panel=$panel sidebar=$sidebar portrait=$isPortrait",
                    shelfLeft.value, immersiveLeft.value, 1e-4f
                )
            }
        }
        // 首帧（停靠快照尚未写入，走宿主停靠宽提示路径）：同一宽度输入下仍与唱片架规则相等——
        // 提示宽（面板宽 380）与快照宽（停靠容器宽 388）是不同的输入，各自与同输入的唱片架输出一致
        val sidebar = 380.dp
        val column = queueLayoutWidth(true, 388.dp, sidebar, 0f)
        val snapshotColumn = resolveDockedLayoutWidth(
            column, 0.dp, sidebar, 388.dp, queueDockedColumnWidthFallback(388.dp, sidebar)
        )
        val snapshotShelfLeft = queueLayoutLeft(true, 388.dp, column) + queueDockedCoverLeftRel(column, cover)
        val snapshotImmersiveLeft = queueLayoutLeft(true, 388.dp, snapshotColumn) +
            queueDockedCoverLeftRel(snapshotColumn, cover)
        assertEquals(snapshotShelfLeft.value, snapshotImmersiveLeft.value, 1e-4f)
        val hintColumn = resolveDockedLayoutWidth(
            null, 0.dp, sidebar, 800.dp, queueDockedColumnWidthFallback(800.dp, sidebar)
        )
        val hintShelfLeft = queueLayoutLeft(true, sidebar, hintColumn) + queueDockedCoverLeftRel(hintColumn, cover)
        val hintImmersiveLeft = queueLayoutLeft(
            true,
            resolveDockedLayoutWidth(null, 0.dp, sidebar, 800.dp, queueDockedColumnWidthFallback(800.dp, sidebar)),
            hintColumn
        ) + queueDockedCoverLeftRel(hintColumn, cover)
        assertEquals(hintShelfLeft.value, hintImmersiveLeft.value, 1e-4f)
    }

    @Test
    fun `portrait immersive transition left never snaps to screen center when container jumps ahead`() {
        // 复现旧缺陷场景：进入全屏沉浸时 edge-to-edge 让宽在切换瞬间直接跳满（实时容器 388→800），
        // 而 dockT 仍≈0。列位置与侧边端只由冻结端点 + dockT 决定、与实时容器宽无关，
        // 封面不再先闪向屏幕居中 (800−260)/2=270 再折回
        val sidebar = 380.dp
        val dockedPanel = 388.dp
        val fullSpread = 800.dp
        val cover = 260.dp
        val column = queueLayoutWidth(true, dockedPanel, sidebar, 0f) // 380
        val dockedLeft = queueLayoutLeft(true, dockedPanel, column) // 4
        val fullLeft = queueLayoutLeft(true, fullSpread, queueLayoutWidth(true, fullSpread, sidebar, 1f)) // 152
        val dockedRect = queueDockedCoverRect(column, cover, 88.dp)
        val fullRect = queueFullscreenCoverRect(true, true, fullSpread, cover, 104.dp, 68.dp)
        for (t in listOf(0f, 0.02f, 0.05f, 0.1f)) {
            val left = dockedLeft + (fullLeft - dockedLeft) * t +
                (dockedRect.left + (fullRect.left - dockedRect.left) * t)
            // 过渡刚起步时封面仍贴侧边端（≈64），绝不先跳到屏幕居中
            assertTrue("t=$t left=$left", left.value < 120f)
        }
        // 对照（修复前的实时宽路径）：同一 dockT=0.05 的帧按实时容器宽 800 居中，
        // 会把封面拖到 ≈271 ≈ 屏幕居中——这正是要消除的闪跳
        val legacyLayoutW = queueLayoutWidth(true, fullSpread, sidebar, 0.05f)
        val legacyLeft = queueLayoutLeft(true, fullSpread, legacyLayoutW) +
            queueDockedCoverLeftRel(dockedPanel, cover)
        assertTrue("legacy=$legacyLeft", legacyLeft.value > 200f)
    }

    @Test
    fun `portrait immersive transition left moves monotonically inside the endpoint envelope`() {
        // 过渡全程（dockT 0→1 采样）：列偏移与封面矩形都按同一 dockT 在冻结端点间线性插值，
        // 叠加后仍单调趋向目标，不出现「先跳到居中再折回」的极值；往返轨迹重合
        val sidebar = 380.dp
        val dockedPanel = 388.dp
        val fullSpread = 800.dp
        val cover = 260.dp
        val column = queueLayoutWidth(true, dockedPanel, sidebar, 0f)
        val dockedLeft = queueLayoutLeft(true, dockedPanel, column)
        val fullLeft = queueLayoutLeft(true, fullSpread, queueLayoutWidth(true, fullSpread, sidebar, 1f))
        val dockedRect = queueDockedCoverRect(column, cover, 88.dp)
        val fullRect = queueFullscreenCoverRect(true, true, fullSpread, cover, 104.dp, 68.dp)
        val sideAbs = dockedLeft + dockedRect.left
        val fullAbs = fullLeft + fullRect.left
        var previous = sideAbs.value
        for (step in 1..20) {
            val t = step / 20f
            val left = dockedLeft + (fullLeft - dockedLeft) * t +
                queueCoverRectAt(dockedRect, fullRect, t).left
            assertTrue("t=$t left=$left", left.value >= previous - 1e-4f)
            assertTrue(left.value >= minOf(sideAbs.value, fullAbs.value) - 0.5f)
            assertTrue(left.value <= maxOf(sideAbs.value, fullAbs.value) + 0.5f)
            previous = left.value
        }
        assertEquals(fullAbs.value, previous, 1e-4f)
        // 回程（dockT 1→0）：沿同一条冻结端点轨迹单调回到侧边端，无反向极值
        var returnPrev = fullAbs.value
        for (step in 1..20) {
            val t = 1f - step / 20f
            val left = dockedLeft + (fullLeft - dockedLeft) * t +
                queueCoverRectAt(dockedRect, fullRect, t).left
            assertTrue("t=$t left=$left", left.value <= returnPrev + 1e-4f)
            returnPrev = left.value
        }
        assertEquals(sideAbs.value, returnPrev, 1e-4f)
    }

    @Test
    fun `immersive rest geometry stays dp-identical to the 3_5_12 live formulas`() {
        // 静止停靠态（maxW == 停靠容器宽）：冻结列位置/端点与 3.5.12 实时公式逐 dp 相等，
        // 竖屏与横屏都不能被改歪
        val maxHeight = 800.dp
        val cases = listOf(
            Triple(388.dp, 380.dp, true),
            Triple(448.dp, 440.dp, false),
            Triple(440.dp, 440.dp, false)
        )
        for ((panel, sidebar, isPortrait) in cases) {
            val cover = queueDockedCoverSize(panel, maxHeight)
            val layoutW = queueLayoutWidth(isPortrait, panel, sidebar, 0f)
            // 3.5.12 实时公式：列内居中 + 列在容器内居中
            val legacyLeft = queueLayoutLeft(isPortrait, panel, layoutW) +
                queueDockedCoverLeftRel(layoutW, cover)
            val dockedColumn = resolveDockedLayoutWidth(
                layoutW, 0.dp, sidebar, panel, queueDockedColumnWidthFallback(panel, sidebar)
            )
            val frozenLeft = queueLayoutLeft(isPortrait, panel, dockedColumn) +
                queueDockedCoverLeftRel(dockedColumn, cover)
            assertEquals("panel=$panel portrait=$isPortrait", legacyLeft.value, frozenLeft.value, 1e-4f)
        }
        // 静止全屏态（全屏铺开宽 == 全屏容器宽）：冻结 fullLayoutLeft 与 3.5.12 实时 layoutLeft
        // 逐 dp 相等（竖屏 0.62 列居中 / 横屏恒 0）
        val fullSpread = 800.dp
        val sidebar = 380.dp
        val legacyFullLeft = (fullSpread - queuePortraitLayoutWidth(fullSpread, sidebar, 1f)) / 2
        val frozenFullLeft = queueLayoutLeft(true, fullSpread, queueLayoutWidth(true, fullSpread, sidebar, 1f))
        assertEquals(legacyFullLeft.value, frozenFullLeft.value, 1e-4f)
        assertEquals(
            0.dp.value,
            queueLayoutLeft(false, fullSpread, queueLayoutWidth(false, fullSpread, sidebar, 1f)).value,
            1e-4f
        )
    }

    @Test
    fun `fullscreen layout left keeps container relative centering when spread width is unspecified`() {
        // 3.5.15/3.5.16 回归（量化结论）：手机全屏 overlay 不传 fullscreenContentWidth，
        // 旧代码把全屏端列偏移分母换成铺开列宽 fullLayoutWidth（= layoutW = 380），列偏移恒为 0，
        // 沉浸整页与唱片架顶部迷你歌词左偏 (容器宽 − 380)/2：388 → −4dp、440 → −30dp、448 → −34dp。
        // 修复后恢复 3.5.12 容器宽口径，逐 dp 相等
        val sidebar = 380.dp
        for (container in listOf(388.dp, 440.dp, 448.dp)) {
            val column = queueLayoutWidth(true, container, sidebar, 1f)
            val left = queueFullscreenLayoutLeft(true, Dp.Unspecified, container, sidebar)
            assertEquals("container=$container", (container - column) / 2, left)
            // 与 3.5.12 静止实时公式逐 dp 相等：queueLayoutLeft(isPortrait, maxW, layoutW)
            val legacyLayoutW = queueLayoutWidth(true, container, sidebar, 1f)
            assertEquals(
                queueLayoutLeft(true, container, legacyLayoutW).value,
                left.value,
                1e-4f
            )
        }
    }

    @Test
    fun `fullscreen layout left with specified spread keeps frozen panel semantics`() {
        // 面板宿主（铺开宽已指定）：修复前后逐 dp 相等——过渡端点仍是冻结铺开宽，
        // 「沉浸切侧边不闪到居中」不受回退影响
        val sidebar = 380.dp
        for (spread in listOf(800.dp, 1200.dp, 1920.dp)) {
            assertEquals(
                queueLayoutLeft(true, spread, queueLayoutWidth(true, spread, sidebar, 1f)),
                queueFullscreenLayoutLeft(true, spread, spread, sidebar)
            )
            // 横屏恒 0
            assertEquals(
                0.dp.value,
                queueFullscreenLayoutLeft(false, spread, spread, 440.dp).value,
                1e-4f
            )
        }
        // 竖屏窄窗（容器 < 面板宽）：列收口到容器宽，列偏移为 0
        assertEquals(0.dp.value, queueFullscreenLayoutLeft(true, Dp.Unspecified, 300.dp, 380.dp).value, 1e-4f)
    }

    @Test
    fun `portrait fullscreen static cover centers at container center for all three forms`() {
        // 任务要求：竖屏全屏静止态，普通播放页 / 唱片架 / 沉浸三种形态在 388/440/448 三个容器宽下
        // 「封面中心 == 容器中心」（误差 ≤ 0.5dp）。手机全屏 overlay 口径（fullscreenLayoutWidth 未指定）
        val sidebar = 380.dp
        val maxHeight = 800.dp
        val cover = queueDockedCoverSize(380.dp, maxHeight) // 260
        for (container in listOf(388.dp, 440.dp, 448.dp)) {
            val center = container.value / 2f
            // 普通播放页：fullscreenContentWidth 未指定 → 不套 0.62 收窄，列 == 容器宽、
            // 两侧均分内边距为 0，封面在列内居中
            val normalColumnWidth = container
            val normalStartInset = (container - normalColumnWidth) / 2
            assertEquals(
                "normal container=$container",
                center,
                normalStartInset.value + normalColumnWidth.value / 2f,
                0.5f
            )
            // 唱片架：列 = queueLayoutWidth(..., 1f)，列在容器内 TopCenter 居中，封面在列内居中
            val column = queueLayoutWidth(true, container, sidebar, 1f)
            val shelfCoverCenter = queueLayoutLeft(true, container, column).value +
                queueDockedCoverLeftRel(column, cover).value + cover.value / 2f
            assertEquals("shelf container=$container", center, shelfCoverCenter, 0.5f)
            // 沉浸：列偏移 = queueFullscreenLayoutLeft（容器宽口径），封面在全屏布局宽（== 列宽）内居中
            val immersiveCoverCenter = queueFullscreenLayoutLeft(true, Dp.Unspecified, container, sidebar).value +
                queueDockedCoverLeftRel(column, cover).value + cover.value / 2f
            assertEquals("immersive container=$container", center, immersiveCoverCenter, 0.5f)
            // 沉浸列偏移与 3.5.12 静止值逐 dp 一致（回归修复验收）
            val legacyLeft = queueLayoutLeft(true, container, queueLayoutWidth(true, container, sidebar, 1f))
            assertEquals(
                "legacy container=$container",
                legacyLeft.value + queueDockedCoverLeftRel(column, cover).value,
                immersiveCoverCenter - cover.value / 2f,
                1e-4f
            )
        }
    }

    // —— 3.5.26 右侧停靠 × 沉浸闪跳 → 3.5.30 机制对齐（钉宽口径退役）——
    // 3.5.26–3.5.29 的根因：进入全屏沉浸时 panelContainerWidthProgress 首帧被钉为 1
    // （容器恒全屏宽）而 dockT 仍在 0→1 动画，容器 TopEnd 对齐时原点 = 屏宽 − 容器宽 = 0（屏左缘），
    // 右停靠封面首帧被画到停靠左侧的镜像位置再滑向全屏端；为此给控制栏/歌词盒/wideProgress
    // 逐处加「冻结端点插值」补偿。3.5.30 改机制本身：沉浸展开容器宽随 dockT 连续插值
    // （与唱片架同源同帧），只在过渡结束（进度 ≥ 0.999 稳定全屏）才钉满 edge-to-edge——
    // 钉宽帧不复存在，锚定偏移/控制栏冻结端点/wideProgress 钉宽分支/左停靠歌词盒钉宽分支全部删除。
    // 首帧容器宽 = 停靠宽，容器原点（右停靠 TopEnd）= 屏宽 − 停靠宽 = 停靠边缘，
    // 停靠端几何按容器内列偏移落位即正确（复现取值：1920 全屏、面板 440、容器 448、封面 260）。

    @Test
    fun `right dock immersive first frame lands at the docked edge via container origin`() {
        val screenW = 1920.dp
        val dockedLayoutWidth = 448.dp
        val dockedColumnWidth = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        val cover = 260.dp
        val rel = queueDockedCoverLeftRel(dockedColumnWidth, cover) // 94
        // 展开触发帧（dockT=0）：实时容器宽 = 停靠宽，右停靠容器原点 = 屏宽 − 停靠宽
        val firstFrameLiveMaxWidth = dockedLayoutWidth
        val layoutLeft = queueImmersiveLayoutLeft(
            isPortrait = false,
            liveMaxWidth = firstFrameLiveMaxWidth,
            dockedLayoutWidth = dockedLayoutWidth,
            dockedColumnWidth = dockedColumnWidth,
            fullscreenLayoutWidth = fullscreenLayoutWidth,
            sidebarWidth = sidebar,
            dockT = 0f
        )
        assertEquals(0.dp.value, layoutLeft.value, 1e-4f)
        val rightAbsLeft = (screenW - dockedLayoutWidth) + layoutLeft + rel
        assertEquals(1566.dp.value, rightAbsLeft.value, 1e-4f)
        // 与左停靠镜像恒等：右侧封面 left + 封面宽 == 屏宽 − 左侧封面 left（左停靠原点恒屏左）
        val leftAbsLeft = queueImmersiveLayoutLeft(
            isPortrait = false,
            liveMaxWidth = firstFrameLiveMaxWidth,
            dockedLayoutWidth = dockedLayoutWidth,
            dockedColumnWidth = dockedColumnWidth,
            fullscreenLayoutWidth = fullscreenLayoutWidth,
            sidebarWidth = sidebar,
            dockT = 0f
        ) + rel
        assertEquals(94.dp.value, leftAbsLeft.value, 1e-4f)
        assertEquals((screenW - leftAbsLeft).value, rightAbsLeft.value + cover.value, 1e-4f)
        // 竖屏（平板竖屏面板 388/380、全屏 800）：首帧封面 476dp = 原点 412 + 列偏移 4 + 列内居中 60
        val portraitLayoutLeft = queueImmersiveLayoutLeft(
            isPortrait = true,
            liveMaxWidth = 388.dp,
            dockedLayoutWidth = 388.dp,
            dockedColumnWidth = 380.dp,
            fullscreenLayoutWidth = 800.dp,
            sidebarWidth = 380.dp,
            dockT = 0f
        )
        assertEquals(
            ((800.dp - 388.dp) + portraitLayoutLeft + queueDockedCoverLeftRel(380.dp, cover)).value,
            476.dp.value,
            1e-4f
        )
    }

    @Test
    fun `immersive cover transition stays monotonic inside endpoint envelope under continuous width`() {
        // 四组合采样：沉浸/唱片架共用同一套表达式（左/右停靠），dockT 0→1 逐帧采样封面绝对 left。
        // 容器宽随 dockT 连续插值（3.5.30 机制），右停靠容器原点 = 屏宽 − 实时容器宽；
        // 首帧（dockT=0、容器=停靠宽）已经在目标停靠位置；全程单调不出两端包络。
        val screenW = 1920.dp
        val dockedLayoutWidth = 448.dp
        val dockedColumnWidth = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        val dockedCover = 260.dp
        val fullCover = 300.dp
        val coverLeftInset = 68.dp
        val dockedRect = queueDockedCoverRect(dockedColumnWidth, dockedCover, 88.dp)
        val fullRectFor = { panelAtStart: Boolean ->
            queueFullscreenCoverRect(
                isPortrait = false,
                panelAtStart = panelAtStart,
                fullLayoutWidth = fullscreenLayoutWidth,
                fullCoverSize = fullCover,
                fullCoverTop = 390.dp,
                coverLeftInset = coverLeftInset
            )
        }
        fun coverAbsLeft(panelAtStart: Boolean, t: Float): Dp {
            val containerW = lerpDp(dockedLayoutWidth, screenW, t)
            val origin = if (panelAtStart) 0.dp else screenW - containerW
            val layoutLeft = queueImmersiveLayoutLeft(
                isPortrait = false,
                liveMaxWidth = containerW,
                dockedLayoutWidth = dockedLayoutWidth,
                dockedColumnWidth = dockedColumnWidth,
                fullscreenLayoutWidth = fullscreenLayoutWidth,
                sidebarWidth = sidebar,
                dockT = t
            )
            return origin + layoutLeft + queueCoverRectAt(dockedRect, fullRectFor(panelAtStart), t).left
        }
        // 首帧：左右停靠封面中心必须互为镜像且都落在各自停靠面板内（不是屏幕居中/对侧）
        val leftFirst = coverAbsLeft(panelAtStart = true, t = 0f)
        val rightFirst = coverAbsLeft(panelAtStart = false, t = 0f)
        assertEquals(94.dp.value, leftFirst.value, 1e-4f)
        assertEquals(1566.dp.value, rightFirst.value, 1e-4f)
        assertEquals(
            screenW.value - (leftFirst.value + dockedCover.value),
            rightFirst.value,
            1e-4f
        )
        val screenCenter = (screenW - dockedCover).value / 2f
        assertTrue(
            "leftFirst=$leftFirst not near screen center",
            kotlin.math.abs(leftFirst.value - screenCenter) > 100f
        )
        assertTrue(
            "rightFirst=$rightFirst not near screen center",
            kotlin.math.abs(rightFirst.value - screenCenter) > 100f
        )
        // 全程单调（去程 + 回程，方向由两端位置决定），不出两端包络
        for (panelAtStart in listOf(true, false)) {
            val fullRect = fullRectFor(panelAtStart)
            val fullAbs = coverAbsLeft(panelAtStart, 1f)
            val first = coverAbsLeft(panelAtStart, 0f).value
            val direction = if (fullAbs.value >= first) 1f else -1f
            var previous = first
            for (step in 1..20) {
                val value = coverAbsLeft(panelAtStart, step / 20f).value
                assertTrue(
                    "panelAtStart=$panelAtStart t=${step / 20f} left=$value",
                    (value - previous) * direction >= -1e-4f
                )
                assertTrue(value >= minOf(first, fullAbs.value) - 0.5f)
                assertTrue(value <= maxOf(first, fullAbs.value) + 0.5f)
                previous = value
            }
            assertEquals(fullAbs.value, previous, 1e-4f)
            var returnPrevious = previous
            for (step in 1..20) {
                val value = coverAbsLeft(panelAtStart, 1f - step / 20f).value
                assertTrue(
                    "return panelAtStart=$panelAtStart t=${1f - step / 20f} left=$value",
                    (value - returnPrevious) * -direction >= -1e-4f
                )
                returnPrevious = value
            }
            assertEquals(first, returnPrevious, 1e-4f)
        }
    }

    @Test
    fun `immersive layout left equals the frozen endpoint lerp for any live width and dock side`() {
        // 3.5.30 锚定偏移删除后，queueImmersiveLayoutLeft 对任意实时容器宽、两条停靠侧、
        // 横竖屏都恒等于冻结端点 lerp（queueLayoutLeft(docked) → queueFullscreenLayoutLeft(full)）：
        // 容器宽随 dockT 线性插值后冻结端点与实时表达式逐 dp 相等，不存在停靠侧分支
        val dockedLayoutWidth = 448.dp
        val dockedColumnWidth = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        for (isPortrait in listOf(true, false)) {
            for (liveMaxWidth in listOf(448.dp, 560.dp, 1200.dp, 1920.dp)) {
                for (step in 0..20) {
                    val t = step / 20f
                    val legacy = lerpDp(
                        queueLayoutLeft(isPortrait, dockedLayoutWidth, dockedColumnWidth),
                        queueFullscreenLayoutLeft(isPortrait, fullscreenLayoutWidth, liveMaxWidth, sidebar),
                        t
                    )
                    val current = queueImmersiveLayoutLeft(
                        isPortrait = isPortrait,
                        liveMaxWidth = liveMaxWidth,
                        dockedLayoutWidth = dockedLayoutWidth,
                        dockedColumnWidth = dockedColumnWidth,
                        fullscreenLayoutWidth = fullscreenLayoutWidth,
                        sidebarWidth = sidebar,
                        dockT = t
                    )
                    assertEquals(
                        "portrait=$isPortrait liveMaxWidth=$liveMaxWidth t=$t",
                        legacy.value,
                        current.value,
                        1e-4f
                    )
                }
            }
        }
        // 竖屏平板组合（388 容器 / 380 列 / 800 全屏）同样恒等
        assertEquals(
            lerpDp(
                queueLayoutLeft(true, 388.dp, 380.dp),
                queueFullscreenLayoutLeft(true, 800.dp, 800.dp, 380.dp),
                0f
            ).value,
            queueImmersiveLayoutLeft(
                isPortrait = true,
                liveMaxWidth = 800.dp,
                dockedLayoutWidth = 388.dp,
                dockedColumnWidth = 380.dp,
                fullscreenLayoutWidth = 800.dp,
                sidebarWidth = 380.dp,
                dockT = 0f
            ).value,
            1e-4f
        )
    }

    @Test
    fun `shelf cover flow endpoints are side agnostic and mirror the immersive docked endpoint`() {
        // 唱片架（对照组）：列内居中公式无停靠侧输入，两种停靠侧共用同一表达式；
        // 沉浸停靠端在静止/非钉宽帧走同一套 queueLayoutWidth/queueLayoutLeft 规则，
        // 两种停靠侧「列偏移 + 封面列内居中」逐 dp 相等（绝对位置差异只来自容器对齐），镜像恒等式成立
        val column = 448.dp
        val cover = queueDockedCoverSize(column, 620.dp)
        val rel = queueDockedCoverLeftRel(column, cover)
        assertEquals(column - rel, rel + cover)
        val liveMaxWidth = 1920.dp
        val sidebar = 440.dp
        for (panelAtStart in listOf(true, false)) {
            val immersiveDockedLeft = queueImmersiveLayoutLeft(
                isPortrait = false,
                liveMaxWidth = liveMaxWidth,
                dockedLayoutWidth = column,
                dockedColumnWidth = column,
                fullscreenLayoutWidth = liveMaxWidth,
                sidebarWidth = sidebar,
                dockT = 0f
            ) + queueDockedCoverLeftRel(column, cover)
            // 唱片架参照：列位置（queueLayoutLeft）+ 封面列内居中
            val shelfLeft = queueLayoutLeft(false, column, column) + rel
            assertEquals("panelAtStart=$panelAtStart", shelfLeft.value, immersiveDockedLeft.value, 1e-4f)
            // 唱片架全屏：封面流在容器内居中（TopCenter），列偏移与停靠侧无关
            val shelfFullLeft = queueFullscreenLayoutLeft(true, liveMaxWidth, liveMaxWidth, sidebar)
            val immersiveFullLeft = queueImmersiveLayoutLeft(
                isPortrait = true,
                liveMaxWidth = liveMaxWidth,
                dockedLayoutWidth = column,
                dockedColumnWidth = column,
                fullscreenLayoutWidth = liveMaxWidth,
                sidebarWidth = sidebar,
                dockT = 1f
            )
            assertEquals("panelAtStart=$panelAtStart", shelfFullLeft.value, immersiveFullLeft.value, 1e-4f)
        }
    }

    @Test
    fun `control bar side margin is symmetric across dock sides`() {
        // 右侧停靠自检：控制栏基准边距 L 的定义是「封面中心到相关面板边缘的距离 − 控制栏宽/2」，
        // 左右两侧共用同一表达式与同一夹紧界 clamp(0, min(可用宽/4, 可用宽−控制栏宽))——
        // 从左缘算与从右缘算走同一个函数（无停靠侧分支），镜像封面位置得到按同一规则夹紧的 L；
        // 未夹紧区间内边距 + 控制栏宽/2 恰好对齐封面中心
        val availableWidth = 448.dp
        val barWidth = floatingControlBarWidth(availableWidth)
        val maxMargin = minOf(availableWidth / 4, (availableWidth - barWidth).coerceAtLeast(0.dp))
        var center = 0.dp
        while (center.value <= availableWidth.value) {
            val margin = queueControlBarSideMargin(availableWidth, center, barWidth)
            val expected = (center - barWidth / 2).value.coerceIn(0f, maxMargin.value)
            assertEquals("fromEdge=$center", expected, margin.value, 1e-4f)
            center += 8.dp
        }
        // 未夹紧区间：边距把控制栏中心精确对齐封面中心（左右两侧同一规则）
        val unclampedCenter = barWidth / 2 + 8.dp
        assertEquals(
            unclampedCenter.value,
            queueControlBarSideMargin(availableWidth, unclampedCenter, barWidth).value + barWidth.value / 2,
            1e-4f
        )
    }

    @Test
    fun `fullscreen cover rect freezer keeps the start rect across a dock side flip`() {
        // 收起伴随换侧（3.5.25 按方向停靠）：dockT=1 时停靠侧翻转，冻结矩形必须保持旧侧值，
        // 整个回程沿用——下一帧才不会从旧侧位置跳到新侧位置（闪）
        val freezer = QueueFullscreenCoverRectFreezer()
        val oldSideRect = QueueCoverRect(68.dp, 390.dp, 300.dp)
        val newSideRect = QueueCoverRect(1552.dp, 390.dp, 300.dp)
        // 稳定全屏（旧侧）：逐帧刷新
        assertEquals(oldSideRect, freezer.resolve(1f, panelAtStart = true) { oldSideRect })
        // 换侧帧（dockT 仍 1）：不刷新，沿用旧侧矩形
        assertEquals(oldSideRect, freezer.resolve(1f, panelAtStart = false) { newSideRect })
        // 回程中：继续沿用旧侧矩形
        assertEquals(oldSideRect, freezer.resolve(0.95f, panelAtStart = false) { newSideRect })
        assertEquals(oldSideRect, freezer.resolve(0.5f, panelAtStart = false) { newSideRect })
        // 到达停靠（dockT=0）：状态收口
        freezer.resolve(0f, panelAtStart = false) { newSideRect }
        // 展开（dockT 上升）：用当前停靠侧实时计算
        assertEquals(newSideRect, freezer.resolve(0.4f, panelAtStart = false) { newSideRect })
        // 到达全屏：按当前侧刷新
        assertEquals(newSideRect, freezer.resolve(1f, panelAtStart = false) { newSideRect })
    }

    @Test
    fun `fullscreen cover rect freezer matches live compute without side flip`() {
        // 不换侧的收起/展开：冻结矩形与实时计算逐 dp 一致（同侧、过渡中输入不变）
        val freezer = QueueFullscreenCoverRectFreezer()
        val rect = QueueCoverRect(68.dp, 390.dp, 300.dp)
        assertEquals(rect, freezer.resolve(1f, panelAtStart = true) { rect })
        for (t in listOf(0.9f, 0.7f, 0.4f, 0.1f)) {
            assertEquals(rect, freezer.resolve(t, panelAtStart = true) { rect })
        }
        // 展开回全屏：继续一致并刷新
        for (t in listOf(0.3f, 0.6f, 0.9f)) {
            assertEquals(rect, freezer.resolve(t, panelAtStart = true) { rect })
        }
        assertEquals(rect, freezer.resolve(1f, panelAtStart = true) { rect })
    }

    @Test
    fun `fullscreen cover rect freezer falls back to live compute for stale other-side rect`() {
        // 停靠侧在停靠态被设置切换后（从未经全屏态），冻结矩形属于旧侧：展开必须用当前侧实时计算，
        // 到达全屏后按当前侧刷新——不能把旧侧矩形带进新侧的过渡终点
        val freezer = QueueFullscreenCoverRectFreezer()
        val staleRect = QueueCoverRect(68.dp, 390.dp, 300.dp)
        val liveRect = QueueCoverRect(1552.dp, 390.dp, 300.dp)
        assertEquals(staleRect, freezer.resolve(1f, panelAtStart = true) { staleRect })
        freezer.resolve(0f, panelAtStart = false) { liveRect }
        assertEquals(liveRect, freezer.resolve(0.3f, panelAtStart = false) { liveRect })
        assertEquals(liveRect, freezer.resolve(1f, panelAtStart = false) { liveRect })
    }

    @Test
    fun `portrait fullscreen immersive transition stays inside endpoints with restored container centering`() {
        // 居中断言与过渡无居中极值断言并存：用修复后的容器宽口径列偏移 + 冻结端点插值，
        // 全程单调、不出现「先跳向屏幕居中再折回」的包络外极值
        val sidebar = 380.dp
        val container = 440.dp
        val cover = queueDockedCoverSize(380.dp, 800.dp) // 260
        val column = queueLayoutWidth(true, container, sidebar, 0f)
        val dockedLeft = queueLayoutLeft(true, container, column)
        val fullLeft = queueFullscreenLayoutLeft(true, Dp.Unspecified, container, sidebar)
        val dockedRect = queueDockedCoverRect(column, cover, 88.dp)
        // 手机 overlay：fullscreenLayoutWidth 未指定 → 全屏布局宽 = layoutW（dockT=1 的列宽），不是容器宽
        val fullLayoutWidth = queueLayoutWidth(true, container, sidebar, 1f)
        val fullRect = queueFullscreenCoverRect(true, true, fullLayoutWidth, cover, 104.dp, 68.dp)
        val sideAbs = dockedLeft + dockedRect.left
        val fullAbs = fullLeft + fullRect.left
        // 两端都居中：侧边端与全屏端封面中心都 == 容器中心（列宽相同的同一套居中规则）
        assertEquals(container.value / 2f, sideAbs.value + cover.value / 2f, 0.5f)
        assertEquals(container.value / 2f, fullAbs.value + cover.value / 2f, 0.5f)
        // 过渡全程：列偏移与封面矩形按同一 dockT 在冻结端点间插值，单调、不出包络
        var previous = sideAbs.value
        for (step in 1..20) {
            val t = step / 20f
            val left = dockedLeft + (fullLeft - dockedLeft) * t +
                queueCoverRectAt(dockedRect, fullRect, t).left
            assertEquals("t=$t left=$left", previous, left.value, 1e-4f)
            assertTrue(left.value >= minOf(sideAbs.value, fullAbs.value) - 0.5f)
            assertTrue(left.value <= maxOf(sideAbs.value, fullAbs.value) + 0.5f)
            previous = left.value
        }
        assertEquals(fullAbs.value, previous, 1e-4f)
    }

    // ------------------------------------------------------------------
    // 3.5.30：控制栏钉宽帧冻结端点（queueControlBarDockEndpointsOrNull / dockedEndOffset）已删除
    // ------------------------------------------------------------------

    // 容器宽随 dockT 连续插值后，控制栏旧路径（容器居中起点 + 逐帧 fullOffset，唱片架同一套表达式）
    // 在 dockT=0 的起点就是停靠容器居中 = 停靠封面中心，逐帧随实时宽连续推进、与唱片架逐 dp 同源。
    // 本测试按生产表达式（FullPlayerQueuePage 的 controlBarSideMargin 表达式 + PlayerFloatingControlBar
    // 的 barOffset 公式）模拟两条停靠侧的沉浸展开轨迹：首帧 = 停靠静止态、末帧 = 全屏静止态、
    // 相邻帧差 ≤ 80dp（无阶跃）、不出屏中极值（唱片架路径本身允许向屏中的平滑漂移再折回，
    // 只排除「闪到屏中」的阶跃）
    @Test
    fun `immersive expand control bar rides the live-width old path like the shelf`() {
        val screenW = 1920.dp
        val dockedW = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        val dockedCover = 260.dp
        val fullCover = 300.dp
        val dockedRect = queueDockedCoverRect(dockedW, dockedCover, 88.dp)
        for (panelAtStart in listOf(true, false)) {
            val fullRect = queueFullscreenCoverRect(
                isPortrait = false, panelAtStart = panelAtStart,
                fullLayoutWidth = fullscreenLayoutWidth, fullCoverSize = fullCover,
                fullCoverTop = 390.dp, coverLeftInset = 68.dp
            )
            fun barCenterAt(t: Float): Dp {
                val containerW = lerpDp(dockedW, screenW, t)
                val origin = if (panelAtStart) 0.dp else screenW - containerW
                val layoutLeft = queueImmersiveLayoutLeft(
                    isPortrait = false,
                    liveMaxWidth = containerW,
                    dockedLayoutWidth = dockedW,
                    dockedColumnWidth = dockedW,
                    fullscreenLayoutWidth = fullscreenLayoutWidth,
                    sidebarWidth = sidebar,
                    dockT = t
                )
                val coverRect = queueCoverRectAt(dockedRect, fullRect, t)
                val coverCenterRel = coverRect.left + coverRect.size / 2
                val coverCenterFromEdge = if (panelAtStart) coverCenterRel else containerW - coverCenterRel
                val barWidth = floatingControlBarWidth(containerW)
                val margin = queueControlBarSideMargin(
                    availableWidth = containerW,
                    coverCenterFromEdge = coverCenterFromEdge,
                    barWidth = barWidth
                ) + layoutLeft
                val maxOffset = (containerW - barWidth).coerceAtLeast(0.dp)
                val sideOffset = floatingControlBarCenteredOffset(maxOffset)
                val clamped = margin.coerceIn(0.dp, maxOffset)
                val fullOffset = if (panelAtStart) clamped else (maxOffset - clamped)
                val barOffset = sideOffset + (fullOffset - sideOffset) * t
                return origin + barOffset + barWidth / 2
            }
            // 首帧 = 停靠静止态：控制栏中心 = 停靠封面中心（左 224dp / 右镜像 1696dp）
            val dockedCoverCenter = dockedRect.left + dockedCover / 2
            val firstCenter = barCenterAt(0f)
            val expectedFirstCenter = if (panelAtStart) dockedCoverCenter else screenW - dockedCoverCenter
            assertEquals(expectedFirstCenter.value, firstCenter.value, 1e-4f)
            // 末帧 = 全屏静止态：控制栏中心 = 全屏封面中心（绝对坐标；稳定全屏容器原点 = 0，
            // fullRect.left 本就是屏幕坐标，左右停靠同式）
            val fullCoverCenterAbs = fullRect.left + fullRect.size / 2
            assertEquals(fullCoverCenterAbs.value, barCenterAt(1f).value, 1e-4f)
            // 相邻帧差 ≤ 80dp（无阶跃）、不出屏中极值
            var previous = firstCenter.value
            for (step in 1..20) {
                val center = barCenterAt(step / 20f).value
                assertTrue(
                    "panelAtStart=$panelAtStart t=${step / 20f} center step $previous->$center",
                    kotlin.math.abs(center - previous) <= 80f
                )
                assertTrue(
                    "panelAtStart=$panelAtStart t=${step / 20f} center=$center crossed screen middle",
                    kotlin.math.abs(center - (screenW / 2).value) > 100f
                )
                previous = center
            }
        }
    }

    // ------------------------------------------------------------------
    // 3.5.28 问题二：右停靠沉浸歌词盒边距镜像
    // ------------------------------------------------------------------

    // 右停靠全屏端盒宽 = fullLyricsWidthRel（封面让位同源），左右边距与左停靠互为镜像、
    // 同一可用宽度；停靠端 = 旧停靠盒宽（首帧不阶跃）；字号分母 fullLyricsWidthRel 不变；
    // 3.5.30 左停靠/竖屏恒走旧表达式（实时容器宽口径，容器宽连续插值后逐帧连续）；
    // 右停靠镜像分支保留（3.5.28 镜像语义 + 收缩路径共用，非钉宽补偿）
    @Test
    fun `right dock immersive lyrics box margins mirror left dock`() {
        val liveMaxWidth = 1920.dp
        val dockedColumnWidth = 448.dp
        val fullscreenLayoutWidth = 1920.dp
        val fullCover = 300.dp
        val coverLeftInset = 68.dp
        val coverGap = 28.dp
        val sidePaddingFull = 16.dp // wideProgress(1920)=1
        val sidePaddingDocked = 10.dp // wideProgress(448)=0
        val fullRect = queueFullscreenCoverRect(
            isPortrait = false, panelAtStart = false,
            fullLayoutWidth = fullscreenLayoutWidth, fullCoverSize = fullCover,
            fullCoverTop = 390.dp, coverLeftInset = coverLeftInset
        )
        // 左停靠全屏端（正确基准）：盒 = [封面让位区, 容器右缘 − sidePadding]，右边距 = sidePadding
        val leftDockStart = coverLeftInset + fullRect.size + coverGap
        val leftDockBoxWidth = liveMaxWidth - leftDockStart - sidePaddingFull
        // 右停靠全屏端（修复后）：fullEndBoxWidth = fullLyricsWidthRel，右边距 = 封面让位区（镜像）
        val rightDockBoxWidth = queueImmersiveLyricsBoxWidth(
            isPortrait = false,
            panelAtStart = false,
            dockT = 1f,
            legacyWidth = liveMaxWidth - sidePaddingFull - sidePaddingFull, // 镜像前：盒宽铺到容器右缘安全边距
            dockedEndBoxWidth = dockedColumnWidth - sidePaddingDocked * 2,
            fullEndBoxWidth = liveMaxWidth - coverLeftInset - fullRect.size - coverGap - sidePaddingFull
        )
        // 左右边距互为镜像：右停靠右边距 == 左停靠左边距，右停靠左边距 == 左停靠右边距
        assertEquals(leftDockStart, liveMaxWidth - sidePaddingFull - rightDockBoxWidth)
        assertEquals(sidePaddingFull, liveMaxWidth - leftDockStart - leftDockBoxWidth)
        // 同一可用宽度
        assertEquals(leftDockBoxWidth, rightDockBoxWidth)
        // 文字视觉中心互为镜像
        assertEquals(
            liveMaxWidth - (leftDockStart + leftDockBoxWidth / 2),
            sidePaddingFull + rightDockBoxWidth / 2
        )
        // 字号分母（宽度÷11 那套的 fullContentWidth = fullLyricsWidthRel − horizontalPadding·2）不变：
        // fullEndBoxWidth 就是 fullLyricsWidthRel 本身，与修复前同一表达式同值
        val horizontalPaddingFull = 12.dp // lerpDp(6,12,1f)
        assertEquals(
            (liveMaxWidth - coverLeftInset - fullRect.size - coverGap - sidePaddingFull -
                horizontalPaddingFull * 2).value,
            (rightDockBoxWidth - horizontalPaddingFull * 2).value,
            1e-4f
        )
        // 停靠端首帧 = 旧停靠盒宽（448 − 2×10），展开触发帧不阶跃
        assertEquals(
            428.dp,
            queueImmersiveLyricsBoxWidth(
                isPortrait = false, panelAtStart = false, dockT = 0f,
                legacyWidth = 1900.dp, // 旧实时表达式在满宽下的值（连续宽度机制下首帧实时宽=停靠宽，不会取到）
                dockedEndBoxWidth = 428.dp,
                fullEndBoxWidth = 1508.dp
            )
        )
        // 右停靠冻结端点插值逐帧连续（dockT 0→1 采样，相邻帧差 ≤ 80dp）
        var previous = 428.dp.value
        for (step in 1..20) {
            val width = queueImmersiveLyricsBoxWidth(
                isPortrait = false, panelAtStart = false, dockT = step / 20f,
                legacyWidth = 0.dp, dockedEndBoxWidth = 428.dp, fullEndBoxWidth = 1508.dp
            ).value
            assertTrue("t=${step / 20f} width=$width step", kotlin.math.abs(width - previous) <= 80f)
            previous = width
        }
        assertEquals(1508.dp.value, previous, 1e-4f)
        // 左停靠恒走旧表达式（实时容器宽口径）逐 dp 不变，dockT 只影响歌词盒起点不影响透传
        assertEquals(
            1512.dp,
            queueImmersiveLyricsBoxWidth(
                isPortrait = false, panelAtStart = true, dockT = 1f,
                legacyWidth = 1512.dp, dockedEndBoxWidth = 428.dp, fullEndBoxWidth = 999.dp
            )
        )
        assertEquals(
            428.dp,
            queueImmersiveLyricsBoxWidth(
                isPortrait = false, panelAtStart = true, dockT = 0f,
                legacyWidth = 428.dp, dockedEndBoxWidth = 428.dp, fullEndBoxWidth = 1508.dp
            )
        )
        // 竖屏：恒走旧表达式逐 dp 不变
        assertEquals(
            360.dp,
            queueImmersiveLyricsBoxWidth(
                isPortrait = true, panelAtStart = false, dockT = 1f,
                legacyWidth = 360.dp, dockedEndBoxWidth = 999.dp, fullEndBoxWidth = 999.dp
            )
        )
        assertEquals(
            360.dp,
            queueImmersiveLyricsBoxWidth(
                isPortrait = true, panelAtStart = true, dockT = 0.5f,
                legacyWidth = 360.dp, dockedEndBoxWidth = 999.dp, fullEndBoxWidth = 999.dp
            )
        )
    }

    // ------------------------------------------------------------------
    // 3.5.30：沉浸展开 vs 唱片架展开逐帧对照（右停靠，dockT 0→1 步长 0.05）
    // ------------------------------------------------------------------

    // 3.5.30 机制对齐后两条路径同源同帧：容器宽进度都来自 panelFullscreen.value
    // （panelContainerWidthProgress 对沉浸输入在过渡期返回进度本身，只在 ≥0.999 钉满），
    // 容器宽、dockT、封面 rect、歌词盒起点、wideProgress 派生边距、字号拟合宽、控制栏中心
    // 全部走同一组实时表达式——同源断言 0f 容差逐帧相等。
    // 歌词盒宽度语义本就不同（唱片架无沉浸盒，沉浸右停靠用镜像公式）：断言两端点正确 + 全程连续。
    @Test
    fun `immersive expand path matches shelf expand path frame by frame with same-source expressions`() {
        val screenW = 1920.dp
        val dockedW = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        val dockedCover = 260.dp
        val fullCover = 300.dp
        val dockedCoverTop = 88.dp
        val fullCoverTop = 390.dp
        val dockedRect = queueDockedCoverRect(dockedW, dockedCover, dockedCoverTop)
        val fullRect = queueFullscreenCoverRect(
            isPortrait = false, panelAtStart = false,
            fullLayoutWidth = fullscreenLayoutWidth, fullCoverSize = fullCover,
            fullCoverTop = fullCoverTop, coverLeftInset = 68.dp
        )
        val stepCount = 20
        fun samples(): List<Float> = (0..stepCount).map { it / stepCount.toFloat() }
        fun wideProgressOf(width: Dp): Float = ((width - 560.dp) / 80.dp).coerceIn(0f, 1f)
        fun sidePaddingOf(width: Dp): Dp = lerpDp(10.dp, 16.dp, wideProgressOf(width))

        // 两条路径共用同一帧构造：差异只来自 panelContainerWidthProgress 的 edge-to-edge 输入
        // 与沉浸专属的歌词盒宽公式（isImmersive 区分），其余表达式完全一致
        fun frame(t: Float, isImmersive: Boolean): QueueExpandFrame {
            val dockT = panelContainerWidthProgress(
                isPanelFullscreen = true,
                panelFullscreenProgress = t,
                fullscreenEdgeToEdgeLyrics = isImmersive
            )
            val containerW = lerpDp(dockedW, screenW, dockT)
            val origin = screenW - containerW
            val layoutLeft = queueImmersiveLayoutLeft(
                isPortrait = false,
                liveMaxWidth = containerW,
                dockedLayoutWidth = dockedW,
                dockedColumnWidth = dockedW,
                fullscreenLayoutWidth = fullscreenLayoutWidth,
                sidebarWidth = sidebar,
                dockT = dockT
            )
            val coverRect = queueCoverRectAt(dockedRect, fullRect, dockT)
            val sidePadding = sidePaddingOf(containerW)
            val coverLeftInset = lerpDp(52.dp, 68.dp, wideProgressOf(containerW))
            val coverGap = lerpDp(18.dp, 28.dp, wideProgressOf(containerW))
            // 沉浸右停靠全屏端盒起点 = sidePadding（镜像语义），唱片架共享几何同式
            val fullLyricsStartRel = sidePadding
            val lyricsBoxStart = layoutLeft + lerpDp(sidePadding, fullLyricsStartRel, dockT)
            // 沉浸歌词盒宽：右停靠镜像分支（冻结端点插值，语义与唱片架不同）
            val immersiveBoxWidth = queueImmersiveLyricsBoxWidth(
                isPortrait = false, panelAtStart = false, dockT = dockT,
                legacyWidth = layoutLeft + containerW - lyricsBoxStart - sidePadding,
                dockedEndBoxWidth = (dockedW - sidePaddingOf(dockedW) * 2).coerceAtLeast(1.dp),
                fullEndBoxWidth = (
                    screenW - coverLeftInset - fullRect.size - coverGap - sidePadding
                    ).coerceAtLeast(1.dp)
            )
            // 唱片架共享几何盒宽表达式（实时容器宽口径）
            val sharedBoxWidth = layoutLeft + containerW - lyricsBoxStart - sidePadding
            // 控制栏旧路径（两路径同一套表达式）
            val barWidth = floatingControlBarWidth(containerW)
            val coverCenterRel = coverRect.left + coverRect.size / 2
            val margin = queueControlBarSideMargin(
                availableWidth = containerW,
                coverCenterFromEdge = containerW - coverCenterRel,
                barWidth = barWidth
            ) + layoutLeft
            val maxOffset = (containerW - barWidth).coerceAtLeast(0.dp)
            val sideOffset = floatingControlBarCenteredOffset(maxOffset)
            val fullOffset = maxOffset - margin.coerceIn(0.dp, maxOffset)
            val barOffset = sideOffset + (fullOffset - sideOffset) * dockT
            return QueueExpandFrame(
                dockT = dockT,
                containerWidth = containerW,
                coverLeft = origin + layoutLeft + coverRect.left,
                coverTop = coverRect.top,
                coverSize = coverRect.size,
                lyricsBoxStart = lyricsBoxStart,
                lyricsBoxWidth = if (isImmersive) immersiveBoxWidth else sharedBoxWidth,
                sidePadding = sidePadding,
                coverGap = coverGap,
                coverLeftInset = coverLeftInset,
                sideFontFitWidth = queueLayoutWidth(false, dockedW, sidebar, 0f),
                barCenter = origin + barOffset + barWidth / 2
            )
        }

        // 同源断言：容器宽/dockT/封面/派生边距/字号拟合宽/控制栏中心逐帧 0f 容差相等
        for (t in samples()) {
            val shelf = frame(t, isImmersive = false)
            val immersive = frame(t, isImmersive = true)
            assertEquals("t=$t dockT", shelf.dockT, immersive.dockT, 0f)
            assertEquals("t=$t containerWidth", shelf.containerWidth.value, immersive.containerWidth.value, 0f)
            assertEquals("t=$t cover left", shelf.coverLeft.value, immersive.coverLeft.value, 0f)
            assertEquals("t=$t cover top", shelf.coverTop.value, immersive.coverTop.value, 0f)
            assertEquals("t=$t cover size", shelf.coverSize.value, immersive.coverSize.value, 0f)
            assertEquals("t=$t lyricsBoxStart", shelf.lyricsBoxStart.value, immersive.lyricsBoxStart.value, 0f)
            assertEquals("t=$t sidePadding", shelf.sidePadding.value, immersive.sidePadding.value, 0f)
            assertEquals("t=$t coverGap", shelf.coverGap.value, immersive.coverGap.value, 0f)
            assertEquals("t=$t coverLeftInset", shelf.coverLeftInset.value, immersive.coverLeftInset.value, 0f)
            assertEquals("t=$t sideFontFitWidth", shelf.sideFontFitWidth.value, immersive.sideFontFitWidth.value, 0f)
            assertEquals("t=$t barCenter", shelf.barCenter.value, immersive.barCenter.value, 0f)
        }
        // 歌词盒宽度：语义不同（镜像公式 vs 共享表达式），各自全程连续（相邻帧差 ≤ 80dp）
        listOf(
            "shelf" to { t: Float -> frame(t, isImmersive = false) },
            "immersive" to { t: Float -> frame(t, isImmersive = true) }
        ).forEach { (label, frameOf) ->
            var previous = frameOf(0f).lyricsBoxWidth.value
            for (step in 1..stepCount) {
                val width = frameOf(step / stepCount.toFloat()).lyricsBoxWidth.value
                assertTrue(
                    "$label lyricsBoxWidth step at t=${step / stepCount.toFloat()} diff=${kotlin.math.abs(width - previous)}",
                    kotlin.math.abs(width - previous) <= 80f
                )
                previous = width
            }
        }
        // 首帧 = 停靠静止态、末帧 = 全屏静止态（沉浸路径）
        val first = frame(0f, isImmersive = true)
        val last = frame(1f, isImmersive = true)
        assertEquals((screenW - dockedW + dockedRect.left).value, first.coverLeft.value, 1e-4f)
        assertEquals((screenW - dockedW / 2).value, first.barCenter.value, 1e-4f)
        assertEquals((dockedW - sidePaddingOf(dockedW) * 2).value, first.lyricsBoxWidth.value, 1e-4f)
        assertEquals(
            (fullRect.left + fullRect.size / 2).value,
            last.barCenter.value,
            1e-4f
        )
        assertEquals(
            (screenW - 68.dp - fullRect.size - 28.dp - sidePaddingOf(screenW)).value,
            last.lyricsBoxWidth.value,
            1e-4f
        )
        // 首帧歌词盒宽两条路径一致（端点同值 428dp）；末帧歌词盒宽语义本就不同：
        // 唱片架共享几何铺到容器右缘安全边距（1888dp），沉浸右停靠是 3.5.28 镜像语义
        // （右边距 = 封面让位区，1508dp）——差异来源：右停靠盒宽公式镜像，预期值不同
        assertEquals(
            frame(0f, isImmersive = false).lyricsBoxWidth.value,
            first.lyricsBoxWidth.value,
            1e-4f
        )
        assertEquals(1888.dp.value, frame(1f, isImmersive = false).lyricsBoxWidth.value, 1e-4f)
        assertEquals(1508.dp.value, last.lyricsBoxWidth.value, 1e-4f)
    }

    // ------------------------------------------------------------------
    // 3.5.30：左停靠沉浸展开 vs 唱片架展开逐帧对照（dockT 0→1 步长 0.05）
    // ------------------------------------------------------------------

    // 左停靠与右停靠同一套同源表达式，且左停靠沉浸歌词盒宽走旧表达式（实时容器宽口径），
    // 与唱片架共享几何逐 dp 相等——歌词盒宽也在 0f 容差同源断言内。
    // 修复前控制栏首帧 +376dp（108→484 屏中）、歌词盒首帧 +752dp（428→1180），机制对齐后消除。
    @Test
    fun `left dock immersive expand path matches shelf expand path frame by frame with same-source expressions`() {
        val screenW = 1920.dp
        val dockedW = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        val dockedCover = 260.dp
        val fullCover = 300.dp
        val dockedCoverTop = 88.dp
        val fullCoverTop = 390.dp
        val dockedRect = queueDockedCoverRect(dockedW, dockedCover, dockedCoverTop)
        val fullRect = queueFullscreenCoverRect(
            isPortrait = false, panelAtStart = true,
            fullLayoutWidth = fullscreenLayoutWidth, fullCoverSize = fullCover,
            fullCoverTop = fullCoverTop, coverLeftInset = 68.dp
        )
        val stepCount = 20
        fun samples(): List<Float> = (0..stepCount).map { it / stepCount.toFloat() }
        fun wideProgressOf(width: Dp): Float = ((width - 560.dp) / 80.dp).coerceIn(0f, 1f)
        fun sidePaddingOf(width: Dp): Dp = lerpDp(10.dp, 16.dp, wideProgressOf(width))

        fun frame(t: Float, isImmersive: Boolean): QueueExpandFrame {
            val dockT = panelContainerWidthProgress(
                isPanelFullscreen = true,
                panelFullscreenProgress = t,
                fullscreenEdgeToEdgeLyrics = isImmersive
            )
            val containerW = lerpDp(dockedW, screenW, dockT)
            val layoutLeft = queueImmersiveLayoutLeft(
                isPortrait = false,
                liveMaxWidth = containerW,
                dockedLayoutWidth = dockedW,
                dockedColumnWidth = dockedW,
                fullscreenLayoutWidth = fullscreenLayoutWidth,
                sidebarWidth = sidebar,
                dockT = dockT
            )
            val coverRect = queueCoverRectAt(dockedRect, fullRect, dockT)
            val sidePadding = sidePaddingOf(containerW)
            val coverLeftInset = lerpDp(52.dp, 68.dp, wideProgressOf(containerW))
            val coverGap = lerpDp(18.dp, 28.dp, wideProgressOf(containerW))
            val fullLyricsStartRel = coverLeftInset + fullRect.size + coverGap
            val lyricsBoxStart = layoutLeft + lerpDp(sidePadding, fullLyricsStartRel, dockT)
            // 左停靠：沉浸歌词盒宽恒走旧表达式（与唱片架共享几何同式，0f 容差同源）
            val lyricsBoxWidth = queueImmersiveLyricsBoxWidth(
                isPortrait = false, panelAtStart = true, dockT = dockT,
                legacyWidth = layoutLeft + containerW - lyricsBoxStart - sidePadding,
                dockedEndBoxWidth = (dockedW - sidePaddingOf(dockedW) * 2).coerceAtLeast(1.dp),
                fullEndBoxWidth = (
                    screenW - fullLyricsStartRel - sidePadding
                    ).coerceAtLeast(1.dp)
            )
            val barWidth = floatingControlBarWidth(containerW)
            val coverCenterRel = coverRect.left + coverRect.size / 2
            val margin = queueControlBarSideMargin(
                availableWidth = containerW,
                coverCenterFromEdge = coverCenterRel,
                barWidth = barWidth
            ) + layoutLeft
            val maxOffset = (containerW - barWidth).coerceAtLeast(0.dp)
            val sideOffset = floatingControlBarCenteredOffset(maxOffset)
            val fullOffset = margin.coerceIn(0.dp, maxOffset)
            val barOffset = sideOffset + (fullOffset - sideOffset) * dockT
            return QueueExpandFrame(
                dockT = dockT,
                containerWidth = containerW,
                coverLeft = layoutLeft + coverRect.left,
                coverTop = coverRect.top,
                coverSize = coverRect.size,
                lyricsBoxStart = lyricsBoxStart,
                lyricsBoxWidth = lyricsBoxWidth,
                sidePadding = sidePadding,
                coverGap = coverGap,
                coverLeftInset = coverLeftInset,
                sideFontFitWidth = queueLayoutWidth(false, dockedW, sidebar, 0f),
                barCenter = barOffset + barWidth / 2
            )
        }

        // 同源断言（含歌词盒宽）：全部 0f 容差逐帧相等
        for (t in samples()) {
            val shelf = frame(t, isImmersive = false)
            val immersive = frame(t, isImmersive = true)
            assertEquals("t=$t dockT", shelf.dockT, immersive.dockT, 0f)
            assertEquals("t=$t containerWidth", shelf.containerWidth.value, immersive.containerWidth.value, 0f)
            assertEquals("t=$t cover left", shelf.coverLeft.value, immersive.coverLeft.value, 0f)
            assertEquals("t=$t cover top", shelf.coverTop.value, immersive.coverTop.value, 0f)
            assertEquals("t=$t cover size", shelf.coverSize.value, immersive.coverSize.value, 0f)
            assertEquals("t=$t lyricsBoxStart", shelf.lyricsBoxStart.value, immersive.lyricsBoxStart.value, 0f)
            assertEquals("t=$t lyricsBoxWidth", shelf.lyricsBoxWidth.value, immersive.lyricsBoxWidth.value, 0f)
            assertEquals("t=$t sidePadding", shelf.sidePadding.value, immersive.sidePadding.value, 0f)
            assertEquals("t=$t coverGap", shelf.coverGap.value, immersive.coverGap.value, 0f)
            assertEquals("t=$t coverLeftInset", shelf.coverLeftInset.value, immersive.coverLeftInset.value, 0f)
            assertEquals("t=$t sideFontFitWidth", shelf.sideFontFitWidth.value, immersive.sideFontFitWidth.value, 0f)
            assertEquals("t=$t barCenter", shelf.barCenter.value, immersive.barCenter.value, 0f)
        }
        // 首帧 = 停靠静止态：封面停靠位、控制栏中心 = 停靠封面中心（224dp）、歌词盒 = 停靠盒宽（428dp）
        val first = frame(0f, isImmersive = true)
        val last = frame(1f, isImmersive = true)
        assertEquals(dockedRect.left.value, first.coverLeft.value, 1e-4f)
        assertEquals((dockedRect.left + dockedCover / 2).value, first.barCenter.value, 1e-4f)
        assertEquals((dockedW - sidePaddingOf(dockedW) * 2).value, first.lyricsBoxWidth.value, 1e-4f)
        // 末帧 = 全屏静止态：控制栏中心 = 全屏封面中心（218dp）、歌词盒 = 全屏盒宽（1508dp）
        assertEquals((fullRect.left + fullRect.size / 2).value, last.barCenter.value, 1e-4f)
        assertEquals(
            (screenW - 68.dp - fullRect.size - 28.dp - sidePaddingOf(screenW)).value,
            last.lyricsBoxWidth.value,
            1e-4f
        )
        // 相邻帧差连续（无阶跃）：封面/歌词盒/控制栏 ≤ 80dp
        val frames = samples().map { frame(it, isImmersive = true) }
        fun assertContinuous(get: (QueueExpandFrame) -> Dp, name: String, threshold: Float) {
            for (i in 1 until frames.size) {
                val diff = kotlin.math.abs(get(frames[i]).value - get(frames[i - 1]).value)
                assertTrue(
                    "$name step at t=${i / stepCount.toFloat()} diff=$diff",
                    diff <= threshold
                )
            }
        }
        assertContinuous({ it.coverLeft }, "coverLeft", 80f)
        assertContinuous({ it.coverTop }, "coverTop", 80f)
        assertContinuous({ it.coverSize }, "coverSize", 80f)
        assertContinuous({ it.lyricsBoxStart }, "lyricsBoxStart", 80f)
        assertContinuous({ it.lyricsBoxWidth }, "lyricsBoxWidth", 80f)
        assertContinuous({ it.barCenter }, "barCenter", 80f)
    }

    // 沉浸收缩路径逐 dp 回归：收缩触发帧 isSidebarFullscreen 已翻 false（非钉宽），
    // 3.5.30 未改收缩路径任何表达式——歌词盒宽/列宽停靠端点在收缩各帧与 3.5.29 旧值相等。
    // 控制栏旧路径（容器居中起点 + 逐帧 fullOffset）本就是收缩路径的唯一实现，
    // queueControlBarDockEndpointsOrNull 删除只移除了「展开钉宽帧」的旁路，收缩帧不变
    @Test
    fun `immersive collapse path stays dp-identical to the 3_5_28 legacy path for both dock sides`() {
        val screenW = 1920.dp
        val dockedW = 448.dp
        val sidebar = 440.dp
        val fullscreenLayoutWidth = 1920.dp
        val fullCover = 300.dp
        val dockedCover = 260.dp
        val dockedRect = queueDockedCoverRect(dockedW, dockedCover, 88.dp)
        for (panelAtStart in listOf(true, false)) {
            val fullRect = queueFullscreenCoverRect(
                isPortrait = false, panelAtStart = panelAtStart,
                fullLayoutWidth = fullscreenLayoutWidth, fullCoverSize = fullCover,
                fullCoverTop = 390.dp, coverLeftInset = 68.dp
            )
            for (step in 0..20) {
                val t = step / 20f
                // 收缩全程非钉宽：歌词盒宽左停靠恒走旧表达式、右停靠恒走 3.5.28 冻结端点插值（前后一致）
                val sidePadding = lerpDp(10.dp, 16.dp, ((screenW - 560.dp) / 80.dp).coerceIn(0f, 1f))
                val fullLyricsStartRel = if (panelAtStart) {
                    68.dp + fullRect.size + 28.dp
                } else {
                    sidePadding
                }
                val layoutLeft = queueImmersiveLayoutLeft(
                    isPortrait = false,
                    liveMaxWidth = screenW, dockedLayoutWidth = dockedW, dockedColumnWidth = dockedW,
                    fullscreenLayoutWidth = fullscreenLayoutWidth, sidebarWidth = sidebar, dockT = t
                )
                val lyricsBoxStart = layoutLeft + lerpDp(sidePadding, fullLyricsStartRel, t)
                val legacyWidth = layoutLeft + screenW - lyricsBoxStart - sidePadding
                val expectedWidth = if (panelAtStart) {
                    legacyWidth
                } else {
                    lerpDp(428.dp, 1508.dp, t).coerceAtLeast(1.dp)
                }
                assertEquals(
                    "panelAtStart=$panelAtStart t=$t lyrics box",
                    expectedWidth.value,
                    queueImmersiveLyricsBoxWidth(
                        isPortrait = false, panelAtStart = panelAtStart,
                        dockT = t,
                        legacyWidth = legacyWidth,
                        dockedEndBoxWidth = 428.dp,
                        fullEndBoxWidth = 1508.dp
                    ).value,
                    1e-4f
                )
                // 收缩全程封面矩形插值不变（冻结端点共享，回归锁定）
                val coverRect = queueCoverRectAt(dockedRect, fullRect, t)
                assertEquals(
                    "panelAtStart=$panelAtStart t=$t cover left",
                    (dockedRect.left + (fullRect.left - dockedRect.left) * t).value,
                    coverRect.left.value,
                    1e-4f
                )
            }
        }
        // 歌词列宽停靠端点：冻结值与实时旧值在停靠静止态逐 dp 相等（写入 stableImmersiveWidthState
        // 只发生在 settled 帧，故收缩路径写入值不变）
        val sideLayoutW = queueLayoutWidth(false, dockedW, sidebar, 0f)
        val sideWideProgress = ((sideLayoutW - 560.dp) / 80.dp).coerceIn(0f, 1f)
        val frozenDocked = (sideLayoutW - lerpDp(10.dp, 16.dp, sideWideProgress) * 2).coerceAtLeast(1.dp)
        val liveDocked = (dockedW - lerpDp(10.dp, 16.dp, 0f) * 2).coerceAtLeast(1.dp)
        assertEquals(liveDocked, frozenDocked)
        assertEquals(428.dp, frozenDocked)
    }
}

// 展开路径逐帧采样帧（3.5.30 同源对照用）
private data class QueueExpandFrame(
    val dockT: Float,
    val containerWidth: Dp,
    val coverLeft: Dp,
    val coverTop: Dp,
    val coverSize: Dp,
    val lyricsBoxStart: Dp,
    val lyricsBoxWidth: Dp,
    val sidePadding: Dp,
    val coverGap: Dp,
    val coverLeftInset: Dp,
    val sideFontFitWidth: Dp,
    val barCenter: Dp
)
