package com.lin0721.linmusic.feature.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.lin0721.linmusic.core.log.AppLogger
import com.lin0721.linmusic.core.plugin.LayoutBackdrop
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "CoverBlurBackdrop"

// 背景只需要低分辨率封面，模糊后细节不可见
private const val BACKDROP_DECODE_EDGE = 256

// Android 12 以下没有 RenderEffect，先缩到这个长边再放大，用双线性插值近似模糊
private const val SOFT_BLUR_EDGE = 24

private const val CROSSFADE_MS = 800

// 漂移的最大旋转角（弧度），其余余量留给平移
private const val MAX_DRIFT_ROTATION = 0.07f

private class CoverFrame(val image: ImageBitmap)

// 原生模糊封面背景：封面铺满放大，可选漂移，切歌时新旧封面交叉淡入淡出
@Composable
fun CoverBlurBackdrop(
    coverUrl: String,
    style: LayoutBackdrop,
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val motion = LocalUiMotion.current
    val canonical = remember(coverUrl) { coverUrl.substringBefore("?param=") }
    val softBlur = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && style.blur > 0f
    var shown by remember { mutableStateOf<CoverFrame?>(null) }
    var outgoing by remember { mutableStateOf<CoverFrame?>(null) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(canonical, softBlur) {
        val next = withContext(Dispatchers.Default) {
            if (canonical.isBlank()) return@withContext null
            loadCoverBitmap(context, canonical, BACKDROP_DECODE_EDGE)?.let { bitmap ->
                if (softBlur) scaledToEdge(bitmap, SOFT_BLUR_EDGE) else bitmap
            }?.asImageBitmap()
        }
        if (next == null && shown == null) return@LaunchedEffect
        outgoing = shown
        shown = next?.let(::CoverFrame)
        progress.snapTo(0f)
        progress.animateTo(1f, motion.tween(CROSSFADE_MS))
        outgoing = null
    }

    val drift = style.drift && playing && motion.enabled
    val phaseMs = rememberMeshPhaseMs(drift)
    val dim = if (MelodiaColors.IsDark) style.dimDark else style.dimLight
    val density = LocalDensity.current.density
    val blurPx = style.blur * density
    val saturationFilter = remember(style.saturation) {
        if (style.saturation == 1f) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(style.saturation) })
    }
    val current = shown
    val previous = outgoing

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        previous?.let { frame ->
            CoverLayer(frame, style, blurPx, softBlur, saturationFilter, { phaseMs.longValue }) {
                if (current == null) 1f - progress.value else 1f
            }
        }
        current?.let { frame ->
            CoverLayer(frame, style, blurPx, softBlur, saturationFilter, { phaseMs.longValue }) { progress.value }
        }
        if (dim > 0f) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = dim)))
        }
    }
}

@Composable
private fun CoverLayer(
    frame: CoverFrame,
    style: LayoutBackdrop,
    blurPx: Float,
    softBlur: Boolean,
    saturationFilter: ColorFilter?,
    phaseMs: () -> Long,
    alphaProvider: () -> Float
) {
    // 放大倍数留出的余量一半给旋转、一半给平移，保证漂移时边缘不露底
    val margin = (style.scale - 1f).coerceAtLeast(0f)
    val translationFraction = margin / 4f
    Image(
        bitmap = frame.image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = if (softBlur) FilterQuality.Low else FilterQuality.Medium,
        colorFilter = saturationFilter,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = alphaProvider().coerceIn(0f, 1f)
                scaleX = style.scale
                scaleY = style.scale
                if (style.drift && margin > 0f) {
                    val phase = phaseMs()
                    val longEdge = maxOf(size.width, size.height)
                    val shortEdge = minOf(size.width, size.height).coerceAtLeast(1f)
                    val maxRotation = (margin / 2f / (longEdge / shortEdge)).coerceAtMost(MAX_DRIFT_ROTATION)
                    rotationZ = Math.toDegrees(meshPingPong(phase, 24000L, -maxRotation, maxRotation).toDouble()).toFloat()
                    translationX = meshPingPong(phase, 31000L, -translationFraction, translationFraction) * size.width
                    translationY = meshPingPong(phase, 27000L, -translationFraction, translationFraction) * size.height
                }
                if (!softBlur && blurPx > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                }
            }
    )
}

