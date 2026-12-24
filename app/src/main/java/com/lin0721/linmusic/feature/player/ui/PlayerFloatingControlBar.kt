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
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress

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
    visible: Boolean = true,
    // 水平锚点：沉浸态左侧封面的水平中心（绝对坐标）；null 时退回容器居中
    anchorCenterX: Dp? = null,
    // 父容器已经让出的左右安全边距，用于把锚点换算到本组件的坐标并守住最小留白
    horizontalInset: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    val iconColor = MelodiaColors.TextPrimary
    val buttonFill = iconColor.copy(alpha = 0.07f)
    val buttonBorder = iconColor.copy(alpha = 0.13f)
    val playFill = iconColor.copy(alpha = 0.10f)
    val inactiveIcon = iconColor.copy(alpha = 0.55f)
    val coreStrings = S.player.core

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val spacing = 8.dp
        // 窄面板/小屏按可用宽度收缩，保证整组横向排得下且不出安全边距
        val buttonSize = ((maxWidth - spacing * 4) / 5).coerceIn(34.dp, 40.dp)
        val barWidth = buttonSize * 5 + spacing * 4
        val maxOffset = (maxWidth - barWidth).coerceAtLeast(0.dp)
        // 水平基准换成沉浸态左侧封面的中心：左半屏触摸落到左侧，右半屏按同一边距镜像到右侧；
        // 两端各自夹在 [0, maxOffset]，配合父容器的 40dp 安全边距永远不会被推出屏幕或贴边
        val anchoredCenter = anchorCenterX?.let { it - horizontalInset } ?: (maxWidth / 2)
        val leftOffset = (anchoredCenter - barWidth / 2).coerceIn(0.dp, maxOffset)
        // 位置切换不用平移：旧的先淡出，切换到另一侧后再淡入，避免两套同时可见
        var shownOnRight by remember { mutableStateOf(controlsOnRight) }
        val barAlpha = remember { Animatable(1f) }
        LaunchedEffect(controlsOnRight) {
            if (controlsOnRight != shownOnRight) {
                barAlpha.animateTo(0f, tween(durationMillis = 90, easing = FastOutSlowInEasing))
                shownOnRight = controlsOnRight
                barAlpha.animateTo(1f, tween(durationMillis = 130, easing = FastOutSlowInEasing))
            }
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
                        .offset(x = if (shownOnRight) maxOffset - leftOffset else leftOffset)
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
                        contentDescription = coreStrings.previousDesc,
                        onClick = onPlayPrevious
                    ) {
                        Icon(
                            imageVector = MelodiaIcons.SkipPrevious,
                            contentDescription = null,
                            tint = iconColor,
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
                        contentDescription = coreStrings.nextDesc,
                        onClick = onPlayNext
                    ) {
                        Icon(
                            imageVector = MelodiaIcons.SkipNext,
                            contentDescription = null,
                            tint = iconColor,
                            modifier = Modifier.size(buttonSize * 0.48f)
                        )
                    }
                    ControlCircle(
                        size = buttonSize,
                        fill = buttonFill,
                        border = buttonBorder,
                        contentDescription = coreStrings.playModeLabel(playMode),
                        onClick = onCyclePlayMode
                    ) {
                        Icon(
                            imageVector = when (playMode) {
                                PlayMode.LIST_LOOP -> MelodiaIcons.Repeat
                                PlayMode.SINGLE_LOOP -> MelodiaIcons.RepeatOne
                                PlayMode.SHUFFLE -> MelodiaIcons.Shuffle
                            },
                            contentDescription = null,
                            tint = iconColor,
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
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .background(fill, CircleShape)
            .border(0.5.dp, border, CircleShape)
            .pressable(MelodiaPress.Icon, shape = CircleShape, role = Role.Button) { onClick() }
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
