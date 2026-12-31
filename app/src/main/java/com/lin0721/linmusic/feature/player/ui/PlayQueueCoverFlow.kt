package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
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
import androidx.compose.runtime.State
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
import androidx.compose.ui.input.pointer.PointerEventPass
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
import com.lin0721.linmusic.core.player.CoverSizeMid
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.QueueReplaceEvent
import com.lin0721.linmusic.core.player.coverUrlForSize
import com.lin0721.linmusic.core.player.quantizedCoverTargetPx
import com.lin0721.linmusic.core.player.rememberQueueItemCoverUrl
import com.lin0721.linmusic.core.ui.components.AntiFlickerCoverImage
import com.lin0721.linmusic.core.ui.components.PlayingEqualizerVisual
import com.lin0721.linmusic.core.ui.components.drawPlayingEqualizerBars
import com.lin0721.linmusic.core.ui.components.rememberPlayingEqualizerVisual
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
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.CoroutineStart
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
private const val COVER_FLOW_MAX_ROTATION_DEG = 62f
private const val COVER_FLOW_CENTER_SCALE = 1.10f
private const val COVER_FLOW_NEIGHBOR_SCALE = 0.82f
private const val COVER_FLOW_SCALE_DECAY = 0.10f
private const val COVER_FLOW_MIN_SCALE = 0.50f
private const val COVER_FLOW_CAMERA_RATIO = 3.0f
private const val COVER_FLOW_CAMERA_UNIT = 72f

// 卡片 = 封面 + 下方 40% 高的倒影（倒影与封面共用同一张位图、同一套圆角裁剪，只有一层镜像）
internal const val COVER_FLOW_CARD_HEIGHT_RATIO = 1.4f
internal const val CoverFlowReflectionRatio = 0.4f
// 信息条落在封面下方倒影的中段，预留高度取前后两版的中值，避免文字被底栏裁到
private val CoverFlowLabelReserve = 37.dp
// 唱片架整体（封面 + 倒影 + 信息条）相对垂直中心再往下移一点
// 封面、倒影、歌曲信息三件套整体下移：11dp → 26dp（共 +15dp），底部歌词块位置不动
private val CoverFlowVerticalShift = 26.dp
// 信息条相对封面单独再往上收一点，与封面分开调
private val CoverFlowLabelUpShift = 3.dp
// 信息条两行行高显式定值（3.5.24）：避让带下边界按信息区下沿做纯几何推导，行高必须是可测常量，
// 不能随平台字体度量漂移；布局（CoverFlowCardLabel）与避让带推导共用同一组常量
internal val CoverFlowLabelTitleLineHeight = 20.sp
internal val CoverFlowLabelArtistLineHeight = 16.sp
internal val CoverFlowLabelBottomPad = 2.dp
// 信息条垂直避让的等步长：居中卡不抬，距离每 +1 多抬一个步长（距离 1 与距离 2 各差同一步）。
// 可见信息只有约 5 张（距离 0..2），距离 2 封顶不再继续抬
internal val CoverFlowLabelLiftStep = 24.dp

// 信息条按槽位距离等步长抬高的阶梯：0 → 1 步 → 2 步封顶；左右对称共用同一高度
internal fun coverFlowLabelLift(distance: Float): Dp =
    CoverFlowLabelLiftStep * minOf(distance, 2f).coerceAtLeast(0f)

// 卡片盒 top 纯几何（与 PlayQueueCoverFlow 内布局同公式）：
// 「封面 + 倒影 + 信息条」整块先在视口内居中，再整体下移 CoverFlowVerticalShift
internal fun coverFlowCardTopDp(containerHeight: Dp, coverSize: Dp): Dp =
    ((containerHeight - (coverSize * COVER_FLOW_CARD_HEIGHT_RATIO + CoverFlowLabelReserve)) / 2)
        .coerceAtLeast(0.dp) + CoverFlowVerticalShift

// 信息条总高度纯几何：底部内边距 + 歌名行高 + 歌手行高（sp 按 fontScale 折算后转 px）
internal fun coverFlowLabelHeightPx(density: Float, fontScale: Float): Float =
    (CoverFlowLabelBottomPad.value +
        (CoverFlowLabelTitleLineHeight.value + CoverFlowLabelArtistLineHeight.value) * fontScale
        ) * density

// 信息条下沿纯几何：BottomCenter 对齐使布局 bottom 与卡片盒布局 bottom 重合，
// graphicsLayer 以信息条自身中心为轴等比缩放、再按槽位距离整体抬高：
// 下沿 = 布局 bottom − 半高 + 半高 × scale − 抬高量
internal fun coverFlowLabelBottomPx(
    cardLayoutBottomPx: Float,
    labelHeightPx: Float,
    labelScale: Float,
    labelLiftPx: Float
): Float =
    cardLayoutBottomPx - labelHeightPx / 2f + labelHeightPx / 2f * labelScale - labelLiftPx

// 稳定态（page 落格、distance = 0）居中封面外接 top 纯几何：卡片盒以中心为轴缩放，
// top 上移半高 ×(scale − 1)；与 CoverFlowCenterBounds provider 的四角投影在落格态（无旋转）等价
internal fun coverFlowCenterCardTopPx(cardTopPx: Float, cardHeightPx: Float, centerScale: Float): Float =
    cardTopPx + cardHeightPx / 2f - cardHeightPx / 2f * centerScale

// 稳定态居中卡信息条缩放：coverFlowScale(0) × 播放缩放（信息条不参与 3D 旋转/handoff/按压缩放）
internal fun coverFlowCenterLabelScale(playbackScale: Float): Float = coverFlowScale(0f) * playbackScale

// 拖动一页所需的位移同样以封面边长为单位；松手后走惯性滑行再吸附最近格位。
// 0.34 比参考实现的 0.70 松一倍：同样的手指位移能多翻一倍，拖动明显跟手
private const val COVER_FLOW_DRAG_RATIO = 0.34f
// 轻扫阈值同样下调（200 → 130 → 90 → 70 dp/s），小幅快扫也能翻页
private const val COVER_FLOW_FLING_THRESHOLD_DP = 70f
// 松手惯性滑行：以松手速度做单一连续指数衰减，摩擦系数按落点投影反解，
// 衰减自然停止处恰好落在目标格位，速度曲线全程连续、不换参；
// 只有亚格位尾差交给初速衔接的临界阻尼弹簧（观感即一次很小的自然吸附）。
// 轻扫（约 3 槽位/s）多滑约 1 格、快扫（8 槽位/s）约 2 格、快甩（16 槽位/s）3–4 格，
// 慢拖仍走原吸附手感
internal const val COVER_FLOW_FLING_FRICTION_MULTIPLIER = 1.0f
internal const val COVER_FLOW_FLING_ABS_VELOCITY_SLOTS = 0.4f
internal const val COVER_FLOW_FLING_MAX_VELOCITY_SLOTS = 16f
// 反解摩擦系数的上下界：solved = (|v0| − 阈值) / (距离 × 4.2)，
// 快甩（8–16 槽位/s 滑 2–4 格）解出约 0.9，轻扫（约 3 槽位/s 滑 1 格）约 0.62，
// 都落在界内按原手感滑行；只有慢速松手滑整格（解出 < 0.15 会拖 2 秒以上的尾巴）
// 或贴格位微距（解出很大）时触界，触界后剩余距离由速度连续的弹簧收尾
internal const val COVER_FLOW_FLING_MIN_FRICTION_MULTIPLIER = 0.35f
internal const val COVER_FLOW_FLING_MAX_FRICTION_MULTIPLIER = 6f
// 交给收尾弹簧的最大尾速（槽位/秒）：自然衰减结束时 |末速| < 0.4，此处只拦保护分支的异常尾速
internal const val COVER_FLOW_FLING_TAIL_VELOCITY_SLOTS = 0.8f
// exponentialDecay（frictionMultiplier=1）的基准速度衰减率：4.2 槽位/秒
internal const val COVER_FLOW_DECAY_RATE_PER_SECOND = 4.2f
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

