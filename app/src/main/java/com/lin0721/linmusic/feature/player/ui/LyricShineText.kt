package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.uiSpring
import com.lin0721.linmusic.core.ui.theme.uiTween

// 全屏歌词正文：非当前句为静态弱化样式；当前句高亮，并由一层渐变遮罩的高亮文字沿整句扫过。
// 扫光进度按整句播放时间推进（整句线性推进，不跟逐字时间戳），只在当前句可见时运行有限时长，
// 进度写入绘制阶段读取的状态，不触发重组；UiMotion 关闭时只保留静态高亮。
@Composable
internal fun LyricShineText(
    text: String,
    isCurrent: Boolean,
    lineStartMs: Long,
    lineDurationMs: Long,
    activeColor: Color,
    inactiveColor: Color,
    shineColor: Color,
    currentPositionProvider: () -> Long,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    textAlign: TextAlign,
    fontWeight: FontWeight,
    fontFamily: FontFamily?,
    isPlaying: Boolean,
    onTextLayout: (TextLayoutResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalUiMotion.current.enabled
    // 跳句时文字颜色平滑过渡到高亮/弱化色，避免硬切
    val textColor by animateColorAsState(
        targetValue = if (isCurrent) activeColor else inactiveColor,
        animationSpec = uiSpring(dampingRatio = 0.85f, stiffness = 300f),
        label = "lyric_shine_text_color"
    )
    Box(modifier = modifier, contentAlignment = Alignment.TopStart) {
        Text(
            text = text,
            fontSize = fontSize,
            lineHeight = lineHeight,
            color = textColor,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            textAlign = textAlign,
            onTextLayout = onTextLayout,
            modifier = Modifier.fillMaxWidth()
        )
        // 关闭动效时不再叠扫光层，底字的高亮色即静态高亮
        if (motionEnabled) {
            AnimatedVisibility(
                visible = isCurrent,
                enter = fadeIn(uiTween(180)),
                exit = fadeOut(uiTween(220)),
                modifier = Modifier.fillMaxWidth()
            ) {
                LyricShineOverlay(
                    text = text,
                    lineStartMs = lineStartMs,
                    lineDurationMs = lineDurationMs,
                    shineColor = shineColor,
                    currentPositionProvider = currentPositionProvider,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    textAlign = textAlign,
                    fontWeight = fontWeight,
                    fontFamily = fontFamily,
                    sweepRunning = isCurrent && isPlaying
                )
            }
        }
    }
}

@Composable
private fun LyricShineOverlay(
    text: String,
    lineStartMs: Long,
    lineDurationMs: Long,
    shineColor: Color,
    currentPositionProvider: () -> Long,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    textAlign: TextAlign,
    fontWeight: FontWeight,
    fontFamily: FontFamily?,
    sweepRunning: Boolean
) {
    // 一句只扫一趟：时长贴合句子长度并收在合理区间，扫完即停止帧循环
    val sweepDurationMs = remember(lineDurationMs) {
        if (lineDurationMs <= 0L) DefaultShineSweepMs
        else lineDurationMs.coerceIn(MinShineSweepMs, MaxShineSweepMs)
    }
    // 逐帧心跳只写不读（读取放在绘制阶段），用于以屏幕刷新率驱动扫光而不触发重组
    var frameTick by remember(lineStartMs) { mutableLongStateOf(0L) }
    val positionProvider = rememberUpdatedState(currentPositionProvider)

    LaunchedEffect(sweepRunning, lineStartMs, sweepDurationMs) {
        if (!sweepRunning) return@LaunchedEffect
        while (true) {
            val finished = withFrameNanos { frameNanos ->
                frameTick = frameNanos
                positionProvider.value() - lineStartMs >= sweepDurationMs
            }
            if (finished) break
        }
    }

    val glowRadiusPx = with(LocalDensity.current) { 9.dp.toPx() }
    Text(
        text = text,
        fontSize = fontSize,
        lineHeight = lineHeight,
        color = shineColor,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        textAlign = textAlign,
        style = LocalTextStyle.current.copy(
            shadow = Shadow(
                color = shineColor.copy(alpha = 0.55f),
                blurRadius = glowRadiusPx
            )
        ),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                @Suppress("UNUSED_VARIABLE")
                val tick = frameTick
                val width = size.width
                if (width <= 0f) return@drawWithContent
                val progress = ((positionProvider.value() - lineStartMs).toFloat() / sweepDurationMs)
                    .coerceIn(0f, 1f)
                // 渐变遮罩：已扫过的区域整片保留高亮色，前沿一段柔边羽化到透明
                val feather = width * ShineFeatherFraction
                val edge = progress * (width + feather)
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.White,
                        0.4f to Color.White,
                        1f to Color.Transparent,
                        startX = edge - feather,
                        endX = edge
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    )
}

private const val DefaultShineSweepMs = 2400L
private const val MinShineSweepMs = 1100L
private const val MaxShineSweepMs = 3600L
private const val ShineFeatherFraction = 0.18f
