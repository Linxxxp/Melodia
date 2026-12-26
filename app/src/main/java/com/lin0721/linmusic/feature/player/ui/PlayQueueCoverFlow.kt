package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.player.CoverSizeEdge
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.coverUrlForSize
import com.lin0721.linmusic.core.player.quantizedCoverTargetPx
import com.lin0721.linmusic.core.player.rememberQueueItemCoverUrl
import com.lin0721.linmusic.core.ui.components.AntiFlickerCoverImage
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// 3D cover flow 的几何全部以封面边长为单位，取自参考仓库 vynody 的专辑 3D cover flow
// （lib/pages/cover_flow/album_3d_cover_flow_view.dart）：
// 相邻项中心距 0.52，再往外每项加 0.28（间距收紧、后方卡片略压在前一张后面）；
// 中心项不旋转，两侧按距离最多转到 62°（明显侧转但还能看清封面）；
// 缩放 1.08 → 0.86，再往外每项收 0.09（下限 0.54）；
// 透视强度按「相机距离 = 封面像素边长 × 3.0」，卡片与屏幕一起变大时透视比例不变。
// cameraDistance 传的是像素，Skia 内部按 inches 换算（×72），所以换算回像素要再除以 72
private const val COVER_FLOW_FIRST_GAP_RATIO = 0.52f
private const val COVER_FLOW_STEP_GAP_RATIO = 0.28f
// 可见窗口按 coverFlowAlpha >= 0.15 反推（手机稳定态约 5 张），拖动时多留一格低清
internal const val COVER_FLOW_VISIBLE_ALPHA_THRESHOLD = 0.15f
private const val COVER_FLOW_MAX_VISIBLE_RANGE = 12
// 超过该槽位距离的跳转先落到目标邻格再走短弹簧，避免沿途逐槽请求
internal const val COVER_FLOW_JUMP_THRESHOLD_SLOTS = 4.5f
private const val COVER_FLOW_MAX_ROTATION_DEG = 62f
private const val COVER_FLOW_CENTER_SCALE = 1.10f
private const val COVER_FLOW_NEIGHBOR_SCALE = 0.82f
private const val COVER_FLOW_SCALE_DECAY = 0.10f
private const val COVER_FLOW_MIN_SCALE = 0.50f
private const val COVER_FLOW_CAMERA_RATIO = 3.0f
private const val COVER_FLOW_CAMERA_UNIT = 72f

// 卡片 = 封面 + 下方 40% 高的倒影（倒影与封面共用同一张位图、同一套圆角裁剪，只有一层镜像）
private const val COVER_FLOW_CARD_HEIGHT_RATIO = 1.4f
internal const val CoverFlowReflectionRatio = 0.4f
// 信息条落在封面下方倒影的中段，预留高度取前后两版的中值，避免文字被底栏裁到
private val CoverFlowLabelReserve = 37.dp
// 唱片架整体（封面 + 倒影 + 信息条）相对垂直中心再往下移一点
// 封面、倒影、歌曲信息三件套整体下移：11dp → 26dp（共 +15dp），底部歌词块位置不动
private val CoverFlowVerticalShift = 26.dp
// 信息条相对封面单独再往上收一点，与封面分开调
private val CoverFlowLabelUpShift = 3.dp

// 拖动一页所需的位移同样以封面边长为单位；松手按速度决定是否再翻一项。
// 0.34 比参考实现的 0.70 松一倍：同样的手指位移能多翻一倍，拖动明显跟手
private const val COVER_FLOW_DRAG_RATIO = 0.34f
// 轻扫阈值同样下调（200 → 130 → 90 → 70 dp/s），小幅快扫也能翻页
private const val COVER_FLOW_FLING_THRESHOLD_DP = 70f
// 甩动速度每超过阈值这么多倍，额外多滑一张（封顶多滑 2 张，即最多 3 张）
private const val COVER_FLOW_FLING_EXTRA_STEP_FACTOR = 2.0f
private const val COVER_FLOW_FLING_MAX_EXTRA_STEPS = 2
// 落位/回中统一用的临界阻尼弹簧：先快后慢收敛、不回弹；
// 峰值速度上限恢复到 8.0，刚度过刚度保持 140 以保留拉长后的落位时长
private const val COVER_FLOW_SETTLE_DAMPING = 1.0f
private const val COVER_FLOW_SETTLE_STIFFNESS = 140f
private const val COVER_FLOW_MAX_SETTLE_VELOCITY_SLOTS = 8.0f
// 拖动跟手轻快，越过半个卡位后阻力逐渐增大到最低灵敏度；拖动阶段以跟手优先
private const val COVER_FLOW_DRAG_RESIST_START = 0.62f
private const val COVER_FLOW_DRAG_RESIST_MIN = 0.5f
// 阻尼按小步积分，避免一次大位移直接跨过阻力区间
private const val COVER_FLOW_DRAG_CHUNK_SLOTS = 0.12f
private const val COVER_FLOW_DRAG_MAX_CHUNKS = 12

// 浏览时每张唱片下方的信息条：两行（歌名 + 歌手），高度按实际文字撑开，不设固定高度免得被裁
private const val COVER_FLOW_LABEL_FADE_MS = 160
// 居中卡片的信息条常驻；其余项只在浏览时淡入
private const val COVER_FLOW_LABEL_MAX_DISTANCE = 2.4f
// 交接（转盘式旋入旋出）用到的曲线参数：旋转先转、位移先让、中点小幅收缩与淡出
private const val COVER_FLOW_ROTATION_POW = 0.55f
private const val COVER_FLOW_HANDOFF_GAP_POW = 0.9f

