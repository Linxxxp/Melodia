package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.playSourceText
import com.lin0721.linmusic.core.ui.components.CoverPreviewBounds
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.components.SwipeQueueTarget
import com.lin0721.linmusic.core.ui.components.SwipeToSkipCover
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaPlayerPanelAtStart
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.feature.listentogether.ui.ListenTogetherTitleLabel
import com.lin0721.linmusic.feature.listentogether.ui.ListenTogetherViewModel
import org.koin.androidx.compose.koinViewModel
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Fullscreen
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.ChevronLeft
import com.lin0721.linmusic.core.ui.icons.ChevronRight
import com.lin0721.linmusic.core.ui.icons.MusicNote
import com.lin0721.linmusic.core.ui.icons.MoreVert
import com.lin0721.linmusic.core.ui.icons.Queue
import com.lin0721.linmusic.core.ui.icons.Sidebar

// 播放容器内所有形态（侧边/全屏播放页、唱片架/沉浸）共用的左上角按钮度量：
// 40dp 按钮 + 同一状态栏 inset 与视觉锚点 FullPlayerTopBarVisualStart（24dp）
internal val FullPlayerTopBarTopInset = MelodiaSpacing.md
internal val FullPlayerTopBarHorizontalInset = MelodiaSpacing.lg
internal val FullPlayerTopBarButtonSize = 40.dp
internal val FullPlayerCollapseButtonGap = 4.dp
internal val FullPlayerCollapseButtonOffset = 4.dp
// 三种播放形态（普通/唱片架/沉浸）左上角按钮共用的唯一视觉锚点：
// 普通页 = ColumnOuterGutter + FullPlayerTopBarHorizontalInset - 按钮内部 -4dp 视觉偏移 = 24dp
internal val FullPlayerTopBarVisualStart =
    FullPlayerTopBarHorizontalInset + PlayerColumnMetrics.ColumnOuterGutter - FullPlayerCollapseButtonOffset
internal val FullPlayerCollapseButtonsWidth = FullPlayerTopBarButtonSize * 2 + FullPlayerCollapseButtonGap
// 带动画的按钮组在 Row 里的布局宽度（两个按钮：40+4+40；单按钮：40）
internal fun fullPlayerCollapseButtonsLayoutWidth(hasSidebarToggle: Boolean): Dp =
    if (hasSidebarToggle) FullPlayerCollapseButtonsWidth else FullPlayerTopBarButtonSize

// 普通页左上角（容器级共用顶栏）与右上角更多按钮共用的锚点高度：
// 按钮顶边 = 状态栏 inset + 顶部 16dp，视觉中心 = 顶边 + 40dp/2
internal fun fullPlayerTopBarAnchorTop(statusBarTop: Dp): Dp =
    statusBarTop + FullPlayerTopBarTopInset

internal fun fullPlayerTopBarButtonCenterY(statusBarTop: Dp): Dp =
    fullPlayerTopBarAnchorTop(statusBarTop) + FullPlayerTopBarButtonSize / 2

data class MvTargetBounds(
    val widthPx: Float,
    val heightPx: Float,
    val centerYPx: Float
)

