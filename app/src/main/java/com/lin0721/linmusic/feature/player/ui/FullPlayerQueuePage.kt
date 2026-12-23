package com.lin0721.linmusic.feature.player.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.plugin.LayoutAlign
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.FullscreenExit
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Pause
import com.lin0721.linmusic.core.ui.icons.Play
import com.lin0721.linmusic.core.ui.icons.SkipNext
import com.lin0721.linmusic.core.ui.icons.SkipPrevious
import com.lin0721.linmusic.core.ui.icons.Sparkle
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.uiTween
import com.lin0721.linmusic.feature.podcast.domain.PodcastProgressEntry

// 全屏播放页里的播放列表整页：沿用全屏歌词页那一套外观（同一 Immersive 背景、同一顶栏收起按钮与整页进出），
// 顶栏下方是跟随播放进度的单行歌词，中间只有 3D cover flow 与居中项的歌名/歌手/序号，
// 底部左侧一条控制条（心动模式、上一首、播放/暂停、下一首）。不再挂队列弹层的标题、数量、反转/清空与模式行。
// 只在「播放页处于全屏态时点队列」这一入口使用；停靠态与播放页以外的入口仍走 PlayQueueSheet 弹层
@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    isHeartModeActive: Boolean,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    colors: PlayerBackdropPalette,
    onPlayAtIndex: (Int) -> Unit,
    onToggleHeartMode: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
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
                    QueuePageTopBar(onDismiss = onDismiss)
                    // 顶栏下方单独一行居中歌词：字号比播放页的小歌词大一号，宽屏时也只占中间一条
                    MiniLyricLine(
                        lyrics = lyrics,
                        currentLyricIndex = currentLyricIndex,
                        isPlaying = isPlaying,
                        isLoading = isLyricsLoading,
                        onClick = onOpenLyrics,
                        horizontalPadding = MelodiaSpacing.lg,
                        textAlign = LayoutAlign.CENTER,
                        marquee = true,
                        fontSize = 16.sp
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
                        isPlaying = isPlaying,
                        isHeartModeActive = isHeartModeActive,
                        onToggleHeartMode = onToggleHeartMode,
                        onPlayPrevious = onPlayPrevious,
                        onTogglePlayPause = onTogglePlayPause,
                        onPlayNext = onPlayNext
                    )
                }
            }
        }
    }
}

// 顶栏与全屏歌词页同一套：左侧收起按钮（竖屏折叠箭头、横屏/宽屏退出全屏图标），
// 歌词单独放在这一行下方居中，不会压到图标区域
@Composable
private fun QueuePageTopBar(onDismiss: () -> Unit) {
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
            .padding(top = MelodiaSpacing.md, bottom = MelodiaSpacing.xs),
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
    }
}

// 底栏控制条：心动模式开关（开启时高亮）、上一首、播放/暂停、下一首，横竖屏都水平居中；
// 样式与播放页的图标按钮一致，两边留出播放页的 MelodiaSpacing.md 边距，不贴屏幕边缘
@Composable
private fun QueuePageControlStrip(
    isPlaying: Boolean,
    isHeartModeActive: Boolean,
    onToggleHeartMode: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.md, vertical = MelodiaSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(MelodiaSpacing.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MelodiaIconButton(onClick = onToggleHeartMode) {
            Icon(
                imageVector = MelodiaIcons.Sparkle,
                contentDescription = S.player.core.heartModeDesc,
                tint = if (isHeartModeActive) MelodiaColors.Accent else MelodiaColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
        MelodiaIconButton(onClick = onPlayPrevious) {
            Icon(
                imageVector = MelodiaIcons.SkipPrevious,
                contentDescription = S.player.core.previousDesc,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
        MelodiaIconButton(onClick = onTogglePlayPause) {
            Icon(
                imageVector = if (isPlaying) MelodiaIcons.Pause else MelodiaIcons.Play,
                contentDescription = null,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
        MelodiaIconButton(onClick = onPlayNext) {
            Icon(
                imageVector = MelodiaIcons.SkipNext,
                contentDescription = S.player.core.nextDesc,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
