package com.lin0721.linmusic.feature.player.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.FullscreenExit
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Shuffle
import com.lin0721.linmusic.core.ui.icons.Subtitles
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.uiTween
import com.lin0721.linmusic.feature.podcast.domain.PodcastProgressEntry

// 全屏播放页里的播放列表整页：沿用全屏歌词页那一套外观（同一 Immersive 背景、同一顶栏收起按钮与整页进出），
// 顶栏右侧是跟随播放进度的单行歌词，中间只有 3D cover flow 与居中项的歌名/歌手/序号，
// 底部左侧一条控制条（随机播放、显示歌词）。不再挂队列弹层的标题、数量、反转/清空与模式行。
// 只在「播放页处于全屏态时点队列」这一入口使用；停靠态与播放页以外的入口仍走 PlayQueueSheet 弹层
@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    colors: PlayerBackdropPalette,
    onPlayAtIndex: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onOpenLyrics: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeIn(uiTween(ScreenSlideDurationMs)),
        exit = slideOutVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeOut(uiTween(ScreenSlideDurationMs))
    ) {
        ImmersiveTheme(base = colors.base) {
            PlayerBackdrop(
                base = colors.base,
                mode = BackdropMode.Immersive,
                animateMesh = isPlaying,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.statusBars
                                .union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Top)
                        )
                        // 与全屏播放页一致：底部让开手势条，居中项信息与控制条不会被压在系统区域内
                        .padding(bottom = melodiaNavigationBarBottomPadding())
                ) {
                    QueuePageTopBar(
                        lyrics = lyrics,
                        currentLyricIndex = currentLyricIndex,
                        isLyricsLoading = isLyricsLoading,
                        isPlaying = isPlaying,
                        onOpenLyrics = onOpenLyrics,
                        onDismiss = onDismiss
                    )
                    PlayQueueCoverFlow(
                        queue = queue,
                        currentIndex = currentIndex,
                        isPlaying = isPlaying,
                        podcastProgress = podcastProgress,
                        onPlayAtIndex = onPlayAtIndex,
                        modifier = Modifier.weight(1f)
                    )
                    QueuePageControlStrip(
                        playMode = playMode,
                        onToggleShuffle = onToggleShuffle,
                        onOpenLyrics = onOpenLyrics
                    )
                }
            }
        }
    }
}

// 顶栏与全屏歌词页同一套：左侧收起按钮（竖屏折叠箭头、横屏/宽屏退出全屏图标），
// 右侧是播放页同款的单行歌词，二者同一行排布，歌词不会跑到图标下面
@Composable
private fun QueuePageTopBar(
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    isPlaying: Boolean,
    onOpenLyrics: () -> Unit,
    onDismiss: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscapeOrWide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isLandscapeOrWide) MelodiaSpacing.lg else MelodiaSpacing.sm,
                end = if (isLandscapeOrWide) MelodiaSpacing.lg else 6.dp
            )
            .padding(vertical = MelodiaSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MelodiaIconButton(onClick = onDismiss) {
            Icon(
                imageVector = if (isLandscapeOrWide) MelodiaIcons.FullscreenExit else MelodiaIcons.ChevronDown,
                contentDescription = S.common.close,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp)
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            MiniLyricLine(
                lyrics = lyrics,
                currentLyricIndex = currentLyricIndex,
                isPlaying = isPlaying,
                isLoading = isLyricsLoading,
                onClick = onOpenLyrics,
                horizontalPadding = MelodiaSpacing.xs,
                marquee = true
            )
        }
    }
}

// 底栏左侧的控制条：随机播放（开启时高亮）与显示歌词，样式与播放页的图标按钮一致
@Composable
private fun QueuePageControlStrip(
    playMode: PlayMode,
    onToggleShuffle: () -> Unit,
    onOpenLyrics: () -> Unit
) {
    val shuffleActive = playMode == PlayMode.SHUFFLE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.sm, vertical = MelodiaSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MelodiaIconButton(onClick = onToggleShuffle) {
            Icon(
                imageVector = MelodiaIcons.Shuffle,
                contentDescription = S.player.core.playModeShuffle,
                tint = if (shuffleActive) MelodiaColors.Accent else MelodiaColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
        MelodiaIconButton(onClick = onOpenLyrics) {
            Icon(
                imageVector = MelodiaIcons.Subtitles,
                contentDescription = S.player.lyrics.showLyricsButton,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
