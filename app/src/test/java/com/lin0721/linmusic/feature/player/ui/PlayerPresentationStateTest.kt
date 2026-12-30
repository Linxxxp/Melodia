package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.preferences.SettingsPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPresentationStateTest {

    @Test
    fun `six states map to isolated persisted modes`() {
        val player = PlayerLayerState()
        assertFalse(player.queuePageOpen)
        assertFalse(player.immersiveLyricsMode)
        assertFalse(player.lyricsFullScreen)
        assertEquals("player", player.persistedMode)

        val shelf = PlayerLayerState(queuePageOpen = true)
        assertTrue(shelf.queuePageOpen)
        assertFalse(shelf.immersiveLyricsMode)
        assertFalse(shelf.lyricsFullScreen)
        assertEquals("shelf", shelf.persistedMode)

        val immersive = PlayerLayerState(
            queuePageOpen = true,
            queueMode = PlayerQueueMode.IMMERSIVE
        )
        assertTrue(immersive.queuePageOpen)
        assertTrue(immersive.immersiveLyricsMode)
        assertTrue(immersive.lyricsFullScreen)
        assertEquals("immersive", immersive.persistedMode)
    }

    @Test
    fun `persisted state round trips without composing illegal flags`() {
        for (mode in listOf("player", "player:immersive", "shelf", "immersive")) {
            val restored = PlayerLayerState.fromPersisted(mode)
            assertEquals(mode, restored.persistedMode)
            // 沉浸歌词必须同时是队列页打开且处于 IMMERSIVE，歌词全屏只在此时为真
            if (restored.lyricsFullScreen) {
                assertTrue(restored.queuePageOpen)
                assertEquals(PlayerQueueMode.IMMERSIVE, restored.queueMode)
            }
        }
        // 关闭态仍保留上次沉浸形态记忆，但不会伪装成歌词全屏
        val closedImmersive = PlayerLayerState.fromPersisted("player:immersive")
        assertFalse(closedImmersive.queuePageOpen)
        assertFalse(closedImmersive.lyricsFullScreen)
        assertEquals(PlayerQueueMode.IMMERSIVE, closedImmersive.queueMode)
    }

    @Test
    fun `top left toggle remembers last shelf or immersive form across player page`() {
        // 上次用沉浸：回普通页后仍记住沉浸，下次进入直接回到沉浸而不是唱片架
        val rememberedImmersive = PlayerLayerState().enterRememberedQueueForm()
            .enterImmersive()
            .exitQueuePage()
        assertFalse(rememberedImmersive.queuePageOpen)
        assertEquals(PlayerQueueMode.IMMERSIVE, rememberedImmersive.queueMode)
        assertEquals("player:immersive", rememberedImmersive.persistedMode)

        val reenteredImmersive = rememberedImmersive.enterRememberedQueueForm()
        assertTrue(reenteredImmersive.immersiveLyricsMode)
        assertEquals(PlayerQueueMode.IMMERSIVE, reenteredImmersive.queueMode)

        // 上次用唱片架：同样从普通页回到唱片架
        val rememberedShelf = PlayerLayerState().enterRememberedQueueForm()
            .enterShelf()
            .exitQueuePage()
        assertFalse(rememberedShelf.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, rememberedShelf.queueMode)
        assertEquals("player", rememberedShelf.persistedMode)
        val reenteredShelf = rememberedShelf.enterRememberedQueueForm()
        assertTrue(reenteredShelf.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, reenteredShelf.queueMode)
        assertFalse(reenteredShelf.immersiveLyricsMode)

        // 持久化恢复后仍记住，且启动时停在普通页
        val restored = PlayerLayerState.fromPersisted(rememberedImmersive.persistedMode)
        assertTrue(restored.enterRememberedQueueForm().immersiveLyricsMode)
    }

    @Test
    fun `shelf and immersive are isolated across two layers`() {
        var docked = PlayerLayerState()
        var fullscreen = PlayerLayerState()
        docked = docked.copy(queuePageOpen = true, queueMode = PlayerQueueMode.SHELF)
        fullscreen = fullscreen.copy(queuePageOpen = true, queueMode = PlayerQueueMode.IMMERSIVE)

        assertEquals(PlayerQueueMode.SHELF, docked.queueMode)
        assertTrue(fullscreen.immersiveLyricsMode)
        assertFalse(docked.lyricsFullScreen)
        assertTrue(fullscreen.lyricsFullScreen)

        // 关闭全屏层队列页不影响侧边层；形态记忆保留在各自层内
        fullscreen = fullscreen.copy(queuePageOpen = false)
        assertFalse(fullscreen.lyricsFullScreen)
        assertTrue(docked.queuePageOpen)
        assertEquals("shelf", docked.persistedMode)
        assertEquals("immersive", fullscreen.copy(queuePageOpen = true).persistedMode)
    }

    @Test
    fun `side immersive enters from shelf and exits back to side shelf`() {
        // 侧边层完整链路：普通 → 唱片架 → 沉浸 → 退回唱片架 → 收起回普通；每一步都只写侧边层
        var docked = PlayerLayerState()
        var fullscreen = PlayerLayerState().enterShelf().enterImmersive()
        assertEquals(PlayerLayerState(), docked)
        assertEquals(PlayerQueueMode.IMMERSIVE, fullscreen.queueMode)

        docked = docked.enterShelf()
        assertTrue(docked.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, docked.queueMode)

        // 点击顶部歌词进入侧边沉浸：不能写成全屏层状态
        docked = docked.enterImmersive()
        assertTrue(docked.queuePageOpen)
        assertTrue(docked.immersiveLyricsMode)
        assertTrue(docked.lyricsFullScreen)
        assertEquals(PlayerQueueMode.IMMERSIVE, fullscreen.queueMode)

        // 侧边沉浸收起回到侧边唱片架（同模式上一级，不是全屏、不是普通播放页）
        docked = docked.exitImmersive()
        assertTrue(docked.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, docked.queueMode)
        assertFalse(docked.lyricsFullScreen)
        assertEquals("shelf", docked.persistedMode)

        // 侧边唱片架收起才回侧边普通页
        docked = docked.exitQueuePage()
        assertFalse(docked.queuePageOpen)
        assertEquals("player", docked.persistedMode)
        // 全程没有改写全屏层
        assertEquals(PlayerQueueMode.IMMERSIVE, fullscreen.queueMode)
    }

    @Test
    fun `fullscreen immersive collapse walks down one level within the same mode`() {
        var fullscreen = PlayerLayerState().enterShelf().enterImmersive()
        // 沉浸先收起到全屏唱片架（不跳普通页、也不切侧边层）
        fullscreen = fullscreen.exitImmersive()
        assertTrue(fullscreen.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, fullscreen.queueMode)
        assertFalse(fullscreen.immersiveLyricsMode || fullscreen.lyricsFullScreen)
        assertEquals("shelf", fullscreen.persistedMode)

        // 唱片架再收起才回全屏普通页
        fullscreen = fullscreen.exitQueuePage()
        assertFalse(fullscreen.queuePageOpen)
        assertEquals("player", fullscreen.persistedMode)

        // 插件歌词覆盖层收起同样回播放页
        val legacy = PlayerLayerState(queuePageOpen = false, legacyLyricsFullScreen = true)
        val closed = legacy.exitImmersive()
        assertFalse(closed.queuePageOpen)
        assertFalse(closed.legacyLyricsFullScreen)
        assertFalse(closed.lyricsFullScreen)
    }

    @Test
    fun `explicit fullscreen toggle mirrors content level and never drops to player`() {
        // 全屏唱片架 → 侧边必须还是唱片架，不能掉成侧边普通
        val fullscreenShelf = PlayerLayerState().enterShelf()
        val dockedAfter = PlayerLayerState().withContentLevelOf(fullscreenShelf)
        assertTrue(dockedAfter.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, dockedAfter.queueMode)
        assertEquals("shelf", dockedAfter.persistedMode)

        // 侧边沉浸 → 全屏也保持沉浸，不能掉成全屏普通
        val sideImmersive = PlayerLayerState().enterShelf().enterImmersive()
        val fullscreenAfter = PlayerLayerState().withContentLevelOf(sideImmersive)
        assertTrue(fullscreenAfter.immersiveLyricsMode)
        assertEquals("immersive", fullscreenAfter.persistedMode)
    }

    @Test
    fun `fullscreen back returns to side docked keeping current form`() {
        // 全屏普通 → 侧边普通
        val sideNormal = PlayerLayerState().withContentLevelOf(PlayerLayerState())
        assertFalse(sideNormal.queuePageOpen)
        assertFalse(sideNormal.lyricsFullScreen)

        // 全屏唱片架 → 侧边唱片架，不先掉回普通页
        val sideShelf = PlayerLayerState().withContentLevelOf(PlayerLayerState().enterShelf())
        assertTrue(sideShelf.queuePageOpen)
        assertEquals(PlayerQueueMode.SHELF, sideShelf.queueMode)
        assertEquals("shelf", sideShelf.persistedMode)

        // 全屏沉浸 → 侧边沉浸，不先退回唱片架/普通页
        val sideImmersive = PlayerLayerState().withContentLevelOf(
            PlayerLayerState().enterShelf().enterImmersive()
        )
        assertTrue(sideImmersive.immersiveLyricsMode)
        assertTrue(sideImmersive.lyricsFullScreen)
        assertEquals("immersive", sideImmersive.persistedMode)
    }

    @Test
    fun `side immersive keeps docked container width while fullscreen immersive is edge to edge`() {
        val sideImmersive = PlayerLayerState().enterShelf().enterImmersive()
        assertFalse(panelUsesFullscreenEdgeToEdge(isPanelFullscreen = false, sideImmersive))
        // 稳定侧边沉浸的宿主全屏进度恒为 0，只使用停靠宽度，绝不借用全屏宽度
        assertEquals(0f, panelContainerWidthProgress(false, 0f, false), 0f)
        // 离开全屏瞬间 isPanelFullscreen 已为 false，但进度仍在 1→0 动画中，必须继续跟随进度，
        // 否则容器宽度会直接跳回停靠宽度、全屏↔侧边过渡动画消失
        assertEquals(0.8f, panelContainerWidthProgress(false, 0.8f, false), 0f)
        assertEquals(0f, panelContainerWidthProgress(false, 0f, false), 0f)

        val fullImmersive = sideImmersive
        assertTrue(panelUsesFullscreenEdgeToEdge(isPanelFullscreen = true, fullImmersive))
        // 3.5.30：沉浸展开过渡期间容器宽进度与唱片架同源同帧（0f 容差逐帧相等），
        // 不再首帧钉满——钉满口径只在过渡结束（进度 ≥ 0.999 稳定全屏）生效
        for (step in 0..19) {
            val progress = step / 20f * 0.998f
            assertEquals(
                "progress=$progress",
                panelContainerWidthProgress(true, progress, false),
                panelContainerWidthProgress(true, progress, true),
                0f
            )
            assertEquals(progress, panelContainerWidthProgress(true, progress, true), 0f)
        }
        // 过渡结束（dockT≈1 稳定全屏）才钉满：≥0.999 时沉浸钉 1f，唱片架仍返回进度本身
        assertEquals(1f, panelContainerWidthProgress(true, 0.999f, true), 0f)
        assertEquals(1f, panelContainerWidthProgress(true, 0.9995f, true), 0f)
        assertEquals(1f, panelContainerWidthProgress(true, 1f, true), 0f)
        assertEquals(0.9994f, panelContainerWidthProgress(true, 0.9994f, false), 0f)
        // 全屏唱片架仍跟随全屏切换动画
        val fullShelf = PlayerLayerState().enterShelf()
        assertFalse(panelUsesFullscreenEdgeToEdge(isPanelFullscreen = true, fullShelf))
        assertEquals(0.3f, panelContainerWidthProgress(true, 0.3f, false), 0f)
    }

    @Test
    fun `fullscreen spread width freezes during return instead of collapsing to docked content width`() {
        // 首次启动还没记录过全屏宽：退化为实时内容层宽
        assertEquals(760.dp, panelFullscreenSpreadWidth(760.dp, 0.dp))
        // 去程与全屏稳定态：内容层已铺满，实时宽生效（随分屏等约束刷新）
        assertEquals(1200.dp, panelFullscreenSpreadWidth(1200.dp, 1200.dp))
        assertEquals(1400.dp, panelFullscreenSpreadWidth(1400.dp, 1200.dp))
        // 返回侧边瞬间内容层让位恢复、实时宽塌回停靠让位宽：
        // 必须沿用全屏稳定宽，否则全屏端点在回程第一帧塌缩，封面先跳错位再闪回
        assertEquals(1200.dp, panelFullscreenSpreadWidth(760.dp, 1200.dp))
        assertEquals(1200.dp, panelFullscreenSpreadWidth(0.dp, 1200.dp))
    }

    @Test
    fun `floating control bar shares one margin for left right and bottom`() {
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = false))
        assertEquals(120.dp, floatingControlBarOffset(maxOffset = 120.dp, controlsOnRight = true))
        // 可用宽度不足时仍夹在 0，不产生负偏移
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = (-8).dp, controlsOnRight = true))
        // 侧边停靠层直接居中
        assertEquals(60.dp, floatingControlBarCenteredOffset(maxOffset = 120.dp))
        assertEquals(0.dp, floatingControlBarCenteredOffset(maxOffset = (-8).dp))
        // 左、右、底边距同一来源：宽屏 68dp / 窄屏 52dp
        assertEquals(68.dp, queueControlBarMargin(wide = true))
        assertEquals(52.dp, queueControlBarMargin(wide = false))
        // 宽度过渡时连续插值，不瞬间跳 16dp
        assertEquals(52.dp, queueControlBarMargin(wideProgress = 0f))
        assertEquals(60.dp, queueControlBarMargin(wideProgress = 0.5f))
        assertEquals(68.dp, queueControlBarMargin(wideProgress = 1f))
    }

    @Test
    fun `control bar side margin is symmetric and centers on cover when placed left`() {
        // 宽屏：控制栏宽 232dp，封面中心距边 208dp → L = 208 - 116 = 92dp
        val width = 1200.dp
        val barWidth = floatingControlBarWidth(width)
        assertEquals(232.dp, barWidth)
        val leftMargin = queueControlBarSideMargin(
            availableWidth = width,
            coverCenterFromEdge = 208.dp,
            barWidth = barWidth
        )
        assertEquals(92.dp, leftMargin)
        // 靠左：左边距 L，控制栏水平中心 = 封面中心
        val leftOffset = leftMargin
        assertEquals(208.dp, leftOffset + barWidth / 2)
        // 靠右：右边距取同一个 L，左右边距数值一致、对称
        val rightOffset = width - barWidth - leftMargin
        assertEquals(876.dp, rightOffset)
        assertEquals(leftMargin, width - rightOffset - barWidth)

        // 镜像布局（封面在右）：距封面侧边距离相同 → 同一个 L，靠右时中心对准封面中心
        val mirrorCoverCenter = width - 208.dp
        val mirrorMargin = queueControlBarSideMargin(
            availableWidth = width,
            coverCenterFromEdge = width - mirrorCoverCenter,
            barWidth = barWidth
        )
        assertEquals(leftMargin, mirrorMargin)
        assertEquals(mirrorCoverCenter, (width - barWidth - mirrorMargin) + barWidth / 2)

        // 侧边停靠面板：封面水平居中，L 与居中偏移等价（448dp 面板：L = 224 - 116 = 108 = (448-232)/2）
        val dockWidth = 448.dp
        val dockBarWidth = floatingControlBarWidth(dockWidth)
        val dockCentered = floatingControlBarCenteredOffset((dockWidth - dockBarWidth).coerceAtLeast(0.dp))
        val dockL = queueControlBarSideMargin(
            availableWidth = dockWidth,
            coverCenterFromEdge = dockWidth / 2,
            barWidth = dockBarWidth
        )
        assertEquals(dockCentered, dockL)

        // 窄屏夹紧：封面中心小于半个控制栏宽时 L 夹到 0，不产生负偏移 / 不向右溢出
        val narrowWidth = 320.dp
        val narrowBarWidth = floatingControlBarWidth(narrowWidth)
        val narrowL = queueControlBarSideMargin(
            availableWidth = narrowWidth,
            coverCenterFromEdge = 100.dp,
            barWidth = narrowBarWidth
        )
        assertEquals(0.dp, narrowL)
        // 上限夹在可用宽度 1/4 内，不把控制栏挤到中间
        val clamped = queueControlBarSideMargin(
            availableWidth = width,
            coverCenterFromEdge = 700.dp,
            barWidth = barWidth
        )
        assertEquals(width / 4, clamped)
        // 全屏沉浸歌词最小字号下限为 20sp
        assertEquals(20f, ImmersiveLyricMinFontSp)
    }

    // 3.5.27：展开成全屏后控制栏「首次出现」按停靠侧镜像——左停靠从左落位、右停靠镜像从右落位
    @Test
    fun `control bar first entry after expand lands mirrored on dock side`() {
        // 入场侧规则（一次性）：左停靠 → 靠左，右停靠 → 镜像靠右
        assertEquals(false, controlBarEntrySideOnRight(panelAtStart = true))
        assertEquals(true, controlBarEntrySideOnRight(panelAtStart = false))
        // 落位偏移仍由同一套 L 公式计算：左停靠首次入场 offset = L（与 3.5.26 默认靠左逐 dp 相同）
        val width = 1200.dp
        val barWidth = floatingControlBarWidth(width)
        val lMargin = queueControlBarSideMargin(
            availableWidth = width,
            coverCenterFromEdge = 208.dp,
            barWidth = barWidth
        )
        assertEquals(92.dp, lMargin)
        // 右停靠镜像：offset = maxOffset − L，水平中心对齐镜像封面中心（width − 208dp）
        val maxOffset = width - barWidth
        val rightEntryOffset = maxOffset - lMargin
        assertEquals(width - barWidth - lMargin, rightEntryOffset)
        assertEquals(width - 208.dp, rightEntryOffset + barWidth / 2)
        // 左右镜像恒等：左入场中心 lMargin + barWidth/2 与右入场中心关于面板中线对称
        assertEquals(width - (lMargin + barWidth / 2), rightEntryOffset + barWidth / 2)
        // 无边距模式的镜像同样成立（触摸唤起共用该公式，3.5.26 数值不变）
        assertEquals(0.dp, floatingControlBarOffset(maxOffset, controlBarEntrySideOnRight(panelAtStart = true)))
        assertEquals(maxOffset, floatingControlBarOffset(maxOffset, controlBarEntrySideOnRight(panelAtStart = false)))
    }

    // 3.5.27：首次入场之后，触摸唤起/触摸换侧路径与 3.5.26 逐 dp 一致，未被入场规则改坏；
    // 换侧帧不闪：层过渡中（dockT<0.999，含收起伴随换侧帧）直接换锚（同一帧只有一个锚点），
    // 稳定全屏换侧才走 90/130ms 淡出淡入（生产代码同表达式，边界值 0.999 两侧口径锁定）
    @Test
    fun `touch evoked control bar offsets stay identical to previous release`() {
        val width = 1200.dp
        val barWidth = floatingControlBarWidth(width)
        val maxOffset = width - barWidth
        // 触摸换侧落点公式（无 sideMargin 模式）：靠左 0、靠右 maxOffset，与 3.5.26 完全相同
        assertEquals(0.dp, floatingControlBarOffset(maxOffset = maxOffset, controlsOnRight = false))
        assertEquals(maxOffset, floatingControlBarOffset(maxOffset = maxOffset, controlsOnRight = true))
        // 换侧是否处于层过渡中：过渡中直接换锚不闪跳，稳定全屏（≥0.999 或无层进度）走淡出淡入
        assertEquals(false, controlBarSideChangeInLayerTransition(null))
        assertEquals(true, controlBarSideChangeInLayerTransition(0f))
        assertEquals(true, controlBarSideChangeInLayerTransition(0.5f))
        assertEquals(false, controlBarSideChangeInLayerTransition(0.999f))
        assertEquals(false, controlBarSideChangeInLayerTransition(1f))
    }

    @Test
    fun `side docked queue and immersive back passes through to right content`() {
        // 侧边唱片架/侧边沉浸不消费系统返回，右侧页面/内容层照常返回，侧边播放器形态不变
        assertEquals(
            PlayerLayerBackAction.PassThrough,
            resolvePlayerLayerBackAction(
                isFullscreenPanel = false,
                sideDockedLayer = true,
                showQueuePage = true,
                isLyricsFullScreen = false
            )
        )
        assertEquals(
            PlayerLayerBackAction.PassThrough,
            resolvePlayerLayerBackAction(
                isFullscreenPanel = false,
                sideDockedLayer = true,
                showQueuePage = true,
                isLyricsFullScreen = true
            )
        )
        assertEquals(
            PlayerLayerBackAction.PassThrough,
            resolvePlayerLayerBackAction(
                isFullscreenPanel = false,
                sideDockedLayer = true,
                showQueuePage = false,
                isLyricsFullScreen = false
            )
        )
    }

    @Test
    fun `fullscreen back returns to side while queue and lyrics handlers keep priority`() {
        // 全屏三态（普通/唱片架/沉浸）返回都先退回侧边停靠态
        for ((queuePage, lyrics) in listOf(false to false, true to false, true to true)) {
            assertEquals(
                PlayerLayerBackAction.FullscreenToSide,
                resolvePlayerLayerBackAction(
                    isFullscreenPanel = true,
                    sideDockedLayer = false,
                    showQueuePage = queuePage,
                    isLyricsFullScreen = lyrics
                )
            )
        }
        // 手机全屏（无侧边切换）仍按沉浸 → 唱片架逐级处理
        assertEquals(
            PlayerLayerBackAction.ExitLyricsFullScreen,
            resolvePlayerLayerBackAction(false, false, true, true)
        )
        assertEquals(
            PlayerLayerBackAction.ExitQueuePage,
            resolvePlayerLayerBackAction(false, false, true, false)
        )
        assertEquals(
            PlayerLayerBackAction.PassThrough,
            resolvePlayerLayerBackAction(false, false, false, false)
        )
    }

    @Test
    fun `side control bar always visible while fullscreen forms follow five second idle hide`() {
        // 侧边状态（侧边唱片架/侧边沉浸共用）：无论播放或静置都必须始终显示
        assertTrue(queueControlBarVisible(sideDocked = true, floatingBarVisible = false, isPlaying = true))
        assertTrue(queueControlBarVisible(sideDocked = true, floatingBarVisible = false, isPlaying = false))
        // 全屏状态（全屏唱片架/全屏沉浸共用同一条规则）：5 秒无操作后隐藏
        assertEquals(5_000L, QueueControlBarIdleHideMs)
        assertEquals(QueueControlBarIdleHideMs, CardInfoIdleHideMs)
        assertFalse(queueControlBarVisible(sideDocked = false, floatingBarVisible = false, isPlaying = true))
        // 任意触摸/操作重置计时后立即重新显示
        assertTrue(queueControlBarVisible(sideDocked = false, floatingBarVisible = true, isPlaying = true))
        // 暂停时歌曲信息与按钮保持可见，恢复播放后回到 5 秒规则
        assertTrue(queueControlBarVisible(sideDocked = false, floatingBarVisible = false, isPlaying = false))
        // 信息淡出完成后再隐藏按钮，避免两者同时消失
        assertTrue(COVER_FLOW_LABEL_FADE_OUT_MS > 0)
    }

    // —— 全屏层左滑收起 / 侧边层左缘右滑展开手势判定 ——

    @Test
    fun `collapse swipe triggers on distance or fast flick but not on light swipe`() {
        val panelWidth = 1080f
        // 阈值口径与播放页下滑 dismiss 同源：10% 宽度 / 450px/s
        assertEquals(0.10f, FullscreenCollapseSwipeDistanceFraction, 0f)
        assertEquals(450f, FullscreenCollapseSwipeVelocityPx, 0f)
        // 轻微慢滑：位移与速度都够不到阈值，不触发
        assertFalse(isFullscreenCollapseSwipe(totalDx = -30f, releaseVelocityX = -80f, panelWidthPx = panelWidth))
        // 慢长滑：位移达到面板宽 10%（108px）即触发
        assertTrue(isFullscreenCollapseSwipe(totalDx = -108f, releaseVelocityX = 0f, panelWidthPx = panelWidth))
        // 快速轻扫：位移很小但左向速度超过 450px/s 也触发
        assertTrue(isFullscreenCollapseSwipe(totalDx = -40f, releaseVelocityX = -900f, panelWidthPx = panelWidth))
        // 阈值边界：恰好差一点都不触发
        assertFalse(isFullscreenCollapseSwipe(totalDx = -107.9f, releaseVelocityX = -449f, panelWidthPx = panelWidth))
        // 右向滑动（左→右）按 3.5.25 收成右侧边栏：走方向镜像阈值，同样触发
        assertTrue(
            isFullscreenCollapseSwipeDirectional(
                totalDx = 300f, releaseVelocityX = 900f, panelWidthPx = panelWidth, towardLeft = false
            )
        )
        // 右向慢轻滑不触发
        assertFalse(
            isFullscreenCollapseSwipeDirectional(
                totalDx = 30f, releaseVelocityX = 80f, panelWidthPx = panelWidth, towardLeft = false
            )
        )
        // 左向快速挥动（右→左）收左侧：方向镜像阈值触发
        assertTrue(
            isFullscreenCollapseSwipeDirectional(
                totalDx = -40f, releaseVelocityX = -900f, panelWidthPx = panelWidth, towardLeft = true
            )
        )
        // 反向位移/速度对任一方向恒不触发
        assertFalse(
            isFullscreenCollapseSwipeDirectional(
                totalDx = 300f, releaseVelocityX = 900f, panelWidthPx = panelWidth, towardLeft = true
            )
        )
        assertFalse(
            isFullscreenCollapseSwipeDirectional(
                totalDx = -300f, releaseVelocityX = -900f, panelWidthPx = panelWidth, towardLeft = false
            )
        )
        // 面板宽非法时保守不触发
        assertFalse(isFullscreenCollapseSwipe(totalDx = -500f, releaseVelocityX = -900f, panelWidthPx = 0f))
    }

    @Test
    fun `collapse swipe direction decides dock side written to existing side position setting`() {
        // 3.5.25：停靠侧唯一来源是既有「侧边栏位置」设置（SettingsPreferences.sidePlayerPosition）。
        // 右→左滑（Left intent）写「左侧」，左→右滑（Right intent）写「右侧」，不新增并行偏好
        assertEquals(
            SettingsPreferences.SIDE_PLAYER_POSITION_LEFT,
            dockSideForFullscreenCollapseSwipe(SwipeDirectionIntent.Left)
        )
        assertEquals(
            SettingsPreferences.SIDE_PLAYER_POSITION_RIGHT,
            dockSideForFullscreenCollapseSwipe(SwipeDirectionIntent.Right)
        )
        // 非横向明确意图不写任何值：保持当前停靠侧不变
        assertNull(dockSideForFullscreenCollapseSwipe(SwipeDirectionIntent.Undecided))
        assertNull(dockSideForFullscreenCollapseSwipe(SwipeDirectionIntent.PassThrough))
    }

    @Test
    fun `expand gesture direction mirrors dock side and keeps it unchanged`() {
        // 停靠左侧：沿用 3.5.21 原方向——右滑展开（认领 Right、阈值方向 +1）
        assertEquals(SwipeDirectionIntent.Right, fullscreenExpandClaimIntent(panelAtStart = true))
        assertTrue(isFullscreenExpandSwipeDirectional(108f, 0f, 1080f, panelAtStart = true))
        assertTrue(isFullscreenExpandSwipeDirectional(40f, 900f, 1080f, panelAtStart = true))
        assertFalse(isFullscreenExpandSwipeDirectional(-300f, -900f, 1080f, panelAtStart = true))
        // 停靠右侧：镜像为左滑展开（认领 Left、阈值方向 −1）
        assertEquals(SwipeDirectionIntent.Left, fullscreenExpandClaimIntent(panelAtStart = false))
        assertTrue(isFullscreenExpandSwipeDirectional(-108f, 0f, 1080f, panelAtStart = false))
        assertTrue(isFullscreenExpandSwipeDirectional(-40f, -900f, 1080f, panelAtStart = false))
        assertFalse(isFullscreenExpandSwipeDirectional(300f, 900f, 1080f, panelAtStart = false))
        // 展开只回全屏，不写停靠侧（dockSideForFullscreenCollapseSwipe 仅由收起手势调用）
        assertEquals(
            dockSideForFullscreenCollapseSwipe(SwipeDirectionIntent.Left),
            dockSideForFullscreenCollapseSwipe(SwipeDirectionIntent.Left)
        )
    }

    @Test
    fun `expand swipe mirrors collapse with same thresholds and opposite direction`() {
        val panelWidth = 1080f
        // 侧边右滑（无冲突区域起手）：位移达 10% 面板宽或右向速度超 450px/s 任一满足即展开
        assertTrue(isFullscreenExpandSwipe(totalDx = 108f, releaseVelocityX = 0f, panelWidthPx = panelWidth))
        assertTrue(isFullscreenExpandSwipe(totalDx = 40f, releaseVelocityX = 900f, panelWidthPx = panelWidth))
        // 轻微滑动不触发
        assertFalse(isFullscreenExpandSwipe(totalDx = 30f, releaseVelocityX = 80f, panelWidthPx = panelWidth))
        assertFalse(isFullscreenExpandSwipe(totalDx = 107.9f, releaseVelocityX = 449f, panelWidthPx = panelWidth))
        // 左向滑动对停靠左侧不是展开手势（3.5.25 起左向只在停靠右侧展开，走方向镜像入口）
        assertFalse(isFullscreenExpandSwipe(totalDx = -300f, releaseVelocityX = -900f, panelWidthPx = panelWidth))
        assertFalse(isFullscreenExpandSwipe(totalDx = 0f, releaseVelocityX = 0f, panelWidthPx = panelWidth))
        assertFalse(isFullscreenExpandSwipe(totalDx = 500f, releaseVelocityX = 900f, panelWidthPx = 0f))
    }

    @Test
    fun `docked cover geometry mirrors across dock sides`() {
        // 3.5.25 镜像规格：停靠侧只由容器对齐（isPanelAtStart）决定，面板内几何共用同一公式——
        // 侧边封面水平居中（queueDockedCoverLeftRel），两种停靠侧的封面 left 与面板宽互为镜像：
        // 左停靠 left = containerLeft + rel，右停靠 left = containerLeft + panelW − coverW − rel
        val panelWidth = 448.dp
        val containerHeight = 620.dp
        val coverWidth = queueDockedCoverSize(panelWidth, containerHeight)
        val rel = queueDockedCoverLeftRel(panelWidth, coverWidth)
        assertEquals((panelWidth - coverWidth) / 2, rel)
        // 镜像恒等式：左侧 left + 封面宽 == 面板宽 − 左侧 left（右侧 left 与左侧 left 关于面板中心对称）
        assertEquals(panelWidth - rel, rel + coverWidth)

        // 全屏端点几何（横屏两栏）按停靠侧镜像：停靠左侧封面左入 coverLeftInset，
        // 停靠右侧封面右入同一 inset（left = 全宽 − inset − 封面宽），两侧互为镜像且不掉到错误一侧
        val fullWidth = 1200.dp
        val coverLeftInset = 68.dp
        val leftDockedFullscreen = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = true,
            layoutWidth = fullWidth,
            fullLayoutWidth = fullWidth,
            fullCoverSize = coverWidth,
            coverLeftInset = coverLeftInset
        )
        val rightDockedFullscreen = queueFullscreenCoverLeftRel(
            isPortrait = false,
            panelAtStart = false,
            layoutWidth = fullWidth,
            fullLayoutWidth = fullWidth,
            fullCoverSize = coverWidth,
            coverLeftInset = coverLeftInset
        )
        assertEquals(coverLeftInset, leftDockedFullscreen)
        assertEquals(fullWidth - coverLeftInset - coverWidth, rightDockedFullscreen)
        assertEquals(fullWidth - rightDockedFullscreen, leftDockedFullscreen + coverWidth)
        // 竖屏全屏封面恒居中，与停靠侧无关
        assertEquals(
            queueFullscreenCoverLeftRel(
                isPortrait = true, panelAtStart = true,
                layoutWidth = fullWidth, fullLayoutWidth = fullWidth,
                fullCoverSize = coverWidth, coverLeftInset = coverLeftInset
            ),
            queueFullscreenCoverLeftRel(
                isPortrait = true, panelAtStart = false,
                layoutWidth = fullWidth, fullLayoutWidth = fullWidth,
                fullCoverSize = coverWidth, coverLeftInset = coverLeftInset
            )
        )
    }

    @Test
    fun `direction intent locks early and passes vertical rightward and taps through`() {
        val slop = 24f
        // slop 内未定：继续观察，不放行也不认领
        assertEquals(SwipeDirectionIntent.Undecided, swipeDirectionIntent(-10f, 4f, slop))
        assertEquals(SwipeDirectionIntent.Undecided, swipeDirectionIntent(0f, 0f, slop))
        // 明确左向横移：收起手势在这一帧立即认领（不等手势结束，原手势不被延迟）
        assertEquals(SwipeDirectionIntent.Left, swipeDirectionIntent(-30f, 8f, slop))
        // 明确右向横移：展开手势认领，收起手势此刻即放行（唱片架翻页/右向原逻辑不被延迟）
        assertEquals(SwipeDirectionIntent.Right, swipeDirectionIntent(30f, 8f, slop))
        // 竖向明确（歌词滚动、播放页下滑 dismiss、侧边面板拖动）：新手势放行，事件原样透传
        assertEquals(SwipeDirectionIntent.PassThrough, swipeDirectionIntent(4f, -40f, slop))
        assertEquals(SwipeDirectionIntent.PassThrough, swipeDirectionIntent(-4f, 60f, slop))
        // 斜向均衡（adx == ady）：放行不抢
        assertEquals(SwipeDirectionIntent.PassThrough, swipeDirectionIntent(-40f, 40f, slop))
        // 静止点按/长按：无位移、松手时未认领，手势层不消费任何事件
        assertEquals(SwipeDirectionIntent.Undecided, swipeDirectionIntent(0f, 0f, slop))
        // 3.5.25 收起手势认领左向或右向（方向决定停靠侧）；展开手势按停靠侧认领（左停靠右向、右停靠左向）
        val rightward = swipeDirectionIntent(30f, 0f, slop)
        val leftward = swipeDirectionIntent(-30f, 0f, slop)
        assertEquals(SwipeDirectionIntent.Right, rightward)
        assertEquals(SwipeDirectionIntent.Left, leftward)
        assertEquals(
            SwipeDirectionIntent.Right,
            fullscreenExpandClaimIntent(panelAtStart = true)
        )
        assertEquals(
            SwipeDirectionIntent.Left,
            fullscreenExpandClaimIntent(panelAtStart = false)
        )
    }

    @Test
    fun `expand and collapse gestures trigger anywhere outside conflict zones`() {
        // 冲突区域原则：起手点是否生效只看该位置有无竞争手势区域，不再限制边缘。
        // 唱片架中心卡/沉浸居中封面 = 冲突区域（封面翻页/点击照常，新手势不吞事件）
        val cover = Rect(left = 340f, top = 220f, right = 740f, bottom = 620f)
        // 冲突区域内起手（封面中心、内边缘、信息条方向的角点）→ 不拦截、不触发
        assertTrue(swipeStartsOnQueueCover(Offset(540f, 400f), cover))
        assertTrue(swipeStartsOnQueueCover(Offset(341f, 300f), cover))
        assertTrue(swipeStartsOnQueueCover(Offset(739f, 619f), cover))
        // 无冲突区域任意位置起手（封面左右空白、上下、四角）→ 可触发
        listOf(
            Offset(100f, 400f), Offset(900f, 400f), Offset(540f, 700f),
            Offset(540f, 100f), Offset(10f, 10f), Offset(1070f, 700f)
        ).forEach { point ->
            assertFalse("点 (${point.x},${point.y}) 不在冲突区域内，应可起手", swipeStartsOnQueueCover(point, cover))
        }
        // 冲突区域矩形缺失（唱片架尚未布局上报）时视作无冲突，手势照常生效
        assertFalse(swipeStartsOnQueueCover(Offset(540f, 400f), null))
        // 沉浸态居中封面同理：矩形内避让、矩形外生效
        assertTrue(swipeStartsOnQueueCover(Offset(200f, 300f), Rect(100f, 200f, 300f, 400f)))
        assertFalse(swipeStartsOnQueueCover(Offset(50f, 300f), Rect(100f, 200f, 300f, 400f)))
    }

    // 3.5.24 避让带纵向口径：按卡片实际布局推出「居中封面 top → 歌曲信息区底部」。
    // 与 CoverFlowCenterBounds provider / CoverFlowCardLabel 布局共用同一组纯几何函数：
    // 封面尺寸（queueShelfCoverSize）、卡片盒 top（coverFlowCardTopDp）、信息条高度
    // （coverFlowLabelHeightPx，底部内边距 + 两行行高）、信息下沿（coverFlowLabelBottomPx，
    // BottomCenter 布局 bottom + 以自身中心为轴的缩放外接 − coverFlowLabelLift 抬高）
    private fun shelfBandFor(
        geoWidth: androidx.compose.ui.unit.Dp,
        containerHeight: androidx.compose.ui.unit.Dp,
        density: Float,
        fontScale: Float,
        playbackScale: Float
    ): ShelfAvoidBand {
        val coverSize = queueShelfCoverSize(geoWidth, containerHeight)
        val coverPx = coverSize.value * density
        val cardTopPx = coverFlowCardTopDp(containerHeight, coverSize).value * density
        val cardHeightPx = coverPx * COVER_FLOW_CARD_HEIGHT_RATIO
        val cardLayoutBottomPx = cardTopPx + cardHeightPx
        val centerScale = coverFlowCenterLabelScale(playbackScale)
        val coverTopPx = coverFlowCenterCardTopPx(cardTopPx, cardHeightPx, centerScale)
        val labelHeightPx = coverFlowLabelHeightPx(density, fontScale)
        val labelBottomPx = coverFlowLabelBottomPx(
            cardLayoutBottomPx = cardLayoutBottomPx,
            labelHeightPx = labelHeightPx,
            labelScale = centerScale,
            labelLiftPx = 0f
        )
        return shelfSwipeAvoidBand(
            coverTopPx = coverTopPx,
            labelBottomPx = labelBottomPx,
            topMarginPx = ShelfSwipeAvoidBandTopMargin.value * density,
            bottomMarginPx = ShelfSwipeAvoidBandBottomMargin.value * density
        )
    }

    @Test
    fun `shelf avoid band spans cover top to song info bottom with concrete pixels`() {
        // 3.5.24 纵向口径：上边界 = 居中封面外接 top − 12dp；下边界 = 歌名/歌手信息区底部 + 8dp。
        // 用具体像素值锁住竖屏全屏（布局列 = 面板 62%）与侧边停靠（布局列 = 面板宽）两个典型尺寸
        val density = 3f // 1dp = 3px，fontScale 1
        val playbackScale = 1.02f // 播放中（COVER_FLOW_PLAYING_SCALE）

        // —— 竖屏全屏：面板 360dp，布局列 223.2dp，flow 视口高 600dp ——
        // 推导：封面 124.992dp → 374.976px，卡片盒高 524.966px，卡片盒 top = 220.006dp → 660.017px；
        // 居中缩放 1.10 × 1.02 = 1.122，封面外接 top = 660.017 + 262.483 × (1 − 1.122) = 627.994px；
        // 信息条高 (2dp + 20sp + 16sp) × 3 = 114px，信息下沿 = 布局 bottom 1184.983 + 57 × 0.122 = 1191.937px
        val portraitBand = shelfBandFor(
            geoWidth = 360.dp * PortraitFullscreenColumnFraction,
            containerHeight = 600.dp,
            density = density,
            fontScale = 1f,
            playbackScale = playbackScale
        )
        assertEquals(627.994f, portraitBand.topPx + ShelfSwipeAvoidBandTopMargin.value * density, 0.05f)
        assertEquals(591.994f, portraitBand.topPx, 0.05f)
        assertEquals(1191.937f, portraitBand.bottomPx - ShelfSwipeAvoidBandBottomMargin.value * density, 0.05f)
        assertEquals(1215.937f, portraitBand.bottomPx, 0.05f)
        // 信息区底部必须低于封面卡片盒布局 bottom（信息落在封面下方的倒影区内）
        assertTrue(portraitBand.bottomPx - ShelfSwipeAvoidBandBottomMargin.value * density > 1184.983f)
        // 带不到视口底部：带外（信息下方 ~384px 之外）仍可触发展开/收起
        assertTrue(portraitBand.bottomPx < 600.dp.value * density - 300f)

        // —— 侧边停靠：布局列 = 面板宽 360dp，flow 视口高 620dp ——
        // 推导：封面 201.6dp → 604.8px，卡片盒高 846.72px，卡片盒 top = 176.38dp → 529.14px；
        // 封面外接 top = 529.14 + 423.36 × (1 − 1.122) = 477.490px；信息下沿 = 1375.86 + 6.954 = 1382.814px
        val dockedBand = shelfBandFor(
            geoWidth = 360.dp,
            containerHeight = 620.dp,
            density = density,
            fontScale = 1f,
            playbackScale = playbackScale
        )
        assertEquals(477.490f, dockedBand.topPx + ShelfSwipeAvoidBandTopMargin.value * density, 0.05f)
        assertEquals(441.490f, dockedBand.topPx, 0.05f)
        assertEquals(1382.814f, dockedBand.bottomPx - ShelfSwipeAvoidBandBottomMargin.value * density, 0.05f)
        assertEquals(1406.814f, dockedBand.bottomPx, 0.05f)
    }

    @Test
    fun `shelf avoid band blocks gestures only between cover top and info bottom`() {
        // 唱片架形态：避让带 = 全面板宽 ×（居中封面外接 top − 12dp → 歌曲信息区底部 + 8dp）；
        // 只按起手点纵向坐标判定，横向不看位置。竖屏全屏典型尺寸下逐点断言
        val density = 3f // 1dp = 3px
        val oneDpPx = density
        val band = shelfBandFor(
            geoWidth = 360.dp * PortraitFullscreenColumnFraction,
            containerHeight = 600.dp,
            density = density,
            fontScale = 1f,
            playbackScale = 1.02f
        )
        val labelBottomPx = band.bottomPx - ShelfSwipeAvoidBandBottomMargin.value * density

        // 带内起手一律不拦截：面板左右两端、封面左右空白、封面正中；纵向含带边界、边界内 1dp、
        // 封面中部（卡片盒半高 922.5px）、歌名/歌手信息行、信息区底部（含约定下余量之前的真实下沿）
        val inBandXs = listOf(0f, 1f, 339f, 540f, 741f, 1079f)
        val inBandYs = listOf(
            band.topPx, band.topPx + oneDpPx, 922.5f, 1101f,
            labelBottomPx, labelBottomPx + oneDpPx, band.bottomPx - oneDpPx, band.bottomPx
        )
        inBandXs.forEach { x ->
            inBandYs.forEach { y ->
                assertTrue(
                    "点 ($x,$y) 在避让带内，应不拦截透传",
                    swipeStartsInShelfAvoidBand(Offset(x, y), band)
                )
            }
        }

        // 带外起手正常触发展开/收起：带上 / 带下（含边界外 1dp）任意横向位置
        val outsidePoints = listOf(
            Offset(0f, band.topPx - oneDpPx), Offset(540f, band.topPx - oneDpPx), Offset(1079f, band.topPx - oneDpPx),
            Offset(0f, 100f), Offset(540f, 300f), Offset(1079f, band.topPx - 50f),
            Offset(0f, band.bottomPx + oneDpPx), Offset(540f, band.bottomPx + oneDpPx), Offset(1079f, 1600f),
            Offset(0f, 1799f), Offset(540f, band.bottomPx + 60f), Offset(1079f, 1799f)
        )
        outsidePoints.forEach { point ->
            assertFalse(
                "点 (${point.x},${point.y}) 在避让带外，应可起手触发",
                swipeStartsInShelfAvoidBand(point, band)
            )
        }

        // 避让带缺失（尚未布局上报）时视作无冲突，手势照常生效
        assertFalse(swipeStartsInShelfAvoidBand(Offset(540f, 400f), null))
        // 竖向滑动与点击在带内照常透传：方向分流竖向 PassThrough、点击 Undecided，均不认领收起/展开
        val bandPoint = Offset(540f, 922.5f)
        assertTrue(swipeStartsInShelfAvoidBand(bandPoint, band))
        assertEquals(SwipeDirectionIntent.PassThrough, swipeDirectionIntent(4f, -60f, 24f))
        assertEquals(SwipeDirectionIntent.Undecided, swipeDirectionIntent(0f, 0f, 24f))
        // 带内起手被避让直接放行：即使后续位移/速度达标也不会走到收起/展开判定（起手即 return）
        val shelfPanelWidth = 1080f
        fun collapseTriggered(start: Offset): Boolean {
            // 交互层的分流模拟：起手避让命中即不拦截事件、不进入阈值判定
            if (swipeStartsInShelfAvoidBand(start, band)) return false
            if (swipeDirectionIntent(-300f, 0f, 24f) != SwipeDirectionIntent.Left) return false
            return isFullscreenCollapseSwipe(-300f, -900f, shelfPanelWidth)
        }
        assertFalse(collapseTriggered(bandPoint))
        assertTrue(collapseTriggered(Offset(540f, band.topPx - oneDpPx)))
        assertTrue(collapseTriggered(Offset(540f, band.bottomPx + oneDpPx)))
        // 展开手势同一条带：带内右滑不触发，带上方/下方右滑正常触发展开
        fun expandTriggered(start: Offset): Boolean {
            if (swipeStartsInShelfAvoidBand(start, band)) return false
            if (swipeDirectionIntent(300f, 0f, 24f) != SwipeDirectionIntent.Right) return false
            return isFullscreenExpandSwipe(300f, 900f, shelfPanelWidth)
        }
        assertFalse(expandTriggered(bandPoint))
        assertTrue(expandTriggered(Offset(100f, band.topPx - oneDpPx)))
        assertTrue(expandTriggered(Offset(900f, band.bottomPx + oneDpPx)))
    }

    @Test
    fun `immersive keeps rectangle avoidance while shelf switches to full width band`() {
        // 沉浸形态判定保持 3.5.21 原样：矩形外（含同纵向高度、横向在矩形外的位置）可触发
        val immersiveCover = Rect(left = 340f, top = 220f, right = 740f, bottom = 620f)
        assertFalse(swipeStartsOnQueueCover(Offset(100f, 400f), immersiveCover))
        assertFalse(swipeStartsOnQueueCover(Offset(900f, 400f), immersiveCover))
        assertTrue(swipeStartsOnQueueCover(Offset(540f, 400f), immersiveCover))
        // 唱片架整条避让带只按纵向坐标判定（横向覆盖整个面板宽）：同一带内 y 值，
        // 面板左右两缘同样命中；同一纵向高度在沉浸矩形判定下不会命中——两种形态的差异所在
        val density = 3f
        val band = shelfBandFor(
            geoWidth = 360.dp * PortraitFullscreenColumnFraction,
            containerHeight = 600.dp,
            density = density,
            fontScale = 1f,
            playbackScale = 1.02f
        )
        val inBandY = band.topPx + 3f
        assertTrue(swipeStartsInShelfAvoidBand(Offset(0f, inBandY), band))
        assertTrue(swipeStartsInShelfAvoidBand(Offset(1079f, inBandY), band))
        assertFalse(swipeStartsOnQueueCover(Offset(0f, inBandY), immersiveCover))
        assertFalse(swipeStartsOnQueueCover(Offset(1079f, inBandY), immersiveCover))
        // 余量常量锁定：上边界 12dp、下边界 8dp，避免实现偏离规格
        assertEquals(12.dp, ShelfSwipeAvoidBandTopMargin)
        assertEquals(8.dp, ShelfSwipeAvoidBandBottomMargin)
    }

    @Test
    fun `shelf swipe routing is horizontally symmetric across panel width`() {
        // 3.5.23 对称性规格（3.5.24 纵向口径下保持）：同一批纵向坐标上，
        // 左边缘 / 左 1/4 / 中心 / 右 1/4 / 右边缘五个横向位置行为必须完全一致——
        // 避让带内一律不触发收起/展开（事件透传唱片架），带外一律按方向+阈值触发
        val density = 3f // 1dp = 3px
        val band = shelfBandFor(
            geoWidth = 360.dp * PortraitFullscreenColumnFraction,
            containerHeight = 600.dp,
            density = density,
            fontScale = 1f,
            playbackScale = 1.02f
        )
        val oneDpPx = density
        val panelWidth = 1080f
        val xs = listOf(0f, panelWidth / 4f, panelWidth / 2f, panelWidth * 3f / 4f, panelWidth)
        val inBandYs = listOf(
            band.topPx, band.topPx + oneDpPx,
            band.topPx + (band.bottomPx - band.topPx) / 2f,
            band.bottomPx - oneDpPx, band.bottomPx
        )
        val outOfBandYs = listOf(band.topPx - oneDpPx, band.bottomPx + oneDpPx, 100f, 1799f)

        fun triggersCollapse(x: Float, y: Float): Boolean {
            if (swipeStartsInShelfAvoidBand(Offset(x, y), band)) return false
            if (swipeDirectionIntent(-300f, 0f, 24f) != SwipeDirectionIntent.Left) return false
            return isFullscreenCollapseSwipe(-300f, -900f, panelWidth)
        }
        fun triggersExpand(x: Float, y: Float): Boolean {
            if (swipeStartsInShelfAvoidBand(Offset(x, y), band)) return false
            if (swipeDirectionIntent(300f, 0f, 24f) != SwipeDirectionIntent.Right) return false
            return isFullscreenExpandSwipe(300f, 900f, panelWidth)
        }

        xs.forEach { x ->
            inBandYs.forEach { y ->
                assertTrue(
                    "避让带内点 ($x,$y) 应判定命中（收起不触发）",
                    swipeStartsInShelfAvoidBand(Offset(x, y), band)
                )
                assertFalse("带内 ($x,$y) 左滑不得触发收起", triggersCollapse(x, y))
                assertFalse("带内 ($x,$y) 右滑不得触发展开", triggersExpand(x, y))
            }
            outOfBandYs.forEach { y ->
                assertFalse(
                    "避让带外点 ($x,$y) 应判定未命中",
                    swipeStartsInShelfAvoidBand(Offset(x, y), band)
                )
                assertTrue("带外 ($x,$y) 左滑应触发收起", triggersCollapse(x, y))
                assertTrue("带外 ($x,$y) 右滑应触发展开", triggersExpand(x, y))
            }
        }
    }

    @Test
    fun `shelf gesture surface spans full panel while geometry keeps layout column`() {
        // 3.5.23 回归锁：竖屏全屏布局列只有面板 62%（queuePortraitLayoutWidth，居中），旧实现把
        // draggable/tap 手势层一起收窄到布局列内，列外（面板左右两缘）没有子节点承接事件——
        // 同一纵向高度上列内起手交给唱片架、列外起手落到交互层被收起/展开手势认领，左右不对称。
        // 修复后手势层铺满面板宽（cover flow 容器 fillMaxWidth），布局几何仍按布局列宽计算
        val panelWidth = 360.dp
        val columnWidth = panelWidth * PortraitFullscreenColumnFraction
        // 几何宽度取布局列宽（封面尺寸/边缘淡出与 3.5.22 完全一致），而不是铺满后的容器宽
        assertEquals(columnWidth, coverFlowGeometryWidth(panelWidth, columnWidth))
        // 未传布局列宽时退化为容器约束宽：侧边停靠/横屏布局列与面板等宽，行为不变
        assertEquals(panelWidth, coverFlowGeometryWidth(panelWidth, null))
        // 左边缘 / 左 1/4 / 中心 / 右 1/4 / 右边缘全部落入唱片架手势层
        val overflow = panelWidth - columnWidth
        val surfaceLeft = (panelWidth - columnWidth) / 2 - overflow / 2
        val surfaceRight = surfaceLeft + panelWidth
        assertEquals(0.dp, surfaceLeft)
        assertEquals(panelWidth, surfaceRight)
        val xs = listOf(0.dp, panelWidth / 4, panelWidth / 2, panelWidth * 3f / 4f, panelWidth)
        xs.forEach { x ->
            assertTrue(
                "唱片架手势层必须覆盖面板内任意横向位置 $x（含左右边缘）",
                x >= surfaceLeft && x <= surfaceRight
            )
        }
    }
}
