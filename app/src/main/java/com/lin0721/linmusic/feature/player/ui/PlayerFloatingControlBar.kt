package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress

// 唱片架 / 全屏歌词页底部的浮动控制条：五枚圆形半透明按钮横向排开，
// 按最后一次触摸的横向位置靠左下或靠右下，切换位置时带短过渡动画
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
    modifier: Modifier = Modifier
) {
    val iconColor = MelodiaColors.TextPrimary
    val buttonFill = iconColor.copy(alpha = 0.14f)
    val buttonBorder = iconColor.copy(alpha = 0.22f)
    val playFill = iconColor.copy(alpha = 0.22f)
    val activeFill = MelodiaColors.Accent
    val onActive = MelodiaColors.OnAccent
    val coreStrings = S.player.core

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val spacing = 10.dp
        // 窄面板/小屏按可用宽度收缩，保证整组横向排得下且不出安全边距
        val buttonSize = ((maxWidth - spacing * 4) / 5).coerceIn(44.dp, 56.dp)
        val barWidth = buttonSize * 5 + spacing * 4
        val maxOffset = (maxWidth - barWidth).coerceAtLeast(0.dp)
        val animatedOffset by animateDpAsState(
            targetValue = if (controlsOnRight) maxOffset else 0.dp,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "player_floating_controls_offset"
        )
        Row(
            modifier = Modifier
                .offset(x = animatedOffset)
                .width(barWidth),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ControlCircle(
                size = buttonSize,
                fill = if (isQueueActive) activeFill else buttonFill,
                border = if (isQueueActive) activeFill else buttonBorder,
                contentDescription = if (isQueueActive) {
                    coreStrings.fullscreenLyricsDesc
                } else {
                    coreStrings.queueDesc
                },
                onClick = onToggleView
            ) {
                ThreeVerticalBars(
                    tint = if (isQueueActive) onActive else iconColor,
                    barHeight = buttonSize * 0.34f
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
                    modifier = Modifier.size(buttonSize * 0.5f)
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
                    size = buttonSize * 0.54f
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
                    modifier = Modifier.size(buttonSize * 0.5f)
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
                    modifier = Modifier.size(buttonSize * 0.46f)
                )
            }
        }
    }
}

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
            .border(1.dp, border, CircleShape)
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
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(barHeight)
                    .background(tint, RoundedCornerShape(2.dp))
            )
        }
    }
}
