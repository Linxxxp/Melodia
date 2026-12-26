package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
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
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.player.domain.WordInfo
import com.lin0721.linmusic.core.plugin.LayoutLyricsStyle
import com.lin0721.linmusic.core.ui.font.LocalMelodiaFonts
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.feature.player.presentation.secondaryText
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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

// 纯歌词页：对齐 olbyine-music LyricKt 的大字版式与逐字/逐词流光。
// 沉浸态是当前句居中的可滚动竖列表（上下都有前后句，松手回中）；唱片架态复用同一节点做迷你双行歌词。
// 当前句按逐字/逐词时间轴推进扫光（词间 gap 停住、起止 feather 边缘补偿、未扫到 0.20 扫到 1.0），
// 逐字有词开始后的轻上浮，长时值词/末词带 emphasis（放大、错位、上浮、同色辉光）；
// 当前句单行不折行，字号按可用宽度从上限向下缩，缩到 20sp 下限仍超宽时按字素簇省略。
// 换句保留 LyricKt 行滚动过阻尼弹簧、句透明度 400ms cubic-bezier 与墨色 300/450ms。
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
    // 沉浸稳定态的最终歌词区高度：形态过渡期间用它计算非当前句字号/行高，
    // 避免随中间高度逐帧重算整首歌词
    immersiveHeight: Dp? = null,
    // 唱片架迷你歌词 ↔ 纯歌词大字共享同一元素时，下一句透明度随 morph 连续过渡
    nextLineAlphaMorphProvider: (() -> Float)? = null,
    // 唱片架迷你歌词：同一个 Stage 缩放绘制时置 1，整句单次绘制（无逐字流光/逐词强调/辉光/上浮），
    // 随形态进度连续过渡到 0（沉浸态保留逐字）。绘制期读取，不逐帧重组
    plainLineProvider: (() -> Float)? = null,
    // 沉浸长句不再折行：单行显示并做字号自适应，缩到下限仍超宽时在行内省略；唱片架迷你歌词同样单行
    wrapLines: Int = 6,
    charsPerLine: Int = 0,
    // 唱片架迷你歌词固定字号：不参与宽度/高度自适应，避免随歌词长短时大时小
    fixedMainFontSp: Float? = null,
    // 下一句预览字号（由调用方按下一句自身文本与可用宽度独立计算，再随形态进度插值）
    fixedNextFontSp: Float? = null,
    // 唱片架迷你歌词整句静态绘制，无需 60fps 逐字帧循环；仅沉浸态/过渡期开启
    sweepFrameLoop: Boolean = true,
    // 译/音译辅助行随形态进度显现：唱片架隐藏（行高与透明度同步为 0），沉浸完整显示。
    // 用连续参数缩放行高，避免在过渡起止点增减子节点导致行位置跳变
    secondaryReveal: Float = 1f,
    // 形态进度（0 唱片架迷你歌词，1 沉浸）：决定锚点从「当前句+下一句整块居中」过渡到「当前句居中」，
    // 且只有沉浸稳定态才启用歌词竖列表滚动
    immersiveProgressProvider: (() -> Float)? = null,
    // 队列页里点击进入沉浸由页面按文字排版矩形单独铺命中区，Stage 自身不挂点击，
    // 避免全屏覆盖层的内部行拦截下层命中区（侧边停靠层曾因此完全进不了沉浸歌词）
    lyricClickEnabled: Boolean = true
) {
    val motion = LocalUiMotion.current
    val motionEnabled = motion.enabled
    val fontScale = lyricsStyle?.fontScale ?: 1f
    val ink = sungColor ?: MelodiaColors.TextPrimary
    val lyricsFont = LocalMelodiaFonts.current.lyrics
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // 以当前实际可见宽高为唯一来源动态定字号：宽度变化（停靠/全屏、分屏、封面占位变化）当帧重算
    BoxWithConstraints(
        modifier = modifier.then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        val currentLine = lyrics.getOrNull(currentIndex)
        val currentText = currentLine?.text?.ifBlank { "♪" } ?: ""
        // 沉浸态按可用宽度单行自适应字号（不低于 20sp），缩到下限仍放不下走行内省略；唱片架迷你歌词固定字号
        // 参与定字号的宽度必须是沉浸排版实际可用宽度：
        // 传入 panelWidth（已扣左右安全边距的内容宽）时以它为准，避免形态过渡/平移期间随临时盒宽逐帧重算；
        // 未传入时回落到当前盒宽并扣掉 horizontalPadding
        val metricsVisibleWidth = if (panelWidth != null) {
            panelWidth + horizontalPadding * 2
        } else {
            maxWidth
        }
        val layoutVisibleHeight = immersiveHeight ?: maxHeight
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
            maxLines = wrapLines,
            charsPerLine = charsPerLine,
            fixedMainFontSp = fixedMainFontSp
        )
        val layoutWidthPx = layoutMetrics.wrapWidthPx
        val mainFontSize = layoutMetrics.fontSizeSp
        // 行间距统一随字号等比（同一公式两种形态共用），过渡中随字号连续变化，不再有固定下限造成跳变
        val lineGap = lyricLineGapDp(mainFontSize, density)
        // 下一句字号独立计算，不再与当前句按固定比例联动；未提供时回退到当前句字号
        val nextFontSize = fixedNextFontSp ?: mainFontSize
        val secondaryFontSize = mainFontSize * SecondaryFontScale
        val emPx = remember(mainFontSize, density) { with(density) { mainFontSize.sp.toPx() } }
        val secondaryRevealFraction = secondaryReveal.coerceIn(0f, 1f)
        val secondaryGapDp = 6.dp
        val secondaryGapPx = with(density) { secondaryGapDp.toPx() }
        val lineGapPx = with(density) { lineGap.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val horizontalPaddingPx = with(density) { horizontalPadding.toPx() }
        val contentWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(1.dp)
        val immersiveProgress = (immersiveProgressProvider?.invoke()
            ?: if (fixedMainFontSp == null) 1f else 0f).coerceIn(0f, 1f)

        if (lyrics.isEmpty()) {
            // 无歌词（含加载中）与空白行统一使用动态省略号占位
            val lineHeightDp = with(density) { (mainFontSize * 1.32f).sp.toDp() }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LyricDynamicEllipsis(
                    color = highlightColor.copy(alpha = highlightColor.alpha * LyricEllipsisAlpha),
                    isPlaying = isPlaying,
                    height = lineHeightDp
                )
            }
        } else {
            // 列表条目：当前句越界（前奏 currentIndex<0 / 尾奏 currentIndex>=size）时补一个虚拟占位条目，
            // 保证当前句位置始终有动态省略号且下一句与基线一致（前奏时下一句为首句）
            val entryIndices = remember(lyrics.size, currentIndex < 0, currentIndex >= lyrics.size, currentIndex) {
                buildList {
                    if (currentIndex < 0) add(currentIndex)
                    addAll(0 until lyrics.size)
                    if (currentIndex >= lyrics.size) add(currentIndex)
                }
            }
            val currentPos = entryIndices.indexOf(currentIndex)
            val nextPos = if (currentPos >= 0 && currentPos + 1 < entryIndices.size) currentPos + 1 else -1
            val nextEntry = entryIndices.getOrNull(nextPos)
            val nextLine = nextEntry?.let { lyrics.getOrNull(it) }

            // 每行按自身文本独立适配字号（非当前句同样独立，不取 min 联动），缓存于 remember
            val baseLines = remember(
                lyrics,
                metricsVisibleWidth,
                layoutVisibleHeight,
                horizontalPadding,
                density,
                measurer,
                lyricsFont,
                fontSize,
                fontScale,
                secondaryMode,
                layoutWidthPx
            ) {
                lyrics.map { line ->
                    computeBaseLyricLine(
                        line = line,
                        visibleWidth = metricsVisibleWidth,
                        visibleHeight = layoutVisibleHeight,
                        horizontalPadding = horizontalPadding,
                        contentWidthPx = layoutWidthPx,
                        density = density,
                        measurer = measurer,
                        lyricsFont = lyricsFont,
                        fontSizeSetting = fontSize,
                        fontScale = fontScale,
                        secondaryMode = secondaryMode
                    )
                }
            }
            val virtualBaseLine = remember(
                metricsVisibleWidth,
                layoutVisibleHeight,
                horizontalPadding,
                density,
                measurer,
                lyricsFont,
                fontSize,
                fontScale,
                secondaryMode,
                layoutWidthPx
            ) {
                computeBaseLyricLine(
                    line = null,
                    visibleWidth = metricsVisibleWidth,
                    visibleHeight = layoutVisibleHeight,
                    horizontalPadding = horizontalPadding,
                    contentWidthPx = layoutWidthPx,
                    density = density,
                    measurer = measurer,
                    lyricsFont = lyricsFont,
                    fontSizeSetting = fontSize,
                    fontScale = fontScale,
                    secondaryMode = secondaryMode
                )
            }
            fun baseOf(entry: Int): LyricListBaseLine =
                if (entry in lyrics.indices) baseLines[entry] else virtualBaseLine

            val nextRaw = nextLine?.text?.ifBlank { "♪" }
            val nextLayoutMetrics = remember(
                nextRaw,
                nextFontSize,
                metricsVisibleWidth,
                layoutVisibleHeight,
                horizontalPadding,
                density,
                measurer,
                lyricsFont,
                fontSize,
                fontScale
            ) {
                nextRaw?.let { raw ->
                    computeLyricLayoutMetrics(
                        text = raw,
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
                        fixedMainFontSp = nextFontSize
                    )
                }
            }

            val currentIsBlank = currentLine == null || currentLine.text.isBlank()
            val nextIsBlank = nextLine == null || nextLine.text.isBlank()
            val currentDisplayText = layoutMetrics.displayText.ifBlank { currentText }
            val nextDisplayText = nextLayoutMetrics?.displayText ?: nextRaw ?: ""
            val currentMainHeightPx = remember(
                currentIsBlank,
                currentDisplayText,
                mainFontSize,
                layoutWidthPx,
                density,
                measurer,
                lyricsFont
            ) {
                if (currentIsBlank) {
                    with(density) { (mainFontSize * 1.32f).sp.toPx() }
                } else {
                    lyricSingleLineHeightPx(
                        text = currentDisplayText,
                        fontSizeSp = mainFontSize,
                        fontWeight = FontWeight.Bold,
                        fontFamily = lyricsFont,
                        layoutWidthPx = layoutWidthPx,
                        measurer = measurer
                    )
                }
            }
            val nextMainHeightPx = remember(
                nextLine,
                nextIsBlank,
                nextDisplayText,
                nextFontSize,
                layoutWidthPx,
                density,
                measurer,
                lyricsFont
            ) {
                when {
                    nextLine == null -> 0f
                    nextIsBlank -> with(density) { (nextFontSize * 1.32f).sp.toPx() }
                    else -> lyricSingleLineHeightPx(
                        text = nextDisplayText,
                        fontSizeSp = nextFontSize,
                        fontWeight = FontWeight.Medium,
                        fontFamily = lyricsFont,
                        layoutWidthPx = layoutWidthPx,
                        measurer = measurer
                    )
                }
            }
            val currentSecondary = currentLine?.let { secondaryText(it, secondaryMode) }
            val nextSecondary = nextLine?.let { secondaryText(it, secondaryMode) }
            val currentSecondaryHeightPx = remember(
                currentSecondary,
                mainFontSize,
                layoutWidthPx,
                measurer,
                lyricsFont
            ) {
                currentSecondary?.let {
                    lyricBlockHeightPx(
                        text = it,
                        style = lyricSecondaryStyle(mainFontSize * SecondaryFontScale, lyricsFont),
                        layoutWidthPx = layoutWidthPx,
                        maxLines = 2,
                        measurer = measurer
                    ).toFloat()
                } ?: 0f
            }
            val nextSecondaryHeightPx = remember(
                nextSecondary,
                nextFontSize,
                layoutWidthPx,
                measurer,
                lyricsFont
            ) {
                nextSecondary?.let {
                    lyricBlockHeightPx(
                        text = it,
                        style = lyricSecondaryStyle(nextFontSize * SecondaryFontScale, lyricsFont),
                        layoutWidthPx = layoutWidthPx,
                        maxLines = 2,
                        measurer = measurer
                    ).toFloat()
                } ?: 0f
            }

            // 每个条目的真实占位高度：当前句/下一句使用随形态连续插值的字号，其余行使用自身适配字号；
            // 副行高度随 secondaryReveal 连续缩放
            val entryCount = entryIndices.size
            val contentHeights = FloatArray(entryCount)
            val mainHeights = FloatArray(entryCount)
            for (pos in 0 until entryCount) {
                val entry = entryIndices[pos]
                val base = baseOf(entry)
                val mainH = when (pos) {
                    currentPos -> currentMainHeightPx
                    nextPos -> nextMainHeightPx
                    else -> base.mainHeightPx
                }
                val secondary = when (pos) {
                    currentPos -> currentSecondary
                    nextPos -> nextSecondary
                    else -> base.secondary
                }
                val secondaryH = if (secondary != null && secondaryRevealFraction > 0f) {
                    val fullHeight = when (pos) {
                        currentPos -> currentSecondaryHeightPx
                        nextPos -> nextSecondaryHeightPx
                        else -> base.secondaryHeightPx
                    }
                    (secondaryGapPx + fullHeight) * secondaryRevealFraction
                } else {
                    0f
                }
                mainHeights[pos] = mainH
                contentHeights[pos] = mainH + secondaryH
            }
            val prefixes = FloatArray(entryCount + 1)
            for (pos in 0 until entryCount) {
                prefixes[pos + 1] = prefixes[pos] + contentHeights[pos] +
                    if (pos < entryCount - 1) lineGapPx else 0f
            }
            val anchorTranslation = lyricScrollAnchorTranslation(
                viewportHeightPx = viewportHeightPx,
                prefixesPx = prefixes,
                contentHeightsPx = contentHeights,
                currentPos = currentPos,
                nextPos = nextPos,
                lineGapPx = lineGapPx,
                immersiveProgress = immersiveProgress
            )
            val translationBounds = lyricScrollTranslationBounds(
                viewportHeightPx = viewportHeightPx,
                prefixesPx = prefixes,
                contentHeightsPx = contentHeights
            )

            // 换句自动滚动：沿用 LyricKt 行滚动过阻尼弹簧，旧句位置连续过渡到新句居中位置
            val lineShift = remember { Animatable(0f) }
            var previousIndex by remember { mutableIntStateOf(currentIndex) }
            var previousAnchor by remember { mutableFloatStateOf(Float.NaN) }
            LaunchedEffect(currentIndex, anchorTranslation, motionEnabled) {
                val lastAnchor = previousAnchor
                if (lastAnchor.isNaN()) {
                    previousAnchor = anchorTranslation
                    previousIndex = currentIndex
                    lineShift.snapTo(0f)
                    return@LaunchedEffect
                }
                if (currentIndex != previousIndex) {
                    val intervalMs = run {
                        val from = lyrics.getOrNull(previousIndex)?.timeMs
                        val to = lyrics.getOrNull(currentIndex)?.timeMs
                        if (from != null && to != null) abs(to - from) else DefaultSweepDurationMs
                    }
                    val visibleBefore = lastAnchor + lineShift.value
                    lineShift.snapTo(visibleBefore - anchorTranslation)
                    if (motion.enabled) {
                        lineShift.animateTo(
                            targetValue = 0f,
                            animationSpec = motion.spec(
                                spring<Float>(
                                    dampingRatio = LineScrollDampingRatio,
                                    stiffness = lyricScrollStiffness(intervalMs),
                                    visibilityThreshold = 0.5f
                                )
                            )
                        )
                    } else {
                        lineShift.snapTo(0f)
                    }
                } else if (lineShift.value != 0f) {
                    lineShift.snapTo(0f)
                }
                previousIndex = currentIndex
                previousAnchor = anchorTranslation
            }

            // 竖列表手势：仅沉浸稳定态启用；只识别垂直方向（横向移动不抢占，避免和封面/翻页手势打架），
            // 命中后消费事件，优先于外层整页收起手势
            val dragOffsetState = remember { mutableFloatStateOf(0f) }
            val settleJob = remember { mutableStateOf<Job?>(null) }
            val latestAnchor = rememberUpdatedState(anchorTranslation)
            val latestMin = rememberUpdatedState(translationBounds.start)
            val latestMax = rememberUpdatedState(translationBounds.endInclusive)
            val scrollEnabled = immersiveProgress >= 0.999f && entryCount > 1
            val settleDrag: () -> Unit = {
                settleJob.value?.cancel()
                settleJob.value = scope.launch {
                    if (!motionEnabled) {
                        dragOffsetState.floatValue = 0f
                        return@launch
                    }
                    animate(
                        initialValue = dragOffsetState.floatValue,
                        targetValue = 0f,
                        initialVelocity = 0f,
                        animationSpec = motion.spec(
                            spring(
                                dampingRatio = LineScrollDampingRatio,
                                stiffness = LineScrollStiffnessMin / LineSwitchMass,
                                visibilityThreshold = 0.5f
                            )
                        )
                    ) { value, _ ->
                        dragOffsetState.floatValue = value
                    }
                }
            }
            val scrollGestureModifier = if (scrollEnabled) {
                Modifier.pointerInput(entryCount, motionEnabled) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            settleJob.value?.cancel()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val base = latestAnchor.value + lineShift.value
                            val target = (base + dragOffsetState.floatValue + dragAmount)
                                .coerceIn(latestMin.value, latestMax.value)
                            dragOffsetState.floatValue = target - base
                        },
                        onDragEnd = { settleDrag() },
                        onDragCancel = { settleDrag() }
                    )
                }
            } else {
                Modifier
            }

            val totalTranslation = anchorTranslation + lineShift.value + dragOffsetState.floatValue
            val bufferPx = with(density) { 24.dp.toPx() }
            val isRoma = secondaryMode == "roma"
            val secondaryBaseInk = secondaryColor(
                isRoma = isRoma,
                translationColor = translationColor,
                romanizationColor = romanizationColor,
                ink = ink
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .then(scrollGestureModifier)
            ) {
                for (pos in 0 until entryCount) {
                    val topPx = totalTranslation + prefixes[pos]
                    if (topPx + contentHeights[pos] < -bufferPx ||
                        topPx > viewportHeightPx + bufferPx
                    ) {
                        continue
                    }
                    val entry = entryIndices[pos]
                    val line = lyrics.getOrNull(entry)
                    val base = baseOf(entry)
                    val isCurrent = pos == currentPos
                    val isNext = pos == nextPos
                    val fontSp = when (pos) {
                        currentPos -> mainFontSize
                        nextPos -> nextFontSize
                        else -> base.fontSizeSp
                    }
                    val displayText = when (pos) {
                        currentPos -> currentDisplayText
                        nextPos -> nextDisplayText
                        else -> base.displayText
                    }
                    val isBlank = when (pos) {
                        currentPos -> currentIsBlank
                        nextPos -> nextIsBlank
                        else -> base.isBlank
                    }
                    val secondary = when (pos) {
                        currentPos -> currentSecondary
                        nextPos -> nextSecondary
                        else -> base.secondary
                    }
                    val lineDurationMs = line?.let {
                        lyricPlayDurationMs(it, lyrics.getOrNull(entry + 1))
                    } ?: 0L
                    key(entry) {
                        LyricScrollRow(
                            line = line,
                            displayText = displayText,
                            isBlank = isBlank,
                            isCurrent = isCurrent,
                            isNext = isNext,
                            fontSp = fontSp,
                            mainHeightPx = mainHeights[pos],
                            secondary = secondary,
                            secondaryFontSp = fontSp * SecondaryFontScale,
                            secondaryReveal = secondaryRevealFraction,
                            secondaryInk = secondaryBaseInk,
                            ink = ink,
                            lyricsFont = lyricsFont,
                            measurer = measurer,
                            layoutWidthPx = layoutWidthPx,
                            emPx = with(density) { fontSp.sp.toPx() },
                            lineDurationMs = lineDurationMs,
                            motionEnabled = motionEnabled,
                            isPlaying = isPlaying,
                            sweepFrameLoop = sweepFrameLoop,
                            plainProvider = plainLineProvider,
                            nextLineAlphaMorphProvider = nextLineAlphaMorphProvider,
                            immersiveProgress = immersiveProgress,
                            currentPositionProvider = currentPositionProvider,
                            clickEnabled = lyricClickEnabled && !isBlank && line != null,
                            onLyricClick = onLyricClick,
                            modifier = Modifier
                                .offset {
                                    IntOffset(horizontalPaddingPx.roundToInt(), topPx.roundToInt())
                                }
                                .width(contentWidth)
                        )
                    }
                }
            }
        }
    }
}

