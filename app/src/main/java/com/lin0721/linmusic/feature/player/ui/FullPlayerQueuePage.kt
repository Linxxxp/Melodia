package com.lin0721.linmusic.feature.player.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.FullscreenExit
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.uiTween
import com.lin0721.linmusic.feature.podcast.domain.PodcastProgressEntry

// 全屏播放页里的播放列表整页：沿用全屏歌词页那一套外观（同一 Immersive 背景、同一顶栏收起按钮与下拉收起），
// 中间只有 3D cover flow 与居中项的歌名/歌手/序号，不再挂队列弹层的标题、数量、反转/清空与底部按钮。
// 只在「播放页处于全屏态时点队列」这一入口使用；停靠态与播放页以外的入口仍走 PlayQueueSheet 弹层
@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    colors: PlayerBackdropPalette,
    onPlayAtIndex: (Int) -> Unit,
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
                        // 与全屏播放页一致：底部让开手势条，居中项信息不会被压在系统区域内
                        .padding(bottom = melodiaNavigationBarBottomPadding())
                ) {
                    QueuePageTopBar(onDismiss = onDismiss)
                    PlayQueueCoverFlow(
                        queue = queue,
                        currentIndex = currentIndex,
                        isPlaying = isPlaying,
                        podcastProgress = podcastProgress,
                        onPlayAtIndex = onPlayAtIndex,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// 顶栏与全屏歌词页同一套：左侧收起按钮，竖屏下折叠箭头、横屏/宽屏下退出全屏图标，内边距与图标尺寸一致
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
    }
}
