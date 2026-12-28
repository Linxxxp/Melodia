package com.lin0721.linmusic.feature.player.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

// 歌曲信息行首小红点的颜色：沿用唱片架「正在播放」红点的既有取值
internal val CurrentTrackDot = Color(0xFFFF453A)

// 歌曲信息行首小红点（唱片架卡片信息行首与沉浸态顶栏信息行首共用）：
// 直接复用唱片架播放红点的既有实现与视觉——drawBehind 画在文字左侧 5dp 处、直径 6dp、
// 竖直居中于行高，不参与布局宽度；显示条件由调用方接入红心状态（仅当前播放且已红心时显示）
internal fun DrawScope.drawCurrentTrackInfoDot(visible: Boolean) {
    if (!visible) return
    val radius = 3.dp.toPx()
    drawCircle(
        color = CurrentTrackDot,
        radius = radius,
        center = Offset(-(5.dp.toPx() + radius), size.height / 2f)
    )
}
