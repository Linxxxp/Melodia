package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors

// 红心指示小红点（唱片架卡片信息行首与沉浸态左上角歌曲信息行首共用）：
// 未红心时与歌曲信息文字同色，已红心用红心激活色（colorScheme.primary）；
// 状态切换时先放大再缩回（峰值 1.42x、共约 250ms），颜色同步渐变过渡（250ms），
// 动效开关关闭时经由 motion.tween 直接 snap。
// 颜色与缩放都是 draw 期读取的 State/Animatable，不引起文本重组，
// 也不占用布局宽度（由调用方在 drawBehind 里画在文字左侧），不会挤压信息行导致 marquee 变化
@Stable
internal class LikedDotIndicatorState internal constructor(
    val color: State<Color>,
    val scale: () -> Float
)

@Composable
internal fun rememberLikedDotIndicator(
    isLiked: Boolean,
    baseColor: Color,
    // 换歌曲（卡片复用/切歌）时重置缩放与首帧标记，不跨歌曲播放切换动画
    itemKey: Any? = null
): LikedDotIndicatorState {
    val motion = LocalUiMotion.current
    val color = animateColorAsState(
        targetValue = if (isLiked) MaterialTheme.colorScheme.primary else baseColor,
        animationSpec = motion.tween(durationMillis = 250),
        label = "liked_dot_color"
    )
    val scale = remember(itemKey) { Animatable(1f) }
    val animatedOnce = remember(itemKey) { mutableStateOf(false) }
    LaunchedEffect(isLiked, itemKey) {
        if (animatedOnce.value) {
            scale.animateTo(1.42f, motion.tween(durationMillis = 120, easing = FastOutSlowInEasing))
            scale.animateTo(1f, motion.tween(durationMillis = 130, easing = FastOutSlowInEasing))
        } else {
            animatedOnce.value = true
        }
    }
    return remember(color) { LikedDotIndicatorState(color) { scale.value } }
}

// 在文字行首左侧绘制红点：竖直居中于该行行高，不参与布局测量。
// slotGap 与文字左沿的留白、extraLeftShift 用于与已有「正在播放」红点并存时再往左让出它的槽位
internal fun DrawScope.drawLikedDotIndicator(
    state: LikedDotIndicatorState,
    dotDiameter: Dp = 6.dp,
    slotGap: Dp = 5.dp,
    extraLeftShift: Boolean = false
) {
    val radius = dotDiameter.toPx() / 2f
    val shift = if (extraLeftShift) dotDiameter.toPx() + slotGap.toPx() else 0f
    val center = Offset(-(slotGap.toPx() + radius + shift), size.height / 2f)
    drawCircle(
        color = state.color.value,
        radius = radius * state.scale(),
        center = center
    )
}
