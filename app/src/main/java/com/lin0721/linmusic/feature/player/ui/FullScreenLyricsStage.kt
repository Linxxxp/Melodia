package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.player.domain.WordInfo
import com.lin0721.linmusic.core.plugin.LayoutLyricsStyle
import com.lin0721.linmusic.core.ui.font.LocalMelodiaFonts
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.feature.player.presentation.secondaryText
import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

// 纯歌词页：对齐 olbyine-music LyricKt 的两句大字版式与逐字/逐词流光。
// 只显示当前句与下一句：当前句按逐字/逐词时间轴推进扫光（词间 gap 停住、起止 feather 边缘补偿、
// 未扫到 0.20 扫到 1.0），逐字有词开始后的轻上浮，长时值词/末词带 emphasis（放大、错位、上浮、同色辉光）。
// 换句保留 LyricKt 行滚动过阻尼弹簧、当前句 0.97→1.0 缩放弹簧、句透明度 400ms cubic-bezier 与墨色 300/450ms。
// 逐字进度与逐字变换只在绘制阶段读取，帧循环仅在当前句演唱期间运行；UiMotion 关闭时全部 snap。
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
    panelWidth: Dp? = null,
    // 唱片架迷你歌词 ↔ 纯歌词大字共享同一元素时，下一句透明度随 morph 连续过渡
    nextLineAlphaMorphProvider: (() -> Float)? = null,
    // 当前这一帧是唱片架顶部的迷你歌词：只做整句级轻过渡、单次绘制，不做逐字流光与逐词强调
    miniMode: Boolean = false
) {
    val motion = LocalUiMotion.current
    val motionEnabled = motion.enabled
    val fontScale = lyricsStyle?.fontScale ?: 1f
    val ink = sungColor ?: MelodiaColors.TextPrimary
    val lyricsFont = LocalMelodiaFonts.current.lyrics
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val density = LocalDensity.current

    // 以当前实际可见宽高为唯一来源动态定字号：宽度变化（停靠/全屏、分屏、封面占位变化）当帧重算
    BoxWithConstraints(
        modifier = modifier.then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        val currentText = lyrics.getOrNull(currentIndex)?.text?.ifBlank { "♪" } ?: ""
        val mainFontSize = rememberLyricMainFontSize(
            text = currentText,
            visibleWidth = maxWidth,
            visibleHeight = maxHeight,
            horizontalPadding = horizontalPadding,
            density = density,
            measurer = measurer,
            lyricsFont = lyricsFont,
            fontSizeSetting = fontSize,
            fontScale = fontScale
        )
        // 折行后的实际行高：换句位移与居中基准按真实行数算，不再假设单行
        val lineBlockHeight = remember(currentText, mainFontSize, horizontalPadding, maxWidth, density, measurer, lyricsFont) {
            measureWrappedBlockHeightPx(
                text = currentText,
                fontSize = mainFontSize,
                maxWidthPx = with(density) { (maxWidth - horizontalPadding * 2).toPx() }.toInt(),
                lyricsFont = lyricsFont,
                measurer = measurer
            )
        }
        // 当前句与下一句 / 辅助行保持固定比例
        val nextFontSize = mainFontSize * NextFontScale
        val secondaryFontSize = mainFontSize * SecondaryFontScale
        val mainStyle = remember(mainFontSize, lyricsFont) {
            TextStyle(
                fontSize = mainFontSize.sp,
                lineHeight = (mainFontSize * 1.32f).sp,
                // 对齐 olbyine-music LyricKt 的行重：当前句 700，背景句 500
                fontWeight = FontWeight.Bold,
                fontFamily = lyricsFont,
                // 折行后每行居中
                textAlign = TextAlign.Center
            )
        }
        val emPx = remember(mainFontSize, density) { with(density) { mainFontSize.sp.toPx() } }
        // 一个行步距：当前句折行后的实际高度 + 行距，换句时按真实行数滚动
        val lineStepPx = remember(lineBlockHeight, density) {
            lineBlockHeight + with(density) { LineGap.roundToPx() }
        }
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
                    // 迷你歌词只要整句级的轻过渡：淡出/淡入，不滑不缩
                    if (miniMode) {
                        motion.transform(
                            fadeIn(animationSpec = tween(220)) togetherWith
                                fadeOut(animationSpec = tween(180))
                        )
                    } else {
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
                    }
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
                val frameTick = remember(shown) { mutableLongStateOf(0L) }

                // 墨色 300ms 进入 / 450ms 退出；句透明度 400ms；全部用 Animatable 在绘制层读取，不逐帧重组
                val inkAlphaAnim = remember(shown, current?.timeMs, current?.text) {
                    Animatable(if (motionEnabled && isCurrentSlot) 0f else 1f)
                }
                val wrapperAlpha = remember(shown, current?.timeMs, current?.text) {
                    Animatable(if (motionEnabled && isCurrentSlot) InactiveLineAlpha else 1f)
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
                            frameTick.longValue = frameNanos
                            positionState.value() - line.timeMs >= duration
                        }
                        if (finished) break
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
                                .graphicsLayer { alpha = wrapperAlpha.value },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            SweepLyricLine(
                                line = current,
                                lineDurationMs = lineDurationMs,
                                measurer = measurer,
                                style = mainStyle,
                                ink = ink,
                                emPx = emPx,
                                motionEnabled = motionEnabled,
                                simplified = miniMode,
                                frameTick = { frameTick.longValue },
                                positionProvider = { positionState.value() },
                                inkAlpha = { inkAlphaAnim.value },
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
                            color = if (nextLineAlphaMorphProvider == null) {
                                ink.copy(alpha = ink.alpha * (if (isCurrentSlot) InactiveLineAlpha else 0f))
                            } else {
                                ink
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = LineInactiveScale
                                    scaleY = LineInactiveScale
                                    if (nextLineAlphaMorphProvider != null) {
                                        val p = nextLineAlphaMorphProvider().coerceIn(0f, 1f)
                                        alpha = if (isCurrentSlot) {
                                            ink.alpha * (0.55f + (InactiveLineAlpha - 0.55f) * p)
                                        } else {
                                            0f
                                        }
                                    }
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
    lineDurationMs: Long,
    measurer: TextMeasurer,
    style: TextStyle,
    ink: Color,
    emPx: Float,
    motionEnabled: Boolean,
    // 迷你歌词：单次绘制、只显示整句（无逐字流光/逐词强调/辉光/上浮）
    simplified: Boolean,
    frameTick: () -> Long,
    positionProvider: () -> Long,
    inkAlpha: () -> Float,
    modifier: Modifier = Modifier
) {
    val text = line.text.ifBlank { "♪" }
    val fallbackDurationMs = lineDurationMs.takeIf { it > 0L } ?: DefaultSweepDurationMs
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidthPx = constraints.maxWidth
        // 按可用宽度折行（最多 3 行）：不横滚、不省略号、不裁切
        val model = remember(text, line.words, fallbackDurationMs, style, measurer, availableWidthPx) {
            buildLyricDrawModel(
                text = text,
                words = line.words,
                fallbackDurationMs = fallbackDurationMs,
                style = style,
                measurer = measurer,
                availableWidthPx = availableWidthPx
            )
        }
        val height = with(LocalDensity.current) { model.fullLayout.size.height.toDp() }
        Box(modifier = Modifier.fillMaxWidth().height(height)) {
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawBehind {
                        // 每帧刷新只读心跳，保证绘制阶段按刷新率重算逐字进度，不触发重组
                        @Suppress("UNUSED_VARIABLE")
                        val tickRead = frameTick()
                        val k = inkAlpha().coerceIn(0f, 1f)
                        val elapsedMs = (positionProvider() - line.timeMs).toDouble()
                        val totalStream = model.streamWidth
                        val sample = if (motionEnabled && !simplified) model.track?.sample(elapsedMs.toLong()) else null
                        val feather = model.featherPx
                        val halfFeather = feather * 0.5f
                        val center = when {
                            simplified -> totalStream + feather
                            !motionEnabled -> totalStream + feather
                            sample != null -> sample.distance + sample.featherOffset * feather
                            else -> totalStream + feather
                        }
                        val fadeLeft = center - halfFeather
                        val fadeRight = center + halfFeather
                        val allSwept = !motionEnabled || fadeLeft >= totalStream
                        val darkInk = ink.copy(alpha = ink.alpha * UnsungAlpha)
                        val brightInk = ink.copy(
                            alpha = ink.alpha * (UnsungAlpha + (1f - UnsungAlpha) * k)
                        )
                        val brightOverlay = ink.copy(alpha = ink.alpha * k)
                        val em = emPx

                        // 1) 逐词 emphasis 的柔光先画，保证正文永远压在光晕之上
                        if (motionEnabled && !simplified) {
                            for (glyph in model.glyphs) {
                                val glyphLayout = glyph.layout ?: continue
                                val group = glyph.token?.emphasisGroup ?: continue
                                val timing = group.timing
                                val start = timing.delayForCharacter(glyph.charIndexInGroup)
                                if (elapsedMs <= start) continue
                                val frame = emphasisSample(
                                    lineElapsedMs = elapsedMs,
                                    timing = timing,
                                    characterIndex = glyph.charIndexInGroup,
                                    totalCharacters = group.count
                                )
                                if (frame.glowAlpha <= 0.001f || frame.radiusFraction <= 0.001f) continue
                                val radius = em * frame.glowRadiusEm
                                if (radius <= 0.15f) continue
                                val scale = frame.scale
                                val tx = glyph.x + glyph.width * 0.5f * (1f - scale) +
                                    em * frame.translateXEm * scale
                                val ty = glyph.y + glyph.ascent * (1f - scale) +
                                    em * (frame.floatYEm + frame.translateYEm * scale)
                                val sweepFactor = glowSweepFactor(
                                    glyph.streamStart + glyph.width * 0.5f,
                                    fadeLeft,
                                    fadeRight
                                )
                                val alpha = ink.alpha * k * frame.glowAlpha *
                                    frame.radiusFraction * sweepFactor
                                if (alpha <= 0.001f) continue
                                drawHaloGlyph(
                                    layout = glyphLayout,
                                    ink = ink,
                                    tx = tx,
                                    ty = ty,
                                    scale = scale,
                                    radius = radius,
                                    alpha = alpha
                                )
                            }
                        }

                        // 2) 正文：迷你歌词整句一次画完；沉浸态逐字变换后再按扫光叠暗部/亮部
                        for (glyph in model.glyphs) {
                            val glyphLayout = glyph.layout ?: continue
                            if (simplified) {
                                drawGlyph(
                                    layout = glyphLayout,
                                    tx = glyph.x,
                                    ty = glyph.y,
                                    scale = 1f,
                                    color = ink
                                )
                                continue
                            }
                            val token = glyph.token
                            var scale = 1f
                            var tx = glyph.x
                            var ty = glyph.y
                            if (motionEnabled) {
                                val group = token?.emphasisGroup
                                val emphasisStart = group?.timing
                                    ?.delayForCharacter(glyph.charIndexInGroup)
                                    ?: Double.POSITIVE_INFINITY
                                if (group != null && elapsedMs > emphasisStart) {
                                    val frame = emphasisSample(
                                        lineElapsedMs = elapsedMs,
                                        timing = group.timing,
                                        characterIndex = glyph.charIndexInGroup,
                                        totalCharacters = group.count
                                    )
                                    scale = frame.scale
                                    tx = glyph.x + glyph.width * 0.5f * (1f - scale) +
                                        em * frame.translateXEm * scale
                                    ty = glyph.y + glyph.ascent * (1f - scale) +
                                        em * (frame.floatYEm + frame.translateYEm * scale)
                                } else if (group == null && token != null) {
                                    val lift = normalFloatYEm(
                                        sampleTimeMs = elapsedMs,
                                        wordStartMs = token.beginMs.toDouble(),
                                        wordDurationMs = token.durationMs.toDouble()
                                    )
                                    ty += em * lift
                                }
                            }
                            val glyphStart = glyph.streamStart
                            val glyphEnd = glyphStart + glyph.width
                            if (allSwept || fadeLeft >= glyphEnd) {
                                drawGlyph(
                                    layout = glyphLayout,
                                    tx = tx,
                                    ty = ty,
                                    scale = scale,
                                    color = brightInk
                                )
                            } else {
                                drawGlyph(
                                    layout = glyphLayout,
                                    tx = tx,
                                    ty = ty,
                                    scale = scale,
                                    color = darkInk
                                )
                                if (fadeRight > glyphStart) {
                                    // 渐变锚定在字形本地坐标里，抵消逐字缩放/位移，避免扫光随字形一起漂
                                    val layoutWidth = glyphLayout.size.width.toFloat().coerceAtLeast(1f)
                                    val ratio = layoutWidth / glyph.width.coerceAtLeast(1f)
                                    val localStart = ((fadeLeft - glyphStart) * ratio - (tx - glyph.x)) / scale
                                    val localEnd = ((fadeRight - glyphStart) * ratio - (tx - glyph.x)) / scale
                                    if (localStart >= layoutWidth) {
                                        drawGlyph(
                                            layout = glyphLayout,
                                            tx = tx,
                                            ty = ty,
                                            scale = scale,
                                            color = brightOverlay
                                        )
                                    } else {
                                        val brush = Brush.horizontalGradient(
                                            colors = listOf(ink, ink.copy(alpha = 0f)),
                                            startX = localStart.coerceAtLeast(0f),
                                            endX = localEnd.coerceAtMost(layoutWidth)
                                        )
                                        drawGlyph(
                                            layout = glyphLayout,
                                            tx = tx,
                                            ty = ty,
                                            scale = scale,
                                            brush = brush,
                                            alpha = k
                                        )
                                    }
                                }
                            }
                        }
                    }
            )
        }
    }
}

private fun DrawScope.drawGlyph(
    layout: TextLayoutResult,
    tx: Float,
    ty: Float,
    scale: Float,
    color: Color? = null,
    brush: Brush? = null,
    alpha: Float = 1f
) {
    withTransform({
        translate(left = tx, top = ty)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        if (brush != null) {
            drawText(textLayoutResult = layout, brush = brush, topLeft = Offset.Zero, alpha = alpha)
        } else if (color != null) {
            drawText(textLayoutResult = layout, color = color, topLeft = Offset.Zero, alpha = alpha)
        }
    }
}

// 用多层偏移副本近似高斯光晕（olbyine 的缓存 halo 纹理等价效果），只围绕强调字绘制
private fun DrawScope.drawHaloGlyph(
    layout: TextLayoutResult,
    ink: Color,
    tx: Float,
    ty: Float,
    scale: Float,
    radius: Float,
    alpha: Float
) {
    if (alpha <= 0.001f || radius <= 0f) return
    val baseAlpha = (ink.alpha * alpha).coerceIn(0f, 1f)
    fun drawAt(dx: Float, dy: Float, weight: Float) {
        val a = baseAlpha * weight
        if (a <= 0.001f) return
        drawGlyph(layout, tx + dx, ty + dy, scale, color = ink.copy(alpha = a))
    }
    drawAt(0f, 0f, 0.28f)
    val inner = radius * 0.55f
    for (i in 0 until 6) {
        val angle = i * (2.0 * PI / 6.0)
        drawAt((cos(angle) * inner).toFloat(), (sin(angle) * inner).toFloat(), 0.14f)
    }
    val outer = radius
    for (i in 0 until 8) {
        val angle = (i + 0.5) * (2.0 * PI / 8.0)
        drawAt((cos(angle) * outer).toFloat(), (sin(angle) * outer).toFloat(), 0.055f)
    }
}

private fun glowSweepFactor(x: Float, fadeLeft: Float, fadeRight: Float): Float {
    val bright = when {
        fadeRight <= fadeLeft -> if (x < fadeLeft) 1f else 0f
        x <= fadeLeft -> 1f
        x >= fadeRight -> 0f
        else -> 1f - (x - fadeLeft) / (fadeRight - fadeLeft)
    }
    return UnsungAlpha + (1f - UnsungAlpha) * bright
}

private fun secondaryColor(
    isRoma: Boolean,
    translationColor: Color?,
    romanizationColor: Color?,
    ink: Color
): Color = (if (isRoma) romanizationColor else translationColor) ?: ink.copy(alpha = ink.alpha * SecondaryAlpha)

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

@Composable
private fun rememberLyricMainFontSize(
    text: String,
    visibleWidth: Dp,
    visibleHeight: Dp,
    horizontalPadding: Dp,
    density: Density,
    measurer: TextMeasurer,
    lyricsFont: FontFamily?,
    fontSizeSetting: Int,
    fontScale: Float
): Float = remember(
    text,
    visibleWidth,
    visibleHeight,
    horizontalPadding,
    density,
    measurer,
    lyricsFont,
    fontSizeSetting,
    fontScale
) {
    computeLyricMainFontSize(
        text = text,
        visibleWidth = visibleWidth,
        visibleHeight = visibleHeight,
        horizontalPadding = horizontalPadding,
        density = density,
        measurer = measurer,
        lyricsFont = lyricsFont,
        fontSizeSetting = fontSizeSetting,
        fontScale = fontScale
    )
}

// 按当前可见宽度 + 当前句实际字宽算字号：
// ① 常规句按单行铺满面板宽度的 78% 取字号，观感与 v2.7.9 一致；
// ② 单行字号小到读不清的长句改为折行：在「最多 3 行 + 整块高度不超限」里取最大字号，
//    仍放不下再逐步缩小。全程不横滚、不省略号、不裁切。
internal fun computeLyricMainFontSize(
    text: String,
    visibleWidth: Dp,
    visibleHeight: Dp,
    horizontalPadding: Dp,
    density: Density,
    measurer: TextMeasurer,
    lyricsFont: FontFamily?,
    fontSizeSetting: Int,
    fontScale: Float
): Float {
    if (visibleWidth <= 0.dp || visibleHeight <= 0.dp) return 22f
    val contentWidth = (visibleWidth - horizontalPadding * 2).coerceAtLeast(1.dp)
    val contentWidthPx = with(density) { contentWidth.toPx() }.toInt().coerceAtLeast(1)
    val targetLineWidthPx = with(density) {
        (contentWidth * LyricFitLineWidthFraction).toPx().coerceAtLeast(1f)
    }
    val scanText = text.ifBlank { "♪" }
    val refStyle = TextStyle(
        fontSize = 100.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = lyricsFont
    )
    val refLayout = measurer.measure(
        text = scanText,
        style = refStyle,
        overflow = TextOverflow.Clip,
        softWrap = false,
        maxLines = 1
    )
    val refWidthPx = refLayout.size.width.toFloat().coerceAtLeast(1f)
    val fitSp = 100f * targetLineWidthPx / refWidthPx
    val settingScale = (fontSizeSetting / 22f) * fontScale
    val widthCap = contentWidth.value * LyricShortLineMaxWidthFraction * settingScale
    val heightCap = visibleHeight.value * LyricShortLineMaxHeightFraction * settingScale
    val shortCapSp = minOf(widthCap, heightCap).coerceAtLeast(LyricMinFontSp)

    // 常规句：单行就够读，保持原有观感
    if (fitSp >= LyricSingleLineMinSp) {
        return fitSp.coerceAtMost(shortCapSp).coerceAtLeast(LyricMinFontSp)
    }

    // 长句折行：预算 = 单行字号 × 最多行数，句子越长字号仍然越小
    val wrapBudgetSp = minOf(shortCapSp, fitSp * LyricMaxLines).coerceAtLeast(LyricMinFontSp)
    val maxBlockHeightPx = with(density) { (visibleHeight * LyricMaxBlockHeightFraction).toPx() }
    var size = wrapBudgetSp
    var attempts = 0
    while (attempts < LyricFitStepCount) {
        val layout = measurer.measure(
            text = scanText,
            style = TextStyle(
                fontSize = size.sp,
                lineHeight = (size * 1.32f).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = lyricsFont
            ),
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = LyricMaxLines,
            constraints = Constraints(maxWidth = contentWidthPx)
        )
        if (layout.lineCount <= LyricMaxLines && layout.size.height <= maxBlockHeightPx) break
        val next = size * LyricFitShrinkStep
        if (next <= LyricMinFontSp) {
            size = LyricMinFontSp
            break
        }
        size = next
        attempts++
    }
    return size.coerceIn(LyricMinFontSp, wrapBudgetSp)
}

// 当前句折行后的整块高度（px）：换句位移与居中基准按真实行数算
private fun measureWrappedBlockHeightPx(
    text: String,
    fontSize: Float,
    maxWidthPx: Int,
    lyricsFont: FontFamily?,
    measurer: TextMeasurer
): Int {
    val layout = measurer.measure(
        text = text.ifBlank { "♪" },
        style = TextStyle(
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.32f).sp,
            fontWeight = FontWeight.Bold,
            fontFamily = lyricsFont,
            textAlign = TextAlign.Center
        ),
        overflow = TextOverflow.Clip,
        softWrap = true,
        maxLines = LyricMaxLines,
        constraints = Constraints(maxWidth = maxWidthPx.coerceAtLeast(1))
    )
    return layout.size.height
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
// 动态字号：长句按实际测量文本收缩到「可见宽度约 2/3」的目标行宽为上限；
// 短句再用可见宽高共同约束上限，避免一两个字被过度放大；当前句/下一句比例固定
private const val LyricFitLineWidthFraction = 0.78f
private const val LyricShortLineMaxWidthFraction = 0.17f
private const val LyricShortLineMaxHeightFraction = 0.105f
private const val LyricMinFontSp = 12f
// 单行字号低于这个值就说明句子太长，改为折行（最多 3 行），而不是继续缩小或横滚
private const val LyricSingleLineMinSp = 20f
private const val LyricMaxLines = 3
// 折行后整块高度上限（占可见高度），保证当前句 + 下一句仍能一起放下
private const val LyricMaxBlockHeightFraction = 0.62f
private const val LyricFitShrinkStep = 0.90f
private const val LyricFitStepCount = 8
private const val NextFontScale = 0.72f
private const val SecondaryFontScale = 0.45f
private const val DefaultSweepDurationMs = 3000L
private val LineGap = 16.dp
private val SweepEdgeFade = 20.dp

// ---------------------------------------------------------------------------
// 逐字/逐词模型与 olbyine AmllWordMotion / LyricSweep 的纯 Kotlin 移植
// ---------------------------------------------------------------------------

private class GlyphModel(
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
    // 折行后的绘制左上角、行内宽度与到基线的距离
    val x: Float,
    val y: Float,
    val width: Float,
    val ascent: Float,
    val isWhitespace: Boolean,
    val layout: TextLayoutResult?
) {
    var token: TokenModel? = null
    var charIndexInGroup: Int = 0
    // 沿折行文本流的累计宽度起点
    var streamStart: Float = 0f
}

private class TokenModel(
    val text: String,
    val beginMs: Long,
    val endMs: Long,
    val glyphs: MutableList<GlyphModel>,
    val contentStartOffset: Int,
    val contentEndOffset: Int,
    val isCjk: Boolean
) {
    var width: Float = 0f
    var emphasisGroup: EmphasisGroupModel? = null
    val durationMs: Long get() = (endMs - beginMs).coerceAtLeast(0L)
}

private class EmphasisTimingModel(
    val amount: Float,
    val blur: Float,
    val durationMs: Double,
    val floatDurationMs: Double,
    val wordDelayMs: Double,
    val spacingMs: Double,
    val anchorCharCount: Int
) {
    fun delayForCharacter(index: Int): Double = wordDelayMs + spacingMs * index
}

private class EmphasisGroupModel(
    val timing: EmphasisTimingModel,
    val count: Int
)

private class EmphasisSampleModel(
    val scale: Float,
    val translateXEm: Float,
    val translateYEm: Float,
    val glowRadiusEm: Float,
    val glowAlpha: Float,
    val floatYEm: Float,
    val radiusFraction: Float
)

private class SweepStep(val start: Double, val end: Double, val from: Float, val to: Float) {
    fun fraction(time: Double): Float =
        ((time - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()
}

private class SweepSample(val distance: Float, val featherOffset: Float)

private class SweepTrack(private val steps: List<SweepStep>) {
    private val opening = steps.first()
    private val closing = steps.last()

    fun sample(timeMs: Long): SweepSample {
        val time = timeMs.toDouble()
        var lo = 0
        var hi = steps.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (steps[mid].end <= time) lo = mid + 1 else hi = mid
        }
        val step = steps.getOrNull(lo)
        val distance = if (step == null) closing.to else {
            step.from + (step.to - step.from) * step.fraction(time)
        }
        val openingProgress = opening.fraction(time)
        val closingProgress = closing.fraction(time)
        return SweepSample(
            distance = distance,
            featherOffset = -1.5f * (1f - openingProgress) + 0.5f * closingProgress
        )
    }
}

private class LyricDrawModel(
    val fullLayout: TextLayoutResult,
    // 折行文本流的总宽度：逐字进度沿这个坐标推进
    val streamWidth: Float,
    val glyphs: List<GlyphModel>,
    val tokens: List<TokenModel>,
    val track: SweepTrack?,
    val featherPx: Float
)

// 按可用宽度折行测量（最多 3 行），再给出每个字形在折行文本流里的几何：
// x/y 含行内居中偏移，streamStart 沿阅读顺序累加，逐字进度与扫光都按这条流推进
private fun buildLyricDrawModel(
    text: String,
    words: List<WordInfo>,
    fallbackDurationMs: Long,
    style: TextStyle,
    measurer: TextMeasurer,
    availableWidthPx: Int
): LyricDrawModel {
    val fullLayout = measurer.measure(
        text = text,
        style = style,
        overflow = TextOverflow.Clip,
        softWrap = true,
        maxLines = LyricMaxLines,
        constraints = Constraints(maxWidth = availableWidthPx.coerceAtLeast(1))
    )
    val lineHeight = (fullLayout.getLineBottom(0) - fullLayout.getLineTop(0)).takeIf { it > 0f }
        ?: (fullLayout.size.height.toFloat() / fullLayout.lineCount.coerceAtLeast(1))

    val glyphs = ArrayList<GlyphModel>()
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    var streamX = 0f
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        val glyphText = text.substring(start, end)
        val isWhitespace = glyphText.isNotEmpty() && glyphText.all {
            Character.isWhitespace(it) || Character.isSpaceChar(it)
        }
        val lineIndex = fullLayout.getLineForOffset(start).coerceIn(0, fullLayout.lineCount - 1)
        val lineLeft = fullLayout.getLineLeft(lineIndex)
        val lineBaseline = fullLayout.getLineBaseline(lineIndex)
        val xInLine = runCatching { fullLayout.getHorizontalPosition(start, true) }
            .getOrElse { fullLayout.getBoundingBox(start).left - lineLeft }
        val x = lineLeft + xInLine
        val endLine = if (end <= text.length) {
            fullLayout.getLineForOffset(end).coerceIn(0, fullLayout.lineCount - 1)
        } else {
            lineIndex
        }
        var width = if (endLine == lineIndex) {
            val nextX = runCatching { lineLeft + fullLayout.getHorizontalPosition(end, true) }
                .getOrElse { x + fullLayout.getBoundingBox(start).width }
            nextX - x
        } else {
            fullLayout.getBoundingBox(start).width
        }
        if (width < 0.01f) {
            width = runCatching { fullLayout.getBoundingBox(start).width }.getOrDefault(0.01f)
        }
        if (width < 0.01f && !isWhitespace) width = 0.01f
        val glyphLayout = if (isWhitespace) {
            null
        } else {
            measurer.measure(
                text = glyphText,
                style = style,
                overflow = TextOverflow.Clip,
                softWrap = false,
                maxLines = 1
            )
        }
        // 折行后每行一个行盒：字形画在该行行盒顶部，基线距离用于强调缩放时钉住基线
        val lineTop = fullLayout.getLineTop(lineIndex)
        val ascent = (lineBaseline - lineTop).coerceAtLeast(0f)
        val glyphHeight = glyphLayout?.size?.height?.toFloat() ?: lineHeight
        val y = lineTop + ((lineHeight - glyphHeight) * 0.5f).coerceAtLeast(0f)
        glyphs += GlyphModel(
            text = glyphText,
            startOffset = start,
            endOffset = end,
            x = x,
            y = y,
            width = width,
            ascent = ascent,
            isWhitespace = isWhitespace,
            layout = glyphLayout
        )
        start = end
        end = iterator.next()
    }
    for (glyph in glyphs) {
        glyph.streamStart = streamX
        streamX += glyph.width
    }

    val tokens = buildTokens(text, glyphs, words, fallbackDurationMs)
    val track = compileSweepTrack(tokens)
    assignEmphasisGroups(tokens, text)

    return LyricDrawModel(
        fullLayout = fullLayout,
        streamWidth = streamX.coerceAtLeast(1f),
        glyphs = glyphs,
        tokens = tokens,
        track = track,
        featherPx = lineHeight * 0.5f
    )
}

private fun buildTokens(
    text: String,
    glyphs: List<GlyphModel>,
    words: List<WordInfo>,
    fallbackDurationMs: Long
): List<TokenModel> {
    val tokens = ArrayList<TokenModel>()
    var searchFrom = 0
    for (word in words) {
        if (word.text.isEmpty()) continue
        val located = locateWord(text, word.text, searchFrom) ?: continue
        val matchStart = located.first
        val matchEnd = matchStart + located.second
        searchFrom = matchEnd
        val chunkGlyphs = glyphs.filter { it.startOffset >= matchStart && it.startOffset < matchEnd }
        if (chunkGlyphs.isEmpty()) continue
        appendChunkTokens(
            chunkGlyphs = chunkGlyphs,
            beginMs = word.startOffsetMs,
            endMs = word.startOffsetMs + word.durationMs.coerceAtLeast(0L),
            out = tokens
        )
    }

    if (tokens.isNotEmpty()) {
        absorbUnassignedGlyphs(glyphs, tokens)
        return tokens
    }

    // 退化推定：没有可用的逐字时间戳时，按整行时长与字符数均分等宽逐字轴
    val nonSpaceGlyphs = glyphs.filter { !it.isWhitespace }
    val sourceGlyphs = if (nonSpaceGlyphs.isNotEmpty()) nonSpaceGlyphs else glyphs
    val duration = fallbackDurationMs.coerceAtLeast(1L)
    val count = sourceGlyphs.size.coerceAtLeast(1)
    val synthetic = ArrayList<TokenModel>(sourceGlyphs.size)
    sourceGlyphs.forEachIndexed { index, glyph ->
        val begin = duration * index / count
        val end = duration * (index + 1) / count
        val token = TokenModel(
            text = glyph.text,
            beginMs = begin,
            endMs = end,
            glyphs = mutableListOf(glyph),
            contentStartOffset = glyph.startOffset,
            contentEndOffset = glyph.endOffset,
            isCjk = isAmllCjk(glyph.text)
        )
        glyph.token = token
        synthetic += token
    }
    absorbUnassignedGlyphs(glyphs, synthetic)
    return synthetic
}

// 定位词文本在整行中的位置；容忍 KRC 对整行做 trim 后的首尾空白差异
private fun locateWord(text: String, word: String, from: Int): Pair<Int, Int>? {
    if (from <= text.length && text.startsWith(word, from)) return from to word.length
    val exactIndex = text.indexOf(word, from)
    if (exactIndex >= 0) return exactIndex to word.length
    val trimmed = word.trim()
    if (trimmed.isNotEmpty()) {
        if (from <= text.length && text.startsWith(trimmed, from)) return from to trimmed.length
        val trimmedIndex = text.indexOf(trimmed, from)
        if (trimmedIndex >= 0) return trimmedIndex to trimmed.length
    }
    return null
}

private fun appendChunkTokens(
    chunkGlyphs: List<GlyphModel>,
    beginMs: Long,
    endMs: Long,
    out: MutableList<TokenModel>
) {
    val sorted = chunkGlyphs.sortedBy { it.startOffset }
    val nonSpaceChars = sorted.filter { !it.isWhitespace }.sumOf { it.text.length }.coerceAtLeast(1)
    val duration = (endMs - beginMs).coerceAtLeast(0L)
    val unit = duration.toDouble() / nonSpaceChars

    // 按空白切成原子段（与 olbyine AMLL token 规则一致）
    val runs = ArrayList<Pair<Boolean, MutableList<GlyphModel>>>()
    for (glyph in sorted) {
        val ws = glyph.isWhitespace
        val last = runs.lastOrNull()
        if (last != null && last.first == ws) {
            last.second.add(glyph)
        } else {
            runs += ws to mutableListOf(glyph)
        }
    }

    var used = 0.0
    for ((isSpace, run) in runs) {
        if (isSpace) continue
        val runText = buildString { run.forEach { append(it.text) } }
        if (isAmllCjk(runText) && run.size > 1) {
            // 多字 CJK 段：按字符等分该段时间，每个字独立成 token
            val share = runText.length.toDouble() / run.size
            for (glyph in run) {
                val tokenBegin = beginMs + (used * unit).roundToLong()
                used += share
                val tokenEnd = beginMs + (used * unit).roundToLong()
                val token = TokenModel(
                    text = glyph.text,
                    beginMs = tokenBegin,
                    endMs = tokenEnd,
                    glyphs = mutableListOf(glyph),
                    contentStartOffset = glyph.startOffset,
                    contentEndOffset = glyph.endOffset,
                    isCjk = isAmllCjk(glyph.text)
                )
                glyph.token = token
                out += token
            }
        } else {
            val tokenBegin = beginMs + (used * unit).roundToLong()
            used += runText.length
            val tokenEnd = beginMs + (used * unit).roundToLong()
            val token = TokenModel(
                text = runText,
                beginMs = tokenBegin,
                endMs = tokenEnd,
                glyphs = run.toMutableList(),
                contentStartOffset = run.first().startOffset,
                contentEndOffset = run.last().endOffset,
                isCjk = isAmllCjk(runText)
            )
            for (glyph in run) glyph.token = token
            out += token
        }
    }
}

// 空白与未带时间戳的标点吸附到相邻 token（优先前一个），保证扫光宽度连续不断档
private fun absorbUnassignedGlyphs(glyphs: List<GlyphModel>, tokens: List<TokenModel>) {
    val unassigned = glyphs.filter { it.token == null }
    if (unassigned.isNotEmpty()) {
        for (glyph in unassigned) {
            val prev = tokens.lastOrNull { it.contentStartOffset < glyph.startOffset }
            val next = tokens.firstOrNull { it.contentStartOffset > glyph.startOffset }
            val target = prev ?: next ?: tokens.firstOrNull() ?: continue
            target.glyphs.add(glyph)
            glyph.token = target
        }
    }
    for (token in tokens) {
        token.glyphs.sortBy { it.startOffset }
        token.width = token.glyphs.sumOf { it.width.toDouble() }.toFloat()
    }
}

private fun compileSweepTrack(tokens: List<TokenModel>): SweepTrack? {
    if (tokens.isEmpty()) return null
    val steps = ArrayList<SweepStep>()
    var sourceTime = tokens.first().beginMs.toDouble()
    var cursorTime = sourceTime
    var cursor = 0f
    var pendingWidth = 0f

    fun advance(start: Double, end: Double, width: Float) {
        val next = cursor + width + pendingWidth
        steps += SweepStep(start, end, cursor, next)
        cursor = next
        pendingWidth = 0f
    }

    fun finishPendingWidth() {
        if (steps.isEmpty()) return
        val last = steps.last()
        cursor += pendingWidth
        steps[steps.lastIndex] = SweepStep(last.start, last.end, last.from, cursor)
        pendingWidth = 0f
    }

    for (token in tokens) {
        if (token.width <= 0f) continue
        val duration = token.durationMs.toDouble()
        if (duration == 0.0) {
            pendingWidth += token.width
            continue
        }
        // gap 保持上一位置：只在下一个词真正开始时推进时间游标
        cursorTime += (token.beginMs - sourceTime).coerceAtLeast(0.0)
        val nextTime = cursorTime + duration
        advance(cursorTime, nextTime, token.width)
        cursorTime = nextTime
        sourceTime = token.endMs.toDouble()
    }
    if (steps.isEmpty()) {
        if (pendingWidth <= 0f) return null
        steps += SweepStep(cursorTime, cursorTime + 1.0, 0f, pendingWidth)
    } else if (pendingWidth > 0f) {
        finishPendingWidth()
    }
    return SweepTrack(steps)
}

private fun assignEmphasisGroups(tokens: List<TokenModel>, text: String) {
    if (tokens.isEmpty()) return
    val lastWordText = tokens.lastOrNull { it.text.isNotBlank() }?.text ?: ""
    fun hasSpaceBetween(left: TokenModel, right: TokenModel): Boolean {
        val from = left.contentEndOffset.coerceAtMost(text.length)
        val to = right.contentStartOffset.coerceAtLeast(from).coerceAtMost(text.length)
        if (to <= from) return false
        for (i in from until to) {
            val c = text[i]
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) return true
        }
        return false
    }
    fun wordEnd(first: Int): Int {
        if (tokens[first].isCjk) return first
        var last = first
        while (last + 1 < tokens.size) {
            val next = tokens[last + 1]
            if (next.isCjk) break
            if (hasSpaceBetween(tokens[last], next)) break
            last++
        }
        return last
    }

    var index = 0
    while (index < tokens.size) {
        val first = index
        val last = wordEnd(first)
        index = last + 1
        if (tokens[first].text.isBlank()) continue
        val groupText = buildString {
            for (i in first..last) append(tokens[i].text.trim())
        }
        if (groupText.isEmpty()) continue
        val start = (first..last).minOf { tokens[it].beginMs }
        val end = (first..last).maxOf { tokens[it].endMs }
        val emphasized = (first..last).any { i ->
            val token = tokens[i]
            shouldEmphasize(token.text, token.durationMs)
        } || (!isAmllCjk(groupText) && shouldEmphasize(groupText, end - start))
        if (!emphasized) continue
        val count = (first..last).sumOf { i ->
            tokens[i].glyphs.count { !it.isWhitespace }
        }.coerceAtLeast(1)
        val timing = emphasisTiming(
            wordStartMs = start,
            wordEndMs = end,
            lineStartMs = 0L,
            characterCount = count,
            rubyCharCount = 0,
            lastWord = lastWordText.isNotEmpty() && groupText.contains(lastWordText)
        )
        val group = EmphasisGroupModel(timing, count)
        var charCursor = 0
        for (i in first..last) {
            val token = tokens[i]
            token.emphasisGroup = group
            for (glyph in token.glyphs) {
                if (glyph.isWhitespace) continue
                glyph.charIndexInGroup = charCursor
                charCursor++
            }
        }
    }
}

private fun isAmllCjk(text: String): Boolean {
    if (text.isEmpty()) return false
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        if (!isAmllCjkCodePoint(codePoint)) return false
        index += Character.charCount(codePoint)
    }
    return true
}

