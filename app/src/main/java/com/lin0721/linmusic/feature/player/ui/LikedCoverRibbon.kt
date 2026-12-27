package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.theme.FallbackBackdropPalette
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.extractBackdropPaletteFromUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// 已红心封面右上角的斜向角标丝带：
// 靠外的那条长边直接贴合封面最外沿（覆盖边框描边外沿，不再内缩到边框内沿），带身整体朝封面内侧展开；
// 两端分别接到顶边与右边，并沿封面外沿切齐
internal const val LIKED_RIBBON_WIDTH_RATIO = 0.085f
internal const val LIKED_RIBBON_SPAN_RATIO = 0.14f
internal const val LIKED_RIBBON_ANIM_MS = 280
// 丝带本身半透明，仍落在最外沿并叠在描边之上
internal const val LIKED_RIBBON_FRAME_INSET_DP = 0f
internal const val LIKED_RIBBON_ALPHA = 0.72f
// 取色失败或未提供封面 URL 时的兜底红，与旧观感保持一致
internal val LikedRibbonFallbackBase = Color(0xFFD8332C)
private val LikedRibbonHighlight = Color.White.copy(alpha = 0.10f)

// 按封面 URL 缓存丝带主色：命中后首帧直接可用，避免重复解码与量化
internal object LikedRibbonColorCache {
    private val cache = android.util.LruCache<String, Color>(64)

    fun get(url: String): Color? = cache.get(url)

    fun put(url: String, color: Color) {
        cache.put(url, color)
    }
}

// 带身横截面的三段渐变：外沿提亮、主体保持封面主色、内沿压暗，统一叠加现有半透明
internal fun likedRibbonGradientColors(base: Color): List<Color> {
    val solid = base.copy(alpha = 1f)
    return listOf(
        lerp(solid, Color.White, 0.18f).copy(alpha = LIKED_RIBBON_ALPHA),
        solid.copy(alpha = LIKED_RIBBON_ALPHA),
        lerp(solid, Color.Black, 0.24f).copy(alpha = LIKED_RIBBON_ALPHA)
    )
}

internal data class LikedRibbonGeometry(
    // 外侧长边：从顶边框内沿走到右边框内沿
    val outerStartX: Float,
    val outerStartY: Float,
    val outerEndX: Float,
    val outerEndY: Float,
    // 内侧长边：同样落在顶边/右边框内沿上，端头因此被边框切齐
    val innerStartX: Float,
    val innerStartY: Float,
    val innerEndX: Float,
    val innerEndY: Float,
    // 从外侧长边指向封面内侧的单位法向
    val inwardNormalX: Float,
    val inwardNormalY: Float,
    val bandWidth: Float
)

