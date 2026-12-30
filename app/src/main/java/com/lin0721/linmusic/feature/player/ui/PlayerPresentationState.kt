package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.preferences.SettingsPreferences
import kotlin.math.abs

// 队列页的两种内容形态：唱片架 / 沉浸歌词；与播放页一起构成单层宿主的三种状态
enum class PlayerQueueMode {
    SHELF,
    IMMERSIVE
}

// 单个播放器宿主层的完整形态：侧边停靠层与全屏层各自持有一份，互不共享、互不写回。
// queueMode 即使收起到播放页也保留，下次打开队列页恢复上次形态；legacy 仅兼容插件自定义歌词覆盖层。
data class PlayerLayerState(
    val queuePageOpen: Boolean = false,
    val queueMode: PlayerQueueMode = PlayerQueueMode.SHELF,
    val legacyLyricsFullScreen: Boolean = false
) {
    // 沉浸态必须同时满足队列页打开且形态为 IMMERSIVE，任何关闭态都不会伪装成沉浸
    val immersiveLyricsMode: Boolean get() = queuePageOpen && queueMode == PlayerQueueMode.IMMERSIVE

    // 对外暴露的「歌词全屏」统一派生值，不再作为独立可写状态与队列页组合
    val lyricsFullScreen: Boolean
        get() = immersiveLyricsMode || legacyLyricsFullScreen

    // 持久化同时保存「当前是否停在普通页」和「上次使用的队列形态」：
    // 普通页也会把上次的唱片架/沉浸记忆写进存储，下次从普通页进入时直接回到那一态
    val persistedMode: String
        get() = when {
            queuePageOpen && queueMode == PlayerQueueMode.IMMERSIVE -> MODE_IMMERSIVE
            queuePageOpen -> MODE_SHELF
            queueMode == PlayerQueueMode.IMMERSIVE -> MODE_PLAYER_IMMERSIVE
            else -> MODE_PLAYER
        }

    companion object {
        const val MODE_PLAYER = "player"
        const val MODE_PLAYER_IMMERSIVE = "player:immersive"
        const val MODE_SHELF = "shelf"
        const val MODE_IMMERSIVE = "immersive"

        fun fromPersisted(mode: String): PlayerLayerState = when (mode) {
            MODE_SHELF -> PlayerLayerState(queuePageOpen = true, queueMode = PlayerQueueMode.SHELF)
            MODE_IMMERSIVE -> PlayerLayerState(queuePageOpen = true, queueMode = PlayerQueueMode.IMMERSIVE)
            MODE_PLAYER_IMMERSIVE -> PlayerLayerState(
                queuePageOpen = false,
                queueMode = PlayerQueueMode.IMMERSIVE
            )
            else -> PlayerLayerState()
        }
    }
}

// 层内形态迁移唯一入口：所有入口/收起都只改当前层的 PlayerLayerState，绝不写宿主层标记。
// 收起语义固定为同模式逐级上收：沉浸 → 唱片架 → 普通播放页，任何收起路径都不改变侧边/全屏模式。
internal fun PlayerLayerState.enterShelf(): PlayerLayerState =
    copy(queuePageOpen = true, queueMode = PlayerQueueMode.SHELF, legacyLyricsFullScreen = false)

internal fun PlayerLayerState.enterImmersive(): PlayerLayerState =
    copy(queuePageOpen = true, queueMode = PlayerQueueMode.IMMERSIVE, legacyLyricsFullScreen = false)

// 左上角按钮二元切换：普通页 → 回到上次使用的唱片架/沉浸形态
internal fun PlayerLayerState.enterRememberedQueueForm(): PlayerLayerState =
    if (queueMode == PlayerQueueMode.IMMERSIVE) enterImmersive() else enterShelf()

// 左上角主按钮「返回普通播放页」：保留 queueMode 作为下次进入的记忆，但不再三态循环
internal fun PlayerLayerState.exitQueuePage(): PlayerLayerState =
    copy(
        queuePageOpen = false,
        legacyLyricsFullScreen = false
    )