private fun isAmllCjkCodePoint(codePoint: Int): Boolean =
    Character.isIdeographic(codePoint) || codePoint in 0x0800..0x9FFC

private fun shouldEmphasize(text: String, durationMs: Long): Boolean {
    if (text.isEmpty()) return false
    if (isAmllCjk(text)) return durationMs >= 1_000L
    val trimmedLength = text.trim().length
    return durationMs >= 1_000L && trimmedLength in 2..7
}

private fun emphasisTiming(
    wordStartMs: Long,
    wordEndMs: Long,
    lineStartMs: Long,
    characterCount: Int,
    rubyCharCount: Int,
    lastWord: Boolean
): EmphasisTimingModel {
    val delayMs = (wordStartMs - lineStartMs).coerceAtLeast(0L).toDouble()
    var durationMs = max(1_000L, wordEndMs - wordStartMs).toDouble()
    val anchorCount = if (rubyCharCount > 0) rubyCharCount else max(1, characterCount)

    var amount = durationMs / 2_000.0
    amount = if (amount > 1.0) sqrt(amount) else amount.pow(3.0)
    var blur = durationMs / 3_000.0
    blur = if (blur > 1.0) sqrt(blur) else blur.pow(3.0)
    amount *= .6
    blur *= .5

    if (lastWord) {
        amount *= 1.6
        blur *= 1.5
        durationMs *= 1.2
    }
    amount = min(1.2, amount)
    blur = min(.8, blur)

    return EmphasisTimingModel(
        amount = amount.toFloat(),
        blur = blur.toFloat(),
        durationMs = durationMs,
        floatDurationMs = durationMs * 1.4,
        wordDelayMs = delayMs,
        spacingMs = durationMs / 2.5 / anchorCount,
        anchorCharCount = anchorCount
    )
}

