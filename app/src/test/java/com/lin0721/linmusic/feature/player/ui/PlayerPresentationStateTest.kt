package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(1f, panelContainerWidthProgress(true, 0.3f, true), 0f)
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
        // 右向滑动（左→右）不是收起手势
        assertFalse(isFullscreenCollapseSwipe(totalDx = 300f, releaseVelocityX = 900f, panelWidthPx = panelWidth))
        // 右向快速挥动同样不触发
        assertFalse(isFullscreenCollapseSwipe(totalDx = -10f, releaseVelocityX = 600f, panelWidthPx = panelWidth))
        // 面板宽非法时保守不触发
        assertFalse(isFullscreenCollapseSwipe(totalDx = -500f, releaseVelocityX = -900f, panelWidthPx = 0f))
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
        // 左向滑动不是展开手势
        assertFalse(isFullscreenExpandSwipe(totalDx = -300f, releaseVelocityX = -900f, panelWidthPx = panelWidth))
        assertFalse(isFullscreenExpandSwipe(totalDx = 0f, releaseVelocityX = 0f, panelWidthPx = panelWidth))
        assertFalse(isFullscreenExpandSwipe(totalDx = 500f, releaseVelocityX = 900f, panelWidthPx = 0f))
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
        // 收起手势只认左向：右向意图对收起等于放行；展开手势只认右向：左向意图等于放行
        val rightward = swipeDirectionIntent(30f, 0f, slop)
        val leftward = swipeDirectionIntent(-30f, 0f, slop)
        assertEquals(SwipeDirectionIntent.Right, rightward)
        assertEquals(SwipeDirectionIntent.Left, leftward)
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
}
