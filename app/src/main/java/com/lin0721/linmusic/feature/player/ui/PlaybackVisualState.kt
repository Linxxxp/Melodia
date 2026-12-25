package com.lin0721.linmusic.feature.player.ui

import com.lin0721.linmusic.core.player.PlaybackTerminalState

// 所有暂停相关视觉（侧边层、全屏层、唱片架、沉浸、动态背景压暗、封面缩小、控制栏/顶栏图标）唯一消费的播放态判定：
// - 以播放意图 playWhenReady 为准：用户点暂停、耳机/媒体键、通知栏、车机方控立即置 false → 暂停视觉当帧生效
// - 切歌/缓冲/换源间隙 playWhenReady 不变（playbackState 掉出 READY）→ 保持 Playing，零误判
// - 自然播完且无可续播 / 播放出错由显式 terminalState 单独归类，不混进用户暂停
internal enum class PlaybackVisualState {
    Playing,
    Paused,
    Ended,
    Error
}

internal fun resolvePlaybackVisualState(
    playWhenReady: Boolean,
    terminalState: PlaybackTerminalState
): PlaybackVisualState = when {
    terminalState == PlaybackTerminalState.ERROR -> PlaybackVisualState.Error
    terminalState == PlaybackTerminalState.ENDED -> PlaybackVisualState.Ended
    playWhenReady -> PlaybackVisualState.Playing
    else -> PlaybackVisualState.Paused
}

// UI 组件统一消费的「按播放中展示」布尔量；暂停/结束/错误都按非播放静态呈现，
// 其中结束/错误由 resolvePlaybackVisualState 的显式终态决定，不再经由暂停去抖
internal val PlaybackVisualState.isPlayingVisual: Boolean
    get() = this == PlaybackVisualState.Playing
