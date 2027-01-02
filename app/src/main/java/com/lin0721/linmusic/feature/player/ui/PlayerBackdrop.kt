package com.lin0721.linmusic.feature.player.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import com.lin0721.linmusic.core.plugin.LocalPlayerLayouts
import com.lin0721.linmusic.core.plugin.PlayerLayoutArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.skin.CoverGroup
import com.lin0721.linmusic.core.ui.skin.isCoverBackdrop
import com.lin0721.linmusic.core.ui.theme.coverHeaderTint
import com.lin0721.linmusic.core.ui.theme.darken
import com.lin0721.linmusic.core.ui.theme.playerBackdrop
import com.lin0721.linmusic.core.ui.theme.rememberImmersiveColors
import com.lin0721.linmusic.core.ui.theme.smoothVerticalGradient
import com.lin0721.linmusic.core.ui.theme.themedCoverBase
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

enum class BackdropMode { Collapsed, Immersive }

// 用原生 Modifier.blur 软化光斑（仅沉浸式光斑游走需要模糊漫反射）
private val BACKDROP_BLUR_RADIUS = 60.dp

// 3.5.33 改动 1：沉浸模糊层半分辨率链路（与 CoverBlurBackdrop 3.5.31 六项之 2 同构）。
// 内容 Box 只占容器 1/2 尺寸（居中）、模糊半径等比减半、外层放大 2 倍——模糊在半尺寸
// 图层上执行后放大回屏，r/2 × 放大 2 = r，视觉半径与 3.5.32 完全一致；模糊像素量与
// GPU 带宽降为 1/4（1920×720 下约 220MB/s → 约 55MB/s）。内容是纯色 + 软径向渐变，
// 半分辨率降采样不可分辨；绘制坐标按自身尺寸取比例，中心对齐 + 2 倍缩放后逐点映射
// 回满屏坐标，光斑位置/半径的屏幕结果不变。
private const val IMMERSIVE_BLUR_DOWNSCALE = 2

// Collapsed 渐隐终点固定，动态改 endY 会让 8-bit 色带边缘每帧爬动
private const val COLLAPSED_GRADIENT_END_DP = 1100f
private const val COLLAPSED_GRADIENT_STEPS = 64
private const val COLLAPSED_FADE_END_FRACTION = 0.8f

// 4.4.2：浅色播放页渐隐进度量化档数（1/64）。渐变按档位缓存复用：进度读取下移到绘制期后，
// 每次档位变化才建一条 65 段渐变；档内色差 ≤ 半档（≤ 2/255 每通道），观感与逐帧精确插值不可分辨
internal const val COLLAPSED_LIGHT_FADE_STEPS = 64
// 渐变缓存容量：0..64 共 65 档全覆盖
private const val COLLAPSED_GRADIENT_CACHE_ENTRIES = COLLAPSED_LIGHT_FADE_STEPS + 1

// 4.4.2：渐隐进度量化到 1/64 档（四舍五入，档内偏差 ≤ 半档；0/1 两端严格取端点色）
internal fun quantizedLightFadeFraction(fraction: Float): Float =
    ((fraction.coerceIn(0f, 1f) * COLLAPSED_LIGHT_FADE_STEPS).roundToInt() / COLLAPSED_LIGHT_FADE_STEPS.toFloat())
        .coerceIn(0f, 1f)

// 4.4.2：浅色播放页铺底色。进度 0 = 同色相浅调头部色，1 = 封面主色，中间按量化档位插值。
// 端点色由调用方在组合期解析；本函数纯计算，便于单测断言与逐帧精确插值的通道偏差上界
internal fun collapsedLightFadeFillColor(headerTint: Color, base: Color, fraction: Float): Color {
    val t = quantizedLightFadeFraction(fraction)
    return when {
        t <= 0f -> headerTint
        t >= 1f -> base
        else -> lerp(headerTint, base, t)
    }
}

// 抖动噪声：白色随机 alpha 平铺，叠在渐变上打散相邻色阶的边界；强度恒定，仅在渐隐终点处蒙版淡出
private const val NOISE_TILE_PX = 128
private const val NOISE_MAX_ALPHA = 4
private const val NOISE_MASK_SOLID_FRACTION = 0.9f
private const val NOISE_SEED = 20261005

// 光斑游走周期十几秒、位移很小，约 10fps 推进肉眼无差别，避免整块模糊层满帧重绘
private const val MESH_TICK_MS = 100L

