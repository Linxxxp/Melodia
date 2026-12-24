package com.lin0721.linmusic.feature.player.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.icons.ChevronDown
import com.lin0721.linmusic.core.ui.icons.FullscreenExit
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Pause
import com.lin0721.linmusic.core.ui.icons.Play
import com.lin0721.linmusic.core.ui.icons.Repeat
import com.lin0721.linmusic.core.ui.icons.RepeatOne
import com.lin0721.linmusic.core.ui.icons.Shuffle
import com.lin0721.linmusic.core.ui.icons.Sidebar
import com.lin0721.linmusic.core.ui.icons.SkipNext
import com.lin0721.linmusic.core.ui.icons.SkipPrevious
import com.lin0721.linmusic.core.ui.icons.Sparkle
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaPlayerPanelAtStart
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.uiTween
import kotlinx.coroutines.channels.Channel

// 播放页里的播放列表整页（唱片架）：沿用全屏歌词页那一套外观（同一 Immersive 背景、同一顶栏收起按钮与整页进出），
// 顶栏下方是跟随播放进度的单行歌词，中间是 3D cover flow（居中那张自带歌名/歌手，浏览时每张都带），
// 底部一条居中的控制条（心动模式、上一首、播放/暂停、下一首、播放模式）。
// 不再挂队列弹层的标题、数量、反转/清空与模式行，也不再单独留一块底部歌曲信息。
// 手机全屏播放页与侧边停靠播放页共用这一页：窄（侧栏）与宽（全屏）走同一套响应式布局，
// 切换侧边/全屏时同页变宽变窄、不重建、不重放入场动画
@Composable
internal fun FullPlayerQueuePage(
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    isHeartModeActive: Boolean,
    playMode: PlayMode,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    colors: PlayerBackdropPalette,
    onPlayAtIndex: (Int) -> Unit,
    onToggleHeartMode: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onDismiss: () -> Unit,
    // 侧边停靠面板的「侧边 ↔ 全屏」切换；手机全屏页为 null
    onToggleSidebarFullscreen: (() -> Unit)? = null,
    isSidebarFullscreen: Boolean = false
) {
    // 空白处双击让正在播放的那张唱片回中：只递增计数，真正回中由唱片架自己落位
    var recenterRequest by remember { mutableIntStateOf(0) }
    // 整页任意触摸（拖动、点击、控制条操作）都往这里投递一次，供唱片架静置计时重新起算
    val interactionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeIn(uiTween(ScreenSlideDurationMs)),
        exit = slideOutVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeOut(uiTween(ScreenSlideDurationMs))
    ) {
        ImmersiveTheme(base = colors.base) {
            // 整页盖住下层播放页：先铺一层不透明的 base 底色，再叠沉浸背景（背景本身是半透明的，
            // 只靠它挡不住下面那张播放页，会透出封面和控件）
            PlayerBackdrop(
                base = colors.base,
                mode = BackdropMode.Immersive,
                animateMesh = isPlaying,
                modifier = Modifier
                    .fillMaxSize()
                    // 只处理落在空白处的双击（顺带吃掉这次点击，不再往下传给底层播放页）；
                    // 子级手势在 Main 阶段先拿到事件，拖动翻页、点卡片、控制条点击都不受影响
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { recenterRequest++ })
                    }
                    // Initial 阶段只观察不消费：任何触摸都重置唱片架静置计时
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                interactionChannel.trySend(Unit)
                            }
                        }
                    }
                    // 仍然不透明（挡住下层播放页），但底色去一点饱和度、再压一层自上而下的暗渐变，
                    // 回到上一版那种柔和的取色底，而不是一块实色
                    .background(
                        Brush.verticalGradient(
                            0f to colors.base.desaturate(0.30f),
                            0.55f to colors.base.desaturate(0.30f).darken(0.10f),
                            1f to colors.base.desaturate(0.30f).darken(0.24f)
                        )
                    )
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
                        onDismiss = onDismiss,
                        onToggleSidebarFullscreen = onToggleSidebarFullscreen,
                        isSidebarFullscreen = isSidebarFullscreen
                    )
                    // 歌词回到顶部：当前句 + 下一句
                    QueuePageLyricBlock(
                        lyrics = lyrics,
                        currentLyricIndex = currentLyricIndex,
                        isPlaying = isPlaying,
                        isLoading = isLyricsLoading
                    )
                    PlayQueueCoverFlow(
                        queue = queue,
                        currentIndex = currentIndex,
                        isPlaying = isPlaying,
                        onPlayAtIndex = onPlayAtIndex,
                        recenterRequest = recenterRequest,
                        interactionChannel = interactionChannel,
                        modifier = Modifier.weight(1f)
                    )
                    QueuePageControlStrip(
                        isPlaying = isPlaying,
                        isHeartModeActive = isHeartModeActive,
                        playMode = playMode,
                        onToggleHeartMode = onToggleHeartMode,
                        onPlayPrevious = onPlayPrevious,
                        onTogglePlayPause = onTogglePlayPause,
                        onPlayNext = onPlayNext,
                        onCyclePlayMode = onCyclePlayMode
                    )
                }
            }
        }
    }
}

// 底色柔化：往自身灰度方向混一点，降低饱和度但不改变明度
private fun Color.desaturate(amount: Float): Color {
    val luma = 0.299f * red + 0.587f * green + 0.114f * blue
    return lerp(this, Color(luma, luma, luma, alpha), amount)
}

