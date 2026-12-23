package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.Repeat
import com.lin0721.linmusic.core.ui.icons.RepeatOne
import com.lin0721.linmusic.core.ui.icons.Shuffle
import com.lin0721.linmusic.core.ui.icons.SkipNext
import com.lin0721.linmusic.core.ui.icons.SkipPrevious
import com.lin0721.linmusic.core.ui.icons.Sparkle
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.uiSpring
import com.lin0721.linmusic.core.ui.theme.uiTween

// 全屏播放页状态下的播放队列整页：3D cover flow 封面流 + 顶栏歌词 + 底部播控条。
// 先铺一层不透明底色，再叠沉浸式背景，避免透出底层播放页
@Composable
fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
    colors: PlayerBackdropPalette,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    isHeartMode: Boolean,
    isHeartModeAvailable: Boolean,
    onTogglePlay: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayAtIndex: (Int) -> Unit,
    onToggleHeartMode: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = uiSpring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + fadeIn(uiTween(220)),
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = uiSpring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + fadeOut(uiTween(180)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.base)
                // 空白处无子节点接管触摸，拦住防止穿透到底层播放页
                .pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
                }
        ) {
            PlayerBackdrop(
                base = colors.base,
                mode = BackdropMode.Immersive,
                animateMesh = isPlaying,
                modifier = Modifier.matchParentSize()
            )
            ImmersiveTheme(colors.base) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    QueuePageTopBar(
                        lyrics = lyrics,
                        currentLyricIndex = currentLyricIndex,
                        isLyricsLoading = isLyricsLoading,
                        isPlaying = isPlaying,
                        onClose = onClose
                    )
                    PlayQueueCoverFlow(
                        queue = queue,
                        currentIndex = currentIndex,
                        isPlaying = isPlaying,
                        onPlayAtIndex = onPlayAtIndex,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                    QueuePageControlStrip(
                        isPlaying = isPlaying,
                        playMode = playMode,
                        isHeartMode = isHeartMode,
                        isHeartModeAvailable = isHeartModeAvailable,
                        onTogglePlay = onTogglePlay,
                        onPlayNext = onPlayNext,
                        onPlayPrevious = onPlayPrevious,
                        onToggleHeartMode = onToggleHeartMode,
                        onCyclePlayMode = onCyclePlayMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = MelodiaSpacing.lg)
                            .padding(bottom = MelodiaSpacing.md)
                    )
                }
            }
        }
    }
}

// 顶栏：收起按钮 + 单行歌词
@Composable
private fun QueuePageTopBar(
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    isPlaying: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.sm, vertical = MelodiaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MelodiaIconButton(onClick = onClose) {
            Icon(
                MelodiaIcons.ChevronDown,
                contentDescription = null,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(32.dp)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(end = MelodiaSpacing.md)
        ) {
            MiniLyricLine(
                lyrics = lyrics,
                currentLyricIndex = currentLyricIndex,
                isPlaying = isPlaying,
                isLoading = isLyricsLoading,
                horizontalPadding = 0.dp,
                marquee = true
            )
        }
    }
}

// 底栏播控条：心动模式、上一首、播放暂停、下一首、播放模式三态
@Composable
fun QueuePageControlStrip(
    isPlaying: Boolean,
    playMode: PlayMode,
    isHeartMode: Boolean,
    isHeartModeAvailable: Boolean,
    onTogglePlay: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onToggleHeartMode: () -> Unit,
    onCyclePlayMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coreStrings = S.player.core
    Box(modifier = modifier) {
        val heartTint = when {
            !isHeartModeAvailable -> MelodiaColors.TextSecondary.copy(alpha = 0.35f)
            isHeartMode -> MaterialTheme.colorScheme.primary
            else -> MelodiaColors.TextSecondary
        }
        MelodiaIconButton(
            onClick = onToggleHeartMode,
            enabled = isHeartModeAvailable,
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            Icon(
                MelodiaIcons.Sparkle,
                contentDescription = coreStrings.heartModeDesc,
                tint = heartTint,
                modifier = Modifier.size(26.dp)
            )
        }
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MelodiaIconButton(onClick = onPlayPrevious, style = MelodiaPress.Transport) {
                Icon(
                    MelodiaIcons.SkipPrevious,
                    contentDescription = coreStrings.previousDesc,
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(36.dp)
                )
            }
            PlayPauseFab(isPlaying = isPlaying, onTogglePlay = onTogglePlay, scale = 0.78f)
            MelodiaIconButton(onClick = onPlayNext, style = MelodiaPress.Transport) {
                Icon(
                    MelodiaIcons.SkipNext,
                    contentDescription = coreStrings.nextDesc,
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
        MelodiaIconButton(
            onClick = onCyclePlayMode,
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Icon(
                imageVector = when (playMode) {
                    PlayMode.LIST_LOOP -> MelodiaIcons.Repeat
                    PlayMode.SINGLE_LOOP -> MelodiaIcons.RepeatOne
                    PlayMode.SHUFFLE -> MelodiaIcons.Shuffle
                },
                contentDescription = coreStrings.playModeLabel(playMode),
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
