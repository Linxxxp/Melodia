package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// 封面上滑手势：封面最多上移 1/3 封面高度；黑胶直径 = 封面边长 × 0.85；
// 露出量/收起行程/内圈/标签字号全部按黑胶直径等比推导
internal const val COVER_SWIPE_MAX_TRAVEL_RATIO = 1f / 3f
internal const val COVER_VINYL_DIAMETER_RATIO = 0.85f
private const val COVER_SWIPE_TRIGGER_PROGRESS = 0.5f
// 黑胶开始从封面底边露出的行程进度：前一半完全藏在封面背后
internal const val COVER_VINYL_REVEAL_START_PROGRESS = 0.5f
// 未红心默认底部在 14/15 H（不触地），已红心默认底部触「地」(H)
internal const val COVER_VINYL_UNLIKED_DEFAULT_BOTTOM_NORM = 14f / 15f
internal const val COVER_VINYL_LIKED_DEFAULT_BOTTOM_NORM = 1f
private const val VINYL_LABEL_DIAMETER_RATIO = 0.44f
private const val VINYL_LABEL_TEXT_RATIO = 0.095f
private const val VINYL_LABEL_TEXT_MAX_ARC_RADIANS = PI.toFloat()
internal const val VINYL_LABEL_TEXT = "Like"
internal const val VINYL_LABEL_TEXT_LETTER_SPACING_RATIO = 0.1f
private val VinylBase = Color(0xFF0C0C10)
private val VinylHighlight = Color(0xFF2C2C35)
private val VinylGroove = Color.White.copy(alpha = 0.07f)
private val VinylLabelRed = Color(0xFFD8332C)
private val VinylLabelRing = Color(0xFFB3221C)

internal enum class CoverSwipeHeartAction { Like, Unlike }

internal fun resolveCoverSwipeHeartAction(wasLiked: Boolean): CoverSwipeHeartAction =
    if (wasLiked) CoverSwipeHeartAction.Unlike else CoverSwipeHeartAction.Like

internal fun coverSwipeProgressFromDrag(dragUpPx: Float, coverHeightPx: Float): Float {
    if (coverHeightPx <= 0f) return 0f
    val maxTravelPx = coverHeightPx * COVER_SWIPE_MAX_TRAVEL_RATIO
    if (maxTravelPx <= 0f) return 0f
    return (dragUpPx / maxTravelPx).coerceIn(0f, 1f)
}

internal fun isCoverSwipeTriggered(progress: Float): Boolean =
    progress.coerceIn(0f, 1f) >= COVER_SWIPE_TRIGGER_PROGRESS

// 倒影里的黑胶整体再往下挪黑胶直径的 1/3 再加 3dp（本体位置不动）
internal fun vinylReflectionExtraOffsetPx(coverSizePx: Float, density: Float): Float =
    coverSizePx * COVER_VINYL_DIAMETER_RATIO / 3f + 3f * density

internal data class CoverSwipeFrame(
    val progress: Float,
    val coverOffsetPx: Float,
    val vinylRevealPx: Float,
    val vinylTranslationYPx: Float,
    val reflectionOffsetPx: Float
)

private fun frameFromNormalized(
    progress: Float,
    liftNorm: Float,
    vinylTranslationNorm: Float,
    coverHeightPx: Float
): CoverSwipeFrame {
    val height = coverHeightPx.coerceAtLeast(0f)
    val lift = liftNorm.coerceIn(0f, COVER_SWIPE_MAX_TRAVEL_RATIO) * height
    val translationY = vinylTranslationNorm * height
    val vinylDiameter = height * COVER_VINYL_DIAMETER_RATIO
    val verticalInset = (height - vinylDiameter).coerceAtLeast(0f) / 2f
    // 黑胶居中静止时完全被封面轮廓覆盖，露出量完全由封面位移 + 黑胶位移的几何关系决定
    val reveal = (translationY + lift - verticalInset).coerceAtLeast(0f)
    return CoverSwipeFrame(
        progress = progress,
        coverOffsetPx = lift,
        vinylRevealPx = reveal,
        vinylTranslationYPx = translationY,
        reflectionOffsetPx = lift
    )
}

// CoverVinylLayer 把黑胶居中放在封面盒里，中心静止时底部在 (1 + 0.85) / 2 H = 0.925H；
// 所有黑胶位置统一用「底部 y 坐标 / H」推导，再换算回相对居中位置的 translationY
private fun centeredVinylBottomNorm(): Float =
    (1f + COVER_VINYL_DIAMETER_RATIO) / 2f

