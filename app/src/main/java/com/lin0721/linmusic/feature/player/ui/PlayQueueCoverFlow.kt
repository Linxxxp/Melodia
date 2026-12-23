package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.rememberQueueItemCoverUrl
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// 封面流几何（对齐 vynody 的 3D cover flow 参数）
// 相邻位中心距与远端每格递进距离，均以封面边长为单位
private const val CenterGapFactor = 0.70f
private const val FarGapFactor = 0.38f
// 单格偏转角度（度），超过一格不再继续加大
private const val MaxRotationYDegrees = 58.4f
// 缩放：居中 1.06、相邻 0.90、每远一格递减 0.08，下限 0.58
private const val ScaleCenter = 1.06f
private const val ScaleNeighbor = 0.90f
private const val ScaleMin = 0.58f
private const val ScaleDropPerSlot = 0.08f
// 透视相机距离 = 封面边长 × 该系数
private const val CameraDistanceFactor = 1.48f
// 拖动系数：滑动一格对应的像素 = 封面边长 × 该系数
private const val DragPageFactor = 0.42f
// 甩动翻页阈值（dp/s）
private const val FlingThresholdDp = 90f
// 落位动画基准时长与随格数增长系数：duration = 350ms × (0.75 + min(格数, 6) × 0.2)
private const val SettleBaseDurationMs = 350f
private const val SettleStepsBase = 0.75f
private const val SettleStepFactor = 0.2f
private const val SettleMaxSteps = 6
// 整排缩放表达播放状态：暂停略收、播放略放
private const val PlayingRowScale = 1.02f
private const val PausedRowScale = 0.97f
private const val CoverCornerRadiusDp = 14
private const val CoverShadowElevationDp = 12
private const val ReflectionHeightFraction = 0.33f
private const val ReflectionVisibleSlotRange = 2
private const val InfoVisibleSlotRange = 1
private const val EdgeFadeStartInsetDp = 80f
private val SettleEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

private fun wrapIndex(slot: Int, count: Int): Int = ((slot % count) + count) % count

// 环形排布下与目标下标对应的最近槽位：取距离当前页最近的同余槽位
private fun nearestSlot(index: Int, page: Float, count: Int): Int {
    val base = page.roundToInt()
    val forward = wrapIndex(index - wrapIndex(base, count), count)
    val candidates = listOf(base + forward, base + forward - count, base + forward + count)
    return candidates.minByOrNull { abs(it - page) } ?: base
}

// 每张卡在绘制阶段用到的几何量（像素）
private class CoverFlowStageSpec(
    val coverSizePx: Float,
    val centerGapPx: Float,
    val farGapPx: Float,
    val edgeFadeStartPx: Float,
    val edgeFadeEndPx: Float,
    val cameraDistancePx: Float,
    // 旋转原点在整列（封面 + 倒影）高度上的比例，保持绕封面自身中心旋转
    val rotationOriginY: Float
)

private fun coverFlowOffsetX(delta: Float, spec: CoverFlowStageSpec): Float {
    val absD = abs(delta)
    if (absD == 0f) return 0f
    val sign = if (delta > 0f) 1f else -1f
    return if (absD <= 1f) {
        sign * absD * spec.centerGapPx
    } else {
        sign * (spec.centerGapPx + (absD - 1f) * spec.farGapPx)
    }
}

private fun coverFlowScale(absDelta: Float): Float =
    if (absDelta <= 1f) {
        ScaleCenter - absDelta * (ScaleCenter - ScaleNeighbor)
    } else {
        (ScaleNeighbor - (absDelta - 1f) * ScaleDropPerSlot).coerceAtLeast(ScaleMin)
    }