private fun emphasisSample(
    lineElapsedMs: Double,
    timing: EmphasisTimingModel,
    characterIndex: Int,
    totalCharacters: Int
): EmphasisSampleModel {
    val wordElapsed = (lineElapsedMs - timing.delayForCharacter(characterIndex)).coerceAtLeast(0.0)
    val progress = (wordElapsed / timing.durationMs).coerceIn(0.0, 1.0)
    val frame = progress * AMLL_FRAME_QUANTITY
    val lower = frame.toInt()
    val upper = min(lower + 1, AMLL_FRAME_QUANTITY)
    val fraction = frame - lower
    val eased = lerpDouble(glowFrames[lower], glowFrames[upper], fraction)
    fun scaleAt(index: Int): Double =
        round((1.0 + glowFrames[index] * .1 * timing.amount) * 10_000.0) / 10_000.0

    val floatFrame = (wordElapsed / timing.floatDurationMs).coerceIn(0.0, 1.0) * AMLL_FRAME_QUANTITY
    val floatLower = floatFrame.toInt()
    val floatUpper = min(floatLower + 1, AMLL_FRAME_QUANTITY)
    val up = lerpDouble(floatFrames[floatLower], floatFrames[floatUpper], floatFrame - floatLower)

    val maxGlowRadiusEm = min(.3, timing.blur * .3)
    val radiusFraction = min(frame, 1.0)
    return EmphasisSampleModel(
        scale = lerpDouble(scaleAt(lower), scaleAt(upper), fraction).toFloat(),
        translateXEm = (-eased * .03 * timing.amount * (totalCharacters / 2.0 - characterIndex)).toFloat(),
        translateYEm = (-eased * .025 * timing.amount).toFloat(),
        glowRadiusEm = (maxGlowRadiusEm * radiusFraction).toFloat(),
        glowAlpha = (eased * timing.blur).toFloat(),
        floatYEm = up.toFloat(),
        radiusFraction = radiusFraction.toFloat()
    )
}

