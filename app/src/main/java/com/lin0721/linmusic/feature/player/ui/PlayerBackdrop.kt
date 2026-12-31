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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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

// 抖动噪声：白色随机 alpha 平铺，叠在渐变上打散相邻色阶的边界；强度恒定，仅在渐隐终点处蒙版淡出
private const val NOISE_TILE_PX = 128
private const val NOISE_MAX_ALPHA = 4
private const val NOISE_MASK_SOLID_FRACTION = 0.9f
private const val NOISE_SEED = 20261005

// ---------------------------------------------------------------------------
// 3.5.35 A：静态抖动噪点（8-bit 色阶修复）
// 大面积平滑渐变在 8-bit 色深下会出现量化台阶（暗部最明显）；在其上叠加一层极低强度的
// 随机噪点即可打散相邻色阶的边界。噪点 tile 只在首次访问时生成一次并缓存（by lazy），
// 不逐帧重算；粒度 2px（2–4px 区间），单像素 alpha 0..10（上限 10/255 ≈ 3.9%、均匀分布
// 均值 ≈ 2%，即 2–4% 强度区间）。Immersive 光斑层与本文件外部的流光层共用同一张噪点图。
// ---------------------------------------------------------------------------
// 3.5.36：2px 粒度 + alpha≤10（均值约 2%）在车上会被直接看成颗粒。收到 1px 粒度、
// alpha≤4（均值约 0.8%），只够打散台阶、看不出噪点本身。
private const val DITHER_TILE_PX = 128
private const val DITHER_GRAIN_PX = 1
private const val DITHER_MAX_ALPHA = 4
private const val DITHER_SEED = 20261231

// 纯函数：生成噪点像素（白噪 alpha，颜色恒白），便于单测断言强度/粒度/确定性
internal fun ditherNoisePixels(tilePx: Int, grainPx: Int, maxAlpha: Int, seed: Int): IntArray {
    val random = Random(seed)
    val cells = tilePx / grainPx
    val cellAlphas = IntArray(cells * cells) { random.nextInt(maxAlpha + 1) }
    return IntArray(tilePx * tilePx) { index ->
        val x = index % tilePx
        val y = index / tilePx
        val alpha = cellAlphas[y / grainPx * cells + x / grainPx]
        (alpha shl 24) or 0x00FFFFFF
    }
}

