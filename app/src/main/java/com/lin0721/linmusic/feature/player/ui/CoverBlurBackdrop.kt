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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.ContentScale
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
// 3.5.35 D：字段改为 var——绘制路径通过 FlowFrameBuffer 逐 tick 原地复用同一组实例，
// 不再每 tick 新建 3 个 Spot；frame() 的纯函数语义（新建实例返回）保持不变
internal data class FlowSpotFrame(
    var centerX: Float,
    var centerY: Float,
    var radiusFraction: Float,
    var alpha: Float,
    // 使用的调色板色槽（0 主色 / 1 次色 / 2 互补或第三色），三枚光斑取出不同色相
    var colorSlot: Int,
    // 光斑在自身色槽颜色上的小幅色相呼吸漂移（度），绘制期缓慢摆动
    var hueShiftDeg: Float,
    // 光斑内部渐变核心锐度：越大核心越集中，避免整屏糊成单一色块
    var coreStop: Float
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

// 3.5.35 D：绘制路径的可复用帧缓冲。66ms tick 逐帧把参数原地写入同一组对象（含 3 个
// 可复用 Spot），不再每 tick 新建 Frame + 3 个 Spot + List；frame() 的纯函数语义保持不变。
// Spot 固定 3 枚（colorSlot 0/1/2），与 FlowBackdropMotion 的帧模型一一对应。
internal class FlowFrameBuffer {
    var baseOffsetX: Float = 0f
    var baseOffsetY: Float = 0f
    var crossfade: Float = 0f
    var baseWarmShiftDeg: Float = 0f
    var baseCoolShiftDeg: Float = 0f
    var sheenHueShiftDeg: Float = 0f
    var sheenAlpha: Float = 0f
    val spots: Array<FlowSpotFrame> = Array(3) { FlowSpotFrame(0f, 0f, 0f, 0f, 0, 0f, 0f) }

    fun reset() {
        baseOffsetX = 0f
        baseOffsetY = 0f
        crossfade = 0f
        baseWarmShiftDeg = 0f
        baseCoolShiftDeg = 0f
        sheenHueShiftDeg = 0f
        sheenAlpha = 0f
        spots.forEach { spot ->
            spot.centerX = 0f; spot.centerY = 0f; spot.radiusFraction = 0f
            spot.alpha = 0f; spot.colorSlot = 0; spot.hueShiftDeg = 0f; spot.coreStop = 0f
        }
    }
}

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

    // 三枚光斑的游走范围、半径与透明度上限，便于单测断言「幅度有界、不过曝」
    const val SPOT_MIN = -0.10f
    const val SPOT_MAX = 1.10f
    const val SPOT_RADIUS_MIN = 0.22f
    const val SPOT_RADIUS_MAX = 0.42f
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

    fun frame(phaseMs: Long, crossfade: Float): FlowBackdropFrame {
        val buffer = FlowFrameBuffer()
        fillFrameBuffer(phaseMs, crossfade, buffer)
        return FlowBackdropFrame(
            baseOffsetX = buffer.baseOffsetX,
            baseOffsetY = buffer.baseOffsetY,
            spots = buffer.spots.toList(),
            crossfade = buffer.crossfade,
            baseWarmShiftDeg = buffer.baseWarmShiftDeg,
            baseCoolShiftDeg = buffer.baseCoolShiftDeg,
            sheenHueShiftDeg = buffer.sheenHueShiftDeg,
            sheenAlpha = buffer.sheenAlpha
        )
    }

    // 3.5.35 D：绘制路径专用——把帧参数原地写入可复用缓冲，66ms tick 零分配。
    // 数学与 frame() 完全同源（frame() 即由本函数产出后复制），供单测断言改前改后等价
    internal fun fillFrameBuffer(phaseMs: Long, crossfade: Float, out: FlowFrameBuffer): FlowFrameBuffer {
        val progress = crossfade.coerceIn(0f, 1f)
        val hueDrift = 12f * sineWave(phaseMs, HUE_PERIOD_MS)
        val hueDrift2 = 10f * sineWave(phaseMs + 2_900L, HUE_SECONDARY_PERIOD_MS)
        out.baseOffsetX = BASE_AMPLITUDE_X * sineWave(phaseMs, BASE_PERIOD_X_MS)
        out.baseOffsetY = BASE_AMPLITUDE_Y * sineWave(phaseMs + 2_100L, BASE_PERIOD_Y_MS)
        val spots = out.spots
        // 主色亮斑：从左上游走到右下，色相小幅暖向呼吸
        spots[0].centerX = 0.5f + 0.42f * sineWave(phaseMs + 3_300L, LIGHT_PERIOD_X_MS)
        spots[0].centerY = 0.42f + 0.30f * sineWave(phaseMs, LIGHT_PERIOD_Y_MS)
        spots[0].radiusFraction = 0.40f
        spots[0].alpha = 0.34f
        spots[0].colorSlot = 0
        spots[0].hueShiftDeg = 12f + hueDrift
        spots[0].coreStop = 0.46f
        // 次色亮斑：反向错相、半径略小，使用调色板中与主色差异明显的第二色
        spots[1].centerX = 0.5f - 0.40f * sineWave(phaseMs, LIGHT2_PERIOD_X_MS)
        spots[1].centerY = 0.58f - 0.28f * sineWave(phaseMs + 4_700L, LIGHT2_PERIOD_Y_MS)
        spots[1].radiusFraction = 0.33f
        spots[1].alpha = 0.30f
        spots[1].colorSlot = 1
        spots[1].hueShiftDeg = hueDrift2
        spots[1].coreStop = 0.42f
        // 互补 / 第三色亮斑：更慢的独立周期穿过画面中部，形成第三层可辨认的色彩流动
        spots[2].centerX = 0.46f + 0.34f * sineWave(phaseMs + 5_900L, LIGHT3_PERIOD_X_MS)
        spots[2].centerY = 0.54f - 0.32f * sineWave(phaseMs + 1_700L, LIGHT3_PERIOD_Y_MS)
        spots[2].radiusFraction = 0.25f
        spots[2].alpha = 0.26f
        spots[2].colorSlot = 2
        spots[2].hueShiftDeg = -hueDrift2 * 0.8f + 6f
        spots[2].coreStop = 0.40f
        out.crossfade = progress
        out.baseWarmShiftDeg = 8f + hueDrift * 0.5f
        out.baseCoolShiftDeg = -18f - hueDrift2 * 0.6f
        out.sheenHueShiftDeg = 40f + hueDrift
        out.sheenAlpha = (0.20f + 0.04f * sineWave(phaseMs + 6_200L, HUE_TERTIARY_PERIOD_MS))
            .coerceIn(0.14f, 0.26f)
        return out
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
private const val FLOW_BACKDROP_SCRIM_ALPHA = 0.10f
private const val FLOW_BACKDROP_OVERSCAN = 1.36f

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
    var crossfadeStart by remember { mutableLongStateOf(phaseMs.longValue) }
    var handledTrackKey by remember { mutableStateOf(trackKey) }
    LaunchedEffect(trackKey, targetColors, paletteReady) {
        val currentProgress = if (!motion.enabled) {
            1f
        } else {
            FlowBackdropMotion.crossfadeProgress(crossfadeStart, phaseMs.longValue)
        }
        val trackChanged = trackKey != handledTrackKey
        when {
            trackChanged && !paletteReady -> {
                // 新曲色板还没来：快照当前实际渲染出来的混合色并冻结为静止底层
                val snapshot = snapshotVisibleFlowColors(fromColors, toColors, currentProgress)
                fromColors = snapshot
                toColors = snapshot
                crossfadeStart = phaseMs.longValue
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
                crossfadeStart = phaseMs.longValue
                handledTrackKey = trackKey
            }
            paletteReady -> handledTrackKey = trackKey
        }
    }
    // 暂停/不可见/取色等待就退出循环：相位原地冻结，恢复后从当前相位续跑
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(FlowBackdropMotion.TICK_MS)
            val now = SystemClock.elapsedRealtime()
            val delta = now - last
            last = now
            // 3.5.31：定格门生效期间只推进本地时钟（last 已更新）、不推进相位，
            // 恢复后从定格相位零跳变续跑，不出现「过渡/拖动期间累积 delta 一次性跳走」
            phaseMs.longValue = flowPhaseAdvance(
                hold = advanceGate?.invoke() == true,
                phaseMs = phaseMs.longValue,
                deltaMs = delta
            )
            // 过渡完成后把已完全不透明的新层落成底层，交换帧绘制结果与完成前完全一致
            if (fromColors != toColors &&
                FlowBackdropMotion.crossfadeProgress(crossfadeStart, phaseMs.longValue) >= 1f
            ) {
                fromColors = toColors
                crossfadeStart = phaseMs.longValue
            }
        }
    }

    Box(modifier) {
        // 3.5.35 D：绘制路径对象复用——帧缓冲原地写参 + 按色板复用的渲染器（渐变/薄层/光斑位图）
        val frameBuffer = remember { FlowFrameBuffer() }
        val rendererPool = remember { FlowRendererPool() }
        Canvas(Modifier.matchParentSize()) {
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
                buffer = frameBuffer,
                pool = rendererPool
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
    val base = baseColor.copy(alpha = 1f)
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

// ---------------------------------------------------------------------------
// 3.5.35 A/D：流光层绘制重做
// A（色阶）：渐变之上、光斑之下叠一层静态噪点抖动层（backdropDitherBrush，全进程只生成
//   一次、不逐帧重算），打散 8-bit 量化台阶；底面积渐变保持全分辨率矢量绘制，不降分辨率，
//   既有 BLUR_DOWNSCALE 链路不动。
// A（位图化）：三枚光斑渐变一次性预渲染进 256px ImageBitmap，之后逐帧只做平移/缩放/透明度；
//   光斑色相呼吸按 2° 量化重建位图（峰值约 2 次/秒、亚毫秒级），量化误差 ≤1° 不可分辨。
// D（churn）：帧参数经 FlowFrameBuffer 原地复用；渐变/薄层颜色模型按量化 key 缓存，渐变
//   几何（overscan 位移）在绘制期用 shader 本地矩阵处理；66ms tick 常态零分配，帧率不变。
// 等价性：底图 5 停靠点、薄层 3 停靠点、光斑渐变 3 停靠点与旧内联公式逐位一致（单测断言）；
//   alpha 乘法可交换——薄层停靠点改为相对 alpha（1/0/0.6）、光斑位图烘焙绝对 alpha，
//   层 alpha 在绘制期统一施加，合成结果与旧实现一致。
// ---------------------------------------------------------------------------

// 色相呼吸量化步长：底图/薄层 1°、光斑位图 2°（缓慢漂移的色相量化误差不可分辨）
internal const val FLOW_HUE_QUANTUM_DEG = 1f
internal const val FLOW_SPOT_HUE_QUANTUM_DEG = 2f

// 纯函数：把缓慢漂移的色相角吸附到固定网格，缓存键因此离散化
internal fun quantizeHueShift(deg: Float, stepDeg: Float): Float =
    kotlin.math.round(deg / stepDeg) * stepDeg

// 光斑位图化后的绘制参数（圆界与旧 drawCircle(center, radius) 完全一致）
internal data class FlowSpotPlacement(
    val center: Offset,
    val radius: Float,
    val alpha: Float
) {
    val left: Float get() = center.x - radius
    val top: Float get() = center.y - radius
    val diameter: Float get() = radius * 2f
}

// 纯函数：光斑位图的绘制矩形与层透明度。旧实现 = drawCircle(center=(centerX*w, centerY*h),
// radius=longEdge*radiusFraction)，渐变停靠点 alpha 乘 layerA；现在矩形不变、alpha 在绘制期整层乘
internal fun FlowSpotFrame.placement(
    canvasWidth: Float,
    canvasHeight: Float,
    longEdge: Float,
    layerAlpha: Float
): FlowSpotPlacement = FlowSpotPlacement(
    center = Offset(centerX * canvasWidth, centerY * canvasHeight),
    radius = longEdge * radiusFraction,
    alpha = (alpha * layerAlpha).coerceIn(0f, 1f)
)

// 纯颜色模型：与旧 drawLayer 内联公式逐位一致（提取自旧实现），供单测断言改前改后等价
internal class FlowLayerColorModel(
    // 渐变底 5 停靠点（顶部→底部）
    val baseStops: List<Color>,
    // 斜向薄层 3 停靠点的相对 alpha（1 / 0 / 0.6）；绝对 alpha = 相对值 × sheenAlpha × layerAlpha，
    // 与旧实现「停靠点烘焙 sheenAlpha、再乘层 alpha」逐像素合成结果一致（alpha 乘法可交换）
    val sheenStops: List<Color>,
    // 每枚光斑的渐变停靠点颜色：core（向白混 10%）、mid（spotColor 本体）
    val spotCores: List<Color>,
    val spotMids: List<Color>
)

internal fun flowLayerColorModel(
    colors: List<Color>,
    warmShiftDeg: Float,
    coolShiftDeg: Float,
    sheenHueShiftDeg: Float,
    spotHueShiftDeg: List<Float>
): FlowLayerColorModel {
    val primary = colors[0].vivid(1.45f)
    val secondary = colors.getOrElse(1) { primary }.vivid(1.55f)
    val third = colors.getOrElse(2) { primary.hueShift(140f) }.vivid(1.55f)
    // 渐变底直接混入调色板的次色/互补色，不再只对单一色做明暗变化
    val warm = lerp(primary, secondary, 0.42f)
        .hueShift(warmShiftDeg).lighten(0.12f)
    val cool = lerp(primary, third, 0.48f)
        .hueShift(coolShiftDeg).darken(0.14f)
    val deep = cool.darken(0.46f)
    val baseStops = listOf(
        warm,
        lerp(warm, primary, 0.55f),
        primary,
        lerp(primary, cool, 0.72f),
        deep
    )
    // 斜向色相薄层：次色/第三色交错，形成可辨认的多色带层次而非一片单色
    val sheenTint = lerp(primary, secondary, 0.65f).hueShift(sheenHueShiftDeg)
    val sheenEnd = lerp(primary, third, 0.70f).hueShift(-sheenHueShiftDeg)
    val sheenStops = listOf(
        sheenTint.lighten(0.10f).copy(alpha = 1f),
        Color.Transparent,
        sheenEnd.copy(alpha = 0.60f)
    )
    val spotCores = ArrayList<Color>(3)
    val spotMids = ArrayList<Color>(3)
    for (index in 0..2) {
        val slotColor = colors.getOrElse(index) { colors[0] }
        // 每枚光斑直接使用不同色槽的调色板颜色并提饱和，色相彼此拉开
        val spotColor = slotColor.vivid(1.70f).hueShift(spotHueShiftDeg.getOrElse(index) { 0f })
        spotCores += lerp(spotColor, Color.White, 0.10f)
        spotMids += spotColor
    }
    return FlowLayerColorModel(baseStops, sheenStops, spotCores, spotMids)
}

// 光斑位图边长（渐变半径 = 边长一半）；位图与屏幕分辨率无关，绘制期缩放
private const val FLOW_SPOT_BITMAP_PX = 256

// 每套调色板色一个渲染器：颜色模型/原生渐变/光斑位图按量化 key 缓存，几何绘制期处理，
// 66ms tick 常态零分配。纯缓存部分（modelFor）可在 JVM 单测中直接断言。
internal class FlowLayerRenderer(private val colors: List<Color>) {

    // (warmQ, coolQ, sheenQ, spotQ0, spotQ1, spotQ2) → 颜色模型，LRU 上限 16
    private val modelCache = object : LinkedHashMap<Long, FlowLayerColorModel>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, FlowLayerColorModel>): Boolean = size > 16
    }
    // 颜色模型 → 原生绘制件（底图 + 薄层共用一个 Paint，绘制期切换 shader/alpha）
    private val paintCache = HashMap<FlowLayerColorModel, FlowLayerPaints>(8)
    // (spotIndex, spotHueQ) → 预渲染位图，LRU 上限 24
    private val spotBitmapCache = object : LinkedHashMap<Long, ImageBitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ImageBitmap>): Boolean = size > 24
    }
    private val matrix = android.graphics.Matrix()
    private val rect = android.graphics.RectF()
    private val spotPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)

    // 每个颜色模型一份原生绘制件；底图/薄层渐变按 overscan 尺寸懒建，尺寸变化才重建
    private class FlowLayerPaints(val model: FlowLayerColorModel) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        var baseShader: android.graphics.LinearGradient? = null
        var sheenShader: android.graphics.LinearGradient? = null
        var builtWidth: Int = 0
        var builtHeight: Int = 0
    }

    // 量化 key 打包：每分量 +512 后占 10bit，共 6 分量 60bit，逐 tick 打包零字符串分配
    private fun packKey(v0: Float, v1: Float, v2: Float, v3: Float, v4: Float, v5: Float): Long {
        fun pack(v: Float, shift: Int): Long = ((v.roundToInt() + 512).coerceIn(0, 1023)).toLong() shl shift
        return pack(v0, 50) or pack(v1, 40) or pack(v2, 30) or pack(v3, 20) or pack(v4, 10) or pack(v5, 0)
    }

    fun modelFor(buffer: FlowFrameBuffer): FlowLayerColorModel {
        val warmQ = quantizeHueShift(buffer.baseWarmShiftDeg, FLOW_HUE_QUANTUM_DEG)
        val coolQ = quantizeHueShift(buffer.baseCoolShiftDeg, FLOW_HUE_QUANTUM_DEG)
        val sheenQ = quantizeHueShift(buffer.sheenHueShiftDeg, FLOW_HUE_QUANTUM_DEG)
        val spotQ0 = quantizeHueShift(buffer.spots[0].hueShiftDeg, FLOW_SPOT_HUE_QUANTUM_DEG)
        val spotQ1 = quantizeHueShift(buffer.spots[1].hueShiftDeg, FLOW_SPOT_HUE_QUANTUM_DEG)
        val spotQ2 = quantizeHueShift(buffer.spots[2].hueShiftDeg, FLOW_SPOT_HUE_QUANTUM_DEG)
        val key = packKey(warmQ, coolQ, sheenQ, spotQ0, spotQ1, spotQ2)
        return modelCache.getOrPut(key) {
            flowLayerColorModel(
                colors = colors,
                warmShiftDeg = warmQ,
                coolShiftDeg = coolQ,
                sheenHueShiftDeg = sheenQ,
                spotHueShiftDeg = listOf(spotQ0, spotQ1, spotQ2)
            )
        }
    }

    private fun spotBitmapFor(index: Int, spot: FlowSpotFrame, model: FlowLayerColorModel): ImageBitmap {
        val hueQ = quantizeHueShift(spot.hueShiftDeg, FLOW_SPOT_HUE_QUANTUM_DEG)
        val key = ((index.toLong() and 0x3L) shl 58) or ((hueQ.roundToInt() + 512).coerceIn(0, 1023)).toLong()
        return spotBitmapCache.getOrPut(key) {
            renderSpotBitmap(
                core = model.spotCores[index],
                mid = model.spotMids[index],
                coreStop = spot.coreStop,
                baseAlpha = spot.alpha
            )
        }
    }

    // 一次性预渲染光斑渐变（core@baseAlpha → coreStop@baseAlpha*0.64 → 边缘透明），
    // 与旧 Brush.radialGradient(0f to core…, coreStop to mid…, 1f to transparent) 的停靠点一致
    private fun renderSpotBitmap(core: Color, mid: Color, coreStop: Float, baseAlpha: Float): ImageBitmap {
        val size = FLOW_SPOT_BITMAP_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.RadialGradient(
            size / 2f, size / 2f, size / 2f,
            intArrayOf(
                core.copy(alpha = baseAlpha).toArgb(),
                mid.copy(alpha = baseAlpha * 0.64f).toArgb(),
                Color.Transparent.toArgb()
            ),
            floatArrayOf(0f, coreStop, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return bitmap.asImageBitmap()
    }

    fun drawLayer(
        scope: DrawScope,
        buffer: FlowFrameBuffer,
        layerAlpha: Float,
        left: Float,
        top: Float,
        baseWidth: Float,
        baseHeight: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        longEdge: Float
    ) {
        if (layerAlpha <= 0.001f) return
        val model = modelFor(buffer)
        val paints = paintCache.getOrPut(model) { FlowLayerPaints(model) }
        val widthQ = baseWidth.roundToInt()
        val heightQ = baseHeight.roundToInt()
        if (paints.builtWidth != widthQ || paints.builtHeight != heightQ) {
            val baseColors = IntArray(5) { model.baseStops[it].toArgb() }
            paints.baseShader = android.graphics.LinearGradient(
                0f, 0f, 0f, heightQ.toFloat(),
                baseColors, null, android.graphics.Shader.TileMode.CLAMP
            )
            val sheenColors = IntArray(3) { model.sheenStops[it].toArgb() }
            paints.sheenShader = android.graphics.LinearGradient(
                0f, 0f, widthQ.toFloat(), heightQ.toFloat(),
                sheenColors, floatArrayOf(0f, 0.45f, 1f), android.graphics.Shader.TileMode.CLAMP
            )
            paints.builtWidth = widthQ
            paints.builtHeight = heightQ
        }
        val paint = paints.paint
        scope.drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            // 渐变底：shader 以 (0,0)→(0,baseHeight) 固定几何构建，绘制期平移到 (left, top)，
            // 与旧 Brush.verticalGradient(startY=top, endY=top+baseHeight) 的渐变几何一致
            val layerMatrix = matrix
            layerMatrix.reset()
            layerMatrix.postTranslate(left, top)
            paint.shader = paints.baseShader
            paints.baseShader?.setLocalMatrix(layerMatrix)
            paint.alpha = (layerAlpha * 255f).roundToInt().coerceIn(0, 255)
            nativeCanvas.drawRect(left, top, left + baseWidth, top + baseHeight, paint)
            // 斜向薄层：shader 以 (0,0)→(baseWidth,baseHeight) 构建，平移后与旧
            // linearGradient(start=(left,top), end=(left+baseWidth, top+baseHeight)) 几何一致
            paint.shader = paints.sheenShader
            paints.sheenShader?.setLocalMatrix(layerMatrix)
            paint.alpha = (buffer.sheenAlpha * layerAlpha * 255f).roundToInt().coerceIn(0, 255)
            nativeCanvas.drawRect(left, top, left + baseWidth, top + baseHeight, paint)
        }
        // 3.5.35 A：抖动噪点层——画在渐变（底图 + 薄层）之上、光斑之下；随层 alpha 淡入淡出。
        // ImageShader 噪点 tile 的坐标锚定画布原点，overscan 位移时图案静止不爬动
        scope.drawRect(
            brush = backdropDitherBrush,
            topLeft = Offset(left, top),
            size = Size(baseWidth, baseHeight),
            alpha = layerAlpha
        )
        scope.drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            // 三枚光斑：位图已预渲染，逐帧只做平移/缩放/透明度（圆界与旧 drawCircle 一致）
            for (index in 0..2) {
                val spot = buffer.spots[index]
                val placement = spot.placement(canvasWidth, canvasHeight, longEdge, layerAlpha)
                val bitmap = spotBitmapFor(index, spot, model)
                spotPaint.alpha = (placement.alpha * 255f).roundToInt().coerceIn(0, 255)
                rect.set(placement.left, placement.top, placement.left + placement.diameter, placement.top + placement.diameter)
                nativeCanvas.drawBitmap(bitmap.asAndroidBitmap(), null, rect, spotPaint)
            }
        }
    }
}