// 后方唱片信息条：触摸淡入，静置隐藏时与底栏一致平滑淡出（两行歌名 + 歌手，高度按文字撑开）
private const val COVER_FLOW_LABEL_FADE_IN_MS = 160
internal const val COVER_FLOW_LABEL_FADE_OUT_MS = 240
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

// 队列整体替换（如顺序↔随机）分阶段动效：回中 → 后方旧唱片向当前唱片背后收拢 → 切换新列表 → 新唱片散开
// 节奏适度放缓 + 平滑 ease-in-out：整体时长放宽、错峰层次保持很小，观感更优雅不拖沓
internal const val QUEUE_REPLACE_GATHER_MS = 260
internal const val QUEUE_REPLACE_SPREAD_MS = 400
// 心动/随机切换预收拢后等待替换事件的宽限期：期内事件到达则直接切换+散开，
// 期后仍无事件（切换实际没改队列，如心动入口校验失败）则平滑散回原位，不卡在收拢态
internal const val QUEUE_REPLACE_PRE_COLLAPSE_EVENT_GRACE_MS = 700L
// 越靠后的唱片起势略晚，形成由近及远的汇聚/散开层次；首尾进度仍严格落在 0/1
internal const val QUEUE_REPLACE_MAX_STAGGER = 0.06f
// 起势前回中当前播放唱片用的弹簧：比常规落位更硬，缩短回中等待
internal const val QUEUE_REPLACE_RECENTER_STIFFNESS = 260f
// 收拢终点缩放：小于居中卡（1.10），完全藏到当前播放唱片背后
internal const val QUEUE_REPLACE_CONVERGE_SCALE = 0.78f
private val QueueReplaceGatherEasing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)
private val QueueReplaceSpreadEasing = CubicBezierEasing(0.45f, 0.05f, 0.25f, 1f)

// 封面圆角唯一来源：唱片架中心卡、沉浸封面、普通播放页封面统一用这一个值
internal val CoverFlowCorner = 14.dp
// 卡片圆角形状复用同一实例：跨半格/按下等父级重组时不为每张卡重复创建
private val CoverFlowCardShape = RoundedCornerShape(CoverFlowCorner)
// 倒影淡出用的透明蒙版：顶部只留约三成可见，很快淡到几乎看不见，避免出现实心镜像块。
// 3.5.31 起单例共享：过渡强度改经 drawRect 的 alpha 传入（DstIn 合成下源 alpha × 绘制 alpha
// 与把强度烘焙进各 stop 完全等效），绘制期不再每次 new Brush + 4 个 stop
internal val CoverFlowReflectionFade = coverFlowReflectionBrush(1f)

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
// 唱片架封面统一尺寸口径：侧边/全屏沉浸封面也直接复用该函数，保证同一可用区域下与唱片架封面完全一致
internal fun queueShelfCoverSize(availableWidth: Dp, availableHeight: Dp): Dp =
    minOf(
        availableWidth * 0.56f,
        (availableHeight - CoverFlowLabelReserve) / COVER_FLOW_CARD_HEIGHT_RATIO * 0.98f
    ).coerceIn(72.dp, 320.dp)

// 模式切换是否会改变队列：涉及心动或随机的一定伴随整队替换（进入心动拉取心动列表、
// 随机重排、离开心动还原原列表）；顺序 ↔ 单曲循环互换不改队列，不预收拢
internal fun modeSwitchAffectsQueue(from: PlayMode, to: PlayMode): Boolean =
    from != to && (
        from == PlayMode.INTELLIGENCE || to == PlayMode.INTELLIGENCE ||
            from == PlayMode.SHUFFLE || to == PlayMode.SHUFFLE
        )

// 唱片架几何列宽（3.5.23 手势对称性修复）：封面尺寸、边缘淡出等布局几何仍按「布局列宽」计算
// （竖屏全屏为 queuePortraitLayoutWidth 的居中列，可与面板宽不等），而 draggable/tap 手势层
// 所在的 cover flow 容器铺满整个面板宽——否则列外（面板左右两缘）没有任何子节点承接事件，
// 同一纵向高度上列内起手交给唱片架、列外起手被收起/展开手势认领，左右行为不对称。
// 未传布局列宽时退化为容器约束宽（侧边停靠/横屏布局列与面板等宽，行为不变）
internal fun coverFlowGeometryWidth(containerMaxWidth: Dp, layoutColumnWidth: Dp?): Dp =
    layoutColumnWidth ?: containerMaxWidth

// 惯性滑行的最终格位：指数衰减速度率 λ = 4.2 * frictionMultiplier（槽位/秒），
// 滑行终点 = 当前页 + (初速 − 速度阈值)/λ（与 exponentialDecay 的衰减曲线同参），
// 再吸附到最近格位。运行时滑行段中途越过该格位即停，不甩过目标再回弹。
// 落点还被夹在手势方向上（正向滑行至少到 ceil、负向至多到 floor）：
// 贴着格位边界时「最近格位」可能落在手势反方向，那一步反向回弹必须消除
internal fun coverFlowFlingTarget(page: Float, velocitySlots: Float): Float {
    if (abs(velocitySlots) <= COVER_FLOW_FLING_ABS_VELOCITY_SLOTS) {
        return page.roundToInt().toFloat()
    }
    val glide = (velocitySlots - sign(velocitySlots) * COVER_FLOW_FLING_ABS_VELOCITY_SLOTS) /
        (COVER_FLOW_DECAY_RATE_PER_SECOND * COVER_FLOW_FLING_FRICTION_MULTIPLIER)
    val nearest = (page + glide).roundToInt().toFloat()
    return if (velocitySlots > 0f) {
        maxOf(nearest, ceil(page))
    } else {
        minOf(nearest, floor(page))
    }
}

// 松手速度换算成唱片架 page 速度：draggable 给的是屏幕像素速度（向右为正），
// 而拖动阶段 page 与手指方向相反（remaining = -delta / …，手指左滑 → page 增大），
// 惯性滑行必须沿用同一符号，否则落点会落到手势的反方向，表现为反向弹好几格
internal fun coverFlowFlingVelocitySlots(velocityPxPerSec: Float, coverPx: Float): Float {
    if (coverPx <= 0f) return 0f
    return (-velocityPxPerSec / (coverPx * COVER_FLOW_DRAG_RATIO))
        .coerceIn(-COVER_FLOW_FLING_MAX_VELOCITY_SLOTS, COVER_FLOW_FLING_MAX_VELOCITY_SLOTS)
}

// 惯性滑行用的指数衰减规格：与目标投影同一衰减率，保证滑行终点与投影一致
internal fun coverFlowFlingDecaySpec(): DecayAnimationSpec<Float> =
    exponentialDecay(
        frictionMultiplier = COVER_FLOW_FLING_FRICTION_MULTIPLIER,
        absVelocityThreshold = COVER_FLOW_FLING_ABS_VELOCITY_SLOTS
    )

// 单一连续衰减：按「落点投影」反解摩擦系数。投影公式 距离 = (|v0| − 阈值) / (4.2 × 摩擦系数)
// 的逆运算：给定落点距离，求出让指数衰减恰好在该距离处降到速度阈值（自然停止）的摩擦系数。
// 用它驱动 animateDecay，衰减自然停止处就是目标格位，全程同一条指数曲线、速度连续，
// 不再有「滑行段 + 吸附段」两套参数在接缝处跳变
internal fun coverFlowFlingFrictionMultiplier(velocitySlots: Float, distanceSlots: Float): Float {
    if (distanceSlots <= 0.001f) return COVER_FLOW_FLING_FRICTION_MULTIPLIER
    val solved = (abs(velocitySlots) - COVER_FLOW_FLING_ABS_VELOCITY_SLOTS) /
        (distanceSlots * COVER_FLOW_DECAY_RATE_PER_SECOND * COVER_FLOW_FLING_FRICTION_MULTIPLIER)
    // 下界防「慢速松手滑一整格拖出冗长尾巴」，上界防微距离时衰减过快接近生硬对齐；
    // 触界时衰减自然停在投影点、剩余亚格位距离交给速度连续的临界阻尼弹簧吸掉，接缝仍然无感
    return solved.coerceIn(
        COVER_FLOW_FLING_MIN_FRICTION_MULTIPLIER,
        COVER_FLOW_FLING_MAX_FRICTION_MULTIPLIER
    )
}

