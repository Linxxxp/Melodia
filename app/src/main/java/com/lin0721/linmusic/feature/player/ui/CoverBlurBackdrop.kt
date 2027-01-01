package com.lin0721.linmusic.feature.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.lin0721.linmusic.core.log.AppLogger
import com.lin0721.linmusic.core.player.CoverSizeEdge
import com.lin0721.linmusic.core.player.CoverSizeMid
import com.lin0721.linmusic.core.player.coverMemoryCacheKey
import com.lin0721.linmusic.core.player.coverUrlForSize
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

// 前台 RESUMED 门控：后台/锁屏时停止逐帧动画与帧循环，回到前台自动恢复
@Composable
internal fun rememberLifecycleResumed(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return resumed
}

// 背景与唱片架/沉浸封面统一 480 档：同一 sizedUrl 与同一 Coil 缓存键，避免重复解码
private const val BACKDROP_DECODE_EDGE = CoverSizeMid

// Android 12 以下没有 RenderEffect，先缩到这个长边再放大，用双线性插值近似模糊
private const val SOFT_BLUR_EDGE = 24

private const val CROSSFADE_MS = 800

// 漂移的最大旋转角（弧度），其余余量留给平移
private const val MAX_DRIFT_ROTATION = 0.07f

private class CoverFrame(val image: ImageBitmap)

// 3.5.31 六项之 2：模糊层半分辨率渲染。模糊位图先按 1/2 解码（480→240 档），RenderEffect 模糊
// 在半尺寸图层上以减半半径执行，再由外层 graphicsLayer 放大回屏：局部半径 r/2 × 层放大 2 =
// 屏幕模糊半径 r，视觉半径与 3.5.30 完全一致；GPU 模糊像素量（填充+带宽）降为 1/4，
// 半分辨率纹理上传带宽同步降为 1/4。观感代价：模糊底图的源细节减少（240px 源 vs 480px），
// 被大半径模糊后不可分辨，静止态/过渡态均无可见差异。
private const val BLUR_DOWNSCALE = 2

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
    val softBlur = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && style.blur > 0f
    val density = LocalDensity.current.density
    val blurPx = style.blur * density
    // 3.5.31 六项之 2+3：启用 RenderEffect 模糊时走半分辨率链路；位图请求档位、模糊半径
    // 都在下面的 remember/LaunchedEffect key 中随该值变化
    val blurActive = !softBlur && blurPx > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val decodeEdge = if (blurActive) BACKDROP_DECODE_EDGE / BLUR_DOWNSCALE else BACKDROP_DECODE_EDGE
    val canonical = remember(coverUrl, decodeEdge) { coverUrlForSize(coverUrl, decodeEdge) }
    var shown by remember { mutableStateOf<CoverFrame?>(null) }
    var outgoing by remember { mutableStateOf<CoverFrame?>(null) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(canonical, softBlur) {
        val next = withContext(Dispatchers.Default) {
            if (canonical.isBlank()) return@withContext null
            loadCoverBitmap(context, canonical, decodeEdge)?.let { bitmap ->
                if (softBlur) scaledToEdge(bitmap, SOFT_BLUR_EDGE) else bitmap
            }?.asImageBitmap()
        }
        // 加载失败/空白时保留上一张底图，不把旧帧淡出成黑底
        if (next == null) return@LaunchedEffect
        // 先复位进度再换上新帧与旧帧，保证首帧旧帧 alpha=1、新帧 alpha=0，绝不先露出新帧或黑底
        progress.snapTo(0f)
        outgoing = shown
        shown = CoverFrame(next)
        progress.animateTo(1f, motion.tween(CROSSFADE_MS))
        outgoing = null
    }

    val drift = style.drift && playing && motion.enabled
    val phaseMs = rememberMeshPhaseMs(drift)
    val dim = if (MelodiaColors.IsDark) style.dimDark else style.dimLight
    // 3.5.31 六项之 3：BlurEffect 实例记忆化。旧实现每次 graphicsLayer 块执行都 new 一个
    // BlurEffect（播放中漂移时逐帧分配 + 逐帧属性失效）；同一模糊半径复用同一实例后，
    // 漂移期间的层属性更新不再伴随 RenderEffect 对象分配
    val blurEffect = remember(blurPx, blurActive) {
        if (blurActive) {
            // 半分辨率图层上执行模糊：半径等比减半，外层放大回屏后视觉半径不变（六项之 2）
            val halfRadius = blurPx / BLUR_DOWNSCALE
            BlurEffect(halfRadius, halfRadius, TileMode.Clamp)
        } else {
            null
        }
    }
    // 外层放大倍数：半分辨率链路把半尺寸图层放大 2 倍再叠 style.scale 越界余量；
    // 非模糊链路与 3.5.30 完全一致（仅 style.scale）
    val layerScale = if (blurActive) style.scale * BLUR_DOWNSCALE else style.scale
    val saturationFilter = remember(style.saturation) {
        if (style.saturation == 1f) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(style.saturation) })
    }
    val current = shown
    val previous = outgoing

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 3.5.31 六项之 4：单一模糊容器。旧结构是「旧封面层 + 新封面层各自带 RenderEffect
        // 各自模糊再按 alpha 叠加」，切歌 800ms 淡化期间每帧执行 2 次全屏模糊；新结构把新旧
        // 封面放进同一图层内先按 alpha 合成、再整体模糊一次——模糊是线性滤波，
        // blur(αa+(1−α)b) ≡ α·blur(a)+(1−α)·blur(b)，交叉淡化视觉等效，全屏模糊带宽 2×→1×；
        // 漂移旋转/平移的逐帧层属性更新也从两份合并为一份
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = layerScale
                    scaleY = layerScale
                    // 放大倍数留出的余量一半给旋转、一半给平移，保证漂移时边缘不露底
                    val margin = (style.scale - 1f).coerceAtLeast(0f)
                    val translationFraction = margin / 4f
                    if (drift && margin > 0f) {
                        val phase = phaseMs.longValue
                        val longEdge = maxOf(size.width, size.height)
                        val shortEdge = minOf(size.width, size.height).coerceAtLeast(1f)
                        val maxRotation = (margin / 2f / (longEdge / shortEdge)).coerceAtMost(MAX_DRIFT_ROTATION)
                        rotationZ = Math.toDegrees(meshPingPong(phase, 24000L, -maxRotation, maxRotation).toDouble()).toFloat()
                        translationX = meshPingPong(phase, 31000L, -translationFraction, translationFraction) * size.width
                        translationY = meshPingPong(phase, 27000L, -translationFraction, translationFraction) * size.height
                    }
                    renderEffect = blurEffect
                }
        ) {
            // 半分辨率链路：内容 Box 只占容器一半（居中），模糊在该半尺寸图层上执行后由外层放大；
            // 非模糊链路占满（与 3.5.30 同构）
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(if (blurActive) 1f / BLUR_DOWNSCALE else 1f)
            ) {
                previous?.let { frame ->
                    BackdropCoverImage(
                        frame = frame,
                        saturationFilter = saturationFilter,
                        filterQuality = if (softBlur) FilterQuality.Low else FilterQuality.Medium,
                        alpha = if (current == null) 1f else 1f - progress.value
                    )
                }
                current?.let { frame ->
                    BackdropCoverImage(
                        frame = frame,
                        saturationFilter = saturationFilter,
                        filterQuality = if (softBlur) FilterQuality.Low else FilterQuality.Medium,
                        alpha = progress.value
                    )
                }
            }
        }
        if (dim > 0f) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = dim)))
        }
    }
}

