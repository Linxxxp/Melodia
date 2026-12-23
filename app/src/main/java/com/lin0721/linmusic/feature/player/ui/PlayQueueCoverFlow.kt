package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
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

// 卡片只含封面（倒影已去掉，省一次翻转图层与渐变遮罩），下方挂自己的信息条
private const val COVER_FLOW_CARD_HEIGHT_RATIO = 1f
// 计算封面尺寸时为信息条预留的高度（两行 + 间距）
private val CoverFlowLabelReserve = 42.dp

// 拖动一页所需的位移同样以封面边长为单位；松手按速度决定是否再翻一项。
// 0.42 比参考实现的 0.70 松得多：同样的手指位移能多翻约 67%，拖动基本跟手
private const val COVER_FLOW_DRAG_RATIO = 0.42f
private const val COVER_FLOW_SETTLE_MS = 350
// 轻扫阈值同样下调（200 → 130 → 90 dp/s），小幅快扫也能翻页
private const val COVER_FLOW_FLING_THRESHOLD_DP = 90f

// 浏览时每张唱片下方的信息条：两行（歌名 + 歌手），高度按实际文字撑开，不设固定高度免得被裁
private const val COVER_FLOW_LABEL_FADE_MS = 160
// 居中卡片的信息条常驻；其余项只在浏览时淡入
private const val COVER_FLOW_LABEL_MAX_DISTANCE = 2.4f
// 播放/暂停时整排封面的轻微缩放
private const val COVER_FLOW_PLAYING_SCALE = 1.02f
private const val COVER_FLOW_PAUSED_SCALE = 0.97f
private const val COVER_FLOW_PLAYBACK_SCALE_MS = 220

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
    onPlayAtIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val size = queue.size
    if (size == 0) return
    val motion = LocalUiMotion.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableFloatStateOf(currentIndex.coerceAtLeast(0).toFloat()) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    // 浏览中（拖动或落位动画未结束）：每张可见唱片下方显示自己的歌名/歌手；
    // 落位后整体淡出，只留居中项的信息。开关只在拖动开始/落位结束时各切一次，不逐帧改
    var browsing by remember { mutableStateOf(false) }
    val labelAlpha = remember { Animatable(0f) }
    LaunchedEffect(browsing) {
        labelAlpha.animateTo(if (browsing) 1f else 0f, tween(COVER_FLOW_LABEL_FADE_MS))
    }

    // 播放/暂停时整排封面轻微缩放：幅度很小，短过渡，避免跳动感
    val playbackScale by animateFloatAsState(
        targetValue = if (isPlaying) COVER_FLOW_PLAYING_SCALE else COVER_FLOW_PAUSED_SCALE,
        animationSpec = tween(COVER_FLOW_PLAYBACK_SCALE_MS),
        label = "cover_flow_playback_scale"
    )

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
            // 先扣掉信息条的高度，保证「封面 + 两行信息」整块落在视口内，不会被底栏裁掉
            val coverSize = minOf(
                maxWidth * 0.56f,
                (maxHeight - CoverFlowLabelReserve) / COVER_FLOW_CARD_HEIGHT_RATIO * 0.98f
            ).coerceIn(72.dp, 320.dp)
            val density = LocalDensity.current
            val coverPx = with(density) { coverSize.toPx() }
            val cardTop = (
                (maxHeight - (coverSize * COVER_FLOW_CARD_HEIGHT_RATIO + CoverFlowLabelReserve)) / 2
                ).coerceAtLeast(0.dp)
            val centeredLeft = (maxWidth - coverSize) / 2

            fun settleTo(target: Float, velocityPxPerSec: Float) {
                settleJob?.cancel()
                if (!motion.enabled) {
                    page = target
                    browsing = false
                    return
                }
                // 一次滑到位：按跨越的格数略微拉长时长，长距离不会一上来就窜出去
                val steps = abs(target - page)
                val durationMs = (COVER_FLOW_SETTLE_MS * (0.75f + minOf(steps, 6f) * 0.2f)).toInt()
                settleJob = scope.launch {
                    animate(
                        initialValue = page,
                        targetValue = target,
                        initialVelocity = velocityPxPerSec / (coverPx * COVER_FLOW_DRAG_RATIO),
                        animationSpec = motion.tween(durationMs, easing = CoverFlowSettleEasing)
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

            // 拖动/落位过程中 page 每帧都在变，所以整条链路上不在（组合期）读它：
            // 只有「整页跨到下一格」时用 derivedStateOf 触发一次重组，逐卡的几何全部放到绘制期算
            val baseSlot by remember { derivedStateOf { floor(page).toInt() } }
            // 视口外的不组合：按中心距推算可见范围
            val visibleRange = ceil((maxWidth.value / 2f) / (coverSize.value * COVER_FLOW_RANGE_RATIO))
                .toInt()
                .coerceIn(4, 14)
            // 同一首在环形排布下可能对应多个槽位，只保留离视口中心最近的那个
            val visibleSlots = remember(baseSlot, visibleRange, size) {
                (baseSlot - visibleRange..baseSlot + visibleRange)
                    .sortedBy { abs(it - baseSlot) }
                    .distinctBy { modulo(it, size) }
            }
            // 自远向近绘制，中心项最后画、自然压住两侧
            val drawOrder = remember(visibleSlots, baseSlot) {
                visibleSlots.sortedByDescending { abs(it - baseSlot) }
            }
            // 屏幕边缘的淡出区间：卡片中心越过 fadeStart 开始二次淡出，超出 fadeEnd 完全透明
            val edgeFadeStart = maxWidth.value / 2f - 80f
            val edgeFadeEnd = edgeFadeStart + 80f + coverSize.value * 0.5f
            val pageProvider = { page }
            val labelAlphaProvider: (Float) -> Float = { distance ->
                val centered = if (distance < 0.5f) 1f else 0f
                val browsingAlpha = labelAlpha.value *
                    (COVER_FLOW_LABEL_MAX_DISTANCE - distance).coerceIn(0f, 1f)
                maxOf(centered, browsingAlpha)
            }

            // 当前播放项所在的等价槽位（环形排布下取最近的等价位置，避免转整圈）
            fun currentSlot(): Float =
                (currentIndex + ((page - currentIndex) / size).roundToInt() * size).toFloat()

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
                // 空白处双击（这一层在卡片背后，不抢卡片的单击）：把正在播放的那张滑回居中
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(size, currentIndex) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (currentIndex in 0 until size) {
                                        browsing = true
                                        settleTo(currentSlot(), 0f)
                                    }
                                }
                            )
                        }
                )
                drawOrder.forEach { slot ->
                    val itemIndex = modulo(slot, size)
                    key(itemIndex) {
                        CoverFlowCard(
                            item = queue[itemIndex],
                            slot = slot,
                            pageProvider = pageProvider,
                            coverSize = coverSize,
                            playbackScale = playbackScale,
                            edgeFadeStart = edgeFadeStart,
                            edgeFadeEnd = edgeFadeEnd,
                            labelAlpha = labelAlphaProvider,
                            onTap = { distance ->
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
    }
}

// 环形排布取模：负数也能落回 [0, size)
private fun modulo(value: Int, size: Int): Int = ((value % size) + size) % size

// 单张卡片：封面（3D 变换）+ 封面下方自己的歌名/歌手（不参与 3D 旋转）。
// 居中项的信息常驻，其余项只在浏览时淡入淡出
@Composable
private fun CoverFlowCard(
    item: QueueItem,
    slot: Int,
    pageProvider: () -> Float,
    coverSize: Dp,
    playbackScale: Float,
    edgeFadeStart: Float,
    edgeFadeEnd: Float,
    labelAlpha: (Float) -> Float,
    onTap: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val coverUrl = rememberQueueItemCoverUrl(item.coverUrl, item.songId, item.localUri)
    val shape = RoundedCornerShape(CoverFlowCorner)
    // 旋转/缩放的支点钉在封面中心（不含下方信息条）
    val cardCenterPx = with(LocalDensity.current) { (coverSize * 0.5f).toPx() }
    // 位移/旋转/缩放/透明度全部在绘制期按 page 现算：拖动时这里不重组，只重画图层
    val distanceProvider = { abs(slot - pageProvider()) }

    Box(modifier = modifier.width(coverSize)) {
        // 封面上单独成层并强制离屏合成：先按原尺寸栅格化（含圆角裁剪与阴影），再做一次 3D 变换采样，
        // 避免阴影、圆角、边框、位图各自被 3D 变换重复重采样出毛边
        Column(
            modifier = Modifier
                .width(coverSize)
                .graphicsLayer {
                    val delta = slot - pageProvider()
                    val distance = abs(delta)
                    val offsetDp = coverFlowOffsetDp(delta, coverSize.value)
                    val scale = coverFlowScale(distance)

                    translationX = offsetDp * this@graphicsLayer.density
                    // 中心不转，两侧转到最大角度；取负角度才是「内沿近、外沿向后收」的圆柱感。
                    // 角度用 sqrt 缓动：交接时居中的那张先转出去，新来的旋入接管中心
                    rotationY = coverFlowRotationDeg(delta)
                    scaleX = scale * playbackScale * handoffScale(distance)
                    scaleY = scale * playbackScale * handoffScale(distance)
                    cameraDistance = coverSize.value * COVER_FLOW_CAMERA_RATIO
                    transformOrigin = TransformOrigin(0.5f, cardCenterPx / size.height.coerceAtLeast(1f))
                    alpha = coverFlowAlpha(distance, offsetDp, edgeFadeStart, edgeFadeEnd) * handoffAlpha(distance)
                    compositingStrategy = CompositingStrategy.Offscreen
                }
        ) {
            Box(
                modifier = Modifier
                    .size(coverSize)
                    .shadow(elevation = 12.dp, shape = shape, clip = false)
                    .clip(shape)
                    .pressable(MelodiaPress.Card, shape = shape) { onTap(distanceProvider()) }
                    .border(width = 1.dp, color = MelodiaColors.Outline.copy(alpha = 0.35f), shape = shape)
            ) {
                AntiFlickerCoverImage(url = coverUrl, modifier = Modifier.fillMaxSize())
            }
        }
        // 信息条挂在封面下方；只跟随水平位移/缩放/透明度，不参与 rotationY，
        // 侧后方的文字因此始终正向直立、可读
        CoverFlowCardLabel(
            item = item,
            alpha = { labelAlpha(distanceProvider()) },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = coverSize)
                .fillMaxWidth()
                .graphicsLayer {
                    val delta = slot - pageProvider()
                    val distance = abs(delta)
                    val offsetDp = coverFlowOffsetDp(delta, coverSize.value)
                    val scale = coverFlowScale(distance)
                    translationX = offsetDp * this@graphicsLayer.density
                    scaleX = scale * playbackScale
                    scaleY = scale * playbackScale
                    alpha = coverFlowAlpha(distance, offsetDp, edgeFadeStart, edgeFadeEnd) * handoffAlpha(distance)
                }
        )
    }
}

// 旋转角：|delta| 开根号，交接那一刻更快转出去（最大角不变，静止姿态完全一致）
private fun coverFlowRotationDeg(delta: Float): Float =
    -COVER_FLOW_MAX_ROTATION_DEG * (if (delta < 0f) -1f else 1f) * sqrt(minOf(abs(delta), 1f))

// 交接补间：0 在中心与相邻位，1 在两者中间——只影响拖动过程，静止姿态不受影响
private fun handoffProgress(distance: Float): Float =
    sin(PI.toFloat() * minOf(distance, 1f))

private fun handoffScale(distance: Float): Float = 1f - 0.06f * handoffProgress(distance)

private fun handoffAlpha(distance: Float): Float = 1f - 0.22f * handoffProgress(distance)

// 卡片的水平位移（单位 dp，符号表示在中心的哪一侧）
private fun coverFlowOffsetDp(delta: Float, coverSizeDp: Float): Float {
    val distance = abs(delta)
    val gapUnits = if (distance <= 1f) {
        distance * COVER_FLOW_FIRST_GAP_RATIO
    } else {
        COVER_FLOW_FIRST_GAP_RATIO + (distance - 1f) * COVER_FLOW_STEP_GAP_RATIO
    }
    return (if (delta < 0f) -1f else 1f) * gapUnits * coverSizeDp
}

private fun coverFlowScale(distance: Float): Float =
    if (distance <= 1f) {
        COVER_FLOW_CENTER_SCALE - distance * (COVER_FLOW_CENTER_SCALE - COVER_FLOW_NEIGHBOR_SCALE)
    } else {
        (COVER_FLOW_NEIGHBOR_SCALE - (distance - 1f) * COVER_FLOW_SCALE_DECAY)
            .coerceIn(COVER_FLOW_MIN_SCALE, COVER_FLOW_CENTER_SCALE)
    }

// 越远越淡；再按卡片中心到视口边缘的距离做一次二次淡出，避免卡片在屏幕边被硬切
private fun coverFlowAlpha(distance: Float, offsetDp: Float, edgeFadeStart: Float, edgeFadeEnd: Float): Float {
    var alpha = (1f - (distance - 1f) * 0.05f).coerceIn(0.55f, 1f)
    val distanceToCenter = abs(offsetDp)
    if (distanceToCenter > edgeFadeEnd) return 0f
    if (distanceToCenter > edgeFadeStart) {
        val progress = ((edgeFadeEnd - distanceToCenter) / (edgeFadeEnd - edgeFadeStart)).coerceIn(0f, 1f)
        alpha *= progress * progress
    }
    return alpha
}

// 卡片自己的歌名/歌手：跟随本卡片的位移/缩放/透明度，两行封顶，只对视口内的项组合
@Composable
private fun CoverFlowCardLabel(item: QueueItem, alpha: () -> Float, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha() }
            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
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