internal fun coverFlowFlingDecaySpecFor(frictionMultiplier: Float): DecayAnimationSpec<Float> =
    exponentialDecay(
        frictionMultiplier = frictionMultiplier,
        absVelocityThreshold = COVER_FLOW_FLING_ABS_VELOCITY_SLOTS
    )

// 当前播放曲目歌名前的小红点颜色移至 CurrentTrackInfoDot.kt（唱片架与沉浸态顶栏共用）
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

// 居中封面几何查询结果：bounds = 居中卡外接框（root 坐标，含缩放/旋转/透视外接，供形态过渡目标矩形
// 与避让带上边界）；labelBottomPx = 居中卡歌曲信息区（歌名/歌手两行）实际下沿（root px，含信息条
// 缩放与抬高，供避让带下边界）
internal data class CoverFlowCenterGeometry(
    val bounds: Rect,
    val labelBottomPx: Float
)

// 居中封面几何查询：上层切到纯歌词形态时按需取当前居中封面在屏幕上的真实外接框（含缩放/旋转/透视），
// 避免每帧回调触发父级重组
internal class CoverFlowCenterBounds {
    internal var provider: (() -> CoverFlowCenterGeometry?)? = null
    fun current(): CoverFlowCenterGeometry? = provider?.invoke()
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
    // 播放模式切换导致队列内容/顺序变化时由播放器层发出的确定性替换事件（携带前后队列快照）
    replaceEvent: QueueReplaceEvent? = null,
    onReplaceEventHandled: (Long) -> Unit = {},
    // 心动/随机相关模式切换的预收拢请求：唱片架页在模式按钮按下瞬间递增，
    // 唱片架先开始回中+收拢后方唱片，不等队列替换事件
    modePreCollapseTick: Int = 0,
    // 外部（唱片架页）空白处双击时递增，用于把正在播放的那张滑回居中
    recenterRequest: Int = 0,
    // 整页任意触摸都会投递一次，用来重置静置计时
    interactionChannel: ReceiveChannel<Unit>? = null,
    // 触摸唱片信息条时通知页面：与整页其它区域一致地显示顶栏/底栏并重置 5 秒静置计时
    onInfoBarInteraction: () -> Unit = {},
    // 当前播放歌曲封面是否已居中（供页面层判断空白双击语义：回中或切换红心）
    onCurrentCenteredChange: (Boolean) -> Unit = {},
    // 居中封面屏幕外接框查询，供切到歌词形态时把封面从唱片架连续平移到左侧
    centerBounds: CoverFlowCenterBounds? = null,
    // 过渡期间居中卡片的透明度（0 与浮动封面同帧交接，避免旧封面残留/闪帧）
    centerCardAlphaProvider: (() -> Float)? = null,
    // 过渡期间居中卡片倒影/信息条的淡入淡出（与形态进度同一条通道）
    centerRevealAlphaProvider: (() -> Float)? = null,
    // 后方（非居中）卡片歌曲信息是否显示：与页面触摸计时同源，播放中静置 5 秒/滑动结束 5 秒后隐藏，暂停时常显
    cardInfoVisible: Boolean = false,
    // 每张卡片歌曲信息行首红心小红点的状态查询：未红心与文字同色，已红心用主色（primary）
    isItemLiked: (QueueItem) -> Boolean = { false },
    // 仅当共享封面交接完成、居中卡倒影可见时才组合居中卡镜像倒影
    centerReflectionVisible: Boolean = true,
    // 仅唱片架可见且处于稳定形态时启用队列整体替换分阶段动效；其他情况保持原即时刷新
    animateQueueReplace: Boolean = true,
    // 布局几何列宽（封面尺寸/边缘淡出的计算基准）：手势层铺满容器宽后几何仍按布局列宽算，
    // 卡片尺寸与边缘淡出与 3.5.22 完全一致；不传（侧边/横屏布局列与容器等宽）时用容器约束宽
    geometryWidth: Dp? = null,
    // 3.5.31 六项之 5：拖动或落位动画进行中（browsing=true）通知宿主把背景光斑相位定格，
    // 让每帧 GPU 预算让位给翻页与惯性；落位结束自动恢复，离开组合时复位防止定格卡死
    onBackdropHoldChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (queue.isEmpty()) return
    val motion = LocalUiMotion.current
    val scope = rememberCoroutineScope()
    // 实际渲染的队列/下标：整体替换时先保留旧列表播放收拢，收拢到位再切换成新列表
    var displayedQueue by remember { mutableStateOf(queue) }
    var displayedIndex by remember { mutableIntStateOf(currentIndex) }
    val size = displayedQueue.size
    var page by remember { mutableFloatStateOf(currentIndex.coerceAtLeast(0).toFloat()) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var replaceJob by remember { mutableStateOf<Job?>(null) }
    var replaceActive by remember { mutableStateOf(false) }
    // 心动/随机切换预收拢进行中：收拢已启动，等待替换事件（事件到达直接切换+散开）或宽限期散回
    var preCollapseActive by remember { mutableStateOf(false) }
    var preCollapseJob by remember { mutableStateOf<Job?>(null) }
    // 0 = 正常散开位置，1 = 全部收拢到居中唱片背后；只由绘制期读取，不逐帧重组
    val replaceConverge = remember { Animatable(0f) }
    val replaceConvergeProvider: () -> Float = remember { { replaceConverge.value } }
    // 上一次观测到的队列实例与当前下标：用来区分「真正的切歌」和「切随机/列表导致的队列重排」
    var observedQueue by remember { mutableStateOf(queue) }
    var observedIndex by remember { mutableIntStateOf(currentIndex) }
    // 替换动画代次：重启动画时让旧协程的收尾不再改写新动画状态
    var replaceGeneration by remember { mutableIntStateOf(0) }
    val latestQueue by rememberUpdatedState(queue)
    val latestIndex by rememberUpdatedState(currentIndex)

    // 浏览中（拖动或落位动画未结束）：每张可见唱片下方显示自己的歌名/歌手；
    // 落位后整体淡出，只留居中项的信息。开关只在拖动开始/落位结束时各切一次，不逐帧改
    var browsing by remember { mutableStateOf(false) }
    // 3.5.31 六项之 5：browsing 开关同步给宿主背景定格通道（只在开关翻转时各执行一次，
    // 不逐帧回调）；离开组合时复位并收尾动画协程，防止拖动中途退出把定格通道留在 true
    val latestOnBackdropHoldChange by rememberUpdatedState(onBackdropHoldChange)
    LaunchedEffect(browsing) {
        latestOnBackdropHoldChange(browsing)
    }
    DisposableEffect(Unit) {
        onDispose {
            replaceJob?.cancel()
            preCollapseJob?.cancel()
            latestOnBackdropHoldChange(false)
        }
    }
    // 按下中的卡片槽位：整张唱片（含信息条）都在同一块命中区域里，按下时给对应卡片一点缩放反馈
    var pressedSlot by remember { mutableStateOf<Int?>(null) }
    val labelAlpha = remember { Animatable(0f) }
    LaunchedEffect(cardInfoVisible) {
        labelAlpha.animateTo(
            targetValue = if (cardInfoVisible) 1f else 0f,
            animationSpec = motion.tween(
                durationMillis = if (cardInfoVisible) {
                    COVER_FLOW_LABEL_FADE_IN_MS
                } else {
                    COVER_FLOW_LABEL_FADE_OUT_MS
                }
            )
        )
    }

    // 播放/暂停时整排封面轻微缩放：幅度很小，短过渡，避免跳动感；
    // 保留 State 传给每张卡在 graphicsLayer 内读取，播放/暂停缩放动画期间不触发整排卡片重组
    val playbackScaleState = animateFloatAsState(
        targetValue = if (isPlaying) COVER_FLOW_PLAYING_SCALE else COVER_FLOW_PAUSED_SCALE,
        animationSpec = tween(COVER_FLOW_PLAYBACK_SCALE_MS),
        label = "cover_flow_playback_scale"
    )
    // 当前播放歌曲封面是否已居中：只读快照，供页面层决定空白双击是回中还是切换红心
    val currentCentered by remember(displayedIndex, size) {
        derivedStateOf {
            if (size <= 0 || displayedIndex !in 0 until size) return@derivedStateOf false
            val target = displayedIndex + ((page - displayedIndex) / size).roundToInt() * size
            abs(page - target) < 0.01f
        }
    }
    val latestOnCurrentCenteredChange by rememberUpdatedState(onCurrentCenteredChange)
    LaunchedEffect(currentCentered) { latestOnCurrentCenteredChange(currentCentered) }

    // 首次布局前为空，避免上层在拿到真实屏幕位置前取到 (0,0) 的封面矩形
    var flowOrigin by remember { mutableStateOf<Offset?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { flowOrigin = it.positionInRoot() }
        ) {
            // 先扣掉信息条的高度，保证「封面 + 倒影 + 两行信息」整块落在视口内，不会被底栏裁掉。
            // 几何按布局列宽（geometryWidth）计算，容器（手势层）可铺满面板宽；居中卡 left 用
            // 容器宽推导，布局列居中时两者的绝对落点完全一致
            val geoWidth = coverFlowGeometryWidth(maxWidth, geometryWidth)
            val coverSize = queueShelfCoverSize(geoWidth, maxHeight)
            val density = LocalDensity.current
            val coverPx = with(density) { coverSize.toPx() }
            val cardTop = coverFlowCardTopDp(maxHeight, coverSize)
            val centeredLeft = (maxWidth - coverSize) / 2
            val cardTopPx = with(density) { cardTop.toPx() }
            val centeredLeftPx = with(density) { centeredLeft.toPx() }
            val labelReservePx = with(density) { CoverFlowLabelReserve.toPx() }
            // 信息条总高度（px）：与避让带下边界的纯几何共用同一公式与常量
            val labelHeightPx = coverFlowLabelHeightPx(density.density, density.fontScale)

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
                    val scale = coverFlowScale(distance) * playbackScaleState.value * handoffScale(distance)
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
                    // 3.5.24 避让带下边界：居中卡信息区（歌名/歌手两行）的实际下沿。
                    // 信息条 BottomCenter 对齐卡片盒（布局 bottom 与卡片盒布局 bottom 重合），不参与 3D 旋转，
                    // graphicsLayer 只做等比缩放（coverFlowScale × 播放缩放，不含 handoff/按压）与按槽位距离抬高
                    val cardLayoutBottomPx = baseY + coverPx * COVER_FLOW_CARD_HEIGHT_RATIO
                    val labelScale = coverFlowScale(distance) * playbackScaleState.value
                    val labelLiftPx = coverFlowLabelLift(distance).value * density.density
                    CoverFlowCenterGeometry(
                        bounds = Rect(baseX + minX, baseY + minY, baseX + maxX, baseY + maxY),
                        labelBottomPx = coverFlowLabelBottomPx(
                            cardLayoutBottomPx = cardLayoutBottomPx,
                            labelHeightPx = labelHeightPx,
                            labelScale = labelScale,
                            labelLiftPx = labelLiftPx
                        )
                    )
                }
            }
            DisposableEffect(centerBounds) {
                onDispose {
                    centerBounds?.provider = null
                }
            }