private data class LyricListBaseLine(
    val displayText: String,
    val isBlank: Boolean,
    val fontSizeSp: Float,
    val mainHeightPx: Float,
    val secondary: String?,
    val secondaryHeightPx: Float
)

private fun lyricMainStyle(fontSizeSp: Float, lyricsFont: FontFamily?): TextStyle = TextStyle(
    fontSize = fontSizeSp.sp,
    lineHeight = (fontSizeSp * 1.32f).sp,
    // 对齐 olbyine-music LyricKt 的行重：当前句 700，背景句 500
    fontWeight = FontWeight.Bold,
    fontFamily = lyricsFont,
    letterSpacing = 0.sp
)

private fun lyricSecondaryStyle(fontSizeSp: Float, lyricsFont: FontFamily?): TextStyle = TextStyle(
    fontSize = fontSizeSp.sp,
    lineHeight = (fontSizeSp * 1.35f).sp,
    fontFamily = lyricsFont,
    letterSpacing = 0.sp
)

private fun lyricSingleLineHeightPx(
    text: String,
    fontSizeSp: Float,
    fontWeight: FontWeight,
    fontFamily: FontFamily?,
    layoutWidthPx: Float,
    measurer: TextMeasurer
): Float = measurer.measure(
    text = text,
    style = TextStyle(
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.32f).sp,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = 0.sp
    ),
    overflow = TextOverflow.Clip,
    softWrap = false,
    maxLines = 1,
    constraints = Constraints(maxWidth = layoutWidthPx.toInt().coerceAtLeast(1))
).size.height.toFloat().coerceAtLeast(1f)

