package com.lin0721.linmusic.feature.player.ui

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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlin.math.ceil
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
// 每行单行不折行：先按可用宽度缩字号（下限 20sp），仍超宽时该行在可用宽度内横向缓滚（滚到行尾停在行尾，换句回起点）。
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
    // 过渡期稳定目标盒高：形态过渡时传入目标端点盒高，布局度量与预览译文适配不随中间盒高逐帧重算
    stableBoxHeight: Dp? = null,
    // 唱片架迷你歌词 ↔ 纯歌词大字共享同一元素时，下一句透明度随 morph 连续过渡
    nextLineAlphaMorphProvider: (() -> Float)? = null,
    // 唱片架迷你歌词：同一个 Stage 缩放绘制时置 1，整句单次绘制（无逐字流光/逐词强调/辉光/上浮），
    // 随形态进度连续过渡到 0（沉浸态保留逐字）。绘制期读取，不逐帧重组
    plainLineProvider: (() -> Float)? = null,
    // 单行不折行；wrapLines/charsPerLine 仅为调用兼容保留，超长句在行内横向缓滚
    wrapLines: Int = 6,
    charsPerLine: Int = 0,
    // 全屏沉浸有翻译时，预览句译文仅在能完整显示时展示
    previewSecondaryEnabled: Boolean = false,
    // 唱片架迷你歌词固定字号：不参与宽度/高度自适应，避免随歌词长短时大时小
    fixedMainFontSp: Float? = null,
    // 下一句预览字号（由调用方按下一句自身文本与可用宽度独立计算，再随形态进度插值）
    fixedNextFontSp: Float? = null,
    // 唱片架迷你歌词整句静态绘制，无需 60fps 逐字帧循环；仅沉浸态/过渡期开启
    sweepFrameLoop: Boolean = true,
    // 译/音译辅助行随形态进度显现：唱片架隐藏（行高与透明度同步为 0），沉浸完整显示。
    // 用连续参数缩放行高，避免在过渡起止点增减子节点导致行位置跳变
    secondaryReveal: Float = 1f,
    // 队列页里点击进入沉浸由页面按文字排版矩形单独铺命中区，Stage 自身不挂点击，
    // 避免全屏覆盖层的内部行拦截下层命中区（侧边停靠层曾因此完全进不了沉浸歌词）
    lyricClickEnabled: Boolean = true,
    // 超宽行横向缓滚：仅全屏沉浸与唱片架迷你歌词启用；侧边停靠沉浸保持旧版自适应排版不启用
    marqueeEnabled: Boolean = true
) {
    val motion = LocalUiMotion.current
    val motionEnabled = motion.enabled
    val fontScale = lyricsStyle?.fontScale ?: 1f
    val ink = sungColor ?: MelodiaColors.TextPrimary
    val lyricsFont = LocalMelodiaFonts.current.lyrics
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val density = LocalDensity.current

    // 以当前实际可见宽高为唯一来源动态定字号：宽度变化（停靠/全屏、分屏、封面占位变化）当帧重算
    BoxWithConstraints(
        modifier = modifier.then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        val currentText = lyrics.getOrNull(currentIndex)?.text?.ifBlank { "♪" } ?: ""
        // 按可用宽度单行自适应字号（下限 20sp），不折行；唱片架迷你歌词固定字号
        // 参与定字号的宽度必须是沉浸排版实际可用宽度：
        // 传入 panelWidth（已扣左右安全边距的内容宽）时以它为准，避免形态过渡/平移期间随临时盒宽逐帧重算；
        // 未传入时回落到当前盒宽并扣掉 horizontalPadding
        val metricsVisibleWidth = if (panelWidth != null) {
            panelWidth + horizontalPadding * 2
        } else {
            maxWidth
        }
        val layoutVisibleHeight = stableBoxHeight ?: maxHeight
        val layoutMetrics = rememberLyricLayoutMetrics(
            text = currentText,
            visibleWidth = metricsVisibleWidth,
            visibleHeight = layoutVisibleHeight,
            horizontalPadding = horizontalPadding,
            density = density,
            measurer = measurer,
            lyricsFont = lyricsFont,
            fontSizeSetting = fontSize,
            fontScale = fontScale,
            maxLines = 1,
            charsPerLine = 0,
            fixedMainFontSp = fixedMainFontSp
        )
        val layoutWidthPx = layoutMetrics.wrapWidthPx
        val mainFontSize = layoutMetrics.fontSizeSp
        // 行间距统一随字号等比（同一公式两种形态共用），过渡中随字号连续变化，不再有固定下限造成跳变
        val lineGap = lyricLineGapDp(mainFontSize, density)
        // 沉浸态固定比例：当前句字号为下一句的 1.8 倍；未提供时按同一比例回退
        val nextFontSize = fixedNextFontSp ?: immersiveLyricNextFontSp(mainFontSize)
        val secondaryFontSize = mainFontSize * SecondaryFontScale
        val mainStyle = remember(mainFontSize, lyricsFont) {
            TextStyle(
                fontSize = mainFontSize.sp,
                lineHeight = (mainFontSize * 1.32f).sp,
                // 对齐 olbyine-music LyricKt 的行重：当前句 700，背景句 500
                fontWeight = FontWeight.Bold,
                fontFamily = lyricsFont
            )
        }
        val secondaryStyle = remember(secondaryFontSize, lyricsFont) {
            TextStyle(
                fontSize = secondaryFontSize.sp,
                lineHeight = (secondaryFontSize * 1.35f).sp,
                fontFamily = lyricsFont
            )
        }
        val nextStyle = remember(nextFontSize, lyricsFont) {
            TextStyle(
                fontSize = nextFontSize.sp,
                lineHeight = (nextFontSize * 1.32f).sp,
                fontFamily = lyricsFont,
                fontWeight = FontWeight.Medium
            )
        }
        val previewSecondaryStyle = remember(nextFontSize, lyricsFont) {
            val previewSecondaryFontSize = nextFontSize * SecondaryFontScale
            TextStyle(
                fontSize = previewSecondaryFontSize.sp,
                lineHeight = (previewSecondaryFontSize * 1.35f).sp,
                fontFamily = lyricsFont
            )
        }
        val emPx = remember(mainFontSize, density) { with(density) { mainFontSize.sp.toPx() } }
        val secondaryRevealFraction = secondaryReveal.coerceIn(0f, 1f)
        val secondaryGapPx = with(density) { 6.dp.roundToPx() }
        val lineGapPx = with(density) { lineGap.roundToPx() }
        // 换句位移按「当前句 + 辅助行 + 行距 + 下一句」整块真实高度计算，
        // 不再只量当前句行高导致旧块尾部（下一句）留在原位压住新块
        val blockHeightOf: (String?) -> Int = { raw ->
            lyricBlockHeightPx(
                text = raw?.ifBlank { "♪" },
                style = mainStyle,
                layoutWidthPx = layoutWidthPx,
                maxLines = 1,
                measurer = measurer
            )
        }
        val fullBlockHeightOf: (Int?) -> Int = { shown ->
            if (shown == null) {
                1
            } else {
                val cur = lyrics.getOrNull(shown)
                val nxt = if (shown < 0) lyrics.firstOrNull() else lyrics.getOrNull(shown + 1)
                // 当前句缺失或空白时由动态省略号占位，同样按一行主歌词高度参与行程计算
                val currentDots = resolveLyricEllipsisState(lyrics, shown) == LyricEllipsisState.Dynamic
                var h = if (!currentDots && cur != null) {
                    blockHeightOf(cur.text)
                } else {
                    blockHeightOf(null)
                }
                if (cur != null && secondaryRevealFraction > 0f) {
                    val secondary = secondaryText(cur, secondaryMode)
                    if (secondary != null) {
                        val secondaryHeight = secondaryGapPx + lyricBlockHeightPx(
                            text = secondary,
                            style = secondaryStyle,
                            layoutWidthPx = layoutWidthPx,
                            maxLines = 2,
                            measurer = measurer
                        )
                        h += (secondaryHeight * secondaryRevealFraction).roundToInt().coerceAtLeast(0)
                    }
                }
                if (nxt != null) {
                    h += lineGapPx
                    h += lyricBlockHeightPx(
                        text = nxt.text.ifBlank { "♪" },
                        style = nextStyle,
                        layoutWidthPx = layoutWidthPx,
                        maxLines = 1,
                        measurer = measurer
                    )
                }
                h.coerceAtLeast(1)
            }
        }
        if (lyrics.isEmpty()) {
            // 无歌词（含加载中）与空白行统一使用动态省略号占位
            val lineHeightDp = with(density) { (mainFontSize * 1.32f).sp.toDp() }
            LyricDynamicEllipsis(
                color = highlightColor.copy(alpha = highlightColor.alpha * LyricEllipsisAlpha),
                isPlaying = isPlaying,
                height = lineHeightDp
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
                    // 入场/退场按整块真实高度（含副行、行距、下一句）计算共享行程：
                    // 两块中心同速反向移动且行程 = (旧高 + 新高) / 2，任意进度下旧块底边都不越过新块顶边
                    val enterHeight = fullBlockHeightOf(targetState)
                    val exitHeight = fullBlockHeightOf(initialState)
                    val travel = lyricSwitchTravelPx(exitHeight, enterHeight)
                    motion.transform(
                        (
                            slideInVertically(animationSpec = slideSpec) {
                                if (forward) travel else -travel
                            } + scaleIn(animationSpec = scaleSpec, initialScale = LineInactiveScale)
                            ).togetherWith(
                            slideOutVertically(animationSpec = slideSpec) {
                                if (forward) -travel else travel
                            } + scaleOut(animationSpec = scaleSpec, targetScale = LineInactiveScale)
                        )
                    )
                },
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().clipToBounds(),
                label = "full_screen_two_line"
            ) { shown ->
                val current = lyrics.getOrNull(shown)
                val next = if (shown < 0) lyrics.firstOrNull() else lyrics.getOrNull(shown + 1)
                val isCurrentSlot = shown == currentIndex
                val lineDurationMs = current?.let {
                    lyricPlayDurationMs(it, lyrics.getOrNull(shown + 1))
                } ?: 0L
                val nextTextWidthPx = remember(next?.text, nextStyle, measurer, density) {
                    val raw = next?.text
                    if (raw.isNullOrBlank()) {
                        0f
                    } else {
                        measurer.measure(
                            text = raw,
                            style = nextStyle.copy(letterSpacing = 0.sp),
                            overflow = TextOverflow.Clip,
                            softWrap = false,
                            maxLines = 1
                        ).size.width.toFloat().coerceAtLeast(1f)
                    }
                }
                // 全屏沉浸预览句译文：只有能完整显示（不超过两行且整块内容不超出歌词盒高度）才显示该译文行
                val previewSecondaryText = if (
                    previewSecondaryEnabled && isCurrentSlot && secondaryRevealFraction > 0f && next != null
                ) {
                    secondaryText(next, secondaryMode)
                } else {
                    null
                }
                val previewSecondaryHeightPx = remember(
                    previewSecondaryText,
                    previewSecondaryStyle,
                    current?.text,
                    next?.text,
                    layoutWidthPx,
                    layoutVisibleHeight,
                    density,
                    measurer
                ) {
                    if (previewSecondaryText.isNullOrBlank()) {
                        0
                    } else {
                        val layout = measurer.measure(
                            text = previewSecondaryText,
                            style = previewSecondaryStyle,
                            overflow = TextOverflow.Clip,
                            softWrap = true,
                            maxLines = 3,
                            constraints = Constraints(
                                maxWidth = layoutWidthPx.toInt().coerceAtLeast(1)
                            )
                        )
                        val fitsLines = layout.lineCount <= 2
                        val extraGapPx = secondaryGapPx
                        val currentMainPx = lyricBlockHeightPx(
                            text = current?.text?.ifBlank { "♪" } ?: "♪",
                            style = mainStyle,
                            layoutWidthPx = layoutWidthPx,
                            maxLines = 1,
                            measurer = measurer
                        )
                        val currentSecondaryPx = if (current != null) {
                            secondaryText(current, secondaryMode)?.let { text ->
                                extraGapPx + lyricBlockHeightPx(
                                    text = text,
                                    style = secondaryStyle,
                                    layoutWidthPx = layoutWidthPx,
                                    maxLines = 2,
                                    measurer = measurer
                                )
                            } ?: 0
                        } else {
                            0
                        }
                        val nextMainPx = if (next != null) {
                            lineGapPx + lyricBlockHeightPx(
                                text = next.text.ifBlank { "♪" },
                                style = nextStyle,
                                layoutWidthPx = layoutWidthPx,
                                maxLines = 1,
                                measurer = measurer
                            )
                        } else {
                            0
                        }
                        val boxHeightPx = with(density) { layoutVisibleHeight.toPx() }
                        val totalHeightPx = currentMainPx + currentSecondaryPx + nextMainPx +
                            extraGapPx + layout.size.height
                        if (fitsLines && totalHeightPx <= boxHeightPx + 0.5f) layout.size.height else 0
                    }
                }
                val positionState = rememberUpdatedState(currentPositionProvider)

                // 墨色 300ms 进入 / 450ms 退出；句透明度 400ms；全部用 Animatable 在绘制层读取，不逐帧重组
                val inkAlphaAnim = remember(shown, current?.timeMs, current?.text) {
                    Animatable(if (motionEnabled && isCurrentSlot) 0f else 1f)
                }
                // 当前句始终完全不透明（不透明优先级最高）；退场旧句在滚动同一时间窗内淡出到 0
                val wrapperAlpha = remember(shown, current?.timeMs, current?.text) {
                    Animatable(1f)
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
                        !motionEnabled -> wrapperAlpha.snapTo(if (isCurrentSlot) 1f else 0f)
                        isCurrentSlot -> wrapperAlpha.snapTo(1f)
                        else -> wrapperAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(LineWrapperMs, easing = RowEase)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isCurrentSlot) 1f else 0f)
                        .padding(horizontal = horizontalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = wrapperAlpha.value },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val currentDots =
                            resolveLyricEllipsisState(lyrics, shown) == LyricEllipsisState.Dynamic
                        if (!currentDots && current != null) {
                            SweepLyricLine(
                                line = current,
                                lineDurationMs = lineDurationMs,
                                measurer = measurer,
                                style = mainStyle,
                                ink = ink,
                                emPx = emPx,
                                motionEnabled = motionEnabled,
                                sweepFrameLoopActive = shouldRunLyricSweepFrameLoop(
                                    isCurrentSlot = isCurrentSlot,
                                    isPlaying = isPlaying,
                                    motionEnabled = motionEnabled,
                                    sweepFrameLoop = sweepFrameLoop
                                ),
                                positionProvider = { positionState.value() },
                                inkAlpha = { inkAlphaAnim.value },
                                layoutWidthPx = layoutWidthPx,
                                maxLines = 1,
                                maxCharsPerLine = 0,
                                plainProvider = plainLineProvider,
                                marqueeEnabled = marqueeEnabled,
                                modifier = if (lyricClickEnabled) {
                                    Modifier.pressable(MelodiaPress.None) { onLyricClick(current) }
                                } else {
                                    Modifier
                                }
                            )
                        } else {
                            // 前奏/间奏/空白行：当前句位置用动态省略号占位，与歌词共用同一中心轴与行高
                            val mainLineHeight = with(density) { (mainFontSize * 1.32f).sp.toDp() }
                            LyricDynamicEllipsis(
                                color = ink.copy(alpha = ink.alpha * LyricEllipsisAlpha),
                                isPlaying = isPlaying,
                                height = mainLineHeight,
                                modifier = Modifier.graphicsLayer { alpha = inkAlphaAnim.value }
                            )
                        }
                        // 译/音译辅助行随形态进度连续显现（唱片架进度为 0 时不占行高也不显示）
                        if (current != null) {
                            val secondary = secondaryText(current, secondaryMode)
                            if (secondary != null) {
                                Spacer(modifier = Modifier.height(6.dp * secondaryRevealFraction))
                                val secondaryInk = secondaryColor(
                                    isRoma = secondaryMode == "roma",
                                    translationColor = translationColor,
                                    romanizationColor = romanizationColor,
                                    ink = ink
                                )
                                Text(
                                    text = secondary,
                                    fontSize = secondaryFontSize.sp,
                                    lineHeight = (secondaryFontSize * 1.35f).sp,
                                    fontFamily = lyricsFont,
                                    color = secondaryInk.copy(
                                        alpha = secondaryInk.alpha * secondaryRevealFraction
                                    ),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .layout { measurable, constraints ->
                                            val placeable = measurable.measure(constraints)
                                            val scaledHeight = (placeable.height * secondaryRevealFraction)
                                                .roundToInt()
                                                .coerceAtLeast(0)
                                            layout(placeable.width, scaledHeight) {
                                                placeable.placeRelative(0, 0)
                                            }
                                        }
                                        .then(
                                            if (lyricClickEnabled) {
                                                Modifier.pressable(MelodiaPress.None) { onLyricClick(current) }
                                            } else {
                                                Modifier
                                            }
                                        )
                                )
                            }
                        }
                    }
                    if (next != null) {
                        Spacer(modifier = Modifier.height(lineGap))
                        // 旧句退出动画期间下一句已由新块接管，这里保留占位但隐藏，避免同句重叠
                        if (lyricTextNeedsEllipsis(next.text)) {
                            val nextLineHeight = with(density) { (nextFontSize * 1.32f).sp.toDp() }
                            LyricDynamicEllipsis(
                                color = if (nextLineAlphaMorphProvider == null) {
                                    ink.copy(alpha = ink.alpha * (if (isCurrentSlot) InactiveLineAlpha else 0f))
                                } else {
                                    ink.copy(alpha = ink.alpha * LyricEllipsisAlpha)
                                },
                                isPlaying = isPlaying,
                                height = nextLineHeight,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = LineInactiveScale
                                    scaleY = LineInactiveScale
                                    if (nextLineAlphaMorphProvider != null) {
                                        val p = nextLineAlphaMorphProvider().coerceIn(0f, 1f)
                                        alpha = if (isCurrentSlot) {
                                            0.55f + (InactiveLineAlpha - 0.55f) * p
                                        } else {
                                            0f
                                        }
                                    }
                                }
                            )
                        } else {
                            SingleLineLyricText(
                                text = next.text,
                                style = nextStyle,
                                color = if (nextLineAlphaMorphProvider == null) {
                                    ink.copy(alpha = ink.alpha * (if (isCurrentSlot) InactiveLineAlpha else 0f))
                                } else {
                                    ink
                                },
                                textWidthPx = nextTextWidthPx,
                                motionEnabled = motionEnabled,
                                marqueeEnabled = marqueeEnabled,
                                resetKey = next.timeMs,
                                modifier = Modifier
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
                                    .then(
                                        if (lyricClickEnabled) {
                                            Modifier.pressable(MelodiaPress.None) { onLyricClick(next) }
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        }
                        if (previewSecondaryText != null && previewSecondaryHeightPx > 0) {
                            Spacer(modifier = Modifier.height(6.dp))
                            val previewSecondaryInk = secondaryColor(
                                isRoma = secondaryMode == "roma",
                                translationColor = translationColor,
                                romanizationColor = romanizationColor,
                                ink = ink
                            )
                            Text(
                                text = previewSecondaryText,
                                style = previewSecondaryStyle,
                                color = previewSecondaryInk.copy(
                                    alpha = previewSecondaryInk.alpha * secondaryRevealFraction
                                ),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = if (isCurrentSlot) 1f else 0f }
                            )
                        }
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
    sweepFrameLoopActive: Boolean,
    positionProvider: () -> Long,
    inkAlpha: () -> Float,
    layoutWidthPx: Float,
    maxLines: Int,
    maxCharsPerLine: Int,
    plainProvider: (() -> Float)?,
    marqueeEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val text = line.text.ifBlank { "♪" }
    val fallbackDurationMs = lineDurationMs.takeIf { it > 0L } ?: DefaultSweepDurationMs
    val model = remember(
        text,
        line.words,
        fallbackDurationMs,
        style,
        measurer,
        layoutWidthPx,
        maxLines
    ) {
        buildLyricDrawModel(
            text = text,
            words = line.words,
            fallbackDurationMs = fallbackDurationMs,
            style = style,
            measurer = measurer,
            layoutWidthPx = layoutWidthPx,
            maxLines = maxLines,
            maxCharsPerLine = maxCharsPerLine
        )
    }
    val height = with(LocalDensity.current) { model.blockHeight.toDp() }
    // 逐帧绘制复用采样结果与行偏移数组，避免每帧为每个字形分配临时对象（数值与分配版完全一致）
    val lineLeftBuffer = remember(model) { FloatArray(model.lineCount) }
    val sweepSample = remember(model) { SweepSample() }
    val emphasisFrame = remember(model) { EmphasisSampleModel() }
    // 强调字光晕整组预渲染：每个强调字把 15 次叠加 drawText 记录进一个离屏图层（按模型缓存），
    // 动画期只对该层做透明度/缩放/位移。图层内按各自权重叠加、再整层乘公共 alpha，
    // 预乘合成下公共系数可提出——重叠区域浓度与逐份直接绘制完全一致
    val haloLayers = remember(model) { HashMap<Int, HaloGlyphLayer>() }
    // 离屏图层经 GraphicsContext 工厂创建；模型变化时释放旧图层，避免 GraphicsContext 累积持有
    val graphicsContext = LocalGraphicsContext.current
    DisposableEffect(model) {
        onDispose {
            for (entry in haloLayers.values) {
                graphicsContext.releaseGraphicsLayer(entry.layer)
            }
            haloLayers.clear()
        }
    }
    val frameTick = remember(model) { mutableLongStateOf(0L) }
    val latestPositionProvider = rememberUpdatedState(positionProvider)
    val resumed = rememberLifecycleResumed()
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().height(height)
    ) {
        val containerWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val lineOverflowPx = ((model.lineWidths.maxOrNull() ?: 0f) - containerWidthPx)
            .coerceAtLeast(0f)
        // 帧循环按需：纯 LRC（无逐字时间轴）且无横滚时不需要逐帧刷新；
        // 有逐字时间轴时结束点取「末 token 结束 + 尾段强调/上浮」与横滚终点的较大值
        val marqueeSpeedPx = with(LocalDensity.current) { LyricMarqueeSpeed.toPx() }
        val loopEndElapsedMs = remember(model, lineOverflowPx, marqueeEnabled, motionEnabled, marqueeSpeedPx) {
            val sweepEndMs = model.frameLoopEndElapsedMs()
            val marqueeEndMs = if (marqueeEnabled && motionEnabled) {
                lyricMarqueeEndElapsedMs(lineOverflowPx, marqueeSpeedPx)
            } else {
                0L
            }
            maxOf(sweepEndMs, marqueeEndMs)
        }
        LaunchedEffect(
            model,
            line.timeMs,
            sweepFrameLoopActive,
            motionEnabled,
            resumed,
            loopEndElapsedMs
        ) {
            if (!sweepFrameLoopActive || !motionEnabled || !resumed || loopEndElapsedMs <= 0L) {
                return@LaunchedEffect
            }
            while (true) {
                val finished = withFrameNanos { frameNanos ->
                    frameTick.longValue = frameNanos
                    latestPositionProvider.value() - line.timeMs >= loopEndElapsedMs
                }
                if (finished) break
            }
        }
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                // 仅超宽行裁剪横向到可用宽度，纵向留出强调字上浮/辉光空间；未超宽行保持基线不裁剪
                .drawWithContent {
                    if (lineOverflowPx > 0.5f) {
                        clipRect(
                            left = 0f,
                            top = -size.height,
                            right = size.width,
                            bottom = size.height * 2f
                        ) {
                            this@drawWithContent.drawContent()
                        }
                    } else {
                        this@drawWithContent.drawContent()
                    }
                }
                .drawBehind {
                    // 每帧刷新只读心跳，保证绘制阶段按刷新率重算逐字进度，不触发重组
                    @Suppress("UNUSED_VARIABLE")
                    val tickRead = frameTick.longValue
                    val plainness = (plainProvider?.invoke() ?: 0f).coerceIn(0f, 1f)
                    val k = inkAlpha().coerceIn(0f, 1f)
                    val positionMs = positionProvider()
                    val elapsedMs = (positionMs - line.timeMs).toDouble()
                    // 逐字采样提前到横滚位移之前：横滚与高亮扫光共用同一次采样结果，
                    // 不引入逐帧测量，采样只是对预建时间轴步的二分查找
                    val feather = model.featherPx
                    val halfFeather = feather * 0.5f
                    val hasSample = motionEnabled &&
                        model.track?.sampleInto(elapsedMs.toLong(), sweepSample) == true
                    val center = when {
                        !motionEnabled -> model.flowWidth + feather
                        hasSample -> sweepSample.distance + sweepSample.featherOffset * feather
                        else -> model.flowWidth + feather
                    }
                    // 横向缓滚跟随当前句播放进度：播放推进时移动，暂停/关闭动效时停住
                    val marqueeElapsedMs = lyricMarqueeElapsedMs(
                        positionMs = positionMs,
                        lineStartMs = line.timeMs,
                        motionEnabled = motionEnabled,
                        marqueeEnabled = marqueeEnabled
                    )
                    val lineLeft = lineLeftBuffer
                    for (index in 0 until model.lineCount) {
                        val lineWidth = model.lineWidths[index]
                        val overflow = lineWidth - size.width
                        lineLeft[index] = if (overflow > 0.5f) {
                            if (marqueeEnabled) {
                                if (hasSample) {
                                    // 逐字歌词：按当前唱到的字推导平移，保证正在高亮的字始终留在可视区内，
                                    // 不再用独立的匀速时间推进（避免高亮已到后面、文字还没滚到位）
                                    -lyricWordMarqueeOffsetPx(
                                        sungCenterPx = center,
                                        overflowPx = overflow,
                                        visibleWidthPx = size.width,
                                        keepInViewMarginPx = LyricMarqueeKeepInViewMargin.toPx()
                                    )
                                } else {
                                    // 整句高亮（无逐字时间轴）：保持原有按播放进度的匀速缓滚节奏
                                    -lyricMarqueeOffsetPx(
                                        elapsedMs = marqueeElapsedMs,
                                        overflowPx = overflow,
                                        speedPxPerSec = LyricMarqueeSpeed.toPx()
                                    )
                                }
                            } else {
                                0f
                            }
                        } else {
                            centeredLyricLineLeft(size.width, lineWidth)
                        }
                    }
                    val darkInk = ink.copy(alpha = ink.alpha * UnsungAlpha)
                    val brightInk = ink.copy(
                        alpha = ink.alpha * (UnsungAlpha + (1f - UnsungAlpha) * k)
                    )
                    val brightOverlay = ink.copy(alpha = ink.alpha * k)
                    val blockTop = (size.height - model.blockHeight) / 2f
                    // 单行横向缓滚：把行平移放到整层画布变换上，字形与逐字扫光（含局部渐变）共用同一次平移，
                    // 横滚时高亮边界随文字整体移动；多行折行场景各行保持各自居中偏移
                    val singleLineLayout = model.lineCount == 1
                    val wholeLineShift = if (singleLineLayout) lineLeft[0] else 0f
                    fun glyphBaseX(glyph: GlyphModel): Float =
                        if (singleLineLayout) glyph.x else lineLeft[glyph.lineIndex] + glyph.x

                    withTransform({ translate(left = wholeLineShift, top = 0f) }) {
                    // 唱片架迷你歌词：整句静态绘制，无逐字流光/逐词强调/辉光/上浮；单行超宽时同样横向缓滚
                    if (plainness >= 0.999f) {
                        for (glyph in model.glyphs) {
                            val glyphLayout = glyph.layout ?: continue
                            drawGlyph(
                                layout = glyphLayout,
                                tx = glyphBaseX(glyph),
                                ty = blockTop + glyph.y,
                                scale = 1f,
                                color = brightInk
                            )
                        }
                        return@withTransform
                    }

                    // 以下逐字扫光/强调/辉光逻辑与基线 0e0b6c7d 保持一致；进度轴使用文本流坐标，
                    // 超宽行通过 lineLeft 整体横向平移，行内按 lineLeft 摆放，高亮进度不变。
                    // 扫光中心已在上方随横滚一起采样，这里直接复用同一份结果
                    val fadeLeft = center - halfFeather
                    val fadeRight = center + halfFeather
                    val allSwept = !motionEnabled || fadeLeft >= model.flowWidth
                    val em = emPx
                    val pivotY = model.pivotY

                    // 逐字色与整句高亮色是同一颜色场的两端：按 plainness 对每个字逐色插值，
                    // 强调缩放/位移与辉光 alpha 同步衰减到 0，避免「颜色过渡了但辉光/字形先亮」
                    val emphasisWeight = lyricEmphasisWeight(plainness)
                    val darkColor = lyricGlyphColor(darkInk, brightInk, plainness)
                    val overlayColor = lyricGlyphColor(brightOverlay, brightInk, plainness)
                    val brushStartColor = lyricGlyphColor(ink, brightInk, plainness)
                    val brushEndColor = lyricGlyphColor(ink.copy(alpha = 0f), brightInk.copy(alpha = 0f), plainness)

                    // 1) 逐词 emphasis 的柔光先画，保证正文永远压在光晕之上（与基线一致）
                    if (motionEnabled && emphasisWeight > 0.001f) {
                        for ((glyphIndex, glyph) in model.glyphs.withIndex()) {
                            val glyphLayout = glyph.layout ?: continue
                            val group = glyph.token?.emphasisGroup ?: continue
                            val timing = group.timing
                            val start = timing.delayForCharacter(glyph.charIndexInGroup)
                            if (elapsedMs <= start) continue
                            val frame = emphasisSample(
                                lineElapsedMs = elapsedMs,
                                timing = timing,
                                characterIndex = glyph.charIndexInGroup,
                                totalCharacters = group.count,
                                out = emphasisFrame
                            )
                            if (frame.glowAlpha <= 0.001f || frame.radiusFraction <= 0.001f) continue
                            val radius = em * frame.glowRadiusEm
                            if (radius <= 0.15f) continue
                            val scale = 1f + (frame.scale - 1f) * emphasisWeight
                            val tx = glyphBaseX(glyph) +
                                glyph.width * 0.5f * (1f - scale) +
                                em * frame.translateXEm * scale * emphasisWeight
                            val ty = blockTop + glyph.y + pivotY * (1f - scale) +
                                em * (frame.floatYEm + frame.translateYEm * scale) * emphasisWeight
                            val sweepFactor = glowSweepFactor(
                                glyph.flowStart + glyph.width * 0.5f,
                                fadeLeft,
                                fadeRight
                            )
                            val alpha = ink.alpha * k * frame.glowAlpha *
                                frame.radiusFraction * sweepFactor * emphasisWeight
                            if (alpha <= 0.001f) continue
                            drawHaloGlyphLayered(
                                cache = haloLayers,
                                graphicsContext = graphicsContext,
                                cacheKey = glyphIndex,
                                layout = glyphLayout,
                                ink = ink,
                                tx = tx,
                                ty = ty,
                                radius = radius,
                                alpha = alpha
                            )
                        }
                    }

                    // 2) 正文：逐字变换（普通上浮 / emphasis 缩放错位上浮），再按扫光做暗部与亮部叠加
                    for (glyph in model.glyphs) {
                        val glyphLayout = glyph.layout ?: continue
                        val token = glyph.token
                        var scale = 1f
                        var tx = glyph.x
                        var ty = 0f
                        if (motionEnabled && emphasisWeight > 0.001f) {
                            val group = token?.emphasisGroup
                            val emphasisStart = group?.timing
                                ?.delayForCharacter(glyph.charIndexInGroup)
                                ?: Double.POSITIVE_INFINITY
                            if (group != null && elapsedMs > emphasisStart) {
                                val frame = emphasisSample(
                                    lineElapsedMs = elapsedMs,
                                    timing = group.timing,
                                    characterIndex = glyph.charIndexInGroup,
                                    totalCharacters = group.count,
                                    out = emphasisFrame
                                )
                                scale = 1f + (frame.scale - 1f) * emphasisWeight
                                tx = glyph.x + glyph.width * 0.5f * (1f - scale) +
                                    em * frame.translateXEm * scale * emphasisWeight
                                ty = pivotY * (1f - scale) +
                                    em * (frame.floatYEm + frame.translateYEm * scale) * emphasisWeight
                            } else if (group == null && token != null) {
                                val lift = normalFloatYEm(
                                    sampleTimeMs = elapsedMs,
                                    wordStartMs = token.beginMs.toDouble(),
                                    wordDurationMs = token.durationMs.toDouble()
                                )
                                ty = em * lift * emphasisWeight
                            }
                        }
                        val drawX = if (singleLineLayout) tx else lineLeft[glyph.lineIndex] + tx
                        val drawY = blockTop + glyph.y + ty
                        if (allSwept) {
                            drawGlyph(
                                layout = glyphLayout,
                                tx = drawX,
                                ty = drawY,
                                scale = scale,
                                color = lyricGlyphColor(brightInk, brightInk, plainness)
                            )
                        } else {
                            drawGlyph(
                                layout = glyphLayout,
                                tx = drawX,
                                ty = drawY,
                                scale = scale,
                                color = darkColor
                            )
                            if (fadeRight > glyph.flowStart) {
                                if (fadeLeft >= glyph.flowStart + glyph.width) {
                                    drawGlyph(
                                        layout = glyphLayout,
                                        tx = drawX,
                                        ty = drawY,
                                        scale = scale,
                                        color = overlayColor
                                    )
                                } else {
                                    // 渐变锚定在文本流坐标里，抵消逐字缩放/位移，避免扫光随字形一起漂
                                    val flowTransform = tx - glyph.x
                                    val localStart = (fadeLeft - glyph.flowStart - flowTransform) / scale
                                    val localEnd = (fadeRight - glyph.flowStart - flowTransform) / scale
                                    val brush = Brush.horizontalGradient(
                                        colors = listOf(brushStartColor, brushEndColor),
                                        startX = localStart,
                                        endX = localEnd
                                    )
                                    drawGlyph(
                                        layout = glyphLayout,
                                        tx = drawX,
                                        ty = drawY,
                                        scale = scale,
                                        brush = brush,
                                        alpha = k
                                    )
                                }
                            }
                        }
                    }
                }
                }
        )
    }
}

