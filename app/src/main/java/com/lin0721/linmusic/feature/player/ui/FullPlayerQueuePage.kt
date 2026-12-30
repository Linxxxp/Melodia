package com.lin0721.linmusic.feature.player.ui

import android.content.res.Configuration
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import com.lin0721.linmusic.core.ui.font.LocalMelodiaFonts
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lin0721.linmusic.BuildConfig
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.CoverSizeLarge
import com.lin0721.linmusic.core.player.CurrentTrackLike
import com.lin0721.linmusic.core.player.CoverSizeMid
import com.lin0721.linmusic.core.player.LikedSnapshot
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.PlayModePolicy
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.QueueReplaceEvent
import com.lin0721.linmusic.core.player.coverUrlForSize
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.plugin.LayoutLyricsStyle
import com.lin0721.linmusic.core.preferences.SettingsPreferences
import com.lin0721.linmusic.core.ui.components.AntiFlickerCoverImage
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Sidebar
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaPlayerPanelAtStart
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaWindowSizeClass
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaOrientationClass
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.MelodiaWindowSizeClass
import com.lin0721.linmusic.core.ui.theme.rememberMelodiaOrientationClass
import com.lin0721.linmusic.core.ui.theme.rememberMelodiaPlayerPanelWidth
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.PlayerMorphSpec
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.melodiaStatusBarTopPadding
import com.lin0721.linmusic.core.ui.theme.uiTween
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject

// 唱片架与纯歌词共用同一页：只有形态切换，不再拆成两个页面。
// 唱片架态：顶栏下方是迷你双行歌词 + 3D cover flow + 浮动底栏；
// 纯歌词态：居中的播放封面从中间平移缩放到左侧固定位，大字歌词从顶部迷你歌词位置同步滑入到两栏右侧并真正上下居中；
// 底栏与顶栏都是覆盖层，不参与内容列高，7 秒静置淡出、触摸淡入。
private val QueueTopBarReserve = 52.dp
// 三种形态左上角按钮共用同一视觉锚点（普通页同一条 padding 链：24dp），不再各自计算
internal val QueueTopBarStartInset = FullPlayerTopBarVisualStart
// 底栏预留 = 顶/底内边距 + 按钮高度（与底栏实际 padding 同步）
private val QueueBottomBarReserve = 108.dp
private val QueueLyricBlockCenter = 93.dp
// 侧边停靠沉浸封面相对停靠基准继续下移一点（仅侧边沉浸稳定态生效，不影响竖屏全屏与唱片架）
internal val SideDockedImmersiveCoverShift = 16.dp
// 唱片架顶部迷你歌词占位高度（66dp 最小高 + 上下各 sm 内边距），全屏封面口径复用它计算与唱片架一致的可用高度
private val QueueMiniLyricBlockHeight = 66.dp + MelodiaSpacing.sm * 2
// 唱片架/纯歌词形态里顶栏与底栏按钮组统一静置 5 秒自动隐藏
private const val QueuePageIdleHideMs = QueueControlBarIdleHideMs
// 后方唱片信息（非居中卡片）与控制按钮共用 5 秒静置时长；播放中先隐藏信息、淡出完成后再隐藏按钮
internal const val CardInfoIdleHideMs = QueueControlBarIdleHideMs
// 唱片架迷你歌词字号：共享 Stage 按过渡进度从该值连续插值到沉浸自适应字号
private val MiniLyricFontSize = 22.sp

