package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.plugin.LayoutLyricsPadding
import com.lin0721.linmusic.core.plugin.LayoutLyricsStyle
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaPlayerPanelAtStart
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PillRadius
import com.lin0721.linmusic.core.ui.theme.uiEnter
import com.lin0721.linmusic.core.ui.theme.uiExit
import com.lin0721.linmusic.core.ui.theme.rememberMelodiaPlayerPanelWidth
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.ChevronUp

private val LeftColumnMaxWidth = 420.dp
private val LeftColumnPreferredMinWidth = 336.dp
private val LeftColumnStartPadding = 48.dp
private val LeftColumnCompactStartPadding = 16.dp
private val ColumnGap = 56.dp
private val CompactColumnGap = 24.dp
private val WideCompactThreshold = 760.dp
private val WideComfortableThreshold = 1020.dp
internal val RightColumnEndPadding = 24.dp
// 宿主横屏单列排版：歌词栏窄于这个宽度时整栏不参与组合（停靠态该栏宽度为 0）
internal val HostLyricsPaneMinWidth = 260.dp
private val NoLyricsHeight = 56.dp

// 手动滚动歌词松手后停留多久再回到当前行，与全屏歌词页一致
internal const val LYRICS_RESUME_DELAY_MS = 3000L
private const val DEFAULT_LEFT_FRACTION = 0.4f
private const val MAX_ADAPTIVE_LEFT_FRACTION = 0.48f
// 宿主排版左栏最多占可用宽度的比例，更窄的窗口下按比例收缩，给歌词栏留出空间
private const val MAX_HOST_LEFT_FRACTION = 0.5f
private const val DEFAULT_LYRICS_MAX_WIDTH = 760f

internal data class WideLayoutMetrics(
    val leftFraction: Float,
    val leftStartPadding: Dp,
    val columnGap: Dp
)

// 中等宽屏窗口下收窄外留白并适度提高左栏占比，确保播控行有足够展示空间；大屏维持原比例
internal fun calculateWideLayoutMetrics(
    totalWidth: Dp,
    requestedLeftFraction: Float?
): WideLayoutMetrics {
    val progress = ((totalWidth - WideCompactThreshold) / (WideComfortableThreshold - WideCompactThreshold))
        .coerceIn(0f, 1f)
    val startPadding = lerp(LeftColumnCompactStartPadding, LeftColumnStartPadding, progress)
    val columnGap = lerp(CompactColumnGap, ColumnGap, progress)
    if (requestedLeftFraction != null) {
        return WideLayoutMetrics(
            leftFraction = requestedLeftFraction.coerceIn(0.1f, 0.9f),
            leftStartPadding = startPadding,
            columnGap = columnGap
        )
    }
    val availableWidth = (totalWidth - columnGap).coerceAtLeast(0.dp)
    val neededFraction = if (availableWidth > 0.dp) {
        (LeftColumnPreferredMinWidth + startPadding) / availableWidth
    } else {
        DEFAULT_LEFT_FRACTION
    }
    val leftFraction = neededFraction.coerceIn(DEFAULT_LEFT_FRACTION, MAX_ADAPTIVE_LEFT_FRACTION)
    return WideLayoutMetrics(
        leftFraction = leftFraction,
        leftStartPadding = startPadding,
        columnGap = columnGap
    )
}

// 宿主单列排版里歌词栏与左列的间距：按全屏最终宽度取一次，铺开动画期间保持不变，
// 歌词栏只做宽度变化、不跟着间距一起重排
internal fun hostLyricsPaneGap(totalWidth: Dp): Dp =
    calculateWideLayoutMetrics(totalWidth, null).columnGap

private const val WIDE_LYRICS_KEY = "wide_lyrics"
private const val WIDE_BOTTOM_SPACER_KEY = "wide_bottom_spacer"

