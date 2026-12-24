package com.lin0721.linmusic.feature.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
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
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.cos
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

// 唱片架/纯歌词页共用的低成本流光背景：
// 封面只在变化时预渲染一次模糊位图（不再每帧挂 RenderEffect），绘制期按帧时钟推进的相位把同一张图
// 以两层不同缩放/转速缓慢漂移，再叠约 18% 暗色 scrim；UiMotion 关闭时漂移停住只留静态背景。
private const val FLOW_BACKDROP_EDGE = 192
private const val FLOW_BACKDROP_BLUR_RADIUS_FRACTION = 0.055f
// 相位更新间隔：约 30fps 足够表现缓慢漂移，又比每帧刷新省一半重绘
private const val FLOW_PHASE_TICK_MS = 33L
// 单帧最多推进这么多毫秒：卡顿/切后台回来时不会一下跳一大段相位
private const val FLOW_PHASE_MAX_STEP_MS = 96L

// 漂移幅度设计值（两层共用一套区间，靠相位错开而不是靠不同幅度）
// 位移约屏宽 15–18%、旋转 ±6.5–7.5°、缩放 1.10–1.38、周期 9–12s
internal const val FLOW_DRIFT_MIN_ROTATION_DEG = 6.5f
internal const val FLOW_DRIFT_MAX_ROTATION_DEG = 7.5f
internal const val FLOW_DRIFT_MIN_SCALE = 1.10f
internal const val FLOW_DRIFT_MAX_SCALE = 1.38f
internal const val FLOW_DRIFT_MIN_TRANSLATE = 0.15f
internal const val FLOW_DRIFT_MAX_TRANSLATE = 0.18f
internal const val FLOW_DRIFT_MIN_PERIOD_MS = 9_000L
internal const val FLOW_DRIFT_MAX_PERIOD_MS = 12_000L

// 相位累加器：只在播放时由帧时钟推进，暂停原地冻结、恢复从当前相位续跑。
// 抽成纯逻辑（不依赖 Compose/设备）便于单测断言推进有界、暂停冻结与恢复连续。
internal class FlowDriftPhase {
    var phaseMs: Long = 0L
        private set

    // 返回推进后的相位；deltaMs <= 0 或非播放态调用方不推进，等价于冻结
    fun advance(deltaMs: Long): Long {
        if (deltaMs <= 0L) return phaseMs
        phaseMs += deltaMs.coerceAtMost(FLOW_PHASE_MAX_STEP_MS)
        return phaseMs
    }
}

// 单层在某一相位下的绘制参数（纯函数，绘制期与单测共用同一套幅度约束）
internal data class FlowDriftFrame(
    val rotationDeg: Float,
    val scale: Float,
    val translationX: Float,
    val translationY: Float
)

// 周期与幅度都夹在设计区间内；两层用不同的周期做「错相」，反向层用镜像幅度
internal fun flowDriftFrame(
    phaseMs: Long,
    maxRotationDeg: Float,
    scaleFrom: Float,
    scaleTo: Float,
    translateX: Float,
    translateY: Float,
    rotationPeriodMs: Long,
    scalePeriodMs: Long,
    translatePeriodX: Long,
    translatePeriodY: Long
): FlowDriftFrame {
    val rotationLimit = maxRotationDeg.coerceIn(FLOW_DRIFT_MIN_ROTATION_DEG, FLOW_DRIFT_MAX_ROTATION_DEG)
    val scaleLo = scaleFrom.coerceIn(FLOW_DRIFT_MIN_SCALE, FLOW_DRIFT_MAX_SCALE)
    val scaleHi = scaleTo.coerceIn(scaleLo, FLOW_DRIFT_MAX_SCALE)
    val tx = translateX.coerceIn(FLOW_DRIFT_MIN_TRANSLATE, FLOW_DRIFT_MAX_TRANSLATE)
    val ty = translateY.coerceIn(FLOW_DRIFT_MIN_TRANSLATE, FLOW_DRIFT_MAX_TRANSLATE)
    fun period(value: Long): Long = value.coerceIn(FLOW_DRIFT_MIN_PERIOD_MS, FLOW_DRIFT_MAX_PERIOD_MS)
    return FlowDriftFrame(
        rotationDeg = meshPingPong(phaseMs, period(rotationPeriodMs), -rotationLimit, rotationLimit),
        scale = meshPingPong(phaseMs, period(scalePeriodMs), scaleLo, scaleHi),
        translationX = meshPingPong(phaseMs, period(translatePeriodX), -tx, tx),
        translationY = meshPingPong(
            phaseMs + period(translatePeriodY) / 3L,
            period(translatePeriodY),
            -ty,
            ty
        )
    )
}

// 低频推进间隔：约 15fps，足够表现「缓慢流光」，又比满帧刷新省四分之三重绘
private const val FLOW_PHASE_STEP_MS = 66L
// 切歌：封面主色板交叉淡入（约 900ms），过渡期间保持同一推进频率、不加模糊层
private const val FLOW_PALETTE_CROSSFADE_MS = 900
// 静态渐变底向外多铺一点：位移时四周不露底色，位移只改 translation 复用同一层缓存
private const val FLOW_BASE_OVERSCAN = 1.42f