// 两侧随距离变淡，靠近屏幕边缘再按位置平方淡出
private fun coverFlowAlpha(delta: Float, offsetX: Float, spec: CoverFlowStageSpec): Float {
    val absD = abs(delta)
    var alpha = (1f - (absD - 1f) * 0.05f).coerceIn(0.55f, 1f)
    val distance = abs(offsetX)
    if (distance > spec.edgeFadeEndPx) return 0f
    if (distance > spec.edgeFadeStartPx) {
        val fade = ((spec.edgeFadeEndPx - distance) / (spec.edgeFadeEndPx - spec.edgeFadeStartPx))
            .coerceIn(0f, 1f)
        alpha *= fade * fade
    }
    return alpha
}

// 全屏播放页下的 3D cover flow 队列：环形排布、居中封面信息条、倒影与整排播放态缩放
// 变换全部在绘制阶段读取页位置，拖动与落位动画期间不触发重组，仅在跨过整格时切换可见槽位
@Composable
fun PlayQueueCoverFlow(
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    onPlayAtIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val count = queue.size
    if (count == 0) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val motion = LocalUiMotion.current
    // 页位置以槽位坐标表示，可向两侧无限延伸并按取模映射到队列下标；队列变更时重新回到当前曲目
    val page = remember(queue) { mutableFloatStateOf(currentIndex.coerceIn(0, count - 1).toFloat()) }
    // 仅在跨过整格时触发重组，用于切换参与组合的槽位
    val centerSlot by remember(queue) { derivedStateOf { floor(page.floatValue).toInt() } }
    var settleJob by remember(queue) { mutableStateOf<Job?>(null) }
    val rowScale by animateFloatAsState(
        targetValue = if (isPlaying) PlayingRowScale else PausedRowScale,
        animationSpec = motion.tween(durationMillis = 320),
        label = "queue_cover_row_scale"
    )

    fun cancelSettle() {
        settleJob?.cancel()
        settleJob = null
    }

    fun animateToSlot(targetSlot: Int) {
        cancelSettle()
        val start = page.floatValue
        if (start == targetSlot.toFloat()) return
        val steps = ceil(abs(targetSlot - start)).toInt().coerceAtLeast(1)
        val duration = (SettleBaseDurationMs * (SettleStepsBase + minOf(steps, SettleMaxSteps) * SettleStepFactor))
            .roundToInt()
        settleJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = targetSlot.toFloat(),
                animationSpec = motion.tween(durationMillis = duration, easing = SettleEasing)
            ) { value, _ ->
                page.floatValue = value
            }
            page.floatValue = targetSlot.toFloat()
        }
    }

    // 点居中卡播放，点其他卡一次落位到该卡
    val onSlotTap: (Int) -> Unit = { slot ->
        if (slot == page.floatValue.roundToInt()) {
            val index = wrapIndex(slot, count)
            if (index != currentIndex) onPlayAtIndex(index)
        } else {
            animateToSlot(slot)
        }
    }
    val onSlotTapAction by rememberUpdatedState(onSlotTap)
    val recenterAction by rememberUpdatedState<() -> Unit> {
        animateToSlot(nearestSlot(currentIndex, page.floatValue, count))
    }

    // 播放位置变化（切歌、自动下一首）后把封面流滚到对应的最近槽位
    LaunchedEffect(currentIndex, count, queue) {
        if (count == 0) return@LaunchedEffect
        val target = nearestSlot(currentIndex, page.floatValue, count)
        if (page.floatValue != target.toFloat()) {
            animateToSlot(target)
        }
    }

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val isWide = maxWidth >= 780.dp
        val targetCover = if (isWide) {
            (maxHeight * 0.46f).coerceIn(220.dp, 360.dp)
        } else {
            (maxHeight * 0.42f).coerceIn(170.dp, 280.dp)
        }
        val maxCoverByWidth = maxWidth * (if (isWide) 0.4f else 0.62f)
        val maxAllowedCover = minOf(maxCoverByWidth, (maxHeight * 0.56f).coerceAtLeast(80.dp))
        val minAllowedCover = minOf(130.dp, maxAllowedCover)
        val coverSize = targetCover.coerceIn(minAllowedCover, maxAllowedCover)
        val coverSizePx = with(density) { coverSize.toPx() }
        val columnHeight = coverSize * (1f + ReflectionHeightFraction)
        val columnHeightPx = with(density) { columnHeight.toPx() }
        val infoGap = 24.dp
        val infoHeight = 52.dp
        val contentHeight = columnHeight + infoGap + infoHeight
        val coverTop = ((maxHeight - contentHeight) / 2f).coerceAtLeast(0.dp)
        val infoTop = coverTop + columnHeight + infoGap

        val spec = remember(coverSizePx, widthPx, columnHeightPx, density) {
            CoverFlowStageSpec(
                coverSizePx = coverSizePx,
                centerGapPx = coverSizePx * CenterGapFactor,
                farGapPx = coverSizePx * FarGapFactor,
                edgeFadeStartPx = (widthPx / 2f - EdgeFadeStartInsetDp * density.density).coerceAtLeast(0f),
                edgeFadeEndPx = widthPx / 2f + coverSizePx * 0.5f,
                cameraDistancePx = coverSizePx * CameraDistanceFactor,
                rotationOriginY = (coverSizePx / 2f / columnHeightPx).coerceIn(0f, 1f)
            )
        }
        val range = (1f + (widthPx / 2f - coverSizePx * 0.2f).coerceAtLeast(0f) / (coverSizePx * FarGapFactor))
            .ceil().toInt().coerceIn(2, 5)
        val center = centerSlot
        // 单曲队列不做环形重复；近中槽位后组合，绘制时压在上层
        val coverSlots = remember(center, range, count) {
            if (count <= 1) {
                listOf(center)
            } else {
                (center - range..center + range + 1).sortedByDescending { abs(it - center - 0.5f) }
            }
        }
        val infoSlots = remember(center, count) {
            if (count <= 1) {
                listOf(center)
            } else {
                (center - InfoVisibleSlotRange..center + InfoVisibleSlotRange + 1)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count) {
                    detectTapGestures(onDoubleTap = { recenterAction() })
                }
                .pointerInput(count, coverSizePx) {
                    if (count <= 1) return@pointerInput
                    val flingThresholdPx = FlingThresholdDp.dp.toPx()
                    val dragUnitPx = (coverSizePx * DragPageFactor).coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tracker = VelocityTracker()
                        tracker.addPointerInputChange(down)
                        var overshoot = 0f
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            overshoot = over
                        } ?: return@awaitEachGesture
                        cancelSettle()
                        page.floatValue -= overshoot / dragUnitPx
                        horizontalDrag(drag.id) { change ->
                            tracker.addPointerInputChange(change)
                            page.floatValue -= change.positionChange().x / dragUnitPx
                            change.consume()
                        }
                        val velocityX = tracker.calculateVelocity().x
                        val current = page.floatValue
                        val target = if (abs(velocityX) > flingThresholdPx) {
                            (current + if (velocityX < 0f) 1f else -1f).roundToInt()
                        } else {
                            current.roundToInt()
                        }
                        animateToSlot(target)
                    }
                }
        ) {
            coverSlots.forEach { slot ->
                key(slot) {
                    CoverFlowCard(
                        slot = slot,
                        item = queue[wrapIndex(slot, count)],
                        pageProvider = { page.floatValue },
                        rowScaleProvider = { rowScale },
                        spec = spec,
                        coverSize = coverSize,
                        columnHeight = columnHeight,
                        coverTop = coverTop,
                        showReflection = abs(slot - center) <= ReflectionVisibleSlotRange,
                        onTap = onSlotTapAction
                    )
                }
            }
            infoSlots.forEach { slot ->
                key("info_$slot") {
                    CoverFlowInfo(
                        slot = slot,
                        item = queue[wrapIndex(slot, count)],
                        pageProvider = { page.floatValue },
                        rowScaleProvider = { rowScale },
                        spec = spec,
                        top = infoTop,
                        onTap = onSlotTapAction
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.CoverFlowCard(
    slot: Int,
    item: QueueItem,
    pageProvider: () -> Float,
    rowScaleProvider: () -> Float,
    spec: CoverFlowStageSpec,
    coverSize: Dp,
    columnHeight: Dp,
    coverTop: Dp,
    showReflection: Boolean,
    onTap: (Int) -> Unit
) {
    val context = LocalContext.current
    val coverUrl = rememberQueueItemCoverUrl(item.coverUrl, item.songId, item.localUri)
    val request = remember(coverUrl) {
        ImageRequest.Builder(context)
            .data(coverUrl.ifBlank { null })
            .crossfade(true)
            .build()
    }
    val currentOnTap by rememberUpdatedState(onTap)
    val shape = RoundedCornerShape(CoverCornerRadiusDp.dp)
    val corner = CoverCornerRadiusDp.dp
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset(y = coverTop)
            .width(coverSize)
            .height(columnHeight)
            .graphicsLayer {
                val delta = slot - pageProvider()
                val offsetX = coverFlowOffsetX(delta, spec)
                val scale = coverFlowScale(abs(delta)) * rowScaleProvider()
                translationX = offsetX
                rotationY = -MaxRotationYDegrees * delta.coerceIn(-1f, 1f)
                scaleX = scale
                scaleY = scale
                alpha = coverFlowAlpha(delta, offsetX, spec)
                cameraDistance = spec.cameraDistancePx
                transformOrigin = TransformOrigin(0.5f, spec.rotationOriginY)
            }
            .pointerInput(slot, spec.coverSizePx) {
                detectTapGestures(onTap = { currentOnTap(slot) })
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(coverSize)
                .shadow(CoverShadowElevationDp.dp, shape, clip = false)
        ) {
            // 裁剪与边框在离屏层内完成，旋转时边缘保持抗锯齿
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .clip(shape)
                    .background(MelodiaColors.Surface)
                    .border(1.dp, MelodiaColors.TextPrimary.copy(alpha = 0.12f), shape)
            ) {
                AsyncImage(
                    model = request,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        if (showReflection) {
            CoverReflection(
                request = request,
                coverSize = coverSize,
                corner = corner
            )
        } else {
            // 不显示倒影时也占住同高，保证旋转原点始终落在封面中心
            Spacer(Modifier.height(coverSize * ReflectionHeightFraction))
        }
    }
}

// 封面倒影：翻转的封面 + 纵向渐变遮罩，跟随封面圆角；单层离屏、不做模糊
@Composable
private fun CoverReflection(
    request: ImageRequest,
    coverSize: Dp,
    corner: Dp
) {
    val shape: Shape = RoundedCornerShape(corner)
    Box(
        modifier = Modifier
            .width(coverSize)
            .height(coverSize * ReflectionHeightFraction)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clipToBounds()
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.36f),
                        0.55f to Color.Black.copy(alpha = 0.12f),
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .requiredSize(coverSize)
                .graphicsLayer { scaleY = -1f }
                .clip(shape)
        )
    }
}

// 封面下方的歌曲信息条：独立图层，只跟随 translationX / scale / alpha，不参与 3D 旋转
@Composable
private fun BoxScope.CoverFlowInfo(
    slot: Int,
    item: QueueItem,
    pageProvider: () -> Float,
    rowScaleProvider: () -> Float,
    spec: CoverFlowStageSpec,
    top: Dp,
    onTap: (Int) -> Unit
) {
    val currentOnTap by rememberUpdatedState(onTap)
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset(y = top)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val delta = slot - pageProvider()
                val scale = coverFlowScale(abs(delta)) * rowScaleProvider()
                translationX = coverFlowOffsetX(delta, spec)
                scaleX = scale
                scaleY = scale
                alpha = (1f - abs(delta)).coerceIn(0f, 1f)
            }
            .pointerInput(slot) {
                detectTapGestures(onTap = { currentOnTap(slot) })
            }
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = item.title,
            color = MelodiaColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = item.artist,
            color = MelodiaColors.TextSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