internal fun PlayerLayerState.exitImmersive(): PlayerLayerState = when {
    // 插件自定义歌词覆盖层：收起后回到同层普通播放页
    legacyLyricsFullScreen -> copy(
        queuePageOpen = false,
        queueMode = PlayerQueueMode.SHELF,
        legacyLyricsFullScreen = false
    )
    // 标准沉浸层：无论侧边还是全屏，先退回本模式唱片架（不改变侧边/全屏模式）
    else -> copy(
        queuePageOpen = true,
        queueMode = PlayerQueueMode.SHELF,
        legacyLyricsFullScreen = false
    )
}

// 显式切换侧边/全屏模式时，把当前内容层级对齐到目标层，禁止「全屏唱片架 → 侧边普通」这类跨模式下落
internal fun PlayerLayerState.withContentLevelOf(source: PlayerLayerState): PlayerLayerState =
    copy(
        queuePageOpen = source.queuePageOpen,
        queueMode = source.queueMode,
        legacyLyricsFullScreen = source.legacyLyricsFullScreen
    )

// 播放器层内系统返回的路由：全屏先退回侧边（保留当前形态）；
// 侧边停靠层的唱片架/沉浸不消费返回，让右侧页面/内容层照常返回，侧边播放器形态保持不变
internal enum class PlayerLayerBackAction {
    FullscreenToSide,
    ExitQueuePage,
    ExitLyricsFullScreen,
    PassThrough
}

internal fun resolvePlayerLayerBackAction(
    isFullscreenPanel: Boolean,
    sideDockedLayer: Boolean,
    showQueuePage: Boolean,
    isLyricsFullScreen: Boolean
): PlayerLayerBackAction = when {
    isFullscreenPanel -> PlayerLayerBackAction.FullscreenToSide
    sideDockedLayer -> PlayerLayerBackAction.PassThrough
    isLyricsFullScreen -> PlayerLayerBackAction.ExitLyricsFullScreen
    showQueuePage -> PlayerLayerBackAction.ExitQueuePage
    else -> PlayerLayerBackAction.PassThrough
}

// 全屏层左滑收起 / 侧边层左缘右滑展开共用阈值：量级对齐播放页下滑 dismiss
//（位移 > 10% 屏高 || 速度 > 450px/s），换成横向口径——位移达到面板宽度 10% 或松手同向速度
// 达到 450px/s，任一满足即触发；轻微滑动（两个阈值都够不到）不触发
internal const val FullscreenCollapseSwipeDistanceFraction = 0.10f
internal const val FullscreenCollapseSwipeVelocityPx = 450f

// 侧边展开（右滑）与全屏收起（左滑）的起手原则：判定不在「边缘」，而在「该位置是否存在竞争手势」——
// 起手点命中冲突区域（唱片架封面翻页卡、沉浸居中封面、播放页封面滑动切歌/进度条等由子层认领的区域）
// 就直接不拦截，事件交给原有逻辑；未命中冲突区域则整面板内都可起手，按方向与阈值判定

// 拖动方向分流判定：位移过 slop 后手上方向一确定就给出结论，手势层立刻认领或放行，
// 不等手势结束才决定，原有手势不会被延迟。
// Left/Right = 明确的横向意图（供收起/展开认领）；PassThrough = 竖向明确（歌词滚动、面板拖动等）或
// 斜向均衡（放行给原逻辑）；Undecided = 还在 slop 内继续观察。
// public：3.5.25 起出现在公开 Composable 签名（onFullscreenCollapseSwipeByDirection）里
enum class SwipeDirectionIntent { Undecided, Left, Right, PassThrough }

internal fun swipeDirectionIntent(
    totalDx: Float,
    totalDy: Float,
    touchSlopPx: Float
): SwipeDirectionIntent {
    val absDx = abs(totalDx)
    val absDy = abs(totalDy)
    return when {
        absDx <= touchSlopPx && absDy <= touchSlopPx -> SwipeDirectionIntent.Undecided
        absDx > absDy && totalDx < 0f -> SwipeDirectionIntent.Left
        absDx > absDy && totalDx > 0f -> SwipeDirectionIntent.Right
        else -> SwipeDirectionIntent.PassThrough
    }
}