            // 松手速度直接作为弹簧初速：先快后慢收敛落位；静置回中同样走这条曲线（初速为 0）
            suspend fun animatePageTo(
                target: Float,
                velocityPxPerSec: Float,
                stiffness: Float = COVER_FLOW_SETTLE_STIFFNESS
            ) {
                if (!motion.enabled || abs(target - page) < 0.001f) {
                    page = target
                    return
                }
                val velocitySlots = (velocityPxPerSec / (coverPx * COVER_FLOW_DRAG_RATIO))
                    .coerceIn(-COVER_FLOW_MAX_SETTLE_VELOCITY_SLOTS, COVER_FLOW_MAX_SETTLE_VELOCITY_SLOTS)
                animate(
                    initialValue = page,
                    targetValue = target,
                    initialVelocity = velocitySlots,
                    animationSpec = motion.spec(
                        spring(
                            dampingRatio = COVER_FLOW_SETTLE_DAMPING,
                            stiffness = stiffness,
                            visibilityThreshold = 0.001f
                        )
                    )
                ) { value, _ -> page = value }
            }

            fun settleTo(target: Float, velocityPxPerSec: Float) {
                settleJob?.cancel()
                if (!motion.enabled || abs(target - page) < 0.001f) {
                    page = target
                    browsing = false
                    return
                }
                settleJob = scope.launch {
                    animatePageTo(target, velocityPxPerSec)
                    browsing = false
                }
            }

            // 取消预收拢协程：替换事件到达或普通队列变化时调用；收拢进度保留给后续流程续用
            fun cancelPreCollapse() {
                preCollapseJob?.cancel()
                preCollapseJob = null
                preCollapseActive = false
            }

