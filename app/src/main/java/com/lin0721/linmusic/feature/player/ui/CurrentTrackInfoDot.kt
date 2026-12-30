package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion

// 切换红心时红点弹性峰值与节奏：放大到 1.4 倍再缩回，总时长 240ms（220–260ms 区间内）；
// UiMotion 关闭时 snap 落点，无动画；弹跳只缩放，不带任何 alpha 渐变
internal const val DOT_BOUNCE_PEAK = 1.4f
internal const val DOT_BOUNCE_TOTAL_MS = 240

// 封面右上角内侧红点的安全边距（距封面顶/右边缘各 12dp）与半径（3.5dp，3–4dp 视觉区间内）；
// 唱片架卡片封面与沉浸大封面圆角同为 CoverFlowCorner(14dp)：圆心距顶/右各 15.5dp，已避开圆角弧段，
// 弹跳放大时圆心恒定不动，不会被圆角裁剪切掉
internal val CoverDotSafeMargin = 12.dp
internal val CoverDotRadius = 3.5.dp

// 红点圆心到封面顶/右边缘的固定距离（安全边距 + 基准半径 = 15.5dp）：缩放各帧不变
internal val CoverDotCenterInset = CoverDotSafeMargin + CoverDotRadius

// 弹跳缩放规格独立成值：动画帧测试直接驱动同一份 keyframes，保证测的就是生产动画
internal val CoverDotBounceScaleSpec: AnimationSpec<Float> = keyframes {
    durationMillis = DOT_BOUNCE_TOTAL_MS
    DOT_BOUNCE_PEAK at DOT_BOUNCE_TOTAL_MS / 2 using FastOutSlowInEasing
}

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
                animationSpec = CoverDotBounceScaleSpec
            )
        } else {
            scale.snapTo(1f)
        }
        armed = true
    }
    return remember(liked, scale) { CurrentTrackDotVisual(liked, scale) }
}

// 红点一帧几何：缩放只改半径，圆心恒定在距顶/右各 15.5dp（CoverDotCenterInset）处，
// 弹跳从圆心向四周等量放大；峰值 1.4 倍时半径 4.9dp，外沿距封面边缘仍有 10.6dp，
// 不贴边、不被 14dp 圆角弧段裁切
internal data class CoverDotFrame(val centerX: Float, val centerY: Float, val radius: Float)

// 纯几何函数：同一缩放值在任何容器宽度下圆心只依赖 CoverDotCenterInset，不随半径回推漂移
internal fun coverDotFrame(containerWidthPx: Float, density: Density, scale: Float): CoverDotFrame {
    val centerInsetPx = with(density) { CoverDotCenterInset.toPx() }
    val radiusPx = with(density) { CoverDotRadius.toPx() * scale }
    return CoverDotFrame(
        centerX = containerWidthPx - centerInsetPx,
        centerY = centerInsetPx,
        radius = radiusPx
    )
}

// 封面右上角内侧红点绘制：drawBehind 内调用，仅在当前播放（visible）且已红心（liked）时画；
// 圆心在动画各帧恒定不动，缩放以圆心为原点向四周等量放大
internal fun DrawScope.drawCurrentTrackCoverDot(visual: CurrentTrackDotVisual, visible: Boolean) {
    if (!visible || !visual.liked) return
    val frame = coverDotFrame(size.width, this, visual.scale.value)
    drawCircle(
        color = CoverDotRed,
        radius = frame.radius,
        center = Offset(frame.centerX, frame.centerY)
    )
}