// 方向判定共享内核：direction = -1 左向（全屏收起）、+1 右向（侧边展开）。
// 只认同向位移与同向速度；反向、零位移（含静止点按）与面板宽非法时恒不触发
internal fun isPresentationSwipeBeyondThreshold(
    totalDx: Float,
    releaseVelocityX: Float,
    panelWidthPx: Float,
    direction: Int
): Boolean {
    if (panelWidthPx <= 0f) return false
    val directionalDistance = totalDx * direction
    if (directionalDistance <= 0f) return false
    val distanceReached = directionalDistance >= panelWidthPx * FullscreenCollapseSwipeDistanceFraction
    val velocityReached = releaseVelocityX * direction >= FullscreenCollapseSwipeVelocityPx
    return distanceReached || velocityReached
}

// 全屏层一次右→左滑动是否收起回侧边：totalDx 左向为负，releaseVelocityX 左向为负（px/s）
internal fun isFullscreenCollapseSwipe(
    totalDx: Float,
    releaseVelocityX: Float,
    panelWidthPx: Float
): Boolean = isPresentationSwipeBeyondThreshold(totalDx, releaseVelocityX, panelWidthPx, direction = -1)

// 侧边层一次左→右滑动（无冲突区域起手）是否展开为全屏：totalDx 右向为正
internal fun isFullscreenExpandSwipe(
    totalDx: Float,
    releaseVelocityX: Float,
    panelWidthPx: Float
): Boolean = isPresentationSwipeBeyondThreshold(totalDx, releaseVelocityX, panelWidthPx, direction = 1)

// 3.5.25 全屏横滑收起按方向决定停靠侧：右→左滑（Left）收成左侧边栏、左→右滑（Right）收成右侧边栏。
// 停靠侧唯一来源是既有「侧边栏位置」设置（SettingsPreferences.sidePlayerPosition），手势直接写入该设置，
// 不新增并行停靠侧状态；非横向明确意图（Undecided/PassThrough）不写任何值
internal fun dockSideForFullscreenCollapseSwipe(intent: SwipeDirectionIntent): String? = when (intent) {
    SwipeDirectionIntent.Left -> SettingsPreferences.SIDE_PLAYER_POSITION_LEFT
    SwipeDirectionIntent.Right -> SettingsPreferences.SIDE_PLAYER_POSITION_RIGHT
    else -> null
}

// 全屏层横滑收起阈值（按方向）：towardLeft = 右→左滑收左侧（direction −1），否则左→右滑收右侧（direction +1）。
// 两个方向共用同一组阈值（10% 面板宽 / 450px/s），反向位移与反向速度恒不触发
internal fun isFullscreenCollapseSwipeDirectional(
    totalDx: Float,
    releaseVelocityX: Float,
    panelWidthPx: Float,
    towardLeft: Boolean
): Boolean = isPresentationSwipeBeyondThreshold(
    totalDx,
    releaseVelocityX,
    panelWidthPx,
    direction = if (towardLeft) -1 else 1
)

// 侧边停靠层展开全屏的认领方向按停靠侧镜像：停靠左侧右滑展开（沿用 3.5.21 原方向），停靠右侧左滑展开
internal fun fullscreenExpandClaimIntent(panelAtStart: Boolean): SwipeDirectionIntent =
    if (panelAtStart) SwipeDirectionIntent.Right else SwipeDirectionIntent.Left

// 侧边停靠层展开阈值按停靠侧镜像：停靠左侧右向（+1）位移/速度有效，停靠右侧左向（−1）有效
internal fun isFullscreenExpandSwipeDirectional(
    totalDx: Float,
    releaseVelocityX: Float,
    panelWidthPx: Float,
    panelAtStart: Boolean
): Boolean = isPresentationSwipeBeyondThreshold(
    totalDx,
    releaseVelocityX,
    panelWidthPx,
    direction = if (panelAtStart) 1 else -1
)

// 起手点封面避让：沉浸取居中共享封面外接框，矩形内起手不拦截，封面自身拖动/点击照常
internal fun swipeStartsOnQueueCover(startInRoot: Offset, coverBoundsInRoot: Rect?): Boolean =
    coverBoundsInRoot?.contains(startInRoot) == true

// 唱片架形态的整条横向避让带余量：上边界在居中封面外接 top 之上留 12dp（贴边起手不误判收起/展开）；
// 下边界按 3.5.24 口径到歌曲信息区底部为止、再外扩 8dp——不无限外扩，带外仍可触发展开/收起
internal val ShelfSwipeAvoidBandTopMargin = 12.dp
internal val ShelfSwipeAvoidBandBottomMargin = 8.dp

