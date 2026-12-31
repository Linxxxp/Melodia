package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.ui.components.PlayPauseIcon
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Repeat
import com.lin0721.linmusic.core.ui.icons.RepeatOne
import com.lin0721.linmusic.core.ui.icons.Shuffle
import com.lin0721.linmusic.core.ui.icons.SkipNext
import com.lin0721.linmusic.core.ui.icons.SkipPrevious
import com.lin0721.linmusic.core.ui.icons.Sparkle
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress

// 底栏水平落点：左半屏贴左（x=0，父容器已留安全边距），右半屏贴右（x=maxOffset）；夹在 [0, maxOffset]
internal fun floatingControlBarOffset(maxOffset: Dp, controlsOnRight: Boolean): Dp =
    if (controlsOnRight) maxOffset.coerceAtLeast(0.dp) else 0.dp

// 3.5.27：展开成全屏后控制栏「首次出现」的落位侧 = 当前停靠侧镜像（一次性规则，纯函数锁定）：
// 左停靠（panelAtStart=true）首次从左落位、右停靠镜像从右落位；落位后的触摸换侧不走本规则
internal fun controlBarEntrySideOnRight(panelAtStart: Boolean): Boolean = !panelAtStart

// 换侧是否处于层过渡中（dockT<0.999，含收起伴随换侧那一帧）：过渡中直接换锚不交叉淡化，
// 同一帧只产生一个锚点不闪跳；稳定全屏换侧沿用 90/130ms 淡出淡入（3.5.26 行为不变）
internal fun controlBarSideChangeInLayerTransition(layerDockProgress: Float?): Boolean =
    layerDockProgress != null && layerDockProgress < 0.999f

// 侧边停靠层直接居中；可用宽度不足时夹在 0 不产生负偏移
internal fun floatingControlBarCenteredOffset(maxOffset: Dp): Dp =
    maxOffset.coerceAtLeast(0.dp) / 2

// 五枚圆形按钮的间距与整组宽度（窄面板按可用宽度收缩，与组件内实际测量一致）
internal const val FloatingControlBarSpacingDp = 8f

internal fun floatingControlBarButtonSize(availableWidth: Dp): Dp =
    ((availableWidth - (FloatingControlBarSpacingDp * 4).dp) / 5).coerceIn(34.dp, 40.dp)

internal fun floatingControlBarWidth(availableWidth: Dp): Dp =
    floatingControlBarButtonSize(availableWidth) * 5 + (FloatingControlBarSpacingDp * 4).dp

// 控制栏左右基准边距 L：由封面中心推导（L = 封面中心到面板侧边距离 - 控制栏宽度/2）。
// 左右两侧共用同一个 L：靠左时左边距 = L（中心对齐封面中心），靠右时右边距 = L，
// 保证左右对称且数值一致；夹紧在 [0, min(可用宽度/4, 可用宽度-控制栏宽)] 防止被挤到中间或溢出。
internal fun queueControlBarSideMargin(
    availableWidth: Dp,
    coverCenterFromEdge: Dp,
    barWidth: Dp
): Dp {
    val width = availableWidth.coerceAtLeast(0.dp)
    val maxOffset = (width - barWidth).coerceAtLeast(0.dp)
    val maxMargin = minOf(width / 4, maxOffset)
    return (coverCenterFromEdge - barWidth / 2).coerceIn(0.dp, maxMargin)
}

// 3.5.31：控制栏底边距统一为全屏口径常量 68dp。改动前底边距 = queueControlBarMargin(wideProgress)
// = 52dp + 16dp × wideProgress，其中 wideProgress = ((layoutW − 560dp) / 80dp).coerceIn(0f, 1f)——
// 侧边停靠时容器宽 = 停靠面板宽（< 560dp）→ wideProgress = 0 → 底边距 52dp，
// 全屏（横屏容器宽 ≥ 640dp）→ wideProgress = 1 → 68dp，两侧来源不同值不同；
// 竖屏全屏（宽 < 560dp）同为 52dp。用户要求侧边按全屏高度对齐：底边距改为同一来源
// （全屏态取值 68dp）的常量表达式，普通/唱片架/沉浸三形态的侧边与全屏、竖屏横屏共用同一条；
// 侧边↔全屏过渡中该值恒定，不随 wideProgress 插值（52→68dp 的过渡插值随本改动退役）。
// 左右边距不受影响：仍由 queueControlBarSideMargin 按封面中心推导。
internal const val QueueControlBarBottomMarginDp = 68f

internal fun queueControlBarMargin(): Dp = QueueControlBarBottomMarginDp.dp

// 全屏两种形态（唱片架/沉浸）控制栏无操作静置 5 秒后自动隐藏
internal const val QueueControlBarIdleHideMs = 5_000L

