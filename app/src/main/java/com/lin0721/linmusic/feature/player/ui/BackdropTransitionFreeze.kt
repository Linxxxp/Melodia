package com.lin0721.linmusic.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

// 3.5.31 车机滑动优化（已批准的「过渡期冻结背景层」）：
// dockT 展开/收起过渡期间，MelodiaApp 面板容器的 Modifier.layout 每帧按 panelFullscreen.value
// 重新 Constraints.fixed 测量，整棵子树逐帧重布局重绘，背景层随之逐帧完整重算——
// - 唱片架/沉浸（FullPlayerQueuePage）：FlowCoverBackdrop 渐变底 + 斜向薄层 + 三枚大半径径向光斑
//   （每帧 2 个全屏渐变矩形 + 3 个径向圆的矢量着色填充）；
// - 播放页普通形态（FullPlayerScreen）：CoverBlurBackdrop 全屏封面 RenderEffect 模糊逐帧重跑、
//   PluginCanvasBackdrop、PlayerBackdrop 渐变底与抖动噪声逐帧重绘。
// 本修饰符在过渡首帧把宿主层的绘制内容录制进 GraphicsLayer，整段过渡只做一次 drawLayer
// 纹理合成（GPU 从逐层矢量着色/全屏模糊降为单纹理 blit，每帧 draw 命令从 5-9 个全屏操作降为 1 个），
// 过渡结束恢复实时绘制并停用快照。
// 关键约束：
// - dockT 进度只在绘制期经 provider 读取（绘制期读状态只触发重绘、不触发重组），过渡全程零新增重组；
// - 快照在过渡首帧录制一次（dockT 离开稳定态后的第一个绘制帧），中间帧零录制、零重算；
// - 过渡中容器宽逐帧变化，快照按当前尺寸等比缩放贴合；渐变底/光斑/模糊封面均为比例几何
//   （垂直渐变随高度等比拉伸、光斑圆心与半径按屏宽比例、封面 Crop 居中），缩放后与实时绘制同构；
// - 稳定态（dockT ≤ 0.001 或 ≥ 0.999）完全走原路径，观感与 3.5.30 逐像素一致。
// 过渡首末帧无跳变的保证：快照 = 首帧 drawContent 的原样录制（与实时路径同一帧内容），
// 配合 FlowCoverBackdrop 的 advanceGate 在过渡期冻结光斑相位（恢复后从冻结相位续跑），
// 末帧实时绘制与快照同相位同几何。过渡结束时 dockT 读取变化会主动失效本层重绘，
// 不依赖容器停止重排（否则末帧会一直停留在被拉伸的快照上）。
internal fun playerBackdropTransitionFrozen(dockT: Float): Boolean =
    dockT > 0.001f && dockT < 0.999f

// dockTProvider 传 null 时（无停靠全屏能力的宿主）恒走原路径，不录制任何快照
@Composable
internal fun Modifier.playerBackdropTransitionFreeze(dockTProvider: (() -> Float)?): Modifier {
    if (dockTProvider == null) return this
    val snapshot = rememberGraphicsLayer()
    // 单元素标记盒：读写在绘制期进行，不挂快照观察，避免绘制期写状态引发重绘环
    val hasSnapshot = remember { booleanArrayOf(false) }
    return drawWithContent {
        val dockT = dockTProvider().coerceIn(0f, 1f)
        if (!playerBackdropTransitionFrozen(dockT)) {
            hasSnapshot[0] = false
            drawContent()
            return@drawWithContent
        }
        if (!hasSnapshot[0]) {
            snapshot.record(
                size = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
            ) {
                this@drawWithContent.drawContent()
            }
            hasSnapshot[0] = true
        }
        val snapSize = snapshot.size
        if (snapSize.width > 0 && snapSize.height > 0 &&
            (snapSize.width != size.width.roundToInt() || snapSize.height != size.height.roundToInt())
        ) {
            scale(
                scaleX = size.width / snapSize.width,
                scaleY = size.height / snapSize.height
            ) {
                drawLayer(snapshot)
            }
        } else {
            drawLayer(snapshot)
        }
    }
}