// 静置多久没有任何交互后，自动把正在播放的那张滑回居中（与按钮组 5 秒淡出同一起点）
private const val COVER_FLOW_IDLE_RECENTER_MS = 5000L

// 播放/暂停时整排封面的轻微缩放
private const val COVER_FLOW_PLAYING_SCALE = 1.02f
private const val COVER_FLOW_PAUSED_SCALE = 0.97f
private const val COVER_FLOW_PLAYBACK_SCALE_MS = 220

// 封面圆角唯一来源：唱片架中心卡、沉浸封面、普通播放页封面统一用这一个值
internal val CoverFlowCorner = 14.dp
// 倒影淡出用的透明蒙版：顶部只留约三成可见，很快淡到几乎看不见，避免出现实心镜像块
private val CoverFlowReflectionFade = coverFlowReflectionBrush(1f)

// 过渡期倒影的三项指标（透明度 / 高度 / 渐变强度）由同一个进度连续插值，
// 进入时从 0 淡入到满尺寸，退出时反向；共享封面与唱片架中心卡共用同一组终点参数。
internal data class FlowReflectionMetrics(
    val alpha: Float,
    val heightFactor: Float,
    val gradientStrength: Float
)

internal fun flowReflectionMetrics(progress: Float): FlowReflectionMetrics {
    val p = progress.coerceIn(0f, 1f)
    val eased = p * p * (3f - 2f * p)
    return FlowReflectionMetrics(
        alpha = p,
        heightFactor = eased,
        gradientStrength = p
    )
}

// 倒影透明蒙版：strength 随过渡进度缩放整体渐变强度
internal fun coverFlowReflectionBrush(strength: Float): Brush {
    val s = strength.coerceIn(0f, 1f)
    return Brush.verticalGradient(
        0f to Color.Black.copy(alpha = 0.32f * s),
        0.4f to Color.Black.copy(alpha = 0.12f * s),
        0.75f to Color.Black.copy(alpha = 0.03f * s),
        1f to Color.Transparent
    )
}
// 当前播放曲目歌名前的小红点
private val CurrentTrackDot = Color(0xFFFF453A)
// 拖动阻力：卡位前半段完全跟手，越过大半个卡位后平滑加重阻尼直到最低灵敏度
private fun coverFlowDragSensitivity(page: Float, direction: Float): Float {
    if (direction == 0f) return 1f
    val withinSlot = if (direction > 0f) page - floor(page) else ceil(page) - page
    if (withinSlot <= COVER_FLOW_DRAG_RESIST_START) return 1f
    val t = ((withinSlot - COVER_FLOW_DRAG_RESIST_START) / (1f - COVER_FLOW_DRAG_RESIST_START))
        .coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return 1f - (1f - COVER_FLOW_DRAG_RESIST_MIN) * eased
}

// 居中封面几何查询：上层切到纯歌词形态时按需取当前居中封面在屏幕上的真实外接框（含缩放/旋转/透视），
// 避免每帧回调触发父级重组
internal class CoverFlowCenterBounds {
    internal var provider: (() -> Rect?)? = null
    fun current(): Rect? = provider?.invoke()
}

