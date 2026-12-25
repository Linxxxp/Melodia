package com.lin0721.linmusic.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

// 暂停相关视觉（背景压暗、封面缩小、控制栏暂停图标、歌词/光斑动效等）统一消费的「稳定播放态」判定：
// - 切歌开始到新曲真正出声之间不算暂停（切歌窗口，最长 2s 兜底）
// - 非切歌窗口内也要求 isPlaying=false 且无播放意图连续维持 600ms 才判定为用户暂停
internal const val StablePlayingPauseDebounceMs = 600L
internal const val StablePlayingSwitchWindowMs = 2_000L

// 只要存在真实播放、播放意图（含缓冲/换源）或处于切歌窗口，就该按播放态展示
internal fun shouldTreatAsPlaying(
    isPlaying: Boolean,
    playIntentActive: Boolean,
    inTrackSwitchWindow: Boolean
): Boolean = isPlaying || playIntentActive || inTrackSwitchWindow

internal fun pauseVisualDebounceSatisfied(elapsedPausedMs: Long): Boolean =
    elapsedPausedMs >= StablePlayingPauseDebounceMs

@Composable
internal fun rememberStablePlaying(
    isPlaying: Boolean,
    playIntentActive: Boolean,
    trackKey: Any?,
    pauseDebounceMs: Long = StablePlayingPauseDebounceMs,
    switchWindowMs: Long = StablePlayingSwitchWindowMs
): Boolean {
    var stablePlaying by remember { mutableStateOf(isPlaying || playIntentActive) }
    var switchWindow by remember { mutableStateOf(false) }
    var lastTrackKey by remember { mutableStateOf(trackKey) }
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val currentPlayIntent by rememberUpdatedState(playIntentActive)

    // 切歌窗口：trackKey 变化且仍有播放意图即开始；新曲真正出声（isPlaying=true）、
    // 播放意图被用户取消（playIntent=false）或超时兜底后结束。
    // 切歌开始立刻切回播放态，已进入的暂停动画（压暗/缩小）平滑回到播放态，不会停在半暗/半缩。
    LaunchedEffect(trackKey) {
        if (trackKey != lastTrackKey) {
            lastTrackKey = trackKey
            if (currentPlayIntent) {
                stablePlaying = true
                switchWindow = true
                withTimeoutOrNull(switchWindowMs) {
                    snapshotFlow { currentIsPlaying to currentPlayIntent }
                        .first { (playing, intent) -> playing || !intent }
                }
                switchWindow = false
            }
        }
    }

    // 非切歌期间：真实播放/播放意图立即回到播放态；两者都为 false 时还需稳定持续 600ms 才算暂停
    LaunchedEffect(isPlaying, playIntentActive, switchWindow, pauseDebounceMs) {
        if (shouldTreatAsPlaying(isPlaying, playIntentActive, switchWindow)) {
            stablePlaying = true
        } else {
            delay(pauseDebounceMs)
            stablePlaying = false
        }
    }

    return stablePlaying
}