// 单张封面图：alpha 经 graphicsLayer 在绘制期更新（交叉淡化逐帧变化不触发重组），
// 饱和度滤镜沿用 3.5.30 的 Image colorFilter 口径；放大/漂移/模糊已上提到共享容器层
@Composable
private fun BackdropCoverImage(
    frame: CoverFrame,
    saturationFilter: ColorFilter?,
    filterQuality: FilterQuality,
    alpha: Float
) {
    Image(
        bitmap = frame.image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = filterQuality,
        colorFilter = saturationFilter,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.coerceIn(0f, 1f) }
    )
}

// 解码封面到不超过 maxEdge 的位图；失败返回 null，不抛出（取消除外）
internal suspend fun loadCoverBitmap(context: Context, canonicalUrl: String, maxEdge: Int): Bitmap? {
    return try {
        val request = ImageRequest.Builder(context)
            .data(canonicalUrl)
            .size(maxEdge, maxEdge)
            .memoryCacheKey(coverMemoryCacheKey(canonicalUrl, maxEdge))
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
// 一层矢量渐变底（封面主色 + 调色板多色相混色，按 overscan 位移不露边）
// + 三枚不同色相、不同周期缓慢游走的径向渐变光斑 + 一层暗色 scrim。
// 全程没有每帧 RenderEffect 模糊、没有 AGSL、没有低分辨率离屏放大合成；
// 相位只用约 15fps 的低频循环推进，且只在播放中且页面可见时推进。
// ---------------------------------------------------------------------------

// 流光只由绘制参数决定，与设备无关，便于单测
internal data class FlowSpotFrame(
    val centerX: Float,
    val centerY: Float,
    val radiusFraction: Float,
    val alpha: Float,
    // 使用的调色板色槽（0 主色 / 1 次色 / 2 互补或第三色），三枚光斑取出不同色相
    val colorSlot: Int,
    // 光斑在自身色槽颜色上的小幅色相呼吸漂移（度），绘制期缓慢摆动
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

    // 周期 9–14s：渐变底与三枚光斑各自错相、不同周期，画面持续缓慢流动
    private const val BASE_PERIOD_X_MS = 11_000L
    private const val BASE_PERIOD_Y_MS = 9_400L
    private const val LIGHT_PERIOD_X_MS = 10_800L
    private const val LIGHT_PERIOD_Y_MS = 9_700L
    private const val LIGHT2_PERIOD_X_MS = 12_200L
    private const val LIGHT2_PERIOD_Y_MS = 10_400L
    private const val LIGHT3_PERIOD_X_MS = 13_600L
    private const val LIGHT3_PERIOD_Y_MS = 11_800L
    // 色相漂移周期更慢，避免颜色快速变化造成视觉噪点
    private const val HUE_PERIOD_MS = 17_000L
    private const val HUE_SECONDARY_PERIOD_MS = 13_600L
    private const val HUE_TERTIARY_PERIOD_MS = 15_200L

    // 渐变底位移幅度：约屏宽 16%（渐变底按 1.36 倍 overscan 渲染，不会露边）
    const val BASE_AMPLITUDE_X = 0.16f
    const val BASE_AMPLITUDE_Y = 0.10f

    // 光斑的游走范围与透明度上限，便于单测断言「幅度有界、不过曝」（半径为固定常量
    // SPOT0/SPOT1_RADIUS_FRACTION，不再有游走档位）
    const val SPOT_MIN = -0.10f
    const val SPOT_MAX = 1.10f
    const val SPOT_ALPHA_MAX = 0.36f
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

    // 3.5.51：平滑值噪声（hash + smoothstep 插值），无固定周期，光斑路径因此不会绕回原路
    private fun hash01(index: Int, seed: Int): Float {
        var h = index * 374761393 + seed * 668265263
        h = (h xor (h shr 13)) * 1274126177
        return ((h xor (h shr 16)) and 0x7FFFFFFF) / 2147483647f
    }

    internal fun noiseBipolar(phaseMs: Long, periodMs: Long, seed: Int): Float {
        val x = phaseMs.toFloat() / periodMs.toFloat()
        val i = kotlin.math.floor(x).toInt()
        val f = x - i
        val s = f * f * (3f - 2f * f)
        val a = hash01(i, seed)
        val b = hash01(i + 1, seed)
        val coarse = (a + (b - a) * s) * 2f - 1f
        val p2 = (periodMs * 0.37f).toLong().coerceAtLeast(600L)
        val x2 = phaseMs.toFloat() / p2.toFloat()
        val i2 = kotlin.math.floor(x2).toInt()
        val f2 = x2 - i2
        val s2 = f2 * f2 * (3f - 2f * f2)
        val c = hash01(i2, seed + 97)
        val d = hash01(i2 + 1, seed + 97)
        val fine = (c + (d - c) * s2) * 2f - 1f
        return (coarse * 0.76f + fine * 0.24f).coerceIn(-1f, 1f)
    }

    // 3.5.53：两枚光斑的半径回到 2.9.0 口径，frame() 与门控标量共用同一常量
    internal const val SPOT0_RADIUS_FRACTION = 0.64f
    internal const val SPOT1_RADIUS_FRACTION = 0.50f

    // 4.4.2：运动量标量采样。与 frame() 完全同一套正弦/常量（frame 内部也由本函数派生），
    // out 长度必须为 FLOW_MOTION_SCALAR_COUNT，槽位顺序见该常量注释。
    // 亚像素门控直接比较标量，不再每 tick 构造 Frame + List + 2×Spot
    internal fun motionScalars(phaseMs: Long, out: FloatArray) {
        out[0] = BASE_AMPLITUDE_X * sineWave(phaseMs, BASE_PERIOD_X_MS)
        out[1] = BASE_AMPLITUDE_Y * sineWave(phaseMs + 2_100L, BASE_PERIOD_Y_MS)
        out[2] = 0.5f + 0.42f * sineWave(phaseMs + 3_300L, LIGHT_PERIOD_X_MS)
        out[3] = 0.42f + 0.28f * sineWave(phaseMs, LIGHT_PERIOD_Y_MS)
        out[4] = SPOT0_RADIUS_FRACTION
        out[5] = 0.5f - 0.40f * sineWave(phaseMs, LIGHT2_PERIOD_X_MS)
        out[6] = 0.58f - 0.26f * sineWave(phaseMs + 4_700L, LIGHT2_PERIOD_Y_MS)
        out[7] = SPOT1_RADIUS_FRACTION
    }

    fun frame(phaseMs: Long, crossfade: Float): FlowBackdropFrame {
        val progress = crossfade.coerceIn(0f, 1f)
        // 4.4.2：运动量统一由 motionScalars 派生，绘制帧与门控标量共享同一套数学
        val s = FloatArray(FLOW_MOTION_SCALAR_COUNT)
        motionScalars(phaseMs, s)
        // 3.5.53：流光观感回到 2.9.0——两枚光斑、正弦错相路径、同样的半径与透明度
        return FlowBackdropFrame(
            baseOffsetX = s[0],
            baseOffsetY = s[1],
            spots = listOf(
                // 暖色亮斑：从左上游走到右下
                FlowSpotFrame(
                    centerX = s[2],
                    centerY = s[3],
                    radiusFraction = s[4],
                    alpha = 0.30f,
                    colorSlot = 0,
                    hueShiftDeg = 0f,
                    coreStop = 0.5f
                ),
                // 第二枚亮斑反向错相，颜色更亮一档，避免整屏只剩一种颜色
                FlowSpotFrame(
                    centerX = s[5],
                    centerY = s[6],
                    radiusFraction = s[7],
                    alpha = 0.24f,
                    colorSlot = 0,
                    hueShiftDeg = 0f,
                    coreStop = 0.5f
                )
            ),
            crossfade = progress,
            baseWarmShiftDeg = 0f,
            baseCoolShiftDeg = 0f,
            sheenHueShiftDeg = 0f,
            sheenAlpha = 0f
        )
    }

    // -1..1 的平滑往返，周期为 periodMs
    private fun sineWave(phaseMs: Long, periodMs: Long): Float {
        val radians = 2.0 * Math.PI * ((phaseMs % periodMs).toDouble() / periodMs.toDouble())
        return sin(radians).toFloat()
    }
}

// 3.5.31 车机滑动优化（纯函数，便于单测）：光斑相位单步推进。
// hold = true（唱片架拖动/惯性滑行、dockT 展开/收起过渡）期间相位定格但本地时钟照常推进，
// 恢复后从定格相位零跳变续跑；hold = false 与原 nextPhase 逐位一致（静止/播放态不变）。
internal fun flowPhaseAdvance(hold: Boolean, phaseMs: Long, deltaMs: Long): Long =
    if (hold) phaseMs else FlowBackdropMotion.nextPhase(phaseMs, deltaMs)

// 暗色 scrim 轻压一层保对比度；渐变底按 1.36 倍 overscan 渲染，位移不会露出边缘
// 4.4.4：整体暗层压薄一档（0.14 → 0.10），画面更透，颜色更能透出来
private const val FLOW_BACKDROP_SCRIM_ALPHA = 0.10f
// 4.4.4：流光主色饱和度小幅提升（保明度绕亮度轴提饱和，+8%）；只作用一次，避免连切时层层叠加
private const val FLOW_PALETTE_SATURATION_BOOST = 1.08f
// 3.5.51：流光层绘制分辨率系数（0.52 = 略小于半分辨率，绘制完按 1/0.52 放大覆盖 104% 屏面）
private const val FLOW_LAYER_DOWNSCALE = 0.52f
private const val FLOW_BACKDROP_OVERSCAN = 1.4f

// 暂停时动态背景平滑压暗：独立暗度系数 0→0.35，约 500ms 缓动，不改图层/色板，与切歌 alpha 过渡互不干扰
internal const val FlowPauseDimTargetAlpha = 0.35f
internal const val FlowPauseDimDurationMs = 500
internal fun flowPauseDimAlpha(progress: Float): Float =
    FlowPauseDimTargetAlpha * progress.coerceIn(0f, 1f)

@Composable
fun FlowCoverBackdrop(
    baseColor: Color,
    paletteColors: List<Color> = emptyList(),
    playing: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
    // 切歌 key 与「当前 baseColor/paletteColors 所属曲目」key：异步取色未就绪时冻结可见层
    trackKey: Any? = null,
    paletteTrackKey: Any? = null,
    // 3.5.31 车机滑动优化：相位定格门。返回 true 时光斑相位不推进（本地时钟照常走，
    // 松开/过渡结束后从定格相位零跳变续跑）；null = 恒不定格（与 3.5.30 行为一致）。
    // 使用方：dockT 展开/收起过渡（配合背景 GraphicsLayer 快照）+ 唱片架拖动/惯性滑行
    // （六项之 5：拖动期间暂停光斑推进，松手落位后恢复）。门只在 15fps 相位循环里读取，
    // 不挂组合期观察，切换不新增任何重组
    advanceGate: (() -> Boolean)? = null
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
    // 新曲色板尚未到达时保持当前可见混合色静止，不让相位/色相继续按旧曲参数跑
    val paletteReady = trackKey == null || paletteTrackKey == trackKey
    val animate = FlowBackdropMotion.shouldAdvance(
        playing = playing && paletteReady,
        motionEnabled = motion.enabled,
        resumed = resumed
    )
    // 相位：低频循环里累加，只在绘制块读取（只触发重绘，不触发重组）
    val phaseMs = remember { mutableLongStateOf(0L) }
    // 逻辑相位与显示相位分离：逻辑相位始终推进，只有画面元素移动 >= 0.6px 时才写显示相位触发重绘
    // （声明提前到交叉淡化状态之前：4.4.2 起交叉淡化起点改按逻辑相位计）
    val logicalPhase = remember { longArrayOf(0L) }
    // 暂停压暗是独立于相位推进的动画：暂停时相位停住，压暗仍完整跑到目标暗度；恢复播放反向淡回
    val pauseDim = remember { Animatable(if (playing) 0f else 1f) }
    LaunchedEffect(playing, motion.enabled) {
        val target = if (playing) 0f else 1f
        if (!motion.enabled) {
            pauseDim.snapTo(target)
        } else {
            pauseDim.animateTo(
                targetValue = target,
                animationSpec = motion.tween(
                    durationMillis = FlowPauseDimDurationMs,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }
    // 切歌交叉淡入：从封面调色板解析出 3 个差异明显的色相（主色 + 次色/互补），
    // 只跟踪调色板结果变化，不重建任何位图/模糊层
    val targetColors = remember(baseColor, paletteColors) {
        resolveFlowPalette(baseColor, paletteColors)
    }
    // 双图层 + alpha 叠加：fromColors 是始终不透明的底层，toColors 是只改 alpha 的上层。
    // 新色板到达时只更新 toColors，绝不替换/重建底层；过渡完成才把上层落成底层（交换帧视觉不变）；
    // 快速连切时先把当前可见合成色冻结为新的底层，再叠新层，避免任何一帧跳回旧色/直接插队新色。
    var fromColors by remember { mutableStateOf(targetColors) }
    var toColors by remember { mutableStateOf(targetColors) }
    // 4.4.2：交叉淡化起点改按逻辑相位计。旧实现取 phaseMs.longValue（显示相位）——慢速流动时
    // 亚像素门控会把显示相位冻结在落后逻辑相位 100–200ms 的位置，phaseMs 又在推进循环里按逻辑
    // 相位累加，导致新层第一帧就带 (落后量/900ms) ≈ 10–20% 的不透明度；两边统一用逻辑相位后，
    // 首帧进度回到 0，之后逐 tick 从 0 平滑起淡
    var crossfadeStart by remember { mutableLongStateOf(logicalPhase[0]) }
    var handledTrackKey by remember { mutableStateOf(trackKey) }
    LaunchedEffect(trackKey, targetColors, paletteReady) {
        val currentProgress = if (!motion.enabled) {
            1f
        } else {
            FlowBackdropMotion.crossfadeProgress(crossfadeStart, logicalPhase[0])
        }
        val trackChanged = trackKey != handledTrackKey
        when {
            trackChanged && !paletteReady -> {
                // 新曲色板还没来：快照当前实际渲染出来的混合色并冻结为静止底层
                val snapshot = snapshotVisibleFlowColors(fromColors, toColors, currentProgress)
                fromColors = snapshot
                toColors = snapshot
                crossfadeStart = logicalPhase[0]
            }
            paletteReady && (targetColors != toColors || trackChanged) -> {
                // 新色板就绪：从当前可见合成色起步，只更新上层目标，alpha 从 0 开始淡入
                if (!playing) {
                    // 暂停态无需帧循环，可直接落到新色（避免停在旧色直到恢复播放）
                    fromColors = targetColors
                    toColors = targetColors
                } else {
                    val (snapshot, nextTarget) = beginNextFlowCrossfade(
                        currentFrom = fromColors,
                        currentTo = toColors,
                        currentProgress = currentProgress,
                        nextTarget = targetColors
                    )
                    fromColors = snapshot
                    toColors = nextTarget
                }
                crossfadeStart = logicalPhase[0]
                handledTrackKey = trackKey
            }
            paletteReady -> handledTrackKey = trackKey
        }
    }
    // 暂停/不可见/取色等待就退出循环：相位原地冻结，恢复后从当前相位续跑
    // 4.4.1：绘制位图缓存与视口尺寸（视口只在 Canvas 尺寸回调里写，不参与组合）
    val baseCache = remember { FlowBaseBitmapCache() }
    // 4.4.2：两枚光斑的径向渐变按（色调, 半径档）缓存，交叉淡化期不再每帧新建 4 个渐变
    val spotBrushCache = remember { LruKeyedCache<Brush>(FLOW_SPOT_BRUSH_CACHE_ENTRIES) }
    val viewport = remember { IntArray(2) }

    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        logicalPhase[0] = phaseMs.longValue
        // 4.4.2：亚像素门控复用的标量缓冲（每 tick 只写不分配）
        val motionBefore = FloatArray(FLOW_MOTION_SCALAR_COUNT)
        val motionAfter = FloatArray(FLOW_MOTION_SCALAR_COUNT)
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(FlowBackdropMotion.TICK_MS)
            val now = SystemClock.elapsedRealtime()
            val delta = now - last
            last = now
            // 3.5.31：定格门生效期间只推进本地时钟（last 已更新）、不推进相位，
            // 恢复后从定格相位零跳变续跑，不出现「过渡/拖动期间累积 delta 一次性跳走」
            val next = flowPhaseAdvance(
                hold = advanceGate?.invoke() == true,
                phaseMs = logicalPhase[0],
                deltaMs = delta
            )
            logicalPhase[0] = next
            // 4.4.1：亚像素抑制——慢速流动时大量 tick 的位移不足半个像素，跳过重绘
            // 4.4.2：门控改纯标量比较（与 frame() 同一套正弦，见 motionScalars），
            // 不再每 tick 构造 2 组 Frame + List + 2×Spot
            val crossfadeNow = FlowBackdropMotion.crossfadeProgress(crossfadeStart, next)
            val crossfadeActive = fromColors != toColors && crossfadeNow < 1f
            if (crossfadeActive ||
                run {
                    FlowBackdropMotion.motionScalars(phaseMs.longValue, motionBefore)
                    FlowBackdropMotion.motionScalars(next, motionAfter)
                    flowMotionScalarsMoveAtLeast(
                        before = motionBefore,
                        after = motionAfter,
                        widthPx = viewport[0],
                        heightPx = viewport[1],
                        minPx = 0.6f
                    )
                }
            ) {
                phaseMs.longValue = next
            }
            // 过渡完成后把已完全不透明的新层落成底层，交换帧绘制结果与完成前完全一致
            if (fromColors != toColors &&
                FlowBackdropMotion.crossfadeProgress(crossfadeStart, next) >= 1f
            ) {
                fromColors = toColors
                crossfadeStart = next
            }
        }
    }

    Box(modifier) {
        Canvas(
            Modifier
                .onSizeChanged {
                    viewport[0] = it.width
                    viewport[1] = it.height
                }
                // 3.5.51：半分辨率绘制再放大回满屏。流光全是低频渐变，放大看不出损失，
                // 这层每帧的像素填充降到 1/4；覆盖 104% 是为了避开奇数像素在底边留下的暗缝。
                .fillMaxSize(FLOW_LAYER_DOWNSCALE)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = 1f / FLOW_LAYER_DOWNSCALE
                    scaleY = 1f / FLOW_LAYER_DOWNSCALE
                }
        ) {
            val widthPx = size.width.roundToInt().coerceAtLeast(1)
            val heightPx = size.height.roundToInt().coerceAtLeast(1)
            val crossfade = when {
                !motion.enabled -> 1f
                // 取色等待期保持冻结（from==to 时本即静止；首帧也沿用当前进度，不提前跳新色）
                !paletteReady -> FlowBackdropMotion.crossfadeProgress(crossfadeStart, phaseMs.longValue)
                !playing -> 1f
                else -> FlowBackdropMotion.crossfadeProgress(crossfadeStart, phaseMs.longValue)
            }
            drawFlowBackdrop(
                widthPx = widthPx,
                heightPx = heightPx,
                fromColors = fromColors,
                toColors = toColors,
                phaseMs = phaseMs.longValue,
                crossfade = crossfade,
                baseCache = baseCache,
                spotBrushCache = spotBrushCache
            )
            val dimAlpha = flowPauseDimAlpha(pauseDim.value)
            if (dimAlpha > 0.001f) {
                drawRect(color = Color.Black, alpha = dimAlpha)
            }
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = FLOW_BACKDROP_SCRIM_ALPHA)))
        content()
    }
}