@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
    // 播放模式切换导致队列整体替换的确定性事件
    queueReplaceEvent: QueueReplaceEvent? = null,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    colors: PlayerBackdropPalette,
    // 流光背景使用的封面主色目标（原始未动画色，内部自己做 900ms 交叉淡入）
    backdropBaseColor: Color = colors.base,
    // 封面调色板里的多色调抽色，用于流光背景的多色相光斑；空时退化为基于主色的互补色
    backdropPalette: List<Color> = emptyList(),
    onPlayAtIndex: (Int) -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onDismiss: () -> Unit,
    // 底栏控制条跟随最后一次触摸的横向位置：左半边靠左、右半边靠右
    controlsOnRight: Boolean = false,
    onControlsSideChange: (Boolean) -> Unit = {},
    // 形态：false = 唱片架，true = 纯歌词；切换在同一页面内完成
    lyricsMode: Boolean = false,
    onToggleLyricsMode: (Boolean) -> Unit = {},
    title: String = "",
    artist: String = "",
    coverUrl: String = "",
    fullLyrics: List<LyricLine> = lyrics,
    isFullLyricsLoading: Boolean = isLyricsLoading,
    highlightColor: Color = colors.textHighlight,
    sungColor: Color? = null,
    translationColor: Color? = null,
    romanizationColor: Color? = null,
    currentPositionProvider: () -> Long = { 0L },
    lyricPositionProvider: () -> Long = currentPositionProvider,
    // 侧边停靠面板的「侧边 ↔ 全屏」切换；手机全屏页为 null
    onToggleSidebarFullscreen: (() -> Unit)? = null,
    // 3.5.25 全屏层横滑收起的方向回调：宿主按滑动方向写入停靠侧（既有侧边栏左/右设置）后再走收起路径；
    // 为 null 时退回 onToggleSidebarFullscreen（方向不参与，行为与 3.5.24 一致）
    onFullscreenCollapseSwipeByDirection: ((SwipeDirectionIntent) -> Unit)? = null,
    isSidebarFullscreen: Boolean = false,
    // 沉浸态自己的侧边/全屏状态：不写回普通播放页的面板标志，避免「在沉浸点过展开/收起后回普通页开关失效」
    isImmersiveFullscreen: Boolean = false,
    // 宿主面板的全屏进度（0 侧边 / 1 全屏）：侧边↔全屏过渡时与容器宽度、普通页排版共用同一来源
    layerFullscreenProgress: (() -> Float)? = null,
    // 宿主全屏卡片的最终铺开宽度：全屏端点几何用它计算，不随过渡中的容器宽度漂移
    fullscreenLayoutWidth: Dp = Dp.Unspecified,
    // 宿主停靠面板的内容宽度：首次以全屏态组合时停靠快照尚未冻结（SideEffect 只在 dockT≈0 写入），
    // 侧边端点用它解析停靠宽，避免退回全屏实时宽导致回程封面先飘向错误一侧再折回
    dockedPanelWidthHint: Dp = Dp.Unspecified,
    // 当前曲目 key 与色板所属曲目 key：异步取色未完成时背景保持当前混合色静止，取到后单向淡入
    trackKey: Any? = null,
    paletteTrackKey: Any? = null,
    // 容器级共用左上角按钮的显隐（跟随页面静置淡出，切形态时不重建按钮）
    onTopBarVisibleChange: (Boolean) -> Unit = {},
    // 顶栏/底栏显隐由宿主持有，跨断点迁移承载树时沿用
    barVisible: Boolean? = null,
    onBarVisibleChange: (Boolean) -> Unit = {},
    // 从普通播放页切进唱片架/沉浸时递增，强制显示按钮并重置 5 秒静置计时
    visibilityResetKey: Int = 0,
    onToggleLike: () -> Unit = {},
    // 心动模式是否可用（未登录/服务不可用为 false）：控制栏模式按钮从「顺序」进心动的那步不可用
    isHeartModeAvailable: Boolean = true
) {
    val motion = LocalUiMotion.current
    val density = LocalDensity.current
    val lyricMeasurer = rememberTextMeasurer(cacheSize = 8)
    val lyricsFont = LocalMelodiaFonts.current.lyrics
    val settingsPreferences: SettingsPreferences = koinInject()
    // 红心快照：唱片架每张卡片信息行首与沉浸态顶栏歌曲信息行首的红心小红点状态来源
    val likedSnapshot by koinInject<CurrentTrackLike>().liked
        .collectAsStateWithLifecycle(initialValue = LikedSnapshot())
    // 持久化的上次停靠面板宽（dp，0 = 未记录）：停靠快照缺失（首次以全屏沉浸态组合）时
    // 侧边端点用它解析停靠宽，不再可能退回全屏实时宽
    val persistedDockedPanelWidth by settingsPreferences.dockedPanelWidth
        .collectAsStateWithLifecycle(initialValue = 0f)
    val fullScreenLyricTextSize by settingsPreferences.fullScreenLyricTextSize
        .collectAsStateWithLifecycle(initialValue = 22)
    val fullScreenLyricSecondaryMode by settingsPreferences.fullScreenLyricSecondaryMode
        .collectAsStateWithLifecycle(initialValue = "translation")
    val isExpanded = LocalMelodiaWindowSizeClass.current == MelodiaWindowSizeClass.Expanded
    val effectiveLyricTextSize = if (isExpanded) {
        fullScreenLyricTextSize.coerceIn(20, 40)
    } else {
        fullScreenLyricTextSize
    }
    val lyricsStyle = rememberPluginLyricsStyle()

    // 空白处双击：未居中时让正在播放的那张唱片回中；已居中时切换当前歌曲红心
    var recenterRequest by remember { mutableIntStateOf(0) }
    var currentCoverCentered by remember { mutableStateOf(false) }
    // 整页任意触摸（拖动、点击、控制条操作）都往这里投递一次，供唱片架静置计时重新起算
    val interactionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    // 顶栏/底栏与后方歌曲信息共用同一触摸事件源，静置计时统一从这里起算
    val barInteractionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    var cardInfoVisible by remember { mutableStateOf(false) }
    var localFloatingBarVisible by remember { mutableStateOf(true) }
    val floatingBarVisible = barVisible ?: localFloatingBarVisible
    val setFloatingBarVisible: (Boolean) -> Unit = { show ->
        if (barVisible != null) onBarVisibleChange(show) else localFloatingBarVisible = show
    }
    var lastResetKey by remember { mutableIntStateOf(visibilityResetKey) }
    // 替换事件只在唱片架可见期间播放：沉浸期间到达的事件直接标记已处理——
    // 队列数据那时已经落定，回到唱片架按即时逻辑刷新即可；若保留到切回唱片架再回放，
    // 形态切换会看起来触发了收拢/展开那套队列替换动画（实际队列并未再次变化）。
    // 首次进入播放页时以当前事件号为基线，避免补播进入前遗留的旧事件
    var handledReplaceEventId by remember { mutableLongStateOf(queueReplaceEvent?.id ?: 0L) }
    val shelfVisible = visible && !lyricsMode
    LaunchedEffect(queueReplaceEvent?.id, shelfVisible) {
        val event = queueReplaceEvent
        if (event != null && event.id != handledReplaceEventId && !shelfVisible) {
            handledReplaceEventId = event.id
        }
    }
    val shelfReplaceEvent = queueReplaceEvent?.takeIf { it.id != handledReplaceEventId }
    // 侧边停靠层（侧边唱片架/侧边沉浸）控制栏始终显示；只有全屏两种形态参与 5 秒静置隐藏
    val panelSideDocked = onToggleSidebarFullscreen != null && !isSidebarFullscreen
    // 全屏层左滑收起手势只在宿主面板处于全屏时注册；侧边停靠层与手机全屏页（无侧边切换）不加任何滑动手势
    val panelFullscreenToggle = onToggleSidebarFullscreen != null && isSidebarFullscreen
    // 静置隐藏顺序：播放中歌曲信息先淡出，淡出完成后再隐藏按钮；暂停时信息与按钮保持可见，恢复播放后回到 5 秒规则
    LaunchedEffect(visible, lyricsMode, isPlaying, visibilityResetKey, panelSideDocked) {
        if (!visible) {
            cardInfoVisible = false
            return@LaunchedEffect
        }
        // 重启（暂停/恢复/切形态）时清掉旧触摸缓存，避免恢复播放后多延迟一个计时周期
        while (barInteractionChannel.tryReceive().isSuccess) { }
        if (panelSideDocked) {
            setFloatingBarVisible(true)
        }
        if (!isPlaying) {
            cardInfoVisible = true
            setFloatingBarVisible(true)
            return@LaunchedEffect
        }
        if (visibilityResetKey != lastResetKey) {
            lastResetKey = visibilityResetKey
            setFloatingBarVisible(true)
        }
        while (true) {
            var idle = false
            while (!idle) {
                val touched = withTimeoutOrNull(QueuePageIdleHideMs) { barInteractionChannel.receive() }
                if (touched == null) {
                    idle = true
                } else {
                    cardInfoVisible = true
                    if (!panelSideDocked) setFloatingBarVisible(true)
                }
            }
            if (cardInfoVisible) {
                cardInfoVisible = false
                // 等信息淡出完成后再隐藏按钮；淡出期间再次触摸则恢复信息并重新计时
                val touched = withTimeoutOrNull(COVER_FLOW_LABEL_FADE_OUT_MS.toLong()) {
                    barInteractionChannel.receive()
                }
                if (touched != null) {
                    cardInfoVisible = true
                    if (!panelSideDocked) setFloatingBarVisible(true)
                    continue
                }
            }
            if (!panelSideDocked) setFloatingBarVisible(false)
            barInteractionChannel.receive()
            cardInfoVisible = true
            if (!panelSideDocked) setFloatingBarVisible(true)
        }
    }
    // 形态切换进度：0 = 唱片架，1 = 沉浸歌词。只由这里驱动，绘制期读取，不逐帧重组
    val morph = remember { Animatable(if (lyricsMode) 1f else 0f) }
    // 心动/随机相关播放模式切换的预收拢：模式按钮按下瞬间递增，唱片架先开始收拢后方唱片，
    // 不等队列替换事件回来；只有会改队列的切换（心动/随机进出）才触发，唱片架态才生效
    var modePreCollapseTick by remember { mutableIntStateOf(0) }
    val cyclePlayModeWithPreCollapse: () -> Unit = {
        if (!lyricsMode && modeSwitchAffectsQueue(playMode, PlayModePolicy.next(playMode))) {
            modePreCollapseTick++
        }
        onCyclePlayMode()
    }
    var queueLayerComposed by remember { mutableStateOf(!lyricsMode) }
    var initializedMode by remember { mutableStateOf(lyricsMode) }
    // 侧边状态常显；全屏唱片架与全屏沉浸都遵循 5 秒静置隐藏（暂停时保持可见）
    val showFloatingBar = queueControlBarVisible(
        sideDocked = panelSideDocked,
        floatingBarVisible = floatingBarVisible,
        isPlaying = isPlaying
    )
    val topBarVisibleCallback by rememberUpdatedState(onTopBarVisibleChange)
    LaunchedEffect(visible, showFloatingBar) {
        topBarVisibleCallback(visible && showFloatingBar)
    }
    LaunchedEffect(lyricsMode) {
        if (lyricsMode) setFloatingBarVisible(true)
    }
    // 居中封面真实外接框查询器；过渡起点在切换瞬间取一次快照，不再随每个绘制帧变化
    val coverCenterBounds = remember { CoverFlowCenterBounds() }
    // 从普通播放页进入：封面从播放页封面外接框连续移动到目标位置（尺寸、位置、圆角都不跳变）
    val playerCoverBounds = LocalPlayerCoverBounds.current
    // 普通页 ↔ 队列页（唱片架/沉浸）共用一条 0.92/210 弹簧：0 = 普通页，1 = 队列页完整呈现。
    // presence 驱动共享封面位移/缩放、背景交叉淡入与退出：退出时保持组合直到封面飞回普通页封面
    val presence = remember { Animatable(if (visible) 1f else 0f) }
    var pageRendered by remember { mutableStateOf(visible) }
    val normalCoverBounds = remember { MorphStartBounds() }
    DisposableEffect(Unit) {
        onDispose { playerCoverBounds?.hidden = false }
    }
    LaunchedEffect(visible) {
        if (visible) {
            pageRendered = true
            playerCoverBounds?.bounds?.let { normalCoverBounds.value = it }
            presence.snapTo(0f)
            // 等目标布局（唱片架中心卡 / 沉浸封面）完成一次布局，隐藏普通页封面后再一起动
            withFrameNanos { }
            playerCoverBounds?.hidden = true
            presence.animateTo(
                targetValue = 1f,
                animationSpec = motion.spec(PlayerMorphSpec)
            )
        } else if (pageRendered) {
            // 退出对称：共享封面沿同一条弹簧平滑飞回普通播放页封面位置，全程只有一张封面
            presence.animateTo(
                targetValue = 0f,
                animationSpec = motion.spec(PlayerMorphSpec)
            )
            pageRendered = false
            playerCoverBounds?.hidden = false
        }
    }

    LaunchedEffect(visible, lyricsMode) {
        if (!visible) return@LaunchedEffect
        val target = if (lyricsMode) 1f else 0f
        // 从普通播放页新进入队列页：先把形态进度对齐到当前目标形态，避免沿用上一形态的
        // morph 残值导致封面先飞旧形态（单轴/折线）再折向新形态；整个进入只保留 presence 一条 2D 插值
        if (shouldSnapQueueMorphOnEntry(visible, presence.value)) {
            initializedMode = lyricsMode
            queueLayerComposed = !lyricsMode
            morph.snapTo(target)
            return@LaunchedEffect
        }
        if (initializedMode == lyricsMode && morph.value == target) {
            return@LaunchedEffect
        }
        initializedMode = lyricsMode
        if (lyricsMode) {
            // 唱片架 → 沉浸：内容列先合入以淡出，共享 Stage 同一节点沿同一弹簧切到沉浸参数
            queueLayerComposed = true
            withFrameNanos { }
            withFrameNanos { }
            morph.animateTo(
                targetValue = 1f,
                animationSpec = motion.spec(PlayerMorphSpec)
            )
            queueLayerComposed = false
        } else {
            // 沉浸 → 唱片架：内容列先合入测量好居中卡片位置，共享 Stage 同一节点沿同一弹簧回到迷你歌词参数
            queueLayerComposed = true
            withTimeoutOrNull(160L) {
                while (coverCenterBounds.current() == null) {
                    withFrameNanos { }
                }
            }
            withFrameNanos { }
            morph.animateTo(
                targetValue = 0f,
                animationSpec = motion.spec(PlayerMorphSpec)
            )
        }
    }

    // 共享封面 alpha=0 时不再组合内部内容；倒影进度为 0 时也不组合
    val sharedCoverComposed by remember {
        derivedStateOf { presence.value < 0.999f || morph.value > 0.001f }
    }
    val sharedReflectionComposed by remember {
        derivedStateOf {
            sharedCoverReflectionProgress(presence.value, morph.value) > 0.001f
        }
    }
    val centerReflectionVisible by remember {
        derivedStateOf { presence.value >= 0.999f && morph.value <= 0.001f }
    }
    val latestCurrentCoverCentered by rememberUpdatedState(currentCoverCentered)
    val latestOnToggleLike by rememberUpdatedState(onToggleLike)
    // 沉浸歌词态没有唱片架卡片上报「当前封面已居中」：首次直接进沉浸时 currentCoverCentered 仍是初始 false，
    // 空白双击会误走「回中」分支导致双击红心失效；沉浸态封面即当前曲，双击恒等价于已居中
    val latestLyricsMode by rememberUpdatedState(lyricsMode)
    // 传给唱片架的 lambda 固定身份：provider 内部读 State/Animatable，可变回调经 rememberUpdatedState 转发，
    // 换句/重组时不再因 lambda 每次重建导致整棵唱片架重组
    val latestSetFloatingBarVisible = rememberUpdatedState(setFloatingBarVisible)
    val infoBarInteraction: () -> Unit = remember(interactionChannel, barInteractionChannel) {
        {
            interactionChannel.trySend(Unit)
            barInteractionChannel.trySend(Unit)
            latestSetFloatingBarVisible.value(true)
        }
    }
    val latestOnPlayAtIndex = rememberUpdatedState(onPlayAtIndex)
    val stableOnPlayAtIndex: (Int) -> Unit = remember { { latestOnPlayAtIndex.value(it) } }
    val latestOnReplaceEventHandled = rememberUpdatedState<(Long) -> Unit>({ handledReplaceEventId = it })
    val stableOnReplaceEventHandled: (Long) -> Unit = remember { { latestOnReplaceEventHandled.value(it) } }
    val latestOnCurrentCenteredChange = rememberUpdatedState<(Boolean) -> Unit>({ currentCoverCentered = it })
    val stableOnCurrentCenteredChange: (Boolean) -> Unit = remember { { latestOnCurrentCenteredChange.value(it) } }
    val centerCardAlphaProvider: () -> Float = remember(morph, presence) {
        { if (morph.value > 0.001f || presence.value < 0.999f) 0f else 1f }
    }
    val centerRevealAlphaProvider: () -> Float = remember(morph, presence) {
        { if (presence.value < 0.999f) 0f else (1f - morph.value).coerceIn(0f, 1f) }
    }

    // —— 全屏层左滑收起手势 ——
    // 沉浸态共享封面的布局外接框（root 坐标）；唱片架态用 coverCenterBounds 的中心卡外接框。
    // 声明提前到这里供交互层手势读取，赋值仍在下方共享封面节点上
    var targetRootBounds by remember { mutableStateOf<Rect?>(null) }
    // 本交互层原点在 root 坐标系中的位置：手势起手点是层内局部坐标，封面矩形是 root 坐标，比较前需换算
    var swipeLayerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    val latestCollapseSwipeEnabled by rememberUpdatedState(panelFullscreenToggle && visible)
    // 侧边停靠层滑向全屏展开手势的开关：只挂侧边层，全屏层与手机全屏页不注册；方向按停靠侧镜像决定
    val latestExpandSwipeEnabled by rememberUpdatedState(panelSideDocked && visible)
    val latestOnCollapseSwipe = rememberUpdatedState(onToggleSidebarFullscreen)
    // 3.5.25 按方向收起的回调与停靠侧（面板停靠左/右由既有侧边栏位置设置决定）：
    // 手势层用 pointerInput(Unit) 注册不随重组重启，方向与停靠侧一律经 rememberUpdatedState 读取最新值
    val latestOnCollapseSwipeByDirection = rememberUpdatedState(onFullscreenCollapseSwipeByDirection)
    val latestPanelAtStart = rememberUpdatedState(LocalMelodiaPlayerPanelAtStart.current)
    val latestExpandClaimIntent = rememberUpdatedState(
        fullscreenExpandClaimIntent(LocalMelodiaPlayerPanelAtStart.current)
    )
    // 起手时页面必须处于稳定形态：presence 收拢中、形态切换中都不响应；morph/presence 是稳定对象，可安全捕获
    val collapseSwipeStable: () -> Boolean = remember(morph, presence) {
        {
            presence.value >= 0.999f && (morph.value <= 0.001f || morph.value >= 0.999f)
        }
    }
    // 封面避让矩形（root 坐标）：沉浸取居中共享封面外接框；唱片架态改用 coverCenterBounds
    // 的 bounds（上边界）与 labelBottomPx（信息区下沿，下边界）拼装整条避让带
    // 唱片架避让带纵向余量（px），随密度换算一次
    val shelfAvoidBandTopMarginPx = with(LocalDensity.current) { ShelfSwipeAvoidBandTopMargin.toPx() }
    val shelfAvoidBandBottomMarginPx = with(LocalDensity.current) { ShelfSwipeAvoidBandBottomMargin.toPx() }
    // 冲突区域分流判定：沉浸形态沿用居中共享封面矩形避让（不变）；唱片架形态改为
    // 「全面板宽 ×（居中封面 top → 歌曲信息区底部）± 余量」的整条横向避让带——带内起手一律不拦截，
    // 事件透传给唱片架自身的翻页与惯性，只看起手点纵向坐标（横向覆盖整个面板宽度）
    val swipeStartHitsConflictZone: (Offset) -> Boolean = { startInRoot ->
        if (latestLyricsMode) {
            swipeStartsOnQueueCover(startInRoot, targetRootBounds)
        } else {
            val geometry = coverCenterBounds.current()
            val band = geometry?.let {
                shelfSwipeAvoidBand(
                    coverTopPx = it.bounds.top,
                    labelBottomPx = it.labelBottomPx,
                    topMarginPx = shelfAvoidBandTopMarginPx,
                    bottomMarginPx = shelfAvoidBandBottomMarginPx
                )
            }
            swipeStartsInShelfAvoidBand(startInRoot, band)
        }
    }

    if (pageRendered) {
        ImmersiveTheme(base = colors.base) {
            Box(modifier = Modifier.fillMaxSize()) {
                // 背景：渐变底 + 两枚径向光斑，随 presence 交叉淡入/淡出；只在播放且可见时推进
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = presence.value.coerceIn(0f, 1f) }
                ) {
                    FlowCoverBackdrop(
                        baseColor = backdropBaseColor,
                        paletteColors = backdropPalette,
                        playing = isPlaying && visible,
                        trackKey = trackKey,
                        paletteTrackKey = paletteTrackKey,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // 交互层与内容层：除共享封面外整体随 presence 淡入淡出
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 除封面与按钮外的所有位置（含倒影/信息条/背景）都算空白，唱片架与沉浸歌词两态都生效：
                        // 当前播放封面未居中时双击回中，已居中（或沉浸态，封面恒为当前曲）时双击切换红心；
                        // 封面与按钮会消费触摸，不会冒泡到这里
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (queueBlankDoubleTapTogglesLike(latestLyricsMode, latestCurrentCoverCentered)) {
                                        latestOnToggleLike()
                                    } else {
                                        recenterRequest++
                                    }
                                }
                            )
                        }
                        // Initial 阶段只观察不消费：任何触摸都重置静置计时，并按落点记录控制条靠左还是靠右
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    interactionChannel.trySend(Unit)
                                    barInteractionChannel.trySend(Unit)
                                    val down = event.changes.firstOrNull { !it.previousPressed && it.pressed }
                                    if (down != null) {
                                        onControlsSideChange(down.position.x > size.width / 2f)
                                    }
                                }
                            }
                        }
                        // 全屏层（唱片架/沉浸）横滑收起：3.5.25 起滑动方向决定停靠侧——
                        // 右→左滑收成左侧边栏、左→右滑收成右侧边栏，宿主经 onFullscreenCollapseSwipeByDirection
                        // 把方向写入既有侧边栏位置设置后走原有收起路径（容器按新停靠侧对齐，位移与目标侧一致）。
                        // 封面避让：中心卡片/沉浸居中封面矩形内起手不拦截，封面自身拖动/点击照常；
                        // 方向一确定（过 slop 的明确横向移动，左右均可）立即认领并消费，唱片架翻页/歌词滚动不被延迟；
                        // 位移或松手速度任一达到阈值才收起（阈值按方向镜像），轻微滑动与竖向滑动不触发；侧边停靠层不注册本手势
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial
                                )
                                if (!latestCollapseSwipeEnabled || !collapseSwipeStable()) {
                                    return@awaitEachGesture
                                }
                                // 起手点换算到 root 坐标后做冲突区域避让（唱片架整条避让带 / 沉浸封面矩形）
                                val startInRoot = down.position + swipeLayerOriginInRoot
                                if (swipeStartHitsConflictZone(startInRoot)) {
                                    return@awaitEachGesture
                                }
                                // 方向锁定：过 slop 的明确左向或右向横移都认领；竖向在方向确定那一刻放行，
                                // 不消费任何事件，原有手势立即接管
                                val claimed = trackDirectionalSwipe(
                                    down = down,
                                    pass = PointerEventPass.Initial,
                                    respectDescendantConsumption = false,
                                    shouldClaim = {
                                        it == SwipeDirectionIntent.Left || it == SwipeDirectionIntent.Right
                                    }
                                ) ?: return@awaitEachGesture
                                val releaseVelocityX = claimed.tracker.calculateVelocity().x
                                val towardLeft = claimed.totalDx < 0f
                                if (isFullscreenCollapseSwipeDirectional(
                                        totalDx = claimed.totalDx,
                                        releaseVelocityX = releaseVelocityX,
                                        panelWidthPx = size.width.toFloat(),
                                        towardLeft = towardLeft
                                    )
                                ) {
                                    val directional = latestOnCollapseSwipeByDirection.value
                                    if (directional != null) {
                                        directional(
                                            if (towardLeft) SwipeDirectionIntent.Left else SwipeDirectionIntent.Right
                                        )
                                    } else {
                                        latestOnCollapseSwipe.value?.invoke()
                                    }
                                }
                            }
                        }
                        // 侧边停靠层（唱片架/沉浸）滑向全屏：展开方向按当前停靠侧镜像（3.5.25）——
                        // 停靠左侧右滑展开（3.5.21 原方向），停靠右侧左滑展开；回全屏不改写停靠侧，保持该侧与形态。
                        // 冲突区域（封面中心卡/沉浸居中封面）内起手不拦截，封面翻页与点击照常；
                        // 其余区域整面板可起手，方向确定后立即分流，竖向与点击照常透传
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial
                                )
                                if (!latestExpandSwipeEnabled || !collapseSwipeStable()) {
                                    return@awaitEachGesture
                                }
                                // 冲突区域（唱片架整条避让带 / 沉浸封面矩形）内起手不拦截，封面翻页与点击照常
                                val startInRoot = down.position + swipeLayerOriginInRoot
                                if (swipeStartHitsConflictZone(startInRoot)) {
                                    return@awaitEachGesture
                                }
                                // 展开方向按当前停靠侧镜像：停靠左侧认领右向、停靠右侧认领左向
                                val claimed = trackDirectionalSwipe(
                                    down = down,
                                    pass = PointerEventPass.Initial,
                                    respectDescendantConsumption = false,
                                    shouldClaim = { it == latestExpandClaimIntent.value }
                                ) ?: return@awaitEachGesture
                                val releaseVelocityX = claimed.tracker.calculateVelocity().x
                                if (isFullscreenExpandSwipeDirectional(
                                        totalDx = claimed.totalDx,
                                        releaseVelocityX = releaseVelocityX,
                                        panelWidthPx = size.width.toFloat(),
                                        panelAtStart = latestPanelAtStart.value
                                    )
                                ) {
                                    latestOnCollapseSwipe.value?.invoke()
                                }
                            }
                        }
                        // 本层原点换算：封面避让矩形是 root 坐标，起手点需要加上本层偏移
                        .onGloballyPositioned { swipeLayerOriginInRoot = it.boundsInRoot().topLeft }
                ) {
                    val topSafeInsets = WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top)

                    // 内容安全区：下方手势条与上方状态栏都不参与底栏/顶栏列高，纯歌词态按此区域真正上下居中
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(topSafeInsets)
                            .padding(bottom = melodiaNavigationBarBottomPadding())
                    ) {
                        val maxW = maxWidth
                        val maxH = maxHeight
                        // 六形态分层：侧边停靠层（面板存在且非全屏）与全屏层各自维护状态，
                        // 但侧边↔全屏过渡使用宿主同一条全屏进度，避免容器宽度与内容各自跑一套弹簧导致抖动/跳变
                        val hasDockToggle = onToggleSidebarFullscreen != null
                        val hostSideDocked = panelSideDocked
                        val hostFullscreenProgress = layerFullscreenProgress?.invoke()?.coerceIn(0f, 1f)
                        // dockT = 0 侧边停靠层（封面在上、歌词在下）→ 1 全屏层（封面在侧、歌词在另一侧）。
                        // 侧边沉浸稳定时宿主进度恒为 0，因此只走停靠几何，绝不会被全屏尺寸撑开。
                        // 竖屏（横屏之外）不锁 dockT：进度仍由宿主驱动，过渡曲线与插值公式保持原样，
                        // 侧边布局通过「布局宽度按侧边栏状态连续收口」实现，不冻结过渡。
                        val dockT = when {
                            hostFullscreenProgress != null -> hostFullscreenProgress
                            hostSideDocked -> 0f
                            else -> 1f
                        }
                        val isPortrait = rememberMelodiaOrientationClass() != MelodiaOrientationClass.Landscape
                        val sidebarWidth = rememberMelodiaPlayerPanelWidth()
                        val layoutW = queueLayoutWidth(isPortrait, maxW, sidebarWidth, dockT)
                        val panelAtStart = LocalMelodiaPlayerPanelAtStart.current
                        // 停靠稳定端点快照：容器宽度在侧边↔全屏过渡中连续变大，横屏若用过渡中的 layoutW
                        // 计算「侧边居中」端点，端点会被拖向全屏中心，封面表现为先右移向中间、再折回左侧。
                        // 停靠态（dockT≈0）时容器宽就是停靠宽，把宽与封面尺寸冻结为快照；过渡全程
                        // 侧边端与全屏端使用同一套端点几何，只由 dockT 一条插值驱动
                        var dockedRestWidth by remember { mutableStateOf<Dp?>(null) }
                        var dockedRestCoverSize by remember { mutableStateOf<Dp?>(null) }
                        // 停靠态的侧边布局列宽快照：侧边端点与列位置都用它，过渡中不读实时容器宽
                        var dockedRestLayoutWidth by remember { mutableStateOf<Dp?>(null) }
                        // 快照只在「宿主确实处于侧边停靠」时写入（hostSideDocked）：
                        // 进入全屏沉浸的首帧，宿主容器因 edge-to-edge 沉浸直接钉在全屏宽，而 dockT 仍≈0
                        // （容器宽进度与 dockT 不同源、不同帧）——若无此守卫，快照会在该帧被全屏宽污染，
                        // 之后全屏沉浸→侧边的回程全程按全屏宽居中，封面表现为「闪到屏幕中间」（3.5.15 真凶）。
                        // isSidebarFullscreen 在该帧已为 true，hostSideDocked 为 false，正好挡住污染帧
                        val persistedDockedPanelWidthDp = persistedDockedPanelWidth.dp
                        // 侧边端宽度兜底链（沉浸与唱片架同一套）：停靠快照 → 持久化上次停靠宽 →
                        // 宿主停靠宽提示 → 面板默认停靠宽。每一级都做可信度校验（≤ 面板默认停靠宽 + 余量），
                        // 全屏宽（快照被污染帧写入、或 hint 误传全屏宽）一律视为不可用逐级跳过，
                        // 绝不让侧边端取到全屏宽按全屏居中
                        val dockedWidthFallback = queueDockedColumnWidthFallback(maxW, sidebarWidth)
                        val dockedLayoutWidth = resolveDockedLayoutWidth(
                            dockedRestWidth,
                            persistedDockedPanelWidthDp,
                            dockedPanelWidthHint,
                            maxW,
                            dockedWidthFallback
                        )
                        // 侧边端用的是「侧边布局列宽」（停靠时 min(容器宽, 面板宽)，与唱片架列同一来源
                        // queueLayoutWidth(..., 0f)），不是面板容器原始宽：快照 → 持久化停靠宽 → 停靠宽提示
                        // （面板宽，与停靠列宽一致）→ 面板默认停靠宽兜底
                        val dockedColumnWidth = resolveDockedLayoutWidth(
                            dockedRestLayoutWidth,
                            persistedDockedPanelWidthDp,
                            dockedPanelWidthHint,
                            maxW,
                            dockedWidthFallback
                        )
                        // 全屏端稳定宽度：宿主传入的最终铺开宽度（未指定时退化为当前布局宽）
                        val fullLayoutWidth = if (fullscreenLayoutWidth.isSpecified) {
                            fullscreenLayoutWidth
                        } else {
                            layoutW
                        }
                        val widthPinnedByEdgeToEdgeLyrics = isSidebarFullscreen && lyricsMode
                        // 宽度相关度量全部连续插值，避免过渡经过 600dp 阈值时几何来源瞬间切换造成跳变。
                        // 3.5.28：进度源与封面/歌词盒同一套冻结端点 dockT 插值——钉宽帧实时 layoutW
                        // 阶跃满宽不再让 wideProgress 及派生边距阶跃（首末帧与静止态逐 dp 等于旧值）
                        val wideProgressWidth = queueWideProgressLayoutWidth(
                            widthPinned = widthPinnedByEdgeToEdgeLyrics,
                            dockT = dockT,
                            liveLayoutWidth = layoutW,
                            dockedEndpointWidth = queueLayoutWidth(isPortrait, dockedColumnWidth, sidebarWidth, 0f),
                            fullscreenEndpointWidth = queueLayoutWidth(isPortrait, fullLayoutWidth, sidebarWidth, 1f)
                        )
                        val wideProgress = ((wideProgressWidth - 560.dp) / 80.dp).coerceIn(0f, 1f)
                        val sidePadding = lerpDp(10.dp, 16.dp, wideProgress)
                        val coverGap = lerpDp(18.dp, 28.dp, wideProgress)
                        val coverLeftInset = lerpDp(52.dp, 68.dp, wideProgress)
                        // 全屏层：封面尺寸直接复用唱片架封面同一口径（同一可用区域下与唱片架封面完全一致）
                        val shelfFlowHeight = (
                            maxH - QueueTopBarReserve - QueueMiniLyricBlockHeight - QueueBottomBarReserve
                            ).coerceAtLeast(1.dp)
                        // 侧边层：封面按面板尺寸水平居中靠上；顶部按钮到下间距与封面到下方歌词间距相等
                        val dockCoverSize = minOf(layoutW - sidePadding * 2, maxH * 0.36f, 260.dp)
                            .coerceAtLeast(72.dp)
                        val topBarButtonsBottom = FullPlayerTopBarTopInset + FullPlayerTopBarButtonSize
                        val dockCoverTop = topBarButtonsBottom + MelodiaSpacing.md
                        // 全屏稳定端点矩形快照：由 QueueFullscreenCoverRectFreezer 管理（见其文档），
                        // 按横竖屏区分：旋转后旧快照作废，回退到实时值重算，避免把另一方向的几何带过来
                        val fullRectFreezer = remember(isPortrait) { QueueFullscreenCoverRectFreezer() }
                        SideEffect {
                            if (dockT <= 0.001f && hostSideDocked) {
                                dockedRestWidth = maxW
                                dockedRestCoverSize = dockCoverSize
                                dockedRestLayoutWidth = layoutW
                            }
                        }                        // 停靠宽持久化（真侧边停靠且值变化时才写）：快照是进程内状态，
                        // 进程结束/首装后首次以全屏沉浸态组合时快照缺失，用上次记录的停靠宽兜底
                        LaunchedEffect(hostSideDocked, dockT <= 0.001f, layoutW) {
                            if (hostSideDocked && dockT <= 0.001f && persistedDockedPanelWidthDp != layoutW) {
                                settingsPreferences.saveDockedPanelWidth(layoutW.value)
                            }
                        }
                        // 快照缺失（首次以全屏态组合，从未见过 dockT≈0）时按停靠列宽推导停靠封面尺寸，
                        // 不退回用全屏实时宽算出的 dockCoverSize——窄面板上两者不相等
                        val dockedCoverSizeStable = dockedRestCoverSize ?: queueDockedCoverSize(dockedColumnWidth, maxH)
                        // 侧边沉浸稳定态：封面与下方歌词整体再下移一点（竖屏全屏仍以原停靠基准计算，不受影响）
                        val sideImmersiveCoverTop = dockCoverTop + SideDockedImmersiveCoverShift
                        val dockLyricsTop = dockCoverTop + dockCoverSize + MelodiaSpacing.md
                        // 侧边端歌词几何用冻结的停靠封面尺寸：过渡中 dockCoverSize 随容器宽变大，
                        // 直接使用会让侧边端点跟着漂、回程收尾时歌词位置不一致
                        val sideImmersiveLyricsTop = sideImmersiveCoverTop + dockedCoverSizeStable + MelodiaSpacing.md
                        val sideImmersiveLyricsHeight =
                            (maxH - sideImmersiveLyricsTop - QueueBottomBarReserve).coerceAtLeast(80.dp)
                        val dockLyricsWidth = (layoutW - sidePadding * 2).coerceAtLeast(1.dp)
                        // 侧边字号拟合使用稳定侧边端点几何（不随 dockT 过渡逐帧变化），避免过渡期每帧重跑字号拟合。
                        // 3.5.28：宽度来源从实时容器宽改为冻结停靠列宽——钉宽帧实时宽阶跃满宽不再让
                        // 侧边字号拟合宽度/高度阶跃（沉浸展开首帧字号跳变的来源）；静止停靠两端点值与旧实现逐 dp 相等
                        val sideLayoutW = queueLayoutWidth(isPortrait, dockedColumnWidth, sidebarWidth, 0f)
                        val sideWideProgress = ((sideLayoutW - 560.dp) / 80.dp).coerceIn(0f, 1f)
                        val sideHorizontalPadding = lerpDp(6.dp, 12.dp, sideWideProgress)
                        val sideDockCoverSize = minOf(
                            sideLayoutW - sideHorizontalPadding * 2,
                            maxH * 0.36f,
                            260.dp
                        ).coerceAtLeast(72.dp)
                        val sideImmersiveLyricsHeightStable = (
                            maxH - (
                                dockCoverTop + SideDockedImmersiveCoverShift +
                                    sideDockCoverSize + MelodiaSpacing.md
                                ) - QueueBottomBarReserve
                            ).coerceAtLeast(80.dp)
                        val dockLyricsWidthStable = (sideLayoutW - sideHorizontalPadding * 2)
                            .coerceAtLeast(1.dp)
                        // 停靠端沉浸盒宽（冻结停靠列宽口径，sidePadding 10/16 与 dockLyricsWidth 同式）：
                        // 静止停靠与实时 dockLyricsWidth 逐 dp 相等；钉宽过渡帧用它做歌词盒宽/列宽插值的
                        // 停靠端点，实时容器宽阶跃满宽不再污染任何端点（3.5.29）
                        val dockedEndImmersiveBoxWidth = (
                            sideLayoutW - lerpDp(10.dp, 16.dp, sideWideProgress) * 2
                            ).coerceAtLeast(1.dp)
                        // 列的水平位置两端都由冻结宽推出、过渡中按 dockT 插值，全程不读实时容器宽：
                        // 全屏沉浸 edge-to-edge 让宽在切换瞬间直接跳满，而 dockT 仍接近 0，
                        // 按实时容器宽居中会把整列（含封面）先拖向屏幕中心再折回（去/回程对称出现）。
                        // 两端偏移与列宽都出自唱片架同一套 queueLayoutWidth/queueLayoutLeft 居中规则：
                        // 停靠端 = 停靠容器宽内的停靠列位置，全屏端 = 全屏容器宽内的全屏列位置；
                        // 横屏列恒贴容器左侧（queueLayoutLeft 横屏恒 0），两端偏移均为 0，退化为原路径。
                        // 全屏端容器宽取冻结值（面板宿主 = 稳定铺开宽、手机 overlay = 恒定容器宽），
                        // 列偏移与 3.5.12 静止实时值逐 dp 相等；铺开列宽（fullLayoutWidth）只用于列内居中，
                        // 不再兼任列偏移分母——否则手机全屏 overlay 的列偏移恒为 0、整列左偏（3.5.15 回归）。
                        // 3.5.26：钉宽帧（edge-to-edge 沉浸把容器钉在全屏宽、dockT 仍在动画）下右停靠的
                        // 停靠端按停靠边缘锚定（queueDockedEdgeAnchorOffset），左停靠与静止态逐 dp 等于旧路径
                        val layoutLeft = queueImmersiveLayoutLeft(
                            isPortrait = isPortrait,
                            panelAtStart = panelAtStart,
                            widthPinnedByEdgeToEdgeLyrics = widthPinnedByEdgeToEdgeLyrics,
                            liveMaxWidth = maxW,
                            dockedLayoutWidth = dockedLayoutWidth,
                            dockedColumnWidth = dockedColumnWidth,
                            fullscreenLayoutWidth = fullscreenLayoutWidth,
                            sidebarWidth = sidebarWidth,
                            dockT = dockT
                        )
                        val fullWideProgress = ((fullLayoutWidth - 560.dp) / 80.dp).coerceIn(0f, 1f)
                        val coverLeftInsetStable = lerpDp(52.dp, 68.dp, fullWideProgress)
                        // 竖屏全屏沿用侧边竖排几何（封面在上、歌词在下），只随布局宽度放宽，不套用横屏左右分栏
                        val fullCoverSize = if (isPortrait) {
                            dockCoverSize
                        } else {
                            queueShelfCoverSize(fullLayoutWidth, shelfFlowHeight)
                        }
                        val fullCoverTop = queueFullscreenCoverTop(
                            isPortrait = isPortrait,
                            maxHeight = maxH,
                            fullCoverSize = fullCoverSize,
                            dockCoverTop = dockCoverTop
                        )
                        // 全屏端封面矩形：单一冻结来源。全屏态自身渲染与过渡插值读同一份冻结矩形
                        // （同一来源计算一次），回程不得重新推导。
                        // 3.5.10 的「稳定态走实时值、过渡走快照」是两条路径：回程触发瞬间 dockT 仍为 1
                        // 而容器输入已阶跃，实时路径先渲染出与全屏静止末帧不重合的矩形、下一帧又跳回
                        // 快照值——封面先飘一段再折回。改为始终读冻结矩形（稳定期间逐帧刷新，
                        // 滞后一帧无感），回程第 0 帧与全屏静止矩形完全一致（< 0.5dp）
                        val computeFullRect = {
                            queueFullscreenCoverRect(
                                isPortrait = isPortrait,
                                panelAtStart = panelAtStart,
                                fullLayoutWidth = fullLayoutWidth,
                                fullCoverSize = fullCoverSize,
                                fullCoverTop = fullCoverTop,
                                coverLeftInset = coverLeftInsetStable
                            )
                        }
                        // 全屏态自身渲染与过渡插值读同一份冻结矩形（冻结器统一管理刷新/沿用/换侧规则）
                        val fullRect = fullRectFreezer.resolve(dockT, panelAtStart) { computeFullRect() }
                        val fullLyricsStartRel = if (isPortrait) {
                            sidePadding
                        } else if (panelAtStart) {
                            coverLeftInset + fullRect.size + coverGap
                        } else {
                            sidePadding
                        }
                        val fullLyricsWidthRel = if (isPortrait) {
                            dockLyricsWidth
                        } else if (panelAtStart) {
                            (layoutW - fullLyricsStartRel - sidePadding).coerceAtLeast(1.dp)
                        } else {
                            (layoutW - coverLeftInset - fullRect.size - coverGap - sidePadding)
                                .coerceAtLeast(1.dp)
                        }
                        val horizontalPadding = lerpDp(6.dp, 12.dp, wideProgress)
                        // 全屏沉浸歌词盒仍占满内容高（垂直居中于封面中心，即满屏中轴）；
                        // 竖屏全屏沿用停靠竖排但封面整体下移，歌词盒随封面一起下移；
                        // 字号推导：竖屏全屏用专属 1/2 比例，横屏/车机仍用通用 2/3
                        val fullLyricsTop = if (isPortrait) {
                            dockLyricsTop + PortraitFullscreenImmersiveCoverShift
                        } else {
                            alignedLyricsBoxTop(
                                coverTargetTop = fullRect.top,
                                coverSize = fullRect.size,
                                lyricsBoxHeight = maxH
                            )
                        }
                        val fullLyricsHeight = if (isPortrait) {
                            (maxH - fullLyricsTop - QueueBottomBarReserve).coerceAtLeast(80.dp)
                        } else {
                            maxH
                        }
                        // 统一元素位置插值：封面、歌词、控制栏全部读取同一份 dockT 与连续宽度度量，
                        // 切换瞬间不重置中间值；侧边稳定时 dockT=0 自动退化为旧版「封面在上、歌词在下」布局。
                        // 封面矩形两端都用冻结快照、走同一条插值函数：去程与回程轨迹完全重合，
                        // 回程第 0 帧与全屏静止矩形重合，中间不出现向左/向右的额外位移或闪跳。
                        // 侧边端封面在侧边布局列宽（dockedColumnWidth）内居中，与唱片架居中卡同一容器
                        // 宽度来源与居中规则（横屏列宽==容器宽，退化为原停靠容器居中）；竖屏列位置由
                        // queueImmersiveLayoutLeft 在冻结端点间按 dockT 插值提供，不读实时容器宽。
                        // 全屏端仍只用 fullscreenLayoutWidth，两侧互不串用
                        val dockedRect = QueueCoverRect(
                            left = queueDockedCoverLeftRel(dockedColumnWidth, dockedCoverSizeStable),
                            top = sideImmersiveCoverTop,
                            size = dockedCoverSizeStable
                        )
                        val coverRect = queueCoverRectAt(dockedRect, fullRect, dockT)
                        val geometryCoverSize = coverRect.size
                        val geometryCoverTop = coverRect.top
                        val geometryLyricsHeight = lerpDp(sideImmersiveLyricsHeight, fullLyricsHeight, dockT)
                        val geometryLyricsTop = lerpDp(sideImmersiveLyricsTop, fullLyricsTop, dockT)
                        val geometry: QueueLayerGeometry = QueueLayerGeometry(
                            coverSize = geometryCoverSize,
                            coverTargetLeft = layoutLeft + coverRect.left,
                            coverTargetTop = geometryCoverTop,
                            lyricsBoxTop = geometryLyricsTop,
                            lyricsBoxHeight = geometryLyricsHeight,
                            lyricsBoxStart = layoutLeft + lerpDp(sidePadding, fullLyricsStartRel, dockT),
                            // 3.5.29 停靠端点用冻结停靠列宽盒宽（dockedEndImmersiveBoxWidth，与实时
                            // dockLyricsWidth 静止态逐 dp 相等）：钉宽展开触发帧（dockT≈0 且容器已钉满）
                            // 不再把全屏宽写进 stableImmersiveWidthState（歌词舞台测量宽），展开过渡期
                            // 持有的测量宽 = 停靠值，与收缩过渡期持有全屏值互为镜像；两端 settled 写入值
                            // 与旧实现逐 dp 相等，收缩路径不变
                            lyricsColumnWidth = lerpDp(dockedEndImmersiveBoxWidth, fullLyricsWidthRel, dockT) -
                                horizontalPadding * 2
                        )
                        val coverSize = geometry.coverSize
                        val coverTargetLeft = geometry.coverTargetLeft
                        val coverTargetTop = geometry.coverTargetTop
                        val lyricsBoxTop = geometry.lyricsBoxTop
                        val lyricsBoxHeight = geometry.lyricsBoxHeight
                        val lyricsBoxStart = geometry.lyricsBoxStart
                        val lyricsColumnWidth = geometry.lyricsColumnWidth
                        // 圆角唯一来源：唱片架中心卡 / 沉浸封面 / 过渡中间帧 / 普通播放页封面共用 CoverFlowCorner
                        val coverShape = RoundedCornerShape(CoverFlowCorner)
                        val coverOutlineColor = MelodiaColors.Outline
                        // 平移/层间过渡期间沿用稳定端点的测量宽度，避免每帧按中间宽度重算字号造成抖动；
                        // 到位后再落成目标排版；可用宽度变化（分屏/拖拽分隔条/窗口拉伸）时随实际约束重置，
                        // 直接由歌词区实际宽度驱动，不依赖窗口级尺寸信号
                        val dockSettled = dockT <= 0.001f || dockT >= 0.999f
                        val stableImmersiveWidthState = remember(maxW) {
                            mutableStateOf(lyricsColumnWidth)
                        }
                        if (dockSettled) stableImmersiveWidthState.value = lyricsColumnWidth
                        val lyricMeasureContentWidth = stableImmersiveWidthState.value
                        val morphRead: () -> Float = {
                            if (motion.enabled) morph.value else if (lyricsMode) 1f else 0f
                        }
                        LaunchedEffect(visible, hostSideDocked, lyricsMode, isSidebarFullscreen) {
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "MelodiaPresentation",
                                    "render branch=${if (hostSideDocked) "side-docked" else "fullscreen"} visible=$visible lyricsMode=$lyricsMode morph=${morphRead().coerceIn(0f, 1f)} isPanelFullscreen=$isSidebarFullscreen queueLayerComposed=$queueLayerComposed coverSize=$coverSize lyricsTop=$lyricsBoxTop lyricsHeight=$lyricsBoxHeight"
                                )
                            }
                        }
                        val currentFullText = fullLyrics.getOrNull(currentLyricIndex)?.text?.ifBlank { "♪" } ?: ""
                        val nextFullText: String? = (
                            if (currentLyricIndex < 0) fullLyrics.firstOrNull()
                            else fullLyrics.getOrNull(currentLyricIndex + 1)
                            )?.text?.ifBlank { "♪" }
                        val fontScale = lyricsStyle?.fontScale ?: 1f
                        // 侧边停靠沉浸回归旧版布局：歌词在封面下方、占用剩余高度，字号按旧版文本宽度自适应；
                        // 全屏沉浸保持固定字号（高度上限与可用宽度 ÷ 11 取较小值），并能与侧边态连续插值过渡。
                        // 仅在 dockT < 0.999（侧边或过渡中）计算侧边字号；全屏稳定态直接取 full 字号，避免每句白算两次拟合
                        val sideFontActive = dockT < 0.999f
                        val sideMainFontSp: Float? = remember(
                            sideFontActive,
                            currentFullText,
                            dockLyricsWidthStable,
                            sideImmersiveLyricsHeightStable,
                            sideHorizontalPadding,
                            density,
                            lyricMeasurer,
                            lyricsFont,
                            effectiveLyricTextSize,
                            fontScale
                        ) {
                            if (!sideFontActive) {
                                null
                            } else {
                                computeSideLyricFontSize(
                                    text = currentFullText,
                                    visibleWidth = dockLyricsWidthStable,
                                    visibleHeight = sideImmersiveLyricsHeightStable,
                                    horizontalPadding = sideHorizontalPadding,
                                    density = density,
                                    measurer = lyricMeasurer,
                                    lyricsFont = lyricsFont,
                                    fontSizeSetting = effectiveLyricTextSize,
                                    fontScale = fontScale
                                )
                            }
                        }
                        val sideNextOwnFontSp: Float? = remember(
                            sideFontActive,
                            nextFullText,
                            dockLyricsWidthStable,
                            sideImmersiveLyricsHeightStable,
                            sideHorizontalPadding,
                            density,
                            lyricMeasurer,
                            lyricsFont,
                            effectiveLyricTextSize,
                            fontScale
                        ) {
                            if (!sideFontActive) {
                                null
                            } else {
                                nextFullText?.let { text ->
                                    computeSideLyricFontSize(
                                        text = text,
                                        visibleWidth = dockLyricsWidthStable,
                                        visibleHeight = sideImmersiveLyricsHeightStable,
                                        horizontalPadding = sideHorizontalPadding,
                                        density = density,
                                        measurer = lyricMeasurer,
                                        lyricsFont = lyricsFont,
                                        fontSizeSetting = effectiveLyricTextSize,
                                        fontScale = fontScale
                                    )
                                }
                            }
                        }
                        val sideNextFontSp = sideMainFontSp?.let {
                            resolveSidePreviewLyricFontSize(it, sideNextOwnFontSp)
                        }
                        val fullContentWidth = (fullLyricsWidthRel - horizontalPadding * 2)
                            .coerceAtLeast(1.dp)
                        // 全屏沉浸固定字号：高度上限来自封面高（竖屏全屏为 1/2，横屏/车机为 2/3），
                        // 宽度上限保证单行约 11 个字（可用宽度 ÷ 11），两者取较小值并不低于最小字号；
                        // 直接按歌词区实际可用宽度重算，分屏/拖拽分隔条连续改宽时立即生效
                        val fullFixedMainFontSp = remember(
                            fullCoverSize,
                            fullContentWidth,
                            density,
                            isPortrait
                        ) {
                            immersiveLyricFixedFontSp(
                                blockHeight = if (isPortrait) {
                                    portraitFullscreenImmersiveLyricBlockHeight(fullCoverSize)
                                } else {
                                    immersiveLyricBlockHeight(fullCoverSize)
                                },
                                contentWidth = fullContentWidth,
                                fontScale = density.fontScale
                            )
                        }

                        val fullContentWidthPx = remember(fullContentWidth, density) {
                            with(density) { fullContentWidth.toPx() }
                        }
                        // 全屏超长句：固定字号单行放不下先缩 3 个字号再试（不低于最小字号），仍放不下保持单行横向缓滚
                        val fullMainLayout = remember(
                            currentFullText,
                            fullFixedMainFontSp,
                            fullContentWidthPx,
                            lyricsFont,
                            lyricMeasurer
                        ) {
                            chooseFullImmersiveLyricLayout(
                                fixedFontSp = fullFixedMainFontSp,
                                minFontSp = ImmersiveLyricMinFontSp,
                                singleLineFitsAt = { fontSizeSp ->
                                    val layout = lyricMeasurer.measure(
                                        text = currentFullText.ifBlank { "♪" },
                                        style = androidx.compose.ui.text.TextStyle(
                                            fontSize = fontSizeSp.sp,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                            fontFamily = lyricsFont
                                        ),
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                                        softWrap = false,
                                        maxLines = 1
                                    )
                                    layout.size.width <= fullContentWidthPx + 0.5f
                                }
                            )
                        }
                        // 全屏（横竖屏一致）固定字号 + 单行；侧边停靠仍由 sideMainFontSp 自适应
                        val fullMainFontSp = fullMainLayout.fontSizeSp
                        // 当前句 = 下一句 × 1.8（长句缩字号时两句同步保持同一比例）
                        val fullNextFontSp = immersiveLyricNextFontSp(fullMainFontSp)
                        val dockProgress = dockT.coerceIn(0f, 1f)
                        val bigMainFontSp = if (sideMainFontSp == null) {
                            fullMainFontSp
                        } else {
                            sideMainFontSp + (fullMainFontSp - sideMainFontSp) * dockProgress
                        }
                        val bigNextFontSp = if (sideNextFontSp == null) {
                            fullNextFontSp
                        } else {
                            sideNextFontSp + (fullNextFontSp - sideNextFontSp) * dockProgress
                        }
                        // 侧边沉浸保持旧版自适应排版，不启用横向缓滚；全屏沉浸与唱片架迷你歌词启用
                        val mainMarqueeEnabled = !(hostSideDocked && lyricsMode)

                        // 共享歌词元素几何：唱片架迷你歌词矩形 ↔ 沉浸歌词盒，按同一 morph 进度二维插值
                        val miniLyricLeft = layoutLeft + MelodiaSpacing.xl
                        val miniLyricTop = QueueTopBarReserve + MelodiaSpacing.sm
                        val miniLyricWidth = (layoutW - MelodiaSpacing.xl * 2).coerceAtLeast(1.dp)
                        val miniLyricHeight = 66.dp
                        val immersiveLyricLeft = lyricsBoxStart
                        val immersiveLyricTop = lyricsBoxTop
                        // 3.5.28 沉浸歌词盒宽（queueImmersiveLyricsBoxWidth）：右停靠横屏镜像左停靠语义，
                        // 右边距 = coverLeftInset+封面+gap 与左停靠左边距同源，可用宽度两侧一致、
                        // 文字视觉中心互为镜像（修「右停靠沉浸歌词太靠右」）；停靠端用冻结停靠列宽推导
                        // （sideLayoutW 已是冻结停靠列宽，钉宽帧首帧盒宽不阶跃），字号分母 fullLyricsWidthRel 不变；
                        // 3.5.29 左停靠钉宽帧同样走冻结端点插值（widthPinned 门控，见函数注释）
                        val immersiveLyricWidth = queueImmersiveLyricsBoxWidth(
                            isPortrait = isPortrait,
                            panelAtStart = panelAtStart,
                            widthPinned = widthPinnedByEdgeToEdgeLyrics,
                            dockT = dockT,
                            legacyWidth = layoutLeft + layoutW - lyricsBoxStart - sidePadding,
                            dockedEndBoxWidth = dockedEndImmersiveBoxWidth,
                            fullEndBoxWidth = fullLyricsWidthRel
                        )
                        val immersiveLyricHeight = lyricsBoxHeight

                        // 唱片架顶部歌词点击热区宽度：贴当前句文字实际占用的宽度（与共享歌词层同一字号/字重/字体测量），
                        // 不再整条可点。左右各留 8dp 余量、下限 120dp 保证短句可点、上限不超过迷你歌词矩形宽
                        // （超长句横向缓滚时热区等于矩形全宽）
                        val shelfLyricText = fullLyrics.getOrNull(currentLyricIndex)?.text?.ifBlank { "♪" } ?: "♪"
                        val miniLyricHitWidth = remember(shelfLyricText, lyricsFont) {
                            val measured = lyricMeasurer.measure(
                                text = AnnotatedString(shelfLyricText),
                                style = TextStyle(
                                    fontSize = MiniLyricFontSize,
                                    lineHeight = (MiniLyricFontSize.value * 1.32f).sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = lyricsFont
                                ),
                                maxLines = 1,
                                softWrap = false
                            ).size.width
                            (with(density) { measured.toDp() } + 16.dp)
                                .coerceAtLeast(120.dp)
                                .coerceAtMost(miniLyricWidth)
                        }

                        // 唱片架/沉浸共用的统一内容容器：顶部歌词与下方封面流/歌曲信息同处一个
                        // 可裁剪内容层，共用同一套位移（根节点下滑 translationY）与裁剪规则，不再让歌词像独立浮层。
                        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                        // 共享歌词元素：与下方内容列同处一个内容容器；先绘制歌词、再绘制封面流/信息，
                        // 让它成为内容层的最底层而不是浮在整页之上的独立可点击叠加层。
                        // 唯一一个 FullScreenLyricsStage 节点：在唱片架迷你歌词矩形与沉浸歌词盒之间
                        // 随 morph 连续插值位置/宽高/字号/行距/逐字整句，不做两套实现交接
                        QueueLyricsStageMorph(
                            lyrics = fullLyrics,
                            currentIndex = currentLyricIndex,
                            isLoading = isFullLyricsLoading,
                            highlightColor = highlightColor,
                            sungColor = sungColor,
                            translationColor = translationColor,
                            romanizationColor = romanizationColor,
                            currentPositionProvider = lyricPositionProvider,
                            fontSize = effectiveLyricTextSize,
                            lyricsStyle = lyricsStyle,
                            secondaryMode = fullScreenLyricSecondaryMode,
                            isPlaying = isPlaying,
                            horizontalPadding = horizontalPadding,
                            panelWidth = lyricMeasureContentWidth,
                            morphProgress = morphRead,
                            presenceProvider = { presence.value },
                            shelfFontSp = MiniLyricFontSize.value,
                            immersiveFontSp = bigMainFontSp,
                            immersiveNextFontSp = bigNextFontSp,
                            marqueeEnabled = mainMarqueeEnabled,
                            previewSecondaryEnabled = !isPortrait && dockT >= 0.999f,
                            miniLeft = miniLyricLeft,
                            miniTop = miniLyricTop,
                            miniWidth = miniLyricWidth,
                            miniHeight = miniLyricHeight,
                            immersiveLeft = immersiveLyricLeft,
                            immersiveTop = immersiveLyricTop,
                            immersiveWidth = immersiveLyricWidth,
                            immersiveHeight = immersiveLyricHeight
                        )

                        // 唱片架态：顶栏下方迷你歌词命中区 + 居中 cover flow；迷你歌词文字由同层共享歌词元素绘制。
                        // 命中区位于内容列中并绘制在共享歌词层之上，任何点击都先落到这里而不是被歌词层截获
                        if (queueLayerComposed) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    // 3.5.23 手势对称性修复：唱片架列（含 cover flow 的 draggable/tap 手势层）
                                    // 铺满整个面板宽，不再收窄为居中布局列——竖屏全屏布局列只有面板 62%，
                                    // 列外（面板左右两缘）没有任何子节点承接事件，避让带内列外起手没人接、
                                    // 带外列外起手被收起/展开手势认领，同一纵向高度左右行为不对称。
                                    // 布局几何（封面尺寸/边缘淡出）仍按 layoutW 布局列宽计算，视觉不变
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .graphicsLayer {
                                        alpha = ((1f - morph.value * 2.2f).coerceIn(0f, 1f) *
                                            presence.value.coerceIn(0f, 1f))
                                    }
                            ) {
                                Spacer(modifier = Modifier.height(QueueTopBarReserve))
                                // 与旧 QueuePageLyricBlock 同尺寸的占位，负责为共享歌词元素预留迷你位置；
                                // 整块歌词区域（当前句 + 下一句预览）都可点击进入沉浸，不再只算当前句文字宽度——
                                // 旧命中区只有当前句的实测宽 × 52dp 且上移 15dp，第二句预览落在框外点不到。
                                // 命中区仅覆盖顶部歌词块本身，封面滑动与信息条交互在下方列内，互不影响。
                                // 3.5.16：整行容器仍占满宽度用于布局，点击热区改为居中的、贴当前句文字实际
                                // 宽度的子 Box（左右不再留整条可点空白；短句下限 120dp 保证可点）
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = MelodiaSpacing.xl, vertical = MelodiaSpacing.sm)
                                        .heightIn(min = 66.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(miniLyricHitWidth)
                                            .height(66.dp)
                                            .pressable(MelodiaPress.None) {
                                                if (BuildConfig.DEBUG) {
                                                    Log.d(
                                                        "MelodiaPresentation",
                                                        "click hit(miniLyric): visible=$visible lyricsMode=$lyricsMode hostSideDocked=$hostSideDocked isPanelFullscreen=$isSidebarFullscreen"
                                                    )
                                                }
                                                onToggleLyricsMode(true)
                                            }
                                    )
                                }
                                PlayQueueCoverFlow(
                                    queue = queue,
                                    currentIndex = currentIndex,
                                    isPlaying = isPlaying,
                                    isItemLiked = remember(likedSnapshot) {
                                        { item: QueueItem -> likedSnapshot.isLiked(item.songId, item) }
                                    },
                                    onPlayAtIndex = stableOnPlayAtIndex,
                                    replaceEvent = shelfReplaceEvent,
                                    onReplaceEventHandled = stableOnReplaceEventHandled,
                                    modePreCollapseTick = modePreCollapseTick,
                                    recenterRequest = recenterRequest,
                                    interactionChannel = interactionChannel,
                                    // 触摸唱片信息条与触摸整页其它区域走同一套顶栏/底栏显示与 5 秒静置重置
                                    onInfoBarInteraction = infoBarInteraction,
                                    cardInfoVisible = cardInfoVisible,
                                    onCurrentCenteredChange = stableOnCurrentCenteredChange,
                                    centerBounds = coverCenterBounds,
                                    // 过渡一开始居中卡片立即让位给浮动封面（同一帧互补，避免旧封面闪帧）
                                    centerCardAlphaProvider = centerCardAlphaProvider,
                                    // 倒影/信息条随同一条形态进度淡出/淡入，不做额外动画通道
                                    centerRevealAlphaProvider = centerRevealAlphaProvider,
                                    centerReflectionVisible = centerReflectionVisible,
                                    // 仅唱片架可见时启用队列整体替换动效，沉浸/退场保持即时刷新
                                    animateQueueReplace = visible && !lyricsMode,
                                    // 布局几何仍按布局列宽（layoutW）计算，手势层随列铺满面板宽（maxW）：
                                    // 侧边/横屏两者相等行为不变，竖屏全屏 62% 列的左右两缘由此归入唱片架手势层
                                    geometryWidth = layoutW,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(QueueBottomBarReserve))
                            }
                        }
                        }

                        // 共享封面：随形态进度在唱片架居中封面矩形与沉浸目标矩形之间平移+缩放。
                        // 边框宽度/颜色 alpha、阴影强度、圆角与封面矩形共用同一过渡进度连续插值，
                        // 过渡中途不会瞬间替换样式，也不会出现无边框或双边框帧。
                        val reflectionProgressProvider: () -> Float = {
                            sharedCoverReflectionProgress(presence.value, morphRead())
                        }
                        // 封面解码档位全形态统一 480（中心卡/侧卡/沉浸封面同档同缓存键）：
                        // 侧边↔全屏过渡中 coverSize 逐帧插值，固定档位避免跨越档位反复换 URL 重载
                        // （AntiFlickerCoverImage 的 isLoaded 按 (url,bucket) 记忆会闪占位）。
                        // 倒影与背景光斑复用同一位图与缓存键，不再单独解码
                        val sharedCoverTargetPx = CoverSizeMid
                        val sharedCoverUrl = remember(coverUrl, sharedCoverTargetPx) {
                            coverUrlForSize(coverUrl, sharedCoverTargetPx)
                        }
                        // targetRootBounds（沉浸封面布局外接框）声明已提前到交互层手势处，这里只负责赋值：
                        // 沉浸态大封面右上角内侧小红点：与唱片架卡片同一实现，画在封面节点内部随封面一起位移/缩放；
                        // 共享封面恒为当前播放曲目，显示条件由绘制侧按已红心判定，未红心不画；
                        // trackKey 绑定当前曲目：切歌复位不播动画，取消红心才播「放大再缩没」
                        val sharedCoverDotVisual = rememberCurrentTrackDotVisual(
                            liked = queue.getOrNull(currentIndex)?.let { likedSnapshot.isLiked(it.songId, it) } ?: false,
                            trackKey = trackKey,
                            currentlyPlaying = true
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = coverTargetLeft, y = coverTargetTop)
                                .size(coverSize)
                                .onGloballyPositioned { targetRootBounds = it.boundsInRoot() }
                                .graphicsLayer {
                                    val p = morphRead().coerceIn(0f, 1f)
                                    val pres = presence.value.coerceIn(0f, 1f)
                                    val shelfRect = coverCenterBounds.current()?.bounds
                                    val immersiveRect = targetRootBounds
                                    // 当前形态目标：唱片架中心卡真实外接框 ↔ 沉浸目标矩形（同一组矩形插值）
                                    val targetRect = when {
                                        // 直接从普通页进入沉浸时 p 可能还在 0，终点直接取沉浸目标，避免绕到唱片架中心
                                        p <= 0.001f -> if (lyricsMode) (immersiveRect ?: shelfRect) else shelfRect
                                        p >= 0.999f -> immersiveRect
                                        shelfRect != null && immersiveRect != null ->
                                            lerpRect(shelfRect, immersiveRect, p)
                                        else -> immersiveRect ?: shelfRect
                                    }
                                    // 普通页 ↔ 队列页：从普通播放页封面外接框连续插值到当前形态目标
                                    val normalRect = normalCoverBounds.value
                                    val position = if (pres < 0.999f) {
                                        if (normalRect != null && targetRect != null) {
                                            lerpRect(normalRect, targetRect, pres)
                                        } else {
                                            targetRect ?: normalRect
                                        }
                                    } else {
                                        targetRect
                                    }
                                    val layoutRect = targetRootBounds
                                    // 与居中卡片隐藏条件互补：过渡结束同一帧交给卡片，不做双份渲染
                                    val visible = pres < 0.999f || p > 0.001f
                                    alpha = if (visible && position != null && layoutRect != null) 1f else 0f
                                    if (position != null && layoutRect != null &&
                                        layoutRect.width > 0f && layoutRect.height > 0f
                                    ) {
                                        val dx = position.center.x - layoutRect.center.x
                                        val dy = position.center.y - layoutRect.center.y
                                        val sx = position.width / layoutRect.width
                                        val sy = position.height / layoutRect.height
                                        if (dx.isFinite()) translationX = dx
                                        if (dy.isFinite()) translationY = dy
                                        if (sx.isFinite() && sx > 0f) scaleX = sx
                                        if (sy.isFinite() && sy > 0f) scaleY = sy
                                    }
                                }
                                .then(
                                    if (lyricsMode) {
                                        // 沉浸态点封面切到唱片架
                                        Modifier.pressable(MelodiaPress.None) { onToggleLyricsMode(false) }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            if (sharedCoverComposed) {
                                // 封面本体：边框与阴影随 presence 连续插值（普通页阴影 → 队列页描边）；
                                // 内容绘制完成后叠画当前播放红点，画在封面节点内部跟随过渡 transform
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val pres = presence.value.coerceIn(0f, 1f)
                                            shadowElevation = PlayerColumnMetrics.CoverElevation.toPx() *
                                                coverMorphShadowFactor(pres)
                                            shape = coverShape
                                            clip = true
                                        }
                                        .drawWithContent {
                                            drawContent()
                                            drawCurrentTrackCoverDot(visual = sharedCoverDotVisual, visible = true)
                                        }
                                ) {
                                    AntiFlickerCoverImage(
                                        url = sharedCoverUrl,
                                        modifier = Modifier.fillMaxSize(),
                                        targetPx = sharedCoverTargetPx
                                    )
                                    // 描边：贴封面最外沿
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .drawBehind {
                                                val pres = presence.value.coerceIn(0f, 1f)
                                                val borderWidthPx = coverMorphBorderWidthDp(pres).dp.toPx()
                                                val borderAlpha = coverMorphBorderAlpha(pres)
                                                if (borderWidthPx > 0.01f && borderAlpha > 0.001f) {
                                                    val half = borderWidthPx / 2f
                                                    val radiusPx = CoverFlowCorner.toPx()
                                                    drawRoundRect(
                                                        color = coverOutlineColor.copy(alpha = borderAlpha),
                                                        topLeft = Offset(half, half),
                                                        size = Size(
                                                            (size.width - borderWidthPx).coerceAtLeast(0f),
                                                            (size.height - borderWidthPx).coerceAtLeast(0f)
                                                        ),
                                                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                                                        style = Stroke(width = borderWidthPx)
                                                    )
                                                }
                                            }
                                    )
                                }
                                // 倒影：以「地」为 pivot 的物理镜像；进度为 0（含沉浸歌词）不组合
                                if (sharedReflectionComposed) {
                                    Box(
                                        modifier = Modifier
                                            .offset(y = coverSize)
                                            .fillMaxWidth()
                                            .height(coverSize * CoverFlowReflectionRatio)
                                            .graphicsLayer {
                                                val metrics = flowReflectionMetrics(reflectionProgressProvider())
                                                alpha = metrics.alpha
                                                shape = coverShape
                                                clip = true
                                                compositingStrategy = CompositingStrategy.Offscreen
                                            }
                                            .drawWithContent {
                                                val metrics = flowReflectionMetrics(reflectionProgressProvider())
                                                if (metrics.alpha <= 0.001f || metrics.heightFactor <= 0.001f) {
                                                    return@drawWithContent
                                                }
                                                clipRect(
                                                    right = size.width,
                                                    bottom = size.height * metrics.heightFactor
                                                ) {
                                                    this@drawWithContent.drawContent()
                                                    drawRect(
                                                        brush = coverFlowReflectionBrush(metrics.gradientStrength),
                                                        blendMode = BlendMode.DstIn
                                                    )
                                                }
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .requiredSize(coverSize)
                                                .graphicsLayer { scaleY = -1f }
                                        ) {
                                            AntiFlickerCoverImage(
                                                url = sharedCoverUrl,
                                                modifier = Modifier.fillMaxSize(),
                                                targetPx = sharedCoverTargetPx
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 底栏：覆盖在内容之上，不参与内容列高；圆形中性按钮组。
                        // 唱片架与沉浸共用同一套水平规则：跟随触摸左右，左侧基准边距 L 由封面中心推导：
                        // L = 封面中心到面板侧边距离 - 控制栏宽度/2；靠左时左边距 = L（中心对齐封面中心），
                        // 靠右时右边距 = 同一 L，左右数值一致对称。侧边停靠封面居中，等价于居中（仍走 centered 分支）。
                        val barMargin = queueControlBarMargin(wideProgress)
                        val barFullTargetOnRight = controlsOnRight
                        val controlBarWidth = floatingControlBarWidth(layoutW)
                        val coverCenterRel = coverTargetLeft - layoutLeft + coverSize / 2
                        val coverCenterFromEdge = if (panelAtStart) {
                            coverCenterRel
                        } else {
                            layoutW - coverCenterRel
                        }
                        // 3.5.28 控制栏钉宽帧两端冻结落位（仅右停靠+钉宽帧非空，见 queueControlBarDockEndpointsOrNull）：
                        // 停靠端 = queueDockedEdgeAnchorOffset 同源锚定 + 停靠列内居中，首帧控制栏中心 = 停靠封面中心，
                        // 与入场侧标记 controlBarEntrySideOnRight 同源同侧；全屏端 = 冻结全屏几何的 L（与旧路径
                        // dockT=1 逐 dp 相等），两端由 dockT 一条插值驱动，首帧不再闪到屏幕中部。
                        // 左停靠与非钉宽帧端点为 null，sideMargin 沿用旧表达式逐 dp 不变
                        val barDockEndpoints = queueControlBarDockEndpointsOrNull(
                            panelAtStart = panelAtStart,
                            widthPinned = widthPinnedByEdgeToEdgeLyrics,
                            isPortrait = isPortrait,
                            liveMaxWidth = maxW,
                            dockedLayoutWidth = dockedLayoutWidth,
                            dockedColumnWidth = dockedColumnWidth,
                            fullscreenLayoutWidth = fullscreenLayoutWidth,
                            sidebarWidth = sidebarWidth,
                            barWidth = controlBarWidth,
                            fullEndCoverCenterRel = fullRect.left + fullRect.size / 2
                        )
                        val controlBarSideMargin = barDockEndpoints?.fullEndMargin
                            ?: (
                                queueControlBarSideMargin(
                                    availableWidth = layoutW,
                                    coverCenterFromEdge = coverCenterFromEdge,
                                    barWidth = controlBarWidth
                                ) + layoutLeft
                                )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .zIndex(3f)
                                .graphicsLayer { alpha = presence.value.coerceIn(0f, 1f) }
                                .padding(
                                    top = 4.dp,
                                    bottom = barMargin
                                )
                        ) {
                            PlayerFloatingControlBar(
                                isQueueActive = !lyricsMode,
                                isPlaying = isPlaying,
                                playMode = playMode,
                                controlsOnRight = barFullTargetOnRight,
                                centered = !hasDockToggle && hostSideDocked,
                                layerDockProgress = if (hasDockToggle) dockT else null,
                                sideMargin = controlBarSideMargin,
                                dockedEndOffset = barDockEndpoints?.dockedEndOffset,
                                onToggleView = { onToggleLyricsMode(!lyricsMode) },
                                onPlayPrevious = onPlayPrevious,
                                onTogglePlayPause = onTogglePlayPause,
                                onPlayNext = onPlayNext,
                                onCyclePlayMode = cyclePlayModeWithPreCollapse,
                                canPlayPrevious = queueBarCanPlayNeighbour(queue.size),
                                canPlayNext = queueBarCanPlayNeighbour(queue.size),
                                canCyclePlayMode = queueBarCanCyclePlayMode(playMode, isHeartModeAvailable),
                                visible = showFloatingBar
                            )
                        }
                    }

                // 顶栏在页面级只渲染这一处，不区分唱片架/沉浸形态：
                // 与主播放页共用 FullPlayerCollapseButtons、同一条 modifier 链、同一套状态栏 inset，
                // 三种形态下按钮尺寸、间距、基线与屏幕位置完全一致；静置淡出、触摸淡入
                AnimatedVisibility(
                    visible = showFloatingBar,
                    enter = fadeIn(uiTween(150)) + slideInVertically(uiTween(150)) { -it / 4 },
                    exit = fadeOut(uiTween(180)) + slideOutVertically(uiTween(180)) { -it / 4 },
                    modifier = Modifier.align(Alignment.TopStart).zIndex(3f)
                ) {
                    Box(modifier = Modifier.graphicsLayer { alpha = presence.value.coerceIn(0f, 1f) }) {
                        QueuePageTopBar(
                            // 与共享歌词节点同一条形态进度：切进沉浸淡入、切回唱片架淡出
                            infoAlpha = {
                                if (motion.enabled) morph.value else if (lyricsMode) 1f else 0f
                            },
                            title = title,
                            artist = artist,
                            hasSidebarToggle = onToggleSidebarFullscreen != null
                        )
                    }
                }
                }
            }
        }
    }
}