// 丝带几何：外侧长边是一条与封面右上角 45° 斜切的线段，两端分别落在顶边与右边缘的
// 边框内沿上；带身沿法向只向封面内侧展开指定宽度，内侧长边与顶边/右边框内沿相交出
// 两个端头，使丝带两端正好被封面边框切断（沿边框内沿铺满、不探出裁切区）。
// 外沿两端距角点不小于圆角半径（不压圆角、端头落在直边上），并被短边可用空间钳制。
// 返回坐标基于封面画布像素。
internal fun computeLikedRibbonGeometry(
    width: Float,
    height: Float,
    side: Float,
    cornerRadiusPx: Float,
    frameInsetPx: Float,
    spanRatio: Float = LIKED_RIBBON_SPAN_RATIO,
    widthRatio: Float = LIKED_RIBBON_WIDTH_RATIO
): LikedRibbonGeometry? {
    if (width <= 0f || height <= 0f || side <= 0f) return null
    val minSide = min(width, height)
    val inset = frameInsetPx.coerceIn(0f, minSide / 4f)
    val radius = cornerRadiusPx.coerceIn(0f, minSide / 2f)
    // 外沿两端沿顶边/右边距封面右上角的距离：
    // 下界取圆角半径（避开圆角，让两个端头落在直边上而不是圆角弧里），
    // 比例值 0.14 小于该下界时以「两端刚好落在边框内沿」的最小值兜底；
    // 上界取短边扣除内缩后的可用长度（外沿端点在封面裁切区内）
    val maxSpan = (minSide - inset).coerceAtLeast(inset)
    val minSpan = max(radius, inset).coerceAtMost(maxSpan)
    val span = max(minSpan, side * spanRatio).coerceIn(minSpan, maxSpan)
    val outerStart = Offset(width - span, inset)
    val outerEnd = Offset(width - inset, span)
    val dx = outerEnd.x - outerStart.x
    val dy = outerEnd.y - outerStart.y
    val length = sqrt(dx * dx + dy * dy)
    if (length <= 0f) return null
    // 朝封面内侧的单位法向：外沿从顶边走向右边缘，内侧法向为 (-dy, dx) / length
    // 以 45° 斜切为例 dx = dy > 0 -> (-1/√2, +1/√2)，即向左下方进入封面
    val nx = -dy / length
    val ny = dx / length
    if (nx >= 0f || ny <= 0f) return null
    // 沿丝带走向的单位方向
    val dirX = dx / length
    val dirY = dy / length
    // 带身宽度受两条端头不越过边框内沿约束：
    // 内侧长边与顶边框内沿的交点 x >= inset，与右边框内沿的交点 y <= height - inset
    val maxBandFromTop = (outerStart.x - inset) * dirY
    val maxBandFromRight = ((height - inset) - outerEnd.y) * dirX
    val bandWidth = min(side * widthRatio, min(maxBandFromTop, maxBandFromRight))
    if (bandWidth <= 0f) return null
    // 内侧长边两端：从外沿两端向内侧法向平移带身宽度，并各自沿走向退/进一个带宽，
    // 使端头分别落在顶边框内沿 (y = inset) 与右边框内沿 (x = width - inset) 上，
    // 两端因此紧贴边框内沿并与边框切齐（不悬空、不探出）
    val innerStart = Offset(
        outerStart.x + nx * bandWidth - dirX * bandWidth,
        outerStart.y + ny * bandWidth - dirY * bandWidth
    )
    val innerEnd = Offset(
        outerEnd.x + nx * bandWidth + dirX * bandWidth,
        outerEnd.y + ny * bandWidth + dirY * bandWidth
    )
    if (innerStart.x < inset - 0.001f || innerEnd.y > height - inset + 0.001f) return null
    return LikedRibbonGeometry(
        outerStartX = outerStart.x,
        outerStartY = outerStart.y,
        outerEndX = outerEnd.x,
        outerEndY = outerEnd.y,
        innerStartX = innerStart.x,
        innerStartY = innerStart.y,
        innerEndX = innerEnd.x,
        innerEndY = innerEnd.y,
        inwardNormalX = nx,
        inwardNormalY = ny,
        bandWidth = bandWidth
    )
}

// 仅在显示丝带（已红心）时按封面取主色：缓存命中同步返回，未命中在后台线程解码量化，
// 失败回退兜底红；不阻塞主线程，也不在未红心时发起取色
@Composable
private fun rememberLikedRibbonBaseColor(liked: Boolean, coverUrl: String?): Color {
    val context = LocalContext.current
    val cached = coverUrl?.let(LikedRibbonColorCache::get)
    val resolved by produceState<Color?>(
        initialValue = cached,
        key1 = liked,
        key2 = coverUrl
    ) {
        if (!liked || coverUrl.isNullOrBlank()) return@produceState
        val hit = LikedRibbonColorCache.get(coverUrl)
        if (hit != null) {
            value = hit
            return@produceState
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching { extractBackdropPaletteFromUrl(context, coverUrl) }
                .getOrNull()
                ?.takeIf { it !== FallbackBackdropPalette }
                ?.base
        }
        val color = extracted ?: LikedRibbonFallbackBase
        LikedRibbonColorCache.put(coverUrl, color)
        value = color
    }
    return resolved ?: LikedRibbonFallbackBase
}