            // 松手惯性：单一连续衰减。摩擦系数按「落点投影」反解（与投影公式同参互逆），
            // 以松手速度做指数衰减，衰减自然停止处恰好落在目标格位，全程同一条曲线、速度连续；
            // 只剩不足一帧的亚格位尾差时交给临界阻尼弹簧，并把衰减末速作为弹簧初速带入——
            // 接缝处速度不跳变，观感就是一次很小的自然吸附（≤0.1 格量级），不生硬对齐也不冲过头。
            // 落点仍由 coverFlowFlingTarget 决定（随速度单调），慢速松手（低于阈值）仍走原吸附手感
            fun flingAndSettle(velocityPxPerSec: Float) {
                settleJob?.cancel()
                if (!motion.enabled) {
                    settleTo(page.roundToInt().toFloat(), 0f)
                    return
                }
                settleJob = scope.launch {
                    val v0 = coverFlowFlingVelocitySlots(velocityPxPerSec, coverPx)
                    val target = coverFlowFlingTarget(page, v0)
                    var tailVelocitySlots = 0f
                    if (abs(target - page) > 0.001f && abs(v0) > COVER_FLOW_FLING_ABS_VELOCITY_SLOTS) {
                        val friction = coverFlowFlingFrictionMultiplier(v0, abs(target - page))
                        AnimationState(initialValue = page, initialVelocity = v0).animateDecay(
                            coverFlowFlingDecaySpecFor(friction)
                        ) {
                            val value = this.value
                            // 指数衰减不会越过自身投影终点；此保护只防逐帧积分的取整误差，
                            // 命中时把衰减末速原样交给弹簧，弹簧在格位上做出一次微小自然回弹后停住
                            if ((v0 > 0f && value >= target) || (v0 < 0f && value <= target)) {
                                page = target
                                tailVelocitySlots = this.velocity
                                cancelAnimation()
                            } else {
                                page = value
                                tailVelocitySlots = this.velocity
                            }
                        }
                    } else if (abs(v0) > 0f) {
                        // 松手速度低于衰减阈值：不进衰减段，速度直接由弹簧衔接（慢速轻放不生硬停住）
                        tailVelocitySlots = v0
                    }
                    // 收尾：只吸亚格位尾差，带入衰减末速保持速度连续；临界阻尼不冲过头。
                    // 尾速限幅：自然结束时 |末速| < 阈值(0.4)，只有防取整误差的保护分支可能更大，
                    // 限到 0.8 槽位/s 后临界阻尼弹簧的最大过冲 ≤ 0.03 格，符合「很小的自然吸附」
                    if (abs(target - page) > 0.001f) {
                        val tail = tailVelocitySlots.coerceIn(
                            -COVER_FLOW_FLING_TAIL_VELOCITY_SLOTS,
                            COVER_FLOW_FLING_TAIL_VELOCITY_SLOTS
                        )
                        animatePageTo(target, tail * coverPx * COVER_FLOW_DRAG_RATIO)
                    }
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
            val edgeFadeStart = geoWidth.value / 2f - 80f
            val edgeFadeEnd = edgeFadeStart + 80f + coverSize.value * 0.5f
            // 拖动/落位过程中 page 每帧都在变，所以整条链路上不在（组合期）读它：
            // 只有「整页跨到下一格」「越过半格」时用 derivedStateOf 触发一次重组，逐卡的几何全部放到绘制期算
            val centerSlot by remember { derivedStateOf { page.roundToInt() } }
            // 叠放层级按与连续中心位置的距离决定：越近越后画（在上）；排序只在跨过半格时变化，
            // 用半格刻度做 derivedStateOf，拖动过程中不会逐帧重组
            val orderTick by remember { derivedStateOf { floor(page * 2f).toInt() } }
            // 稳定可见窗口按 coverFlowAlpha >= 0.15 反推；拖动/落位时多留一格用 240 低清
            val baseVisibleRange = remember(geoWidth, coverSize) {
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
            // 接近中心的卡片提前切到高清档：升级点落在可见窗口外一格（alpha < 0.15 基本不可见），
            // 避免卡片滑到中心时才换 URL/缓存键造成可见重载
            val highResDistance = baseVisibleRange + 1f
            // 自远向近绘制，离连续中心最近的项最后画、压住后方卡片；半格区间内距离次序恒定
            val drawOrder = remember(visibleSlots, orderTick) {
                val centerRef = (orderTick + 0.5f) / 2f
                visibleSlots.sortedByDescending { abs(it - centerRef) }
            }
            // 队列里同一首歌可能出现多次：按「songId + 第几次出现」给卡片做稳定 key，重排时复用而不是重建
            val songOccurrences = remember(displayedQueue) {
                val seen = HashMap<Long, Int>()
                IntArray(displayedQueue.size) { i ->
                    val id = displayedQueue[i].songId
                    val occurrence = seen[id] ?: 0
                    seen[id] = occurrence + 1
                    occurrence
                }
            }
            // 稳定 lambda 身份：跨半格 / 按下反馈等父级重组时，逐卡参数保持一致才能整排跳过重组
            val pageProvider: () -> Float = remember { { page } }
            val labelAlphaProvider: (Float) -> Float = remember {
                { distance ->
                    val centered = if (distance < 0.5f) 1f else 0f
                    // 相邻卡的歌名会在重叠区压到中心卡下面：按重叠程度淡出，中心卡信息始终最清晰
                    val overlapFade = ((distance - 0.42f) / 0.58f).coerceIn(0f, 1f)
                    val browsingAlpha = labelAlpha.value * overlapFade *
                        (COVER_FLOW_LABEL_MAX_DISTANCE - distance).coerceIn(0f, 1f)
                    maxOf(centered, browsingAlpha)
                }
            }
            // 卡片落点 modifier 也保持稳定身份：centeredLeft/cardTop 只随容器尺寸变化，
            // 拖动、按下、跨半格引发的父级重组不再为每张卡新建 Modifier
            val cardOffsetModifier = remember(centeredLeft, cardTop) {
                Modifier.offset(x = centeredLeft, y = cardTop)
            }

            // 启动四段替换动效：回中 → 旧唱片收拢 → 切换新列表 → 新唱片散开。
            // 每次启动递增代次，旧协程即使稍后收尾也不会覆盖新动画状态；连续快速切换直接重启
            fun startQueueReplace(
                fromQueue: List<QueueItem>,
                fromIndex: Int,
                targetQueueFallback: List<QueueItem>,
                targetIndexFallback: Int
            ) {
                if (fromQueue.isEmpty() || targetQueueFallback.isEmpty()) return
                settleJob?.cancel()
                cancelPreCollapse()
                replaceJob?.cancel()
                replaceJob = null
                // 视觉起点：连续快速切换时事件携带的 from 可能是界面从未展示过的中间队列，
                // 若当前画面既不是事件前快照也不是目标队列，就从当前实际展示的队列重启，避免跳变
                val displayedMatchesFrom = sameQueueSongOrder(displayedQueue, fromQueue)
                val displayedIsTarget = sameQueueSongOrder(displayedQueue, targetQueueFallback)
                val useDisplayedAsSource = displayedQueue.isNotEmpty() &&
                    !displayedMatchesFrom && !displayedIsTarget
                val visualQueue = if (useDisplayedAsSource) displayedQueue else fromQueue
                val sourceIndex = (if (useDisplayedAsSource) displayedIndex else fromIndex)
                    .coerceIn(0, visualQueue.lastIndex)
                val keepBrowsingOffset = sameQueueSongOrder(displayedQueue, visualQueue)
                displayedQueue = visualQueue
                displayedIndex = sourceIndex
                // 已经在展示旧队列时保留当前浏览偏移，让回中阶段把唱片滑回居中；否则直接落在旧当前项
                if (!keepBrowsingOffset) page = sourceIndex.toFloat()
                val generation = ++replaceGeneration
                replaceActive = true
                val job = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        // 1. 当前播放唱片未居中时先滑回居中，作为后续汇聚的锚点
                        val oldSize = visualQueue.size
                        val oldCurrentSlot = sourceIndex +
                            ((page - sourceIndex) / oldSize).roundToInt() * oldSize
                        if (abs(oldCurrentSlot - page) > 0.01f) {
                            browsing = true
                            animatePageTo(
                                target = oldCurrentSlot.toFloat(),
                                velocityPxPerSec = 0f,
                                stiffness = QUEUE_REPLACE_RECENTER_STIFFNESS
                            )
                            browsing = false
                        }
                        // 2. 后方原有唱片向当前播放唱片背后汇聚收拢；连续快速切换时从当前汇聚进度续播，不跳回散开位
                        replaceConverge.animateTo(
                            targetValue = 1f,
                            animationSpec = motion.tween(
                                durationMillis = QUEUE_REPLACE_GATHER_MS,
                                easing = QueueReplaceGatherEasing
                            )
                        )
                        // 3. 解析最新目标：若队列流晚于事件到达仍停在切换前快照或当前旧画面，则使用事件携带的新队列
                        val latestQ = latestQueue
                        val latestI = latestIndex
                        val latestMatchesTarget = sameQueueSongOrder(latestQ, targetQueueFallback)
                        val latestIsStale = !latestMatchesTarget && (
                            latestQ.isEmpty() ||
                                sameQueueSongOrder(latestQ, fromQueue) ||
                                sameQueueSongOrder(latestQ, visualQueue)
                            )
                        val targetQueue = if (latestIsStale) targetQueueFallback else latestQ
                        val targetIndex = (if (latestIsStale) targetIndexFallback else latestI)
                            .coerceIn(0, (targetQueue.size - 1).coerceAtLeast(0))
                        displayedQueue = targetQueue
                        displayedIndex = targetIndex
                        page = targetIndex.toFloat()
                        observedQueue = targetQueue
                        observedIndex = targetIndex
                        // 4. 新列表唱片从当前唱片背后散开回各自位置
                        replaceConverge.animateTo(
                            targetValue = 0f,
                            animationSpec = motion.tween(
                                durationMillis = QUEUE_REPLACE_SPREAD_MS,
                                easing = QueueReplaceSpreadEasing
                            )
                        )
                        // 过渡期间若有普通队列/下标变化未走替换流程，收尾时对齐到最新状态
                        val endQueue = latestQueue
                        val endIndex = latestIndex
                        if (endQueue.isNotEmpty() && endIndex in endQueue.indices &&
                            (endQueue !== displayedQueue || endIndex != displayedIndex)
                        ) {
                            val centerSlot = page.roundToInt()
                            val centerSongId = displayedQueue.getOrNull(
                                modulo(centerSlot, displayedQueue.size)
                            )?.songId
                            val newSlot = endQueue.indexOfFirst { it.songId == centerSongId }
                            page = if (newSlot >= 0) {
                                val wrap = ((page - newSlot) / endQueue.size).roundToInt() * endQueue.size
                                newSlot + wrap + (page - centerSlot)
                            } else {
                                endIndex.toFloat()
                            }
                            displayedQueue = endQueue
                            displayedIndex = endIndex
                            observedQueue = endQueue
                            observedIndex = endIndex
                        }
                    } finally {
                        if (replaceGeneration == generation) {
                            replaceActive = false
                            replaceJob = null
                        }
                    }
                }
                replaceJob = job
                job.start()
            }

            // 心动/随机切换预收拢：模式按钮按下即开始（不等队列替换事件）。
            // 复用替换动效的前两段（回中 + 收拢，同一节奏参数）；收拢到位后等待替换事件——
            // 事件到达走完整替换流程（收拢已到位，直接切换+散开）；宽限期内没有事件
            // （切换实际没改队列，如心动入口校验失败）则平滑散回原位，不卡在收拢态
            fun startPreCollapse() {
                if (replaceActive || preCollapseActive) return
                if (displayedQueue.isEmpty()) return
                settleJob?.cancel()
                preCollapseActive = true
                preCollapseJob = scope.launch {
                    try {
                        val oldSize = displayedQueue.size
                        val oldCurrentSlot = displayedIndex +
                            ((page - displayedIndex) / oldSize).roundToInt() * oldSize
                        if (abs(oldCurrentSlot - page) > 0.01f) {
                            browsing = true
                            animatePageTo(
                                target = oldCurrentSlot.toFloat(),
                                velocityPxPerSec = 0f,
                                stiffness = QUEUE_REPLACE_RECENTER_STIFFNESS
                            )
                            browsing = false
                        }
                        replaceConverge.animateTo(
                            targetValue = 1f,
                            animationSpec = motion.tween(
                                durationMillis = QUEUE_REPLACE_GATHER_MS,
                                easing = QueueReplaceGatherEasing
                            )
                        )
                        delay(QUEUE_REPLACE_PRE_COLLAPSE_EVENT_GRACE_MS)
                        if (preCollapseActive && !replaceActive) {
                            preCollapseActive = false
                            replaceConverge.animateTo(
                                targetValue = 0f,
                                animationSpec = motion.tween(
                                    durationMillis = QUEUE_REPLACE_SPREAD_MS,
                                    easing = QueueReplaceSpreadEasing
                                )
                            )
                        }
                    } finally {
                        if (preCollapseActive) {
                            preCollapseActive = false
                            preCollapseJob = null
                        }
                    }
                }
            }

            // 只响应 tick 的「变化」：唱片架子树在沉浸期间不组合、切回唱片架时整树重建，
            // 若直接按初值判断，历史 tick（>0）会让每次形态切换都重放一次预收拢/收拢展开
            var lastPreCollapseTick by remember { mutableIntStateOf(modePreCollapseTick) }
            LaunchedEffect(modePreCollapseTick) {
                if (modePreCollapseTick != lastPreCollapseTick) {
                    lastPreCollapseTick = modePreCollapseTick
                    if (modePreCollapseTick > 0) startPreCollapse()
                }
            }

            // 播放模式切换导致的整队替换：播放器层在队列/模式都落定后发出事件，携带前后快照，
            // 不再依赖多个 StateFlow 的到达顺序；不在唱片架态时事件保留到回到唱片架再播
            LaunchedEffect(replaceEvent?.id, animateQueueReplace) {
                val event = replaceEvent ?: return@LaunchedEffect
                if (!animateQueueReplace) return@LaunchedEffect
                startQueueReplace(
                    fromQueue = event.fromQueue,
                    fromIndex = event.fromIndex,
                    targetQueueFallback = event.toQueue,
                    targetIndexFallback = event.toIndex
                )
                onReplaceEventHandled(event.id)
            }

            // 队列整体替换（反转、整表替换等非模式切换）：先回中当前播放项，再让旧唱片收拢到当前唱片背后，
            // 收拢到位后切换成新列表，新唱片从当前唱片背后散开；普通切歌/拖动/增量增删仍走原即时逻辑
            LaunchedEffect(queue, currentIndex, animateQueueReplace) {
                val newQueue = queue
                val newIndex = currentIndex
                val sameObserved = newQueue === observedQueue && newIndex == observedIndex
                if (!animateQueueReplace && replaceActive) {
                    replaceGeneration++
                    replaceJob?.cancel()
                    replaceJob = null
                    replaceConverge.snapTo(0f)
                    replaceActive = false
                    settleJob?.cancel()
                    if (newQueue.isNotEmpty() && newIndex in newQueue.indices) {
                        displayedQueue = newQueue
                        displayedIndex = newIndex
                        page = (
                            newIndex + ((page - newIndex) / newQueue.size).roundToInt() * newQueue.size
                            ).toFloat()
                    }
                    observedQueue = newQueue
                    observedIndex = newIndex
                    browsing = false
                    return@LaunchedEffect
                }
                if (sameObserved) return@LaunchedEffect
                val queueChanged = newQueue !== observedQueue
                val indexChanged = newIndex != observedIndex
                observedQueue = newQueue
                observedIndex = newIndex
                if (preCollapseActive && !replaceActive && (queueChanged || indexChanged)) {
                    // 预收拢期间来了普通队列/下标变化（非模式替换）：取消预收拢并恢复散开，按即时逻辑刷新
                    cancelPreCollapse()
                    replaceConverge.snapTo(0f)
                    settleJob?.cancel()
                }
                if (newQueue.isEmpty() || newIndex !in newQueue.indices) {
                    replaceGeneration++
                    replaceJob?.cancel()
                    replaceJob = null
                    replaceConverge.snapTo(0f)
                    replaceActive = false
                    settleJob?.cancel()
                    displayedQueue = newQueue
                    displayedIndex = newIndex
                    browsing = false
                    return@LaunchedEffect
                }
                if (replaceActive) {
                    // 替换动效进行中：由替换流程统一消费最新队列，不在这里取消动画
                    return@LaunchedEffect
                }
                val oldQueue = displayedQueue
                val oldIndex = displayedIndex
                val oldSongId = oldQueue.getOrNull(oldIndex)?.songId
                val newSongId = newQueue.getOrNull(newIndex)?.songId

                if (queueChanged && animateQueueReplace && oldQueue.isNotEmpty() &&
                    isWholesaleQueueChange(oldQueue, newQueue)
                ) {
                    startQueueReplace(oldQueue, oldIndex, newQueue, newIndex)
                    return@LaunchedEffect
                }

                if (queueChanged) {
                    settleJob?.cancel()
                    if (oldQueue.isNotEmpty()) {
                        val centerSlot = page.roundToInt()
                        val centerSongId = oldQueue[modulo(centerSlot, oldQueue.size)].songId
                        val newSlot = newQueue.indexOfFirst { it.songId == centerSongId }
                        if (newSlot >= 0) {
                            // 保留小数偏移与环形圈数，重排后画面不跳、不转整圈
                            val wrap = ((page - newSlot) / newQueue.size).roundToInt() * newQueue.size
                            page = newSlot + wrap + (page - centerSlot)
                        } else {
                            page = newIndex.toFloat()
                        }
                    } else {
                        page = newIndex.toFloat()
                    }
                    displayedQueue = newQueue
                    displayedIndex = newIndex
                } else if (indexChanged) {
                    displayedIndex = newIndex
                }
                // 当前播放的歌曲真的换了：平滑滑回它（重排但歌曲不变、或原本就在居中时都不会动）
                if (newSongId != oldSongId || (!queueChanged && indexChanged)) {
                    val target = newIndex + ((page - newIndex) / newQueue.size).roundToInt() * newQueue.size
                    if (abs(target - page) > 0.01f) settleTo(target.toFloat(), 0f)
                }
            }

            // 当前播放项所在的等价槽位（环形排布下取最近的等价位置，避免转整圈）
            fun currentSlot(): Float =
                (displayedIndex + ((page - displayedIndex) / size).roundToInt() * size).toFloat()

            // 唱片架页空白处双击：把正在播放的那张滑回居中，与手势层的双击回中同一套落位
            LaunchedEffect(recenterRequest) {
                if (recenterRequest > 0 && !replaceActive && displayedIndex in 0 until size) {
                    browsing = true
                    settleTo(currentSlot(), 0f)
                }
            }

            // 静置 7 秒没有任何交互（拖动/点击/控制条操作都会重置），自动把当前播放项滑回居中；
            // 切歌时也重新计时；已经居中则不做任何动画
            LaunchedEffect(interactionChannel, displayedIndex, size) {
                if (displayedIndex !in 0 until size) return@LaunchedEffect
                while (true) {
                    val interacted = withTimeoutOrNull(COVER_FLOW_IDLE_RECENTER_MS) {
                        interactionChannel?.receive() ?: awaitCancellation()
                    }
                    if (interacted == null && !replaceActive) {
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
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        enabled = !replaceActive && !preCollapseActive,
                        onDragStarted = {
                            settleJob?.cancel()
                            browsing = true
                        },
                        onDragStopped = { velocity ->
                            val threshold = COVER_FLOW_FLING_THRESHOLD_DP * density.density
                            if (abs(velocity) >= threshold) {
                                flingAndSettle(velocity)
                            } else {
                                settleTo(page.roundToInt().toFloat(), 0f)
                            }
                        }
                    )
            ) {
                // 卡片背后的整页手势层：单击按落点找最近卡片，但命中范围严格限定在封面本体矩形内
                // （不含倒影、不含信息条），后方/被压住的卡片也能点中；非居中项一次滑到居中、
                // 居中项开始播放。双击非居中封面滑到居中并直接播放；双击居中封面沿用单击居中的
                // 播放/暂停逻辑；双击空白处由页面层处理（未居中回中，已居中切换红心）。
                // 倒影/信息条都算空白，不消费点击，冒泡到页面层统一处理
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(
                            size,
                            displayedIndex,
                            coverPx,
                            baseVisibleRange,
                            cardTopPx,
                            labelReservePx,
                            edgeFadeStart,
                            edgeFadeEnd,
                            replaceActive
                        ) {
                            if (replaceActive) return@pointerInput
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
                    key(displayedQueue[itemIndex].songId, songOccurrences[itemIndex]) {
                        CoverFlowCard(
                            item = displayedQueue[itemIndex],
                            slot = slot,
                            isCurrent = itemIndex == displayedIndex,
                            isLiked = isItemLiked(displayedQueue[itemIndex]),
                            isPlaying = isPlaying,
                            isPressed = pressedSlot == slot,
                            pageProvider = pageProvider,
                            coverSize = coverSize,
                            playbackScaleState = playbackScaleState,
                            edgeFadeStart = edgeFadeStart,
                            edgeFadeEnd = edgeFadeEnd,
                            labelAlpha = labelAlphaProvider,
                            centerCardAlphaProvider = centerCardAlphaProvider,
                            centerRevealAlphaProvider = centerRevealAlphaProvider,
                            isCenterCard = slot == centerSlot,
                            centerTargetPx = centerTargetPx,
                            highResDistance = highResDistance,
                            centerReflectionVisible = centerReflectionVisible,
                            convergeProvider = replaceConvergeProvider,
                            onInfoBarInteraction = onInfoBarInteraction,
                            modifier = cardOffsetModifier
                        )
                    }
                }
            }
        }
    }
}