// 队列页唯一共享歌词节点：同一个 FullScreenLyricsStage 在唱片架迷你矩形与沉浸歌词盒之间
// 按 morph 进度连续插值位置/宽高/字号/行距/逐字整句；只重组本节点，不切换组件或布局实现
@Composable
private fun QueueLyricsStageMorph(
    lyrics: List<LyricLine>,
    currentIndex: Int,
    isLoading: Boolean,
    highlightColor: Color,
    sungColor: Color?,
    translationColor: Color?,
    romanizationColor: Color?,
    currentPositionProvider: () -> Long,
    fontSize: Int,
    lyricsStyle: LayoutLyricsStyle?,
    secondaryMode: String,
    isPlaying: Boolean,
    horizontalPadding: Dp,
    panelWidth: Dp,
    morphProgress: () -> Float,
    presenceProvider: () -> Float,
    shelfFontSp: Float,
    immersiveFontSp: Float,
    immersiveNextFontSp: Float,
    marqueeEnabled: Boolean,
    previewSecondaryEnabled: Boolean,
    miniLeft: Dp,
    miniTop: Dp,
    miniWidth: Dp,
    miniHeight: Dp,
    immersiveLeft: Dp,
    immersiveTop: Dp,
    immersiveWidth: Dp,
    immersiveHeight: Dp
) {
    val progress = morphProgress().coerceIn(0f, 1f)
    val left = lerpDp(miniLeft, immersiveLeft, progress)
    val top = lerpDp(miniTop, immersiveTop, progress)
    val width = lerpDp(miniWidth, immersiveWidth, progress)
    val height = lerpDp(miniHeight, immersiveHeight, progress)
    val mainFontSp = lyricMorphFontSp(shelfFontSp, immersiveFontSp, progress)
    val nextFontSp = lyricMorphFontSp(shelfFontSp * NextFontScale, immersiveNextFontSp, progress)
    FullScreenLyricsStage(
        lyrics = lyrics,
        currentIndex = currentIndex,
        isLoading = isLoading,
        highlightColor = highlightColor,
        sungColor = sungColor,
        translationColor = translationColor,
        romanizationColor = romanizationColor,
        currentPositionProvider = currentPositionProvider,
        fontSize = fontSize,
        lyricsStyle = lyricsStyle,
        secondaryMode = secondaryMode,
        isPlaying = isPlaying,
        // 点击进入沉浸由内容列里的迷你歌词命中区负责，这里不再响应，也不可截获点击
        onLyricClick = {},
        modifier = Modifier
            .offset(x = left, y = top)
            .size(width = width, height = height)
            .clipToBounds()
            .graphicsLayer { alpha = presenceProvider().coerceIn(0f, 1f) },
        horizontalPadding = horizontalPadding,
        panelWidth = panelWidth,
        stableBoxHeight = immersiveHeight,
        nextLineAlphaMorphProvider = morphProgress,
        // 唱片架迷你歌词整句单次绘制；沉浸态随同一进度恢复逐字着色
        plainLineProvider = { 1f - morphProgress() },
        wrapLines = 6,
        charsPerLine = 0,
        previewSecondaryEnabled = previewSecondaryEnabled,
        fixedMainFontSp = mainFontSp,
        fixedNextFontSp = nextFontSp,
        sweepFrameLoop = progress > 0.001f,
        // 译/音译辅助行随同一进度显现，唱片架态行高与透明度均为 0，不挤占迷你行位置
        secondaryReveal = progress,
        lyricClickEnabled = false,
        marqueeEnabled = marqueeEnabled
    )
}

