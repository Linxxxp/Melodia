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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lin0721.linmusic.BuildConfig
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.domain.LyricLine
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
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.MelodiaWindowSizeClass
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
// 唱片架/纯歌词形态里顶栏与底栏按钮组统一静置 5 秒自动隐藏
private const val QueuePageIdleHideMs = QueueControlBarIdleHideMs
// 迷你歌词点击命中：只覆盖当前句文字本身的排版矩形，两侧与上下留白不响应
// 宽度按实测文字左右各加 40dp，高度按整行 52dp（不铺满屏宽）
private val MiniLyricClickToleranceX = 40.dp
private val MiniLyricClickHeight = 52.dp
// 唱片架迷你歌词字号：与共享 Stage 的缩放基准一致（沉浸大字按此值缩到迷你尺寸）
private val MiniLyricFontSize = 22.sp
// 共享歌词元素垂直居中时当前句略高于盒子中心（下一句在下方），点击矩形同步上移同样的量：
// 当前句行高 22sp*1.32、下一句 15.84sp*1.32、行间距 16dp，整体居中时当前句中心上移约 18dp
private val MiniLyricClickTextCenterShift = 18.dp

@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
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
    isSidebarFullscreen: Boolean = false,
    // 沉浸态自己的侧边/全屏状态：不写回普通播放页的面板标志，避免「在沉浸点过展开/收起后回普通页开关失效」
    isImmersiveFullscreen: Boolean = false,
    // 宿主面板的全屏进度（0 侧边 / 1 全屏）：侧边↔全屏过渡时与容器宽度、普通页排版共用同一来源
    layerFullscreenProgress: (() -> Float)? = null,
    // 当前曲目 key 与色板所属曲目 key：异步取色未完成时背景保持当前混合色静止，取到后单向淡入
    trackKey: Any? = null,
    paletteTrackKey: Any? = null,
    // 容器级共用左上角按钮的显隐（跟随页面静置淡出，切形态时不重建按钮）
    onTopBarVisibleChange: (Boolean) -> Unit = {},
    // 顶栏/底栏显隐由宿主持有，跨断点迁移承载树时沿用
    barVisible: Boolean? = null,
    onBarVisibleChange: (Boolean) -> Unit = {},
    // 从普通播放页切进唱片架/沉浸时递增，强制显示按钮并重置 5 秒静置计时
    visibilityResetKey: Int = 0
) {
    val motion = LocalUiMotion.current
    val density = LocalDensity.current
    val lyricMeasurer = rememberTextMeasurer(cacheSize = 8)
    val lyricsFont = LocalMelodiaFonts.current.lyrics
    val settingsPreferences: SettingsPreferences = koinInject()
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

    // 空白处双击让正在播放的那张唱片回中：只递增计数，真正回中由唱片架自己落位
    var recenterRequest by remember { mutableIntStateOf(0) }
    // 整页任意触摸（拖动、点击、控制条操作）都往这里投递一次，供唱片架静置计时重新起算
    val interactionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    // 顶栏与底栏独立计时：与唱片架静置回中同从最后一次触摸起算，互不阻塞
    val barInteractionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    var localFloatingBarVisible by remember { mutableStateOf(true) }
    val floatingBarVisible = barVisible ?: localFloatingBarVisible
    val setFloatingBarVisible: (Boolean) -> Unit = { show ->
        if (barVisible != null) onBarVisibleChange(show) else localFloatingBarVisible = show
    }
    var lastResetKey by remember { mutableIntStateOf(visibilityResetKey) }
    // 侧边停靠层（侧边唱片架/侧边沉浸）控制栏始终显示；只有全屏两种形态参与 5 秒静置隐藏
    val panelSideDocked = onToggleSidebarFullscreen != null && !isSidebarFullscreen
    // 暂停或侧边停靠时左上角按钮组与底栏控制组保持可见，不参与自动隐藏计时；恢复播放/进入全屏后重新开始计时
    LaunchedEffect(visible, isPlaying, visibilityResetKey, panelSideDocked) {
        if (!visible) return@LaunchedEffect
        if (panelSideDocked || !isPlaying) {
            setFloatingBarVisible(true)
            return@LaunchedEffect
        }
        if (visibilityResetKey != lastResetKey) {
            lastResetKey = visibilityResetKey
            setFloatingBarVisible(true)
        }
        while (true) {
            val touched = withTimeoutOrNull(QueuePageIdleHideMs) { barInteractionChannel.receive() }
            if (touched == null) {
                setFloatingBarVisible(false)
                barInteractionChannel.receive()
            }
            setFloatingBarVisible(true)
        }
    }
    // 形态切换进度：0 = 唱片架，1 = 沉浸歌词。只由这里驱动，绘制期读取，不逐帧重组
    val morph = remember { Animatable(if (lyricsMode) 1f else 0f) }
    var lyricsLayerComposed by remember { mutableStateOf(lyricsMode) }
    var queueLayerComposed by remember { mutableStateOf(!lyricsMode) }
    var initializedMode by remember { mutableStateOf(lyricsMode) }
    // Stage 布局态：进入沉浸时立即切到沉浸排版；退回唱片架时保持到 morph 落回 0 再切回固定 22sp 单行
    var stageImmersive by remember { mutableStateOf(lyricsMode) }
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
    // 共享歌词元素过渡矩形：只在 onGloballyPositioned 时读取已附着节点的 boundsInRoot 快照。
    // 绝不在绘制期对可能已卸载的 LayoutCoordinates 做相对换算（会抛 isAttached 异常导致切形态闪退）。
    val miniLyricBounds = remember { mutableStateOf<Rect?>(null) }
    val lyricsTargetBounds = remember { mutableStateOf<Rect?>(null) }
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
    // 对应层卸载后立即丢弃坐标快照，避免下一次进入/切换时拿旧矩形做过渡
    LaunchedEffect(pageRendered) {
        if (!pageRendered) {
            miniLyricBounds.value = null
            lyricsTargetBounds.value = null
        }
    }
    LaunchedEffect(queueLayerComposed) {
        if (!queueLayerComposed) {
            miniLyricBounds.value = null
        }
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
            stageImmersive = lyricsMode
            lyricsLayerComposed = lyricsMode
            queueLayerComposed = !lyricsMode
            morph.snapTo(target)
            return@LaunchedEffect
        }
        if (initializedMode == lyricsMode && morph.value == target) {
            stageImmersive = lyricsMode
            return@LaunchedEffect
        }
        initializedMode = lyricsMode
        if (lyricsMode) {
            // 唱片架 → 沉浸：先切到沉浸排版并等一帧让目标矩形就位，再启动同一条弹簧
            stageImmersive = true
            lyricsLayerComposed = true
            queueLayerComposed = true
            withTimeoutOrNull(120L) {
                while (miniLyricBounds.value == null) {
                    withFrameNanos { }
                }
            }
            withFrameNanos { }
            withFrameNanos { }
            morph.animateTo(
                targetValue = 1f,
                animationSpec = motion.spec(PlayerMorphSpec)
            )
            queueLayerComposed = false
        } else {
            // 沉浸 → 唱片架：先保持沉浸排版，沿同一条弹簧回到唱片架迷你歌词位置后再释放排版
            stageImmersive = true
            lyricsLayerComposed = true
            if (!queueLayerComposed) {
                queueLayerComposed = true
            }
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
            stageImmersive = false
            lyricsLayerComposed = false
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
                        // 除封面本体与各个按钮外的所有位置（含倒影/信息条/背景）双击都回到当前播放唱片居中；
                        // 封面与按钮会消费触摸，不会冒泡到这里
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { recenterRequest++ })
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
                        val dockT = when {
                            hostFullscreenProgress != null -> hostFullscreenProgress
                            hostSideDocked -> 0f
                            else -> 1f
                        }
                        // 宽度相关度量全部连续插值，避免过渡经过 600dp 阈值时几何来源瞬间切换造成跳变
                        val wideProgress = ((maxW - 560.dp) / 80.dp).coerceIn(0f, 1f)
                        val panelAtStart = LocalMelodiaPlayerPanelAtStart.current
                        val sidePadding = lerpDp(10.dp, 16.dp, wideProgress)
                        val coverGap = lerpDp(18.dp, 28.dp, wideProgress)
                        val coverLeftInset = lerpDp(52.dp, 68.dp, wideProgress)
                        // 全屏层：封面在面板停靠侧（左/右），歌词在另一侧
                        val fullCoverCap = lerpDp(172.dp, 280.dp, wideProgress)
                        val fullCoverSize = minOf(
                            maxW * (0.26f + 0.01f * wideProgress),
                            maxH * (0.40f + 0.12f * wideProgress),
                            fullCoverCap
                        ).coerceIn(90.dp, fullCoverCap)
                        val fullCoverLeft = if (panelAtStart) {
                            coverLeftInset
                        } else {
                            (maxW - coverLeftInset - fullCoverSize).coerceAtLeast(0.dp)
                        }
                        val fullLyricsStart = if (panelAtStart) {
                            coverLeftInset + fullCoverSize + coverGap
                        } else {
                            sidePadding
                        }
                        val fullLyricsWidth = if (panelAtStart) {
                            (maxW - fullLyricsStart - sidePadding).coerceAtLeast(1.dp)
                        } else {
                            (maxW - coverLeftInset - fullCoverSize - coverGap - sidePadding)
                                .coerceAtLeast(1.dp)
                        }
                        // 侧边层：封面按面板尺寸水平居中靠上；顶部按钮到下间距与封面到下方歌词间距相等
                        val dockCoverSize = minOf(maxW - sidePadding * 2, maxH * 0.36f, 260.dp)
                            .coerceAtLeast(72.dp)
                        val topBarButtonsBottom = FullPlayerTopBarTopInset + FullPlayerTopBarButtonSize
                        val dockCoverTop = topBarButtonsBottom + MelodiaSpacing.md
                        val dockLyricsTop = dockCoverTop + dockCoverSize + MelodiaSpacing.md
                        val dockLyricsHeight = (maxH - dockLyricsTop - QueueBottomBarReserve)
                            .coerceAtLeast(80.dp)
                        val dockLyricsWidth = (maxW - sidePadding * 2).coerceAtLeast(1.dp)
                        val horizontalPadding = lerpDp(6.dp, 12.dp, wideProgress)
                        // 统一元素位置插值：封面、歌词、控制栏全部读取同一份 dockT 与连续宽度度量，
                        // 切换瞬间不重置中间值；侧边稳定时 dockT=0 自动退化为纯停靠几何
                        val geometry: QueueLayerGeometry = QueueLayerGeometry(
                            coverSize = lerpDp(dockCoverSize, fullCoverSize, dockT),
                            coverTargetLeft = lerpDp((maxW - dockCoverSize) / 2, fullCoverLeft, dockT),
                            coverTargetTop = lerpDp(dockCoverTop, (maxH - fullCoverSize) / 2, dockT),
                            lyricsBoxTop = lerpDp(dockLyricsTop, 0.dp, dockT),
                            lyricsBoxHeight = lerpDp(dockLyricsHeight, maxH, dockT),
                            lyricsBoxStart = lerpDp(sidePadding, fullLyricsStart, dockT),
                            lyricsColumnWidth = lerpDp(dockLyricsWidth, fullLyricsWidth, dockT) -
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
                        val fontScale = lyricsStyle?.fontScale ?: 1f
                        val lyricsVisibleHeight = lyricsBoxHeight
                        LaunchedEffect(visible, hostSideDocked, stageImmersive, lyricsMode, isSidebarFullscreen) {
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "MelodiaPresentation",
                                    "render branch=${if (hostSideDocked) "side-docked" else "fullscreen"} visible=$visible lyricsMode=$lyricsMode stageImmersive=$stageImmersive isPanelFullscreen=$isSidebarFullscreen queueLayerComposed=$queueLayerComposed coverSize=$coverSize lyricsTop=$lyricsBoxTop lyricsHeight=$lyricsBoxHeight"
                                )
                            }
                        }
                        val currentFullText = fullLyrics.getOrNull(currentLyricIndex)?.text?.ifBlank { "♪" } ?: ""
                        val stageMaxLines = if (stageImmersive) 6 else 1
                        val bigMainFontSp = if (stageImmersive) {
                            computeLyricMainFontSize(
                                // 与 Stage 内部同一输入：Stage 拿到的 maxWidth 是未扣 horizontalPadding 的区域宽
                                text = currentFullText,
                                visibleWidth = lyricsColumnWidth + horizontalPadding * 2,
                                visibleHeight = lyricsVisibleHeight,
                                horizontalPadding = horizontalPadding,
                                density = density,
                                measurer = lyricMeasurer,
                                lyricsFont = lyricsFont,
                                fontSizeSetting = effectiveLyricTextSize,
                                fontScale = fontScale,
                                maxLines = stageMaxLines,
                                charsPerLine = 0
                            )
                        } else {
                            MiniLyricFontSize.value
                        }
                        val miniLyricScale = if (stageImmersive) {
                            (MiniLyricFontSize.value / bigMainFontSp).coerceIn(0.2f, 1.8f)
                        } else {
                            1f
                        }
                        val morphRead: () -> Float = {
                            if (motion.enabled) morph.value else if (lyricsMode) 1f else 0f
                        }

                        // 唱片架/沉浸共用的统一内容容器：顶部歌词与下方封面流/歌曲信息同处一个
                        // 可裁剪内容层，共用同一套位移（根节点下滑 translationY）与裁剪规则，不再让歌词像独立浮层。
                        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                        // 共享歌词元素：与下方内容列同处一个内容容器；先绘制歌词、再绘制封面流/信息，
                        // 让它成为内容层的最底层而不是浮在整页之上的独立可点击叠加层。
                        // 同一个 FullScreenLyricsStage 始终存在，在唱片架迷你歌词位置与
                        // 沉浸歌词位置之间随 morph 连续移动/放大，不做两套歌词淡入淡出。
                        // 位置与外接框缩放只在 graphicsLayer 读取，不逐帧重组
                        Box(
                            modifier = Modifier
                                .then(
                                    if (stageImmersive) {
                                        // 沉浸层：位置、高度、左右起点按所在层几何（侧边/全屏）插值
                                        Modifier
                                            .offset(y = lyricsBoxTop)
                                            .fillMaxWidth()
                                            .height(lyricsBoxHeight)
                                    } else {
                                        // 唱片架态：共享 Stage 占满可用区域，再用 graphicsLayer 缩放到迷你歌词
                                        Modifier.fillMaxSize()
                                    }
                                )
                                .padding(
                                    start = if (stageImmersive) lyricsBoxStart else sidePadding,
                                    end = sidePadding
                                )
                                .onGloballyPositioned {
                                    lyricsTargetBounds.value = it.boundsInRoot()
                                }
                        ) {
                            FullScreenLyricsStage(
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
                                // 点击进入沉浸由内容列里的迷你歌词命中区负责，这里不再响应，也不可截获点击
                                onLyricClick = {},
                                lyricClickEnabled = false,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        // 唱片架稳定态由内容列内的内联迷你歌词绘制，共享 Stage 只在沉浸/过渡期显示，
                                        // 保证顶部歌词与歌曲信息复用同一套内容层位移与裁剪，不再单独做跨屏定位
                                        alpha = if (stageImmersive || lyricsLayerComposed) {
                                            presence.value.coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                        val p = morphRead().coerceIn(0f, 1f)
                                        // 迷你歌词与目标盒都由已附着时采集的 boundsInRoot 快照提供；
                                        // 父级下滑拖动会同时等量平移两者，插值结果不受影响，也避免读到已卸载坐标
                                        val start = miniLyricBounds.value
                                        val target = lyricsTargetBounds.value
                                        if (start != null && target != null && target.width > 0f) {
                                            val scale = (miniLyricScale + (1f - miniLyricScale) * p)
                                                .takeIf { it.isFinite() && it > 0f }
                                            if (scale != null) {
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                            val startCenter = start.center
                                            val targetCenter = target.center
                                            val dx = startCenter.x +
                                                (targetCenter.x - startCenter.x) * p - targetCenter.x
                                            val dy = startCenter.y +
                                                (targetCenter.y - startCenter.y) * p - targetCenter.y
                                            if (dx.isFinite()) translationX = dx
                                            if (dy.isFinite()) translationY = dy
                                        }
                                    },
                                horizontalPadding = horizontalPadding,
                                panelWidth = lyricsColumnWidth,
                                nextLineAlphaMorphProvider = morphRead,
                                // 唱片架迷你歌词整句单次绘制，固定 22sp；沉浸态保留基线逐字效果
                                plainLineProvider = { 1f - morphRead() },
                                wrapLines = stageMaxLines,
                                charsPerLine = 0,
                                fixedMainFontSp = if (stageImmersive) null else MiniLyricFontSize.value,
                                sweepFrameLoop = stageImmersive
                            )
                        }

                        // 唱片架态：顶栏下方迷你歌词命中区 + 居中 cover flow；迷你歌词文字由同层共享歌词元素绘制。
                        // 命中区位于内容列中并绘制在共享歌词层之上，任何点击都先落到这里而不是被歌词层截获
                        if (queueLayerComposed) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = ((1f - morph.value * 2.2f).coerceIn(0f, 1f) *
                                            presence.value.coerceIn(0f, 1f))
                                    }
                            ) {
                                Spacer(modifier = Modifier.height(QueueTopBarReserve))
                                // 与旧 QueuePageLyricBlock 同尺寸的占位，负责给出迷你歌词外接框；
                                // 只有当前句文字实际占用的矩形（按文字排版结果算）可点击进入沉浸
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = MelodiaSpacing.xl, vertical = MelodiaSpacing.sm)
                                        .heightIn(min = 66.dp)
                                        .onGloballyPositioned {
                                            miniLyricBounds.value = it.boundsInRoot()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val miniText = fullLyrics.getOrNull(currentLyricIndex)
                                        ?.text?.ifBlank { "♪" } ?: "♪"
                                    val miniTextWidth = remember(miniText, lyricsFont, density) {
                                        val layout = lyricMeasurer.measure(
                                            AnnotatedString(miniText),
                                            style = TextStyle(
                                                fontSize = MiniLyricFontSize,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = lyricsFont
                                            )
                                        )
                                        // 实测文字左右各加 40dp，再夹在可用宽度内，不铺满屏宽
                                        (with(density) { layout.size.width.toDp() } +
                                            MiniLyricClickToleranceX * 2)
                                            .coerceAtMost(maxWidth)
                                    }
                                    // 唱片架顶部歌词：与封面流/歌曲信息同处内容列内联排版，
                                    // 直接跟随整页下滑 translationY 与统一裁剪，不使用独立全屏定位层
                                    if (!stageImmersive && !lyricsLayerComposed) {
                                        FullScreenLyricsStage(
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
                                            onLyricClick = {},
                                            lyricClickEnabled = false,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(66.dp),
                                            horizontalPadding = horizontalPadding,
                                            panelWidth = lyricsColumnWidth,
                                            nextLineAlphaMorphProvider = { 0f },
                                            plainLineProvider = { 1f },
                                            wrapLines = 1,
                                            charsPerLine = 0,
                                            fixedMainFontSp = MiniLyricFontSize.value,
                                            sweepFrameLoop = false
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .offset(y = -MiniLyricClickTextCenterShift)
                                            .size(miniTextWidth, MiniLyricClickHeight)
                                            .pressable(MelodiaPress.None) {
                                                if (BuildConfig.DEBUG) {
                                                    Log.d(
                                                        "MelodiaPresentation",
                                                        "click hit(miniLyric): visible=$visible lyricsMode=$lyricsMode stageImmersive=$stageImmersive hostSideDocked=$hostSideDocked isPanelFullscreen=$isSidebarFullscreen"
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
                                    onPlayAtIndex = onPlayAtIndex,
                                    recenterRequest = recenterRequest,
                                    interactionChannel = interactionChannel,
                                    centerBounds = coverCenterBounds,
                                    // 过渡一开始居中卡片立即让位给浮动封面（同一帧互补，避免旧封面闪帧）
                                    centerCardAlphaProvider = {
                                        if (morph.value > 0.001f || presence.value < 0.999f) 0f else 1f
                                    },
                                    // 倒影/信息条随同一条形态进度淡出/淡入，不做额外动画通道
                                    centerRevealAlphaProvider = {
                                        if (presence.value < 0.999f) {
                                            0f
                                        } else {
                                            (1f - morph.value).coerceIn(0f, 1f)
                                        }
                                    },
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
                            (presence.value.coerceIn(0f, 1f) *
                                (1f - morphRead().coerceIn(0f, 1f))).coerceIn(0f, 1f)
                        }
                        var targetRootBounds by remember { mutableStateOf<Rect?>(null) }
                        Box(
                            modifier = Modifier
                                .offset(x = coverTargetLeft, y = coverTargetTop)
                                .size(coverSize)
                                .onGloballyPositioned { targetRootBounds = it.boundsInRoot() }
                                .graphicsLayer {
                                    val p = morphRead().coerceIn(0f, 1f)
                                    val pres = presence.value.coerceIn(0f, 1f)
                                    val shelfRect = coverCenterBounds.current()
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
                            // 封面本体：边框与阴影随 presence 连续插值（普通页阴影 → 队列页描边）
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
                            ) {
                                AntiFlickerCoverImage(
                                    url = coverUrl,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            // 倒影：与封面共用同一层 2D 变换，因此间距与缩放始终跟随封面；
                            // 透明度 / 高度 / 渐变强度随同一过渡进度连续淡入淡出，不再等封面到位后闪现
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
                                AntiFlickerCoverImage(
                                    url = coverUrl,
                                    modifier = Modifier
                                        .requiredSize(coverSize)
                                        .graphicsLayer { scaleY = -1f }
                                )
                            }
                        }

                        // 底栏：覆盖在内容之上，不参与内容列高；圆形中性按钮组。
                        // 三种状态共用同一套间距：左 = 右 = 底 = 封面外侧安全边距（宽 68dp / 窄 52dp）。
                        // 侧边层居中；全屏沉浸贴封面所在侧；全屏唱片架随触摸侧；层间切换按 dockT 连续位移。
                        val barMargin = queueControlBarMargin(wideProgress)
                        // 唱片架与沉浸共用同一套左右手判定与水平定位逻辑，不再给沉浸单独算锚点
                        val barFullTargetOnRight = controlsOnRight
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .zIndex(3f)
                                .graphicsLayer { alpha = presence.value.coerceIn(0f, 1f) }
                                .padding(
                                    start = barMargin,
                                    end = barMargin,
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
                                onToggleView = { onToggleLyricsMode(!lyricsMode) },
                                onPlayPrevious = onPlayPrevious,
                                onTogglePlayPause = onTogglePlayPause,
                                onPlayNext = onPlayNext,
                                onCyclePlayMode = onCyclePlayMode,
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
                            lyricsMode = lyricsMode,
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
private fun lerpDp(start: androidx.compose.ui.unit.Dp, stop: androidx.compose.ui.unit.Dp, fraction: Float): androidx.compose.ui.unit.Dp =
    start + (stop - start) * fraction.coerceIn(0f, 1f)

// 底色柔化：往自身灰度方向混一点，降低饱和度但不改变明度
private fun Color.desaturate(amount: Float): Color {    val luma = 0.299f * red + 0.587f * green + 0.114f * blue
    return lerp(this, Color(luma, luma, luma, alpha), amount)
}

private fun Color.darken(amount: Float): Color = lerp(this, Color.Black, amount)

// 顶栏标题：左侧两个按钮由播放容器统一渲染（与侧边/全屏播放页同一个实例、同一落点），
// 这里只负责纯歌词态的歌名/歌手，并留出与按钮组等宽的起始占位。
@Composable
private fun QueuePageTopBar(
    lyricsMode: Boolean,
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
                    10.dp,
                end = QueueTopBarStartInset
            )
            .padding(bottom = MelodiaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (lyricsMode) {
            Column(modifier = Modifier.weight(1f)) {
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
}

// 唱片架态顶栏下的迷你歌词由共享 FullScreenLyricsStage 以「整句单次绘制」方式渲染（见上方调用），
// 这里不再保留旧的逐字/双行实现，避免两套歌词同时存在。