// 平板横屏全屏播放器：左栏封面与播放控件固定不动；右栏可整体滚动，第一屏是歌词，往下接信息卡片网格。
// 按下点落在某行歌词文字上再拖动时滚动歌词，其余位置拖动滚动整栏
@Composable
fun FullPlayerWideLayout(
    sourceBar: @Composable (Modifier) -> Unit,
    // 第二个参数是封面左右留白：交给共享组件内部的 contentPadding，
    // 两态的「留白 → 1:1 → 投影 → clip(shape)」修饰符顺序因此逐字相同
    cover: @Composable (Modifier, Dp) -> Unit,
    playbackControls: @Composable ColumnScope.() -> Unit,
    lyrics: List<LyricLine>,
    isLyricsLoading: Boolean,
    currentLyricIndex: Int,
    activeLyricIndices: Set<Int> = emptySet(),
    highlightColor: Color,
    lyricColors: PluginLyricColors = PluginLyricColors(),
    currentPositionProvider: () -> Long,
    isPlaying: Boolean,
    onLyricClick: (LyricLine) -> Unit,
    onSeek: (Long) -> Unit = {},
    onLyricsVisibleChange: (Boolean) -> Unit,
    infoCards: LazyListScope.() -> Unit,
    modifier: Modifier = Modifier,
    // 插件布局：替换左栏的封面与播放控件，leftFraction 为左栏宽度占比
    pluginLeftColumn: (@Composable () -> Unit)? = null,
    leftFraction: Float? = null,
    // 停靠竖排为了把首屏塞进视口而对封面做的额外内缩；全屏左栏沿用同一值，两态封面边长因此完全一致
    coverExtraInset: Dp = 0.dp,
    // 插件去掉宿主顶栏时为假；overlay 在整页左上角补收起按钮等
    showSourceBar: Boolean = true,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    // 右栏歌词的插件排版，以及信息卡片开关
    lyricsStyle: LayoutLyricsStyle? = null,
    lyricsPadding: LayoutLyricsPadding? = null,
    lyricsMaxWidth: Float? = null,
    showCards: Boolean = true
) {
    // 左栏以侧栏停靠态那一列为基准：宽度、封面尺寸、歌曲信息排布、播放按钮大小与左右留白全部对齐停靠页，
    // 不再按窗口比例另算一套（按比例算出来会窄一截，按钮和封面都比停靠页小一圈）
    val dockColumnWidth = rememberMelodiaPlayerPanelWidth()
    // 宿主排版（非插件）走与停靠竖排同一套纵向度量，见下方左栏
    val hostLeftColumn = pluginLeftColumn == null && leftFraction == null
    Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (showSourceBar) sourceBar(
            Modifier
                .fillMaxWidth()
                // 与停靠竖排完全相同的横向留白：外部 gutter + 图标区左右 24，
                // 收起/侧栏切换图标的 x 坐标两态一致（之前少了 gutter，全屏会偏左 4dp）
                .padding(horizontal = PlayerColumnMetrics.ColumnOuterGutter)
                .padding(horizontal = MelodiaSpacing.lg)
                .padding(top = MelodiaSpacing.md)
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                // 宿主排版不再额外加顶部留白：停靠竖排的封面顶部留白由下方 HostCoverTopGap 统一给出
                .padding(top = if (hostLeftColumn) 0.dp else MelodiaSpacing.sm, bottom = MelodiaSpacing.md)
        ) {
            val layoutMetrics = calculateWideLayoutMetrics(maxWidth, leftFraction)
            // 插件布局自带左右分栏比例，维持原有排版；宿主排版直接用停靠面板宽度，
            // 只在极窄窗口下按比例收一收，保证歌词栏不被挤没
            val hostColumnWidth = if (leftFraction == null) {
                val available = (maxWidth - layoutMetrics.columnGap).coerceAtLeast(0.dp)
                dockColumnWidth.coerceAtMost(available * MAX_HOST_LEFT_FRACTION)
            } else {
                null
            }
            // 播控列放在面板停靠的一侧：面板停在右侧时播控列也在右侧、歌词在左。
            // 展开/收回时内容不再从一侧横跳到另一侧，视觉重心与停靠态一致
            val controlsAtStart = LocalMelodiaPlayerPanelAtStart.current
            val columnInset = if (hostColumnWidth != null) 0.dp else layoutMetrics.leftStartPadding
            val lyricsPane: @Composable RowScope.() -> Unit = {
                WideRightColumn(
                    lyrics = lyrics,
                    isLyricsLoading = isLyricsLoading,
                    currentLyricIndex = currentLyricIndex,
                    activeLyricIndices = activeLyricIndices,
                    highlightColor = highlightColor,
                    lyricColors = lyricColors,
                    currentPositionProvider = currentPositionProvider,
                    isPlaying = isPlaying,
                    onLyricClick = onLyricClick,
                    onSeek = onSeek,
                    onLyricsVisibleChange = onLyricsVisibleChange,
                    infoCards = infoCards,
                    lyricsStyle = lyricsStyle,
                    lyricsPadding = lyricsPadding,
                    lyricsMaxWidth = lyricsMaxWidth,
                    showCards = showCards,
                    modifier = Modifier
                        .weight(if (hostColumnWidth != null) 1f else 1f - layoutMetrics.leftFraction)
                        .fillMaxHeight()
                        // 外侧留白跟着播控列的位置镜像
                        .padding(
                            start = if (controlsAtStart) 0.dp else RightColumnEndPadding,
                            end = if (controlsAtStart) RightColumnEndPadding else 0.dp
                        )
                )
            }
            // 宿主排版按停靠卡片的像素算式取列宽：面板宽与 sm 各自取整后相加得到与停靠卡片同宽的 px，
            // 再两侧各留 gutter，内容宽度与停靠态逐像素相同（直接用 448dp 一次取整在小数密度下会差 1px）
            val density = LocalDensity.current
            val hostColumnOuterWidth = with(density) {
                (dockColumnWidth.roundToPx() + MelodiaSpacing.sm.roundToPx()).toDp()
            }
            val hostGutter = if (hostColumnWidth != null) PlayerColumnMetrics.ColumnOuterGutter else 0.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (!controlsAtStart) {
                    lyricsPane()
                    Spacer(modifier = Modifier.width(layoutMetrics.columnGap))
                }
                Box(
                    modifier = Modifier
                        .then(
                            if (hostColumnWidth != null) {
                                Modifier.width(hostColumnOuterWidth)
                            } else {
                                Modifier.weight(layoutMetrics.leftFraction)
                            }
                        )
                        .fillMaxHeight()
                        .padding(
                            start = if (hostColumnWidth != null) hostGutter else if (controlsAtStart) columnInset else 0.dp,
                            end = if (hostColumnWidth != null) hostGutter else if (controlsAtStart) 0.dp else columnInset
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (pluginLeftColumn != null) {
                        Box(modifier = Modifier.widthIn(max = LeftColumnMaxWidth).fillMaxSize()) {
                            pluginLeftColumn()
                        }
                    } else if (hostColumnWidth != null) {
                        // 与停靠竖排完全相同的纵向链路：顶部 44 留白 → 方形封面 → 8 留白 → 歌曲信息/歌词行/进度/按钮/快捷操作，
                        // 因此两态的封面上沿、信息区、进度条、按钮行纵向落点对得上
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(modifier = Modifier.height(PlayerColumnMetrics.CoverTopGap))
                            // 封面走与停靠态完全一致的修饰符链：左右留白作为组件的 contentPadding 传入，
                            // 组件内部依次是 padding → 1:1 → shadow(clip=false) → clip(shape)，
                            // 与停靠态逐字相同，投影节点与裁剪顺序不再有差别
                            cover(
                                Modifier.fillMaxWidth(),
                                PlayerColumnMetrics.CoverSidePadding + coverExtraInset
                            )
                            Spacer(modifier = Modifier.height(PlayerColumnMetrics.CoverBottomGap))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PlayerColumnMetrics.ControlBlockInset)
                            ) {
                                playbackControls()
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .widthIn(max = LeftColumnMaxWidth)
                                .fillMaxSize(),
                            verticalArrangement = Arrangement.Center
                        ) {
                            // 封面取栏宽与扣掉控件后剩余高度中较小者，控件区始终完整可见
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                cover(Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true), 0.dp)
                            }
                            Spacer(modifier = Modifier.height(MelodiaSpacing.md))
                            playbackControls()
                        }
                    }
                }
                if (controlsAtStart) {
                    Spacer(modifier = Modifier.width(layoutMetrics.columnGap))
                    lyricsPane()
                }
            }
        }
    }
    overlay?.invoke(this)
    }
}