internal fun vinylBottomNorm(progress: Float, liked: Boolean): Float {
    val p = progress.coerceIn(0f, 1f)
    val liftNorm = p * COVER_SWIPE_MAX_TRAVEL_RATIO
    return if (liked) {
        // 已红心：默认底部触地；前半程黑胶不动靠封面移开露出，
        // 后半程随封面上移（速度补偿封面位移）直到最大行程完全缩回封面背后
        if (p <= COVER_VINYL_REVEAL_START_PROGRESS) {
            COVER_VINYL_LIKED_DEFAULT_BOTTOM_NORM
        } else {
            val t = (p - COVER_VINYL_REVEAL_START_PROGRESS) /
                (1f - COVER_VINYL_REVEAL_START_PROGRESS)
            COVER_VINYL_LIKED_DEFAULT_BOTTOM_NORM - t * COVER_SWIPE_MAX_TRAVEL_RATIO
        }
    } else {
        // 未红心：默认底部 14/15H；前一半行程黑胶始终在封面底边之上（完全被挡住），
        // 恰好 1/2 时底部与封面底边齐平开始露出，最大行程底部正好落到「地」(H)
        val hiddenBottomAtHalf = 1f - COVER_VINYL_REVEAL_START_PROGRESS * COVER_SWIPE_MAX_TRAVEL_RATIO
        if (p <= COVER_VINYL_REVEAL_START_PROGRESS) {
            val t = p / COVER_VINYL_REVEAL_START_PROGRESS
            COVER_VINYL_UNLIKED_DEFAULT_BOTTOM_NORM +
                (hiddenBottomAtHalf - COVER_VINYL_UNLIKED_DEFAULT_BOTTOM_NORM) * t
        } else {
            val t = (p - COVER_VINYL_REVEAL_START_PROGRESS) /
                (1f - COVER_VINYL_REVEAL_START_PROGRESS)
            hiddenBottomAtHalf + (COVER_VINYL_LIKED_DEFAULT_BOTTOM_NORM - hiddenBottomAtHalf) * t
        }
    }
}

private fun vinylTranslationNorm(progress: Float, liked: Boolean): Float =
    vinylBottomNorm(progress, liked) - centeredVinylBottomNorm()

// 纯映射：同一进度驱动封面位移/黑胶位移/倒影位移。
// 默认态（progress=0）黑胶居中在封面轮廓内完全不露出；
// 未红心上滑时黑胶向下滑出，已红心上滑时先露出再随封面向上收回，松手回弹后重新被封面挡住。
internal fun coverSwipeFrame(
    progress: Float,
    liked: Boolean,
    coverHeightPx: Float
): CoverSwipeFrame {
    val p = progress.coerceIn(0f, 1f)
    val liftNorm = p * COVER_SWIPE_MAX_TRAVEL_RATIO
    val translationNorm = vinylTranslationNorm(p, liked)
    return frameFromNormalized(p, liftNorm, translationNorm, coverHeightPx)
}

internal class CoverSwipeState internal constructor(
    private val scope: CoroutineScope,
    private val motionEnabled: () -> Boolean,
    initialLiked: Boolean,
    private val onLikeAction: (CoverSwipeHeartAction) -> Unit
) {
    // 单一进度值：拖拽时同步跟手，松手后由 Animatable 回弹，位移/黑胶/倒影全部读取这一个值
    private val progressState = mutableFloatStateOf(0f)
    private var visualLiked by mutableStateOf(initialLiked)
    private var dragging = false
    private var settling = false
    private var settleJob: Job? = null
    private var settleStartProgress = 0f
    private var settleStartLiftNorm = 0f
    private var settleStartTranslationNorm = 0f
    private var settleEndLiked = false

    internal val currentProgress: Float get() = progressState.floatValue

    internal fun syncLiked(liked: Boolean) {
        if (!dragging && !settling) visualLiked = liked
    }

    internal fun beginDrag() {
        settleJob?.cancel()
        settleJob = null
        settling = false
        dragging = true
        progressState.floatValue = 0f
    }

    internal fun updateDrag(value: Float) {
        progressState.floatValue = value.coerceIn(0f, 1f)
    }

    internal fun endDrag(triggered: Boolean) {
        dragging = false
        val p = progressState.floatValue.coerceIn(0f, 1f)
        val wasLiked = visualLiked
        val action = resolveCoverSwipeHeartAction(wasLiked)
        val finalLiked = if (triggered) !wasLiked else wasLiked
        val startLiftNorm = p * COVER_SWIPE_MAX_TRAVEL_RATIO
        val startTranslationNorm = vinylTranslationNorm(p, wasLiked)
        settleEndLiked = finalLiked
        visualLiked = finalLiked
        if (triggered) onLikeAction(action)
        settleJob?.cancel()
        if (p <= 0.0001f) {
            settling = false
            progressState.floatValue = 0f
            return
        }
        settleStartProgress = p
        settleStartLiftNorm = startLiftNorm
        settleStartTranslationNorm = startTranslationNorm
        settling = true
        settleJob = scope.launch {
            try {
                if (motionEnabled()) {
                    val anim = Animatable(p)
                    anim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) {
                        progressState.floatValue = value
                    }
                } else {
                    progressState.floatValue = 0f
                }
            } finally {
                settling = false
                progressState.floatValue = 0f
            }
        }
    }

    internal fun frame(coverHeightPx: Float): CoverSwipeFrame {
        val p = progressState.floatValue.coerceIn(0f, 1f)
        return if (settling && settleStartProgress > 0.0001f) {
            val t = (1f - p / settleStartProgress).coerceIn(0f, 1f)
            val endTranslationNorm = vinylTranslationNorm(0f, settleEndLiked)
            frameFromNormalized(
                progress = p,
                liftNorm = settleStartLiftNorm * (1f - t),
                vinylTranslationNorm = settleStartTranslationNorm +
                    (endTranslationNorm - settleStartTranslationNorm) * t,
                coverHeightPx = coverHeightPx
            )
        } else {
            coverSwipeFrame(p, visualLiked, coverHeightPx)
        }
    }
}

