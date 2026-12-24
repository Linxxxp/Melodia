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
import androidx.compose.runtime.withFrameNanos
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
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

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
private const val FLOW_BACKDROP_SCRIM_ALPHA = 0.18f
// 相位更新间隔：约 30fps 足够表现缓慢漂移，又比每帧刷新省一半重绘
private const val FLOW_PHASE_TICK_MS = 33L

private val flowBackdropCache = android.util.LruCache<String, Bitmap>(4)

@Composable
fun FlowCoverBackdrop(
    coverUrl: String,
    baseColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val context = LocalContext.current
    val motion = LocalUiMotion.current
    val canonical = remember(coverUrl) { coverUrl.substringBefore("?param=") }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    // 相位由帧时钟逐帧累加：不依赖 Animatable / infiniteRepeatable，系统「移除动画」或动画时长缩放为 0
    // 时仍会推进；只在 Canvas 绘制块里读取，只触发重绘、不触发重组
    val phaseMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(motion.enabled) {
        if (!motion.enabled) return@LaunchedEffect
        var start = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (start == 0L) start = now
            val elapsed = (now - start) / 1_000_000L
            if (elapsed - phaseMs.longValue >= FLOW_PHASE_TICK_MS) phaseMs.longValue = elapsed
        }
    }

    LaunchedEffect(canonical) {
        if (canonical.isBlank()) {
            image = null
            return@LaunchedEffect
        }
        val blurred = withContext(Dispatchers.Default) {
            flowBackdropCache.get(canonical)?.let { return@withContext it }
            val source = loadCoverBitmap(context, canonical, 256) ?: return@withContext null
            preBlurFlowBitmap(source).also { flowBackdropCache.put(canonical, it) }
        }
        image = blurred?.asImageBitmap()
    }

    Box(modifier) {
        Canvas(Modifier.matchParentSize()) {
            drawFlowBackdrop(image, baseColor, motion.enabled, phaseMs.longValue)
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = FLOW_BACKDROP_SCRIM_ALPHA)))
        content()
    }
}

// 两层模糊封面 + 两枚缓慢游走的柔光/暗影：即使模糊位图接近单色，流动也能被看出来
private fun DrawScope.drawFlowBackdrop(
    image: ImageBitmap?,
    baseColor: Color,
    animate: Boolean,
    phaseMs: Long
) {
    if (image != null) {
        // 底层：自左下向右上游走，幅度小、转速慢，负责边界不露底
        drawFlowImage(
            image = image,
            phaseMs = phaseMs,
            animate = animate,
            scale = 1.34f,
            alpha = 1f,
            rotationPeriodMs = 19_000L,
            rotationFrom = -3.4f,
            rotationTo = 3.4f,
            translatePeriodX = 15_000L,
            translatePeriodY = 18_000L,
            translateFractionX = 0.07f,
            translateFractionY = 0.055f
        )
        // 上层：不同缩放与转速、相位错开并反向游走，两层叠加后位移可感知
        drawFlowImage(
            image = image,
            phaseMs = phaseMs + 5_300L,
            animate = animate,
            scale = 1.72f,
            alpha = 0.62f,
            rotationPeriodMs = 24_000L,
            rotationFrom = 5.0f,
            rotationTo = -5.0f,
            translatePeriodX = 19_000L,
            translatePeriodY = 23_000L,
            translateFractionX = 0.10f,
            translateFractionY = 0.08f
        )
    }
    val longEdge = maxOf(size.width, size.height)
    // 三枚缓慢游走的柔光/暗影：即使模糊位图接近单色，这一层也保证唱片架与沉浸都能看到流动
    val lightCenter = Offset(
        x = if (animate) meshPingPong(phaseMs, 17_000L, 0.02f, 0.98f) * size.width else size.width * 0.30f,
        y = if (animate) meshPingPong(phaseMs + 6_000L, 21_000L, 0.05f, 0.95f) * size.height else size.height * 0.28f
    )
    val lightRadius = longEdge * 0.70f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(baseColor.lighten(0.30f).copy(alpha = 0.22f), Color.Transparent),
            center = lightCenter,
            radius = lightRadius
        ),
        radius = lightRadius,
        center = lightCenter
    )
    val shadowCenter = Offset(
        x = if (animate) meshPingPong(phaseMs + 9_000L, 19_000L, 0.96f, 0.04f) * size.width else size.width * 0.74f,
        y = if (animate) meshPingPong(phaseMs + 2_000L, 24_000L, 0.94f, 0.06f) * size.height else size.height * 0.76f
    )
    val shadowRadius = longEdge * 0.62f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.Black.copy(alpha = 0.24f), Color.Transparent),
            center = shadowCenter,
            radius = shadowRadius
        ),
        radius = shadowRadius,
        center = shadowCenter
    )
    // 中间色第三枚：与另两枚反向游走，避免观感上像单点手电在动
    val midCenter = Offset(
        x = if (animate) meshPingPong(phaseMs + 4_000L, 23_000L, 0.10f, 0.90f) * size.width else size.width * 0.5f,
        y = if (animate) meshPingPong(phaseMs + 11_000L, 16_000L, 0.85f, 0.15f) * size.height else size.height * 0.55f
    )
    val midRadius = longEdge * 0.48f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(baseColor.copy(alpha = 0.20f), Color.Transparent),
            center = midCenter,
            radius = midRadius
        ),
        radius = midRadius,
        center = midCenter
    )
}