// 解码封面到不超过 maxEdge 的位图；失败返回 null，不抛出（取消除外）
internal suspend fun loadCoverBitmap(context: Context, canonicalUrl: String, maxEdge: Int): Bitmap? {
    return try {
        val request = ImageRequest.Builder(context)
            .data(canonicalUrl)
            .size(maxEdge, maxEdge)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
        context.imageLoader.execute(request).image?.toBitmap()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLogger.d(TAG, "封面解码失败", e)
        null
    }
}

private fun scaledToEdge(bitmap: Bitmap, edge: Int): Bitmap {
    val longEdge = maxOf(bitmap.width, bitmap.height)
    if (longEdge <= edge) return bitmap
    val ratio = edge.toFloat() / longEdge
    val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, width, height, true)
}

// ---------------------------------------------------------------------------
// 唱片架 / 沉浸歌词共用的轻量流光背景：
// 一层静态渐变底（按尺寸/主色渲染一次进位图缓存，之后只改绘制偏移复用缓存）
// + 两枚缓慢游走的径向渐变光斑 + 一层暗色 scrim。
// 全程没有每帧 RenderEffect 模糊、没有 AGSL、没有低分辨率离屏放大合成；
// 相位只用约 15fps 的低频循环推进，且只在播放中且页面可见时推进。
// ---------------------------------------------------------------------------

// 流光只由绘制参数决定，与设备无关，便于单测
internal data class FlowSpotFrame(
    val centerX: Float,
    val centerY: Float,
    val radiusFraction: Float,
    val alpha: Float,
    // 光斑相对主色的色相漂移（度）：第一枚偏暖、第二枚偏冷，保证画面能看出多种颜色层次
    val hueShiftDeg: Float,
    // 光斑内部渐变核心锐度：越大核心越集中，避免整屏糊成单一色块
    val coreStop: Float
)

internal data class FlowBackdropFrame(
    // 渐变底的位移，单位是屏宽/屏高的比例
    val baseOffsetX: Float,
    val baseOffsetY: Float,
    val spots: List<FlowSpotFrame>,
    // 切歌主色交叉淡入进度：0 = 旧色，1 = 新色
    val crossfade: Float,
    // 渐变底顶部暖色/底部冷色的色相漂移（度），缓慢呼吸
    val baseWarmShiftDeg: Float,
    val baseCoolShiftDeg: Float,
    // 斜向色彩薄层的色相与透明度
    val sheenHueShiftDeg: Float,
    val sheenAlpha: Float
)

internal object FlowBackdropMotion {
    // 约 15fps 的相位推进：低频到看不出逐帧，又足够让位移持续可感知
    const val TICK_MS = 66L
    // 单帧步进上限：进程被挂起/回到前台时不会一下子跳过一大段相位
    const val MAX_STEP_MS = 150L
    // 切歌封面主色交叉淡入时长
    const val CROSSFADE_MS = 900L

    // 周期 9–12s：渐变底与两枚光斑各自错相
    private const val BASE_PERIOD_X_MS = 11_000L
    private const val BASE_PERIOD_Y_MS = 9_400L
    private const val LIGHT_PERIOD_X_MS = 10_800L
    private const val LIGHT_PERIOD_Y_MS = 9_700L
    private const val LIGHT2_PERIOD_X_MS = 12_200L
    private const val LIGHT2_PERIOD_Y_MS = 10_400L
    // 色相漂移周期更慢，避免颜色快速变化造成视觉噪点
    private const val HUE_PERIOD_MS = 17_000L
    private const val HUE_SECONDARY_PERIOD_MS = 13_600L

    // 渐变底位移幅度：约屏宽 16%（渐变底按 1.36 倍 overscan 渲染，不会露边）
    const val BASE_AMPLITUDE_X = 0.16f
    const val BASE_AMPLITUDE_Y = 0.10f

    // 两枚光斑的游走范围、半径与透明度上限，便于单测断言「幅度有界、不过曝」
    const val SPOT_MIN = -0.10f
    const val SPOT_MAX = 1.10f
    const val SPOT_RADIUS_MIN = 0.30f
    const val SPOT_RADIUS_MAX = 0.50f
    const val SPOT_ALPHA_MAX = 0.35f
    const val HUE_SHIFT_MAX_DEG = 55f

    // 推进条件纯函数：播放中 + UiMotion 开启 + 前台 RESUMED；暂停/不可见/后台立即停
    fun shouldAdvance(playing: Boolean, motionEnabled: Boolean, resumed: Boolean): Boolean =
        playing && motionEnabled && resumed

