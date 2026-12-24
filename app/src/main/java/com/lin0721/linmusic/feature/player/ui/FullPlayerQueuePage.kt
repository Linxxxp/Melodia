package com.lin0721.linmusic.feature.player.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
// 底栏预留 = 顶/底内边距 + 按钮高度（与底栏实际 padding 同步）
private val QueueBottomBarReserve = 108.dp
private val QueueLyricBlockCenter = 93.dp
// 迷你歌词字号：唱片架顶部那行大字，与沉浸态共用同一套排版、只是缩放到这个字号
private const val MiniLyricFontSp = 26f
// 迷你歌词点击命中：按当前句实际渲染宽度左右各放宽，高度覆盖整行
private val MiniLyricClickToleranceX = 40.dp
private val MiniLyricClickHeight = 52.dp
// 共享歌词元素垂直居中时当前句略高于盒子中心（下一句在下方），点击框同步上移同样的量
private val MiniLyricClickTextCenterShift = 20.dp
// 唱片架/纯歌词形态里顶栏与底栏按钮组统一静置 5 秒自动隐藏
private const val QueuePageIdleHideMs = 5_000L
// 形态过渡与进出场统一用同一条弹簧：三种形态之间来回都走这条曲线
private const val MorphSpringDamping = 0.92f
private const val MorphSpringStiffness = 210f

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
    // 容器级共用左上角按钮的显隐（跟随页面静置淡出，切形态时不重建按钮）
    onTopBarVisibleChange: (Boolean) -> Unit = {},
    // 顶栏/底栏显隐由宿主持有，跨断点迁移承载树时沿用
    barVisible: Boolean? = null,
    onBarVisibleChange: (Boolean) -> Unit = {},
    // 从普通播放页切进唱片架/沉浸时递增，强制显示按钮并重置 5 秒静置计时
    visibilityResetKey: Int = 0,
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
    // 暂停时左上角按钮组与底栏控制组保持可见，不参与自动隐藏计时；恢复播放后重新开始计时
    LaunchedEffect(visible, isPlaying, visibilityResetKey) {
        if (!visible) return@LaunchedEffect
        if (!isPlaying) {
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
    // 暂停态按钮组常显，不依赖计时状态
    val showFloatingBar = floatingBarVisible || !isPlaying
    val topBarVisibleCallback by rememberUpdatedState(onTopBarVisibleChange)
    LaunchedEffect(visible, showFloatingBar) {
        topBarVisibleCallback(visible && showFloatingBar)
    }

    // 形态切换进度：0 = 唱片架，1 = 纯歌词。只由这里驱动，绘制期读取，不逐帧重组
    val morph = remember { Animatable(if (lyricsMode) 1f else 0f) }
    var lyricsLayerComposed by remember { mutableStateOf(lyricsMode) }
    var queueLayerComposed by remember { mutableStateOf(!lyricsMode) }
    var initializedMode by remember { mutableStateOf(lyricsMode) }
    // 居中封面真实外接框查询器；过渡起点在切换瞬间取一次快照，不再随每个绘制帧变化
    val coverCenterBounds = remember { CoverFlowCenterBounds() }
    val morphStartBounds = remember { MorphStartBounds() }
    // 共享歌词元素：迷你歌词外接框（唱片架态）与右侧歌词栏外接框（纯歌词态）
    val miniLyricBounds = remember { mutableStateOf<Rect?>(null) }
    val lyricsTargetBounds = remember { mutableStateOf<Rect?>(null) }
    // 从普通播放页进入：封面从播放页封面外接框连续移动到目标位置（尺寸、位置、圆角都不跳变）
    val playerCoverBounds = LocalPlayerCoverBounds.current
    val entry = remember { Animatable(1f) }
    var entryStart by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(visible) {
        if (!visible) {
            // 退出也要对称：共用封面沿同一条弹簧回到普通播放页封面位置，全程只有一个封面
            entry.animateTo(0f, motion.spec(spring(dampingRatio = MorphSpringDamping, stiffness = MorphSpringStiffness)))
            entryStart = null
            return@LaunchedEffect
        }
        entryStart = playerCoverBounds?.bounds
        entry.snapTo(0f)
        entry.animateTo(1f, motion.spec(spring(dampingRatio = MorphSpringDamping, stiffness = MorphSpringStiffness)))
        entryStart = null
    }

    LaunchedEffect(visible, lyricsMode) {
        if (!visible) return@LaunchedEffect
        val target = if (lyricsMode) 1f else 0f
        if (initializedMode == lyricsMode && morph.value == target) return@LaunchedEffect
        initializedMode = lyricsMode
        if (lyricsMode) {
            lyricsLayerComposed = true
            queueLayerComposed = true
            // 起点严格取唱片架当前居中封面在屏幕上的实际外接框（含当前缩放/旋转）
            if (coverCenterBounds.current() == null) {
                withTimeoutOrNull(100L) {
                    while (coverCenterBounds.current() == null) {
                        withFrameNanos { }
                    }
                }
            }
            // 刚进入时起点取普通播放页封面，避免先跳到唱片架中心卡再过渡
            val entryAnchor = if (entry.value < 0.5f) playerCoverBounds?.bounds else null
            (entryAnchor ?: coverCenterBounds.current())?.let { morphStartBounds.value = it }
            morph.animateTo(
                targetValue = 1f,
                animationSpec = motion.spec(spring(dampingRatio = MorphSpringDamping, stiffness = MorphSpringStiffness))
            )
            queueLayerComposed = false
        } else {
            lyricsLayerComposed = true
            if (!queueLayerComposed) {
                queueLayerComposed = true
            }
            // 等唱片架完成布局并给出当前居中封面外接框后再启动回程，避免从旧位置起步
            withTimeoutOrNull(160L) {
                while (coverCenterBounds.current() == null) {
                    withFrameNanos { }
                }
            }
            coverCenterBounds.current()?.let { morphStartBounds.value = it }
            morph.animateTo(
                targetValue = 0f,
                animationSpec = motion.spec(spring(dampingRatio = MorphSpringDamping, stiffness = MorphSpringStiffness))
            )
            lyricsLayerComposed = false
        }
    }

    // 容器内平级形态：以状态过渡显隐，不再作为全屏覆盖层从底部滑入弹出
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(uiTween(200)),
        exit = fadeOut(uiTween(180))
    ) {
        ImmersiveTheme(base = colors.base) {
            // 整页盖住下层播放页：先铺一层不透明的 base 底色，再叠沉浸背景（背景本身是半透明的，
            // 只靠它挡不住下面那张播放页，会透出封面和控件）
            FlowCoverBackdrop(
                baseColor = colors.base,
                // 只在播放中且页面可见时推进流光：暂停/收起就停在当前相位
                playing = visible && isPlaying,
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
                    // 仍然不透明（挡住下层播放页），但底色去一点饱和度、再压一层自上而下的暗渐变，
                    // 回到上一版那种柔和的取色底，而不是一块实色
                    .background(
                        Brush.verticalGradient(
                            0f to colors.base.desaturate(0.30f),
                            0.55f to colors.base.desaturate(0.30f).darken(0.10f),
                            1f to colors.base.desaturate(0.30f).darken(0.24f)
                        )
                    )
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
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
                        val wide = maxW >= 600.dp
                        // 沉浸两态：侧边（停靠）态封面在上、歌词在下；全屏态封面在左、歌词在右。
                        // 两态由与唱片架同一套侧边/全屏状态驱动，密度/断点变化时保持当前是侧边还是全屏
                        val immersiveDocked = lyricsMode && onToggleSidebarFullscreen != null &&
                            !isSidebarFullscreen
                        val sidePadding = if (wide) 16.dp else 10.dp
                        val coverGap = if (wide) 28.dp else 18.dp
                        val coverLeftInset = if (wide) 68.dp else 52.dp
                        // 全屏态：封面在左，与右侧歌词栏同一套上下居中
                        val fullCoverSize = if (wide) {
                            minOf(maxW * 0.27f, maxH * 0.52f, 280.dp)
                        } else {
                            minOf(maxW * 0.26f, maxH * 0.40f).coerceIn(90.dp, 172.dp)
                        }
                        val fullLyricsStart = coverLeftInset + fullCoverSize + coverGap
                        // 侧边态：封面按可用宽度定尺寸、水平居中靠上；歌词区铺满其下方剩余高度
                        val dockCoverSize = minOf(maxW - sidePadding * 2, maxH * 0.36f, 260.dp)
                            .coerceAtLeast(72.dp)
                        val dockCoverTop = QueueTopBarReserve + MelodiaSpacing.sm
                        val dockLyricsTop = dockCoverTop + dockCoverSize + MelodiaSpacing.md
                        val dockLyricsHeight = (maxH - dockLyricsTop - QueueBottomBarReserve)
                            .coerceAtLeast(80.dp)
                        val dockLyricsWidth = (maxW - sidePadding * 2).coerceAtLeast(1.dp)
                        val coverSize = if (immersiveDocked) dockCoverSize else fullCoverSize
                        val coverTargetLeft = if (immersiveDocked) {
                            (maxW - dockCoverSize) / 2
                        } else {
                            coverLeftInset
                        }
                        val coverTargetTop = if (immersiveDocked) {
                            dockCoverTop
                        } else {
                            (maxH - fullCoverSize) / 2
                        }
                        val coverShape = RoundedCornerShape(CoverFlowCorner)
                        val fontScale = lyricsStyle?.fontScale ?: 1f
                        // 封面占位与字号来自同一组可用宽度：歌词栏 = 面板宽 - 封面占位 - 侧留白
                        val horizontalPadding = if (wide) 12.dp else 6.dp
                        val lyricsColumnWidth = (
                            if (immersiveDocked) {
                                dockLyricsWidth
                            } else {
                                (maxW - fullLyricsStart - sidePadding).coerceAtLeast(1.dp)
                            }
                            ) - horizontalPadding * 2
                        val lyricsVisibleHeight = if (immersiveDocked) dockLyricsHeight else maxH
                        val currentFullText = fullLyrics.getOrNull(currentLyricIndex)?.text?.ifBlank { "♪" } ?: ""
                        val bigMainFontSp = computeLyricMainFontSize(
                            text = currentFullText,
                            visibleWidth = lyricsColumnWidth,
                            visibleHeight = lyricsVisibleHeight,
                            horizontalPadding = horizontalPadding,
                            density = density,
                            measurer = lyricMeasurer,
                            lyricsFont = lyricsFont,
                            fontSizeSetting = effectiveLyricTextSize,
                            fontScale = fontScale
                        )
                        val miniLyricScale = (MiniLyricFontSp / bigMainFontSp).coerceIn(0.2f, 1.8f)
                        val morphRead: () -> Float = {
                            if (motion.enabled) morph.value else if (lyricsMode) 1f else 0f
                        }
                        // 迷你歌词只在唱片架形态生效；用 derivedStateOf 让布尔值只在跨过中点时翻转，
                        // 不在每个绘制帧里触发重组
                        val miniLyricMode by remember(motion.enabled) {
                            derivedStateOf {
                                val p = if (motion.enabled) morph.value else if (lyricsMode) 1f else 0f
                                p < 0.5f
                            }
                        }

                        // 唱片架态：顶栏下方迷你歌词占位 + 居中 cover flow；迷你歌词的文字由下方共享歌词元素绘制
                        if (queueLayerComposed) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = (1f - morph.value * 2.2f).coerceIn(0f, 1f)
                                    }
                            ) {
                                Spacer(modifier = Modifier.height(QueueTopBarReserve))
                                // 与旧 QueuePageLyricBlock 同尺寸的占位，负责给出迷你歌词外接框；
                                // 命中区按当前句实际渲染宽度（左右各放宽 40dp）+ 整行高度算，不铺满屏宽
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = MelodiaSpacing.xl, vertical = MelodiaSpacing.sm)
                                        .heightIn(min = 66.dp)
                                        .onGloballyPositioned { miniLyricBounds.value = it.boundsInRoot() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val miniText = fullLyrics.getOrNull(currentLyricIndex)
                                        ?.text?.ifBlank { "♪" } ?: "♪"
                                    val miniTextWidth = remember(miniText, lyricsFont) {
                                        val layout = lyricMeasurer.measure(
                                            AnnotatedString(miniText),
                                            style = TextStyle(
                                                fontSize = MiniLyricFontSp.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = lyricsFont
                                            )
                                        )
                                        (with(density) { layout.size.width.toDp() } +
                                            MiniLyricClickToleranceX * 2)
                                            .coerceAtMost(maxWidth)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .offset(y = -MiniLyricClickTextCenterShift)
                                            .size(miniTextWidth, MiniLyricClickHeight)
                                            .pressable(MelodiaPress.None) { onToggleLyricsMode(true) }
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
                                        if (morph.value > 0.001f || entry.value < 0.999f) 0f else 1f
                                    },
                                    // 倒影/信息条随同一条形态进度淡出/淡入，不做额外动画通道
                                    centerRevealAlphaProvider = {
                                        (1f - morph.value).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(QueueBottomBarReserve))
                            }
                        }

                        // 共享歌词元素：同一个 FullScreenLyricsStage 始终存在，在唱片架迷你歌词位置与
                        // 沉浸歌词位置之间随 morph 连续移动/放大，不做两套歌词淡入淡出。
                        // 位置与外接框缩放只在 graphicsLayer 读取，不逐帧重组
                        Box(
                            modifier = Modifier
                                .then(
                                    if (immersiveDocked) {
                                        Modifier
                                            .offset(y = dockLyricsTop)
                                            .fillMaxWidth()
                                            .height(dockLyricsHeight)
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                )
                                .padding(
                                    start = if (immersiveDocked) sidePadding else fullLyricsStart,
                                    end = sidePadding
                                )
                                .onGloballyPositioned { lyricsTargetBounds.value = it.boundsInRoot() }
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
                                // 点击进入沉浸由上方按文字排版矩形算出的命中区负责，这里不再整块响应
                                onLyricClick = {},
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val p = morphRead().coerceIn(0f, 1f)
                                        val start = miniLyricBounds.value
                                        val target = lyricsTargetBounds.value
                                        if (start != null && target != null && target.width > 0f) {
                                            val scale = miniLyricScale + (1f - miniLyricScale) * p
                                            scaleX = scale
                                            scaleY = scale
                                            val startCenter = start.center
                                            val targetCenter = target.center
                                            translationX = startCenter.x +
                                                (targetCenter.x - startCenter.x) * p - targetCenter.x
                                            translationY = startCenter.y +
                                                (targetCenter.y - startCenter.y) * p - targetCenter.y
                                        }
                                        // 下滑收起时整页在父级统一位移，迷你歌词与页面同一位移来源、
                                        // 同一比例，这里不再做任何独立抵消或渐隐
                                    },
                                horizontalPadding = horizontalPadding,
                                panelWidth = lyricsColumnWidth,
                                nextLineAlphaMorphProvider = morphRead,
                                // 唱片架顶部那行是迷你歌词：只做整句级轻过渡，单次绘制、不做逐字流光
                                miniMode = miniLyricMode
                            )
                        }

                        // 共享封面：随形态进度在唱片架居中封面矩形与沉浸目标矩形之间平移+缩放
                        var targetRootBounds by remember { mutableStateOf<Rect?>(null) }
                        Box(
                            modifier = Modifier
                                .offset(x = coverTargetLeft, y = coverTargetTop)
                                .size(coverSize)
                                .onGloballyPositioned { targetRootBounds = it.boundsInRoot() }
                                .graphicsLayer {
                                    val p = morph.value
                                    // 唱片架态用进入进度把封面从播放页封面矩形送到唱片架中心卡；
                                    // 沉浸态由形态进度接管（起点同样是播放页封面）
                                    val progress = if (p > 0.001f) p else entry.value
                                    val start = morphStartBounds.value ?: entryStart
                                    val target = targetRootBounds
                                    // 与居中卡片隐藏条件互补：过渡结束同一帧交给卡片，不做双份渲染
                                    alpha = if (p > 0.001f) 1f else if (entry.value < 0.999f) 1f else 0f
                                    if (start != null && target != null && target.width > 0f && progress < 1f) {
                                        val startCenter = start.center
                                        val targetCenter = target.center
                                        translationX = startCenter.x + (targetCenter.x - startCenter.x) * progress - targetCenter.x
                                        translationY = startCenter.y + (targetCenter.y - startCenter.y) * progress - targetCenter.y
                                        val startScale = start.width / target.width
                                        val scale = startScale + (1f - startScale) * progress
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                }
                                .clip(coverShape)
                                .border(
                                    width = 1.dp,
                                    color = MelodiaColors.Outline.copy(alpha = 0.35f),
                                    shape = coverShape
                                )
                                .then(
                                    if (lyricsMode) {
                                        // 沉浸态点封面切到唱片架
                                        Modifier.pressable(MelodiaPress.None) { onToggleLyricsMode(false) }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            AntiFlickerCoverImage(
                                url = coverUrl,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // 底栏：覆盖在内容之上，不参与内容列高；圆形中性按钮组。
                        // 水平基准取沉浸态封面的水平中心（侧边态封面居中即页面中心），左侧落点后镜像到右侧
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                // 控制栏整体向内收：左右 40dp、下 64dp，横竖屏/侧边/全屏统一
                                .padding(horizontal = 40.dp)
                                .padding(top = 4.dp, bottom = 64.dp)
                        ) {
                            PlayerFloatingControlBar(
                                isQueueActive = !lyricsMode,
                                isPlaying = isPlaying,
                                playMode = playMode,
                                controlsOnRight = controlsOnRight,
                                anchorCenterX = coverTargetLeft + coverSize / 2,
                                horizontalInset = 40.dp,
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
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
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

// 形态过渡起点快照（普通引用，不触发重组；由 morph 绘制帧驱动重算）
private class MorphStartBounds {
    var value: Rect? = null
}

// 底色柔化：往自身灰度方向混一点，降低饱和度但不改变明度
private fun Color.desaturate(amount: Float): Color {
    val luma = 0.299f * red + 0.587f * green + 0.114f * blue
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
            // 与侧边播放页完全同一条落点：状态栏 inset + 16dp，按钮组布局起始 4dp gutter + 24dp
            .padding(top = melodiaStatusBarTopPadding() + FullPlayerTopBarTopInset)
            .padding(
                start = FullPlayerTopBarHorizontalInset +
                    PlayerColumnMetrics.ColumnOuterGutter +
                    fullPlayerCollapseButtonsLayoutWidth(hasSidebarToggle) +
                    10.dp,
                end = FullPlayerTopBarHorizontalInset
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

// 唱片架态顶栏下的双行歌词：当前句加粗、字号更大，下一句小一号、透明度低一些；
// 换句时整块向上滑出/滑入一次短过渡（不做逐字动画）。无歌词时退化为「纯音乐 / 暂无歌词 / 加载点」，
// 高度留最小占位，避免整块忽有忽无把封面顶来顶去
@Composable
private fun QueuePageLyricBlock(
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isPlaying: Boolean,
    isLoading: Boolean
) {
    val currentLine = resolveMiniLyricContent(lyrics, currentLyricIndex, isLoading, S.player.lyrics)
    val nextText = if (!currentLine.dimmed && currentLine.text != null) {
        lyrics.getOrNull(currentLyricIndex + 1)?.text?.takeIf { it.isNotBlank() }
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.xl, vertical = MelodiaSpacing.sm)
            .heightIn(min = 66.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = currentLine to nextText,
            transitionSpec = {
                (slideInVertically(tween(280)) { it / 2 } + fadeIn(tween(280))) togetherWith
                    (slideOutVertically(tween(280)) { -it / 2 } + fadeOut(tween(180)))
            },
            label = "queue_page_lyric"
        ) { state ->
            val line = state.first
            val next = state.second
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (line.text == null) {
                    LoadingDotsAnimation(
                        color = MelodiaColors.TextPrimary.copy(alpha = 0.35f),
                        isPlaying = isPlaying
                    )
                } else {
                    Text(
                        text = line.text,
                        color = MelodiaColors.TextPrimary.copy(alpha = if (line.dimmed) 0.45f else 1f),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (next != null) {
                        Spacer(modifier = Modifier.size(MelodiaSpacing.sm))
                        Text(
                            text = next,
                            color = MelodiaColors.TextSecondary.copy(alpha = 0.55f),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