private fun computeBaseLyricLine(
    line: LyricLine?,
    visibleWidth: Dp,
    visibleHeight: Dp,
    horizontalPadding: Dp,
    contentWidthPx: Float,
    density: Density,
    measurer: TextMeasurer,
    lyricsFont: FontFamily?,
    fontSizeSetting: Int,
    fontScale: Float,
    secondaryMode: String
): LyricListBaseLine {
    val rawText = line?.text?.ifBlank { "♪" } ?: "♪"
    val isBlank = line == null || line.text.isBlank()
    val metrics = computeLyricLayoutMetrics(
        text = rawText,
        visibleWidth = visibleWidth,
        visibleHeight = visibleHeight,
        horizontalPadding = horizontalPadding,
        density = density,
        measurer = measurer,
        lyricsFont = lyricsFont,
        fontSizeSetting = fontSizeSetting,
        fontScale = fontScale,
        maxLines = 1,
        charsPerLine = 0,
        fixedMainFontSp = null
    )
    val mainHeightPx = if (isBlank) {
        with(density) { (metrics.fontSizeSp * 1.32f).sp.toPx() }
    } else {
        lyricSingleLineHeightPx(
            text = metrics.displayText.ifBlank { rawText },
            fontSizeSp = metrics.fontSizeSp,
            fontWeight = FontWeight.Bold,
            fontFamily = lyricsFont,
            layoutWidthPx = contentWidthPx,
            measurer = measurer
        )
    }
    val secondary = line?.let { secondaryText(it, secondaryMode) }
    val secondaryHeightPx = if (secondary != null) {
        lyricBlockHeightPx(
            text = secondary,
            style = lyricSecondaryStyle(metrics.fontSizeSp * SecondaryFontScale, lyricsFont),
            layoutWidthPx = contentWidthPx,
            maxLines = 2,
            measurer = measurer
        ).toFloat()
    } else {
        0f
    }
    return LyricListBaseLine(
        displayText = metrics.displayText.ifBlank { rawText },
        isBlank = isBlank,
        fontSizeSp = metrics.fontSizeSp,
        mainHeightPx = mainHeightPx,
        secondary = secondary,
        secondaryHeightPx = secondaryHeightPx
    )
}

