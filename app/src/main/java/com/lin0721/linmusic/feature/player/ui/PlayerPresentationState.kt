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
    // 沉浸态必须同时满足队列页打开且形态为 IMMERSIVE，任何关闭态都不会伪装成沉浸
    val immersiveLyricsMode: Boolean get() = queuePageOpen && queueMode == PlayerQueueMode.IMMERSIVE

    // 对外暴露的「歌词全屏」统一派生值，不再作为独立可写状态与队列页组合
    val lyricsFullScreen: Boolean
        get() = immersiveLyricsMode || legacyLyricsFullScreen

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

// 层内形态迁移唯一入口：所有入口/收起都只改当前层的 PlayerLayerState，绝不写宿主层标记。
// 收起语义固定为同模式逐级上收：沉浸 → 唱片架 → 普通播放页，任何收起路径都不改变侧边/全屏模式。
internal fun PlayerLayerState.enterShelf(): PlayerLayerState =
    copy(queuePageOpen = true, queueMode = PlayerQueueMode.SHELF, legacyLyricsFullScreen = false)

internal fun PlayerLayerState.enterImmersive(): PlayerLayerState =
    copy(queuePageOpen = true, queueMode = PlayerQueueMode.IMMERSIVE, legacyLyricsFullScreen = false)

internal fun PlayerLayerState.exitQueuePage(): PlayerLayerState =
    copy(
        queuePageOpen = false,
        queueMode = PlayerQueueMode.SHELF,
        legacyLyricsFullScreen = false
    )

internal fun PlayerLayerState.exitImmersive(): PlayerLayerState = when {
    // 插件自定义歌词覆盖层：收起后回到同层普通播放页
    legacyLyricsFullScreen -> copy(
        queuePageOpen = false,
        queueMode = PlayerQueueMode.SHELF,
        legacyLyricsFullScreen = false
    )
    // 标准沉浸层：无论侧边还是全屏，先退回本模式唱片架（不改变侧边/全屏模式）
    else -> copy(
        queuePageOpen = true,
        queueMode = PlayerQueueMode.SHELF,
        legacyLyricsFullScreen = false
    )
}

// 显式切换侧边/全屏模式时，把当前内容层级对齐到目标层，禁止「全屏唱片架 → 侧边普通」这类跨模式下落
internal fun PlayerLayerState.withContentLevelOf(source: PlayerLayerState): PlayerLayerState =
    copy(
        queuePageOpen = source.queuePageOpen,
        queueMode = source.queueMode,
        legacyLyricsFullScreen = source.legacyLyricsFullScreen
    )

// 只有全屏层的沉浸才允许面板铺满宽度并去系统栏 inset；侧边沉浸必须保持停靠面板尺寸
internal fun panelUsesFullscreenEdgeToEdge(
    isPanelFullscreen: Boolean,
    presentation: PlayerLayerState
): Boolean = isPanelFullscreen && presentation.lyricsFullScreen

// 面板容器宽度进度：侧边层恒为 0（固定停靠宽度）；全屏沉浸直接 1，其余跟随全屏切换动画
internal fun panelContainerWidthProgress(
    isPanelFullscreen: Boolean,
    panelFullscreenProgress: Float,
    fullscreenEdgeToEdgeLyrics: Boolean
): Float = when {
    !isPanelFullscreen -> 0f
    fullscreenEdgeToEdgeLyrics -> 1f
    else -> panelFullscreenProgress.coerceIn(0f, 1f)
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