// 从封面主色 + 调色板解析 3 个色相差异明显的颜色：优先取调色板里与已选色相差最大的次色，
// 不足时用主色的互补/三分色补齐。纯函数，便于单测断言多色相来源。
internal fun resolveFlowPalette(baseColor: Color, paletteColors: List<Color>): List<Color> {
    // 4.4.4：主色小幅提饱和（只在这里作用一次，快照色不会反复叠加）
    val base = baseColor.copy(alpha = 1f).vivid(FLOW_PALETTE_SATURATION_BOOST)
    val chosen = mutableListOf(base)
    val paletteCandidates = paletteColors
        .filter { it.alpha > 0f && it.flowSaturation() >= 0.10f }
        .map { it.copy(alpha = 1f) }
    for (candidate in paletteCandidates) {
        if (chosen.size >= 3) break
        if (chosen.all { hueDistanceDeg(it, candidate) >= 28f }) chosen += candidate
    }
    val synthetic = listOf(
        base.hueShift(140f),
        base.hueShift(-118f),
        base.hueShift(78f),
        base.hueShift(-66f),
        base.hueShift(180f)
    )
    while (chosen.size < 3) {
        val next = synthetic.maxByOrNull { candidate ->
            chosen.minOf { hueDistanceDeg(it, candidate) }
        } ?: base
        chosen += next
    }
    return chosen
}