// 4.5.0 性能项：光斑径向渐变按（色调, 半径档）缓存复用，绘制期不再逐 tick 新建 Brush/Shader。
// 半径按 12px 一档量化：径向渐变的软边带横跨整个半径（数百 px）且出口有 60dp 视觉模糊，
// 12px 的半径台阶不可分辨（与流光层 FLUID 同一档化口径）；游走/呼吸中每 tick 的半径几乎都命中缓存
internal const val MESH_RADIUS_BUCKET_PX = 12f
// 缓存容量：一套色调 × 呼吸全程的半径档（0.42..0.78×minDimension 约 10–30 档）+ 淡化期旧色若干
internal const val MESH_BLOB_BRUSH_CACHE_ENTRIES = 64

// 光斑渐变缓存键：色调打包值 + 像素半径档
internal fun meshBlobBrushCacheKey(blob: Color, radiusBucket: Int): String = "${blob.value}:$radiusBucket"

private fun createNoiseBrush(): ShaderBrush {
    val random = Random(NOISE_SEED)
    val pixels = IntArray(NOISE_TILE_PX * NOISE_TILE_PX) {
        (random.nextInt(NOISE_MAX_ALPHA + 1) shl 24) or 0x00FFFFFF
    }
    val bitmap = Bitmap.createBitmap(pixels, NOISE_TILE_PX, NOISE_TILE_PX, Bitmap.Config.ARGB_8888)
    return ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// 单一色相的模糊光斑：深色底 + lighten/darken 变体，Immersive 背景与歌词预览卡共用
// fill 必须是明显压暗过的变体，不能直接传未处理的 base——base 现在取自 Vibrant
// lightBlob 为 null 时只画 darkBlob 这一枚
// darkAlpha：亮度呼吸（1f = 原亮度），经 drawCircle alpha 调制，等价于整枚光斑 copy(alpha×)，
// 不进 Brush 缓存键，呼吸不重建渐变
// brushCache：组合期 remember 的（色调, 半径档）Brush 缓存；传入即走零分配路径
//（渐变以 (0,0) 为圆心构建一次，绘制期只 translate 到光斑中心）；缺省 null 保持旧路径
internal fun DrawScope.drawSingleHueMesh(
    fill: Color,
    lightBlob: Color? = null,
    lightCenter: Offset = Offset.Zero,
    lightRadius: Float = 0f,
    darkBlob: Color,
    darkCenter: Offset,
    darkRadius: Float,
    darkAlpha: Float = 1f,
    brushCache: LruKeyedCache<Brush>? = null
) {
    drawRect(color = fill)
    if (brushCache == null) {
        if (lightBlob != null) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(lightBlob.copy(alpha = 0.5f), Color.Transparent),
                    center = lightCenter,
                    radius = lightRadius
                ),
                center = lightCenter,
                radius = lightRadius
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(darkBlob.copy(alpha = 0.6f), Color.Transparent),
                center = darkCenter,
                radius = darkRadius
            ),
            center = darkCenter,
            radius = darkRadius,
            alpha = darkAlpha
        )
        return
    }
    if (lightBlob != null) {
        val lightBucket = (lightRadius / MESH_RADIUS_BUCKET_PX).roundToInt().coerceAtLeast(1)
        val lightDrawRadius = lightBucket * MESH_RADIUS_BUCKET_PX
        val lightBrush = brushCache.obtain(meshBlobBrushCacheKey(lightBlob, lightBucket)) {
            Brush.radialGradient(
                colors = listOf(lightBlob.copy(alpha = 0.5f), Color.Transparent),
                center = Offset.Zero,
                radius = lightDrawRadius
            )
        }
        translate(lightCenter.x, lightCenter.y) {
            drawCircle(brush = lightBrush, radius = lightDrawRadius, center = Offset.Zero)
        }
    }
    val darkBucket = (darkRadius / MESH_RADIUS_BUCKET_PX).roundToInt().coerceAtLeast(1)
    val darkDrawRadius = darkBucket * MESH_RADIUS_BUCKET_PX
    val darkBrush = brushCache.obtain(meshBlobBrushCacheKey(darkBlob, darkBucket)) {
        Brush.radialGradient(
            colors = listOf(darkBlob.copy(alpha = 0.6f), Color.Transparent),
            center = Offset.Zero,
            radius = darkDrawRadius
        )
    }
    translate(darkCenter.x, darkCenter.y) {
        drawCircle(brush = darkBrush, radius = darkDrawRadius, center = Offset.Zero, alpha = darkAlpha)
    }
}