// 轻量流光背景：一层静态渐变底（离屏缓存层，位移只改 translation）+ 两枚径向光斑。
// 不用每帧 RenderEffect 高斯模糊、不用 AGSL、不做低分辨率离屏节点再全屏放大合成；
// 相位在「播放中且页面可见」时以约 15fps 推进，暂停/收起/不可见立即停下。
@Composable
fun FlowCoverBackdrop(
    coverUrl: String,
    baseColor: Color,
    modifier: Modifier = Modifier,
    // 封面主色板（占比从高到低）；切歌时与原色板交叉淡入，不闪黑不跳色
    palette: List<Color> = emptyList(),
    // 只有「播放中且页面可见」才推进
    playing: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val motion = LocalUiMotion.current
    val animate = playing && motion.enabled

    val targetColors = remember(baseColor, palette) { flowBackdropPalette(baseColor, palette) }
    var currentColors by remember { mutableStateOf(targetColors) }
    var previousColors by remember { mutableStateOf<List<Color>?>(null) }
    val crossfade = remember { Animatable(1f) }
    LaunchedEffect(targetColors) {
        if (targetColors == currentColors) return@LaunchedEffect
        previousColors = currentColors
        currentColors = targetColors
        crossfade.snapTo(0f)
        crossfade.animateTo(1f, motion.tween(FLOW_PALETTE_CROSSFADE_MS))
        previousColors = null
    }

    // 相位：低频累加，只在图层/绘制块里读取，不触发重组
    val phaseMs = remember { mutableLongStateOf(0L) }
    val phase = remember { FlowDriftPhase() }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var lastMillis = 0L
        while (true) {
            delay(FLOW_PHASE_STEP_MS)
            val now = withFrameMillis { it }
            if (lastMillis != 0L) phase.advance(now - lastMillis)
            lastMillis = now
            phaseMs.longValue = phase.phaseMs
        }
    }

    val driftFrame: () -> FlowDriftFrame = remember(animate) {
        {
            flowDriftFrame(
                phaseMs = if (animate) phaseMs.longValue else 0L,
                maxRotationDeg = FLOW_DRIFT_MIN_ROTATION_DEG,
                scaleFrom = FLOW_DRIFT_MIN_SCALE,
                scaleTo = 1.16f,
                translateX = FLOW_DRIFT_MIN_TRANSLATE,
                translateY = 0.15f,
                rotationPeriodMs = 11_000L,
                scalePeriodMs = 10_000L,
                translatePeriodX = 9_500L,
                translatePeriodY = 12_000L
            )
        }
    }

    Box(modifier) {
        // 当前渐变色板：静态层，位移只在图层里改 translation，不重新绘制
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = FLOW_BASE_OVERSCAN
                    scaleY = FLOW_BASE_OVERSCAN
                    val f = driftFrame()
                    translationX = f.translationX * size.width
                    translationY = f.translationY * size.height
                }
                .background(flowBackdropBrush(currentColors))
        )
        previousColors?.let { prev ->
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = FLOW_BASE_OVERSCAN
                        scaleY = FLOW_BASE_OVERSCAN
                        alpha = 1f - crossfade.value
                        val f = driftFrame()
                        translationX = f.translationX * size.width
                        translationY = f.translationY * size.height
                    }
                    .background(flowBackdropBrush(prev))
            )
        }
        Canvas(Modifier.matchParentSize()) {
            drawFlowGlow(baseColor, animate, phaseMs.longValue)
        }
        content()
    }
}

// 主色板：取封面占比最高的两三个主色，缺失时退回底色，保证任何封面都有可用渐变色
internal fun flowBackdropPalette(base: Color, palette: List<Color>): List<Color> {
    val picks = palette.filter { it.alpha > 0f }.take(3)
    return when {
        picks.size >= 2 -> picks
        picks.size == 1 -> listOf(picks[0], base)
        else -> listOf(base)
    }
}

private fun flowBackdropBrush(colors: List<Color>): Brush =
    if (colors.size == 1) {
        Brush.linearGradient(
            listOf(colors[0].copy(alpha = 0.72f), colors[0].copy(alpha = 0.40f))
        )
    } else {
        // 主色之间保留足够的明暗/色相差：渐变本身要能看出流动，而不是糊成一块单色
        Brush.linearGradient(
            colors.mapIndexed { index, color ->
                color.copy(alpha = if (index % 2 == 0) 0.66f else 0.44f)
            }
        )
    }

// 两枚缓慢游走的径向光斑：每帧只画这两个圆，不碰整屏像素
private fun DrawScope.drawFlowGlow(baseColor: Color, animate: Boolean, phaseMs: Long) {
    val longEdge = maxOf(size.width, size.height)
    val lightCenter = Offset(
        x = if (animate) meshPingPong(phaseMs, 11_000L, 0.08f, 0.92f) * size.width else size.width * 0.30f,
        y = if (animate) meshPingPong(phaseMs + 4_500L, 12_000L, 0.06f, 0.94f) * size.height else size.height * 0.28f
    )
    val lightRadius = longEdge * 0.62f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(baseColor.lighten(0.34f).copy(alpha = 0.26f), Color.Transparent),
            center = lightCenter,
            radius = lightRadius
        ),
        radius = lightRadius,
        center = lightCenter
    )
    val shadowCenter = Offset(
        x = if (animate) meshPingPong(phaseMs + 7_000L, 9_500L, 0.94f, 0.06f) * size.width else size.width * 0.74f,
        y = if (animate) meshPingPong(phaseMs + 2_000L, 12_000L, 0.92f, 0.08f) * size.height else size.height * 0.76f
    )
    val shadowRadius = longEdge * 0.56f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.Black.copy(alpha = 0.20f), Color.Transparent),
            center = shadowCenter,
            radius = shadowRadius
        ),
        radius = shadowRadius,
        center = shadowCenter
    )
}

private fun Color.lighten(amount: Float): Color = lerp(this, Color.White, amount)

// 低分辨率预模糊：先缩到 192 边长，再做 2 次盒式模糊近似高斯；半径按边长 5.5% 取，铺满屏即约屏宽的 5.5%
// 保留一点色彩起伏，纯色化后漂移会看不出来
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
