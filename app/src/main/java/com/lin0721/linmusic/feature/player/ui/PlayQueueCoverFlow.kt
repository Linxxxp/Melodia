package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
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

// 拖动一页所需的位移同样以封面边长为单位；松手按速度决定是否再翻一项。
// 0.42 比参考实现的 0.70 松得多：同样的手指位移能多翻约 67%，拖动基本跟手
private const val COVER_FLOW_DRAG_RATIO = 0.42f
private const val COVER_FLOW_SETTLE_MS = 350
// 轻扫阈值同样下调（200 → 130 → 90 dp/s），小幅快扫也能翻页
private const val COVER_FLOW_FLING_THRESHOLD_DP = 90f

// 浏览时每张唱片下方的信息条：高度固定占位，出现/消失都不改变封面位置
private val CoverFlowLabelHeight = 40.dp
private const val COVER_FLOW_LABEL_FADE_MS = 160
// 信息条只挂在离中心约两项以内的卡片上，更远的项已经很小很斜，文字只剩下噪点
private const val COVER_FLOW_LABEL_MAX_DISTANCE = 2.4f

private val CoverFlowCorner = 14.dp
// easeOutCubic：与参考的 350ms 落位曲线一致
private val CoverFlowSettleEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

// 播放列表的 3D cover flow：队列按环形排布，居中槽位始终落在当前播放项上——
// 随机模式下队列会把当前项排在头部（下标 0），环形排布下它依旧出现在正中，两侧是循环相邻的曲目。
// 点中心项从该位置开始播放，点两侧项先把该项转到中心。队列可能有上千首，只组合视口范围内的若干项
@Composable
internal fun PlayQueueCoverFlow(
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    onPlayAtIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val size = queue.size
    if (size == 0) return
    val motion = LocalUiMotion.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableFloatStateOf(currentIndex.coerceAtLeast(0).toFloat()) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val settleSpec = motion.tween<Float>(COVER_FLOW_SETTLE_MS, easing = CoverFlowSettleEasing)

    // 浏览中（拖动或落位动画未结束）：每张可见唱片下方显示自己的歌名/歌手；
    // 落位后整体淡出，只留居中项的信息。开关只在拖动开始/落位结束时各切一次，不逐帧改
    var browsing by remember { mutableStateOf(false) }
    val labelAlpha = remember { Animatable(0f) }
    LaunchedEffect(browsing) {
        labelAlpha.animateTo(if (browsing) 1f else 0f, tween(COVER_FLOW_LABEL_FADE_MS))
    }

    // 队列被反转或整体换掉后重新落到当前播放项
    LaunchedEffect(size, queue.firstOrNull()?.songId, queue.lastOrNull()?.songId) {
        settleJob?.cancel()
        page = currentIndex.coerceAtLeast(0).toFloat()
    }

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
                if (!motion.enabled) {
                    page = target
                    browsing = false
                    return
                }
                settleJob = scope.launch {
                    animate(
                        initialValue = page,
                        targetValue = target,
                        initialVelocity = velocityPxPerSec / (coverPx * COVER_FLOW_DRAG_RATIO),
                        animationSpec = settleSpec
                    ) { value, _ -> page = value }
                    browsing = false
                }
            }

            // 当前播放项变化（自动切歌、在别处切歌）时把居中槽位对回它：
            // 环形排布下取离当前位置最近的等价槽位，避免转动整圈
            LaunchedEffect(currentIndex, size) {
                if (currentIndex !in 0 until size) return@LaunchedEffect
                val target = currentIndex + ((page - currentIndex) / size).roundToInt() * size
                if (abs(target - page) > 0.01f) settleTo(target.toFloat(), 0f)
            }

            val dragState = rememberDraggableState { delta ->
                settleJob?.cancel()
                page -= delta / (coverPx * COVER_FLOW_DRAG_RATIO)
            }

            // 视口外的不组合：按中心距推算可见范围
            val visibleRange = ceil((maxWidth.value / 2f) / (coverSize.value * COVER_FLOW_RANGE_RATIO))
                .toInt()
                .coerceIn(4, 14)
            val baseSlot = floor(page).toInt()
            // 同一首在环形排布下可能对应多个槽位，只保留离视口中心最近的那个
            val visibleSlots = (baseSlot - visibleRange..baseSlot + visibleRange)
                .sortedBy { abs(it - page) }
                .distinctBy { modulo(it, size) }
            // 自远向近绘制，中心项最后画、自然压住两侧
            val drawOrder = visibleSlots.sortedByDescending { abs(it - page) }
            // 屏幕边缘的淡出区间：卡片中心越过 fadeStart 开始二次淡出，超出 fadeEnd 完全透明
            val edgeFadeStart = maxWidth.value / 2f - 80f
            val edgeFadeEnd = edgeFadeStart + 80f + coverSize.value * 0.5f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        onDragStarted = { browsing = true },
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
                drawOrder.forEach { slot ->
                    val delta = slot - page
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

                    val itemIndex = modulo(slot, size)
                    val item = queue[itemIndex]
                    key(itemIndex) {
                        CoverFlowCard(
                            item = item,
                            coverSize = coverSize,
                            isCurrent = itemIndex == currentIndex,
                            isPlaying = isPlaying,
                            cardAlpha = alpha,
                            offsetPx = with(density) { offsetDp.dp.toPx() },
                            rotationDeg = rotationDeg,
                            scale = scale,
                            cameraDistance = coverSize.value * COVER_FLOW_CAMERA_RATIO,
                            // 越靠边的项字越小、越斜，再挂文字只会糊成一片：距离超过约两项就淡掉
                            labelAlpha = {
                                labelAlpha.value *
                                    (COVER_FLOW_LABEL_MAX_DISTANCE - distance).coerceIn(0f, 1f)
                            },
                            onTap = {
                                if (distance < 0.3f) {
                                    onPlayAtIndex(itemIndex)
                                } else {
                                    browsing = true
                                    settleTo(slot.toFloat(), 0f)
                                }
                            },
                            modifier = Modifier.offset(x = centeredLeft, y = cardTop)
                        )
                    }
                }
            }
        }

        val focusedIndex = modulo(page.roundToInt(), size)
        PlayQueueFocusInfo(
            item = queue[focusedIndex],
            index = focusedIndex,
            total = size,
            podcastProgress = podcastProgress,
            // 浏览时让位给各卡片自己的信息，落位后淡回
            modifier = Modifier.graphicsLayer { alpha = 1f - labelAlpha.value }
        )
    }
}