// 环形排布取模：负数也能落回 [0, size)
private fun modulo(value: Int, size: Int): Int = ((value % size) + size) % size

// 队列顺序是否一致（按曲目身份序列比较，重复曲目也能区分先后）
private fun sameQueueSongOrder(a: List<QueueItem>, b: List<QueueItem>): Boolean {
    if (a === b) return true
    if (a.size != b.size) return false
    for (i in a.indices) {
        if (a[i].songId != b[i].songId) return false
    }
    return true
}

// 队列整体替换判定：整表替换或整体重排（心动↔随机、切列表、反转）返回 true；
// 普通切歌（下标变化）、单曲拖动排序、增量追加/插播/移除/上滑清理保持原即时逻辑，不触发分阶段动效。
// modeChanged：播放顺序模式切换（如心动→随机）本身即整队重排信号，即使小队列随机结果碰巧等同于单次拖动也触发
internal fun isWholesaleQueueChange(
    old: List<QueueItem>,
    new: List<QueueItem>,
    modeChanged: Boolean = false
): Boolean {
    if (old.isEmpty() || new.isEmpty()) return false
    if (old === new) return false
    val oldKeys = queueOccurrenceKeys(old)
    val newKeys = queueOccurrenceKeys(new)
    if (oldKeys == newKeys) return false
    if (modeChanged) return true
    if (oldKeys.size == newKeys.size && oldKeys.toSet() == newKeys.toSet()) {
        return !isSingleMove(oldKeys, newKeys)
    }
    if (newKeys.size > oldKeys.size && isSubsequence(oldKeys, newKeys)) return false
    if (newKeys.size < oldKeys.size && isSubsequence(newKeys, oldKeys)) return false
    return true
}