private fun hueDistanceDeg(a: Color, b: Color): Float {
    val diff = kotlin.math.abs(a.flowHueDegrees() - b.flowHueDegrees()) % 360f
    return minOf(diff, 360f - diff)
}

internal fun Color.flowHueDegrees(): Float {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val delta = max - min
    if (delta <= 0.0001f) return 0f
    val hue = when (max) {
        red -> 60f * (((green - blue) / delta) % 6f)
        green -> 60f * (((blue - red) / delta) + 2f)
        else -> 60f * (((red - green) / delta) + 4f)
    }
    return (hue + 360f) % 360f
}

private fun Color.flowSaturation(): Float {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    return if (max <= 0.0001f) 0f else (max - min) / max
}

// 两套色板按进度逐槽混合（仅用于连切时冻结「当前可见合成色」快照，不用于逐帧绘制）
internal fun blendFlowColors(
    fromColors: List<Color>,
    toColors: List<Color>,
    fraction: Float
): List<Color> {
    val f = fraction.coerceIn(0f, 1f)
    val fallbackFrom = fromColors.firstOrNull() ?: Color.Black
    val fallbackTo = toColors.firstOrNull() ?: fallbackFrom
    return List(3) { index ->
        lerp(
            fromColors.getOrElse(index) { fallbackFrom },
            toColors.getOrElse(index) { fallbackTo },
            f
        )
    }
}