// 形态过渡起点快照（普通引用，不触发重组；由绘制帧驱动重算）
private class MorphStartBounds {
    var value: Rect? = null
}

// 侧边层/全屏层各自独立的几何结果，避免侧边沉浸读取或复用全屏尺寸
private data class QueueLayerGeometry(
    val coverSize: androidx.compose.ui.unit.Dp,
    val coverTargetLeft: androidx.compose.ui.unit.Dp,
    val coverTargetTop: androidx.compose.ui.unit.Dp,
    val lyricsBoxTop: androidx.compose.ui.unit.Dp,
    val lyricsBoxHeight: androidx.compose.ui.unit.Dp,
    val lyricsBoxStart: androidx.compose.ui.unit.Dp,
    val lyricsColumnWidth: androidx.compose.ui.unit.Dp
)

// 从普通播放页新进入队列页时（presence 还在 0→1 的进入段）应直接把形态进度对齐到目标形态，
// 不沿用上一形态残留的 morph 值，否则封面会先飞旧形态再折向新形态（表现为先竖后横/单轴跳段）
internal fun shouldSnapQueueMorphOnEntry(visible: Boolean, presence: Float): Boolean =
    visible && presence < 0.999f

// 形态过渡统一二维几何：x/y/宽度/高度/圆角全部按同一进度同时插值，
// 起止点在不同轴上时中心路径自然是斜线，不做先竖后横或单轴跳段。
internal data class PlayerMorphRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val cornerRadius: Float
)