// 同一首歌可能出现多次：用「songId + 出现序号」作为稳定身份
private fun queueOccurrenceKeys(queue: List<QueueItem>): List<Pair<Long, Int>> {
    val seen = HashMap<Long, Int>()
    return queue.map { item ->
        val occurrence = seen[item.songId] ?: 0
        seen[item.songId] = occurrence + 1
        item.songId to occurrence
    }
}

// 单次拖动排序：只在首尾不等的连续区间内整体平移一个元素
private fun isSingleMove(
    old: List<Pair<Long, Int>>,
    new: List<Pair<Long, Int>>
): Boolean {
    if (old.size != new.size) return false
    val n = old.size
    var start = 0
    while (start < n && old[start] == new[start]) start++
    if (start == n) return false
    var end = n - 1
    while (end >= start && old[end] == new[end]) end--
    val oldSegment = old.subList(start, end + 1)
    val newSegment = new.subList(start, end + 1)
    // 段尾元素被提前，或段首元素被后移
    return (newSegment.drop(1) == oldSegment.dropLast(1) && newSegment.first() == oldSegment.last()) ||
        (newSegment.dropLast(1) == oldSegment.drop(1) && newSegment.last() == oldSegment.first())
}

private fun isSubsequence(small: List<Pair<Long, Int>>, large: List<Pair<Long, Int>>): Boolean {
    var i = 0
    for (item in large) {
        if (i < small.size && small[i] == item) i++
    }
    return i == small.size
}

// 逐卡汇聚进度：越靠后的唱片起势略晚形成层次，但全局 0/1 严格映射到 0/1，切换帧不会留下残差
internal fun queueReplaceCardConverge(global: Float, distance: Float): Float {
    val g = global.coerceIn(0f, 1f)
    if (g <= 0f) return 0f
    if (g >= 1f) return 1f
    val delay = (minOf(distance, 4f) / 4f) * QUEUE_REPLACE_MAX_STAGGER
    return ((g - delay) / (1f - delay)).coerceIn(0f, 1f)
}

internal data class CoverFlowConvergeTransform(
    val offsetDp: Float,
    val rotationDeg: Float,
    val scale: Float,
    val alphaFactor: Float
)

// 汇聚几何：按逐卡进度把水平位移/旋转收回中心、缩放收到居中卡背后并淡出；
// progress=0 与既有静止几何完全一致，progress=1 时完全叠在居中卡背后且透明
internal fun coverFlowConvergeTransform(
    delta: Float,
    coverSizeDp: Float,
    converge: Float
): CoverFlowConvergeTransform {
    val normalOffset = coverFlowOffsetDp(delta, coverSizeDp)
    val normalRotation = coverFlowRotationDeg(delta)
    val normalScale = coverFlowScale(abs(delta))
    val c = converge.coerceIn(0f, 1f)
    if (c <= 0f) {
        return CoverFlowConvergeTransform(normalOffset, normalRotation, normalScale, 1f)
    }
    val eased = c * c * (3f - 2f * c)
    val targetScale = minOf(normalScale, QUEUE_REPLACE_CONVERGE_SCALE)
    return CoverFlowConvergeTransform(
        offsetDp = normalOffset * (1f - eased),
        rotationDeg = normalRotation * (1f - eased),
        scale = normalScale + (targetScale - normalScale) * eased,
        alphaFactor = 1f - c * c
    )
}