// 双图层 alpha 叠加对应的实际可见合成色：按上层 alpha 在 sRGB 通道上做不透明合成，
// 与 Canvas「底层 alpha=1 + 上层 alpha=progress」的叠加结果一致（仅用于连切快照/单测帧序断言）
internal fun snapshotVisibleFlowColors(
    fromColors: List<Color>,
    toColors: List<Color>,
    topAlpha: Float
): List<Color> {
    val a = topAlpha.coerceIn(0f, 1f)
    val fallbackFrom = fromColors.firstOrNull() ?: Color.Black
    val fallbackTo = toColors.firstOrNull() ?: fallbackFrom
    return List(3) { index ->
        if (a <= 0f) {
            fromColors.getOrElse(index) { fallbackFrom }
        } else if (a >= 1f) {
            toColors.getOrElse(index) { fallbackTo }
        } else {
            val bottom = fromColors.getOrElse(index) { fallbackFrom }
            val top = toColors.getOrElse(index) { fallbackTo }
            Color(
                red = bottom.red * (1f - a) + top.red * a,
                green = bottom.green * (1f - a) + top.green * a,
                blue = bottom.blue * (1f - a) + top.blue * a,
                alpha = 1f
            )
        }
    }
}

// 开始下一次切歌：底层快照 = 当前可见合成色，上层目标 = 新色板；第一帧 topAlpha=0 与快照完全一致
internal fun beginNextFlowCrossfade(
    currentFrom: List<Color>,
    currentTo: List<Color>,
    currentProgress: Float,
    nextTarget: List<Color>
): Pair<List<Color>, List<Color>> {
    val snapshot = snapshotVisibleFlowColors(currentFrom, currentTo, currentProgress)
    return snapshot to nextTarget
}