// 沉浸歌词动态省略号占位：沿用迷你歌词 LoadingDotsAnimation 的三点依次呼吸动效，
// 与歌词共用同一内容宽中心轴和行高占位，避免折行/换句时与正文重叠
@Composable
private fun LyricDynamicEllipsis(
    color: Color,
    isPlaying: Boolean,
    height: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth().height(height),
        contentAlignment = Alignment.Center
    ) {
        LoadingDotsAnimation(
            color = color,
            isPlaying = isPlaying,
            dotSize = LyricEllipsisDotSize,
            spacing = LyricEllipsisSpacing,
            height = if (height < LyricEllipsisDotSize) LyricEllipsisDotSize else height
        )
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
    if (scale == 1f) {
        // 快路径：scale==1 时 translate 即最终位置，单次 drawText 不进变换栈（输出完全等价）
        if (brush != null) {
            drawText(textLayoutResult = layout, brush = brush, topLeft = Offset(tx, ty), alpha = alpha)
        } else if (color != null) {
            drawText(textLayoutResult = layout, color = color, topLeft = Offset(tx, ty), alpha = alpha)
        }
        return
    }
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

// 强调字光晕的离屏图层缓存项：radiusRef 为记录时的参考光晕半径（像素）
private class HaloGlyphLayer(val radiusRef: Float, val layer: GraphicsLayer)

// 光晕整组预渲染：15 次叠加副本只记录一次进离屏图层，动画期对该层只调透明度/缩放/位移。
// 图层内副本按各自权重叠加，重叠区域浓度与逐份直接绘制一致（预乘合成下公共 alpha 系数可提出）；
// 副本几何按 radiusRef 归一，绘制时缩放 radius/radiusRef 还原光晕半径，
// 核心字形在正文之下（正文后画且不透明），其随缩放的微小尺寸偏差不可见
private fun DrawScope.drawHaloGlyphLayered(
    cache: MutableMap<Int, HaloGlyphLayer>,
    graphicsContext: androidx.compose.ui.graphics.GraphicsContext,
    cacheKey: Int,
    layout: TextLayoutResult,
    ink: Color,
    tx: Float,
    ty: Float,
    radius: Float,
    alpha: Float
) {
    if (alpha <= 0.001f || radius <= 0f) return
    val glyphW = layout.size.width.toFloat().coerceAtLeast(1f)
    val glyphH = layout.size.height.toFloat().coerceAtLeast(1f)
    val entry = cache.getOrPut(cacheKey) {
        // 参考半径取字形高：常见光晕半径 (0.1~0.35em) 下缩放比接近 1，重采样形变最小
        val radiusRef = glyphH
        val pad = radiusRef
        val layer = graphicsContext.createGraphicsLayer()
        val width = ceil(glyphW + pad * 2f).toInt().coerceAtLeast(1)
        val height = ceil(glyphH + pad * 2f).toInt().coerceAtLeast(1)
        layer.record(
            size = IntSize(width, height),
            layoutDirection = layoutDirection,
            density = this
        ) {
            fun recordAt(dx: Float, dy: Float, weight: Float) {
                if (weight <= 0.001f) return
                drawText(
                    textLayoutResult = layout,
                    color = ink.copy(alpha = weight),
                    topLeft = Offset(pad + dx, pad + dy)
                )
            }
            recordAt(0f, 0f, 0.28f)
            val inner = radiusRef * 0.55f
            for (i in 0 until 6) {
                val angle = i * (2.0 * PI / 6.0)
                recordAt((cos(angle) * inner).toFloat(), (sin(angle) * inner).toFloat(), 0.14f)
            }
            val outer = radiusRef
            for (i in 0 until 8) {
                val angle = (i + 0.5) * (2.0 * PI / 8.0)
                recordAt((cos(angle) * outer).toFloat(), (sin(angle) * outer).toFloat(), 0.055f)
            }
        }
        HaloGlyphLayer(radiusRef, layer)
    }
    val s = radius / entry.radiusRef
    val pad = entry.radiusRef
    // drawLayer 无 alpha 参数：整层公共透明度通过 layer.alpha 设置（预乘合成，与逐份乘 alpha 等价）
    entry.layer.alpha = (ink.alpha * alpha).coerceIn(0f, 1f)
    withTransform({
        translate(left = tx - pad * s, top = ty - pad * s)
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
    }) {
        drawLayer(entry.layer)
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

// 动态省略号状态机：当前句为空白/间奏占位行、当前句缺失（前奏/尾奏）或整首无歌词时显示，
// 有实际歌词正文时切回正常歌词绘制
internal enum class LyricEllipsisState { Hidden, Dynamic }

internal fun resolveLyricEllipsisState(
    lyrics: List<LyricLine>,
    currentIndex: Int
): LyricEllipsisState {
    val current = lyrics.getOrNull(currentIndex) ?: return LyricEllipsisState.Dynamic
    return if (current.text.isBlank()) LyricEllipsisState.Dynamic else LyricEllipsisState.Hidden
}

internal fun lyricTextNeedsEllipsis(text: String?): Boolean = text.isNullOrBlank()

internal data class LyricLayoutMetrics(
    val fontSizeSp: Float,
    val wrapWidthPx: Float,
    val lineCount: Int = 1,
    // 单行实际文本宽度：> wrapWidthPx 时需要在该行内横向缓滚
    val textWidthPx: Float = 0f
)

// 折行歌词每行的水平左边：统一以容器中心轴居中（所有行共享同一 centerX）
internal fun centeredLyricLineLeft(containerWidthPx: Float, lineWidthPx: Float): Float =
    (containerWidthPx - lineWidthPx) / 2f

internal data class LyricFitResult(
    val fontSizeSp: Float,
    val wrapWidthPx: Float,
    val lineCount: Int = 1,
    // 触到最小字号后单行是否仍超宽；超宽时该行在可用宽内横向缓滚，不再折行
    val fitsSingleLine: Boolean = true
)

// 侧边停靠沉浸沿用旧版按文本宽度/可用高度自适应字号（下限 20sp），不启用固定字号或横向缓滚；
// 先按实测单行宽度逐步收缩到刚好放下的字号，不用经验系数
internal fun fitImmersiveLyricSize(
    text: String,
    contentWidthPx: Float,
    maxFontSp: Float,
    minFontSp: Float = ImmersiveLyricMinFontSp,
    measureSingleLineWidthPx: (text: String, fontSizeSp: Float) -> Float
): LyricFitResult {
    val widthPx = contentWidthPx.coerceAtLeast(1f)
    val minSp = minFontSp.coerceAtLeast(1f)
    val scanText = text.ifBlank { "♪" }
    var size = maxFontSp.coerceAtLeast(minSp)
    var guard = 0
    while (guard < 48) {
        val singleLineWidth = measureSingleLineWidthPx(scanText, size).coerceAtLeast(0f)
        if (singleLineWidth <= widthPx + 0.5f) {
            return LyricFitResult(fontSizeSp = size, wrapWidthPx = widthPx, lineCount = 1, fitsSingleLine = true)
        }
        if (size <= minSp + 0.01f) break
        val ratio = (widthPx / singleLineWidth.coerceAtLeast(0.01f)).coerceIn(0f, 0.999f)
        size = (size * ratio).coerceAtMost(size - 0.25f).coerceAtLeast(minSp)
        guard++
    }
    val finalSize = size.coerceAtLeast(minSp)
    val finalSingleWidth = measureSingleLineWidthPx(scanText, finalSize).coerceAtLeast(0f)
    return LyricFitResult(
        fontSizeSp = finalSize,
        wrapWidthPx = widthPx,
        lineCount = 1,
        fitsSingleLine = finalSingleWidth <= widthPx + 0.5f
    )
}

// 侧边停靠态旧版字号计算：宽/高共同约束上限，按文本宽度收缩，最低 20sp
internal fun computeSideLyricFontSize(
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
    val contentWidth = (visibleWidth - horizontalPadding * 2).coerceAtLeast(1.dp)
    val contentWidthPx = with(density) { contentWidth.toPx().coerceAtLeast(1f) }
    val settingScale = (fontSizeSetting / 22f) * fontScale
    val widthCap = contentWidth.value * LyricShortLineMaxWidthFraction * settingScale
    val heightCap = visibleHeight.value * LyricShortLineMaxHeightFraction * settingScale
    val minFontSp = maxOf(LyricMinFontSp, ImmersiveLyricMinFontSp)
    val maxFontSp = minOf(widthCap, heightCap).coerceAtLeast(minFontSp)
    val scanText = text.ifBlank { "♪" }
    val measureSingleLineWidthPx: (String, Float) -> Float = { probeText, fontSizeSp ->
        measurer.measure(
            text = probeText,
            style = TextStyle(
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = lyricsFont
            ),
            overflow = TextOverflow.Clip,
            softWrap = false,
            maxLines = 1
        ).size.width.toFloat().coerceAtLeast(1f)
    }
    return fitImmersiveLyricSize(
        text = scanText,
        contentWidthPx = contentWidthPx,
        maxFontSp = maxFontSp,
        minFontSp = minFontSp,
        measureSingleLineWidthPx = measureSingleLineWidthPx
    ).fontSizeSp
}

internal fun resolveSidePreviewLyricFontSize(
    currentFontSizeSp: Float,
    nextOwnFontSizeSp: Float?
): Float = nextOwnFontSizeSp ?: currentFontSizeSp

internal data class FullImmersiveLyricLayout(
    val fontSizeSp: Float,
    val maxLines: Int
)

// 全屏沉浸固定字号：默认单行使用固定字号；单行放不下时先缩小 3 个字号再试（不低于宽度下限）；
// 缩小后仍放不下保持单行，由行内跟随播放进度的横向缓滚展示（不折行、不加省略号）
internal fun chooseFullImmersiveLyricLayout(
    fixedFontSp: Float,
    minFontSp: Float = ImmersiveLyricMinFontSp,
    singleLineFitsAt: (fontSizeSp: Float) -> Boolean
): FullImmersiveLyricLayout {
    if (singleLineFitsAt(fixedFontSp)) {
        return FullImmersiveLyricLayout(fixedFontSp, 1)
    }
    val floor = maxOf(minFontSp, ImmersiveLyricMinFontSp)
    val shrunkFontSp = (fixedFontSp - ImmersiveLyricLongLineShrinkSp)
        .coerceAtLeast(floor)
    return FullImmersiveLyricLayout(shrunkFontSp, 1)
}

// 沉浸歌词字号不再逐句按文本宽度自适应：歌词块高度固定为封面高度的 2/3（当前句 + 行距 + 下一句），
// 再由排版比例反推高度上限（当前句字号 = 下一句字号 × 1.8）。
// 字号同时受「可用宽度 ÷ 11」的宽度上限约束（单行最多约 11 个当前字号宽汉字），
// 分屏/拖拽改变宽度时随可用宽度即时重算；超宽句交由行内横向缓滚展示。
internal fun immersiveLyricBlockHeight(coverSize: Dp): Dp =
    coverSize * ImmersiveLyricBlockHeightRatio

// 竖屏全屏沉浸专属：歌词块高度在通用 2/3 基础上再收一档到 1/2，
// 固定字号随之降低一档；侧边/横屏/车机仍走上面的通用比例，不受影响
internal fun portraitFullscreenImmersiveLyricBlockHeight(coverSize: Dp): Dp =
    coverSize * PortraitFullscreenLyricBlockHeightRatio

internal fun immersiveLyricMainFontSp(
    blockHeight: Dp,
    fontScale: Float = 1f
): Float {
    val scale = fontScale.takeIf { it > 0f } ?: 1f
    return (blockHeight.value / (scale * ImmersiveLyricFontUnitRatio))
        .coerceAtLeast(ImmersiveLyricMinFontSp)
}

// 宽度上限：字号不得大于「可用宽度 ÷ 11」，保证单行放得下约 11 个当前字号宽汉字
internal fun immersiveLyricWidthCapSp(
    contentWidth: Dp,
    fontScale: Float = 1f
): Float {
    val scale = fontScale.takeIf { it > 0f } ?: 1f
    return contentWidth.value / (scale * ImmersiveLyricMaxCharsPerLine)
}

// 沉浸固定字号：高度上限来自歌词块（两句合计不超过块高），宽度上限保证单行约 11 个字；
// 两者取较小值并不低于最小字号。宽度更窄（分屏/拖拽分隔条）时随可用宽度立即缩小，
// 宽度更宽时受高度上限约束不会无限放大；字号仍为固定值，不随歌词文本变化。
internal fun immersiveLyricFixedFontSp(
    blockHeight: Dp,
    contentWidth: Dp,
    fontScale: Float = 1f
): Float {
    val heightFontSp = immersiveLyricMainFontSp(blockHeight, fontScale)
    if (blockHeight.value <= 0f || contentWidth.value <= 0f) return heightFontSp
    val widthCapSp = immersiveLyricWidthCapSp(contentWidth, fontScale)
    return minOf(heightFontSp, widthCapSp).coerceAtLeast(ImmersiveLyricMinFontSp)
}

internal fun immersiveLyricNextFontSp(mainFontSp: Float): Float =
    mainFontSp / ImmersiveLyricNextFontRatio

// 单行超长时的横向缓滚位移：0 起点停留 → 平移到行尾露全后半句 → 停在行尾不再回滚。
// elapsedMs 由当前句播放进度驱动（换句后从新句起点重新计时）；未超宽或速度为 0 时恒为 0。
internal const val LyricMarqueeHoldMs = 900L
internal val LyricMarqueeSpeed = 36.dp
// 逐字驱动的横滚把「正在高亮的字」保持在可视区内：扫光中心距右缘至少留出这一边距
internal val LyricMarqueeKeepInViewMargin = 24.dp

// 横向缓滚时钟直接取当前句播放进度：播放推进时缓滚，暂停、关闭动效或侧边不启用时停在起点
internal fun lyricMarqueeElapsedMs(
    positionMs: Long,
    lineStartMs: Long,
    motionEnabled: Boolean,
    marqueeEnabled: Boolean
): Long {
    if (!motionEnabled || !marqueeEnabled) return 0L
    return (positionMs - lineStartMs).coerceAtLeast(0L)
}

// 逐字歌词的横滚位移：按扫光中心（当前唱到的字沿文本流的位置）推导，
// 正在高亮的字始终留在可视区内（距右缘至少一个边距），到行尾停住不回滚；
// 扫光中心随时间单调不减，位移因此也单调不减，暂停/关闭动效时停在原地。
internal fun lyricWordMarqueeOffsetPx(
    sungCenterPx: Float,
    overflowPx: Float,
    visibleWidthPx: Float,
    keepInViewMarginPx: Float
): Float {
    if (overflowPx <= 0.5f) return 0f
    return (sungCenterPx + keepInViewMarginPx - visibleWidthPx).coerceIn(0f, overflowPx)
}

internal fun lyricMarqueeOffsetPx(
    elapsedMs: Long,
    overflowPx: Float,
    speedPxPerSec: Float,
    holdMs: Long = LyricMarqueeHoldMs
): Float {
    if (overflowPx <= 0.5f || speedPxPerSec <= 0f) return 0f
    val hold = holdMs.coerceAtLeast(0L)
    val moveMs = ((overflowPx / speedPxPerSec) * 1000f).toLong().coerceAtLeast(1L)
    val outboundStart = hold
    val outboundEnd = hold + moveMs
    val t = elapsedMs.coerceAtLeast(0L)
    return when {
        t < outboundStart -> 0f
        t < outboundEnd -> overflowPx * ((t - outboundStart).toFloat() / moveMs.toFloat())
        else -> overflowPx
    }
}

// 横滚终点（到达行尾后停住，不再需要逐帧刷新）：未超宽或速度为 0 时返回 0
internal fun lyricMarqueeEndElapsedMs(
    overflowPx: Float,
    speedPxPerSec: Float,
    holdMs: Long = LyricMarqueeHoldMs
): Long {
    if (overflowPx <= 0.5f || speedPxPerSec <= 0f) return 0L
    val hold = holdMs.coerceAtLeast(0L)
    val moveMs = ((overflowPx / speedPxPerSec) * 1000f).toLong().coerceAtLeast(1L)
    return hold + moveMs
}

// 单行跑马灯时钟：仅超宽、未关闭动效且前台 RESUMED 时运行，滚到行尾即停；读取只发生在绘制/图层阶段，不触发重组；
// resetKey 变化（换到下一句）时从 0 重新计时，让新句从起点开始缓滚
@Composable
private fun rememberMarqueeTick(
    active: Boolean,
    enabled: Boolean,
    endElapsedMs: Long,
    resetKey: Any? = null
): () -> Long {
    val elapsed = remember { mutableLongStateOf(0L) }
    val resumed = rememberLifecycleResumed()
    val lastResetKey = remember { arrayOfNulls<Any?>(1) }
    LaunchedEffect(active, enabled, resumed, endElapsedMs, resetKey) {
        if (!active || !enabled) {
            elapsed.longValue = 0L
            lastResetKey[0] = resetKey
            return@LaunchedEffect
        }
        if (lastResetKey[0] != resetKey) {
            elapsed.longValue = 0L
            lastResetKey[0] = resetKey
        }
        if (!resumed || endElapsedMs <= 0L) return@LaunchedEffect
        val startNanos = withFrameNanos { it } - elapsed.longValue * 1_000_000L
        while (true) {
            val finished = withFrameNanos { now ->
                val value = ((now - startNanos) / 1_000_000L).coerceAtLeast(0L)
                if (value >= endElapsedMs) {
                    elapsed.longValue = endElapsedMs
                    true
                } else {
                    elapsed.longValue = value
                    false
                }
            }
            if (finished) break
        }
    }
    return remember { { elapsed.longValue } }
}

// 下一句预览单行文本：不折行；未超宽居中静态，超宽按同一缓滚节奏横向露出整句。
// 在自身实际可用宽度上判断超宽，横竖屏/分屏/DPI 变化后自动重算，不依赖调用方传入阈值。
@Composable
private fun SingleLineLyricText(
    text: String,
    style: TextStyle,
    color: Color,
    textWidthPx: Float,
    motionEnabled: Boolean,
    marqueeEnabled: Boolean,
    resetKey: Any? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth().clipToBounds()) {
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val overflowPx = if (marqueeEnabled) {
            (textWidthPx - containerWidthPx).coerceAtLeast(0f)
        } else {
            0f
        }
        val marqueeSpeedPx = with(density) { LyricMarqueeSpeed.toPx() }
        val marqueeTick = rememberMarqueeTick(
            active = overflowPx > 0.5f,
            enabled = motionEnabled,
            endElapsedMs = lyricMarqueeEndElapsedMs(overflowPx, marqueeSpeedPx),
            resetKey = resetKey
        )
        if (overflowPx > 0.5f) {
            Text(
                text = text,
                style = style.copy(letterSpacing = 0.sp),
                color = color,
                textAlign = TextAlign.Start,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .requiredWidth(with(density) { textWidthPx.toDp() })
                    .graphicsLayer {
                        translationX = -lyricMarqueeOffsetPx(
                            elapsedMs = marqueeTick(),
                            overflowPx = overflowPx,
                            speedPxPerSec = marqueeSpeedPx
                        )
                    }
            )
        } else {
            Text(
                text = text,
                style = style.copy(letterSpacing = 0.sp),
                color = color,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun rememberLyricLayoutMetrics(
    text: String,
    visibleWidth: Dp,
    visibleHeight: Dp,
    horizontalPadding: Dp,
    density: Density,
    measurer: TextMeasurer,
    lyricsFont: FontFamily?,
    fontSizeSetting: Int,
    fontScale: Float,
    maxLines: Int,
    charsPerLine: Int,
    fixedMainFontSp: Float? = null
): LyricLayoutMetrics = remember(
    visibleWidth,
    visibleHeight,
    horizontalPadding,
    density,
    measurer,
    lyricsFont,
    fontSizeSetting,
    fontScale,
    maxLines,
    charsPerLine,
    fixedMainFontSp
) {
    computeLyricLayoutMetrics(
        text = text,
        visibleWidth = visibleWidth,
        visibleHeight = visibleHeight,
        horizontalPadding = horizontalPadding,
        density = density,
        measurer = measurer,
        lyricsFont = lyricsFont,
        fontSizeSetting = fontSizeSetting,
        fontScale = fontScale,
        maxLines = maxLines,
        charsPerLine = charsPerLine,
        fixedMainFontSp = fixedMainFontSp
    )
}

// 换句滚动距离：按该句实际排版块高取值（副行/单行共同参与共享行程）
private fun lyricBlockHeightPx(
    text: String?,
    style: TextStyle,
    layoutWidthPx: Float,
    maxLines: Int,
    measurer: TextMeasurer
): Int {
    if (text == null) return 1
    val lineLimit = maxLines.coerceAtLeast(1)
    // 单行测量与 buildLyricDrawModel 保持一致（不传宽度约束、softWrap=false），命中 TextMeasurer 缓存
    val layout = if (lineLimit == 1) {
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = false,
            maxLines = 1
        )
    } else {
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = lineLimit,
            constraints = Constraints(maxWidth = layoutWidthPx.toInt().coerceAtLeast(1))
        )
    }
    return layout.size.height.coerceAtLeast(1)
}

// 按当前可见宽度 + 当前句实际字宽算字号与单行内容宽：
// 单行不折行，超宽时先逐步缩小字号（下限 20sp）；触底仍超宽记录实际文本宽，交由 Stage 行内横向缓滚。
internal fun computeLyricLayoutMetrics(
    text: String,
    visibleWidth: Dp,
    visibleHeight: Dp,
    horizontalPadding: Dp,
    density: Density,
    measurer: TextMeasurer,
    lyricsFont: FontFamily?,
    fontSizeSetting: Int,
    fontScale: Float,
    maxLines: Int = 1,
    charsPerLine: Int = 10,
    fixedMainFontSp: Float? = null
): LyricLayoutMetrics {
    @Suppress("UNUSED_VARIABLE")
    val ignoredLegacyInputs = listOf(text, measurer, lyricsFont, fontSizeSetting, fontScale, maxLines, charsPerLine)
    val contentWidth = (visibleWidth - horizontalPadding * 2).coerceAtLeast(1.dp)
    val contentWidthPx = with(density) { contentWidth.toPx().coerceAtLeast(1f) }
    // 唱片架迷你歌词/形态插值直接使用传入固定字号；沉浸态按自身盒高（= 封面高度 2/3）
    // 推出固定字号，不再随当前句/下一句文本宽度变化
    val fontSp = fixedMainFontSp ?: immersiveLyricMainFontSp(
        blockHeight = visibleHeight,
        fontScale = density.fontScale
    )
    return LyricLayoutMetrics(
        fontSizeSp = fontSp,
        wrapWidthPx = contentWidthPx,
        lineCount = 1
    )
}

// 逐字扫光帧循环门槛：唱片架迷你歌词（sweepFrameLoop=false）不做 60fps 无效重绘
internal fun shouldRunLyricSweepFrameLoop(
    isCurrentSlot: Boolean,
    isPlaying: Boolean,
    motionEnabled: Boolean,
    sweepFrameLoop: Boolean
): Boolean = isCurrentSlot && isPlaying && motionEnabled && sweepFrameLoop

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
private const val LyricEllipsisAlpha = 0.35f
private val LyricEllipsisDotSize = 8.dp
private val LyricEllipsisSpacing = 6.dp
private const val LineInkEnterMs = 300
private const val LineInkExitMs = 450
private const val LineWrapperMs = 400
// 旧版侧边沉浸动态字号上限比例与最小字号
private const val LyricShortLineMaxWidthFraction = 0.17f
private const val LyricShortLineMaxHeightFraction = 0.105f
private const val LyricMinFontSp = 12f
// 全屏沉浸超长句：先缩 3 个字号再试，仍放不下保持单行并启用跟随播放进度的横向缓滚
internal const val ImmersiveLyricLongLineShrinkSp = 3f

// 全屏沉浸歌词最小字号
internal const val ImmersiveLyricMinFontSp = 20f
// 宽度下限：字号不得小于「可用宽度 ÷ 11」，单行最多约 11 个当前字号宽汉字
internal const val ImmersiveLyricMaxCharsPerLine = 11f
internal const val NextFontScale = 0.72f
private const val SecondaryFontScale = 0.45f
private const val DefaultSweepDurationMs = 3000L
// 行间距与字号等比：16dp / 38sp ≈ 0.42，唱片架迷你歌词与沉浸大字共用同一公式，
// 过渡中行距随插值字号按比例连续变化，不再有固定下限造成两端行距不一致
private const val LineGapRatio = 0.42f
// 沉浸歌词块高度固定为封面高度的 2/3，再由「当前句 + 行距 + 下一句」的总高度反推当前句字号；
// 当前句字号 = 下一句字号 × 1.8，与 Stage 内 main/next 样式 lineHeight 1.32 保持同一套比例
internal const val ImmersiveLyricBlockHeightRatio = 2f / 3f
// 竖屏全屏沉浸歌词块高度比例：在 2/3 基础上再收一档到 1/2
internal const val PortraitFullscreenLyricBlockHeightRatio = 0.5f
internal const val ImmersiveLyricNextFontRatio = 1.8f
private const val LyricLineHeightRatio = 1.32f
private const val ImmersiveLyricFontUnitRatio =
    LyricLineHeightRatio + LineGapRatio + LyricLineHeightRatio / ImmersiveLyricNextFontRatio

internal fun lyricLineGapDp(mainFontSp: Float, density: Density): Dp =
    with(density) { (mainFontSp * LineGapRatio).sp.toDp() }

// 同一句歌词在唱片架/沉浸两种形态间的字号插值：过渡只按同一进度切换排版参数，不切换文本渲染节点；
// 过渡期字号量化到 0.5sp，使样式与逐字绘制模型稳定 1–3 帧再重建（端点保持精确目标值）
internal fun lyricMorphFontSp(
    shelfFontSp: Float,
    immersiveFontSp: Float,
    morphProgress: Float
): Float {
    val p = morphProgress.coerceIn(0f, 1f)
    val raw = shelfFontSp + (immersiveFontSp - shelfFontSp) * p
    if (p <= 0f || p >= 1f) return raw
    return (raw * 2f).roundToInt() / 2f
}

// 新旧整块（当前句+副行+行距+下一句）共享同一行程，保证任意进度下两块只相邻不重叠
internal fun lyricSwitchTravelPx(
    oldBlockHeightPx: Int,
    newBlockHeightPx: Int,
    guardPx: Int = 2
): Int {
    val avg = (oldBlockHeightPx.coerceAtLeast(1).toFloat() +
        newBlockHeightPx.coerceAtLeast(1).toFloat()) / 2f
    return avg.roundToInt().coerceAtLeast(1) + guardPx.coerceAtLeast(0)
}

internal fun lyricSwitchOverlapPx(
    oldBlockHeightPx: Int,
    newBlockHeightPx: Int,
    travelPx: Int,
    progress: Float
): Float {
    val p = progress.coerceIn(0f, 1f)
    val oldBottom = -travelPx * p + oldBlockHeightPx / 2f
    val newTop = travelPx * (1f - p) - newBlockHeightPx / 2f
    return (oldBottom - newTop).coerceAtLeast(0f)
}

// 重叠区域里旧行未被当前不透明行完全遮住时的有效可见透明度
internal fun lyricSwitchObscuredAlpha(
    oldBlockHeightPx: Int,
    newBlockHeightPx: Int,
    travelPx: Int,
    progress: Float,
    oldAlpha: Float = 1f,
    currentAlpha: Float = 1f
): Float {
    val overlap = lyricSwitchOverlapPx(oldBlockHeightPx, newBlockHeightPx, travelPx, progress)
    if (overlap <= 0f) return 0f
    return oldAlpha.coerceIn(0f, 1f) * (1f - currentAlpha.coerceIn(0f, 1f))
}

// 逐字颜色场：wordColor（逐字扫光色）↔ lineHighlightColor（整句高亮色）按同一过渡进度插值
internal fun lyricGlyphColor(
    wordColor: Color,
    lineHighlightColor: Color,
    plainProgress: Float
): Color = lerp(wordColor, lineHighlightColor, plainProgress.coerceIn(0f, 1f))

// 强调缩放/位移权重与辉光 alpha 与颜色共用同一过渡进度，同步衰减到 0
internal fun lyricEmphasisWeight(plainProgress: Float): Float =
    1f - plainProgress.coerceIn(0f, 1f)

internal fun lyricEmphasisAlpha(baseAlpha: Float, plainProgress: Float): Float =
    baseAlpha.coerceIn(0f, 1f) * lyricEmphasisWeight(plainProgress)

// ---------------------------------------------------------------------------
// 逐字/逐词模型与 olbyine AmllWordMotion / LyricSweep 的纯 Kotlin 移植
// ---------------------------------------------------------------------------

private class GlyphModel(
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
    // 所在行内的左边界（相对行首）与该行在段落内的顶部偏移，按折行结果分行绘制
    val x: Float,
    val y: Float,
    val width: Float,
    // 折行文本流上的累计起点：逐字进度沿整段文本流推进，跨行连续
    val flowStart: Float,
    val lineIndex: Int,
    val isWhitespace: Boolean,
    val layout: TextLayoutResult?
) {
    var token: TokenModel? = null
    var charIndexInGroup: Int = 0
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

internal class EmphasisTimingModel(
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

internal class EmphasisSampleModel {
    var scale: Float = 1f
    var translateXEm: Float = 0f
    var translateYEm: Float = 0f
    var glowRadiusEm: Float = 0f
    var glowAlpha: Float = 0f
    var floatYEm: Float = 0f
    var radiusFraction: Float = 0f
}

internal class SweepStep(val start: Double, val end: Double, val from: Float, val to: Float) {
    fun fraction(time: Double): Float =
        ((time - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()
}

internal class SweepSample {
    var distance: Float = 0f
    var featherOffset: Float = 0f
}

internal class SweepTrack(private val steps: List<SweepStep>) {
    private val opening = steps.first()
    private val closing = steps.last()

    fun sampleInto(timeMs: Long, out: SweepSample): Boolean {
        if (steps.isEmpty()) return false
        val time = timeMs.toDouble()
        var lo = 0
        var hi = steps.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (steps[mid].end <= time) lo = mid + 1 else hi = mid
        }
        val step = steps.getOrNull(lo)
        out.distance = if (step == null) closing.to else {
            step.from + (step.to - step.from) * step.fraction(time)
        }
        val openingProgress = opening.fraction(time)
        val closingProgress = closing.fraction(time)
        out.featherOffset = -1.5f * (1f - openingProgress) + 0.5f * closingProgress
        return true
    }
}

private class LyricDrawModel(
    val fullLayout: TextLayoutResult,
    val textWidth: Float,
    val blockHeight: Float,
    val lineHeight: Float,
    val pivotY: Float,
    val glyphs: List<GlyphModel>,
    val tokens: List<TokenModel>,
    val track: SweepTrack?,
    val featherPx: Float,
    val lineCount: Int,
    val lineWidths: FloatArray,
    val lineTops: FloatArray,
    val flowWidth: Float
) {
    // 帧循环结束点（相对当前句起点）：纯 LRC（无逐字时间轴）返回 0 表示无需逐帧刷新；
    // 有逐字时间轴时取末 token 结束与尾段强调/上浮动画结束的较大值
    fun frameLoopEndElapsedMs(): Long {
        if (tokens.isEmpty()) return 0L
        var endMs = 0L
        for (token in tokens) {
            endMs = maxOf(endMs, token.endMs)
            val group = token.emphasisGroup
            if (group != null) {
                val timing = group.timing
                val lastCharDelayMs = timing.wordDelayMs +
                    timing.spacingMs * (group.count - 1).coerceAtLeast(0)
                endMs = maxOf(endMs, (lastCharDelayMs + timing.floatDurationMs).roundToLong())
            } else {
                endMs = maxOf(endMs, token.beginMs + maxOf(1_000L, token.durationMs))
            }
        }
        return endMs
    }
}

private fun buildLyricDrawModel(
    text: String,
    words: List<WordInfo>,
    fallbackDurationMs: Long,
    style: TextStyle,
    measurer: TextMeasurer,
    layoutWidthPx: Float,
    maxLines: Int,
    maxCharsPerLine: Int = 0
): LyricDrawModel {
    // 按可用宽度折行（最多 maxLines 行、不省略不裁切）；单行超过 charsPerLine 个字也强制换行
    val lineLimit = maxLines.coerceAtLeast(1)
    val charLimitWidthPx = if (maxCharsPerLine > 0) {
        val probe = buildString { repeat(maxCharsPerLine) { append('国') } }
        measurer.measure(
            text = probe,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = false,
            maxLines = 1
        ).size.width.toFloat()
    } else {
        Float.MAX_VALUE
    }
    val wrapWidthPx = minOf(layoutWidthPx, charLimitWidthPx)
    // 单行不折行：不施加宽度约束测量，拿到整句真实行宽用于超宽判断/横向缓滚；多行保留原折行测量
    val fullLayout = if (lineLimit == 1) {
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = false,
            maxLines = 1
        )
    } else {
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = lineLimit,
            constraints = Constraints(maxWidth = wrapWidthPx.toInt().coerceAtLeast(1))
        )
    }
    val lineCount = fullLayout.lineCount.coerceAtLeast(1)
    val lineWidths = FloatArray(lineCount) {
        (fullLayout.getLineRight(it) - fullLayout.getLineLeft(it)).coerceAtLeast(1f)
    }
    val lineTops = FloatArray(lineCount) { fullLayout.getLineTop(it) }
    val textWidth = lineWidths.maxOrNull()?.coerceAtLeast(1f) ?: 1f
    val blockHeight = fullLayout.size.height.toFloat().coerceAtLeast(1f)
    val lineHeight = lineWidths.let { fullLayout.getLineBottom(0) - fullLayout.getLineTop(0) }
        .coerceAtLeast(1f)
    val pivotY = fullLayout.firstBaseline.let { baseline ->
        // 单行行盒中心，接近 Paint.ascent/descent 中点
        (baseline + (fullLayout.getLineBottom(0) - baseline) * 0.5f +
            (fullLayout.getLineTop(0) - baseline) * 0.5f)
    }

    val glyphs = ArrayList<GlyphModel>()
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    var start = iterator.first()
    var end = iterator.next()
    var flowCursor = 0f
    while (end != BreakIterator.DONE) {
        val glyphText = text.substring(start, end)
        val isWhitespace = glyphText.isNotEmpty() && glyphText.all {
            Character.isWhitespace(it) || Character.isSpaceChar(it)
        }
        val lineIndex = fullLayout.getLineForOffset(start).coerceIn(0, lineCount - 1)
        val x = runCatching { fullLayout.getHorizontalPosition(start, true) }
            .getOrElse { fullLayout.getBoundingBox(start).left }
        val nextX = runCatching { fullLayout.getHorizontalPosition(end, true) }
            .getOrElse { x + fullLayout.getBoundingBox(start).width }
        var width = nextX - x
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
        glyphs += GlyphModel(
            text = glyphText,
            startOffset = start,
            endOffset = end,
            x = x,
            y = lineTops[lineIndex],
            width = width,
            flowStart = flowCursor,
            lineIndex = lineIndex,
            isWhitespace = isWhitespace,
            layout = glyphLayout
        )
        flowCursor += width
        start = end
        end = iterator.next()
    }

    val tokens = buildTokens(text, glyphs, words, fallbackDurationMs)
    val track = compileSweepTrack(tokens)
    assignEmphasisGroups(tokens, text)

    return LyricDrawModel(
        fullLayout = fullLayout,
        textWidth = textWidth,
        blockHeight = blockHeight,
        lineHeight = lineHeight,
        pivotY = pivotY,
        glyphs = glyphs,
        tokens = tokens,
        track = track,
        featherPx = lineHeight * 0.5f,
        lineCount = lineCount,
        lineWidths = lineWidths,
        lineTops = lineTops,
        flowWidth = flowCursor.coerceAtLeast(1f)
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

    // 当前句没有逐字（karaoke）时间轴：不按整句时长均分模拟逐字推进，
    // tokens 留空让 SweepTrack 为 null，绘制层直接整句高亮
    return emptyList()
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
    // 可见下限：1–2s 的短词原曲线只有 0.018–0.15，光晕半径不足 1px、肉眼不可见；
    // 钳到 ≥0.35 让短词也有一圈柔光（glowAlpha≈0.35、半径≈0.105em），
    // 长音仍走原曲线（上限 0.8 不变），不会糊成一团
    blur = min(.8, max(.35, blur))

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

internal fun emphasisSample(
    lineElapsedMs: Double,
    timing: EmphasisTimingModel,
    characterIndex: Int,
    totalCharacters: Int,
    out: EmphasisSampleModel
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
    out.scale = lerpDouble(scaleAt(lower), scaleAt(upper), fraction).toFloat()
    out.translateXEm = (-eased * .03 * timing.amount * (totalCharacters / 2.0 - characterIndex)).toFloat()
    out.translateYEm = (-eased * .025 * timing.amount).toFloat()
    out.glowRadiusEm = (maxGlowRadiusEm * radiusFraction).toFloat()
    out.glowAlpha = (eased * timing.blur).toFloat()
    out.floatYEm = up.toFloat()
    out.radiusFraction = radiusFraction.toFloat()
    return out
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

// 浮动曲线查表：cubicBezier(0,0,.58,1) 全域 2048 等分预采样 + 线性插值。
// 曲线最大斜率 < 2.05，半步误差 ≤ 2.05/2048/2 ≈ 0.0005 < 0.001em，观感零变化
internal const val FloatCurveLutSize = 2048
internal val FloatCurveLut = FloatArray(FloatCurveLutSize + 1) { i ->
    cubicBezierRaw(i.toFloat() / FloatCurveLutSize, 0f, 0f, .58f, 1f)
}

internal fun lineEaseOut(progress: Float): Float {
    val x = progress.coerceIn(0f, 1f) * FloatCurveLutSize
    val i = x.toInt()
    if (i >= FloatCurveLutSize) return 1f
    val frac = x - i
    return FloatCurveLut[i] + (FloatCurveLut[i + 1] - FloatCurveLut[i]) * frac
}

private fun cubicBezier(progress: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float =
    cubicBezierRaw(progress, x1, y1, x2, y2)

private fun cubicBezierRaw(progress: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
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