// 避让带纵向区间（root px）：横向覆盖整个面板宽度，判定只看起手点纵向坐标
internal data class ShelfAvoidBand(val topPx: Float, val bottomPx: Float) {
    fun contains(y: Float): Boolean = y >= topPx && y <= bottomPx
}

// 唱片架形态的整条横向避让带（3.5.24 调整纵向口径）：
// top = 居中封面外接框 top（coverCenterBounds 来源，已含缩放/旋转/透视外接）− 12dp 余量；
// bottom = 居中卡歌曲信息区（歌名/歌手两行）实际下沿 + 8dp 余量——信息区整段不再触发收起/展开，
// 全部留给唱片架。带内起手一律不拦截，事件透传给唱片架自身的翻页与惯性；
// band 为 null（尚未布局上报）时视作无冲突，手势照常生效
internal fun shelfSwipeAvoidBand(
    coverTopPx: Float,
    labelBottomPx: Float,
    topMarginPx: Float,
    bottomMarginPx: Float
): ShelfAvoidBand = ShelfAvoidBand(
    topPx = coverTopPx - topMarginPx,
    bottomPx = labelBottomPx + bottomMarginPx
)

internal fun swipeStartsInShelfAvoidBand(startInRoot: Offset, band: ShelfAvoidBand?): Boolean =
    band?.contains(startInRoot.y) == true

// 只有全屏层的沉浸才允许面板铺满宽度并去系统栏 inset；侧边沉浸必须保持停靠面板尺寸
internal fun panelUsesFullscreenEdgeToEdge(
    isPanelFullscreen: Boolean,
    presentation: PlayerLayerState
): Boolean = isPanelFullscreen && presentation.lyricsFullScreen

// 面板容器宽度进度：全部路径（唱片架、沉浸、双向切换过程）统一跟随全屏切换动画连续插值。
// 3.5.30：沉浸展开不再首帧钉满——edge-to-edge 沉浸的钉满口径只在过渡结束后生效
// （进度 ≥ 0.999 稳定全屏；稳定态 panelFullscreenProgress 本身恒为 1，口径仅是显式声明），
// 过渡期间沉浸与唱片架同源同帧（同一 panelFullscreenProgress，即 dockT），
// 不再出现「容器宽已满、dockT 还在起步」的钉宽帧。
// 离开全屏的瞬间 isPanelFullscreen 会先变 false，但 panelFullscreenProgress 仍在从 1 回到 0，
// 这里不能再按 !isPanelFullscreen 一刀切成 0，否则容器宽度会直接跳变，过渡动画消失。
internal fun panelContainerWidthProgress(
    isPanelFullscreen: Boolean,
    panelFullscreenProgress: Float,
    fullscreenEdgeToEdgeLyrics: Boolean
): Float {
    val progress = panelFullscreenProgress.coerceIn(0f, 1f)
    return when {
        isPanelFullscreen && fullscreenEdgeToEdgeLyrics && progress >= 0.999f -> 1f
        else -> progress
    }
}

// 传给播放面板的「最终铺开宽度」：内容层在面板停靠时让出面板宽度 + 间隙，
// 进入/退出全屏的瞬间 contentWidth 会阶跃（铺满 ↔ 塌回停靠让位宽）。
// 取实时内容层宽与全屏期间记录宽的较大者：去程与全屏稳定态实时宽生效（随分屏等约束刷新），
// 返回侧边的过渡全程沿用全屏稳定宽——若直接用塌回后的宽度，
// 全屏端点会在回程第一帧塌缩，封面先跳到错位处再闪回侧边正确位置
internal fun panelFullscreenSpreadWidth(contentWidth: Dp, frozenFullWidth: Dp): Dp =
    maxOf(contentWidth, frozenFullWidth)

internal val PlayerLayerStateSaver = listSaver<PlayerLayerState, Any>(
    save = { listOf(it.queuePageOpen, it.queueMode.name, it.legacyLyricsFullScreen) },
    restore = {
        PlayerLayerState(
            queuePageOpen = it[0] as Boolean,
            queueMode = PlayerQueueMode.valueOf(it[1] as String),
            legacyLyricsFullScreen = it[2] as Boolean
        )
    }
)