// 单张卡片：封面（3D 变换）+ 封面下方自己的歌名/歌手（不参与 3D 旋转）。
// 居中项的信息常驻，其余项只在浏览时淡入淡出；
// 当前播放卡的封面右上角内侧画小红点（未红心信息文字同色、已红心主色，切换弹跳过渡）
@Composable
private fun CoverFlowCard(
    item: QueueItem,
    slot: Int,
    isCurrent: Boolean,
    isLiked: Boolean,
    isPlaying: Boolean,
    isPressed: Boolean,
    pageProvider: () -> Float,
    coverSize: Dp,
    playbackScaleState: State<Float>,
    edgeFadeStart: Float,
    edgeFadeEnd: Float,
    labelAlpha: (Float) -> Float,
    centerCardAlphaProvider: (() -> Float)?,
    centerRevealAlphaProvider: (() -> Float)?,
    // 仅传入本卡是否居中：跨整格时只有新旧两张卡的参数变化，其余可见卡片保持跳过重组
    isCenterCard: Boolean,
    centerTargetPx: Int,
    highResDistance: Float,
    centerReflectionVisible: Boolean,
    // 队列整体替换过渡进度：0 正常位置，1 收拢到居中唱片背后（居中卡自身恒为 0）
    convergeProvider: () -> Float = { 0f },
    onInfoBarInteraction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rawCoverUrl = rememberQueueItemCoverUrl(item.coverUrl, item.songId, item.localUri)
    // 接近中心的卡提前切到高清档，并保持到离开可见窗口外一格才降回 240，
    // 避免滑到中心时才换 URL/缓存键造成可见重载
    val nearCenter by remember(slot, highResDistance) {
        derivedStateOf { abs(slot - pageProvider()) < highResDistance }
    }
    // 全部卡片统一 480 档（中心卡也是）：同档同缓存键，滑入滑出不换 URL 不重载
    val coverTargetPx = CoverSizeMid
    val coverUrl = remember(rawCoverUrl, coverTargetPx) {
        coverUrlForSize(rawCoverUrl, coverTargetPx)
    }
    val shape = CoverFlowCardShape
    // 当前播放卡的封面右上角小红点：画在封面节点内部，跟随封面一起位移/缩放，不被圆角裁切；
    // 显示条件「当前播放且已红心」，未红心时绘制侧直接不画；
    // trackKey 绑定本卡歌曲（槽位复用时换歌复位不播动画）、只有当前播放卡取消红心才播「放大再缩没」
    val coverDotVisual = rememberCurrentTrackDotVisual(
        liked = isLiked,
        trackKey = item.songId,
        currentlyPlaying = isCurrent
    )
    // 旋转/缩放的支点由统一变换层固定在「封面 + 倒影」中心（不含下方信息条）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) MelodiaPress.Card.scale else 1f,
        animationSpec = tween(120),
        label = "cover_flow_press_scale"
    )
    // 位移/旋转/缩放/透明度全部在绘制期按 page 现算：拖动时这里不重组，只重画图层
    val distanceProvider: () -> Float = remember(slot, pageProvider) {
        { abs(slot - pageProvider()) }
    }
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
        // 封面 + 倒影共用同一层 3D 变换：倒影始终与封面一起位移/缩放
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val currentPage = pageProvider()
                    val delta = slot - currentPage
                    val distance = abs(delta)
                    val converge = if (slot == currentPage.roundToInt()) {
                        0f
                    } else {
                        queueReplaceCardConverge(convergeProvider(), distance)
                    }
                    val transform = coverFlowConvergeTransform(delta, coverSize.value, converge)
                    val normalOffsetDp = coverFlowOffsetDp(delta, coverSize.value)

                    translationX = transform.offsetDp * this@graphicsLayer.density
                    rotationY = transform.rotationDeg
                    val playbackScale = playbackScaleState.value
                    scaleX = transform.scale * playbackScale * handoffScale(distance) * pressScale
                    scaleY = transform.scale * playbackScale * handoffScale(distance) * pressScale
                    cameraDistance = coverSize.value * this@graphicsLayer.density *
                        COVER_FLOW_CAMERA_RATIO / COVER_FLOW_CAMERA_UNIT
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    alpha = coverFlowAlpha(distance, normalOffsetDp, edgeFadeStart, edgeFadeEnd) *
                        handoffAlpha(distance) * centerSuppress() * transform.alphaFactor
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(coverSize)
                    .clip(shape)
                    .drawWithContent {
                        drawContent()
                        drawCurrentTrackCoverDot(visual = coverDotVisual, visible = isCurrent)
                    }
            ) {
                AntiFlickerCoverImage(
                    url = coverUrl,
                    modifier = Modifier.fillMaxSize(),
                    targetPx = coverTargetPx
                )
                // 描边：贴封面最外沿
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(width = 1.dp, color = MelodiaColors.Outline.copy(alpha = 0.35f), shape = shape)
                )
            }
            // 倒影：所有卡片共用同一个镜像层，以封面底边为「地」上下对称贴着本体；
            // 拖动切换过程中也保持可见
            if (!isCenterCard || centerReflectionVisible) {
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
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .requiredSize(coverSize)
                            .graphicsLayer { scaleY = -1f }
                    ) {
                        AntiFlickerCoverImage(
                            url = coverUrl,
                            modifier = Modifier.fillMaxSize(),
                            targetPx = coverTargetPx,
                            crossfadeEnabled = false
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
            isPlaying = isPlaying,
            alpha = { labelAlpha(distanceProvider()) * centerReveal() },
            onTouch = onInfoBarInteraction,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    val currentPage = pageProvider()
                    val delta = slot - currentPage
                    val distance = abs(delta)
                    val converge = if (slot == currentPage.roundToInt()) {
                        0f
                    } else {
                        queueReplaceCardConverge(convergeProvider(), distance)
                    }
                    val transform = coverFlowConvergeTransform(delta, coverSize.value, converge)
                    val normalOffsetDp = coverFlowOffsetDp(delta, coverSize.value)
                    translationX = transform.offsetDp * this@graphicsLayer.density
                    // 信息条按槽位距离等步长抬成阶梯：距离 1 比居中卡高一个步长、距离 2 再高一个，
                    // 两侧对称保持同一高度，不偏向任一侧
                    translationY = -coverFlowLabelLift(distance).toPx()
                    val playbackScale = playbackScaleState.value
                    scaleX = transform.scale * playbackScale
                    scaleY = transform.scale * playbackScale
                    // 相邻卡信息按重叠程度淡出已由 labelAlphaProvider 统一处理，这里只跟随卡片本身
                    alpha = coverFlowAlpha(distance, normalOffsetDp, edgeFadeStart, edgeFadeEnd) *
                        handoffAlpha(distance) * centerReveal() * transform.alphaFactor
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
// 当前播放卡在信息行歌名左侧画「正在播放」三根音柱（与歌单列表行共用同一动画组件与播放状态）：
// 播放时动画运行、暂停时冻结在原位；画在文字左侧不占布局宽度，不影响歌名居中
@Composable
private fun CoverFlowCardLabel(
    item: QueueItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    alpha: () -> Float,
    onTouch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentOnTouch by rememberUpdatedState(onTouch)
    val equalizerVisual = rememberPlayingEqualizerVisual(animate = isPlaying && isCurrent)
    // 颜色在组合期取一次：MelodiaColors 的取色是 @Composable getter，不能进 drawBehind lambda
    val equalizerColor = MelodiaColors.TextPrimary
    // 不做任何底衬（保持干净）：对比度交给下方流光渐变背景，靠相邻卡信息按重叠程度淡出避免压字
    Column(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha() }
            // 信息条区域单独观察触摸（Initial 只观察不消费）：与整页其它区域一致地显示顶栏/底栏并重置 5 秒计时
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        currentOnTouch()
                    }
                }
            }
            .padding(start = 6.dp, end = 6.dp, bottom = CoverFlowLabelBottomPad),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 歌名始终按卡片中线居中；当前曲目的「正在播放」音柱只是画在文本左侧的独立装饰，不参与宽度计算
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
                // 行高显式定值：与避让带下边界的纯几何共用同一常量（coverFlowLabelHeightPx）
                lineHeight = CoverFlowLabelTitleLineHeight,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.drawBehind {
                    drawPlayingEqualizerBars(
                        visual = equalizerVisual,
                        color = equalizerColor,
                        centerY = size.height / 2f,
                        visible = isCurrent
                    )
                }
            )
        }
        Text(
            text = item.artist,
            color = MelodiaColors.TextSecondary,
            fontSize = 12.sp,
            // 行高显式定值：与避让带下边界的纯几何共用同一常量（coverFlowLabelHeightPx）
            lineHeight = CoverFlowLabelArtistLineHeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