// 4.4.2：容量受限的按 key LRU 缓存（访问序淘汰，超出容量踢掉最久未访问项）。
// 供流光底图位图 / 光斑渐变 / 浅色播放页渐变复用；只在 UI 线程（组合与绘制）访问，不做同步。
internal class LruKeyedCache<V : Any>(private val maxEntries: Int) {
    init {
        require(maxEntries >= 1) { "maxEntries must be >= 1" }
    }

    private val map = object : LinkedHashMap<String, V>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>): Boolean =
            size > maxEntries
    }

    fun obtain(key: String, create: () -> V): V {
        map[key]?.let { return it }
        val value = create()
        map[key] = value
        return value
    }
}

// 4.4.2：流光底图位图缓存容量。交叉淡化 900ms 内 drawLayer 每帧以 from/to 两个不同色值各取一次，
// 两条容量恰好覆盖整个淡化期的两种色；第 3 种色到达（下一次切歌）才淘汰最旧一条。
internal const val FLOW_BASE_CACHE_ENTRIES = 2

// 4.4.2：底图位图缓存键：色值打包值 + 尺寸。同一 Color 值得到同一 key，色变/尺寸变才换 key
internal fun flowBaseBitmapCacheKey(color: Color, widthPx: Int, heightPx: Int): String =
    "${color.value}:$widthPx:$heightPx"