private fun Color.darken(amount: Float): Color = lerp(this, Color.Black, amount)

// 顶栏与全屏歌词页同一套：左侧是侧栏/全屏切换（面板态才有）+ 收起/退出全屏按钮，
// 两个按钮并排分开不重叠；歌词单独放在这一行下方居中，不会压到图标区域
@Composable
private fun QueuePageTopBar(
    onDismiss: () -> Unit,
    onToggleSidebarFullscreen: (() -> Unit)?,
    isSidebarFullscreen: Boolean
) {
    val configuration = LocalConfiguration.current
    val isLandscapeOrWide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600
    val isPanelAtStart = LocalMelodiaPlayerPanelAtStart.current
    val coreStrings = S.player.core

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
        if (onToggleSidebarFullscreen != null) {
            MelodiaIconButton(onClick = onToggleSidebarFullscreen) {
                Icon(
                    imageVector = MelodiaIcons.Sidebar,
                    contentDescription = if (isSidebarFullscreen) coreStrings.collapseSidebarDesc else coreStrings.expandFullscreenDesc,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { scaleX = if (isPanelAtStart) -1f else 1f }
                )
            }
            Spacer(modifier = Modifier.size(4.dp))
        }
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

// 顶栏下的双行歌词：当前句加粗、字号更大，下一句小一号、透明度低一些；
// 换句时整块向上滑出/滑入一次短过渡（不做逐字动画）。无歌词时退化为「纯音乐 / 暂无歌词 / 加载点」，
// 高度留最小占位，避免整块忽有忽无把封面顶来顶去
@Composable
private fun QueuePageLyricBlock(
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isPlaying: Boolean,
    isLoading: Boolean
) {
    val currentLine = resolveMiniLyricContent(lyrics, currentLyricIndex, isLoading, S.player.lyrics)
    val nextText = if (!currentLine.dimmed && currentLine.text != null) {
        lyrics.getOrNull(currentLyricIndex + 1)?.text?.takeIf { it.isNotBlank() }
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.xl, vertical = MelodiaSpacing.sm)
            .heightIn(min = 66.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = currentLine to nextText,
            transitionSpec = {
                (slideInVertically(tween(280)) { it / 2 } + fadeIn(tween(280))) togetherWith
                    (slideOutVertically(tween(280)) { -it / 2 } + fadeOut(tween(180)))
            },
            label = "queue_page_lyric"
        ) { state ->
            val line = state.first
            val next = state.second
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (line.text == null) {
                    LoadingDotsAnimation(
                        color = MelodiaColors.TextPrimary.copy(alpha = 0.35f),
                        isPlaying = isPlaying
                    )
                } else {
                    Text(
                        text = line.text,
                        color = MelodiaColors.TextPrimary.copy(alpha = if (line.dimmed) 0.45f else 1f),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (next != null) {
                        Spacer(modifier = Modifier.size(MelodiaSpacing.sm))
                        Text(
                            text = next,
                            color = MelodiaColors.TextSecondary.copy(alpha = 0.55f),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

// 底栏控制条整体再抬高一点，离屏幕底边更远（横竖屏、窄/宽面板一致）
private val QueuePageControlBottomLift = 32.dp

// 底栏控制条：心动模式开关（开启时高亮）、上一首、播放/暂停、下一首、播放模式（列表/单曲/随机三态循环）
// 横竖屏都水平居中、整体再往中间收一点，并额外抬高离底边更远
@Composable
private fun QueuePageControlStrip(
    isPlaying: Boolean,
    isHeartModeActive: Boolean,
    playMode: PlayMode,
    onToggleHeartMode: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onCyclePlayMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = MelodiaSpacing.xl,
                end = MelodiaSpacing.xl,
                top = MelodiaSpacing.sm,
                bottom = QueuePageControlBottomLift
            ),
        horizontalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MelodiaIconButton(onClick = onToggleHeartMode) {
            Icon(
                imageVector = MelodiaIcons.Sparkle,
                contentDescription = S.player.core.heartModeDesc,
                tint = if (isHeartModeActive) MelodiaColors.Accent else MelodiaColors.TextPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
        MelodiaIconButton(onClick = onPlayPrevious) {
            Icon(
                imageVector = MelodiaIcons.SkipPrevious,
                contentDescription = S.player.core.previousDesc,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
        MelodiaIconButton(onClick = onTogglePlayPause) {
            Icon(
                imageVector = if (isPlaying) MelodiaIcons.Pause else MelodiaIcons.Play,
                contentDescription = null,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(34.dp)
            )
        }
        MelodiaIconButton(onClick = onPlayNext) {
            Icon(
                imageVector = MelodiaIcons.SkipNext,
                contentDescription = S.player.core.nextDesc,
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
        // 播放模式：图标与状态直接取 playMode，三态循环仍走 playerManager.rotatePlayMode
        MelodiaIconButton(onClick = onCyclePlayMode) {
            Icon(
                imageVector = when (playMode) {
                    PlayMode.LIST_LOOP -> MelodiaIcons.Repeat
                    PlayMode.SINGLE_LOOP -> MelodiaIcons.RepeatOne
                    PlayMode.SHUFFLE -> MelodiaIcons.Shuffle
                },
                contentDescription = S.player.core.playModeLabel(playMode),
                tint = MelodiaColors.TextPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
