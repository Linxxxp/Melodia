package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.rememberQueueItemCoverUrl
import com.lin0721.linmusic.core.ui.components.AntiFlickerCoverImage
import com.lin0721.linmusic.core.ui.components.PlayingEqualizerBars
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.feature.podcast.domain.PodcastProgressEntry
import com.lin0721.linmusic.feature.podcast.domain.formatQueuePodcastMeta
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// 3D cover flow 的几何全部以封面边长为单位，取自参考仓库 vynody 的专辑 3D cover flow
// （lib/pages/cover_flow/album_3d_cover_flow_view.dart）：
// 相邻项中心距 0.70，再往外每项加 0.38；中心项不旋转，两侧按距离最多转到 58.4°（1.02 rad）；
// 缩放 1.06 → 0.90，再往外每项收 0.08（下限 0.58）；透视强度等价于相机距离 = 封面边长 × 1.48，
// 卡片与屏幕一起变大时透视比例不变
private const val COVER_FLOW_FIRST_GAP_RATIO = 0.70f
private const val COVER_FLOW_STEP_GAP_RATIO = 0.38f
private const val COVER_FLOW_RANGE_RATIO = 0.44f
private const val COVER_FLOW_MAX_ROTATION_DEG = 58.4f
private const val COVER_FLOW_CENTER_SCALE = 1.06f
private const val COVER_FLOW_NEIGHBOR_SCALE = 0.90f
private const val COVER_FLOW_SCALE_DECAY = 0.08f
private const val COVER_FLOW_MIN_SCALE = 0.58f
private const val COVER_FLOW_CAMERA_RATIO = 1.48f

// 卡片 = 封面 + 下方 40% 高的倒影，与参考一致
private const val COVER_FLOW_CARD_HEIGHT_RATIO = 1.4f
private const val COVER_FLOW_REFLECTION_RATIO = 0.4f

// 拖动一页所需的位移同样以封面边长为单位；松手按速度决定是否再翻一项
private const val COVER_FLOW_DRAG_RATIO = 0.70f
private const val COVER_FLOW_DRAG_OVERSHOOT = 0.4f
private const val COVER_FLOW_SETTLE_MS = 350
private const val COVER_FLOW_FLING_THRESHOLD_DP = 200f

private val CoverFlowCorner = 14.dp
// easeOutCubic：与参考的 350ms 落位曲线一致
private val CoverFlowSettleEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

