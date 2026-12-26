package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import kotlin.math.sqrt

// 已红心封面右上角的斜向丝带：从顶边斜着系到右边缘
internal const val LIKED_RIBBON_WIDTH_RATIO = 0.085f
internal const val LIKED_RIBBON_SPAN_RATIO = 0.34f
internal const val LIKED_RIBBON_ANIM_MS = 280
private val LikedRibbonRed = Color(0xFFD8332C)
private val LikedRibbonHighlight = Color.White.copy(alpha = 0.16f)

@Composable
internal fun LikedCoverRibbon(
    liked: Boolean,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    val progress by animateFloatAsState(
        targetValue = if (liked) 1f else 0f,
        animationSpec = motion.tween(durationMillis = LIKED_RIBBON_ANIM_MS),
        label = "liked_cover_ribbon"
    )
    Canvas(modifier = modifier) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0.001f) return@Canvas
        val side = size.minDimension
        if (side <= 0f) return@Canvas
        val bandWidth = side * LIKED_RIBBON_WIDTH_RATIO
        val span = side * LIKED_RIBBON_SPAN_RATIO
        val start = Offset(size.width - span, 0f)
        val end = Offset(size.width, span)
        val dx = end.x - start.x
        val dy = end.y - start.y
        val length = sqrt(dx * dx + dy * dy)
        if (length <= 0f) return@Canvas
        val nx = -dy / length
        val ny = dx / length
        val half = bandWidth / 2f
        val tip = Offset(start.x + dx * p, start.y + dy * p)
        val path = Path().apply {
            moveTo(start.x + nx * half, start.y + ny * half)
            lineTo(tip.x + nx * half, tip.y + ny * half)
            lineTo(tip.x - nx * half, tip.y - ny * half)
            lineTo(start.x - nx * half, start.y - ny * half)
            close()
        }
        drawPath(path = path, color = LikedRibbonRed)
        val highlightWidth = bandWidth * 0.18f
        val offset = half - highlightWidth / 2f
        drawLine(
            color = LikedRibbonHighlight,
            start = Offset(start.x + nx * offset, start.y + ny * offset),
            end = Offset(tip.x + nx * offset, tip.y + ny * offset),
            strokeWidth = highlightWidth
        )
    }
}