// 渲染器池：按调色板色集复用（交叉淡入的 from/to 各一），上限 3 套，超出淘汰最久未用
internal class FlowRendererPool {
    private val renderers = object : LinkedHashMap<List<Color>, FlowLayerRenderer>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<Color>, FlowLayerRenderer>): Boolean = size > 3
    }

    fun rendererFor(colors: List<Color>): FlowLayerRenderer =
        renderers.getOrPut(colors) { FlowLayerRenderer(colors) }
}

// 渐变底 + 三枚径向光斑：交叉淡入采用「双图层 + alpha 叠加」：底层 fromColors 始终 alpha=1
// 不透明铺满，上层 toColors 整层（底图 + 薄层 + 三枚光斑）按 crossfade 作为层 alpha 从 0
// 叠加到 1，不做单层颜色插值重绘。3.5.35 起全部对象经 FlowFrameBuffer/FlowLayerRenderer 复用。
private fun DrawScope.drawFlowBackdrop(
    widthPx: Int,
    heightPx: Int,
    fromColors: List<Color>,
    toColors: List<Color>,
    phaseMs: Long,
    crossfade: Float,
    buffer: FlowFrameBuffer,
    pool: FlowRendererPool
) {
    FlowBackdropMotion.fillFrameBuffer(phaseMs, crossfade, buffer)
    val baseWidth = widthPx * FLOW_BACKDROP_OVERSCAN
    val baseHeight = heightPx * FLOW_BACKDROP_OVERSCAN
    val marginX = (baseWidth - widthPx) / 2f
    val marginY = (baseHeight - heightPx) / 2f
    val left = -marginX + buffer.baseOffsetX * widthPx
    val top = -marginY + buffer.baseOffsetY * heightPx
    val longEdge = maxOf(size.width, size.height)

    fun drawLayer(colors: List<Color>, layerAlpha: Float) {
        if (layerAlpha <= 0.001f || colors.isEmpty()) return
        pool.rendererFor(colors).drawLayer(
            scope = this,
            buffer = buffer,
            layerAlpha = layerAlpha.coerceIn(0f, 1f),
            left = left,
            top = top,
            baseWidth = baseWidth,
            baseHeight = baseHeight,
            canvasWidth = size.width,
            canvasHeight = size.height,
            longEdge = longEdge
        )
    }

    val progress = crossfade.coerceIn(0f, 1f)
    val blending = progress < 0.9999f && fromColors != toColors
    if (blending) {
        // 旧色层绝不透明底层；新色层整层按 alpha 0→1 覆盖，任何一帧底色都在
        drawLayer(fromColors, 1f)
        drawLayer(toColors, progress)
    } else {
        // 过渡完成或无需过渡时只画单层，避免常态双倍填充
        drawLayer(toColors, 1f)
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
