package com.lin0721.linmusic.feature.player.ui

import com.lin0721.linmusic.core.ui.theme.melodiaNumberStyle

import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.progressScaled
import com.lin0721.linmusic.core.ui.theme.uiTween
import kotlin.math.abs

// 副歌圆点的吸附半径
private val ChorusSnapRadius = 12.dp
private val ChorusDotSize = 6.dp

// 进度条与两端时间：按下即接管手势并跟随手指，松手才真正 seek；
// 副歌圆点播放越过后隐藏，拖动或点按靠近时吸附并震动一次
@Composable
fun ProgressSection(
    currentPositionProvider: () -> Long,
    duration: Long,
    onSeek: (Long) -> Unit,
    chorusStartMs: Long? = null,
    showTime: Boolean = true,
    horizontalPadding: Dp = MelodiaSpacing.lg
) {
    var isSeeking by remember { mutableStateOf(false) }
    // 吸附后的拖动位置
    var seekPosition by remember { mutableFloatStateOf(0f) }
    var isSnappedToChorus by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val currentOnSeek by rememberUpdatedState(onSeek)

    val chorusFraction = if (chorusStartMs != null && duration > 0L && chorusStartMs in 1 until duration) {
        chorusStartMs.toFloat() / duration
    } else null

    // 3.5.33 改动 2：组合期不再读 currentPositionProvider——原实现收起态控制区随进度更新
    // 整区重组。滑杆进度下压为 derivedStateOf 并只在绘制期读取；时间文本独立叶子 scope + 秒级量化
    val progressState = remember(duration, currentPositionProvider) {
        derivedStateOf {
            if (duration > 0) {
                if (isSeeking) seekPosition else (currentPositionProvider().toFloat() / duration).coerceIn(0f, 1f)
            } else 0f
        }
    }
    val displayPositionState = remember(duration, currentPositionProvider) {
        derivedStateOf {
            if (isSeeking) (seekPosition * duration).toLong()
            else (currentPositionProvider() / 1000L) * 1000L
        }
    }

    val thumbSize by animateDpAsState(
        targetValue = if (isSeeking) 14.dp else 8.dp,
        animationSpec = uiTween(150),
        label = "thumb_size"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = MelodiaSpacing.sm)
    ) {
        var trackWidthPx by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        val snapRadiusPx = with(density) { ChorusSnapRadius.toPx() }

        fun updateSeek(fraction: Float) {
            val raw = fraction.coerceIn(0f, 1f)
            val snapped = chorusFraction != null && trackWidthPx > 0f &&
                abs(raw - chorusFraction) * trackWidthPx <= snapRadiusPx
            if (snapped && !isSnappedToChorus) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            isSnappedToChorus = snapped
            seekPosition = if (snapped && chorusFraction != null) chorusFraction else raw
        }

        fun endSeek(commit: Boolean) {
            isSeeking = false
            isSnappedToChorus = false
            if (commit) currentOnSeek((seekPosition * duration).toLong())
        }

        // 绘制期不能读 @Composable 颜色与 progressScaled（CompositionLocal），先在组合期取好
        val trackColor = MelodiaColors.SurfaceLight
        val progressColor = MelodiaColors.TextPrimary
        val trackHeightDp = progressScaled(4.dp)
        val trackCornerDp = progressScaled(2.dp)

        // 自定义全宽进度条（两端 0 缩进，精准对齐外边缘与时间）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat() }
                .pointerInput(duration, chorusFraction) {
                    // 点按与拖动合成一套手势并消费全部事件，避免外层列表滚动和下拉关闭中途接手
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (trackWidthPx <= 0f || duration <= 0L) return@awaitEachGesture
                        down.consume()
                        isSeeking = true
                        updateSeek(down.position.x / trackWidthPx)
                        var released = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes
                                    .firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    released = true
                                    break
                                }
                                if (change.positionChanged()) {
                                    updateSeek(change.position.x / trackWidthPx)
                                    change.consume()
                                }
                            }
                        } finally {
                            endSeek(commit = released)
                        }
                    }
                }
                // 3.5.33 改动 2：背景轨道/已播放轨道/副歌圆点/滑块全部移入绘制期，
                // progressState 只在此读取，进度更新仅触发重绘不触发重组
                .drawBehind {
                    val p = progressState.value
                    val trackHeight = trackHeightDp.toPx()
                    val corner = trackCornerDp.toPx()
                    val trackTop = (size.height - trackHeight) / 2f
                    val radius = CornerRadius(corner)
                    // 背景轨道（满宽 4dp）
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackHeight),
                        cornerRadius = radius
                    )
                    // 已播放进度轨道（满宽比例）
                    if (p > 0f) {
                        drawRoundRect(
                            color = progressColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size(size.width * p.coerceIn(0f, 1f), trackHeight),
                            cornerRadius = radius
                        )
                    }
                    // 副歌圆点：播放越过后隐藏
                    if (size.width > 0f && chorusFraction != null && p < chorusFraction) {
                        val dotPx = ChorusDotSize.toPx()
                        val dotOffsetPx = (chorusFraction * size.width - dotPx / 2f)
                            .coerceIn(0f, (size.width - dotPx).coerceAtLeast(0f))
                        drawCircle(
                            color = progressColor,
                            radius = dotPx / 2f,
                            center = Offset(dotOffsetPx + dotPx / 2f, size.height / 2f)
                        )
                    }
                    // 滑块圆点（居中跟随当前进度）
                    if (size.width > 0f) {
                        val thumbPx = thumbSize.toPx()
                        val thumbOffsetPx = (p * size.width - thumbPx / 2f)
                            .coerceIn(0f, (size.width - thumbPx).coerceAtLeast(0f))
                        drawCircle(
                            color = progressColor,
                            radius = thumbPx / 2f,
                            center = Offset(thumbOffsetPx + thumbPx / 2f, size.height / 2f)
                        )
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) { }

        if (showTime) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 3.5.33 改动 2：时间文本独立叶子 scope + 秒级量化，进度流只在秒值变化时重组这一个 Text
                ElapsedTimeText(displayPositionState)
                Text(formatTime(duration), color = MelodiaColors.TextSecondary, fontSize = 13.sp, style = melodiaNumberStyle())
            }
        }
    }
}

// 3.5.33 改动 2：当前时间文本独立叶子 scope——positionState 的读取与秒级量化都发生在本函数内，
// 进度流更新只在秒值变化时重组这一个 Text（formatTime 输出 m:ss，亚秒变化不影响显示）
@Composable
private fun ElapsedTimeText(positionState: State<Long>) {
    Text(
        formatTime(positionState.value),
        color = MelodiaColors.TextSecondary,
        fontSize = 13.sp,
        style = melodiaNumberStyle()
    )
}