// 播放列表的 3D cover flow：中心项即当前聚焦项，点中心项从该位置开始播放，点两侧项先把该项移到中心。
// 队列可能有上千首，只组合视口范围内的若干项
@Composable
internal fun PlayQueueCoverFlow(
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    onPlayAtIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (queue.isEmpty()) return
    val lastIndex = queue.lastIndex
    val motion = LocalUiMotion.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableFloatStateOf(currentIndex.coerceIn(0, lastIndex).toFloat()) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val settleSpec = motion.tween<Float>(COVER_FLOW_SETTLE_MS, easing = CoverFlowSettleEasing)

    // 队列被反转或整体换掉后重新落到当前播放项；进度推进（只有 currentIndex 变）时不动用户的手动浏览位置
    LaunchedEffect(queue.size, queue.firstOrNull()?.songId, queue.lastOrNull()?.songId) {
        settleJob?.cancel()
        page = currentIndex.coerceIn(0, lastIndex).toFloat()
    }
    LaunchedEffect(lastIndex) {
        page = page.coerceIn(0f, lastIndex.toFloat())
    }

    val accent = MelodiaColors.Accent
    Column(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val coverSize = minOf(maxWidth * 0.56f, maxHeight * 0.66f).coerceIn(72.dp, 320.dp)
            val density = LocalDensity.current
            val coverPx = with(density) { coverSize.toPx() }
            val cardTop = ((maxHeight - coverSize * COVER_FLOW_CARD_HEIGHT_RATIO) / 2).coerceAtLeast(0.dp)
            val centeredLeft = (maxWidth - coverSize) / 2

            fun settleTo(target: Float, velocityPxPerSec: Float) {
                settleJob?.cancel()
                val clamped = target.coerceIn(0f, lastIndex.toFloat())
                if (!motion.enabled) {
                    page = clamped
                    return
                }
                settleJob = scope.launch {
                    animate(
                        initialValue = page,
                        targetValue = clamped,
                        initialVelocity = velocityPxPerSec / (coverPx * COVER_FLOW_DRAG_RATIO),
                        animationSpec = settleSpec
                    ) { value, _ -> page = value }
                }
            }

            val dragState = rememberDraggableState { delta ->
                settleJob?.cancel()
                page = (page - delta / (coverPx * COVER_FLOW_DRAG_RATIO))
                    .coerceIn(-COVER_FLOW_DRAG_OVERSHOOT, lastIndex + COVER_FLOW_DRAG_OVERSHOOT)
            }

            // 视口外的不组合：按中心距推算可见范围
            val visibleRange = ceil((maxWidth.value / 2f) / (coverSize.value * COVER_FLOW_RANGE_RATIO))
                .toInt()
                .coerceIn(4, 14)
            val firstVisible = floor(page - visibleRange).toInt().coerceIn(0, lastIndex)
            val lastVisible = ceil(page + visibleRange).toInt().coerceIn(0, lastIndex)
            // 自远向近绘制，中心项最后画、自然压住两侧
            val drawOrder = (firstVisible..lastVisible).sortedByDescending { abs(it - page) }
            // 屏幕边缘的淡出区间：卡片中心越过 fadeStart 开始二次淡出，超出 fadeEnd 完全透明
            val edgeFadeStart = maxWidth.value / 2f - 80f
            val edgeFadeEnd = edgeFadeStart + 80f + coverSize.value * 0.5f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = 0.10f), Color.Transparent),
                                center = Offset(size.width / 2f, size.height * 0.42f),
                                radius = size.minDimension * 0.72f
                            )
                        )
                    }
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        onDragStopped = { velocity ->
                            val threshold = COVER_FLOW_FLING_THRESHOLD_DP * density.density
                            val step = when {
                                velocity < -threshold -> 1
                                velocity > threshold -> -1
                                else -> 0
                            }
                            val nearest = if (step != 0) page + step else page
                            settleTo(nearest.roundToInt().toFloat(), velocity)
                        }
                    )
            ) {
                drawOrder.forEach { index ->
                    val delta = index - page
                    val distance = abs(delta)
                    val side = if (delta < 0f) -1f else 1f
                    val gapUnits = if (distance <= 1f) {
                        distance * COVER_FLOW_FIRST_GAP_RATIO
                    } else {
                        COVER_FLOW_FIRST_GAP_RATIO + (distance - 1f) * COVER_FLOW_STEP_GAP_RATIO
                    }
                    val offsetDp = side * gapUnits * coverSize.value

                    // 与参考一致：中心不转，两侧按距离线性转到最大角度，超过一项后不再继续转。
                    // 右侧项的正角度让外侧边缘后退（Compose 的 rotationY 正角把左边缘拉近），
                    // 左右两列因此向中心收拢而不是向外翻开
                    val rotationDeg = COVER_FLOW_MAX_ROTATION_DEG * delta.coerceIn(-1f, 1f)
                    val scale = if (distance <= 1f) {
                        COVER_FLOW_CENTER_SCALE - distance * (COVER_FLOW_CENTER_SCALE - COVER_FLOW_NEIGHBOR_SCALE)
                    } else {
                        (COVER_FLOW_NEIGHBOR_SCALE - (distance - 1f) * COVER_FLOW_SCALE_DECAY)
                            .coerceIn(COVER_FLOW_MIN_SCALE, COVER_FLOW_CENTER_SCALE)
                    }

                    // 越远越淡；再按卡片中心到视口边缘的距离做一次二次淡出，避免卡片在屏幕边被硬切
                    var alpha = (1f - (distance - 1f) * 0.05f).coerceIn(0.55f, 1f)
                    val distanceToCenter = abs(offsetDp)
                    if (distanceToCenter > edgeFadeEnd) {
                        alpha = 0f
                    } else if (distanceToCenter > edgeFadeStart) {
                        val progress = ((edgeFadeEnd - distanceToCenter) / (edgeFadeEnd - edgeFadeStart)).coerceIn(0f, 1f)
                        alpha *= progress * progress
                    }
                    if (alpha <= 0.001f) return@forEach

                    val item = queue[index]
                    key(index) {
                        CoverFlowCard(
                            item = item,
                            coverSize = coverSize,
                            isCurrent = index == currentIndex,
                            isPlaying = isPlaying,
                            cardAlpha = alpha,
                            offsetPx = with(density) { offsetDp.dp.toPx() },
                            rotationDeg = rotationDeg,
                            scale = scale,
                            cameraDistance = coverSize.value * COVER_FLOW_CAMERA_RATIO,
                            onTap = {
                                if (distance < 0.3f) {
                                    onPlayAtIndex(index)
                                } else {
                                    settleTo(index.toFloat(), 0f)
                                }
                            },
                            modifier = Modifier.offset(x = centeredLeft, y = cardTop)
                        )
                    }
                }
            }
        }

        PlayQueueFocusInfo(
            item = queue[page.roundToInt().coerceIn(0, lastIndex)],
            index = page.roundToInt().coerceIn(0, lastIndex),
            total = queue.size,
            podcastProgress = podcastProgress
        )
    }
}