    fun nextPhase(phaseMs: Long, deltaMs: Long): Long {
        if (deltaMs <= 0L) return phaseMs
        return phaseMs + deltaMs.coerceAtMost(MAX_STEP_MS)
    }

    // 交叉淡入进度只看相位推进出来的时间（播放中持续推进，暂停时由调用方按 snap 处理）
    fun crossfadeProgress(startPhaseMs: Long, phaseMs: Long): Float {
        val elapsed = (phaseMs - startPhaseMs).coerceAtLeast(0L)
        return (elapsed.toFloat() / CROSSFADE_MS.toFloat()).coerceIn(0f, 1f)
    }

    fun frame(phaseMs: Long, crossfade: Float): FlowBackdropFrame {
        val progress = crossfade.coerceIn(0f, 1f)
        val hueDrift = 12f * sineWave(phaseMs, HUE_PERIOD_MS)
        val hueDrift2 = 10f * sineWave(phaseMs + 2_900L, HUE_SECONDARY_PERIOD_MS)
        return FlowBackdropFrame(
            baseOffsetX = BASE_AMPLITUDE_X * sineWave(phaseMs, BASE_PERIOD_X_MS),
            baseOffsetY = BASE_AMPLITUDE_Y * sineWave(phaseMs + 2_100L, BASE_PERIOD_Y_MS),
            spots = listOf(
                // 暖色亮斑：从左上游走到右下，色相向暖侧漂移
                FlowSpotFrame(
                    centerX = 0.5f + 0.42f * sineWave(phaseMs + 3_300L, LIGHT_PERIOD_X_MS),
                    centerY = 0.42f + 0.28f * sineWave(phaseMs, LIGHT_PERIOD_Y_MS),
                    radiusFraction = 0.46f,
                    alpha = 0.34f,
                    hueShiftDeg = 30f + hueDrift,
                    coreStop = 0.46f
                ),
                // 冷色亮斑：反向错相、半径更小，与暖斑形成明显色彩层次
                FlowSpotFrame(
                    centerX = 0.5f - 0.40f * sineWave(phaseMs, LIGHT2_PERIOD_X_MS),
                    centerY = 0.58f - 0.26f * sineWave(phaseMs + 4_700L, LIGHT2_PERIOD_Y_MS),
                    radiusFraction = 0.38f,
                    alpha = 0.30f,
                    hueShiftDeg = -42f + hueDrift2,
                    coreStop = 0.42f
                )
            ),
            crossfade = progress,
            baseWarmShiftDeg = 8f + hueDrift * 0.5f,
            baseCoolShiftDeg = -18f - hueDrift2 * 0.6f,
            sheenHueShiftDeg = 40f + hueDrift,
            sheenAlpha = (0.20f + 0.04f * sineWave(phaseMs + 6_200L, HUE_SECONDARY_PERIOD_MS))
                .coerceIn(0.14f, 0.26f)
        )
    }

    // -1..1 的平滑往返，周期为 periodMs
    private fun sineWave(phaseMs: Long, periodMs: Long): Float {
        val radians = 2.0 * Math.PI * ((phaseMs % periodMs).toDouble() / periodMs.toDouble())
        return sin(radians).toFloat()
    }
}

// 暗色 scrim 轻压一层保对比度；渐变底按 1.36 倍 overscan 渲染，位移不会露出边缘
private const val FLOW_BACKDROP_SCRIM_ALPHA = 0.10f
private const val FLOW_BACKDROP_OVERSCAN = 1.36f