// 普通上浮：词开始后至少 1s 内 easeOut 上浮到 -0.05em 并保持（olbyine 原样）
private fun normalFloatYEm(
    sampleTimeMs: Double,
    wordStartMs: Double,
    wordDurationMs: Double
): Float {
    val durationMs = max(1_000.0, wordDurationMs)
    val progress = ((sampleTimeMs - wordStartMs) / durationMs).coerceIn(0.0, 1.0)
    return -NormalFloatAmplitude * lineEaseOut(progress.toFloat())
}

private fun lineEaseOut(progress: Float): Float =
    cubicBezier(progress.coerceIn(0f, 1f), 0f, 0f, .58f, 1f)

private fun cubicBezier(progress: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val x = progress.toDouble()
    if (!(x > 0.0 && x < 1.0)) return x.coerceIn(0.0, 1.0).toFloat()
    if (x1 == y1 && x2 == y2) return x.toFloat()
    val a = (3.0 * x1 - 3.0 * x2 + 1.0) / 2.0
    val b = x2 - 2.0 * x1
    val c = x1.toDouble()
    val t = solveBezierParameter(x, a, b, c)
    val ay = 3.0 * y1 - 3.0 * y2 + 1.0
    val by = 3.0 * (y2 - 2.0 * y1)
    val cy = 3.0 * y1
    return (((ay * t + by) * t + cy) * t).toFloat()
}