@Composable
internal fun rememberCoverSwipeState(
    isLiked: Boolean,
    onToggleLike: () -> Unit
): CoverSwipeState {
    val scope = rememberCoroutineScope()
    val motionState = rememberUpdatedState(LocalUiMotion.current)
    val likedState = rememberUpdatedState(isLiked)
    val toggleState = rememberUpdatedState(onToggleLike)
    val state = remember(scope) {
        CoverSwipeState(
            scope = scope,
            motionEnabled = { motionState.value.enabled },
            initialLiked = likedState.value,
            onLikeAction = { action ->
                val liked = likedState.value
                if (action == CoverSwipeHeartAction.Like && !liked) {
                    toggleState.value()
                } else if (action == CoverSwipeHeartAction.Unlike && liked) {
                    toggleState.value()
                }
            }
        )
    }
    SideEffect { state.syncLiked(isLiked) }
    return state
}

// 仅识别封面区域内的向上拖拽；下滑与横滑不消费，交给页面收起和唱片架翻页
@Composable
internal fun Modifier.coverSwipeUpGesture(
    state: CoverSwipeState,
    coverHeightPx: () -> Float,
    enabled: () -> Boolean = { true },
    enabledAt: (Offset) -> Boolean = { true }
): Modifier {
    val heightState = rememberUpdatedState(coverHeightPx)
    val enabledState = rememberUpdatedState(enabled)
    val enabledAtState = rememberUpdatedState(enabledAt)
    return pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!enabledState.value() || !enabledAtState.value(down.position)) {
                return@awaitEachGesture
            }
            val startX = down.position.x
            val startY = down.position.y
            val touchSlop = viewConfiguration.touchSlop
            var dragging = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val dx = change.position.x - startX
                val dy = change.position.y - startY
                if (!dragging) {
                    if (dy < -touchSlop && abs(dy) > abs(dx)) {
                        dragging = true
                        state.beginDrag()
                        change.consume()
                        val dragUpPx = (-dy - touchSlop).coerceAtLeast(0f)
                        state.updateDrag(coverSwipeProgressFromDrag(dragUpPx, heightState.value()))
                    } else if (dy > touchSlop || abs(dx) > touchSlop) {
                        return@awaitEachGesture
                    }
                } else {
                    change.consume()
                    val dragUpPx = (-dy - touchSlop).coerceAtLeast(0f)
                    state.updateDrag(coverSwipeProgressFromDrag(dragUpPx, heightState.value()))
                }
            }
            if (dragging) {
                state.endDrag(isCoverSwipeTriggered(state.currentProgress))
            }
        }
    }
}

@Composable
internal fun CoverVinylLayer(
    coverSize: Dp,
    frameProvider: () -> CoverSwipeFrame,
    modifier: Modifier = Modifier
) {
    val diameter = coverSize * COVER_VINYL_DIAMETER_RATIO
    val textMeasurer = rememberTextMeasurer(cacheSize = 8)
    Box(
        modifier = modifier.size(coverSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(diameter)
                .graphicsLayer {
                    translationY = frameProvider().vinylTranslationYPx
                }
        ) {
            drawVinylRecord(textMeasurer)
        }
    }
}