// 封面区：播放来源标题栏 + 方形封面
@Composable
fun FullPlayerCoverArt(
    coverUrl: String,
    playContext: String?,
    podcastRadioName: String = "",
    onClose: () -> Unit,
    onMoreClick: () -> Unit = {},
    previousCoverUrl: String? = null,
    nextCoverUrl: String? = null,
    onSwipeToPrevious: () -> Unit = {},
    onSwipeToNext: () -> Unit = {},
    currentKey: Any,
    previousKey: Any? = null,
    nextKey: Any? = null,
    queueTarget: SwipeQueueTarget? = null,
    // 在默认左右留白之外再内缩的距离，封面随之居中缩小
    coverExtraInset: Dp = 0.dp,
    // 平板常驻面板用：侧栏与全屏互切，为 null 时不显示该按钮
    onToggleSidebarFullscreen: (() -> Unit)? = null,
    isSidebarFullscreen: Boolean = false,
    // 侧边播放页左上角的唱片架入口
    onOpenQueue: (() -> Unit)? = null,
    onPlaylistClick: (() -> Unit)? = null,
    showTopLeftControls: Boolean = true,
    modifier: Modifier = Modifier,
    onCancelSwipe: () -> Boolean = { false },
    onCoverLongClick: ((CoverPreviewBounds?) -> Unit)? = null,
    // 单击封面：平板停靠态展开全屏、全屏态收回停靠，手机全屏播放页收起
    onCoverClick: (() -> Unit)? = null,
    dynamicCoverProgressProvider: () -> Float = { 0f },
    dynamicCoverSlotHeightPxProvider: () -> Int = { -1 },
    viewportCoordinatesProvider: () -> LayoutCoordinates? = { null },
    mvTargetBoundsProvider: () -> MvTargetBounds? = { null },
    staticCoverInteractive: Boolean = true,
    onSourceBarHeightChanged: (Int) -> Unit = {},
    dynamicCoverEnabled: Boolean = false,
    dynamicCoverUrl: String? = null,
    dynamicCoverCacheKey: String? = null,
    isDynamicCoverPlaying: Boolean = false,
    onDynamicCoverPlaybackFailed: (String) -> Unit = {},
    isLiked: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = FullPlayerTopBarTopInset, bottom = PlayerColumnMetrics.CoverBottomGap),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FullPlayerSourceBar(
            playContext = playContext,
            podcastRadioName = podcastRadioName,
            onClose = onClose,
            onMoreClick = onMoreClick,
            onToggleSidebarFullscreen = onToggleSidebarFullscreen,
            isSidebarFullscreen = isSidebarFullscreen,
            onOpenQueue = onOpenQueue,
            onPlaylistClick = onPlaylistClick,
            showCollapseButtons = showTopLeftControls,
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .onSizeChanged { onSourceBarHeightChanged(it.height) }
                .padding(horizontal = FullPlayerTopBarHorizontalInset)
        )

        var coverContainerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

        // 槽位节点常驻，仅在布局/图层阶段读取过渡进度，避免每帧整页重组或节点重建
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val p = dynamicCoverProgressProvider().coerceIn(0f, 1f)
                    val childConstraints = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
                    val placeable = measurable.measure(childConstraints)
                    val staticHeightPx = placeable.height
                    val dynamicHeightPx = dynamicCoverSlotHeightPxProvider()
                    val targetHeightPx = if (dynamicHeightPx >= 0) dynamicHeightPx else staticHeightPx
                    val slotHeightPx = if (p <= 0f) {
                        staticHeightPx
                    } else {
                        (staticHeightPx + (targetHeightPx - staticHeightPx) * p)
                            .roundToInt()
                            .coerceAtLeast(0)
                    }
                    layout(constraints.maxWidth, slotHeightPx) {
                        placeable.placeRelative(0, 0)
                    }
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(PlayerColumnMetrics.CoverTopGap))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coverContainerCoords = it }
                ) {
                    val motion = LocalUiMotion.current
                    // 提前取出持有者：onGloballyPositioned 回调里不能读 CompositionLocal
                    val coverBoundsHolder = LocalPlayerCoverBounds.current
                    var isBoxDynamicCoverReady by remember { mutableStateOf(false) }
                    LaunchedEffect(dynamicCoverEnabled, dynamicCoverUrl) {
                        if (!dynamicCoverEnabled || dynamicCoverUrl.isNullOrBlank()) {
                            isBoxDynamicCoverReady = false
                        }
                    }
                    val showBoxDynamicCover = dynamicCoverEnabled && !dynamicCoverUrl.isNullOrBlank() && isBoxDynamicCoverReady
                    val boxDynamicCoverAlpha by animateFloatAsState(
                        targetValue = if (showBoxDynamicCover) 1f else 0f,
                        animationSpec = motion.tween(durationMillis = if (showBoxDynamicCover) 380 else 260),
                        label = "box_dynamic_cover_alpha"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                coverBoundsHolder?.let { holder ->
                                    // SwipeToSkipCover 左右带边距、本体为 1:1 方形：取中心与短边还原封面矩形
                                    val rect = coords.boundsInRoot()
                                    val edge = minOf(rect.width, rect.height)
                                    holder.bounds = Rect(
                                        left = rect.center.x - edge / 2f,
                                        top = rect.center.y - edge / 2f,
                                        right = rect.center.x + edge / 2f,
                                        bottom = rect.center.y + edge / 2f
                                    )
                                }
                            }
                            .graphicsLayer {
                                val p = dynamicCoverProgressProvider().coerceIn(0f, 1f)
                                // 唱片架/沉浸页显示期间由共享封面接管，普通页封面隐藏，保证全程只有一张封面
                                val hiddenByQueue = coverBoundsHolder?.hidden == true
                                if (p <= 0f) {
                                    alpha = if (hiddenByQueue) 0f else 1f
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationX = 0f
                                    translationY = 0f
                                    return@graphicsLayer
                                }
                                val vpCoords = viewportCoordinatesProvider()?.takeIf { it.isAttached }
                                val cvCoords = coverContainerCoords?.takeIf { it.isAttached }
                                if (vpCoords != null && cvCoords != null &&
                                    cvCoords.size.height > 0 && vpCoords.size.width > 0 && vpCoords.size.height > 0
                                ) {
                                    val vpWidth = vpCoords.size.width.toFloat()
                                    val vpHeight = vpCoords.size.height.toFloat()
                                    // SwipeToSkipCover 内含左右边距与 1:1 比例，高度即方形封面边长
                                    val coverEdge = cvCoords.size.height.toFloat()
                                    val topLeft = vpCoords.localPositionOf(cvCoords, Offset.Zero)
                                    val coverCenterX = topLeft.x + cvCoords.size.width / 2f
                                    val coverCenterY = topLeft.y + coverEdge / 2f
                                    val customBounds = mvTargetBoundsProvider()
                                    val targetW = customBounds?.widthPx ?: vpWidth
                                    val targetH = customBounds?.heightPx ?: vpHeight
                                    val targetCenterY = customBounds?.centerYPx ?: (vpHeight / 2f)
                                    val targetScale = maxOf(targetW / coverEdge, targetH / coverEdge).coerceAtLeast(1f)
                                    val scale = 1f + (targetScale - 1f) * p
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = (vpWidth / 2f - coverCenterX) * p
                                    translationY = (targetCenterY - coverCenterY) * p
                                }
                                // 进度后半段淡出露出下方全屏 MV 视频；队列页接管期间整体隐藏
                                alpha = if (hiddenByQueue) 0f else {
                                    (1f - ((p - 0.5f) / 0.5f)).coerceIn(0f, 1f)
                                }
                            }
                    ) {
                        SwipeToSkipCover(
                            coverUrl = coverUrl,
                            previousCoverUrl = previousCoverUrl,
                            nextCoverUrl = nextCoverUrl,
                            onConfirmPrevious = onSwipeToPrevious,
                            onConfirmNext = onSwipeToNext,
                            currentKey = currentKey,
                            previousKey = previousKey,
                            nextKey = nextKey,
                            contentPadding = PlayerColumnMetrics.CoverSidePadding + coverExtraInset,
                            contentScale = ContentScale.Crop,
                            shape = RoundedCornerShape(CoverFlowCorner),
                            elevation = PlayerColumnMetrics.CoverElevation,
                            modifier = Modifier.fillMaxWidth(),
                            onCancelPending = onCancelSwipe,
                            queueTarget = queueTarget,
                            onLongClick = onCoverLongClick,
                            onClick = onCoverClick,
                            gesturesEnabled = staticCoverInteractive,
                            primaryOverlay = {
                                if (dynamicCoverEnabled || boxDynamicCoverAlpha > 0f) {
                                    DynamicCoverBackground(
                                        videoUrl = if (dynamicCoverEnabled) dynamicCoverUrl else null,
                                        cacheKey = if (dynamicCoverEnabled) dynamicCoverCacheKey else null,
                                        shouldPlay = isDynamicCoverPlaying,
                                        onVideoReadyChanged = { isBoxDynamicCoverReady = it },
                                        onPlaybackFailed = onDynamicCoverPlaybackFailed,
                                        alphaProvider = { boxDynamicCoverAlpha },
                                        showScrim = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                LikedCoverRibbon(
                                    liked = isLiked,
                                    coverUrl = coverUrl,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

// 普通播放页封面当前在屏幕上的外接框：打开唱片架/沉浸时作为共享封面过渡的起点。
// 只写普通引用、不触发重组；读取方在过渡开始那一刻取一次快照。
internal class PlayerCoverBoundsHolder {
    var bounds: Rect? = null
    // 队列/沉浸页接管封面过渡期间隐藏普通页封面，避免过渡途中出现两张封面
    var hidden: Boolean by mutableStateOf(false)
}

internal val LocalPlayerCoverBounds =
    androidx.compose.runtime.compositionLocalOf<PlayerCoverBoundsHolder?> { null }

// 播放来源标题栏：侧栏/全屏切换、收起、播放来源、全屏歌词、更多
@Composable
fun FullPlayerSourceBar(
    playContext: String?,
    onClose: () -> Unit,
    onMoreClick: () -> Unit,
    onToggleSidebarFullscreen: (() -> Unit)?,
    isSidebarFullscreen: Boolean,
    onFullscreenLyricsClick: (() -> Unit)? = null,
    podcastRadioName: String = "",
    onOpenQueue: (() -> Unit)? = null,
    onPlaylistClick: (() -> Unit)? = null,
    showCollapseButtons: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        // 按钮统一顶对齐：顶边落在状态栏 inset + 16dp 锚点上，来源文案两行变高时也不会把右侧按钮压下去
        verticalAlignment = Alignment.Top
    ) {
        if (showCollapseButtons) {
            FullPlayerCollapseButtons(onClose, onToggleSidebarFullscreen, isSidebarFullscreen, onOpenQueue = onOpenQueue)
        } else {
            // 按钮由容器级共用顶栏渲染，这里只占位保证来源标题/右侧按钮不位移
            Spacer(modifier = Modifier.width(fullPlayerCollapseButtonsLayoutWidth(onToggleSidebarFullscreen != null)))
        }
        FullPlayerSourceLabel(
            playContext = playContext,
            podcastRadioName = podcastRadioName,
            onPlaylistClick = onPlaylistClick,
            // 左右各让出一点内边距：播放来源文案不与两角的按钮贴边/压字；文案在整行高度内垂直居中
            modifier = Modifier
                .weight(1f)
                .align(Alignment.CenterVertically)
                .padding(horizontal = MelodiaSpacing.sm)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // 固定为 40dp 命中高度并顶对齐，与左上角按钮同一视觉中心高度
            modifier = Modifier.height(FullPlayerTopBarButtonSize)
        ) {
            if (onFullscreenLyricsClick != null) {
                MelodiaIconButton(
                    onClick = onFullscreenLyricsClick,
                    modifier = Modifier.size(FullPlayerTopBarButtonSize)
                ) {
                    Icon(
                        MelodiaIcons.Fullscreen,
                        contentDescription = S.player.core.fullscreenLyricsDesc,
                        tint = MelodiaColors.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(FullPlayerCollapseButtonGap))
            } else if (onToggleSidebarFullscreen != null) {
                // 左侧有切换按钮且右侧无全屏按钮时补等宽留白，播放来源标题保持居中
                Spacer(modifier = Modifier.width(FullPlayerTopBarButtonSize + FullPlayerCollapseButtonGap))
            }
            FullPlayerMoreButton(onMoreClick)
        }
    }
}

// 三种形态共用的左上角按钮组（位置、尺寸、间距一致，只渲染这一份）：
// 按钮 1 = 普通 ⇄ 沉浸态：普通页进入沉浸（回到上次停留的形态），唱片架/沉浸歌词里回普通播放页；
//          没有沉浸入口的承载（手机全屏歌词页等）保持原来的向下收起。
// 按钮 2 = 展开 / 收起：侧边 ↔ 全屏方向切换，箭头随停靠/全屏与面板实际停靠侧变化。
// circular = true 时（唱片架/沉浸）每个按钮加半透明圆形底，普通播放页保持原样式不加底。
@Composable
fun FullPlayerCollapseButtons(
    onClose: () -> Unit,
    onToggleSidebarFullscreen: (() -> Unit)?,
    isSidebarFullscreen: Boolean,
    modifier: Modifier = Modifier,
    onOpenQueue: (() -> Unit)? = null,
    // 当前处于沉浸态（唱片架或沉浸歌词）
    inImmersive: Boolean = false,
    onExitImmersive: (() -> Unit)? = null,
    circular: Boolean = false
) {
    val isPanelAtStart = LocalMelodiaPlayerPanelAtStart.current
    val coreStrings = S.player.core
    // 颜色在组合期取一次：MelodiaColors 的取色是 @Composable getter，不能进非组合 lambda
    val iconTint = MelodiaColors.TextPrimary
    // 圆形底/描边与唱片架底部控制栏同一套数值（fill 0.07 / border 0.13 / 0.5dp），
    // 交给 MelodiaIconButton 自己画（固定 40dp 且内容居中），调用点只保留视觉偏移
    val circleFill = if (circular) iconTint.copy(alpha = 0.07f) else Color.Transparent
    val circleBorder = if (circular) iconTint.copy(alpha = 0.13f) else Color.Transparent
    val buttonModifier = Modifier
        .offset(x = (-FullPlayerCollapseButtonOffset))
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (inImmersive) {
            MelodiaIconButton(
                onClick = onExitImmersive ?: onClose,
                modifier = buttonModifier,
                containerColor = circleFill,
                containerBorderColor = circleBorder
            ) {
                Icon(
                    MelodiaIcons.MusicNote,
                    contentDescription = coreStrings.backToPlayerDesc,
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else if (onOpenQueue != null) {
            MelodiaIconButton(
                onClick = onOpenQueue,
                modifier = buttonModifier,
                containerColor = circleFill,
                containerBorderColor = circleBorder
            ) {
                Icon(
                    MelodiaIcons.Queue,
                    contentDescription = coreStrings.queueDesc,
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
        } else {
            MelodiaIconButton(
                onClick = onClose,
                modifier = buttonModifier,
                containerColor = circleFill,
                containerBorderColor = circleBorder
            ) {
                Icon(
                    MelodiaIcons.ChevronDown,
                    contentDescription = null,
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        if (onToggleSidebarFullscreen != null) {
            Spacer(modifier = Modifier.width(FullPlayerCollapseButtonGap))
            val expanding = !isSidebarFullscreen
            // 面板停靠左侧时展开向右、收起向左；停靠在右侧则整体镜像
            val arrow = if (expanding == isPanelAtStart) {
                MelodiaIcons.ChevronRight
            } else {
                MelodiaIcons.ChevronLeft
            }
            MelodiaIconButton(
                onClick = onToggleSidebarFullscreen,
                modifier = buttonModifier,
                containerColor = circleFill,
                containerBorderColor = circleBorder
            ) {
                Icon(
                    arrow,
                    contentDescription = if (expanding) {
                        coreStrings.expandFullscreenDesc
                    } else {
                        coreStrings.collapseSidebarDesc
                    },
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

// 播放来源，点击跳转到来源歌单
@Composable
fun FullPlayerSourceLabel(
    playContext: String?,
    podcastRadioName: String,
    onPlaylistClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    val listenTogether: ListenTogetherViewModel = koinViewModel()
    val roomState by listenTogether.state.collectAsState()
    if (roomState.active) {
        ListenTogetherTitleLabel(roomState, onClick = listenTogether::openRoom, modifier = modifier)
        return
    }
    AnimatedContent(
        targetState = playContext,
        transitionSpec = {
            (fadeIn(animationSpec = motion.tween(260)) +
                    slideInVertically(animationSpec = motion.tween(260)) { height -> height / 3 })
                .togetherWith(
                    fadeOut(animationSpec = motion.tween(200)) +
                            slideOutVertically(animationSpec = motion.tween(200)) { height -> -height / 3 }
                ).using(
                    SizeTransform(
                        clip = false,
                        sizeAnimationSpec = { _, _ -> motion.tween(280) }
                    )
                )
        },
        label = "play_source_transition",
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) { context ->
        // 订阅语言变化，保证切换语言后来源文案即时刷新
        S.player.core
        val (sourceText, detailText) = playSourceText(context, podcastRadioName)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = if (onPlaylistClick != null) {
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPlaylistClick)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            } else Modifier
        ) {
            Text(
                text = sourceText,
                color = MelodiaColors.TextPrimary.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (detailText != null) {
                Text(
                    text = "“$detailText”",
                    color = MelodiaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun FullPlayerMoreButton(onMoreClick: () -> Unit, modifier: Modifier = Modifier) {
    // 与左上角按钮同尺寸/同顶偏移（状态栏 inset 由容器统一处理），右侧更多按钮不再比左侧低一截
    MelodiaIconButton(
        onClick = onMoreClick,
        modifier = modifier
            .size(FullPlayerTopBarButtonSize)
            .offset(x = 4.dp)
    ) {
        Icon(
            MelodiaIcons.MoreVert,
            contentDescription = null,
            tint = MelodiaColors.TextPrimary,
            modifier = Modifier.size(24.dp)
        )
    }
}