// 把同一张模糊封面按各自缩放/旋转/平移画满整屏；dst 尺寸恒定，位移与旋转只在变换里体现
private fun DrawScope.drawFlowImage(
    image: ImageBitmap,
    phaseMs: Long,
    animate: Boolean,
    scale: Float,
    alpha: Float,
    rotationPeriodMs: Long,
    rotationFrom: Float,
    rotationTo: Float,
    translatePeriodX: Long,
    translatePeriodY: Long,
    translateFractionX: Float,
    translateFractionY: Float
) {
    val rotation = if (animate) meshPingPong(phaseMs, rotationPeriodMs, rotationFrom, rotationTo) else 0f
    val dx = if (animate) meshPingPong(phaseMs, translatePeriodX, -translateFractionX, translateFractionX) else 0f
    val dy = if (animate) meshPingPong(phaseMs, translatePeriodY, -translateFractionY, translateFractionY) else 0f
    val width = size.width.roundToInt().coerceAtLeast(1)
    val height = size.height.roundToInt().coerceAtLeast(1)
    withTransform({
        translate(left = size.width / 2f + dx * size.width, top = size.height / 2f + dy * size.height)
        rotate(degrees = rotation, pivot = Offset.Zero)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        drawImage(
            image = image,
            dstOffset = IntOffset(-width / 2, -height / 2),
            dstSize = IntSize(width, height),
            alpha = alpha
        )
    }
}

private fun Color.lighten(amount: Float): Color = lerp(this, Color.White, amount)

// 低分辨率预模糊：先缩到 192 边长，再做 2 次盒式模糊近似高斯；半径按边长 5.5% 取，铺满屏即约屏宽的 5.5%
// 保留一点色彩起伏，纯色化后漂移会看不出来
private fun preBlurFlowBitmap(source: Bitmap): Bitmap {
    val edge = FLOW_BACKDROP_EDGE
    val scaled = Bitmap.createScaledBitmap(source, edge, edge, true)
    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    val temp = IntArray(width * height)
    val radius = (edge * FLOW_BACKDROP_BLUR_RADIUS_FRACTION).roundToInt().coerceAtLeast(1)
    repeat(2) {
        boxBlurHorizontal(pixels, temp, width, height, radius)
        boxBlurVertical(temp, pixels, width, height, radius)
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun boxBlurHorizontal(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val div = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var sumA = 0
        var sumR = 0
        var sumG = 0
        var sumB = 0
        for (i in -radius..radius) {
            val c = src[row + i.coerceIn(0, width - 1)]
            sumA += c ushr 24 and 0xFF
            sumR += c ushr 16 and 0xFF
            sumG += c ushr 8 and 0xFF
            sumB += c and 0xFF
        }
        for (x in 0 until width) {
            dst[row + x] = ((sumA / div) shl 24) or
                ((sumR / div) shl 16) or
                ((sumG / div) shl 8) or
                (sumB / div)
            val outColor = src[row + (x - radius).coerceIn(0, width - 1)]
            val inColor = src[row + (x + radius + 1).coerceIn(0, width - 1)]
            sumA += (inColor ushr 24 and 0xFF) - (outColor ushr 24 and 0xFF)
            sumR += (inColor ushr 16 and 0xFF) - (outColor ushr 16 and 0xFF)
            sumG += (inColor ushr 8 and 0xFF) - (outColor ushr 8 and 0xFF)
            sumB += (inColor and 0xFF) - (outColor and 0xFF)
        }
    }
}

private fun boxBlurVertical(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val div = radius * 2 + 1
    for (x in 0 until width) {
        var sumA = 0
        var sumR = 0
        var sumG = 0
        var sumB = 0
        for (i in -radius..radius) {
            val c = src[i.coerceIn(0, height - 1) * width + x]
            sumA += c ushr 24 and 0xFF
            sumR += c ushr 16 and 0xFF
            sumG += c ushr 8 and 0xFF
            sumB += c and 0xFF
        }
        for (y in 0 until height) {
            dst[y * width + x] = ((sumA / div) shl 24) or
                ((sumR / div) shl 16) or
                ((sumG / div) shl 8) or
                (sumB / div)
            val outColor = src[(y - radius).coerceIn(0, height - 1) * width + x]
            val inColor = src[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            sumA += (inColor ushr 24 and 0xFF) - (outColor ushr 24 and 0xFF)
            sumR += (inColor ushr 16 and 0xFF) - (outColor ushr 16 and 0xFF)
            sumG += (inColor ushr 8 and 0xFF) - (outColor ushr 8 and 0xFF)
            sumB += (inColor and 0xFF) - (outColor and 0xFF)
        }
    }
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
