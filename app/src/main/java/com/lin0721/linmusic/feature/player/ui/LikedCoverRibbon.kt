package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// 已红心封面右上角的斜向角标丝带：
// 靠外的那条长边（贴着封面右上边框的那条）落在封面边框内沿，带身整体朝封面内侧展开；
// 是「外侧长边接边」而不是丝带的中心线压在封面边缘上，长度也收紧到常见角标比例
internal const val LIKED_RIBBON_WIDTH_RATIO = 0.085f
internal const val LIKED_RIBBON_SPAN_RATIO = 0.24f
internal const val LIKED_RIBBON_ANIM_MS = 280
// 封面描边宽 1dp：丝带外侧长边落在描边内沿以内，避免压住描边
private const val LIKED_RIBBON_FRAME_INSET_DP = 1f
private val LikedRibbonRed = Color(0xFFD8332C)
private val LikedRibbonHighlight = Color.White.copy(alpha = 0.16f)

internal data class LikedRibbonGeometry(
    val outerStartX: Float,
    val outerStartY: Float,
    val outerEndX: Float,
    val outerEndY: Float,
    // 从外侧长边指向封面内侧的单位法向
    val inwardNormalX: Float,
    val inwardNormalY: Float,
    val bandWidth: Float
)

// 丝带几何：外侧长边是一条与封面右上角 45° 斜切的线段，两端分别落在顶边与右边缘的
// 边框内沿上；外沿两端距角点不小于圆角半径（不压圆角），也不越过短边（不探出裁切区）。
// 带身沿法向只向封面内侧展开指定宽度，内外顶点都被约束在边框内沿以内。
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
    // 下界取圆角半径（避开圆角，并与边框内缩一起保证外沿斜向声明成立），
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
    // 带身宽度同时受四条边框内沿约束，保证两条长边的四个顶点都不越过边框内沿 / 裁切区
    val maxBandFromStartX = (outerStart.x - inset) / -nx
    val maxBandFromEndY = ((height - inset) - outerEnd.y) / ny
    val bandWidth = min(side * widthRatio, min(maxBandFromStartX, maxBandFromEndY))
    if (bandWidth <= 0f) return null
    return LikedRibbonGeometry(
        outerStartX = outerStart.x,
        outerStartY = outerStart.y,
        outerEndX = outerEnd.x,
        outerEndY = outerEnd.y,
        inwardNormalX = nx,
        inwardNormalY = ny,
        bandWidth = bandWidth
    )
}

@Composable
internal fun LikedCoverRibbon(
    liked: Boolean,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    val density = LocalDensity.current
    val cornerRadiusPx = with(density) { CoverFlowCorner.toPx() }
    val frameInsetPx = with(density) { LIKED_RIBBON_FRAME_INSET_DP.dp.toPx() }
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
        val start = Offset(geometry.outerStartX, geometry.outerStartY)
        val end = Offset(geometry.outerEndX, geometry.outerEndY)
        val nx = geometry.inwardNormalX
        val ny = geometry.inwardNormalY
        val bandWidth = geometry.bandWidth
        val dx = end.x - start.x
        val dy = end.y - start.y
        val tip = Offset(start.x + dx * p, start.y + dy * p)
        // 外侧长边贴边不动，带身从外侧长边朝封面内侧展开，动画沿外沿从顶边生长到右边缘
        val path = Path().apply {
            moveTo(start.x, start.y)
            lineTo(tip.x, tip.y)
            lineTo(tip.x + nx * bandWidth, tip.y + ny * bandWidth)
            lineTo(start.x + nx * bandWidth, start.y + ny * bandWidth)
            close()
        }
        drawPath(path = path, color = LikedRibbonRed)
        val highlightWidth = bandWidth * 0.18f
        // 高光仍贴带身内侧长边（距外沿 bandWidth - highlightWidth / 2），相对带身位置与基线一致
        val offset = bandWidth - highlightWidth / 2f
        drawLine(
            color = LikedRibbonHighlight,
            start = Offset(start.x + nx * offset, start.y + ny * offset),
            end = Offset(tip.x + nx * offset, tip.y + ny * offset),
            strokeWidth = highlightWidth
        )
    }
}