@Composable
internal fun LikedCoverRibbon(
    liked: Boolean,
    coverUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    val density = LocalDensity.current
    val cornerRadiusPx = with(density) { CoverFlowCorner.toPx() }
    val frameInsetPx = with(density) { LIKED_RIBBON_FRAME_INSET_DP.dp.toPx() }
    val ribbonBaseColor = rememberLikedRibbonBaseColor(liked, coverUrl)
    val progress by animateFloatAsState(
        targetValue = if (liked) 1f else 0f,
        animationSpec = motion.tween(durationMillis = LIKED_RIBBON_ANIM_MS),
        label = "liked_cover_ribbon"
    )
    Canvas(modifier = modifier) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0.001f) return@Canvas
        val side = size.minDimension
        val geometry = computeLikedRibbonGeometry(
            width = size.width,
            height = size.height,
            side = side,
            cornerRadiusPx = cornerRadiusPx,
            frameInsetPx = frameInsetPx
        ) ?: return@Canvas
        val outerStart = Offset(geometry.outerStartX, geometry.outerStartY)
        val outerEnd = Offset(geometry.outerEndX, geometry.outerEndY)
        val innerStart = Offset(geometry.innerStartX, geometry.innerStartY)
        val innerEnd = Offset(geometry.innerEndX, geometry.innerEndY)
        val nx = geometry.inwardNormalX
        val ny = geometry.inwardNormalY
        val bandWidth = geometry.bandWidth
        // 丝带整体：外侧长边贴边框内沿，两端沿顶边/右边框内沿切齐
        val ribbonPath = Path().apply {
            moveTo(innerStart.x, innerStart.y)
            lineTo(outerStart.x, outerStart.y)
            lineTo(outerEnd.x, outerEnd.y)
            lineTo(innerEnd.x, innerEnd.y)
            close()
        }
        val dx = outerEnd.x - outerStart.x
        val dy = outerEnd.y - outerStart.y
        val length = sqrt(dx * dx + dy * dy)
        if (length <= 0f) return@Canvas
        val dirX = dx / length
        val dirY = dy / length
        // 动画仍沿外沿从顶边生长到右边缘：用垂直于走向的扫掠线渐进露出完整丝带，
        // 已露出部分同样保持两端被边框切齐的形态，进出场方向与时长不变
        val sweep = -bandWidth + p * (length + bandWidth * 2f)
        val big = size.maxDimension * 2f
        fun sweepPoint(along: Float, across: Float): Offset = Offset(
            outerStart.x + dirX * along + nx * across,
            outerStart.y + dirY * along + ny * across
        )
        val sweepPath = Path().apply {
            val a = sweepPoint(sweep - big, -big)
            val b = sweepPoint(sweep, -big)
            val c = sweepPoint(sweep, big)
            val d = sweepPoint(sweep - big, big)
            moveTo(a.x, a.y)
            lineTo(b.x, b.y)
            lineTo(c.x, c.y)
            lineTo(d.x, d.y)
            close()
        }
        clipPath(sweepPath) {
            // 沿带身法向做封面主色渐变：外沿略亮、内沿略暗，与半透明和高光叠出更精致的质感
            val gradientStart = Offset(outerStart.x, outerStart.y)
            val gradientEnd = Offset(
                outerStart.x + nx * bandWidth,
                outerStart.y + ny * bandWidth
            )
            drawPath(
                path = ribbonPath,
                brush = Brush.linearGradient(
                    colors = likedRibbonGradientColors(ribbonBaseColor),
                    start = gradientStart,
                    end = gradientEnd
                )
            )
            val highlightWidth = bandWidth * 0.18f
            // 高光仍贴带身内侧长边（距外沿 bandWidth - highlightWidth / 2），相对带身位置与基线一致
            val offset = bandWidth - highlightWidth / 2f
            drawLine(
                color = LikedRibbonHighlight,
                start = Offset(
                    outerStart.x + dirX * -bandWidth + nx * offset,
                    outerStart.y + dirY * -bandWidth + ny * offset
                ),
                end = Offset(
                    outerStart.x + dirX * (length + bandWidth) + nx * offset,
                    outerStart.y + dirY * (length + bandWidth) + ny * offset
                ),
                strokeWidth = highlightWidth
            )
        }
    }
}