private fun DrawScope.drawVinylRecord(textMeasurer: TextMeasurer) {
    val diameter = size.minDimension
    if (diameter <= 0f) return
    val radius = diameter / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    // 静态黑胶盘面：深色盘体 + 高光 + 同心纹路
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(VinylHighlight, VinylBase, Color(0xFF08080B)),
            center = Offset(center.x - radius * 0.28f, center.y - radius * 0.30f),
            radius = radius * 1.25f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = VinylGroove,
        radius = radius * 0.96f,
        center = center,
        style = Stroke(width = max(1f, diameter * 0.004f))
    )
    for (i in 0 until 4) {
        drawCircle(
            color = VinylGroove,
            radius = radius * (0.88f - i * 0.07f),
            center = center,
            style = Stroke(width = max(1f, diameter * 0.0035f))
        )
    }

    // 红色内圈标签
    val labelRadius = diameter * VINYL_LABEL_DIAMETER_RATIO / 2f
    drawCircle(color = VinylLabelRed, radius = labelRadius, center = center)
    drawCircle(
        color = VinylLabelRing,
        radius = labelRadius * 0.94f,
        center = center,
        style = Stroke(width = max(1f, diameter * 0.008f))
    )
    drawCircle(color = Color(0xFF09090C), radius = labelRadius * 0.14f, center = center)

    // 沿红色内圈下半圈圆弧静态排布白色 Like：字间距为字号 10% 并计入弧长，
    // 放不下时按弧长上限自动缩小字号，保证不被裁切
    val textRingRadius = labelRadius * 0.66f
    var fontSizePx = diameter * VINYL_LABEL_TEXT_RATIO
    var layouts = measureArcCharacters(textMeasurer, fontSizePx, density, fontScale)
    var totalAdvance = arcTotalAdvance(layouts, fontSizePx)
    var arcAngle = totalAdvance / textRingRadius
    // 实测宽度会受取整影响，按弧长上限迭代收束，确保最终弧长不超过下半圈
    var shrinkGuard = 0
    while (arcAngle > VINYL_LABEL_TEXT_MAX_ARC_RADIANS && fontSizePx > 1f && shrinkGuard < 6) {
        val scale = (VINYL_LABEL_TEXT_MAX_ARC_RADIANS / arcAngle).coerceAtMost(0.98f)
        fontSizePx *= scale
        layouts = measureArcCharacters(textMeasurer, fontSizePx, density, fontScale)
        totalAdvance = arcTotalAdvance(layouts, fontSizePx)
        arcAngle = totalAdvance / textRingRadius
        shrinkGuard++
    }
    // 下半圈从左下到右下顺时针排布（theta 递减），字形顶部朝向圆心保持正向可读
    var cursor = PI.toFloat() / 2f + arcAngle / 2f
    layouts.forEachIndexed { index, layout ->
        val ch = VINYL_LABEL_TEXT[index]
        val advance = if (ch == ' ') fontSizePx * 0.28f else layout.size.width.toFloat()
        val spacing = if (index < layouts.lastIndex) {
            fontSizePx * VINYL_LABEL_TEXT_LETTER_SPACING_RATIO
        } else {
            0f
        }
        val charArc = advance / textRingRadius
        val theta = cursor - charArc / 2f
        cursor -= charArc + spacing / textRingRadius
        if (ch == ' ') return@forEachIndexed
        val pos = Offset(
            x = center.x + cos(theta) * textRingRadius,
            y = center.y + sin(theta) * textRingRadius
        )
        rotate(degrees = theta * 180f / PI.toFloat() - 90f, pivot = pos) {
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f)
            )
        }
    }
}

private fun measureArcCharacters(
    measurer: TextMeasurer,
    fontSizePx: Float,
    density: Float,
    fontScale: Float
): List<TextLayoutResult> {
    val style = TextStyle(
        color = Color.White,
        fontSize = (fontSizePx / (density * fontScale)).sp,
        fontWeight = FontWeight.SemiBold
    )
    return VINYL_LABEL_TEXT.map { ch -> measurer.measure(ch.toString(), style) }
}

private fun arcTotalAdvance(
    layouts: List<TextLayoutResult>,
    fontSizePx: Float
): Float = layouts.indices.sumOf { index ->
    val ch = VINYL_LABEL_TEXT[index]
    val advance = if (ch == ' ') fontSizePx * 0.28f else layouts[index].size.width.toFloat()
    val spacing = if (index < layouts.lastIndex) {
        fontSizePx * VINYL_LABEL_TEXT_LETTER_SPACING_RATIO
    } else {
        0f
    }
    (advance + spacing).toDouble()
}.toFloat()
