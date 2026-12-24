package com.lin0721.linmusic.feature.player.ui

import androidx.compose.runtime.saveable.listSaver

// 队列页的两种内容形态：唱片架 / 沉浸歌词；与播放页一起构成单层宿主的三种状态
enum class PlayerQueueMode {
    SHELF,
    IMMERSIVE
}

// 单个播放器宿主层的完整形态：侧边停靠层与全屏层各自持有一份，互不共享、互不写回。
// queueMode 即使收起到播放页也保留，下次打开队列页恢复上次形态；legacy 仅兼容插件自定义歌词覆盖层。
data class PlayerLayerState(
    val queuePageOpen: Boolean = false,
    val queueMode: PlayerQueueMode = PlayerQueueMode.SHELF,
    val legacyLyricsFullScreen: Boolean = false
) {
    val immersiveLyricsMode: Boolean get() = queueMode == PlayerQueueMode.IMMERSIVE

    // 对外暴露的「歌词全屏」统一派生值，不再作为独立可写状态与队列页组合
    val lyricsFullScreen: Boolean
        get() = (queuePageOpen && queueMode == PlayerQueueMode.IMMERSIVE) || legacyLyricsFullScreen

    // 持久化只保存当前层停留在 播放页 / 唱片架 / 沉浸歌词 三态中的哪一态
    val persistedMode: String
        get() = when {
            !queuePageOpen -> MODE_PLAYER
            queueMode == PlayerQueueMode.IMMERSIVE -> MODE_IMMERSIVE
            else -> MODE_SHELF
        }

    companion object {
        const val MODE_PLAYER = "player"
        const val MODE_SHELF = "shelf"
        const val MODE_IMMERSIVE = "immersive"

        fun fromPersisted(mode: String): PlayerLayerState = when (mode) {
            MODE_SHELF -> PlayerLayerState(queuePageOpen = true, queueMode = PlayerQueueMode.SHELF)
            MODE_IMMERSIVE -> PlayerLayerState(queuePageOpen = true, queueMode = PlayerQueueMode.IMMERSIVE)
            else -> PlayerLayerState()
        }
    }
}

internal val PlayerLayerStateSaver = listSaver<PlayerLayerState, Any>(
    save = { listOf(it.queuePageOpen, it.queueMode.name, it.legacyLyricsFullScreen) },
    restore = {
        PlayerLayerState(
            queuePageOpen = it[0] as Boolean,
            queueMode = PlayerQueueMode.valueOf(it[1] as String),
            legacyLyricsFullScreen = it[2] as Boolean
        )
    }
)