// 4.4.2：光斑径向渐变缓存容量：两枚光斑 × 淡化期两种色调 = 4 条在用，留余量给换歌/换尺寸过渡
internal const val FLOW_SPOT_BRUSH_CACHE_ENTRIES = 8

// 4.4.2：光斑渐变缓存键：色调打包值 + 像素级半径档。层 alpha 逐帧变化不进键（改经 drawCircle
// 的 alpha 参数调制），交叉淡化期键保持不变，渐变逐帧命中
internal fun flowSpotBrushCacheKey(spotTint: Color, radiusPx: Int): String =
    "${spotTint.value}:$radiusPx"

// 4.4.2：光斑半径档：按像素取整（档内差异 < 0.5px，在软边径向渐变上不可分辨），
// 避免视口尺寸连续微变时缓存键无限漂移
internal fun flowSpotRadiusBucket(radiusPx: Float): Int = radiusPx.roundToInt().coerceAtLeast(1)

// 4.4.2：光斑径向渐变停靠色。首停靠点烘焙光斑自身 alpha（不乘层 alpha），层透明度在绘制期经
// drawCircle 的 alpha 参数调制——shader alpha × paint alpha 与旧实现「每帧把层 alpha 乘进首停靠点」
// 的合成结果一致
internal fun flowSpotGradientStops(spotTint: Color, spotAlpha: Float): List<Color> =
    listOf(spotTint.copy(alpha = spotAlpha), Color.Transparent)

// 渐变底 + 两枚径向光斑：全程 Canvas 矢量绘制，无逐帧 RenderEffect、无 AGSL、无离屏位图放大。
// 交叉淡入采用「双图层 + alpha 叠加」：底层 fromColors 始终 alpha=1 不透明铺满，上层 toColors
// 整层（底图 + 薄层 + 两枚光斑）按 crossfade 作为层 alpha 从 0 叠加到 1，不做单层颜色插值重绘。
// 4.4.1：底色层（竖向渐变 + 斜向提亮薄层）只随尺寸与色值变化，按 key 烘成一张位图复用。
// 每 tick 只做一次 1:1 贴图，省掉两次全屏渐变光栅化；色值/尺寸变了才重建一次。
// 4.4.2：单槽改最近 2 条 LRU——淡化期两个色值互为不同 key，单槽会每帧互相踢键、
// 每帧重建两张全屏位图；LRU-2 让两种色各在首帧重建一次，其后全部命中。
private class FlowBaseBitmapCache {
    private val cache = LruKeyedCache<ImageBitmap>(FLOW_BASE_CACHE_ENTRIES)