// 禁用按钮的内容透明度：与 MelodiaIconButton 的禁用规则同一套（内容色 × 0.38）
internal const val ControlBarDisabledContentAlpha = 0.38f

// 唱片架/沉浸浮动控制栏按钮可用性：
// - 队列不足两首时上一首/下一首只会重放当前曲（与播放器层 nextItemByMode 对 total<=1 返回 null 一致）
// - 心动不可用（未登录/服务不可用）时，模式四态循环从「顺序」进入心动这一步无效
internal fun queueBarCanPlayNeighbour(queueSize: Int): Boolean = queueSize > 1

internal fun queueBarCanCyclePlayMode(playMode: PlayMode, heartModeAvailable: Boolean): Boolean =
    !(playMode == PlayMode.LIST_LOOP && !heartModeAvailable)

// 侧边状态（侧边唱片架、侧边沉浸）控制栏始终显示；
// 全屏状态（全屏唱片架、全屏沉浸）遵循 5 秒静置自动隐藏，触摸/操作后重新计时显示，暂停时保持可见
internal fun queueControlBarVisible(
    sideDocked: Boolean,
    floatingBarVisible: Boolean,
    isPlaying: Boolean
): Boolean = sideDocked || floatingBarVisible || !isPlaying

// 唱片架 / 全屏歌词页底部的浮动控制条：五枚小巧的圆形半透明按钮横向排开，
// 按最后一次触摸的横向位置靠左下或靠右下，切换位置时先淡出再在另一侧淡入
@Composable
internal fun PlayerFloatingControlBar(
    // 当前在唱片架页：三竖条按钮高亮；在全屏歌词页则为未选中态
    isQueueActive: Boolean,
    isPlaying: Boolean,
    playMode: PlayMode,
    controlsOnRight: Boolean,
    onToggleView: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    canPlayPrevious: Boolean = true,
    canPlayNext: Boolean = true,
    canCyclePlayMode: Boolean = true,
    visible: Boolean = true,
    // 侧边停靠层：直接水平居中，不随触摸左右跑
    centered: Boolean = false,
    // 侧边↔全屏统一层进度（0 侧边居中 / 1 全屏目标位）；传入时控制栏按同一进度连续移动，避免瞬间换位
    layerDockProgress: Float? = null,
    // 全屏基准边距 L（唱片架与沉浸共用）：跟随触摸侧，靠左时左边距 = L，靠右时右边距 = L；
    // 只决定水平落点，不改变左右手/镜像的哪一侧判定
    sideMargin: Dp? = null,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    val iconColor = MelodiaColors.TextPrimary
    val buttonFill = iconColor.copy(alpha = 0.07f)
    val buttonBorder = iconColor.copy(alpha = 0.13f)
    val playFill = iconColor.copy(alpha = 0.10f)
    val inactiveIcon = iconColor.copy(alpha = 0.55f)
    val disabledIconTint = iconColor.copy(alpha = ControlBarDisabledContentAlpha)
    val coreStrings = S.player.core

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val spacing = FloatingControlBarSpacingDp.dp
        // 窄面板/小屏按可用宽度收缩，保证整组横向排得下且不出安全边距
        val buttonSize = floatingControlBarButtonSize(maxWidth)
        val barWidth = floatingControlBarWidth(maxWidth)
        val maxOffset = (maxWidth - barWidth).coerceAtLeast(0.dp)
        val clampedSideMargin = sideMargin?.coerceIn(0.dp, maxOffset)
        // 仅触摸跟随模式才需要左右切换；侧边居中模式位置固定
        val targetOnRight = !centered && controlsOnRight
        var shownOnRight by remember { mutableStateOf(targetOnRight) }
        val barAlpha = remember { Animatable(1f) }
        LaunchedEffect(targetOnRight) {
            if (targetOnRight != shownOnRight) {
                val inLayerTransition = controlBarSideChangeInLayerTransition(layerDockProgress)
                if (inLayerTransition) {
                    shownOnRight = targetOnRight
                } else {
                    barAlpha.animateTo(0f, tween(durationMillis = 90, easing = FastOutSlowInEasing))
                    shownOnRight = targetOnRight
                    barAlpha.animateTo(1f, tween(durationMillis = 130, easing = FastOutSlowInEasing))
                }
            }
        }
        val sideOffset = floatingControlBarCenteredOffset(maxOffset)
        // 层过渡插值起点 = 容器居中（唱片架与沉浸同一套表达式）：
        // 3.5.30 起容器宽随 dockT 连续插值，dockT=0 时即停靠静止落位，无钉宽帧跳变
        val dockedStart = sideOffset
        val settledOnRight = when {
            layerDockProgress != null && controlBarSideChangeInLayerTransition(layerDockProgress) ->
                controlsOnRight
            else -> shownOnRight
        }
        val fullOffset = if (clampedSideMargin != null) {
            // 左右边距同一数值 L：靠左 offset=L，靠右 offset=maxOffset-L
            if (settledOnRight) {
                (maxOffset - clampedSideMargin).coerceAtLeast(0.dp)
            } else {
                clampedSideMargin
            }
        } else {
            floatingControlBarOffset(maxOffset, settledOnRight)
        }
        val barOffset = if (layerDockProgress != null) {
            val t = layerDockProgress.coerceIn(0f, 1f)
            dockedStart + (fullOffset - dockedStart) * t
        } else if (centered) {
            sideOffset
        } else {
            fullOffset
        }
        Box(modifier = Modifier.fillMaxWidth().height(buttonSize)) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(motion.tween(150)),
                exit = fadeOut(motion.tween(180)),
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Row(
                    modifier = Modifier
                        .offset(x = barOffset)
                        .alpha(barAlpha.value)
                        .width(barWidth),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ControlCircle(
                        size = buttonSize,
                        fill = buttonFill,
                        border = buttonBorder,
                        contentDescription = if (isQueueActive) {
                            coreStrings.fullscreenLyricsDesc
                        } else {
                            coreStrings.queueDesc
                        },
                        onClick = onToggleView
                    ) {
                        ThreeVerticalBars(
                            tint = if (isQueueActive) iconColor else inactiveIcon,
                            barHeight = buttonSize * 0.32f
                        )
                    }
                    ControlCircle(
                        size = buttonSize,
                        fill = buttonFill,
                        border = buttonBorder,
                        enabled = canPlayPrevious,
                        contentDescription = coreStrings.previousDesc,
                        onClick = onPlayPrevious
                    ) {
                        Icon(
                            imageVector = MelodiaIcons.SkipPrevious,
                            contentDescription = null,
                            tint = if (canPlayPrevious) iconColor else disabledIconTint,
                            modifier = Modifier.size(buttonSize * 0.48f)
                        )
                    }
                    ControlCircle(
                        size = buttonSize,
                        fill = playFill,
                        border = buttonBorder,
                        contentDescription = null,
                        onClick = onTogglePlayPause
                    ) {
                        PlayPauseIcon(
                            isPlaying = isPlaying,
                            tint = iconColor,
                            size = buttonSize * 0.5f
                        )
                    }
                    ControlCircle(
                        size = buttonSize,
                        fill = buttonFill,
                        border = buttonBorder,
                        enabled = canPlayNext,
                        contentDescription = coreStrings.nextDesc,
                        onClick = onPlayNext
                    ) {
                        Icon(
                            imageVector = MelodiaIcons.SkipNext,
                            contentDescription = null,
                            tint = if (canPlayNext) iconColor else disabledIconTint,
                            modifier = Modifier.size(buttonSize * 0.48f)
                        )
                    }
                    ControlCircle(
                        size = buttonSize,
                        fill = buttonFill,
                        border = buttonBorder,
                        enabled = canCyclePlayMode,
                        contentDescription = coreStrings.playModeLabel(playMode),
                        onClick = onCyclePlayMode
                    ) {
                        Icon(
                            imageVector = when (playMode) {
                                PlayMode.LIST_LOOP -> MelodiaIcons.Repeat
                                PlayMode.INTELLIGENCE -> MelodiaIcons.Sparkle
                                PlayMode.SINGLE_LOOP -> MelodiaIcons.RepeatOne
                                PlayMode.SHUFFLE -> MelodiaIcons.Shuffle
                            },
                            contentDescription = null,
                            tint = if (canCyclePlayMode) iconColor else disabledIconTint,
                            modifier = Modifier.size(buttonSize * 0.44f)
                        )
                    }
                }
            }
        }
    }
}

// 按钮组静置隐藏时长：与唱片架静置回中同一个 7 秒基准，互不阻塞
internal const val FloatingBarIdleHideMs = 7_000L

@Composable
private fun ControlCircle(
    size: Dp,
    fill: Color,
    border: Color,
    contentDescription: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .background(fill, CircleShape)
            .border(0.5.dp, border, CircleShape)
            .pressable(
                MelodiaPress.Icon,
                shape = CircleShape,
                role = Role.Button,
                enabled = enabled
            ) { onClick() }
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

// 三竖条图标：三根等高的圆角竖条
@Composable
private fun ThreeVerticalBars(tint: Color, barHeight: Dp) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(barHeight)
                    .background(tint, RoundedCornerShape(1.5.dp))
            )
        }
    }
}