internal fun lerpPlayerMorphRect(
    start: PlayerMorphRect,
    stop: PlayerMorphRect,
    fraction: Float
): PlayerMorphRect {
    val f = fraction.coerceIn(0f, 1f)
    return PlayerMorphRect(
        left = start.left + (stop.left - start.left) * f,
        top = start.top + (stop.top - start.top) * f,
        width = start.width + (stop.width - start.width) * f,
        height = start.height + (stop.height - start.height) * f,
        cornerRadius = start.cornerRadius + (stop.cornerRadius - start.cornerRadius) * f
    )
}

// 两个外接框按进度整体插值（中心、宽高一起走，共享封面只做平移+缩放）
private fun lerpRect(start: Rect, stop: Rect, fraction: Float): Rect {
    val morph = lerpPlayerMorphRect(
        PlayerMorphRect(start.left, start.top, start.width, start.height, CoverFlowCorner.value),
        PlayerMorphRect(stop.left, stop.top, stop.width, stop.height, CoverFlowCorner.value),
        fraction
    )
    return Rect(morph.left, morph.top, morph.left + morph.width, morph.top + morph.height)
}

// 封面边框/阴影随形态过渡进度连续插值：普通页（无描边 + CoverElevation 阴影）↔ 队列页（1dp 描边 + 无阴影）
internal const val CoverMorphBorderMaxAlpha = 0.35f
internal val CoverMorphCornerRadius = CoverFlowCorner
internal fun coverMorphBorderWidthDp(progress: Float): Float = progress.coerceIn(0f, 1f)
internal fun coverMorphBorderAlpha(progress: Float): Float =
    CoverMorphBorderMaxAlpha * progress.coerceIn(0f, 1f)