// 全进程单份噪点画刷
internal val backdropDitherBrush: ShaderBrush by lazy {
    val pixels = ditherNoisePixels(DITHER_TILE_PX, DITHER_GRAIN_PX, DITHER_MAX_ALPHA, DITHER_SEED)
    val bitmap = Bitmap.createBitmap(pixels, DITHER_TILE_PX, DITHER_TILE_PX, Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// ---------------------------------------------------------------------------
// 3.5.35 C：沉浸光斑每 tick 渐变分配清理
// 旧实现每次 100ms tick 在 drawBehind 里新建 2 个 Brush.radialGradient + listOf + 原生
// Shader。现在渐变（颜色与停靠点）只在颜色变化（切歌）时构建并按 argb 键缓存复用；光斑
// 中心/半径的逐 tick 变化改到绘制期用 shader 本地矩阵处理：单位圆（圆心原点、半径 1）经
// scale(radius) + translate(center) 映射到目标圆，渐变圆与旧 Brush.radialGradient(colors,
// center, radius) 逐位一致（颜色、停靠点、几何均不变），逐 tick 零分配。
// ---------------------------------------------------------------------------
internal const val LIGHT_BLOB_INTENSITY = 0.5f
internal const val DARK_BLOB_INTENSITY = 0.6f

// 纯函数：光斑渐变的起始颜色（与旧实现 blob.copy(alpha = intensity) 一致），供单测断言颜色不变
internal fun blobGradientArgb(blob: Color, intensity: Float): Int = blob.copy(alpha = intensity).toArgb()

// 纯函数：中心/半径 → 本地矩阵参数（先等比缩放 radius，再平移到 center），供单测断言几何不变
internal fun blobMatrixValues(centerX: Float, centerY: Float, radius: Float): FloatArray =
    floatArrayOf(radius, radius, centerX, centerY)

internal class HueMeshPaintCache {
    private val paints = HashMap<Int, android.graphics.Paint>()
    private val matrix = android.graphics.Matrix()
    private val transparentArgb = Color.Transparent.toArgb()

    // 按 argb（含烘焙 alpha）复用同一 Paint/RadialGradient：颜色不变时零分配
    fun paintFor(argb: Int): android.graphics.Paint = paints.getOrPut(argb) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                0f, 0f, 1f,
                intArrayOf(argb, transparentArgb),
                floatArrayOf(0f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        }
    }

    fun applyBlobTransform(paint: android.graphics.Paint, centerX: Float, centerY: Float, radius: Float) {
        val values = blobMatrixValues(centerX, centerY, radius)
        matrix.reset()
        matrix.postScale(values[0], values[1])
        matrix.postTranslate(values[2], values[3])
        paint.shader.setLocalMatrix(matrix)
    }
}

// 光斑游走周期十几秒、位移很小，约 10fps 推进肉眼无差别，避免整块模糊层满帧重绘
private const val MESH_TICK_MS = 100L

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
// 3.5.35 C：cache 按颜色缓存渐变 Paint，中心/半径在绘制期经本地矩阵设置
internal fun DrawScope.drawSingleHueMesh(
    cache: HueMeshPaintCache,
    fill: Color,
    lightBlob: Color? = null,
    lightCenter: Offset = Offset.Zero,
    lightRadius: Float = 0f,
    darkBlob: Color,
    darkCenter: Offset,
    darkRadius: Float
) {
    drawRect(color = fill)
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        if (lightBlob != null) {
            val lightPaint = cache.paintFor(blobGradientArgb(lightBlob, LIGHT_BLOB_INTENSITY))
            cache.applyBlobTransform(lightPaint, lightCenter.x, lightCenter.y, lightRadius)
            native.drawCircle(lightCenter.x, lightCenter.y, lightRadius, lightPaint)
        }
        val darkPaint = cache.paintFor(blobGradientArgb(darkBlob, DARK_BLOB_INTENSITY))
        cache.applyBlobTransform(darkPaint, darkCenter.x, darkCenter.y, darkRadius)
        native.drawCircle(darkCenter.x, darkCenter.y, darkRadius, darkPaint)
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

            // base 本身已偏深且明度有上限，深色下直接铺底；浅色下取同色相浅调，两者都渐隐到页面底
            val fillColor = if (lightToDarkFractionProvider == null) {
                themedCoverBase(base)
            } else {
                val t = lightToDarkFractionProvider().coerceIn(0f, 1f)
                when {
                    t <= 0f -> coverHeaderTint(base)
                    t >= 1f -> base
                    else -> lerp(coverHeaderTint(base), base, t)
                }
            }
            val endColor = Color.Transparent
            val gradientBrush = remember(fillColor, endColor, gradientEndY) {
                Brush.smoothVerticalGradient(
                    from = fillColor,
                    to = endColor,
                    startY = 0f,
                    endY = gradientEndY,
                    fadeEndFraction = COLLAPSED_FADE_END_FRACTION,
                    steps = COLLAPSED_GRADIENT_STEPS
                )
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
            // 3.5.35 C：光斑渐变 Paint 按颜色缓存，切歌才重建，100ms tick 只改本地矩阵
            val meshCache = remember { HueMeshPaintCache() }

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
                                val darkRadiusScale = meshPingPong(phaseMs, 12000L, 0.5f, 0.7f)
                                drawSingleHueMesh(
                                    cache = meshCache,
                                    fill = fillColor,
                                    darkBlob = darkBlob,
                                    darkCenter = Offset(size.width * darkCenterX, size.height * darkCenterY),
                                    darkRadius = baseSize * darkRadiusScale
                                )
                            }
                    )
                }
                // 3.5.35 A：静态抖动噪点层，画在模糊光斑背景之上、内容之下，打散模糊后
                // 大面积渐变的 8-bit 量化台阶。噪点必须在模糊层之外才不会被 60dp 模糊抹掉；
                // 本层绘制内容静态，不随 mesh tick 重绘，噪点 tile 全进程只生成一次。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBehind { drawRect(brush = backdropDitherBrush) }
                )
                content()
            }
        }
    }
}