// 播放列表的 3D cover flow：队列按环形排布，两侧是循环相邻的曲目。
// 位置只由用户的手势决定——打开页面、切播放模式、随机重排、自动切歌都不会把当前项拉回居中，
// 队列重排时卡片按歌曲 id 复用、位置原地不动。点中心项从该位置开始播放，点其它项把它转到中心。
// 队列可能有上千首，只组合视口范围内的若干项
@Composable
internal fun PlayQueueCoverFlow(
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    onPlayAtIndex: (Int) -> Unit,
    // 外部（唱片架页）空白处双击时递增，用于把正在播放的那张滑回居中
    recenterRequest: Int = 0,
    // 整页任意触摸都会投递一次，用来重置静置计时
    interactionChannel: ReceiveChannel<Unit>? = null,
    // 居中封面屏幕外接框查询，供切到歌词形态时把封面从唱片架连续平移到左侧
    centerBounds: CoverFlowCenterBounds? = null,
    // 过渡期间居中卡片的透明度（0 与浮动封面同帧交接，避免旧封面残留/闪帧）
    centerCardAlphaProvider: (() -> Float)? = null,
    // 过渡期间居中卡片倒影/信息条的淡入淡出（与形态进度同一条通道）
    centerRevealAlphaProvider: (() -> Float)? = null,
    isLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    // 仅当共享封面交接完成、居中卡倒影可见时才组合居中卡镜像倒影
    centerReflectionVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    val size = queue.size
    if (size == 0) return
    val motion = LocalUiMotion.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableFloatStateOf(currentIndex.coerceAtLeast(0).toFloat()) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // 上一次的队列实例与当前下标：用来区分「真正的切歌」和「切随机/列表导致的队列重排」
    var lastQueue by remember { mutableStateOf(queue) }
    var lastIndex by remember { mutableIntStateOf(currentIndex) }

    // 浏览中（拖动或落位动画未结束）：每张可见唱片下方显示自己的歌名/歌手；
    // 落位后整体淡出，只留居中项的信息。开关只在拖动开始/落位结束时各切一次，不逐帧改
    var browsing by remember { mutableStateOf(false) }
    // 按下中的卡片槽位：整张唱片（含信息条）都在同一块命中区域里，按下时给对应卡片一点缩放反馈
    var pressedSlot by remember { mutableStateOf<Int?>(null) }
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
    // 中心卡片上滑手势只有一份状态，位移/黑胶/倒影/红心切换都由同一进度驱动
    val centerSwipeState = rememberCoverSwipeState(isLiked = isLiked, onToggleLike = onToggleLike)

    // 首次布局前为空，避免上层在拿到真实屏幕位置前取到 (0,0) 的封面矩形
    var flowOrigin by remember { mutableStateOf<Offset?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { flowOrigin = it.positionInRoot() }
        ) {
            // 先扣掉信息条的高度，保证「封面 + 倒影 + 两行信息」整块落在视口内，不会被底栏裁掉
            val coverSize = minOf(
                maxWidth * 0.56f,
                (maxHeight - CoverFlowLabelReserve) / COVER_FLOW_CARD_HEIGHT_RATIO * 0.98f
            ).coerceIn(72.dp, 320.dp)
            val density = LocalDensity.current
            val coverPx = with(density) { coverSize.toPx() }
            val cardTop = (
                (maxHeight - (coverSize * COVER_FLOW_CARD_HEIGHT_RATIO + CoverFlowLabelReserve)) / 2
                ).coerceAtLeast(0.dp) + CoverFlowVerticalShift
            val centeredLeft = (maxWidth - coverSize) / 2
            val cardTopPx = with(density) { cardTop.toPx() }
            val centeredLeftPx = with(density) { centeredLeft.toPx() }
            val labelReservePx = with(density) { CoverFlowLabelReserve.toPx() }
            val flowWidthPx = with(density) { maxWidth.toPx() }

            // 按实际布局与当前缩放/旋转/透视给出居中封面的屏幕外接框；按需查询，不做每帧状态上报
            val centerBoundsState = rememberUpdatedState(centerBounds)
            val layoutOrigin = flowOrigin
            SideEffect {
                if (layoutOrigin == null) {
                    centerBoundsState.value?.provider = null
                    return@SideEffect
                }
                centerBoundsState.value?.provider = {
                    val centerSlot = page.roundToInt()
                    val delta = centerSlot - page
                    val distance = abs(delta)
                    val scale = coverFlowScale(distance) * playbackScale * handoffScale(distance)
                    val tx = coverFlowOffsetDp(delta, coverSize.value) * density.density
                    val rad = coverFlowRotationDeg(delta) * PI / 180.0
                    val cosR = cos(rad).toFloat()
                    val sinR = sin(rad).toFloat()
                    val originX = coverPx * 0.5f
                    val originY = coverPx * COVER_FLOW_CARD_HEIGHT_RATIO * 0.5f
                    val camera = coverPx * COVER_FLOW_CAMERA_RATIO
                    fun project(dx: Float, dy: Float): Offset {
                        val sx = dx * scale
                        val sy = dy * scale
                        val rx = sx * cosR
                        val rz = sx * sinR
                        val w = camera / (camera - rz)
                        return Offset(originX + rx * w, originY + sy * w)
                    }
                    val corners = listOf(
                        project(-originX, -originY),
                        project(coverPx - originX, -originY),
                        project(-originX, coverPx - originY),
                        project(coverPx - originX, coverPx - originY)
                    )
                    val baseX = layoutOrigin.x + centeredLeftPx + tx
                    val baseY = layoutOrigin.y + cardTopPx
                    val minX = corners.minOf { it.x }
                    val maxX = corners.maxOf { it.x }
                    val minY = corners.minOf { it.y }
                    val maxY = corners.maxOf { it.y }
                    Rect(baseX + minX, baseY + minY, baseX + maxX, baseY + maxY)
                }
            }
            DisposableEffect(centerBounds) {
                onDispose {
                    centerBounds?.provider = null
                }
            }

            fun settleTo(target: Float, velocityPxPerSec: Float) {
                settleJob?.cancel()
                val jumped = abs(target - page) > COVER_FLOW_JUMP_THRESHOLD_SLOTS
                if (jumped) {
                    // 远距离跳转先直接落到目标邻格，再只走一格短弹簧，不沿途逐槽加载
                    page = coverFlowSettleStartPage(page, target)
                }
                if (!motion.enabled) {
                    page = target
                    browsing = false
                    return
                }
                if (abs(target - page) < 0.001f) {
                    page = target
                    browsing = false
                    return
                }
                // 松手速度直接作为弹簧初速：先快后慢收敛落位；远跳后改用 0 初速走短弹簧
                val velocitySlots = if (jumped) {
                    0f
                } else {
                    (velocityPxPerSec / (coverPx * COVER_FLOW_DRAG_RATIO))
                        .coerceIn(-COVER_FLOW_MAX_SETTLE_VELOCITY_SLOTS, COVER_FLOW_MAX_SETTLE_VELOCITY_SLOTS)
                }
                settleJob = scope.launch {
                    animate(
                        initialValue = page,
                        targetValue = target,
                        initialVelocity = velocitySlots,
                        animationSpec = motion.spec(
                            spring(
                                dampingRatio = COVER_FLOW_SETTLE_DAMPING,
                                stiffness = COVER_FLOW_SETTLE_STIFFNESS,
                                visibilityThreshold = 0.001f
                            )
                        )
                    ) { value, _ -> page = value }
                    browsing = false
                }
            }

            val dragState = rememberDraggableState { delta ->
                settleJob?.cancel()
                // 拖动跟手阶段轻快；越过大半个卡位后阻力平滑增大，不把阻尼平均摊到整段
                var remaining = -delta / (coverPx * COVER_FLOW_DRAG_RATIO)
                val direction = if (remaining >= 0f) 1f else -1f
                var chunks = 0
                while (abs(remaining) > 1e-4f && chunks < COVER_FLOW_DRAG_MAX_CHUNKS) {
                    val chunk = remaining.coerceIn(-COVER_FLOW_DRAG_CHUNK_SLOTS, COVER_FLOW_DRAG_CHUNK_SLOTS)
                    page += chunk * coverFlowDragSensitivity(page, direction)
                    remaining -= chunk
                    chunks++
                }
            }

            // 屏幕边缘的淡出区间：卡片中心越过 fadeStart 开始二次淡出，超出 fadeEnd 完全透明
            val edgeFadeStart = maxWidth.value / 2f - 80f
            val edgeFadeEnd = edgeFadeStart + 80f + coverSize.value * 0.5f
            // 拖动/落位过程中 page 每帧都在变，所以整条链路上不在（组合期）读它：
            // 只有「整页跨到下一格」「越过半格」时用 derivedStateOf 触发一次重组，逐卡的几何全部放到绘制期算
            val baseSlot by remember { derivedStateOf { floor(page).toInt() } }
            val centerSlot by remember { derivedStateOf { page.roundToInt() } }
            // 叠放层级按与连续中心位置的距离决定：越近越后画（在上）；排序只在跨过半格时变化，
            // 用半格刻度做 derivedStateOf，拖动过程中不会逐帧重组
            val orderTick by remember { derivedStateOf { floor(page * 2f).toInt() } }
            // 稳定可见窗口按 coverFlowAlpha >= 0.15 反推；拖动/落位时多留一格用 240 低清
            val baseVisibleRange = remember(maxWidth, coverSize) {
                coverFlowVisibleRange(coverSize.value, edgeFadeStart, edgeFadeEnd)
            }
            val visibleRange = baseVisibleRange + if (browsing) 1 else 0
            // 同一首在环形排布下可能对应多个槽位，只保留离视口中心最近的那个
            val visibleSlots = remember(centerSlot, visibleRange, size) {
                (centerSlot - visibleRange..centerSlot + visibleRange)
                    .sortedBy { abs(it - centerSlot) }
                    .distinctBy { modulo(it, size) }
            }
            val centerTargetPx = remember(coverPx) { quantizedCoverTargetPx(coverPx) }
            // 只有封面临近落位时才显示居中卡镜像倒影，切换过程中不叠两份
            val centerReflectionSettled by remember {
                derivedStateOf { abs(page - page.roundToInt()) < 0.05f }
            }
            // 自远向近绘制，离连续中心最近的项最后画、压住后方卡片；半格区间内距离次序恒定
            val drawOrder = remember(visibleSlots, orderTick) {
                val centerRef = (orderTick + 0.5f) / 2f
                visibleSlots.sortedByDescending { abs(it - centerRef) }
            }
            // 队列里同一首歌可能出现多次：按「songId + 第几次出现」给卡片做稳定 key，重排时复用而不是重建
            val songOccurrences = remember(queue) {
                val seen = HashMap<Long, Int>()
                IntArray(queue.size) { i ->
                    val id = queue[i].songId
                    val occurrence = seen[id] ?: 0
                    seen[id] = occurrence + 1
                    occurrence
                }
            }
            val pageProvider = { page }
            val labelAlphaProvider: (Float) -> Float = { distance ->
                val centered = if (distance < 0.5f) 1f else 0f
                // 相邻卡的歌名会在重叠区压到中心卡下面：按重叠程度淡出，中心卡信息始终最清晰
                val overlapFade = ((distance - 0.42f) / 0.58f).coerceIn(0f, 1f)
                val browsingAlpha = labelAlpha.value * overlapFade *
                    (COVER_FLOW_LABEL_MAX_DISTANCE - distance).coerceIn(0f, 1f)
                maxOf(centered, browsingAlpha)
            }

            // 队列重排（切随机/列表、反转、插删）时不强制回正，只把重排前居中的那首歌原地保留在新队列的对应槽位；
            // 真正的切歌（当前播放项变了）才平滑滑回它所在的槽位。打开页面时 page 已经对准当前项，不会触发任何动画
            LaunchedEffect(queue, currentIndex, size) {
                val queueChanged = queue !== lastQueue
                val oldQueue = lastQueue
                val oldIndex = lastIndex
                lastQueue = queue
                lastIndex = currentIndex
                if (size == 0 || currentIndex !in 0 until size) return@LaunchedEffect
                val oldSongId = oldQueue.getOrNull(oldIndex)?.songId
                val newSongId = queue.getOrNull(currentIndex)?.songId

                if (queueChanged) {
                    settleJob?.cancel()
                    if (oldQueue.isNotEmpty()) {
                        val centerSlot = page.roundToInt()
                        val centerSongId = oldQueue[modulo(centerSlot, oldQueue.size)].songId
                        val newIndex = queue.indexOfFirst { it.songId == centerSongId }
                        if (newIndex >= 0) {
                            // 保留小数偏移与环形圈数，重排后画面不跳、不转整圈
                            val wrap = ((page - newIndex) / size).roundToInt() * size
                            page = newIndex + wrap + (page - centerSlot)
                        }
                    }
                }
                // 当前播放的歌曲真的换了：平滑滑回它（重排但歌曲不变、或原本就在居中时都不会动）
                if (newSongId != oldSongId || (!queueChanged && currentIndex != oldIndex)) {
                    val target = currentIndex + ((page - currentIndex) / size).roundToInt() * size
                    if (abs(target - page) > 0.01f) settleTo(target.toFloat(), 0f)
                }
            }

            // 当前播放项所在的等价槽位（环形排布下取最近的等价位置，避免转整圈）
            fun currentSlot(): Float =
                (currentIndex + ((page - currentIndex) / size).roundToInt() * size).toFloat()

            // 唱片架页空白处双击：把正在播放的那张滑回居中，与手势层的双击回中同一套落位
            LaunchedEffect(recenterRequest) {
                if (recenterRequest > 0 && currentIndex in 0 until size) {
                    browsing = true
                    settleTo(currentSlot(), 0f)
                }
            }

            // 静置 7 秒没有任何交互（拖动/点击/控制条操作都会重置），自动把当前播放项滑回居中；
            // 切歌时也重新计时；已经居中则不做任何动画
            LaunchedEffect(interactionChannel, currentIndex, size) {
                if (currentIndex !in 0 until size) return@LaunchedEffect
                while (true) {
                    val interacted = withTimeoutOrNull(COVER_FLOW_IDLE_RECENTER_MS) {
                        interactionChannel?.receive() ?: awaitCancellation()
                    }
                    if (interacted == null) {
                        val target = currentSlot()
                        if (abs(target - page) > 0.01f) {
                            browsing = true
                            settleTo(target, 0f)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .coverSwipeUpGesture(
                        state = centerSwipeState,
                        coverHeightPx = { coverPx },
                        enabledAt = { pos ->
                            val centerSlot = page.roundToInt()
                            if (modulo(centerSlot, size) != currentIndex || abs(page - centerSlot) > 0.05f) {
                                false
                            } else {
                                // 命中范围与点击命中一致：仅中心封面本体（不含倒影/信息条）
                                val scale = coverFlowScale(0f) * playbackScale
                                val top = cardTopPx + coverPx * 0.7f * (1f - scale)
                                val bottom = cardTopPx + coverPx * (0.7f + 0.3f * scale)
                                val halfWidth = coverPx * scale / 2f
                                val centerX = flowWidthPx / 2f
                                pos.x in (centerX - halfWidth)..(centerX + halfWidth) &&
                                    pos.y in top..bottom
                            }
                        }
                    )
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        onDragStarted = {
                            settleJob?.cancel()
                            browsing = true
                        },
                        onDragStopped = { velocity ->
                            val threshold = COVER_FLOW_FLING_THRESHOLD_DP * density.density
                            val absVelocity = abs(velocity)
                            if (absVelocity >= threshold) {
                                // 甩动越快滑过越多张：按速度分档决定滑 1～3 张，并由弹簧初速自然减速落位
                                val direction = if (velocity < 0f) 1f else -1f
                                val extra = ((absVelocity - threshold) / (threshold * COVER_FLOW_FLING_EXTRA_STEP_FACTOR))
                                    .toInt().coerceIn(0, COVER_FLOW_FLING_MAX_EXTRA_STEPS)
                                val target = (page + direction * (1 + extra)).roundToInt().toFloat()
                                settleTo(target, velocity)
                            } else {
                                settleTo(page.roundToInt().toFloat(), 0f)
                            }
                        }
                    )
            ) {
                // 卡片背后的整页手势层：单击按落点找最近卡片，但命中范围严格限定在封面本体矩形内
                // （不含倒影、不含信息条），后方/被压住的卡片也能点中；非居中项一次滑到居中、
                // 居中项开始播放。双击非居中封面滑到居中并直接播放；双击居中封面沿用单击居中的
                // 播放/暂停逻辑；双击空白处由页面层把正在播放的那张滑回居中。
                // 倒影/信息条不触发任何行为，但要吃掉点击避免冒泡去触发空白双击回中
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(size, currentIndex, coverPx, baseVisibleRange, cardTopPx, labelReservePx, edgeFadeStart, edgeFadeEnd) {
                            // 用按下瞬间的几何快照（传入当时的 page，而不是滑动中的实时 page）判断点了哪张卡；
                            // 重叠区域只命中该点最上层（离中心最近）的卡，后方卡片不抢点击
                            fun hitSlotAt(x: Float, y: Float, pageSnapshot: Float): Int {
                                val centerX = this.size.width / 2f
                                val anchorSlot = pageSnapshot.roundToInt()
                                var hitSlot = Int.MIN_VALUE
                                var hitCenterDistance = Float.MAX_VALUE
                                var hitDx = Float.MAX_VALUE
                                for (slot in anchorSlot - baseVisibleRange..anchorSlot + baseVisibleRange) {
                                    val delta = slot - pageSnapshot
                                    val distance = abs(delta)
                                    val offsetDp = coverFlowOffsetDp(delta, coverSize.value)
                                    // 命中范围与可见窗口同步：透明度低于阈值的卡片不参与命中
                                    if (coverFlowAlpha(distance, abs(offsetDp), edgeFadeStart, edgeFadeEnd) <
                                        COVER_FLOW_VISIBLE_ALPHA_THRESHOLD
                                    ) continue
                                    val scale = coverFlowScale(distance)
                                    val cardCenterX = centerX + offsetDp * density.density
                                    val rotation = abs(coverFlowRotationDeg(delta))
                                    val halfWidth = coverPx * scale *
                                        cos(Math.toRadians(rotation.toDouble())).toFloat() / 2f
                                    val scaledTop = cardTopPx + coverPx * 0.7f * (1f - scale)
                                    val scaledBottom = cardTopPx + coverPx * (0.7f + 0.3f * scale)
                                    if (y < scaledTop || y > scaledBottom) continue
                                    val dx = abs(x - cardCenterX)
                                    if (dx > halfWidth) continue
                                    // 层级由与中心距离决定：越近越在上；同距时取落点更靠近卡中心的
                                    if (distance < hitCenterDistance - 1e-4f ||
                                        (abs(distance - hitCenterDistance) <= 1e-4f && dx < hitDx)
                                    ) {
                                        hitCenterDistance = distance
                                        hitDx = dx
                                        hitSlot = slot
                                    }
                                }
                                return hitSlot
                            }
                            // 单击抬手立即生效（非居中直接落位、居中播放/暂停）；
                            // 双击窗口内第二下用第一下按下时的几何快照命中同一张卡，避免落位途中误判相邻卡。
                            val doubleTapDelay = viewConfiguration.doubleTapTimeoutMillis.coerceIn(250L, 300L)
                            var lastTapSlot = Int.MIN_VALUE
                            var lastTapWasCenter = false
                            var lastTapPageSnapshot = 0f
                            var lastTapUpTime = Long.MIN_VALUE
                            // 拖动一旦消费位移 waitForUpOrCancellation 返回 null 并取消本次点击
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downSnapshotPage = page
                                val sameCardAsLastTap = lastTapSlot != Int.MIN_VALUE &&
                                    down.uptimeMillis - lastTapUpTime <= doubleTapDelay &&
                                    hitSlotAt(down.position.x, down.position.y, lastTapPageSnapshot) == lastTapSlot
                                if (sameCardAsLastTap) {
                                    down.consume()
                                    val up = waitForUpOrCancellation()
                                    if (up == null) {
                                        lastTapSlot = Int.MIN_VALUE
                                        return@awaitEachGesture
                                    }
                                    up.consume()
                                    val doubleSlot = lastTapSlot
                                    val doubleWasCenter = lastTapWasCenter
                                    lastTapSlot = Int.MIN_VALUE
                                    if (!doubleWasCenter) {
                                        // 双击非居中封面：滑到居中并直接播放那一首（首击已开始落位）
                                        browsing = true
                                        settleTo(doubleSlot.toFloat(), 0f)
                                        onPlayAtIndex(modulo(doubleSlot, size))
                                    }
                                    // 双击居中封面：首击已执行播放/暂停，第二下不重复切换
                                    return@awaitEachGesture
                                }
                                val hitSlot = hitSlotAt(down.position.x, down.position.y, downSnapshotPage)
                                // 未命中封面本体（倒影/信息条/空白）：不消费，交给页面层双击回中；单击不切歌
                                if (hitSlot == Int.MIN_VALUE) {
                                    lastTapSlot = Int.MIN_VALUE
                                    return@awaitEachGesture
                                }
                                val wasCenter = abs(hitSlot - downSnapshotPage) < 0.5f
                                pressedSlot = hitSlot
                                // 吃掉按下事件，避免穿透到底层播放页
                                down.consume()
                                val up = waitForUpOrCancellation()
                                pressedSlot = null
                                if (up == null) {
                                    lastTapSlot = Int.MIN_VALUE
                                    return@awaitEachGesture
                                }
                                up.consume()
                                lastTapSlot = hitSlot
                                lastTapWasCenter = wasCenter
                                lastTapPageSnapshot = downSnapshotPage
                                lastTapUpTime = up.uptimeMillis
                                if (wasCenter) {
                                    // 单击居中封面立即播放/暂停
                                    onPlayAtIndex(modulo(hitSlot, size))
                                } else {
                                    // 单击非居中封面立即开始落位（不切歌），抬手无等待感
                                    browsing = true
                                    settleTo(hitSlot.toFloat(), 0f)
                                }
                            }
                        }
                )
                drawOrder.forEach { slot ->
                    val itemIndex = modulo(slot, size)
                    // 用「歌曲 id + 同曲出现序号」做 key（不是槽位下标）：切随机/列表时队列重排，
                    // 卡片只是换位置，不会被销毁重建、图片也不会重新加载
                    key(queue[itemIndex].songId, songOccurrences[itemIndex]) {
                        CoverFlowCard(
                            item = queue[itemIndex],
                            slot = slot,
                            isCurrent = itemIndex == currentIndex,
                            isPressed = pressedSlot == slot,
                            pageProvider = pageProvider,
                            coverSize = coverSize,
                            playbackScale = playbackScale,
                            edgeFadeStart = edgeFadeStart,
                            edgeFadeEnd = edgeFadeEnd,
                            labelAlpha = labelAlphaProvider,
                            centerCardAlphaProvider = centerCardAlphaProvider,
                            centerRevealAlphaProvider = centerRevealAlphaProvider,
                            centerSlot = centerSlot,
                            centerTargetPx = centerTargetPx,
                            centerReflectionVisible = centerReflectionVisible && centerReflectionSettled,
                            swipeState = centerSwipeState,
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
    isCurrent: Boolean,
    isPressed: Boolean,
    pageProvider: () -> Float,
    coverSize: Dp,
    playbackScale: Float,
    edgeFadeStart: Float,
    edgeFadeEnd: Float,
    labelAlpha: (Float) -> Float,
    centerCardAlphaProvider: (() -> Float)?,
    centerRevealAlphaProvider: (() -> Float)?,
    centerSlot: Int,
    centerTargetPx: Int,
    centerReflectionVisible: Boolean,
    swipeState: CoverSwipeState,
    modifier: Modifier = Modifier
) {
    val rawCoverUrl = rememberQueueItemCoverUrl(item.coverUrl, item.songId, item.localUri)
    val isCenterCard = slot == centerSlot
    val coverTargetPx = if (isCenterCard) centerTargetPx else CoverSizeEdge
    val coverUrl = remember(rawCoverUrl, coverTargetPx) {
        coverUrlForSize(rawCoverUrl, coverTargetPx)
    }
    val reflectionUrl = remember(rawCoverUrl, isCenterCard, coverUrl) {
        if (isCenterCard) coverUrl else coverUrlForSize(rawCoverUrl, CoverSizeEdge)
    }
    val shape = RoundedCornerShape(CoverFlowCorner)
    val density = LocalDensity.current
    val coverHeightPx = with(density) { coverSize.toPx() }
    val vinylReflectionExtraPx = remember(coverHeightPx, density) {
        vinylReflectionExtraOffsetPx(coverHeightPx, density.density)
    }
    // 只有居中且正在播放的那张卡接受手势并绘制黑胶；两侧卡始终零进度
    val cardSwipeFrame: () -> CoverSwipeFrame = {
        if (isCurrent && abs(slot - pageProvider()) < 0.5f) {
            swipeState.frame(coverHeightPx)
        } else {
            CoverSwipeFrame(0f, 0f, 0f, 0f, 0f)
        }
    }
    // 旋转/缩放的支点由统一变换层固定在「封面 + 倒影」中心（不含下方信息条）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) MelodiaPress.Card.scale else 1f,
        animationSpec = tween(120),
        label = "cover_flow_press_scale"
    )
    // 位移/旋转/缩放/透明度全部在绘制期按 page 现算：拖动时这里不重组，只重画图层
    val distanceProvider = { abs(slot - pageProvider()) }
    // 形态切换过渡期间，居中封面与浮动封面在同一帧交接：封面立即让位，避免旧封面残留闪帧
    val centerSuppress: () -> Float = {
        if (slot == pageProvider().roundToInt()) centerCardAlphaProvider?.invoke() ?: 1f else 1f
    }
    // 居中卡片的倒影/信息条随形态进度淡入淡出（同一条进度，不额外开动画通道）
    val centerReveal: () -> Float = {
        if (slot == pageProvider().roundToInt()) centerRevealAlphaProvider?.invoke() ?: 1f else 1f
    }
    val reflectionRatio = CoverFlowReflectionRatio
    val cardHeight = coverSize * COVER_FLOW_CARD_HEIGHT_RATIO

    Box(
        modifier = modifier
            .width(coverSize)
            .height(cardHeight)
    ) {
        // 封面 + 倒影 + 黑胶共用同一层 3D 变换：倒影始终与封面一起位移/缩放，
        // 黑胶固定在封面之下（直径 85%，居中静止时完全被封面轮廓挡住）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val delta = slot - pageProvider()
                    val distance = abs(delta)
                    val offsetDp = coverFlowOffsetDp(delta, coverSize.value)
                    val scale = coverFlowScale(distance)

                    translationX = offsetDp * this@graphicsLayer.density
                    rotationY = coverFlowRotationDeg(delta)
                    scaleX = scale * playbackScale * handoffScale(distance) * pressScale
                    scaleY = scale * playbackScale * handoffScale(distance) * pressScale
                    cameraDistance = coverSize.value * this@graphicsLayer.density *
                        COVER_FLOW_CAMERA_RATIO / COVER_FLOW_CAMERA_UNIT
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    alpha = coverFlowAlpha(distance, offsetDp, edgeFadeStart, edgeFadeEnd) *
                        handoffAlpha(distance) * centerSuppress()
                }
        ) {
            CoverVinylLayer(
                coverSize = coverSize,
                frameProvider = cardSwipeFrame,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            // 封面本体上移层：只有封面跟着手势走，倒影不再共用这段位移
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(coverSize)
                    .graphicsLayer {
                        translationY = -cardSwipeFrame().coverOffsetPx
                    }
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(shape)
                        .border(width = 1.dp, color = MelodiaColors.Outline.copy(alpha = 0.35f), shape = shape)
                ) {
                    AntiFlickerCoverImage(
                        url = coverUrl,
                        modifier = Modifier.fillMaxSize(),
                        targetPx = coverTargetPx
                    )
                }
                // 非中心卡恢复原样：倒影跟随卡片本身，使用 240 低清并关闭 crossfade
                if (!isCenterCard) {
                    Box(
                        modifier = Modifier
                            .offset(y = coverSize)
                            .fillMaxWidth()
                            .height(coverSize * reflectionRatio)
                            .graphicsLayer {
                                alpha = centerReveal()
                                this.shape = shape
                                clip = true
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(brush = CoverFlowReflectionFade, blendMode = BlendMode.DstIn)
                            }
                    ) {
                        AntiFlickerCoverImage(
                            url = reflectionUrl,
                            modifier = Modifier
                                .requiredSize(coverSize)
                                .graphicsLayer { scaleY = -1f },
                            targetPx = CoverSizeEdge,
                            crossfadeEnabled = false
                        )
                    }
                }
            }
            // 居中卡：以「地」（封面底边）为 pivot 做物理镜像，封面往上倒影往下，
            // 倒影里的黑胶整体再往下挪 D/3 + 3dp；临近落位才组合，切换中不叠两份
            if (isCenterCard && centerReflectionVisible) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = coverSize)
                        .fillMaxWidth()
                        .height(coverSize * reflectionRatio)
                        .graphicsLayer {
                            alpha = centerReveal()
                            this.shape = shape
                            clip = true
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(brush = CoverFlowReflectionFade, blendMode = BlendMode.DstIn)
                        }
                ) {
                    // 镜像黑胶在镜像封面之下，并额外向下偏移 D/3 + 3dp（本体位置不动）
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .requiredSize(coverSize)
                            .graphicsLayer {
                                scaleY = -1f
                                translationY = vinylReflectionExtraPx
                            }
                    ) {
                        CoverVinylLayer(
                            coverSize = coverSize,
                            frameProvider = cardSwipeFrame
                        )
                    }
                    // 镜像封面：封面上移 lift 时倒影整体向下离开「地」
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .requiredSize(coverSize)
                            .graphicsLayer {
                                translationY = cardSwipeFrame().coverOffsetPx
                                scaleY = -1f
                            }
                    ) {
                        AntiFlickerCoverImage(
                            url = coverUrl,
                            modifier = Modifier.fillMaxSize(),
                            targetPx = centerTargetPx
                        )
                    }
                }
            }
        }
        // 信息条：中心卡压到卡片最底部并居中；后方卡片的信息整体抬高错开（保留与封面本体的安全间距），
        // 只跟随水平位移/缩放/透明度，不参与 rotationY，侧后方的文字始终正向直立、可读
        CoverFlowCardLabel(
            item = item,
            isCurrent = isCurrent,
            alpha = { labelAlpha(distanceProvider()) * centerReveal() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    val delta = slot - pageProvider()
                    val distance = abs(delta)
                    val offsetDp = coverFlowOffsetDp(delta, coverSize.value)
                    val scale = coverFlowScale(distance)
                    translationX = offsetDp * this@graphicsLayer.density
                    // 越靠后的卡片信息抬高一点，与中心卡底部信息错开；两侧用 |slot-page| 同一比例，
                    // 左右对称保持同一高度，不偏向任一侧
                    translationY = -24.dp.toPx() * minOf(distance, 1f)
                    scaleX = scale * playbackScale
                    scaleY = scale * playbackScale
                    // 相邻卡信息按重叠程度淡出已由 labelAlphaProvider 统一处理，这里只跟随卡片本身
                    alpha = coverFlowAlpha(distance, offsetDp, edgeFadeStart, edgeFadeEnd) *
                        handoffAlpha(distance) * centerReveal()
                }
        )
    }
}