@Composable
private fun LyricScrollRow(
    line: LyricLine?,
    displayText: String,
    isBlank: Boolean,
    isCurrent: Boolean,
    isNext: Boolean,
    fontSp: Float,
    mainHeightPx: Float,
    secondary: String?,
    secondaryFontSp: Float,
    secondaryReveal: Float,
    secondaryInk: Color,
    ink: Color,
    lyricsFont: FontFamily?,
    measurer: TextMeasurer,
    layoutWidthPx: Float,
    emPx: Float,
    lineDurationMs: Long,
    motionEnabled: Boolean,
    isPlaying: Boolean,
    sweepFrameLoop: Boolean,
    plainProvider: (() -> Float)?,
    nextLineAlphaMorphProvider: (() -> Float)?,
    immersiveProgress: Float,
    currentPositionProvider: () -> Long,
    clickEnabled: Boolean,
    onLyricClick: (LyricLine) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    // 首次进入组合也从 0 起跳：新当前句（含远距离跳句首次出现的行）仍保留墨色淡入
    val active = remember { Animatable(0f) }
    LaunchedEffect(isCurrent, motionEnabled) {
        val target = if (isCurrent) 1f else 0f
        if (!motionEnabled) {
            active.snapTo(target)
        } else {
            active.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = if (isCurrent) LineInkEnterMs else LineInkExitMs,
                    easing = LineEaseOutEasing
                )
            )
        }
    }
    val activeFraction = active.value.coerceIn(0f, 1f)
    val scale = LineInactiveScale + (1f - LineInactiveScale) * activeFraction
    val mainStyle = remember(fontSp, lyricsFont) { lyricMainStyle(fontSp, lyricsFont) }
    val plainInactiveFactor = when {
        isNext && nextLineAlphaMorphProvider != null -> {
            val p = nextLineAlphaMorphProvider().coerceIn(0f, 1f)
            0.55f + (InactiveLineAlpha - 0.55f) * p
        }
        isNext -> InactiveLineAlpha
        isCurrent -> InactiveLineAlpha
        else -> InactiveLineAlpha * immersiveProgress
    }
    val frameTick = remember { mutableLongStateOf(0L) }
    val positionState = rememberUpdatedState(currentPositionProvider)
    val durationMs = lineDurationMs.takeIf { it > 0L } ?: DefaultSweepDurationMs
    LaunchedEffect(
        isCurrent,
        isPlaying,
        motionEnabled,
        sweepFrameLoop,
        line?.timeMs,
        line?.text,
        displayText,
        durationMs
    ) {
        val current = line ?: return@LaunchedEffect
        if (!shouldRunLyricSweepFrameLoop(isCurrent, isPlaying, motionEnabled, sweepFrameLoop)) {
            return@LaunchedEffect
        }
        while (true) {
            val finished = withFrameNanos { frameNanos ->
                frameTick.longValue = frameNanos
                positionState.value() - current.timeMs >= durationMs
            }
            if (finished) break
        }
    }
    val mainHeightDp = with(density) { mainHeightPx.toDp() }
    val showSweep = !isBlank && line != null && (isCurrent || activeFraction > 0.001f)
    val clickModifier = if (clickEnabled && line != null) {
        Modifier.pressable(MelodiaPress.None) { onLyricClick(line) }
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(clickModifier),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(mainHeightDp),
            contentAlignment = Alignment.Center
        ) {
            if (isBlank) {
                val blankAlphaFactor = if (isCurrent) activeFraction else plainInactiveFactor
                LyricDynamicEllipsis(
                    color = ink.copy(
                        alpha = ink.alpha * LyricEllipsisAlpha * blankAlphaFactor
                    ),
                    isPlaying = isPlaying,
                    height = mainHeightDp,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                // 非当前句底层：整句静态绘制，随当前句进退场淡入/淡出
                Text(
                    text = displayText,
                    fontSize = fontSp.sp,
                    lineHeight = (fontSp * 1.32f).sp,
                    fontFamily = lyricsFont,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp,
                    color = ink.copy(alpha = ink.alpha * plainInactiveFactor),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = 1f - activeFraction }
                )
                if (showSweep && line != null) {
                    SweepLyricLine(
                        line = if (displayText != line.text) line.copy(text = displayText) else line,
                        lineDurationMs = lineDurationMs,
                        measurer = measurer,
                        style = mainStyle,
                        ink = ink,
                        emPx = emPx,
                        motionEnabled = motionEnabled,
                        frameTick = { frameTick.longValue },
                        positionProvider = { positionState.value() },
                        inkAlpha = { activeFraction },
                        layoutWidthPx = layoutWidthPx,
                        maxLines = 1,
                        maxCharsPerLine = 0,
                        plainProvider = plainProvider,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        if (secondary != null && secondaryReveal > 0f) {
            Spacer(modifier = Modifier.height(6.dp * secondaryReveal))
            val secondaryLayerAlpha = (
                InactiveLineAlpha * immersiveProgress +
                    (1f - InactiveLineAlpha * immersiveProgress) * activeFraction
                ) * secondaryReveal
            Text(
                text = secondary,
                fontSize = secondaryFontSp.sp,
                lineHeight = (secondaryFontSp * 1.35f).sp,
                fontFamily = lyricsFont,
                letterSpacing = 0.sp,
                color = secondaryInk,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val scaledHeight = (placeable.height * secondaryReveal)
                            .roundToInt()
                            .coerceAtLeast(0)
                        layout(placeable.width, scaledHeight) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .graphicsLayer { alpha = secondaryLayerAlpha }
            )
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
    frameTick: () -> Long,
    positionProvider: () -> Long,
    inkAlpha: () -> Float,
    layoutWidthPx: Float,
    maxLines: Int,
    maxCharsPerLine: Int,
    plainProvider: (() -> Float)?,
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
    Box(
        modifier = modifier.fillMaxWidth().height(height)
    ) {
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    // 每帧刷新只读心跳，保证绘制阶段按刷新率重算逐字进度，不触发重组
                    @Suppress("UNUSED_VARIABLE")
                    val tickRead = frameTick()
                    val plainness = (plainProvider?.invoke() ?: 0f).coerceIn(0f, 1f)
                    val k = inkAlpha().coerceIn(0f, 1f)
                    val elapsedMs = (positionProvider() - line.timeMs).toDouble()
                    val darkInk = ink.copy(alpha = ink.alpha * UnsungAlpha)
                    val brightInk = ink.copy(
                        alpha = ink.alpha * (UnsungAlpha + (1f - UnsungAlpha) * k)
                    )
                    val brightOverlay = ink.copy(alpha = ink.alpha * k)
                    val blockTop = (size.height - model.blockHeight) / 2f

                    // 唱片架迷你歌词：整句静态绘制，无逐字流光/逐词强调/辉光/上浮；
                    // 折行后同样按行独立水平居中，与沉浸共用同一中心轴
                    if (plainness >= 0.999f) {
                        for (glyph in model.glyphs) {
                            val glyphLayout = glyph.layout ?: continue
                            val lineLeft = centeredLyricLineLeft(
                                containerWidthPx = size.width,
                                lineWidthPx = model.lineWidths[glyph.lineIndex]
                            )
                            drawGlyph(
                                layout = glyphLayout,
                                tx = lineLeft + glyph.x,
                                ty = blockTop + glyph.y,
                                scale = 1f,
                                color = brightInk
                            )
                        }
                        return@drawBehind
                    }

                    // 以下逐字扫光/强调/辉光逻辑与基线 0e0b6c7d 保持一致；折行后仅把进度轴改为文本流坐标，
                    // 每行各自水平居中，行内按 lineLeft 摆放。
                    val sample = if (motionEnabled) model.track?.sample(elapsedMs.toLong()) else null
                    val feather = model.featherPx
                    val halfFeather = feather * 0.5f
                    val center = when {
                        !motionEnabled -> model.flowWidth + feather
                        sample != null -> sample.distance + sample.featherOffset * feather
                        else -> model.flowWidth + feather
                    }
                    val fadeLeft = center - halfFeather
                    val fadeRight = center + halfFeather
                    val allSwept = !motionEnabled || fadeLeft >= model.flowWidth
                    val lineLeft = FloatArray(model.lineCount) {
                        centeredLyricLineLeft(containerWidthPx = size.width, lineWidthPx = model.lineWidths[it])
                    }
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
                            val scale = 1f + (frame.scale - 1f) * emphasisWeight
                            val tx = lineLeft[glyph.lineIndex] + glyph.x +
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
                                    totalCharacters = group.count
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
                        val drawX = lineLeft[glyph.lineIndex] + tx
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

// 下一句预览字号：直接使用下一句按自身文本与可用宽度算出的字号，不再与当前句按比例或 min 联动；
// 没有下一句时回落到当前句字号仅用于占位
internal fun resolvePreviewLyricFontSize(
    currentFontSizeSp: Float,
    nextOwnFontSizeSp: Float?
): Float = nextOwnFontSizeSp ?: currentFontSizeSp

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
    val displayText: String = ""
)

// 单行歌词每行的水平左边：统一以容器中心轴居中
internal fun centeredLyricLineLeft(containerWidthPx: Float, lineWidthPx: Float): Float =
    (containerWidthPx - lineWidthPx) / 2f

internal data class LyricFitResult(
    val fontSizeSp: Float,
    val wrapWidthPx: Float,
    val lineCount: Int = 1,
    // 触到最小字号后单行是否仍超宽；超宽时由调用方在行内省略，绝不再折行
    val fitsSingleLine: Boolean = true
)

// 先测宽再定字号：用实测单行宽度判断整句能否在当前可用宽度单行放下；
// 超宽时按实测比例逐步降低字号，直到单行放下或触到 minFontSp；
// 触到下限仍超宽时也不折行，返回 fitsSingleLine=false 交由行内省略处理。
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
            return LyricFitResult(
                fontSizeSp = size,
                wrapWidthPx = widthPx,
                lineCount = 1,
                fitsSingleLine = true
            )
        }
        if (size <= minSp + 0.01f) break
        // 按实测宽度比例收缩到刚好放下的字号（与实测联动，不用经验系数）；并保证至少下降一小步避免死循环
        val ratio = (widthPx / singleLineWidth.coerceAtLeast(0.01f)).coerceIn(0f, 0.999f)
        val next = (size * ratio).coerceAtMost(size - 0.25f).coerceAtLeast(minSp)
        size = next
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

// 单行超宽时的行内处理：按字素簇（BreakIterator，避免裁掉半个 emoji/组合字）截断并追加省略号，
// 保证结果仍为一行且每个可见字符完整；宽度探测由调用方注入，便于纯单测覆盖
internal fun ellipsizeLyricText(
    text: String,
    maxWidthPx: Float,
    widthOf: (String) -> Float,
    ellipsis: String = "…"
): String {
    if (text.isEmpty()) return text
    if (widthOf(text) <= maxWidthPx + 0.5f) return text
    if (widthOf(ellipsis) > maxWidthPx + 0.5f) return ellipsis
    val breaker = BreakIterator.getCharacterInstance()
    breaker.setText(text)
    val ends = ArrayList<Int>()
    var start = breaker.first()
    var end = breaker.next()
    while (end != BreakIterator.DONE) {
        ends += end
        start = end
        end = breaker.next()
    }
    if (ends.isEmpty()) return ellipsis
    var lo = 0
    var hi = ends.size - 1
    var best = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val candidate = text.substring(0, ends[mid]) + ellipsis
        if (widthOf(candidate) <= maxWidthPx + 0.5f) {
            best = ends[mid]
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    val prefix = if (best <= 0) "" else text.substring(0, best).trimEnd()
    return if (prefix.isEmpty()) ellipsis else prefix + ellipsis
}

// 歌词竖列表锚点位移：content 顶部相对视口顶部的 translationY。
// immersiveProgress=0 时居中「当前句+行距+下一句」整块（与唱片架迷你歌词基线一致），
// =1 时居中当前句；中间值线性插值，形态过渡期间不跳变。
internal fun lyricScrollAnchorTranslation(
    viewportHeightPx: Float,
    prefixesPx: FloatArray,
    contentHeightsPx: FloatArray,
    currentPos: Int,
    nextPos: Int,
    lineGapPx: Float,
    immersiveProgress: Float
): Float {
    if (currentPos !in contentHeightsPx.indices) return 0f
    val currentHeight = contentHeightsPx[currentPos]
    val hasNext = nextPos in contentHeightsPx.indices
    val blockHeight = currentHeight + if (hasNext) lineGapPx + contentHeightsPx[nextPos] else 0f
    val blockCenterOffset = blockHeight / 2f
    val currentCenterOffset = currentHeight / 2f
    val p = immersiveProgress.coerceIn(0f, 1f)
    val centerOffset = blockCenterOffset + (currentCenterOffset - blockCenterOffset) * p
    return viewportHeightPx / 2f - (prefixesPx[currentPos] + centerOffset)
}

// 竖列表可滚动范围：任意一句居中都不把所有内容拖出可视区；返回值满足 start <= endInclusive
internal fun lyricScrollTranslationBounds(
    viewportHeightPx: Float,
    prefixesPx: FloatArray,
    contentHeightsPx: FloatArray
): ClosedFloatingPointRange<Float> {
    val count = contentHeightsPx.size
    if (count == 0) return 0f..0f
    val maxTranslation = viewportHeightPx / 2f - (prefixesPx[0] + contentHeightsPx[0] / 2f)
    val minTranslation = viewportHeightPx / 2f -
        (prefixesPx[count - 1] + contentHeightsPx[count - 1] / 2f)
    return minTranslation..maxTranslation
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
    text,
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

// 换句滚动距离：按该句在真实折行结果下的块高取值（1 行与 3 行之间也对称）
private fun lyricBlockHeightPx(
    text: String?,
    style: TextStyle,
    layoutWidthPx: Float,
    maxLines: Int,
    measurer: TextMeasurer
): Int {
    if (text == null) return 1
    val lineLimit = maxLines.coerceAtLeast(1)
    return measurer.measure(
        text = text,
        style = style,
        overflow = TextOverflow.Clip,
        softWrap = lineLimit > 1,
        maxLines = lineLimit,
        constraints = Constraints(maxWidth = layoutWidthPx.toInt().coerceAtLeast(1))
    ).size.height.coerceAtLeast(1)
}

// 按当前可见宽度 + 当前句实际字宽算字号：单行自适应、绝不折行；
// 缩到最小字号仍超宽时按字素簇省略（保证可读且不裁掉半截字）。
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
    val ignoredLegacyLineOptions = maxLines to charsPerLine
    val scanText = text.ifBlank { "♪" }
    if (visibleWidth <= 0.dp || visibleHeight <= 0.dp) {
        val fallbackWidth = with(density) {
            (visibleWidth - horizontalPadding * 2).toPx().coerceAtLeast(1f)
        }
        return LyricLayoutMetrics(fixedMainFontSp ?: 22f, fallbackWidth, 1, scanText)
    }
    val contentWidth = (visibleWidth - horizontalPadding * 2).coerceAtLeast(1.dp)
    val contentWidthPx = with(density) { contentWidth.toPx().coerceAtLeast(1f) }
    fun measureWidth(probeText: String, fontSizeSp: Float): Float = measurer.measure(
        text = probeText,
        style = TextStyle(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.32f).sp,
            fontWeight = FontWeight.Bold,
            fontFamily = lyricsFont,
            letterSpacing = 0.sp
        ),
        overflow = TextOverflow.Clip,
        softWrap = false,
        maxLines = 1
    ).size.width.toFloat().coerceAtLeast(1f)
    if (fixedMainFontSp != null) {
        // 唱片架迷你歌词：字号固定，不随歌词长短/可用高度变化；超宽同样单行省略
        val display = ellipsizeLyricText(scanText, contentWidthPx, { probe ->
            measureWidth(probe, fixedMainFontSp)
        })
        return LyricLayoutMetrics(fixedMainFontSp, contentWidthPx, 1, display)
    }
    val settingScale = (fontSizeSetting / 22f) * fontScale
    val widthCap = contentWidth.value * LyricShortLineMaxWidthFraction * settingScale
    val heightCap = visibleHeight.value * LyricShortLineMaxHeightFraction * settingScale
    // 沉浸歌词可读性下限 20sp；唱片架迷你歌词走 fixedMainFontSp 固定字号
    val minFontSp = maxOf(LyricMinFontSp, ImmersiveLyricMinFontSp)
    val maxFontSp = minOf(widthCap, heightCap).coerceAtLeast(minFontSp)
    // 单行测宽：用真实 TextMeasurer（真实 density/字体，与最终绘制同一 TextStyle）测量整句、不换行不裁剪
    val measureSingleLineWidthPx: (String, Float) -> Float = { probeText, fontSizeSp ->
        measureWidth(probeText, fontSizeSp)
    }
    val fit = fitImmersiveLyricSize(
        text = scanText,
        contentWidthPx = contentWidthPx,
        maxFontSp = maxFontSp,
        minFontSp = minFontSp,
        measureSingleLineWidthPx = measureSingleLineWidthPx
    )
    val display = if (fit.fitsSingleLine) {
        scanText
    } else {
        ellipsizeLyricText(scanText, contentWidthPx, { probe ->
            measureSingleLineWidthPx(probe, fit.fontSizeSp)
        })
    }
    return LyricLayoutMetrics(
        fontSizeSp = fit.fontSizeSp,
        wrapWidthPx = fit.wrapWidthPx,
        lineCount = 1,
        displayText = display
    )
}

// 只取字号的上层调用方（唱片架迷你歌词缩放基准）：与 Stage 共用同一套折行/缩字号逻辑
// 逐字扫光帧循环门槛：唱片架迷你歌词（sweepFrameLoop=false）不做 60fps 无效重绘
internal fun shouldRunLyricSweepFrameLoop(
    isCurrentSlot: Boolean,
    isPlaying: Boolean,
    motionEnabled: Boolean,
    sweepFrameLoop: Boolean
): Boolean = isCurrentSlot && isPlaying && motionEnabled && sweepFrameLoop

internal fun computeLyricMainFontSize(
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
    charsPerLine: Int = 0,
    fixedMainFontSp: Float? = null
): Float = computeLyricLayoutMetrics(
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
).fontSizeSp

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
// 动态字号：短句用可见宽高共同约束字号上限，避免一两个字被过度放大；
// 长句用真实整句单行测宽逐步缩小字号，只有缩到 20sp 仍放不下才折行；当前句与下一句各自独立适配
private const val LyricShortLineMaxWidthFraction = 0.17f
private const val LyricShortLineMaxHeightFraction = 0.105f
private const val LyricMinFontSp = 12f

// 全屏沉浸歌词最小字号
internal const val ImmersiveLyricMinFontSp = 20f
internal const val NextFontScale = 0.72f
private const val SecondaryFontScale = 0.45f
private const val DefaultSweepDurationMs = 3000L
// 行间距与字号等比：16dp / 38sp ≈ 0.42，唱片架迷你歌词与沉浸大字共用同一公式，
// 过渡中行距随插值字号按比例连续变化，不再有固定下限造成两端行距不一致
private const val LineGapRatio = 0.42f

internal fun lyricLineGapDp(mainFontSp: Float, density: Density): Dp =
    with(density) { (mainFontSp * LineGapRatio).sp.toDp() }

// 同一句歌词在唱片架/沉浸两种形态间的字号插值：过渡只按同一进度切换排版参数，不切换文本渲染节点
internal fun lyricMorphFontSp(
    shelfFontSp: Float,
    immersiveFontSp: Float,
    morphProgress: Float
): Float {
    val p = morphProgress.coerceIn(0f, 1f)
    return shelfFontSp + (immersiveFontSp - shelfFontSp) * p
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
)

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
    val fullLayout = measurer.measure(
        text = text,
        style = style,
        overflow = TextOverflow.Clip,
        softWrap = lineLimit > 1,
        maxLines = lineLimit,
        constraints = Constraints(maxWidth = wrapWidthPx.toInt().coerceAtLeast(1))
    )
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