@Composable
private fun WideRightColumn(
    lyrics: List<LyricLine>,
    isLyricsLoading: Boolean,
    currentLyricIndex: Int,
    activeLyricIndices: Set<Int> = emptySet(),
    highlightColor: Color,
    lyricColors: PluginLyricColors = PluginLyricColors(),
    currentPositionProvider: () -> Long,
    isPlaying: Boolean,
    onLyricClick: (LyricLine) -> Unit,
    onSeek: (Long) -> Unit = {},
    onLyricsVisibleChange: (Boolean) -> Unit,
    infoCards: LazyListScope.() -> Unit,
    lyricsStyle: LayoutLyricsStyle? = null,
    lyricsPadding: LayoutLyricsPadding? = null,
    lyricsMaxWidth: Float? = null,
    showCards: Boolean = true,
    modifier: Modifier = Modifier,
    // 歌词栏宽度还在变化时为假：先不定位歌词行，等宽度稳定后再落到当前行
    repositionEnabled: Boolean = true
) {
    val motion = LocalUiMotion.current
    val lyricsSettings = rememberLyricsDisplaySettings()

    val scope = rememberCoroutineScope()
    val columnState = rememberLazyListState()
    val lyricsListState = rememberLazyListState(initialFirstVisibleItemIndex = currentLyricIndex.coerceAtLeast(0))
    val lyricsFling = ScrollableDefaults.flingBehavior()
    var lyricsViewportPx by remember { mutableFloatStateOf(0f) }
    var isUserScrollingLyrics by remember { mutableStateOf(false) }
    var resumeJob by remember { mutableStateOf<Job?>(null) }
    val isPlayingState = rememberUpdatedState(isPlaying)

    // 每行歌词文字的实际范围（根坐标），按下时据此判断拖动交给歌词还是整栏
    val lineTextBounds = remember { HashMap<Int, Rect>() }
    var lyricsOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val isPureMusic = lyrics.size == 1 && lyrics[0].text == "纯音乐"
    val hasLyrics = lyrics.isNotEmpty() && !isPureMusic

    LaunchedEffect(isPlaying) {
        if (isPlaying && isUserScrollingLyrics) isUserScrollingLyrics = false
        if (!isPlaying) resumeJob?.cancel()
    }

    // 整栏滚到顶后剩余的下拉量在此吃掉，不再冒泡给播放器宿主触发下拉收起；收起走顶部下拉箭头
    val blockDragToClose = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
        }
    }

    val showBackToLyrics by remember(hasLyrics) {
        derivedStateOf { hasLyrics && columnState.firstVisibleItemIndex > 0 }
    }

    Box(modifier = modifier.nestedScroll(blockDragToClose)) {
        // 不用 contentPadding 留底：fillParentMaxHeight 会扣掉内边距，歌词区变矮后首张卡片会从底部露出一截
        LazyColumn(
            state = columnState,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = WIDE_LYRICS_KEY) {
                DisposableEffect(Unit) {
                    onLyricsVisibleChange(true)
                    onDispose { onLyricsVisibleChange(false) }
                }
                when {
                    isLyricsLoading || hasLyrics -> Column(
                        modifier = Modifier
                            .fillParentMaxHeight()
                            .fillMaxWidth()
                            .padding(start = (lyricsPadding?.start ?: 0f).dp, end = (lyricsPadding?.end ?: 0f).dp)
                            .onGloballyPositioned { lyricsOriginInRoot = it.positionInRoot() }
                            .pointerInput(lyricsListState) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downInRoot = down.position + lyricsOriginInRoot
                                    if (lineTextBounds.values.none { it.contains(downInRoot) }) return@awaitEachGesture

                                    val velocityTracker = VelocityTracker()
                                    velocityTracker.addPointerInputChange(down)
                                    var slopOvershoot = 0f
                                    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                                        change.consume()
                                        slopOvershoot = overSlop
                                    } ?: return@awaitEachGesture

                                    resumeJob?.cancel()
                                    isUserScrollingLyrics = true
                                    lyricsListState.dispatchRawDelta(-slopOvershoot)
                                    verticalDrag(drag.id) { change ->
                                        velocityTracker.addPointerInputChange(change)
                                        lyricsListState.dispatchRawDelta(-change.positionChange().y)
                                        change.consume()
                                    }
                                    val velocityY = velocityTracker.calculateVelocity().y
                                    scope.launch {
                                        lyricsListState.scroll {
                                            with(lyricsFling) { performFling(-velocityY) }
                                        }
                                    }
                                    if (isPlayingState.value) {
                                        resumeJob = scope.launch {
                                            delay(LYRICS_RESUME_DELAY_MS)
                                            isUserScrollingLyrics = false
                                        }
                                    }
                                }
                            }
                    ) {
                        FullScreenLyricsList(
                            lyrics = lyrics,
                            currentIndex = currentLyricIndex,
                            activeIndices = activeLyricIndices,
                            isLoading = isLyricsLoading,
                            isUserScrolling = isUserScrollingLyrics,
                            highlightColor = lyricColors.unsung ?: highlightColor,
                            lyricsStyle = lyricsStyle,
                            maxContentWidth = (lyricsMaxWidth ?: DEFAULT_LYRICS_MAX_WIDTH).dp,
                            sungColor = lyricColors.sung,
                            harmonySungColor = lyricColors.harmonySung,
                            harmonyUnsungColor = lyricColors.harmonyUnsung,
                            translationColor = lyricColors.translation,
                            romanizationColor = lyricColors.romanization,
                            currentPositionProvider = currentPositionProvider,
                            lazyListState = lyricsListState,
                            viewportHeightPx = lyricsViewportPx,
                            onViewportHeightChange = { lyricsViewportPx = it },
                            gestureModifier = Modifier,
                            fontSize = lyricsSettings.fontSize,
                            alignment = lyricsSettings.alignment,
                            secondaryMode = lyricsSettings.secondaryMode,
                            lineSpacing = lyricsSettings.lineSpacing,
                            secondarySpacing = lyricsSettings.secondarySpacing,
                            advancedKaraokeEffect = lyricsSettings.karaokeAdvanced,
                            springScrollEnabled = lyricsSettings.springScroll,
                            repositionEnabled = repositionEnabled,
                            isPlaying = isPlaying,
                            showSeekGuide = true,
                            userScrollEnabled = false,
                            onLineTextBounds = { index, bounds -> lineTextBounds[index] = bounds },
                            onSeek = { timeMs ->
                                resumeJob?.cancel()
                                isUserScrollingLyrics = false
                                onSeek(timeMs)
                            },
                            onLyricClick = { line ->
                                resumeJob?.cancel()
                                isUserScrollingLyrics = false
                                onLyricClick(line)
                            }
                        )
                    }
                    else -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(NoLyricsHeight)
                            .padding(horizontal = MelodiaSpacing.md),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val lyricsStrings = S.player.lyrics
                        Text(
                            text = if (isPureMusic) lyricsStrings.pureMusicEnjoy else lyricsStrings.noLyrics,
                            color = highlightColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (showCards) {
                infoCards()
                item(key = WIDE_BOTTOM_SPACER_KEY) {
                    Spacer(modifier = Modifier.height(MelodiaSpacing.lg))
                }
            }
        }

        AnimatedVisibility(
            visible = showBackToLyrics,
            enter = uiEnter(fadeIn()),
            exit = uiExit(fadeOut()),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = MelodiaSpacing.sm)
        ) {
            Surface(
                color = MelodiaColors.Overlay.copy(alpha = 0.16f),
                shape = RoundedCornerShape(PillRadius),
                modifier = Modifier.pressable(MelodiaPress.Pill) {
                    scope.launch { motion.scrollToItem(columnState, 0) }
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = MelodiaSpacing.md, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = MelodiaIcons.ChevronUp,
                        contentDescription = null,
                        tint = MelodiaColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(MelodiaSpacing.xs))
                    Text(text = S.player.lyrics.backToLyrics, color = MelodiaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

// 宿主横屏单列排版右侧的歌词栏：左列（停靠竖排那一套）常驻不动，这一栏的宽度完全由面板铺开程度决定，
// 停靠态宽度为 0，铺开时随面板一起加宽，因此侧栏 ↔ 全屏只剩一个宽度动画，没有两套排版交叉淡化。
// 栏宽不够一个可读宽度时整栏不组合（此时左列里仍带着信息卡片）；宽度还在变化时先不做歌词行定位，
// 等宽度稳定（settled 翻转）后再落到当前行
@Composable
internal fun HostWideLyricsPane(
    lyrics: List<LyricLine>,
    isLyricsLoading: Boolean,
    currentLyricIndex: Int,
    activeLyricIndices: Set<Int>,
    highlightColor: Color,
    lyricColors: PluginLyricColors,
    currentPositionProvider: () -> Long,
    isPlaying: Boolean,
    onLyricClick: (LyricLine) -> Unit,
    onSeek: (Long) -> Unit,
    onLyricsVisibleChange: (Boolean) -> Unit,
    infoCards: LazyListScope.() -> Unit,
    visible: Boolean,
    settled: Boolean,
    lyricsStyle: LayoutLyricsStyle?,
    lyricsPadding: LayoutLyricsPadding?,
    lyricsMaxWidth: Float?,
    showCards: Boolean,
    // 播控列在面板停靠一侧：间距留在靠近播控列的一边，外侧留白镜像
    controlsAtStart: Boolean,
    gap: Dp,
    onWidthChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            // 宽度只在布局阶段上报给宿主，宿主读的是「是否够宽」的布尔量，动画期间不会逐帧重组
            .onSizeChanged { onWidthChanged(it.width.toFloat()) }
    ) {
        if (visible) {
            WideRightColumn(
                lyrics = lyrics,
                isLyricsLoading = isLyricsLoading,
                currentLyricIndex = currentLyricIndex,
                activeLyricIndices = activeLyricIndices,
                highlightColor = highlightColor,
                lyricColors = lyricColors,
                currentPositionProvider = currentPositionProvider,
                isPlaying = isPlaying,
                onLyricClick = onLyricClick,
                onSeek = onSeek,
                onLyricsVisibleChange = onLyricsVisibleChange,
                infoCards = infoCards,
                lyricsStyle = lyricsStyle,
                lyricsPadding = lyricsPadding,
                lyricsMaxWidth = lyricsMaxWidth,
                showCards = showCards,
                repositionEnabled = settled,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (controlsAtStart) gap else RightColumnEndPadding,
                        end = if (controlsAtStart) RightColumnEndPadding else gap
                    )
            )
        }
    }
}