@Composable
fun FlowCoverBackdrop(
    baseColor: Color,
    playing: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val motion = LocalUiMotion.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // 仅在前台 RESUMED + 播放中 + 页面可见时推进；退后台/锁屏也停止 15fps 相位循环
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val animate = FlowBackdropMotion.shouldAdvance(playing, motion.enabled, resumed)
    // 相位：低频循环里累加，只在绘制块读取（只触发重绘，不触发重组）
    val phaseMs = remember { mutableLongStateOf(0L) }
    // 切歌交叉淡入：只跟踪主色的变化，不重建任何位图/模糊层
    var shownColor by remember { mutableStateOf(baseColor) }
    var outgoingColor by remember { mutableStateOf<Color?>(null) }
    var crossfadeStart by remember { mutableLongStateOf(0L) }
    LaunchedEffect(baseColor) {
        if (baseColor != shownColor) {
            outgoingColor = shownColor
            shownColor = baseColor
            crossfadeStart = phaseMs.longValue
        }
    }
    // 暂停/不可见就退出循环：相位原地冻结，恢复播放后从当前相位续跑
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(FlowBackdropMotion.TICK_MS)
            val now = SystemClock.elapsedRealtime()
            val delta = now - last
            last = now
            phaseMs.longValue = FlowBackdropMotion.nextPhase(phaseMs.longValue, delta)
        }
    }

    val outgoing = outgoingColor
    Box(modifier) {
        Canvas(Modifier.matchParentSize()) {
            val widthPx = size.width.roundToInt().coerceAtLeast(1)
            val heightPx = size.height.roundToInt().coerceAtLeast(1)
            // 暂停/不可见或关闭动效时直接落到目标主色，不卡在半旧半新的中间态
            val crossfade = if (!motion.enabled || !animate) 1f else {
                FlowBackdropMotion.crossfadeProgress(crossfadeStart, phaseMs.longValue)
            }
            drawFlowBackdrop(
                widthPx = widthPx,
                heightPx = heightPx,
                currentColor = shownColor,
                outgoingColor = if (crossfade < 1f) outgoing else null,
                phaseMs = phaseMs.longValue,
                crossfade = crossfade
            )
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = FLOW_BACKDROP_SCRIM_ALPHA)))
        content()
    }
}

