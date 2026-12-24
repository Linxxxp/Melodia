package com.lin0721.linmusic.feature.player.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// 纯歌词页：对齐 olbyine-music 的两句大字版式与流光扫光。
// 只显示当前句与下一句：当前句以整句播放进度推进渐变扫光（暗字 20%，亮字按 300ms 墨色缓动淡入，
// 退出 450ms 淡回暗部），下一句静态弱化到 22%；换句使用 LyricKt 全屏行滚动的过阻尼弹簧（位移一个行步距），
// 句透明度 400ms cubic-bezier(.25,.1,.25,1)；当前句另有整句轻微上浮 + 柔光（1s），不涉及逐字时间轴。
// 扫光/微动/辉光进度只在绘制阶段读取，帧循环仅在当前句演唱期间运行，扫完即停；UiMotion 关闭时全部 snap。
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
    val density = LocalDensity.current
    val emPx = remember(mainFontSize, density) { with(density) { mainFontSize.sp.toPx() } }
    // 一个行步距：当前句行高 + 行距，对应 LyricKt 全屏行列表滚动时新旧行中心的距离
    val lineStepPx = remember(mainFontSize, density) {
        with(density) {
            (mainFontSize * 1.32f).sp.toPx().roundToInt() + LineGap.roundToPx()
        }
    }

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
                    // LyricKt LyricSpring.scroll：mass 0.9、stiffness 170–220 按句间隔映射、
                    // damping = 2.2 × sqrt(stiffness)（≈ 1.1595 临界阻尼比，过阻尼几乎不回弹）
                    val intervalMs = run {
                        val from = lyrics.getOrNull(initialState)?.timeMs
                        val to = lyrics.getOrNull(targetState)?.timeMs
                        if (from != null && to != null) abs(to - from) else DefaultSweepDurationMs
                    }
                    val slideSpec = motion.spec(
                        spring<IntOffset>(
                            dampingRatio = LineScrollDampingRatio,
                            stiffness = lyricScrollStiffness(intervalMs),
                            visibilityThreshold = IntOffset(1, 1)
                        )
                    )
                    // 当前句强调缩放：LyricKt LyricSpring.scale（mass 2.0 / stiffness 100 / damping 25）
                    // 换算成 Compose 参数：dampingRatio = 25 / (2 * sqrt(100 * 2)) ≈ 0.8839，stiffness = 100 / 2 = 50
                    val scaleSpec = motion.spec(
                        spring<Float>(
                            dampingRatio = ActiveScaleDampingRatio,
                            stiffness = ActiveScaleStiffness,
                            visibilityThreshold = 0.001f
                        )
                    )
                    motion.transform(
                        (
                            slideInVertically(animationSpec = slideSpec) {
                                if (forward) lineStepPx else -lineStepPx
                            } + scaleIn(animationSpec = scaleSpec, initialScale = LineInactiveScale)
                            ).togetherWith(
                            slideOutVertically(animationSpec = slideSpec) {
                                if (forward) -lineStepPx else lineStepPx
                            } + scaleOut(animationSpec = scaleSpec, targetScale = LineInactiveScale)
                        )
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

                // 整句进入进度（1s）：上浮与辉光共用；墨色 300ms 进入 / 450ms 退出；句透明度 400ms
                // 全部用 Animatable 在绘制层读取，不触发逐帧重组
                val enterProgress = remember(shown, current?.timeMs, current?.text) {
                    Animatable(if (motionEnabled && isCurrentSlot) 0f else 1f)
                }
                val inkAlphaAnim = remember(shown, current?.timeMs, current?.text) {
                    Animatable(if (motionEnabled && isCurrentSlot) 0f else 1f)
                }
                val wrapperAlpha = remember(shown, current?.timeMs, current?.text) {
                    Animatable(if (motionEnabled && isCurrentSlot) InactiveLineAlpha else 1f)
                }

                LaunchedEffect(shown, current?.timeMs, current?.text, isCurrentSlot, motionEnabled) {
                    if (!isCurrentSlot) {
                        enterProgress.snapTo(1f)
                    } else if (!motionEnabled) {
                        enterProgress.snapTo(1f)
                    } else {
                        enterProgress.snapTo(0f)
                        enterProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(LineEnterWarmupMs, easing = LinearEasing)
                        )
                    }
                }
                LaunchedEffect(shown, current?.timeMs, current?.text, isCurrentSlot, motionEnabled) {
                    when {
                        !motionEnabled -> inkAlphaAnim.snapTo(if (isCurrentSlot) 1f else 0f)
                        isCurrentSlot -> {
                            inkAlphaAnim.snapTo(0f)
                            inkAlphaAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(LineInkEnterMs, easing = LineEaseOutEasing)
                            )
                        }
                        else -> inkAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(LineInkExitMs, easing = LineEaseOutEasing)
                        )
                    }
                }
                LaunchedEffect(shown, current?.timeMs, current?.text, isCurrentSlot, motionEnabled) {
                    when {
                        !motionEnabled -> wrapperAlpha.snapTo(if (isCurrentSlot) 1f else InactiveLineAlpha)
                        isCurrentSlot -> {
                            wrapperAlpha.snapTo(InactiveLineAlpha)
                            wrapperAlpha.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(LineWrapperMs, easing = RowEase)
                            )
                        }
                        else -> wrapperAlpha.animateTo(
                            targetValue = InactiveLineAlpha,
                            animationSpec = tween(LineWrapperMs, easing = RowEase)
                        )
                    }
                }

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
                val floatOffsetPx: () -> Float = {
                    val t = enterProgress.value.coerceIn(0f, 1f)
                    -LineEnterFloatEm * emPx * (1f - LineEaseOutEasing.transform(t))
                }
                val glowAlpha: () -> Float = {
                    if (!motionEnabled || !isCurrentSlot) {
                        0f
                    } else {
                        val t = enterProgress.value.coerceIn(0f, 1f)
                        val envelope = if (t <= GlowRiseFraction) {
                            t / GlowRiseFraction
                        } else {
                            (1f - (t - GlowRiseFraction) / (1f - GlowRiseFraction)).coerceIn(0f, 1f)
                        }
                        GlowPeakAlpha * envelope
                    }
                }
                val glowRadiusPx: () -> Float = {
                    if (!motionEnabled || !isCurrentSlot) {
                        0f
                    } else {
                        val t = enterProgress.value.coerceIn(0f, 1f)
                        val grow = LineEaseOutEasing.transform((t / GlowRadiusRiseFraction).coerceIn(0f, 1f))
                        GlowRadiusEm * emPx * grow
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (current != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = wrapperAlpha.value
                                    translationY = floatOffsetPx()
                                },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            SweepLyricLine(
                                line = current,
                                measurer = measurer,
                                style = mainStyle,
                                ink = ink,
                                progress = sweepProgress,
                                active = sweepActive,
                                frameTick = frameTick,
                                inkAlpha = { inkAlphaAnim.value },
                                glowAlpha = glowAlpha,
                                glowRadiusPx = glowRadiusPx,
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
                    }
                    if (next != null) {
                        if (current != null) Spacer(modifier = Modifier.height(LineGap))
                        // 旧句退出动画期间下一句已由新块接管，这里保留占位但隐藏，避免同句重叠
                        Text(
                            text = next.text.ifBlank { "♪" },
                            fontSize = nextFontSize.sp,
                            lineHeight = (nextFontSize * 1.32f).sp,
                            fontFamily = lyricsFont,
                            fontWeight = FontWeight.Medium,
                            color = ink.copy(
                                alpha = ink.alpha * (if (isCurrentSlot) InactiveLineAlpha else 0f)
                            ),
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
    inkAlpha: () -> Float,
    glowAlpha: () -> Float = { 0f },
    glowRadiusPx: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    val text = line.text.ifBlank { "♪" }
    val layout = remember(text, measurer, style) {
        measurer.measure(text, style, overflow = TextOverflow.Clip, softWrap = false, maxLines = 1)
    }
    val follow = remember(text) { SweepFollow() }
    val glowFollow = remember(text) { SweepFollow() }
    val height = with(LocalDensity.current) { layout.size.height.toDp() }
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(
        modifier = modifier.fillMaxWidth().height(height)
    ) {
        // 整句柔光：与 ink 同色，绘制在主层之下；半径与 alpha 都在绘制层读取进度，不逐帧重组
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val alpha = glowAlpha()
                    this.alpha = alpha
                    val radius = glowRadiusPx()
                    renderEffect = if (blurSupported && radius > 0.5f && alpha > 0.001f) {
                        BlurEffect(radius, radius, TileMode.Decal)
                    } else {
                        null
                    }
                }
                .drawBehind {
                    @Suppress("UNUSED_VARIABLE")
                    val tickRead = frameTick
                    val alpha = glowAlpha()
                    if (alpha <= 0.001f) return@drawBehind
                    val radius = glowRadiusPx()
                    val textWidth = layout.size.width.toFloat()
                    val overflow = (textWidth - size.width).coerceAtLeast(0f)
                    val p = if (active) progress().coerceIn(0f, 1f) else 1f
                    val scroll = nextSweepScroll(glowFollow, size.width, textWidth, p)
                    val originX = if (overflow > 0f) -scroll else (size.width - textWidth) / 2f
                    translate(originX, (size.height - layout.size.height) / 2f) {
                        if (blurSupported) {
                            drawText(layout, color = ink, alpha = 1f)
                        } else {
                            // Android 12 以下无 RenderEffect 模糊，用少量偏移副本模拟柔光
                            val r = radius * 0.5f
                            for (i in 0 until 8) {
                                val angle = i * (2.0 * PI / 8.0)
                                translate(
                                    (cos(angle) * r).toFloat(),
                                    (sin(angle) * r).toFloat()
                                ) {
                                    drawText(layout, color = ink, alpha = 0.12f)
                                }
                            }
                            drawText(layout, color = ink, alpha = 0.15f)
                        }
                    }
                }
        )
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    @Suppress("UNUSED_VARIABLE")
                    val tickRead = frameTick
                    val textWidth = layout.size.width.toFloat()
                    val overflow = (textWidth - size.width).coerceAtLeast(0f)
                    // 退出中的旧句停在句末位置，只做墨色淡出，不把扫光回卷到开头
                    val p = if (active) progress().coerceIn(0f, 1f) else 1f
                    val inkFactor = inkAlpha().coerceIn(0f, 1f)
                    val darkInk = ink.copy(alpha = ink.alpha * UnsungAlpha)
                    val brightInk = ink.copy(
                        alpha = ink.alpha * (UnsungAlpha + (1f - UnsungAlpha) * inkFactor)
                    )
                    val clear = ink.copy(alpha = 0f)
                    val scroll = nextSweepScroll(follow, size.width, textWidth, p)
                    val originX = if (overflow > 0f) -scroll else (size.width - textWidth) / 2f
                    translate(originX, (size.height - layout.size.height) / 2f) {
                        drawText(layout, color = darkInk)
                        when {
                            !active || p >= 1f -> drawText(layout, color = brightInk, alpha = 1f)
                            p > 0f -> {
                                val fade = SweepFade.toPx()
                                drawText(
                                    textLayoutResult = layout,
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(brightInk, clear),
                                        startX = textWidth * p - fade,
                                        endX = textWidth * p + fade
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
}

private fun nextSweepScroll(
    follow: SweepFollow,
    viewportWidth: Float,
    textWidth: Float,
    progress: Float
): Float {
    val overflow = (textWidth - viewportWidth).coerceAtLeast(0f)
    if (overflow <= 0f) return 0f
    val target = (textWidth * progress - viewportWidth * 0.58f).coerceIn(0f, overflow)
    val now = System.nanoTime()
    val elapsedMs = (now - follow.lastNanos) / 1_000_000f
    follow.position = if (follow.lastNanos == 0L || elapsedMs > 250f) {
        target
    } else {
        follow.position + (target - follow.position) * (1f - exp(-elapsedMs / 160f))
    }
    follow.lastNanos = now
    return follow.position.coerceIn(0f, overflow)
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

// LyricKt 全屏行滚动弹簧：mass 0.9，stiffness 170–220 随句间隔（100–800ms）映射，
// damping = 2.2 × sqrt(stiffness)；换算成 Compose spring（无 mass）：stiffness/mass、
// dampingRatio = damping / (2 × sqrt(stiffness × mass)) = 2.2 / (2 × sqrt(0.9)) ≈ 1.1595（过阻尼）
private fun lyricScrollStiffness(intervalMs: Long): Float {
    val ratio = (1f - (intervalMs.coerceIn(100L, 800L) - 100L) / 700f).pow(0.2f)
    val springK = LineScrollStiffnessMin + LineScrollStiffnessSpan * ratio
    return springK / LineSwitchMass
}

private val RowEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val LineEaseOutEasing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

private const val LineSwitchMass = 0.9f
private const val LineScrollStiffnessMin = 170f
private const val LineScrollStiffnessSpan = 50f
private const val LineScrollDampingRatio = 1.1595f
// 当前句强调缩放：LyricKt LyricSpring.scale（mass 2.0 / stiffness 100 / damping 25）换算成 Compose 参数
private const val ActiveScaleDampingRatio = 0.8839f
private const val ActiveScaleStiffness = 50f
// 背景句正常缩放：LyricKt LyricMotion.normalScale = 0.97，当前句强调到 1.0
private const val LineInactiveScale = 0.97f
// 暗部与下一句透明度对齐 olbyine：未扫到 20%，下一句 22%
private const val UnsungAlpha = 0.20f
private const val InactiveLineAlpha = 0.22f
private const val SecondaryAlpha = 0.66f
private const val LineInkEnterMs = 300
private const val LineInkExitMs = 450
private const val LineWrapperMs = 400
private const val LineEnterWarmupMs = 1000
// 整句级微动与柔光（替代逐词 emphasis，不引入逐字时间轴）
private const val LineEnterFloatEm = 0.05f
private const val GlowPeakAlpha = 0.35f
private const val GlowRadiusEm = 0.30f
private const val GlowRiseFraction = 0.25f
private const val GlowRadiusRiseFraction = 0.35f
private const val MainFontMultiplier = 1.35f
// 面板宽度自适应系数：默认设置下约 7 个汉字宽 ≈ 面板宽度的 2/3
private const val AdaptiveFontWidthRatio = 0.09f
private const val NextFontScale = 0.72f
private const val SecondaryFontScale = 0.45f
private const val DefaultSweepDurationMs = 3000L
private val LineGap = 16.dp
private val SweepFade = 9.dp
private val SweepEdgeFade = 20.dp