internal fun coverMorphShadowFactor(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)

// 侧边 ↔ 全屏插值：只在 Dp 维度做线性插值，几何值全部来自同一组布局量
internal fun lerpDp(start: androidx.compose.ui.unit.Dp, stop: androidx.compose.ui.unit.Dp, fraction: Float): androidx.compose.ui.unit.Dp =
    start + (stop - start) * fraction.coerceIn(0f, 1f)

// 竖屏（横屏之外）唱片架/沉浸的布局宽度：停靠态收口到侧边栏宽度，全屏态放宽到与普通播放页竖屏全屏一致的列宽比例；
// 两端随 dockT 连续插值，因此过渡仍由宿主进度与原有弹簧驱动，几何插值公式与动画曲线不变
internal fun queuePortraitLayoutWidth(
    maxWidth: androidx.compose.ui.unit.Dp,
    sidebarWidth: androidx.compose.ui.unit.Dp,
    dockT: Float
): androidx.compose.ui.unit.Dp {
    val dockedWidth = minOf(maxWidth, sidebarWidth)
    val fullscreenWidth = maxOf(sidebarWidth, maxWidth * PortraitFullscreenColumnFraction)
        .coerceAtMost(maxWidth)
    return lerpDp(dockedWidth, fullscreenWidth, dockT)
}