// 渐变底 + 两枚径向光斑：全程 Canvas 矢量绘制，无逐帧 RenderEffect、无 AGSL、无离屏位图放大
private fun DrawScope.drawFlowBackdrop(
    widthPx: Int,
    heightPx: Int,
    currentColor: Color,
    outgoingColor: Color?,
    phaseMs: Long,
    crossfade: Float
) {
    val frame = FlowBackdropMotion.frame(phaseMs, crossfade)
    val baseWidth = widthPx * FLOW_BACKDROP_OVERSCAN
    val baseHeight = heightPx * FLOW_BACKDROP_OVERSCAN
    val marginX = (baseWidth - widthPx) / 2f
    val marginY = (baseHeight - heightPx) / 2f
    val left = -marginX + frame.baseOffsetX * widthPx
    val top = -marginY + frame.baseOffsetY * heightPx
    val baseSize = Size(baseWidth, baseHeight)

    fun drawBase(c: Color, alpha: Float) {
        if (alpha <= 0.001f) return
        // 借鉴 olbyine 的「同图多层/多色相」思路：不引入位图与模糊，只在矢量渐变里把主色
        // 提饱和并拆成暖高光、主色、冷阴影三层色相，避免整屏只剩同一色调
        val vivid = c.vivid(1.45f)
        val warm = vivid.hueShift(frame.baseWarmShiftDeg).lighten(0.18f)
        val cool = vivid.hueShift(frame.baseCoolShiftDeg).darken(0.16f)
        val deep = vivid.hueShift(frame.baseCoolShiftDeg * 1.4f).darken(0.52f)
        val gradient = Brush.verticalGradient(
            colors = listOf(
                warm,
                lerp(warm, c, 0.55f),
                c,
                lerp(c, cool, 0.72f),
                deep
            ),
            startY = top,
            endY = top + baseHeight
        )
        drawRect(
            brush = gradient,
            topLeft = Offset(left, top),
            size = baseSize,
            alpha = alpha
        )
        // 斜向色相薄层：暖/冷两色交错，形成可辨认的色带层次而非一片灰蒙蒙
        val sheenTint = vivid.hueShift(frame.sheenHueShiftDeg)
        val sheen = Brush.linearGradient(
            0f to sheenTint.lighten(0.12f).copy(alpha = frame.sheenAlpha),
            0.45f to Color.Transparent,
            1f to vivid.hueShift(-frame.sheenHueShiftDeg).copy(alpha = frame.sheenAlpha * 0.55f),
            start = Offset(left, top),
            end = Offset(left + baseWidth, top + baseHeight)
        )
        drawRect(
            brush = sheen,
            topLeft = Offset(left, top),
            size = baseSize,
            alpha = alpha
        )
    }

    // 交叉淡入期间旧色铺底、新色按进度叠在上面：既不闪黑也不会瞬间跳色
    val hasOutgoing = outgoingColor != null
    val blended = outgoingColor?.let { lerp(it, currentColor, crossfade) } ?: currentColor
    if (outgoingColor != null) {
        drawBase(outgoingColor, 1f)
    }
    drawBase(blended, if (hasOutgoing) crossfade.coerceIn(0f, 1f) else 1f)

    val longEdge = maxOf(size.width, size.height)
    for (index in frame.spots.indices) {
        val spot = frame.spots[index]
        val center = Offset(spot.centerX * size.width, spot.centerY * size.height)
        val radius = longEdge * spot.radiusFraction
        // 每枚光斑明确偏向不同色相（暖金 / 冷青紫），核心更集中、边缘透明，色层次更清楚
        val spotColor = blended.vivid(1.6f).hueShift(spot.hueShiftDeg)
        val core = lerp(spotColor, Color.White, 0.10f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to core.copy(alpha = spot.alpha),
                spot.coreStop to spotColor.copy(alpha = spot.alpha * 0.62f),
                1f to spotColor.copy(alpha = 0f),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
}

// 提高饱和度（保持明度），让主色析出更清楚的色彩层次
private fun Color.vivid(amount: Float): Color {
    val lum = 0.299f * red + 0.587f * green + 0.114f * blue
    return Color(
        red = (lum + (red - lum) * amount).coerceIn(0f, 1f),
        green = (lum + (green - lum) * amount).coerceIn(0f, 1f),
        blue = (lum + (blue - lum) * amount).coerceIn(0f, 1f),
        alpha = alpha
    )
}

private fun Color.lighten(amount: Float): Color = lerp(this, Color.White, amount.coerceIn(0f, 1f))
private fun Color.darken(amount: Float): Color = lerp(this, Color.Black, amount.coerceIn(0f, 1f))

// 绕亮度轴旋转色相（标准 YIQ/RGB 色相旋转矩阵），纯矢量计算，无额外分配
private fun Color.hueShift(degrees: Float): Color {
    if (degrees == 0f) return this
    val rad = Math.toRadians(degrees.toDouble())
    val cosA = cos(rad).toFloat()
    val sinA = kotlin.math.sin(rad).toFloat()
    val r = red
    val g = green
    val b = blue
    val nr = (0.213f + cosA * 0.787f - sinA * 0.213f) * r +
        (0.715f - cosA * 0.715f - sinA * 0.715f) * g +
        (0.072f - cosA * 0.072f + sinA * 0.928f) * b
    val ng = (0.213f - cosA * 0.213f + sinA * 0.143f) * r +
        (0.715f + cosA * 0.285f + sinA * 0.140f) * g +
        (0.072f - cosA * 0.072f - sinA * 0.283f) * b
    val nb = (0.213f - cosA * 0.213f - sinA * 0.787f) * r +
        (0.715f - cosA * 0.715f + sinA * 0.715f) * g +
        (0.072f + cosA * 0.928f + sinA * 0.072f) * b
    return Color(nr.coerceIn(0f, 1f), ng.coerceIn(0f, 1f), nb.coerceIn(0f, 1f), alpha)
}

// 画布 state.cover：长边 128px 的 JPEG data URI
class CanvasCoverImage(val src: String, val width: Int, val height: Int)

private const val CANVAS_COVER_EDGE = 128
private const val CANVAS_COVER_QUALITY = 80

// 同一首歌只编码一次
private val canvasCoverCache = android.util.LruCache<String, CanvasCoverImage>(6)

internal suspend fun loadCanvasCover(context: Context, coverUrl: String): CanvasCoverImage? {
    val canonical = coverUrl.substringBefore("?param=")
    if (canonical.isBlank()) return null
    canvasCoverCache.get(canonical)?.let { return it }
    return withContext(Dispatchers.Default) {
        try {
            val source = loadCoverBitmap(context, canonical, CANVAS_COVER_EDGE * 2) ?: return@withContext null
            val scaled = scaledToEdge(source, CANVAS_COVER_EDGE)
            val bytes = ByteArrayOutputStream().use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, CANVAS_COVER_QUALITY, out)) return@withContext null
                out.toByteArray()
            }
            val image = CanvasCoverImage(
                src = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP),
                width = scaled.width,
                height = scaled.height
            )
            canvasCoverCache.put(canonical, image)
            image
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.d(TAG, "画布封面编码失败", e)
            null
        }
    }
}
