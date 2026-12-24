package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.ui.components.AntiFlickerCoverImage
import com.lin0721.linmusic.core.ui.theme.uiSpring

// 歌词页左侧封面：从唱片架居中封面位置/尺寸平移缩放到左侧固定位，动画只在入场时跑一次，
// 位移与缩放直接在 graphicsLayer 中完成，不触发逐帧重组；无起点（从普通播放页进入）时直接落在目标位
@Composable
internal fun LyricsPageCover(
    coverUrl: String,
    startBounds: Rect?,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    var targetBounds by remember { mutableStateOf<Rect?>(null) }
    val progress = remember { Animatable(1f) }
    val latestStart = rememberUpdatedState(startBounds)
    var started by remember { mutableStateOf(false) }
    val settleSpec = uiSpring<Float>(dampingRatio = 0.9f, stiffness = 220f)

    LaunchedEffect(startBounds, targetBounds, motionEnabled) {
        val start = startBounds
        val target = targetBounds
        if (started || start == null || target == null || target.width <= 0f) return@LaunchedEffect
        started = true
        if (!motionEnabled) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = settleSpec
        )
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { targetBounds = it.boundsInRoot() }
            .graphicsLayer {
                val start = latestStart.value
                val target = targetBounds
                val t = progress.value
                if (start != null && target != null && target.width > 0f && t < 1f) {
                    val startCenter = start.center
                    val targetCenter = target.center
                    translationX = startCenter.x + (targetCenter.x - startCenter.x) * t - targetCenter.x
                    translationY = startCenter.y + (targetCenter.y - startCenter.y) * t - targetCenter.y
                    val startScale = start.width / target.width
                    val scale = startScale + (1f - startScale) * t
                    scaleX = scale
                    scaleY = scale
                }
            }
            .clip(RoundedCornerShape(14.dp))
    ) {
        AntiFlickerCoverImage(
            url = coverUrl,
            modifier = Modifier.fillMaxSize()
        )
    }
}