    fun obtain(color: Color, widthPx: Int, heightPx: Int, draw: DrawScope.() -> Unit): ImageBitmap {
        val key = flowBaseBitmapCacheKey(color, widthPx, heightPx)
        return cache.obtain(key) {
            val w = widthPx.coerceAtLeast(1)
            val h = heightPx.coerceAtLeast(1)
            val image = ImageBitmap(w, h)
            CanvasDrawScope().draw(
                density = Density(1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = Canvas(image),
                size = Size(w.toFloat(), h.toFloat())
            ) { draw() }
            image
        }
    }
}

// 4.4.2：亚像素门控标量数组长度与槽位顺序：
// [0] baseOffsetX、[1] baseOffsetY、[2] spot0.x、[3] spot0.y、[4] spot0.radius、
// [5] spot1.x、[6] spot1.y、[7] spot1.radius（与 frame() 的运动量一一对应）
internal const val FLOW_MOTION_SCALAR_COUNT = 8

// 4.4.2：亚像素抑制的标量比较（阈值与语义与 4.4.1 的 frame 版逐条一致）：
// base 位移 × 宽/高、光斑中心 × 宽/高、半径 × 长边，任一移动 ≥ minPx 即需重绘。
// before/after 由 FlowBackdropMotion.motionScalars 填充（长度 FLOW_MOTION_SCALAR_COUNT）
internal fun flowMotionScalarsMoveAtLeast(
    before: FloatArray,
    after: FloatArray,
    widthPx: Int,
    heightPx: Int,
    minPx: Float
): Boolean {
    if (widthPx <= 0 || heightPx <= 0) return true
    if (kotlin.math.abs((after[0] - before[0]) * widthPx) >= minPx) return true
    if (kotlin.math.abs((after[1] - before[1]) * heightPx) >= minPx) return true
    val longEdge = maxOf(widthPx, heightPx).toFloat()
    var index = 2
    while (index + 2 < after.size) {
        if (kotlin.math.abs((after[index] - before[index]) * widthPx) >= minPx) return true
        if (kotlin.math.abs((after[index + 1] - before[index + 1]) * heightPx) >= minPx) return true
        if (kotlin.math.abs((after[index + 2] - before[index + 2]) * longEdge) >= minPx) return true
        index += 3
    }
    return false
}

private fun DrawScope.drawFlowBackdrop(
    widthPx: Int,
    heightPx: Int,
    fromColors: List<Color>,
    toColors: List<Color>,
    phaseMs: Long,
    crossfade: Float,
    baseCache: FlowBaseBitmapCache,
    spotBrushCache: LruKeyedCache<Brush>
) {
    val frame = FlowBackdropMotion.frame(phaseMs, crossfade)
    val baseWidth = widthPx * FLOW_BACKDROP_OVERSCAN
    val baseHeight = heightPx * FLOW_BACKDROP_OVERSCAN
    val marginX = (baseWidth - widthPx) / 2f
    val marginY = (baseHeight - heightPx) / 2f
    val left = -marginX + frame.baseOffsetX * widthPx
    val top = -marginY + frame.baseOffsetY * heightPx
    val baseSize = Size(baseWidth, baseHeight)
    val longEdge = maxOf(size.width, size.height)

    fun drawLayer(colors: List<Color>, layerAlpha: Float) {
        if (layerAlpha <= 0.001f || colors.isEmpty()) return
        // 3.5.53：回到 2.9.0 的观感——单色竖向渐变（提亮 0.20/0.06 → 本色 → 压暗 0.44）
        // + 一层斜向提亮薄层 + 两枚白调亮斑；不再混入多色相薄层
        val color = colors[0]
        // 4.4.0：中段过渡拉长、末段铺平（四档改六档、末尾 14% 同色），避免突然的色阶跳变与随位移露出的暗条。
        // 4.4.1：整层（渐变 + 斜向薄层）按色值/尺寸烘成位图缓存，每 tick 只贴一次图
        val cached = baseCache.obtain(
            color = color,
            widthPx = baseWidth.roundToInt().coerceAtLeast(1),
            heightPx = baseHeight.roundToInt().coerceAtLeast(1)
        ) {
            // 4.4.4：末段压暗收一档，配合 scrim 变淡，整体暗层更薄
            val darkTail = lerp(color, Color.Black, 0.24f)
            val gradient = Brush.verticalGradient(
                0f to lerp(color, Color.White, 0.16f),
                0.22f to lerp(color, Color.White, 0.05f),
                0.48f to color,
                0.70f to lerp(color, Color.Black, 0.08f),
                0.86f to darkTail,
                1f to darkTail,
                startY = 0f,
                endY = size.height
            )
            drawRect(brush = gradient, size = size)
            val sheen = Brush.linearGradient(
                colors = listOf(
                    lerp(color, Color.White, 0.24f).copy(alpha = 0.18f),
                    Color.Transparent
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            drawRect(brush = sheen, size = size)
        }
        drawImage(
            image = cached,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(cached.width, cached.height),
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize(cached.width, cached.height),
            alpha = layerAlpha
        )
        val layerA = layerAlpha.coerceIn(0f, 1f)
        for (index in frame.spots.indices) {
            val spot = frame.spots[index]
            val center = Offset(spot.centerX * size.width, spot.centerY * size.height)
            val radius = longEdge * spot.radiusFraction
            // 4.4.4：光斑往白色混的比例收一点（0.32/0.52 → 0.28/0.46），光斑更带色、不发灰
            val spotTint = if (index == 0) {
                lerp(color, Color.White, 0.28f)
            } else {
                lerp(color, Color.White, 0.46f)
            }
            // 4.4.2：径向渐变按（色调, 半径档）缓存、中心固定 (0,0)，绘制前平移画布到光斑中心
            // （Skia 里 shader 跟随画布矩阵，渐变圆心/半径的屏幕结果与逐帧新建时逐位一致）；
            // 层透明度改经 drawCircle 的 alpha 参数调制，键不随淡化进度漂移——交叉淡化期从
            // 每帧 4 个新 Brush+List+Shader 降为 0 个新建
            val radiusPx = flowSpotRadiusBucket(radius)
            val brush = spotBrushCache.obtain(flowSpotBrushCacheKey(spotTint, radiusPx)) {
                Brush.radialGradient(
                    colors = flowSpotGradientStops(spotTint, spot.alpha),
                    center = Offset.Zero,
                    radius = radiusPx.toFloat()
                )
            }
            translate(center.x, center.y) {
                drawCircle(
                    brush = brush,
                    radius = radiusPx.toFloat(),
                    center = Offset.Zero,
                    alpha = layerA
                )
            }
        }
    }

    val progress = crossfade.coerceIn(0f, 1f)
    val blending = flowCrossfadeBlending(fromColors, toColors, progress)
    if (blending) {
        // 旧色层绝不透明底层；新色层整层按 alpha 0→1 覆盖，任何一帧底色都在
        drawLayer(fromColors, 1f)
        drawLayer(toColors, progress)
    } else {
        // 过渡完成或无需过渡时只画单层，避免常态双倍填充
        drawLayer(toColors, 1f)
    }
}

// 4.4.2：双图层交叉淡化是否处于激活期（激活 = 两层都画；完成/静止 = 只画单层，避免常态双倍填充）。
// 纯函数便于单测断言，表达式与 4.4.1 之前 drawFlowBackdrop 内联逻辑逐位一致
internal fun flowCrossfadeBlending(fromColors: List<Color>, toColors: List<Color>, progress: Float): Boolean =
    progress.coerceIn(0f, 1f) < 0.9999f && fromColors != toColors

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
