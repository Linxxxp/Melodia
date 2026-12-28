package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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

// 切换红心时红点弹性峰值与节奏：放大到 1.4 倍再缩回，总时长 240ms（220–260ms 区间内），
// 与颜色过渡（240ms，220–280ms 区间内）同一段执行，颜色与缩放同步；
// UiMotion 关闭时颜色/缩放均 snap 落点，无动画
private const val DOT_BOUNCE_PEAK = 1.4f
private const val DOT_BOUNCE_TOTAL_MS = 240
private const val DOT_COLOR_ANIM_MS = 240

// 封面右上角内侧红点的安全边距（距封面顶/右边缘各 6dp）与半径（3.5dp，3–4dp 视觉区间内）；
// 唱片架卡片封面与沉浸大封面圆角同为 CoverFlowCorner(14dp)，该位置距圆角圆心约 6.4dp，
// 加半径后仍小于 14dp，不会被圆角裁剪切掉
internal val CoverDotSafeMargin = 6.dp
internal val CoverDotRadius = 3.5.dp

// 当前播放封面右上角小红点视觉：颜色随红心状态过渡（未红心 = 信息文字同色、已红心 = 主色），
// 缩放在切换红心时弹跳一次后回到 1f；状态对象在绘制期读取，不逐帧重组
@Stable
internal class CurrentTrackDotVisual internal constructor(
    val color: State<Color>,
    val scale: Animatable<Float, AnimationVector1D>
)

// 当前播放封面右上角内侧小红点（唱片架卡片封面与沉浸态共享大封面共用）：
// 未红心也显示（取信息文字同色，由调用方传入 TextPrimary / onSurface），
// 已红心用 MaterialTheme.colorScheme.primary；drawBehind 画在封面节点内部，
// 随封面一起位移/缩放，不参与布局；显示条件由调用方接入（仅当前播放显示）
@Composable
internal fun rememberCurrentTrackDotVisual(
    liked: Boolean,
    unlikedColor: Color
): CurrentTrackDotVisual {
    val motion = LocalUiMotion.current
    val color = animateColorAsState(
        targetValue = if (liked) MaterialTheme.colorScheme.primary else unlikedColor,
        animationSpec = motion.tween(DOT_COLOR_ANIM_MS),
        label = "current_track_dot_color"
    )
    val scale = remember { Animatable(1f) }
    // 首次组合不弹跳（armed 只在 liked 真正变化后的下一次生效置位后开始）
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(liked) {
        if (armed && motion.enabled) {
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
    return remember(color, scale) { CurrentTrackDotVisual(color, scale) }
}

// 封面右上角内侧红点绘制：drawBehind 内调用，圆心按动画半径回推，
// 红点外沿到封面顶/右边缘始终保持 6dp 安全边距（弹跳放大时也不贴边）
internal fun DrawScope.drawCurrentTrackCoverDot(visual: CurrentTrackDotVisual, visible: Boolean) {
    if (!visible) return
    val radius = CoverDotRadius.toPx() * visual.scale.value
    drawCircle(
        color = visual.color.value,
        radius = radius,
        center = Offset(
            x = size.width - CoverDotSafeMargin.toPx() - radius,
            y = CoverDotSafeMargin.toPx() + radius
        )
    )
}