// 旋转角：|delta| 取 0.55 次幂，交接一开始就先转出去（最大角 62° 不变，静止姿态完全一致）。
// 居中那张在拖动 1/4 页时已转到约 29°，1/2 页时约 42°，是「转出去」而不是横向被压扁
private fun coverFlowRotationDeg(delta: Float): Float =
    -COVER_FLOW_MAX_ROTATION_DEG * (if (delta < 0f) -1f else 1f) *
        minOf(abs(delta), 1f).pow(COVER_FLOW_ROTATION_POW)

// 交接补间：0 在中心与相邻位，1 在两者中间——只影响拖动过程，静止姿态不受影响
private fun handoffProgress(distance: Float): Float =
    sin(PI.toFloat() * minOf(distance, 1f))

private fun handoffScale(distance: Float): Float = 1f - 0.10f * handoffProgress(distance)

private fun handoffAlpha(distance: Float): Float = 1f - 0.34f * handoffProgress(distance)

// 卡片的水平位移（单位 dp，符号表示在中心的哪一侧）
private fun coverFlowOffsetDp(delta: Float, coverSizeDp: Float): Float {
    val distance = abs(delta)
    // 头一段用 |d|^0.9：交接刚开始就往外让，卡与卡之间先分开，而不是在中心互相压着
    val gapUnits = if (distance <= 1f) {
        COVER_FLOW_FIRST_GAP_RATIO * distance.pow(COVER_FLOW_HANDOFF_GAP_POW)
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

// 可见窗口按 coverFlowAlpha >= 0.15 反推：手机稳定态约 5 张
internal fun coverFlowVisibleRange(
    coverSizeDp: Float,
    edgeFadeStart: Float,
    edgeFadeEnd: Float,
    maxRange: Int = COVER_FLOW_MAX_VISIBLE_RANGE
): Int {
    var range = 0
    while (range < maxRange) {
        val distance = (range + 1).toFloat()
        val offsetDp = abs(coverFlowOffsetDp(distance, coverSizeDp))
        if (coverFlowAlpha(distance, offsetDp, edgeFadeStart, edgeFadeEnd) >=
            COVER_FLOW_VISIBLE_ALPHA_THRESHOLD
        ) {
            range++
        } else {
            break
        }
    }
    return range.coerceAtLeast(1)
}

// 超过 4.5 槽位的跳转先落到目标邻格，再走一格短弹簧
internal fun coverFlowSettleStartPage(page: Float, target: Float): Float =
    if (abs(target - page) > COVER_FLOW_JUMP_THRESHOLD_SLOTS) {
        target - if (target > page) 1f else -1f
    } else {
        page
    }

// 越远越淡；再按卡片中心到视口边缘的距离做一次二次淡出，避免卡片在屏幕边被硬切
private fun coverFlowAlpha(distance: Float, offsetDp: Float, edgeFadeStart: Float, edgeFadeEnd: Float): Float {
    var alpha = (1f - (distance - 1f) * 0.10f).coerceIn(0.42f, 1f)
    val distanceToCenter = abs(offsetDp)
    if (distanceToCenter > edgeFadeEnd) return 0f
    if (distanceToCenter > edgeFadeStart) {
        val progress = ((edgeFadeEnd - distanceToCenter) / (edgeFadeEnd - edgeFadeStart)).coerceIn(0f, 1f)
        alpha *= progress * progress
    }
    return alpha
}

// 卡片自己的歌名/歌手：跟随本卡片的位移/缩放/透明度，两行封顶，只对视口内的项组合；
// 正在播放的那首在歌名前加一个红点
@Composable
private fun CoverFlowCardLabel(
    item: QueueItem,
    isCurrent: Boolean,
    alpha: () -> Float,
    modifier: Modifier = Modifier
) {
    // 不做任何底衬（保持干净）：对比度交给下方流光渐变背景，靠相邻卡信息按重叠程度淡出避免压字
    Column(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha() }
            .padding(start = 6.dp, end = 6.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 歌名始终按卡片中线居中；当前曲目红点只是画在文本左侧的独立装饰，不参与宽度计算
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = item.title,
                color = MelodiaColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.drawBehind {
                    if (isCurrent) {
                        val radius = 3.dp.toPx()
                        drawCircle(
                            color = CurrentTrackDot,
                            radius = radius,
                            center = Offset(-(5.dp.toPx() + radius), size.height / 2f)
                        )
                    }
                }
            )
        }
        Text(
            text = item.artist,
            color = MelodiaColors.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

