package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.plugin.LayoutLyricsStyle
import com.lin0721.linmusic.core.ui.font.LocalMelodiaFonts
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.feature.player.presentation.secondaryText
import kotlin.math.exp

// 纯歌词页：对齐 olbyine-music 的两句大字版式与流光扫光。
// 只显示当前句与下一句：当前句以整句播放进度推进渐变扫光（暗字打底，亮字从左侧按柔边前沿填出），
// 下一句保持静态弱化；切句时当前句上移淡出、下一句补位（AnimatedContent 滑入滑出）。
// 扫光进度只在绘制阶段读取，帧循环仅在当前句演唱期间运行，扫完即停；UiMotion 关闭时退化为静态整句高亮。
@Composable
internal fun FullScreenLyricsStage(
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
    onLyricClick: (LyricLine) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    gestureModifier: Modifier = Modifier,
    horizontalPadding: Dp = 24.dp,
    // 传入面板实际宽度后按宽度自适应字号：常见 7 字左右的当前句约铺满面板宽度的 2/3
    panelWidth: Dp? = null
) {
    val motion = LocalUiMotion.current
    val motionEnabled = motion.enabled
    val fontScale = lyricsStyle?.fontScale ?: 1f
    val mainFontSize = if (panelWidth != null) {
        (panelWidth.value * AdaptiveFontWidthRatio * (fontSize / 22f) * fontScale)
            .coerceIn(26f, 56f)
    } else {
        (fontSize * MainFontMultiplier * fontScale).coerceIn(22f, 48f)
    }
    val nextFontSize = (mainFontSize * NextFontScale).coerceIn(16f, 40f)
    val secondaryFontSize = (mainFontSize * SecondaryFontScale).coerceIn(13f, 22f)
    val ink = sungColor ?: MelodiaColors.TextPrimary
    val lyricsFont = LocalMelodiaFonts.current.lyrics
    val mainStyle = TextStyle(
        fontSize = mainFontSize.sp,
        lineHeight = (mainFontSize * 1.32f).sp,
        // 对齐 olbyine-music LyricKt 的行重：当前句 700，背景句 500；非静态行无额外字距变化
        fontWeight = FontWeight.Bold,
        fontFamily = lyricsFont
    )
    val measurer = rememberTextMeasurer(cacheSize = 4)

    Box(
        modifier = modifier.then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading && lyrics.isEmpty()) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        } else if (lyrics.isEmpty()) {
            Text(
                text = S.player.lyrics.noLyrics,
                color = highlightColor,
                fontSize = 18.sp,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        } else {
            AnimatedContent(
                targetState = currentIndex,
                transitionSpec = {
                    val forward = targetState >= initialState
                    // 对齐 olbyine-music PlayerLyricPreview 的换句弹簧：damping 0.9 / stiffness 300，
                    // 位移半行；同时叠加 LyricKt 当前句 emphasis spring（mass 2 / stiffness 100 / damping 25）
                    // 从正常态 0.97 弹入 1.0、旧句反向退回 0.97，落地时带一点收势
                    val slideSpec = motion.spec(
                        spring<IntOffset>(
                            dampingRatio = LineSwitchDampingRatio,
                            stiffness = LineSwitchStiffness,
                            visibilityThreshold = IntOffset(1, 1)
                        )
                    )
                    val scaleSpec = motion.spec(
                        spring<Float>(
                            dampingRatio = ActiveScaleDampingRatio,
                            stiffness = ActiveScaleStiffness,
                            visibilityThreshold = 0.001f
                        )
                    )
                    (slideInVertically(slideSpec) {
                        ((if (forward) it else -it) * LineSwitchOffsetFraction).toInt()
                    } + fadeIn(motion.tween(260)) +
                        scaleIn(animationSpec = scaleSpec, initialScale = LineInactiveScale))
                        .togetherWith(
                            slideOutVertically(slideSpec) {
                                ((-if (forward) it else -it) * LineSwitchOffsetFraction).toInt()
                            } +
                                fadeOut(motion.tween(200)) +
                                scaleOut(animationSpec = scaleSpec, targetScale = LineInactiveScale)
                        )
                },
                contentAlignment = Alignment.Center,
                label = "full_screen_two_line"
            ) { shown ->
                val current = lyrics.getOrNull(shown)
                val next = if (shown < 0) lyrics.firstOrNull() else lyrics.getOrNull(shown + 1)
                val isCurrentSlot = shown == currentIndex
                val lineDurationMs = current?.let {
                    lyricPlayDurationMs(it, lyrics.getOrNull(shown + 1))
                } ?: 0L
                val positionState = rememberUpdatedState(currentPositionProvider)
                var frameTick by remember(shown) { mutableLongStateOf(0L) }

                LaunchedEffect(shown, current?.timeMs, lineDurationMs, isPlaying, motionEnabled, isCurrentSlot) {
                    val line = current ?: return@LaunchedEffect
                    if (!isCurrentSlot || !isPlaying || !motionEnabled) return@LaunchedEffect
                    val duration = lineDurationMs.takeIf { it > 0L } ?: DefaultSweepDurationMs
                    while (true) {
                        val finished = withFrameNanos { frameNanos ->
                            frameTick = frameNanos
                            positionState.value() - line.timeMs >= duration
                        }
                        if (finished) break
                    }
                }

                val sweepProgress: () -> Float = {
                    val line = current
                    if (!isCurrentSlot || !motionEnabled || line == null) {
                        1f
                    } else {
                        val duration = lineDurationMs.takeIf { it > 0L } ?: DefaultSweepDurationMs
                        ((positionState.value() - line.timeMs).toFloat() / duration).coerceIn(0f, 1f)
                    }
                }
                val sweepActive = isCurrentSlot && current != null

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (current != null) {
                        SweepLyricLine(
                            line = current,
                            measurer = measurer,
                            style = mainStyle,
                            ink = ink,
                            progress = sweepProgress,
                            active = sweepActive,
                            frameTick = frameTick,
                            modifier = Modifier.pressable(MelodiaPress.None) { onLyricClick(current) }
                        )
                        val secondary = secondaryText(current, secondaryMode)
                        if (secondary != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = secondary,
                                fontSize = secondaryFontSize.sp,
                                lineHeight = (secondaryFontSize * 1.35f).sp,
                                fontFamily = lyricsFont,
                                color = secondaryColor(
                                    isRoma = secondaryMode == "roma",
                                    translationColor = translationColor,
                                    romanizationColor = romanizationColor,
                                    ink = ink
                                ),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                                    .pressable(MelodiaPress.None) { onLyricClick(current) }
                            )
                        }
                    }
                    if (next != null) {
                        if (current != null) Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = next.text.ifBlank { "♪" },
                            fontSize = nextFontSize.sp,
                            lineHeight = (nextFontSize * 1.32f).sp,
                            fontFamily = lyricsFont,
                            fontWeight = FontWeight.Medium,
                            color = ink.copy(alpha = ink.alpha * NextLineAlpha),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = LineInactiveScale
                                    scaleY = LineInactiveScale
                                }
                                .pressable(MelodiaPress.None) { onLyricClick(next) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SweepLyricLine(
    line: LyricLine,
    measurer: TextMeasurer,
    style: TextStyle,
    ink: Color,
    progress: () -> Float,
    active: Boolean,
    frameTick: Long,
    modifier: Modifier = Modifier
) {
    val text = line.text.ifBlank { "♪" }
    val unsung = ink.copy(alpha = ink.alpha * UnsungAlpha)
    val clear = ink.copy(alpha = 0f)
    val layout = remember(text, measurer, style) {
        measurer.measure(text, style, overflow = TextOverflow.Clip, softWrap = false, maxLines = 1)
    }
    val follow = remember(text) { SweepFollow() }
    val height = with(LocalDensity.current) { layout.size.height.toDp() }
    Spacer(
        modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                @Suppress("UNUSED_VARIABLE")
                val tickRead = frameTick
                val textWidth = layout.size.width.toFloat()
                val overflow = (textWidth - size.width).coerceAtLeast(0f)
                val p = if (active) progress().coerceIn(0f, 1f) else 0f
                val sungX = textWidth * p
                val target = if (overflow <= 0f) 0f else {
                    (sungX - size.width * 0.58f).coerceIn(0f, overflow)
                }
                val now = System.nanoTime()
                val elapsedMs = (now - follow.lastNanos) / 1_000_000f
                follow.position = if (follow.lastNanos == 0L || elapsedMs > 250f) {
                    target
                } else {
                    follow.position + (target - follow.position) * (1f - exp(-elapsedMs / 160f))
                }
                follow.lastNanos = now
                val scroll = follow.position.coerceIn(0f, overflow)
                val originX = if (overflow > 0f) -scroll else (size.width - textWidth) / 2f
                translate(originX, (size.height - layout.size.height) / 2f) {
                    drawText(layout, color = unsung)
                    when {
                        !active -> drawText(layout, color = ink, alpha = ink.alpha)
                        p >= 1f -> drawText(layout, color = ink, alpha = ink.alpha)
                        p > 0f -> {
                            val fade = SweepFade.toPx()
                            drawText(
                                textLayoutResult = layout,
                                brush = Brush.horizontalGradient(
                                    colors = listOf(ink, clear),
                                    startX = sungX - fade,
                                    endX = sungX + fade
                                ),
                                alpha = 1f
                            )
                        }
                    }
                }
                if (overflow > 0f) {
                    val edge = SweepEdgeFade.toPx().coerceAtMost(size.width / 4f)
                    val leftFade = (scroll / edge).coerceIn(0f, 1f)
                    val rightFade = ((overflow - scroll) / edge).coerceIn(0f, 1f)
                    val stop = edge / size.width
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 1f - leftFade),
                            stop to Color.Black,
                            1f - stop to Color.Black,
                            1f to Color.Black.copy(alpha = 1f - rightFade)
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
    )
}

private fun secondaryColor(
    isRoma: Boolean,
    translationColor: Color?,
    romanizationColor: Color?,
    ink: Color
): Color = (if (isRoma) romanizationColor else translationColor) ?: ink.copy(alpha = ink.alpha * SecondaryAlpha)

private class SweepFollow {
    var position = 0f
    var lastNanos = 0L
}

private fun lyricPlayDurationMs(line: LyricLine, next: LyricLine?): Long {
    val explicit = line.durationMs.takeIf { it > 0L }
    val untilNext = next?.let { it.timeMs - line.timeMs }?.takeIf { it > 0L }
    return when {
        explicit != null && untilNext != null -> minOf(explicit, untilNext)
        explicit != null -> explicit
        untilNext != null -> untilNext
        else -> 0L
    }
}

// 对齐 olbyine-music LyricSweepLine / PlayerLyricPreview 的参数
// 换句位移弹簧：PlayerLyricPreview 的 spring(dampingRatio = 0.9, stiffness = 300)，位移为行高的一半
private const val LineSwitchDampingRatio = 0.9f
private const val LineSwitchStiffness = 300f
private const val LineSwitchOffsetFraction = 0.5f
// 当前句强调缩放：LyricKt LyricSpring.scale（mass 2.0 / stiffness 100 / damping 25）换算成 Compose 参数
// dampingRatio = 25 / (2 * sqrt(100 * 2)) ≈ 0.8839，stiffness = 100 / 2 = 50
private const val ActiveScaleDampingRatio = 0.8839f
private const val ActiveScaleStiffness = 50f
// 背景句正常缩放：LyricKt LyricMotion.normalScale = 0.97，当前句强调到 1.0
private const val LineInactiveScale = 0.97f
private const val UnsungAlpha = 0.46f
private const val NextLineAlpha = 0.38f
private const val SecondaryAlpha = 0.66f
private const val MainFontMultiplier = 1.35f
// 面板宽度自适应系数：默认设置下约 7 个汉字宽 ≈ 面板宽度的 2/3
private const val AdaptiveFontWidthRatio = 0.09f
private const val NextFontScale = 0.72f
private const val SecondaryFontScale = 0.45f
private const val DefaultSweepDurationMs = 3000L
private val SweepFade = 9.dp
private val SweepEdgeFade = 20.dp
