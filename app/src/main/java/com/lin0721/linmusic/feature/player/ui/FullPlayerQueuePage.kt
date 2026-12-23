package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PersonalFmMode
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.PlaySource
import com.lin0721.linmusic.core.player.PlaybackController
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.resolveQueueSourceDestination
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.melodiaStatusBarTopPadding
import com.lin0721.linmusic.core.ui.theme.uiTween
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.Delete
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Sort
import com.lin0721.linmusic.feature.podcast.domain.PodcastProgressEntry

// 全屏播放页里的播放列表整页：中间是 3D cover flow，顶部是标题/反转/清空，底部沿用播放队列的模式与定时入口。
// 只在「播放页处于全屏态时点队列」这一入口使用；停靠态与播放页以外的入口仍走 PlayQueueSheet 弹层
@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
    playContext: String?,
    playSource: PlaySource?,
    onSourceClick: (() -> Unit)?,
    podcastProgress: Map<Long, PodcastProgressEntry>,
    sleepTimerRemaining: Long,
    personalFmMode: PersonalFmMode,
    onPlayAtIndex: (Int) -> Unit,
    onReverseQueue: (() -> Unit)?,
    onToggleShuffle: () -> Unit,
    onClearQueue: () -> Unit,
    onDisableRoaming: () -> Unit,
    onDisableIntelligence: () -> Unit,
    onDisablePersonalFm: () -> Unit,
    onPersonalFmModeClick: () -> Unit,
    onShowTimerClick: () -> Unit,
    onDismiss: () -> Unit
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        QueueClearConfirmDialog(
            onConfirm = {
                onClearQueue()
                showClearConfirmDialog = false
            },
            onDismiss = { showClearConfirmDialog = false }
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeIn(uiTween(ScreenSlideDurationMs)),
        exit = slideOutVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeOut(uiTween(ScreenSlideDurationMs))
    ) {
        val isPersonalFm = playContext == PlaybackController.CONTEXT_PERSONAL_FM
        val isRoaming = playContext == "similar_roaming"
        val isIntelligence = playContext == "intelligence"
        val displayQueueSize = if (isPersonalFm) {
            if (currentIndex in queue.indices) 1 else 0
        } else {
            queue.size
        }
        val currentItem = queue.getOrNull(currentIndex)
        val sourceDestination = remember(playSource, playContext, currentItem) {
            resolveQueueSourceDestination(playSource, playContext, currentItem)
        }
        val sourceLabel = sourceDestination?.label
            ?: playContext?.takeIf { it != PlaybackController.CONTEXT_PODCAST }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MelodiaColors.Background)
                .padding(
                    top = melodiaStatusBarTopPadding(),
                    bottom = melodiaNavigationBarBottomPadding()
                )
        ) {
            QueuePageHeader(
                queueSize = displayQueueSize,
                showReverseButton = !isPersonalFm && !isRoaming && !isIntelligence &&
                    displayQueueSize > 1 && onReverseQueue != null,
                showClearButton = !isPersonalFm && displayQueueSize > 1,
                onReverseClick = { onReverseQueue?.invoke() },
                onClearClick = { showClearConfirmDialog = true },
                onDismiss = onDismiss
            )

            PlayModeInfoRow(
                playMode = playMode,
                playContext = playContext,
                sourceLabel = sourceLabel,
                onSourceClick = if (onSourceClick != null && sourceDestination != null) {
                    {
                        onDismiss()
                        onSourceClick()
                    }
                } else {
                    null
                },
                personalFmMode = personalFmMode,
                compact = false,
                onToggleShuffle = onToggleShuffle,
                onDisableRoaming = onDisableRoaming,
                onDisableIntelligence = onDisableIntelligence,
                onPersonalFmModeClick = onPersonalFmModeClick
            )

            HorizontalDivider(
                color = MelodiaColors.Divider,
                modifier = Modifier.padding(horizontal = MelodiaSpacing.md)
            )

            PlayQueueCoverFlow(
                queue = queue,
                currentIndex = currentIndex,
                isPlaying = isPlaying,
                podcastProgress = podcastProgress,
                onPlayAtIndex = onPlayAtIndex,
                modifier = Modifier.weight(1f)
            )

            BottomActionRow(
                playMode = playMode,
                playContext = playContext,
                sleepTimerRemaining = sleepTimerRemaining,
                onToggleShuffle = onToggleShuffle,
                onDisableRoaming = onDisableRoaming,
                onDisableIntelligence = onDisableIntelligence,
                onDisablePersonalFm = onDisablePersonalFm,
                onShowTimerClick = onShowTimerClick
            )
        }
    }
}

@Composable
private fun QueuePageHeader(
    queueSize: Int,
    showReverseButton: Boolean,
    showClearButton: Boolean,
    onReverseClick: () -> Unit,
    onClearClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val queueStrings = S.player.queue
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.sm, vertical = MelodiaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MelodiaIconButton(onClick = onDismiss) {
            Icon(
                imageVector = MelodiaIcons.ChevronDown,
                contentDescription = S.common.close,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.width(MelodiaSpacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = queueStrings.queueTitle,
                color = MelodiaColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = queueStrings.queueTotalCount(queueSize),
                color = MelodiaColors.TextSecondary,
                fontSize = 12.sp
            )
        }
        if (showReverseButton) {
            MelodiaIconButton(onClick = onReverseClick) {
                Icon(
                    imageVector = MelodiaIcons.Sort,
                    contentDescription = queueStrings.reverseOrderDesc,
                    tint = MelodiaColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (showClearButton) {
            MelodiaIconButton(onClick = onClearClick) {
                Icon(
                    imageVector = MelodiaIcons.Delete,
                    contentDescription = queueStrings.clearQueueDesc,
                    tint = MelodiaColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