// 中心项的歌名/歌手 + 队列位置，随拖动实时跟手
@Composable
private fun PlayQueueFocusInfo(
    item: QueueItem,
    index: Int,
    total: Int,
    podcastProgress: Map<Long, PodcastProgressEntry>
) {
    val podcastMeta = if (item.radioId > 0L) {
        formatQueuePodcastMeta(
            itemDurationMs = item.durationMs,
            progress = podcastProgress[item.songId]
        ).displayText
    } else {
        null
    }
    val subtitle = listOfNotNull(
        item.artist.takeIf { it.isNotBlank() },
        podcastMeta
    ).joinToString("  ·  ")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.lg, vertical = MelodiaSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = item.title,
            color = MelodiaColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = MelodiaColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(text = "  ·  ", color = MelodiaColors.TextTertiary, fontSize = 13.sp)
            }
            Text(
                text = "${index + 1} / $total",
                color = MelodiaColors.TextTertiary,
                fontSize = 13.sp
            )
        }
    }
}

// 单张卡片：封面 + 下沿倒影，整体随 cover flow 的位移/旋转/缩放一起变换
@Composable
private fun CoverFlowCard(
    item: QueueItem,
    coverSize: Dp,
    isCurrent: Boolean,
    isPlaying: Boolean,
    cardAlpha: Float,
    offsetPx: Float,
    rotationDeg: Float,
    scale: Float,
    cameraDistance: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverUrl = rememberQueueItemCoverUrl(item.coverUrl, item.songId, item.localUri)
    val shape = RoundedCornerShape(CoverFlowCorner)

    Column(
        modifier = modifier
            .size(coverSize, coverSize * COVER_FLOW_CARD_HEIGHT_RATIO)
            .graphicsLayer {
                alpha = cardAlpha
                translationX = offsetPx
                rotationY = rotationDeg
                scaleX = scale
                scaleY = scale
                this.cameraDistance = cameraDistance
            }
    ) {
        Box(
            modifier = Modifier
                .size(coverSize)
                .shadow(elevation = 18.dp, shape = shape, clip = false)
                .clip(shape)
                .pressable(MelodiaPress.Card, shape = shape) { onTap() }
                .border(width = 1.dp, color = MelodiaColors.Outline.copy(alpha = 0.35f), shape = shape)
        ) {
            AntiFlickerCoverImage(url = coverUrl, modifier = Modifier.fillMaxSize())
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MelodiaColors.Overlay.copy(alpha = 0.42f))
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                ) {
                    PlayingEqualizerBars(color = MaterialTheme.colorScheme.primary, animate = isPlaying)
                }
            }
        }
        CoverFlowReflection(coverUrl = coverUrl, coverSize = coverSize)
    }
}

// 倒影：整幅封面上下翻转后只露出下沿的 40%，再用自上而下的渐变做透明淡出（等价参考里的 ShaderMask）
@Composable
private fun CoverFlowReflection(coverUrl: String, coverSize: Dp) {
    Box(
        modifier = Modifier
            .size(coverSize, coverSize * COVER_FLOW_REFLECTION_RATIO)
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.38f),
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        Box(
            // 倒影框只有 0.4 个封面高：整幅封面按顶边对齐、跳出父约束后再上下翻转，
            // 因此只露出封面下沿（等价参考里的 OverflowBox + topCenter 对齐）
            modifier = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .size(coverSize)
                .graphicsLayer {
                    scaleY = -1f
                    transformOrigin = TransformOrigin.Center
                }
        ) {
            AntiFlickerCoverImage(url = coverUrl, modifier = Modifier.fillMaxSize())
        }
    }
}