private fun solveBezierParameter(x: Double, a: Double, b: Double, c: Double): Double {
    val j = 1.0 / max(c, sqrt(x))
    val k = x * j
    val l = k * j
    val s = c * j
    val q = b * l
    val m = s * s + q
    val h = -s * (s * s + 1.5 * q) - a * k * l
    val discriminant = h * h - m * m * m
    val v: Double
    if (m == 0.0 || discriminant > 1e-12 * h * h) {
        val root = sqrt(max(0.0, discriminant))
        val cubeRoot = -Math.cbrt(if (h < 0.0) h - root else h + root)
        v = if (abs(cubeRoot) < 1e-15) 0.0 else cubeRoot + m / cubeRoot
    } else {
        val r = sqrt(m)
        val cosine = (-h / (m * r)).coerceIn(-1.0, 1.0)
        v = 2.0 * r * cos(acos(cosine) / 3.0)
    }
    return min(1.0, k / (v + s))
}

private fun lerpDouble(from: Double, to: Double, fraction: Double): Double =
    from + (to - from) * fraction

private fun emphasisEasing(x: Double): Double {
    val bounded = x.coerceIn(0.0, 1.0)
    return if (bounded < .5) {
        cubicBezier((bounded / .5).toFloat(), .2f, .4f, .58f, 1f).toDouble()
    } else {
        1.0 - cubicBezier(((bounded - .5) / .5).toFloat(), .3f, 0f, .58f, 1f)
    }
}

private const val AMLL_FRAME_QUANTITY = 32
private const val NormalFloatAmplitude = 0.05f
private val glowFrames = DoubleArray(AMLL_FRAME_QUANTITY + 1) {
    emphasisEasing(it / AMLL_FRAME_QUANTITY.toDouble())
}
private val floatFrames = DoubleArray(AMLL_FRAME_QUANTITY + 1) {
    val x = it / AMLL_FRAME_QUANTITY.toDouble()
    -(.05 * sin(x * Math.PI) + .05 * x)
}
