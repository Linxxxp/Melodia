package com.lin0721.linmusic.core.ui.components

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lin0721.linmusic.core.player.PersonalFmMode
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import kotlinx.coroutines.delay

// 极光相位推进频率：约 15fps（66ms 一跳），配合模糊层观感足够平滑
private const val AURORA_TICK_MS = 66L
// 两个光团的往返周期：与原 infiniteRepeatable(tween(...), Reverse) 一致
private const val AURORA_PRIMARY_PERIOD_MS = 9000L
private const val AURORA_SECONDARY_PERIOD_MS = 10500L

// 往返进度 0→1→0，单程 periodMs（与 infiniteRepeatable(tween(periodMs), Reverse) 等效）
internal fun auroraPingPongProgress(phaseMs: Long, periodMs: Long): Float {
    val cycle = (2 * periodMs).coerceAtLeast(1L)
    val raw = (phaseMs % cycle) / periodMs.toFloat()
    return if (raw <= 1f) raw else 2f - raw
}

/**
 * 极光卡片三色组合：低饱和实色底 + 同色系深浅光团。
 */
data class AuroraPalette(
    val base: Color,
    val light: Color,
    val dark: Color
)

fun PersonalFmMode.toAuroraPalette(): AuroraPalette = AuroraPalette(
    base = Color(baseColor),
    light = Color(lightColor),
    dark = Color(darkColor)
)

/**
 * 极光卡片背景：低饱和实色底叠加同色系慢速漂移光团。
 * 卡片不可见或关闭系统过渡动画时停止动画；API < 31 使用无模糊多层径向渐变降级。
 */
@Composable
fun AuroraCardBackground(
    palette: AuroraPalette,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalUiMotion.current.enabled
    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isOnScreen by remember { mutableStateOf(true) }
    val shouldAnimate = motionEnabled && isStarted && isOnScreen

    // 极光相位改用 15fps 低频推进（与 PlayerBackdrop 的 rememberMeshPhaseMs 同一模式）：
    // 不再让 infiniteTransition 满帧跑动画，只在活跃时每 66ms 推进一次相位毫秒数，
    // 两个光团的漂移/缩放由相位按原节奏（9s / 10.5s 往返 + FastOutSlowInEasing）换算，观感不变
    val phaseMs = remember { mutableLongStateOf(0L) }
    if (shouldAnimate) {
        LaunchedEffect(Unit) {
            var lastNanos = 0L
            while (true) {
                delay(AURORA_TICK_MS)
                withFrameNanos { now ->
                    val nowMs = now / 1_000_000L
                    if (lastNanos > 0L) {
                        phaseMs.longValue += (nowMs - lastNanos).coerceIn(0L, AURORA_TICK_MS * 2)
                    }
                    lastNanos = nowMs
                }
            }
        }
    }
    // 相位毫秒读进组合层：每次推进触发重组并按原节奏重算光团位置（慢速漂移，低频重绘足够）
    val animatedPhaseMs = phaseMs.longValue
    val p1: Float
    val p2: Float
    if (shouldAnimate) {
        p1 = FastOutSlowInEasing.transform(
            auroraPingPongProgress(animatedPhaseMs, AURORA_PRIMARY_PERIOD_MS)
        )
        p2 = 0.65f * (1f - FastOutSlowInEasing.transform(
            auroraPingPongProgress(animatedPhaseMs, AURORA_SECONDARY_PERIOD_MS)
        ))
    } else {
        // 与原静止态一致的光团位置
        p1 = 0f
        p2 = 0.5f
    }

    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                isOnScreen = coordinates.isAttached && !coordinates.boundsInWindow().isEmpty
            }
            .background(palette.base)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(
                    if (supportsBlur) {
                        Modifier.blur(22.dp, BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    }
                )
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawBehind

                    val driftX1 = 18.dp.toPx() * p1
                    val driftY1 = (-12).dp.toPx() * p1
                    val scale1 = 1f + 0.15f * p1

                    val driftX2 = (-16).dp.toPx() * p2
                    val driftY2 = 10.dp.toPx() * p2
                    val scale2 = 1f + 0.12f * p2

                    drawAuroraBlob(
                        color = palette.light,
                        center = Offset(w * 0.18f + driftX1, h * 0.10f + driftY1),
                        radius = h * 0.45f * scale1,
                        blurred = supportsBlur
                    )
                    drawAuroraBlob(
                        color = palette.dark,
                        center = Offset(w * 0.78f + driftX2, h * 0.85f + driftY2),
                        radius = h * 0.40f * scale2,
                        blurred = supportsBlur
                    )
                }
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAuroraBlob(
    color: Color,
    center: Offset,
    radius: Float,
    blurred: Boolean
) {
    if (blurred) {
        drawCircle(
            color = color.copy(alpha = 0.88f),
            center = center,
            radius = radius
        )
    } else {
        // API < 31 无原生模糊，用多层渐隐径向渐变模拟柔和光团
        val softRadius = radius * 1.75f
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to color.copy(alpha = 0.78f),
                0.45f to color.copy(alpha = 0.42f),
                1.0f to Color.Transparent,
                center = center,
                radius = softRadius
            ),
            center = center,
            radius = softRadius
        )
    }
}

/**
 * 播放页模式胶囊左侧的极光小圆点。
 */
@Composable
fun PersonalFmModeOrb(
    mode: PersonalFmMode,
    modifier: Modifier = Modifier
) {
    val palette = remember(mode) { mode.toAuroraPalette() }
    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CircleShape)
            .drawBehind {
                drawRect(palette.base)
                val r = size.minDimension * 0.78f
                val lightCenter = Offset(size.width * 0.25f, size.height * 0.25f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.light.copy(alpha = 0.92f), Color.Transparent),
                        center = lightCenter,
                        radius = r
                    ),
                    center = lightCenter,
                    radius = r
                )
                val darkCenter = Offset(size.width * 0.80f, size.height * 0.80f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.dark.copy(alpha = 0.92f), Color.Transparent),
                        center = darkCenter,
                        radius = r
                    ),
                    center = darkCenter,
                    radius = r
                )
            }
    )
}