// 环形排布取模：负数也能落回 [0, size)
private fun modulo(value: Int, size: Int): Int = ((value % size) + size) % size

// 中心项的歌名/歌手 + 队列位置，随拖动实时跟手
@Composable
private fun PlayQueueFocusInfo(
    item: QueueItem,
    index: Int,
    total: Int,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    modifier: Modifier = Modifier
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
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.lg)
            // 上下留白收紧一点，信息整体上移，别和底栏挤在一起
            .padding(top = 2.dp, bottom = MelodiaSpacing.md),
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

// 单张卡片：封面 + 下沿倒影 +（浏览时的）自己的歌名/歌手，整体随 cover flow 的位移/旋转/缩放一起变换。
// 信息条的高度始终占位，只是透明度在浏览中淡入、落位后淡出，所以封面位置不会因为出现/消失而跳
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
    labelAlpha: () -> Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverUrl = rememberQueueItemCoverUrl(item.coverUrl, item.songId, item.localUri)
    val shape = RoundedCornerShape(CoverFlowCorner)
    // 旋转/缩放的支点固定在封面中心（不含下方信息条），信息条因此绕封面一起动
    val cardHeight = coverSize * COVER_FLOW_CARD_HEIGHT_RATIO
    val pivotFraction = (coverSize * 0.7f) / (cardHeight + CoverFlowLabelHeight)

    Column(
        modifier = modifier
            .width(coverSize)
            .graphicsLayer {
                alpha = cardAlpha
                translationX = offsetPx
                rotationY = rotationDeg
                scaleX = scale
                scaleY = scale
                this.cameraDistance = cameraDistance
                transformOrigin = TransformOrigin(0.5f, pivotFraction)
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
        CoverFlowCardLabel(item = item, alpha = labelAlpha, modifier = Modifier.height(CoverFlowLabelHeight))
    }
}

// 卡片自己的歌名/歌手：跟随本卡片的位移/缩放/透明度，两行封顶，只对视口内的项组合
@Composable
private fun CoverFlowCardLabel(item: QueueItem, alpha: () -> Float, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .graphicsLayer { this.alpha = alpha() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = item.title,
            color = MelodiaColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.artist,
            color = MelodiaColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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