internal fun queueLayoutWidth(
    isPortrait: Boolean,
    maxWidth: androidx.compose.ui.unit.Dp,
    sidebarWidth: androidx.compose.ui.unit.Dp,
    dockT: Float
): androidx.compose.ui.unit.Dp =
    if (isPortrait) queuePortraitLayoutWidth(maxWidth, sidebarWidth, dockT) else maxWidth

internal fun queueLayoutLeft(
    isPortrait: Boolean,
    maxWidth: androidx.compose.ui.unit.Dp,
    layoutWidth: androidx.compose.ui.unit.Dp
): androidx.compose.ui.unit.Dp =
    if (isPortrait) ((maxWidth - layoutWidth) / 2).coerceAtLeast(0.dp) else 0.dp

// 全屏端列偏移：按「全屏容器宽」居中（与 3.5.12 静止实时公式 queueLayoutLeft(isPortrait, maxW, layoutW)
// 同口径）。3.5.15 把分母换成铺开列宽 fullLayoutWidth 后，手机全屏 overlay（fullscreenLayoutWidth
// 未指定 → fullLayoutWidth = layoutW = 380）的列偏移恒为 0，沉浸整页与唱片架顶部迷你歌词
// 左偏 (容器宽 − 380)/2（388 容器 −4dp、440 −30dp、448 −34dp）。这里恢复容器宽口径：
// 面板宿主用稳定全屏铺开宽 fullscreenLayoutWidth（冻结值，过渡中不读实时容器宽，
// 保持 3.5.16「沉浸切侧边不闪」），手机 overlay 用恒定容器宽 maxW
internal fun queueFullscreenLayoutLeft(
    isPortrait: Boolean,
    fullscreenLayoutWidth: Dp,
    liveMaxWidth: Dp,
    sidebarWidth: Dp
): Dp {
    val containerWidth = if (fullscreenLayoutWidth.isSpecified) fullscreenLayoutWidth else liveMaxWidth
    return queueLayoutLeft(
        isPortrait,
        containerWidth,
        queueLayoutWidth(isPortrait, containerWidth, sidebarWidth, 1f)
    )
}

// 沉浸封面水平端点（侧边 ↔ 全屏过渡全程共用同一套端点几何）：
// 侧边端在停靠稳定宽度内居中；全屏端横屏用全屏稳定宽度、竖屏沿用当前布局宽（居中对称，不产生左右反折）
internal fun queueDockedCoverLeftRel(dockedLayoutWidth: Dp, dockCoverSize: Dp): Dp =
    (dockedLayoutWidth - dockCoverSize) / 2

// 停靠层封面尺寸：按停靠容器宽与可用高推导（与实时 dockCoverSize 同一公式），
// 供首次进入沉浸（停靠快照尚未冻结）时从停靠宽提示推导侧边端点
internal fun queueDockedCoverSize(layoutWidth: Dp, maxHeight: Dp): Dp {
    val wideProgress = ((layoutWidth - 560.dp) / 80.dp).coerceIn(0f, 1f)
    val sidePadding = lerpDp(10.dp, 16.dp, wideProgress)
    return minOf(layoutWidth - sidePadding * 2, maxHeight * 0.36f, 260.dp).coerceAtLeast(72.dp)
}

// 停靠布局宽的解析顺序：稳定快照 → 持久化上次停靠宽 → 宿主停靠宽提示 → 面板默认停靠宽。
// 首次以全屏态组合队列层时，停靠快照尚未写入（SideEffect 只在真侧边停靠时冻结）；
// 若退回实时宽会拿到全屏宽，侧边端点被按全屏宽居中，回程时封面先飘向错误一侧再折回；
// 「先去一次唱片架」之所以能修复，正是因为那次往返让 dockT≈0 的快照真正写入。
// 每一级候选都先过 isPlausibleDockedWidth 可信度校验：全屏宽（≥ 面板默认停靠宽 + 余量）
// 一律视为被污染（快照被 edge-to-edge 沉浸首帧写入全屏宽、或 hint 误传全屏宽）并跳到下一级
internal fun isPlausibleDockedWidth(width: Dp, dockedWidthUpperBound: Dp): Boolean =
    width > 0.dp && width <= dockedWidthUpperBound + 16.dp

internal fun resolveDockedLayoutWidth(
    snapshot: Dp?,
    persisted: Dp,
    hint: Dp,
    liveMaxWidth: Dp,
    fallbackDockedWidth: Dp
): Dp = when {
    snapshot != null && isPlausibleDockedWidth(snapshot, fallbackDockedWidth) -> snapshot
    isPlausibleDockedWidth(persisted, fallbackDockedWidth) -> persisted
    hint.isSpecified && hint > 0.dp && isPlausibleDockedWidth(hint, fallbackDockedWidth) -> hint
    else -> fallbackDockedWidth
}

// 沉浸与唱片架共用的侧边停靠列宽兜底（最后一级）：面板默认停靠宽与容器宽取小，
// 两个朝向统一——横屏不允许退回全屏实时宽（queueLayoutWidth(..., 0f) 横屏返回全宽）
internal fun queueDockedColumnWidthFallback(maxWidth: Dp, sidebarWidth: Dp): Dp =
    minOf(maxWidth, sidebarWidth)

internal fun queueFullscreenCoverLeftRel(
    isPortrait: Boolean,
    panelAtStart: Boolean,
    layoutWidth: Dp,
    fullLayoutWidth: Dp,
    fullCoverSize: Dp,
    coverLeftInset: Dp
): Dp = if (isPortrait) {
    (layoutWidth - fullCoverSize) / 2
} else if (panelAtStart) {
    coverLeftInset
} else {
    (fullLayoutWidth - coverLeftInset - fullCoverSize).coerceAtLeast(0.dp)
}

// 3.5.26 沉浸 edge-to-edge 钉宽帧的停靠端锚定偏移：
// 进入全屏沉浸的整个过渡期间，panelContainerWidthProgress 被钉为 1（容器恒全屏宽）而 dockT 仍在 0→1 动画，
// 容器 TopEnd 对齐时原点 = 屏宽 − 容器宽 = 0（全屏宽下即屏幕左缘）。停靠端几何若仍以容器原点为基准，
// 右停靠的封面会在首帧被画到停靠左侧的镜像位置再滑向全屏端（「先闪到中间再归位」）；
// 左停靠容器原点恒 0、与停靠锚点重合，同帧正确——旧路径隐含了「容器原点 == 停靠锚点」的左侧假设。
// 停靠右时把停靠端列偏移加上「实时容器宽 − 停靠布局宽」，停靠端几何始终锚定在停靠边缘；
// 左停靠恒 0（逐 dp 等于旧路径），静止停靠（实时宽 == 停靠宽）两侧都为 0
internal fun queueDockedEdgeAnchorOffset(
    panelAtStart: Boolean,
    widthPinned: Boolean,
    liveMaxWidth: Dp,
    dockedLayoutWidth: Dp
): Dp = when {
    panelAtStart -> 0.dp
    !widthPinned -> 0.dp
    else -> (liveMaxWidth - dockedLayoutWidth).coerceAtLeast(0.dp)
}

// 沉浸队列层列偏移唯一入口：停靠端（含边缘锚定偏移）与全屏端按 dockT 在冻结端点间插值。
// 两条停靠侧、横竖屏共用同一套宽度来源与居中规则（queueLayoutWidth/queueLayoutLeft/queueFullscreenLayoutLeft），
// 差异只剩「右停靠 + 钉宽帧」这一项锚定偏移，不给任一侧单独打补丁
internal fun queueImmersiveLayoutLeft(
    isPortrait: Boolean,
    panelAtStart: Boolean,
    widthPinnedByEdgeToEdgeLyrics: Boolean,
    liveMaxWidth: Dp,
    dockedLayoutWidth: Dp,
    dockedColumnWidth: Dp,
    fullscreenLayoutWidth: Dp,
    sidebarWidth: Dp,
    dockT: Float
): Dp = lerpDp(
    queueLayoutLeft(isPortrait, dockedLayoutWidth, dockedColumnWidth) +
        queueDockedEdgeAnchorOffset(
            panelAtStart = panelAtStart,
            widthPinned = widthPinnedByEdgeToEdgeLyrics,
            liveMaxWidth = liveMaxWidth,
            dockedLayoutWidth = dockedLayoutWidth
        ),
    queueFullscreenLayoutLeft(isPortrait, fullscreenLayoutWidth, liveMaxWidth, sidebarWidth),
    dockT
)

// 3.5.28 宽度度量进度源与封面/歌词盒同一套冻结端点 dockT 插值（同源同帧同曲线）：
// 钉宽帧（edge-to-edge 沉浸把容器阶跃钉满而 dockT 仍在动画）下旧实现 wideProgress=f(实时 layoutW)
// 会在首帧从停靠宽阶跃到满宽，sidePadding/coverGap/coverLeftInset/barMargin/horizontalPadding
// 等派生量跟着跳——沉浸展开「跳转感」与唱片架展开（容器宽随 dockT 连续插值）的差异来源之一。
// 仅钉宽过渡帧（dockT<0.999）改按冻结端点插值；两端点即停靠端/全屏端实时值，
// dockT=0 与 ≥0.999 时返回值与实时 layoutW 逐 dp 一致（首末帧与静止态不变），非钉宽帧恒走实时宽
internal fun queueWideProgressLayoutWidth(
    widthPinned: Boolean,
    dockT: Float,
    liveLayoutWidth: Dp,
    dockedEndpointWidth: Dp,
    fullscreenEndpointWidth: Dp
): Dp = if (widthPinned && dockT < 0.999f) {
    lerpDp(dockedEndpointWidth, fullscreenEndpointWidth, dockT)
} else {
    liveLayoutWidth
}

// 3.5.28 控制栏钉宽帧两端冻结落位（仅「右停靠 + 钉宽帧」，其余返回 null 走旧路径逐 dp 不变）：
// 钉宽帧容器 TopEnd 原点 = 屏宽 − 容器宽 = 0（屏左缘），控制栏停靠端落位若仍按容器居中
// （floatingControlBarCenteredOffset = maxOffset/2）首帧落在屏幕中部——与 3.5.26 封面同源问题。
// 修复与 queueDockedEdgeAnchorOffset 同源：停靠端偏移补上（实时容器宽 − 停靠布局宽）并按停靠列宽
// 居中（queueControlBarSideMargin 同一 L 公式），首帧控制栏中心 = 停靠封面中心，与入场侧标记
// controlBarEntrySideOnRight(panelAtStart) 同侧同源；全屏端用冻结全屏几何的 L（与旧路径 dockT=1
// 逐 dp 相等）。两端冻结后由 dockT 一条插值驱动，首帧即落正确侧、全程单调不出屏中极值
// 3.5.29 扩展到左停靠/竖屏钉宽帧：左停靠容器原点 == 停靠锚点（锚定偏移恒 0），但停靠端落位仍按
// 「钉满容器居中」取值——首帧控制栏从停靠静止位（108dp）跳到屏幕中部（484dp@1200 再折回全屏端），
// 与收缩（非钉宽帧容器宽随 dockT 连续插值、居中起点逐帧连续）不对称。修复把停靠端冻结为
// 静止停靠态实际落位（列偏移 + 停靠列内容器居中，与 dockT=0 旧路径 sideOffset 逐 dp 相等），
// 全屏端公式不变（与旧路径 dockT=1 逐 dp 相等）；非钉宽帧（唱片架、收缩）恒返回 null 走旧路径
internal data class QueueControlBarDockEndpoints(
    val dockedEndOffset: Dp,
    val fullEndMargin: Dp
)

