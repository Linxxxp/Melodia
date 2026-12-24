package com.lin0721.linmusic.feature.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.lin0721.linmusic.core.player.NowPlaying
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaNavigationBarConsumed
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaStatusBarConsumed
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.UiMotion
import com.lin0721.linmusic.core.ui.theme.rememberMelodiaPlayerPanelWidth

// Expanded 断点下的播放器展开态：默认铺在固定宽度的常驻侧栏卡片里与内容区左右并排，
// 也可切换为铺满全屏的卡片（容器结构见 MelodiaApp.kt）。内容原样复用 FullPlayerScreen，onClose/onDragClose
// 改成收起面板回迷你播放条，不走手机端"关闭播放器+可能重新拉起"那套导航记账机制。
// 卡片顶部已避开状态栏；底部仅在未延伸至手势条时避开导航栏
@Composable
fun PlayerDockPanel(
    currentTrack: NowPlaying?,
    isPlaying: Boolean,
    currentPositionProvider: () -> Long,
    duration: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    onDragClose: (Float, Float) -> Unit,
    onArtistClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onKugouArtistClick: (String) -> Unit = {},
    onKugouAlbumClick: (String) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onPlaylistEntityClick: (String, Boolean) -> Unit = { _, _ -> },
    onRadioClick: (Long) -> Unit = {},
    onNavigateToProfile: (Long) -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    // 侧栏→全屏的铺开进度（0~1）与全屏卡片的最终宽度
    fullscreenProgress: () -> Float,
    fullscreenWidth: Dp,
    isPlayerVisible: Boolean = true,
    edgeToEdgeCards: Boolean = false,
    // 侧边播放页当前是否停在唱片架页（由外部持久化记忆）
    queuePageOpen: Boolean = false,
    onQueuePageOpenChange: (Boolean) -> Unit = {},
    // 沉浸页上次停留的形态（唱片架 / 沉浸歌词），与普通播放页的歌词全屏标志互相独立
    immersiveLyricsMode: Boolean? = null,
    onImmersiveLyricsModeChange: ((Boolean) -> Unit)? = null,
    onLyricsFullScreenChange: (Boolean) -> Unit = {},
    lyricsFullScreen: Boolean? = null,
    queueControlsVisible: Boolean = true,
    onQueueControlsVisibleChange: (Boolean) -> Unit = {},
    onNavigateToPrivateChat: (Long) -> Unit = {}
) {
    if (currentTrack == null) return

    val panelWidth = rememberMelodiaPlayerPanelWidth()
    val consumedInsets = if (edgeToEdgeCards) {
        WindowInsets.statusBars
    } else {
        WindowInsets.statusBars.union(WindowInsets.navigationBars)
    }

    // 宽度由外层容器决定（侧栏宽或全屏宽）；侧栏态内容列按侧栏宽度排版，全屏排版的切换由 FullPlayerScreen 按铺开进度处理
    // 面板收起 / 被浮层遮挡时它仍然保留在组合里，此时把子树动画一并关掉：
    // 歌词、封面、动态背景等过渡在看不见的时候不再逐帧跑，重新可见时自动恢复
    val outerMotion = LocalUiMotion.current
    val scopedMotion = remember(outerMotion) { UiMotion(outerMotion.enabled) }
    val scopedMotionEnabled = outerMotion.enabled && isPlayerVisible
    SideEffect { scopedMotion.enabled = scopedMotionEnabled }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(consumedInsets)
    ) {
        CompositionLocalProvider(
            LocalMelodiaStatusBarConsumed provides true,
            LocalMelodiaNavigationBarConsumed provides !edgeToEdgeCards,
            LocalUiMotion provides scopedMotion
        ) {
            FullPlayerScreen(
                currentTrack = currentTrack,
                isPlaying = isPlaying,
                currentPositionProvider = currentPositionProvider,
                duration = duration,
                onTogglePlay = onTogglePlay,
                onSeek = onSeek,
                onClose = onClose,
                isPlayerOpen = true,
                isPlayerVisible = isPlayerVisible,
                onArtistClick = onArtistClick,
                onAlbumClick = onAlbumClick,
                onKugouArtistClick = onKugouArtistClick,
                onKugouAlbumClick = onKugouAlbumClick,
                onPlaylistClick = onPlaylistClick,
                onPlaylistEntityClick = onPlaylistEntityClick,
                onRadioClick = onRadioClick,
                onNavigateToProfile = onNavigateToProfile,
                onNavigateToPrivateChat = onNavigateToPrivateChat,
                onDragClose = onDragClose,
                fitCoverAboveNavigationBar = edgeToEdgeCards,
                fitCoverToViewport = true,
                contentMaxWidth = panelWidth,
                onToggleSidebarFullscreen = onToggleFullscreen,
                isSidebarFullscreen = isFullscreen,
                sidebarFullscreenProgress = fullscreenProgress,
                fullscreenContentWidth = fullscreenWidth,
                queuePageOpen = queuePageOpen,
                onQueuePageOpenChange = onQueuePageOpenChange,
                immersiveLyricsMode = immersiveLyricsMode,
                onImmersiveLyricsModeChange = onImmersiveLyricsModeChange,
                onLyricsFullScreenChange = onLyricsFullScreenChange,
                lyricsFullScreen = lyricsFullScreen,
                queueControlsVisible = queueControlsVisible,
                onQueueControlsVisibleChange = onQueueControlsVisibleChange
            )
        }
    }
}