// 光斑游走相位（毫秒）：仅 animate 为真时推进，停下即定格；只应在绘制阶段读取，避免触发重组
@Composable
internal fun rememberMeshPhaseMs(animate: Boolean): LongState {
    val phaseMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        // 帧时钟在页面不可见时挂起，后台不会空转；回到前台的首个间隔封顶，避免光斑跳位
        var last = withFrameMillis { it }
        while (true) {
            delay(MESH_TICK_MS)
            val now = withFrameMillis { it }
            phaseMs.longValue += (now - last).coerceIn(0L, MESH_TICK_MS * 2)
            last = now
        }
    }
    return phaseMs
}

// 往返线性插值：periodMs 为单程时长，与 infiniteRepeatable(tween(periodMs), Reverse) 等效
internal fun meshPingPong(phaseMs: Long, periodMs: Long, from: Float, to: Float): Float {
    val t = (phaseMs % (periodMs * 2)).toFloat() / periodMs
    val fraction = if (t <= 1f) t else 2f - t
    return from + (to - from) * fraction
}

// 全屏播放器背景：Collapsed（Hero）单色平滑渐隐，Immersive（歌词全屏）单色相双光斑游走
// 背景绘制和 content 拆成两个子 Box：仅 Immersive 模糊背景层，content 保持清晰
@Composable
fun PlayerBackdrop(
    base: Color,
    mode: BackdropMode,
    modifier: Modifier = Modifier,
    // 仅 Immersive 生效：为假时光斑定格
    animateMesh: Boolean = false,
    translationYProvider: () -> Float = { 0f },
    // 浅色主题渐变沉浸时由外部进度驱动铺底色从浅调过渡到原色，避免切色跳变
    lightToDarkFractionProvider: (() -> Float)? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val backgroundLayout = LocalPlayerLayouts.current[PlayerLayoutArea.ANDROID_LYRICS]
    val canvasScript = backgroundLayout?.canvasScript
    if (mode == BackdropMode.Immersive && backgroundLayout != null && backgroundLayout.hasCustomBackdrop) {
        val coverBackdrop = backgroundLayout.frame.backdrop
        Box(modifier) {
            if (coverBackdrop != null) {
                CoverBlurBackdrop(LocalPluginCanvasInfo.current?.coverUrl.orEmpty(), coverBackdrop, animateMesh, Modifier.matchParentSize())
            }
            if (canvasScript != null) {
                PluginCanvasBackdrop(
                    canvasScript, base, animateMesh, Modifier.matchParentSize(), backgroundLayout.frame.canvasColors,
                    extended = backgroundLayout.extendedApi,
                    wantsCover = backgroundLayout.frame.canvasCover,
                    transparent = coverBackdrop != null
                )
            }
            content()
        }
        return
    }
    // 透出皮肤背景图时由外层整页画背景，这里只在歌词全屏层补画一次
    if (isCoverBackdrop(CoverGroup.PLAYER)) {
        Box(modifier.then(if (mode == BackdropMode.Immersive) Modifier.playerBackdrop(Color.Transparent) else Modifier), content = content)
        return
    }
    when (mode) {
        BackdropMode.Collapsed -> {
            val density = LocalDensity.current
            val gradientEndY = with(density) { COLLAPSED_GRADIENT_END_DP.dp.toPx() }

            // base 本身已偏深且明度有上限，深色下直接铺底；浅色下取同色相浅调，两者都渐隐到页面底。
            // 4.4.2：浅色渐隐进度（dynamicCoverProgress 逐帧驱动）不再在组合期读取——旧实现每帧
            // 重组本分支并重建一次 65 段渐变；现在端点色仍在组合期解析（themedCoverBase/coverHeaderTint
            // 是组合期取色），进度下移到绘制期读取，按 1/64 量化档位取缓存渐变，滚动/过渡期
            // 不再逐帧重组、不再逐帧建 Brush
            val progressProvider = lightToDarkFractionProvider
            // 端点色在组合期解析；进度读取留在绘制期的 lambda 里
            val fillResolver: () -> Color
            if (progressProvider == null) {
                val staticFill = themedCoverBase(base)
                fillResolver = { staticFill }
            } else {
                val headerTint = coverHeaderTint(base)
                fillResolver = { collapsedLightFadeFillColor(headerTint, base, progressProvider()) }
            }
            val endColor = Color.Transparent
            // 4.4.2：渐变按量化档位缓存复用（endY 随密度变化时整体重建）
            val gradientBrushCache = remember(gradientEndY) {
                LruKeyedCache<Brush>(COLLAPSED_GRADIENT_CACHE_ENTRIES)
            }
            // 开启抖动打散 8-bit 色阶，消除大面积暗色渐变的条纹
            val ditherPaint = remember { Paint().apply { asFrameworkPaint().isDither = true } }
            val noiseBrush = remember { createNoiseBrush() }
            val noiseMaskBrush = remember(gradientEndY) {
                Brush.verticalGradient(
                    0f to Color.Black,
                    NOISE_MASK_SOLID_FRACTION to Color.Black,
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = gradientEndY * COLLAPSED_FADE_END_FRACTION
                )
            }

            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(1200.dp)
                    .graphicsLayer { translationY = translationYProvider() }
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        // 独立离屏层，渐变与噪声的合成结果缓存，不逐帧重绘
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawBehind {
                            // 4.4.2：进度只在绘制期读取——动画逐帧只触发本层重绘，不触发重组
                            val fillColor = fillResolver()
                            val gradientBrush = gradientBrushCache.obtain("${fillColor.value}") {
                                Brush.smoothVerticalGradient(
                                    from = fillColor,
                                    to = endColor,
                                    startY = 0f,
                                    endY = gradientEndY,
                                    fadeEndFraction = COLLAPSED_FADE_END_FRACTION,
                                    steps = COLLAPSED_GRADIENT_STEPS
                                )
                            }
                            drawIntoCanvas { canvas ->
                                gradientBrush.applyTo(size, ditherPaint, 1f)
                                canvas.drawRect(0f, 0f, size.width, size.height, ditherPaint)
                            }
                            drawIntoCanvas { canvas ->
                                canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
                                drawRect(brush = noiseBrush)
                                drawRect(brush = noiseMaskBrush, blendMode = BlendMode.DstIn)
                                canvas.restore()
                            }
                        }
                )
                content()
            }
        }

        BackdropMode.Immersive -> {
            val meshPhaseMs = rememberMeshPhaseMs(animateMesh)
            val immersive = rememberImmersiveColors(base)
            val fillColor = immersive.fill
            val darkBlob = immersive.blob
            // 4.5.0：光斑呼吸幅度加大（周期不变：半径/亮度共用 12s，中心游走仍 20s/16s）——
            // 半径呼吸 0.42..0.78×minDimension（原 0.50..0.70，幅度 0.20 → 0.36，约 ×1.8）；
            // 新增同步的亮度呼吸 alpha 0.42..0.75（原恒定 0.6，即从无亮度呼吸到 ±0.165 摆动）。
            // meshPingPong 位置连续无跳变，渐变软边 + 出口模糊保证呼吸边缘不出现硬边
            val blobBrushCache = remember { LruKeyedCache<Brush>(MESH_BLOB_BRUSH_CACHE_ENTRIES) }

            Box(modifier = modifier) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        // 外层放大 2 倍：半尺寸模糊结果放大回满屏，视觉半径不变
                        .graphicsLayer {
                            scaleX = IMMERSIVE_BLUR_DOWNSCALE.toFloat()
                            scaleY = IMMERSIVE_BLUR_DOWNSCALE.toFloat()
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxSize(1f / IMMERSIVE_BLUR_DOWNSCALE)
                            .blur(BACKDROP_BLUR_RADIUS / IMMERSIVE_BLUR_DOWNSCALE)
                            .drawBehind {
                                val baseSize = size.minDimension
                                val phaseMs = meshPhaseMs.longValue
                                val darkCenterX = meshPingPong(phaseMs, 20000L, 1.0f, 1.4f)
                                val darkCenterY = meshPingPong(phaseMs, 16000L, 1.0f, 1.5f)
                                val darkRadiusScale = meshPingPong(phaseMs, 12000L, 0.42f, 0.78f)
                                val darkAlpha = meshPingPong(phaseMs, 12000L, 0.42f, 0.75f)
                                drawSingleHueMesh(
                                    fill = fillColor,
                                    darkBlob = darkBlob,
                                    darkCenter = Offset(size.width * darkCenterX, size.height * darkCenterY),
                                    darkRadius = baseSize * darkRadiusScale,
                                    darkAlpha = darkAlpha,
                                    brushCache = blobBrushCache
                                )
                            }
                    )
                }
                content()
            }
        }
    }
}
