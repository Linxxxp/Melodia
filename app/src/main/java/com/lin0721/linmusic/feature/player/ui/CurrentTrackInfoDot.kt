package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion

// 切换红心时红点弹性峰值与节奏：放大到 1.4 倍再缩回，总时长 240ms（220–260ms 区间内）；
// UiMotion 关闭时 snap 落点，无动画；弹跳只缩放，不带任何 alpha 渐变
private const val DOT_BOUNCE_PEAK = 1.4f
private const val DOT_BOUNCE_TOTAL_MS = 240

// 封面右上角内侧红点的安全边距（距封面顶/右边缘各 12dp）与半径（3.5dp，3–4dp 视觉区间内）；
// 唱片架卡片封面与沉浸大封面圆角同为 CoverFlowCorner(14dp)：圆心距顶/右各 15.5dp，已避开圆角弧段，
// 弹跳放大到 1.4 倍时外沿仍回推到 12dp 不贴边，也不会被圆角裁剪切掉
internal val CoverDotSafeMargin = 12.dp
internal val CoverDotRadius = 3.5.dp

// 红点固定饱和红：不透明纯红，与主题主色/皮肤取色解耦，任何封面背景上都是同一颗红；
// 颜色 alpha 恒为 1f，绘制不叠加透明度，也无 graphicsLayer 透明度残留（居中卡整层 alpha 恒为 1f）
internal val CoverDotRed = Color(0xFFFF3B30)

// 当前播放封面右上角小红点视觉：只在已红心时绘制（恒为 CoverDotRed），
// 缩放在切换红心时弹跳一次后回到 1f；状态对象在绘制期读取，不逐帧重组
@Stable
internal class CurrentTrackDotVisual internal constructor(
    val liked: Boolean,
    val scale: Animatable<Float, AnimationVector1D>
)

// 当前播放封面右上角内侧小红点（唱片架卡片封面与沉浸态共享大封面共用）：
// 显示条件「当前播放且已红心」，未红心完全不画（绘制侧再按 liked 判定一次）；
// drawBehind 画在封面节点内部，随封面一起位移/缩放，不参与布局
@Composable
internal fun rememberCurrentTrackDotVisual(
    liked: Boolean
): CurrentTrackDotVisual {
    val motion = LocalUiMotion.current
    val scale = remember { Animatable(1f) }
    // 首次组合不弹跳（armed 只在 liked 真正变化后的下一次生效置位后开始）
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(liked) {
        if (armed && liked && motion.enabled) {
            scale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = DOT_BOUNCE_TOTAL_MS
                    DOT_BOUNCE_PEAK at DOT_BOUNCE_TOTAL_MS / 2 using FastOutSlowInEasing
                }
            )
        } else {
            scale.snapTo(1f)
        }
        armed = true
    }
    return remember(liked, scale) { CurrentTrackDotVisual(liked, scale) }
}

// 封面右上角内侧红点绘制：drawBehind 内调用，仅在当前播放（visible）且已红心（liked）时画；
// 圆心按动画半径回推，红点外沿到封面顶/右边缘始终保持 12dp 安全边距（弹跳放大时也不贴边）
internal fun DrawScope.drawCurrentTrackCoverDot(visual: CurrentTrackDotVisual, visible: Boolean) {
    if (!visible || !visual.liked) return
    val radius = CoverDotRadius.toPx() * visual.scale.value
    drawCircle(
        color = CoverDotRed,
        radius = radius,
        center = Offset(
            x = size.width - CoverDotSafeMargin.toPx() - radius,
            y = CoverDotSafeMargin.toPx() + radius
        )
    )
}