internal fun queueControlBarDockEndpointsOrNull(
    panelAtStart: Boolean,
    widthPinned: Boolean,
    isPortrait: Boolean,
    liveMaxWidth: Dp,
    dockedLayoutWidth: Dp,
    dockedColumnWidth: Dp,
    fullscreenLayoutWidth: Dp,
    sidebarWidth: Dp,
    barWidth: Dp,
    fullEndCoverCenterRel: Dp
): QueueControlBarDockEndpoints? {
    // 非钉宽帧（唱片架两态、沉浸收缩全程）：容器宽随 dockT 连续插值，旧路径本身连续平滑，
    // 恒返回 null 保持逐 dp 不变
    if (!widthPinned) return null
    val anchorOffset = queueDockedEdgeAnchorOffset(
        panelAtStart = panelAtStart,
        widthPinned = widthPinned,
        liveMaxWidth = liveMaxWidth,
        dockedLayoutWidth = dockedLayoutWidth
    )
    // 右停靠钉宽帧：容器原点在屏左缘，停靠端补锚定偏移 + 停靠列内封面中心落位（3.5.28 口径）；
    // 左停靠：容器原点 == 停靠锚点，停靠端 = 列偏移 + 停靠列内容器居中（静止停靠态 sideOffset
    // 的冻结值，dockT=0 与旧路径逐 dp 相等——停靠封面居中于停靠列，居中口径与封面中心同源）
    val dockedEndOffset = (
        queueLayoutLeft(isPortrait, dockedLayoutWidth, dockedColumnWidth) +
            anchorOffset +
            queueControlBarSideMargin(
                availableWidth = dockedColumnWidth,
                coverCenterFromEdge = dockedColumnWidth / 2,
                barWidth = barWidth
            )
        ).coerceAtLeast(0.dp)
    // 全屏端容器宽 = 钉宽帧下的实时容器宽（过渡全程恒定），与旧路径 dockT=1 的 availableWidth 同源
    val fullEndLayoutWidth = queueLayoutWidth(isPortrait, liveMaxWidth, sidebarWidth, 1f)
    val fullEndMargin = queueControlBarSideMargin(
        availableWidth = fullEndLayoutWidth,
        coverCenterFromEdge = if (panelAtStart) {
            fullEndCoverCenterRel
        } else {
            fullEndLayoutWidth - fullEndCoverCenterRel
        },
        barWidth = barWidth
    ) + queueFullscreenLayoutLeft(isPortrait, fullscreenLayoutWidth, liveMaxWidth, sidebarWidth)
    return QueueControlBarDockEndpoints(dockedEndOffset = dockedEndOffset, fullEndMargin = fullEndMargin)
}

// 3.5.28 沉浸歌词盒宽：右停靠横屏补齐左停靠镜像语义。旧实现盒宽 = 起点 → 容器右侧安全边距，
// 右停靠时右缘越过封面让位区（右边距 12dp ≠ 左停靠左边距 coverLeftInset+封面+gap），盒中心右偏
// 且盒宽比左停靠多出整个封面让位区——「沉浸歌词太靠右」。镜像后右边距 = coverLeftInset+封面+gap，
// 与左停靠左边距同源，左右可用宽度一致、文字视觉中心互为镜像；停靠端用冻结停靠列宽推导
// （钉宽帧首帧不阶跃），全屏端 = fullLyricsWidthRel（同一封面让位口径，字号分母不变）。
// 左停靠与竖屏恒走旧表达式逐 dp 不变。
// 3.5.29 左停靠钉宽帧（沉浸展开）：旧表达式盒宽 = layoutLeft + 实时 layoutW − 歌词盒起点 − sidePadding，
// 钉宽帧实时宽首帧阶跃满宽（428→~1900dp）——与收缩（非钉宽帧容器宽随 dockT 连续插值、逐帧平滑）
// 的不对称来源。修复复用右停靠 3.5.28 已验证的同一套冻结端点 dockT 插值（停靠端 = 冻结停靠列宽盒宽、
// 全屏端 = fullLyricsWidthRel），仅钉宽过渡帧生效（dockT≥0.999 与非钉宽帧恒走旧表达式逐 dp 不变）：
// 两端点与旧路径在静止态逐 dp 相等，展开即收缩的镜像时间轴
internal fun queueImmersiveLyricsBoxWidth(
    isPortrait: Boolean,
    panelAtStart: Boolean,
    widthPinned: Boolean,
    dockT: Float,
    legacyWidth: Dp,
    dockedEndBoxWidth: Dp,
    fullEndBoxWidth: Dp
): Dp = when {
    !isPortrait && !panelAtStart -> lerpDp(dockedEndBoxWidth, fullEndBoxWidth, dockT).coerceAtLeast(1.dp)
    !isPortrait && widthPinned && dockT < 0.999f ->
        lerpDp(dockedEndBoxWidth, fullEndBoxWidth, dockT).coerceAtLeast(1.dp)
    else -> legacyWidth.coerceAtLeast(1.dp)
}

// 全屏端封面矩形冻结器（纯状态机，重组期逐帧驱动，替代原 remember + SideEffect）：
// - 稳定全屏（dockT≥0.999）且停靠侧未变：逐帧用当前输入刷新（与旧 SideEffect 行为一致）
// - 稳定全屏中停靠侧翻转（3.5.25 按方向收起 / 设置切换）：不刷新——本帧封面仍画在旧侧位置，
//   插值起点必须是旧侧矩形；若当帧重冻结为新侧矩形，下一帧封面会瞬移（闪）
// - 收起过渡（dockT 离开 1 直到归零）：沿用过渡开始时的那份矩形。同侧时过渡中输入不变，
//   冻结矩形与实时计算逐 dp 相等；换侧时保持旧侧矩形保证视觉连续
// - 展开过渡（dockT 从 0 上升）与停靠侧已被设置切换的过期矩形：用当前停靠侧实时计算，
//   到达全屏后按当前侧收口刷新
internal class QueueFullscreenCoverRectFreezer {
    private var frozen: QueueCoverRect? = null
    private var frozenSideAtStart: Boolean? = null
    private var leaveStartedAtFull = false

    fun resolve(dockT: Float, panelAtStart: Boolean, compute: () -> QueueCoverRect): QueueCoverRect {
        val atFull = dockT >= 0.999f
        val sideFlippedAtFull = leaveStartedAtFull &&
            frozenSideAtStart != null &&
            frozenSideAtStart != panelAtStart
        if (atFull && !sideFlippedAtFull) {
            frozen = compute()
            frozenSideAtStart = panelAtStart
        }
        leaveStartedAtFull = atFull || (leaveStartedAtFull && dockT > 0.001f)
        val frozenRect = frozen
        return when {
            frozenRect == null -> compute()
            frozenSideAtStart == panelAtStart -> frozenRect
            leaveStartedAtFull -> frozenRect
            else -> compute()
        }
    }
}

// 空白处双击语义（唱片架与沉浸歌词共用同一条判定）：
// 沉浸歌词态封面恒为当前曲（首次直接进沉浸时唱片架从未上报「已居中」，不能依赖该标记），双击即切换红心；
// 唱片架态当前封面已居中切红心、未居中回中
internal fun queueBlankDoubleTapTogglesLike(lyricsMode: Boolean, currentCoverCentered: Boolean): Boolean =
    lyricsMode || currentCoverCentered

// 封面矩形（left/top/边长）：全屏态自身渲染与过渡插值共用同一份冻结矩形（同一来源计算一次），
// 回程不得重新推导——回程第 0 帧必须与全屏静止矩形完全一致，随后单调移动到侧边位置
internal data class QueueCoverRect(val left: Dp, val top: Dp, val size: Dp)

// 全屏端封面矩形：left/top/size 由同一组全屏稳定输入一次算出
internal fun queueFullscreenCoverRect(
    isPortrait: Boolean,
    panelAtStart: Boolean,
    fullLayoutWidth: Dp,
    fullCoverSize: Dp,
    fullCoverTop: Dp,
    coverLeftInset: Dp
): QueueCoverRect = QueueCoverRect(
    left = queueFullscreenCoverLeftRel(
        isPortrait = isPortrait,
        panelAtStart = panelAtStart,
        layoutWidth = fullLayoutWidth,
        fullLayoutWidth = fullLayoutWidth,
        fullCoverSize = fullCoverSize,
        coverLeftInset = coverLeftInset
    ),
    top = fullCoverTop,
    size = fullCoverSize
)

// 侧边端封面矩形：停靠稳定快照（居中、停靠封面尺寸、侧边沉浸 top）
internal fun queueDockedCoverRect(dockedLayoutWidth: Dp, dockCoverSize: Dp, coverTop: Dp): QueueCoverRect =
    QueueCoverRect(
        left = queueDockedCoverLeftRel(dockedLayoutWidth, dockCoverSize),
        top = coverTop,
        size = dockCoverSize
    )

// 同一对冻结矩形按 dockT 插值：去程与回程共用同一条路径，往返轨迹重合，
// 途中不会出现超出两端矩形包络的额外位移
internal fun queueCoverRectAt(start: QueueCoverRect, end: QueueCoverRect, dockT: Float): QueueCoverRect {
    val f = dockT.coerceIn(0f, 1f)
    return QueueCoverRect(
        left = start.left + (end.left - start.left) * f,
        top = start.top + (end.top - start.top) * f,
        size = start.size + (end.size - start.size) * f
    )
}

// 竖屏全屏沉浸：封面相对停靠竖排几何整体下移 32dp，给顶部留出更多呼吸空间；
// 横屏仍按内容区垂直居中，侧边稳定态 dockT=0 仍退化为原停靠位置，不受影响
internal val PortraitFullscreenImmersiveCoverShift = 32.dp

internal fun queueFullscreenCoverTop(
    isPortrait: Boolean,
    maxHeight: Dp,
    fullCoverSize: Dp,
    dockCoverTop: Dp
): Dp = if (isPortrait) {
    dockCoverTop + PortraitFullscreenImmersiveCoverShift
} else {
    (maxHeight - fullCoverSize) / 2
}

// 共享封面倒影进度：只有封面临近落位（presence >= 0.85）才出现；
// 进入沉浸歌词（morph -> 1）时归零，全屏和侧边都不显示倒影
internal fun sharedCoverReflectionProgress(presence: Float, morph: Float): Float {
    val pres = presence.coerceIn(0f, 1f)
    val m = morph.coerceIn(0f, 1f)
    if (m >= 0.999f) return 0f
    val landing = ((pres - 0.85f) / 0.15f).coerceIn(0f, 1f)
    return (landing * (1f - m)).coerceIn(0f, 1f)
}

// 沉浸歌词盒垂直中心对齐封面垂直中心（不是屏幕中心），全屏沉浸使用
internal fun alignedLyricsBoxTop(
    coverTargetTop: Dp,
    coverSize: Dp,
    lyricsBoxHeight: Dp
): Dp = coverTargetTop + coverSize / 2 - lyricsBoxHeight / 2

// 底色柔化：往自身灰度方向混一点，降低饱和度但不改变明度
private fun Color.desaturate(amount: Float): Color {    val luma = 0.299f * red + 0.587f * green + 0.114f * blue
    return lerp(this, Color(luma, luma, luma, alpha), amount)
}

private fun Color.darken(amount: Float): Color = lerp(this, Color.Black, amount)

// 顶栏标题：左侧两个按钮由播放容器统一渲染（与侧边/全屏播放页同一个实例、同一落点），
// 这里只负责纯歌词态的歌名/歌手，并留出与按钮组等宽的起始占位。
// 歌曲信息随形态进度淡入淡出：切进沉浸淡入、切回唱片架淡出，不再瞬间出现/消失。
@Composable
private fun QueuePageTopBar(
    infoAlpha: () -> Float,
    title: String,
    artist: String,
    hasSidebarToggle: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 与普通播放页、唱片架共用同一左上角锚点：状态栏 inset + 16dp、视觉起始 24dp
            .padding(top = melodiaStatusBarTopPadding() + FullPlayerTopBarTopInset)
            .padding(
                start = QueueTopBarStartInset +
                    fullPlayerCollapseButtonsLayoutWidth(hasSidebarToggle) +
                    18.dp,
                end = QueueTopBarStartInset
            )
            .padding(bottom = MelodiaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = infoAlpha().coerceIn(0f, 1f) }
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artist,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// 唱片架态顶栏下的迷你歌词由共享 FullScreenLyricsStage 以「整句单次绘制」方式渲染（见上方调用），
// 这里不再保留旧的逐字/双行实现，避免两套歌词同时存在。

// 认领结果：松手时拿到整段位移与速度采样器
internal class DirectionalSwipeClaim(
    internal val tracker: androidx.compose.ui.input.pointer.util.VelocityTracker,
    internal val totalDx: Float
)

// 方向锁定的拖动跟踪（收起/展开两条滑动手势共用）：
// down 之后手上方向一确定（位移过 slop）就按 shouldClaim 决定认领或放行——
// 认领后位移在指定 pass 消费，子层手势立即失效；竖向/反向/未认领松手全程不消费任何事件，
// 原有手势（封面拖动、翻页、歌词滚动、点击）零延迟接管。
// respectDescendantConsumption = true 时在 Main pass 观察子层：任一子手势（进度条、封面滑动切歌、
// 横向卡片列表等）已消费位移就立即放行，用于无法用矩形枚举冲突区域的页面（冲突区域由子层自己认领）
internal suspend fun AwaitPointerEventScope.trackDirectionalSwipe(
    down: androidx.compose.ui.input.pointer.PointerInputChange,
    pass: PointerEventPass,
    respectDescendantConsumption: Boolean,
    shouldClaim: (SwipeDirectionIntent) -> Boolean
): DirectionalSwipeClaim? {
    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    val slop = viewConfiguration.touchSlop
    var claimed = false
    while (true) {
        val event = awaitPointerEvent(pass)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (change.positionChanged()) {
            tracker.addPosition(change.uptimeMillis, change.position)
        }
        if (claimed) {
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        } else {
            if (!change.pressed) return null
            // 子层竞争手势已认领：整段放行（冲突区域原则——有别的横向手势的地方新手势不生效）
            if (respectDescendantConsumption && change.isConsumed) return null
            val intent = swipeDirectionIntent(
                totalDx = change.position.x - down.position.x,
                totalDy = change.position.y - down.position.y,
                touchSlopPx = slop
            )
            when {
                intent == SwipeDirectionIntent.Undecided -> Unit
                shouldClaim(intent) -> claimed = true
                else -> return null
            }
        }
        if (!change.pressed) {
            if (!claimed) return null
            return DirectionalSwipeClaim(
                tracker = tracker,
                totalDx = change.position.x - down.position.x
            )
        }
    }
}

