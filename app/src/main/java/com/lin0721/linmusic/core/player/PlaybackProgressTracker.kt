package com.lin0721.linmusic.core.player

import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// 3.5.33 改动 6：后台门控轮询的固定间隔。有小组件/远端消费者时统一 1s，
// 与前台非歌词档（现状）一致；后台不跟随前台歌词可见时的 50ms 高频档
private const val BACKGROUND_POLL_INTERVAL_MS = 1000L

// 进度轮询：按可调间隔从控制器读取播放进度，并维护当前时长。
// 3.5.33 改动 6：轮询按生命周期与实际消费者门控——
// ·前台：歌词可见 50ms / 其余 1s（setUpdateInterval 外部切换，现状口径不变）
// ·后台且有消费者（桌面小组件已放置 / DLNA / 局域网联动远端 / 悬浮歌词）：固定 1s
// ·后台且无任何消费者：停掉循环空转（不再每秒 delay 自旋 + 读控制器），挂起等待事件唤醒
// 恢复播放、切歌、回到前台、消费者增减都会 requestImmediateTick 立即拉一拍，不等下一轮
class PlaybackProgressTracker(
    private val scope: CoroutineScope,
    private val controller: MediaControllerHolder
) {

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _updateInterval = MutableStateFlow(1000L)
    val updateInterval: StateFlow<Long> = _updateInterval.asStateFlow()

    // 进程前台状态；由 PlayerManager 在 Application ON_START/ON_STOP 时同步进来
    @Volatile
    private var foreground: Boolean = true

    // 桌面小组件（播放/歌词）是否已放置：惰性查询，AppWidgetManager 查询很轻，
    // 只在轮询门判定时调用（后台空闲挂起时不调用）
    @Volatile
    private var widgetPlacedProvider: () -> Boolean = { false }

    // 远端消费者是否在用进度流（DLNA 投放 / 局域网联动远端 / 悬浮歌词服务）：
    // 由 PlayerManager 传入，DLNA 直接读投放状态，其余经消费者计数登记
    @Volatile
    private var remoteConsumerProvider: () -> Boolean = { false }

    // 事件唤醒信号：数值变化即唤醒一次轮询（StateFlow conflate，密集事件合并成一拍）
    private val tickSignal = MutableStateFlow(0L)

    fun setUpdateInterval(intervalMs: Long) {
        _updateInterval.value = intervalMs
    }

    // 前后台切换；回到前台立即拉一拍，不等下一轮
    fun setForeground(isForeground: Boolean) {
        foreground = isForeground
        requestImmediateTick()
    }

    fun setWidgetPlacedProvider(provider: () -> Boolean) {
        widgetPlacedProvider = provider
        requestImmediateTick()
    }

    fun setRemoteConsumerProvider(provider: () -> Boolean) {
        remoteConsumerProvider = provider
        requestImmediateTick()
    }

    // 恢复播放、切歌、消费者增减等事件：立即拉一拍
    fun requestImmediateTick() {
        tickSignal.value = tickSignal.value + 1
    }

    fun setPosition(positionMs: Long) {
        _currentPosition.value = positionMs
    }

    fun setDuration(durationMs: Long) {
        _duration.value = durationMs
    }

    // 从控制器同步最新时长，控制器未就绪时保留已有有效时长
    fun updateDurationFromController() {
        val dur = controller.duration
        if (dur > 0L) {
            _duration.value = dur
        }
    }

    // 立即重置当前进度与时长，避免上一首歌曲的数据在加载新歌期间残留导致进度条闪烁；断点续播可保留已有时长
    fun resetTo(startPosition: Long, preserveDuration: Boolean = false) {
        _currentPosition.value = startPosition
        if (!preserveDuration) {
            _duration.value = 0L
        }
    }

    // 是否允许轮询：前台，或有小组件/远端消费者在后台消费进度
    private fun pollingActive(): Boolean =
        foreground || widgetPlacedProvider() || remoteConsumerProvider()

    fun start(isPlaying: () -> Boolean, onTick: suspend (positionMs: Long) -> Unit) {
        scope.launch {
            var lastSignal = tickSignal.value
            while (true) {
                // 只有当播放器处于就绪播放状态时，才去轮询更新当前进度，防止在切歌缓冲时读到残留或脏进度值
                if (pollingActive()) {
                    val isReady = controller.playbackState == Player.STATE_READY
                    if (isPlaying() && isReady) {
                        val curPos = controller.currentPosition
                        _currentPosition.value = curPos
                        onTick(curPos)
                    }
                }
                lastSignal = tickSignal.value
                if (pollingActive()) {
                    val interval = if (foreground) _updateInterval.value else BACKGROUND_POLL_INTERVAL_MS
                    // 按门控间隔等待；事件（恢复播放/切歌/回前台）提前到达时立即唤醒拉一拍
                    withTimeoutOrNull(interval) {
                        tickSignal.first { it != lastSignal }
                    }
                } else {
                    // 后台且无任何消费者：挂起等待事件唤醒，不再每秒空转
                    tickSignal.first { it != lastSignal }
                }
            }
        }
    }
}
