package com.lin0721.linmusic.feature.player.ui

import android.util.Log
import android.widget.Toast
import com.lin0721.linmusic.BuildConfig
import com.lin0721.linmusic.core.source.MusicPlatform
import com.lin0721.linmusic.feature.localmusic.ui.rememberLocalLikeTarget
import kotlinx.coroutines.flow.flowOf
import com.lin0721.linmusic.core.preferences.PlayerCardEntries
import com.lin0721.linmusic.core.plugin.LocalPluginCards
import com.lin0721.linmusic.core.plugin.PlayerLayoutView
import com.lin0721.linmusic.core.plugin.PlayerLayoutArea
import com.lin0721.linmusic.core.plugin.LayoutCoverColors
import com.lin0721.linmusic.core.plugin.LocalLayoutCoverColors
import com.lin0721.linmusic.core.plugin.LocalLayoutEnvironment
import com.lin0721.linmusic.core.plugin.androidPlayerLayout
import com.lin0721.linmusic.core.plugin.LocalPlayerLayouts
import com.lin0721.linmusic.core.plugin.LayoutHeader
import com.lin0721.linmusic.core.plugin.LayoutNodeType
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.scrollBy
import com.lin0721.linmusic.core.comment.domain.CommentFloorState
import com.lin0721.linmusic.core.comment.ui.CommentFloorScreen
import com.lin0721.linmusic.core.comment.ui.CommentFullScreen
import com.lin0721.linmusic.core.comment.ui.CommentsState
import com.lin0721.linmusic.core.ui.skin.CoverGroup
import com.lin0721.linmusic.core.ui.skin.isCoverBackdrop
import com.lin0721.linmusic.core.ui.theme.ImmersiveTheme
import com.lin0721.linmusic.core.ui.theme.KeepScreenOnWhile
import com.lin0721.linmusic.core.ui.theme.LightStatusBarIconsWhile
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.theme.PlayerBackdropPalette
import com.lin0721.linmusic.core.ui.theme.ScreenSlideDurationMs
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.lin0721.linmusic.core.ui.back.MelodiaDismissBackHandler
import com.lin0721.linmusic.core.ui.back.backDismissPreview
import com.lin0721.linmusic.core.ui.back.rememberBackDismissState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lin0721.linmusic.core.download.ui.DownloadQualityPickerSheet
import com.lin0721.linmusic.core.i18n.AppI18n
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.lanlink.PlaybackTarget
import com.lin0721.linmusic.core.lanlink.RoutingPlaybackController
import com.lin0721.linmusic.core.model.composePlaybackInfoLabel
import com.lin0721.linmusic.core.model.playbackQualityLabel
import com.lin0721.linmusic.core.model.playbackSourceLabel
import com.lin0721.linmusic.core.player.NowPlaying
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.player.QueueItem
import com.lin0721.linmusic.core.player.QueueReplaceEvent
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.PlayerManager
import com.lin0721.linmusic.core.player.CoverSizeLarge
import com.lin0721.linmusic.core.player.coverUrlForSize
import com.lin0721.linmusic.core.player.rememberQueueItemCoverUrl
import com.lin0721.linmusic.core.platform.AlbumId
import com.lin0721.linmusic.core.platform.ArtistId
import com.lin0721.linmusic.core.ui.components.ArtistPickerEntry
import com.lin0721.linmusic.core.ui.components.CollectPromptEffect
import com.lin0721.linmusic.core.ui.components.ArtistPickerSheet
import com.lin0721.linmusic.core.ui.components.CoverPreviewBounds
import com.lin0721.linmusic.core.ui.components.LocalCoverPreview
import com.lin0721.linmusic.core.ui.components.SwipeQueueTarget
import com.lin0721.linmusic.core.ui.components.SwipeToSkipCover
import com.lin0721.linmusic.core.share.ShareCardKind
import com.lin0721.linmusic.core.share.SongShareLink
import com.lin0721.linmusic.core.ui.components.ToastManager
import com.lin0721.linmusic.core.ui.theme.playerBackdrop
import com.lin0721.linmusic.core.ui.theme.themedCoverBase
import com.lin0721.linmusic.feature.player.share.LyricShareSheet
import com.lin0721.linmusic.core.ui.theme.FallbackBackdropPalette
import com.lin0721.linmusic.core.ui.theme.MelodiaOrientationClass
import com.lin0721.linmusic.core.ui.theme.PaletteMemoryCache
import com.lin0721.linmusic.core.ui.theme.PanelReflowFadeFromAlpha
import com.lin0721.linmusic.core.ui.theme.PanelReflowFadeSpec
import com.lin0721.linmusic.core.ui.theme.extractBackdropPaletteFromUrl
import com.lin0721.linmusic.core.ui.theme.melodiaNavigationBarBottomPadding
import com.lin0721.linmusic.core.ui.theme.melodiaStatusBarTopPadding
import com.lin0721.linmusic.core.ui.theme.rememberMelodiaOrientationClass
import com.lin0721.linmusic.core.ui.theme.rememberMelodiaPlayerPanelWidth
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaPlayerPanelAtStart
import com.lin0721.linmusic.core.player.PlaySource
import com.lin0721.linmusic.core.player.PlaybackController
import com.lin0721.linmusic.core.player.PodcastSeekPolicy
import com.lin0721.linmusic.core.player.PodcastSpeedPolicy
import com.lin0721.linmusic.core.player.QueueSourceDestination
import com.lin0721.linmusic.core.player.resolveQueueSourceDestination
import com.lin0721.linmusic.core.preferences.FullPlayerCard
import com.lin0721.linmusic.core.preferences.SettingsPreferences
import com.lin0721.linmusic.core.ui.theme.uiTween
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

// 插件宽屏布局与竖排的交叉淡化区间（宿主排版已改成单列 + 歌词栏宽度动画，不再交叉淡化）。
// 两段必须重叠：否则在切换点上两套都接近全透明，会露出一两帧背景，看起来就是闪白/闪黑
private const val WideCrossfadeStart = 0.45f
private const val WideCrossfadeEnd = 0.75f

// 竖屏全屏时内容列占卡片宽度的比例
internal const val PortraitFullscreenColumnFraction = 0.62f

@Composable
fun FullPlayerScreen(
    currentTrack: NowPlaying?,
    currentPositionProvider: () -> Long,
    duration: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    isPlayerOpen: Boolean,
    onArtistClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onKugouArtistClick: (String) -> Unit = {},
    onKugouAlbumClick: (String) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onPlaylistEntityClick: (String, Boolean) -> Unit = { _, _ -> },
    onRadioClick: (Long) -> Unit = {},
    onNavigateToProfile: (Long) -> Unit = {},
    onNavigateToPrivateChat: (Long) -> Unit = {},
    onDragClose: (Float, Float) -> Unit = { _, _ -> },
    // 手机全屏：封面按可用高度收缩，快捷操作行需让开导航栏
    fitCoverAboveNavigationBar: Boolean = false,
    // 以下为平板常驻面板用，手机全屏保持默认值
    // 封面按可用高度收缩，保证首屏完整显示到快捷操作行
    fitCoverToViewport: Boolean = false,
    // 播放内容列的最大宽度，超出部分只铺背景、内容列居中
    contentMaxWidth: Dp = Dp.Unspecified,
    onToggleSidebarFullscreen: (() -> Unit)? = null,
    // 3.5.25 全屏层横滑收起的方向回调：宿主按方向写入停靠侧（既有侧边栏左/右设置）后再收起；null 时退回上面的回调
    onFullscreenCollapseSwipeByDirection: ((SwipeDirectionIntent) -> Unit)? = null,
    isSidebarFullscreen: Boolean = false,
    // 侧栏→全屏的铺开进度（0 侧栏、1 全屏）与全屏时的卡片宽度。横屏全屏换成宽屏两栏排版，
    // 铺开过程中两套排版各按最终宽度排一次、交叉淡入淡出；竖屏全屏沿用竖排列表，按比例放宽并居中
    sidebarFullscreenProgress: (() -> Float)? = null,
    fullscreenContentWidth: Dp = Dp.Unspecified,
    // 当前宿主层的完整形态（播放页 / 唱片架 / 沉浸歌词）；侧边停靠层与全屏层各自独立持有
    presentation: PlayerLayerState? = null,
    onPresentationChange: ((PlayerLayerState) -> Unit)? = null,
    isPlayerVisible: Boolean = isPlayerOpen,
    onLyricsControlsVisibilityChange: (Boolean) -> Unit = {},
    queueControlsVisible: Boolean = true,
    onQueueControlsVisibleChange: (Boolean) -> Unit = {}
) {
    // 播放区透出皮肤背景图或动态封面视频过渡过半时按深色配色渲染，保证浅色主题下的可读性
    val outerIsDark = MelodiaColors.IsDark
    val dynamicCoverProgress = remember { Animatable(0f) }
    LaunchedEffect(currentTrack == null) {
        if (currentTrack == null) {
            dynamicCoverProgress.snapTo(0f)
        }
    }
    val playerBackdrop = isCoverBackdrop(CoverGroup.PLAYER) &&
        LocalPlayerLayouts.current.androidPlayerLayout(
            rememberMelodiaOrientationClass() == MelodiaOrientationClass.Landscape)?.canvasScript == null
    val isDynamicCoverImmersive by remember {
        derivedStateOf { dynamicCoverProgress.value >= 0.5f }
    }
    val immersiveActive = playerBackdrop || isDynamicCoverImmersive
    LightStatusBarIconsWhile(isPlayerOpen && immersiveActive && onToggleSidebarFullscreen == null)
    // 打开播放页时各区块播一次入场；侧栏 ↔ 全屏排版互换会重建区块，这里置为 true 让它们直接落位，
    // 避免收回/展开时封面等内容再自下而上弹一次
    var skipItemEnter by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        skipItemEnter = true
    }
    PlayerTintScope(
        immersiveBackdrop = playerBackdrop,
        progressProvider = { dynamicCoverProgress.value }
    ) {
        val playerCoverBoundsHolder = remember { PlayerCoverBoundsHolder() }
        CompositionLocalProvider(
            LocalFullPlayerSkipItemEnter provides skipItemEnter,
            LocalPlayerCoverBounds provides playerCoverBoundsHolder
        ) {
        FullPlayerScreenContent(
            currentTrack = currentTrack,
            currentPositionProvider = currentPositionProvider,
            duration = duration,
            onTogglePlay = onTogglePlay,
            onSeek = onSeek,
            onClose = onClose,
            isPlayerOpen = isPlayerOpen,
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
            fitCoverAboveNavigationBar = fitCoverAboveNavigationBar,
            fitCoverToViewport = fitCoverToViewport,
            contentMaxWidth = contentMaxWidth,
            // 停靠面板宽（contentMaxWidth 即停靠面板宽）：首次以全屏态组合时侧边端点用它解析停靠宽
            dockedPanelWidthHint = contentMaxWidth,
            onToggleSidebarFullscreen = onToggleSidebarFullscreen,
            onFullscreenCollapseSwipeByDirection = onFullscreenCollapseSwipeByDirection,
            isSidebarFullscreen = isSidebarFullscreen,
            sidebarFullscreenProgress = sidebarFullscreenProgress,
            fullscreenContentWidth = fullscreenContentWidth,
            presentation = presentation,
            onPresentationChange = onPresentationChange,
            isPlayerVisible = isPlayerVisible,
            onLyricsControlsVisibilityChange = onLyricsControlsVisibilityChange,
            queueControlsVisible = queueControlsVisible,
            onQueueControlsVisibleChange = onQueueControlsVisibleChange,
            dynamicCoverProgress = dynamicCoverProgress,
            outerIsDark = outerIsDark
        )
        }
    }
}

@Composable
private fun PlayerTintScope(
    immersiveBackdrop: Boolean,
    progressProvider: () -> Float,
    content: @Composable () -> Unit
) {
    // 切换沉浸配色时保留内容状态，否则动态封面播放器会被销毁重建并反复触发切换
    val currentContent by rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { currentContent() } }
    if (immersiveBackdrop) {
        ImmersiveTheme(base = null, content = movableContent)
    } else {
        val progress = progressProvider().coerceIn(0f, 1f)
        if (progress > 0f) {
            ImmersiveTheme(base = null, fraction = progress, content = movableContent)
        } else {
            movableContent()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullPlayerScreenContent(
    currentTrack: NowPlaying?,
    currentPositionProvider: () -> Long,
    duration: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    isPlayerOpen: Boolean,
    onArtistClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onKugouArtistClick: (String) -> Unit = {},
    onKugouAlbumClick: (String) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onPlaylistEntityClick: (String, Boolean) -> Unit = { _, _ -> },
    onRadioClick: (Long) -> Unit = {},
    onNavigateToProfile: (Long) -> Unit = {},
    onNavigateToPrivateChat: (Long) -> Unit = {},
    onDragClose: (Float, Float) -> Unit = { _, _ -> },
    // 手机全屏：封面按可用高度收缩，快捷操作行需让开导航栏
    fitCoverAboveNavigationBar: Boolean = false,
    // 以下为平板常驻面板用，手机全屏保持默认值
    // 封面按可用高度收缩，保证首屏完整显示到快捷操作行
    fitCoverToViewport: Boolean = false,
    // 播放内容列的最大宽度，超出部分只铺背景、内容列居中
    contentMaxWidth: Dp = Dp.Unspecified,
    onToggleSidebarFullscreen: (() -> Unit)? = null,
    // 3.5.25 全屏层横滑收起的方向回调：宿主按方向写入停靠侧（既有侧边栏左/右设置）后再收起；null 时退回上面的回调
    onFullscreenCollapseSwipeByDirection: ((SwipeDirectionIntent) -> Unit)? = null,
    isSidebarFullscreen: Boolean = false,
    // 侧栏→全屏的铺开进度（0 侧栏、1 全屏）与全屏时的卡片宽度。横屏全屏换成宽屏两栏排版，
    // 铺开过程中两套排版各按最终宽度排一次、交叉淡入淡出；竖屏全屏沿用竖排列表，按比例放宽并居中
    sidebarFullscreenProgress: (() -> Float)? = null,
    fullscreenContentWidth: Dp = Dp.Unspecified,
    // 宿主停靠面板的内容宽度：队列层首次以全屏态组合时解析停靠端点用
    dockedPanelWidthHint: Dp = Dp.Unspecified,
    // 当前宿主层的完整形态（播放页 / 唱片架 / 沉浸歌词）；不传时使用本组件内部状态
    presentation: PlayerLayerState? = null,
    onPresentationChange: ((PlayerLayerState) -> Unit)? = null,
    isPlayerVisible: Boolean = isPlayerOpen,
    onLyricsControlsVisibilityChange: (Boolean) -> Unit = {},
    queueControlsVisible: Boolean = true,
    onQueueControlsVisibleChange: (Boolean) -> Unit = {},
    dynamicCoverProgress: Animatable<Float, AnimationVector1D>,
    outerIsDark: Boolean
) {
    val motion = LocalUiMotion.current
    if (currentTrack == null) return

    val context = LocalContext.current
    val coverPreview = LocalCoverPreview.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val viewModel: PlayerViewModel = koinViewModel()
    val settingsPreferences: SettingsPreferences = koinInject()
    // 输出设备切换为 Android 专属能力，不在跨平台接口里
    val playerManager: PlayerManager = koinInject()
    val routingController: RoutingPlaybackController = koinInject()
    val activeTarget by routingController.activeTarget.collectAsStateWithLifecycle()
    val dlnaCastManager: com.lin0721.linmusic.core.dlna.DlnaCastManager = koinInject()
    val dlnaTarget by dlnaCastManager.target.collectAsStateWithLifecycle()
    val remoteDeviceName = (activeTarget as? PlaybackTarget.Remote)?.peer?.deviceName
        ?: (dlnaTarget as? com.lin0721.linmusic.core.dlna.DlnaCastManager.CastTarget.Dlna)?.device?.friendlyName
    val lyricPositionProvider: () -> Long = {
        // 保留采样状态的读取依赖，让暂停时的手动跳转也触发重绘；
        // 扫色进度使用当前生效控制器（本机或远端）的平滑推进时钟。
        currentPositionProvider()
        viewModel.playerManager.currentPositionNow()
    }
    val songDetailState by viewModel.songDetailState.collectAsStateWithLifecycle()
    val songDetail = songDetailState.songDetail
    // 播放意图：点了播放即为真，切歌/缓冲/换源间隙保持不变；用户暂停/媒体键当帧置 false
    val playWhenReady by viewModel.playerManager.playWhenReady.collectAsStateWithLifecycle()
    val playbackTerminalState by viewModel.playerManager.playbackTerminalState.collectAsStateWithLifecycle()
    // 所有暂停相关视觉统一消费这一份判定：意图为准零延迟，显式终态单独归类
    val playbackVisualState = resolvePlaybackVisualState(
        playWhenReady = playWhenReady,
        terminalState = playbackTerminalState
    )
    val visualPlaying = playbackVisualState.isPlayingVisual
    val currentLyricIndex by viewModel.currentLyricIndex.collectAsStateWithLifecycle()
    val activeLyricIndices by viewModel.activeLyricIndices.collectAsStateWithLifecycle()
    val playContext by viewModel.playerManager.playContext.collectAsStateWithLifecycle()
    val playSource by viewModel.playerManager.playSource.collectAsStateWithLifecycle()
    val personalFmMode by viewModel.personalFmMode.collectAsStateWithLifecycle()
    val isPersonalFm = playContext == PlaybackController.CONTEXT_PERSONAL_FM
    val sleepTimerRemaining by viewModel.sleepTimerRemaining.collectAsStateWithLifecycle()
    val commentsState by viewModel.commentsState.collectAsStateWithLifecycle()
    val activeQuality by viewModel.activeQuality.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playerManager.playbackSpeed.collectAsStateWithLifecycle()
    val exclusiveOutput by settingsPreferences.exclusiveOutput.collectAsStateWithLifecycle(false)
    val defaultDownloadQuality by viewModel.defaultDownloadQuality.collectAsStateWithLifecycle()
    val askDownloadQuality by viewModel.askDownloadQuality.collectAsStateWithLifecycle()
    val collectState by viewModel.collectState.collectAsStateWithLifecycle()
    val playMode by viewModel.playerManager.playMode.collectAsStateWithLifecycle()
    val playerButtonLayout by viewModel.playerButtonLayout.collectAsStateWithLifecycle()
    // 心动激活态与播放顺序四态共用同一个 playMode 状态，不再读独立 flag
    val intelligencePreferred = playMode.isHeartMode
    val queue by viewModel.playerManager.queue.collectAsStateWithLifecycle()
    val queueReplaceEvent by viewModel.playerManager.queueReplaceEvent.collectAsStateWithLifecycle()
    val currentQueueIndex by viewModel.playerManager.currentIndex.collectAsStateWithLifecycle()
    val currentQueueItem by viewModel.playerManager.currentQueueItem.collectAsStateWithLifecycle()
    val onDislikeNotSupported: () -> Unit = {
        Toast.makeText(context, AppI18n.current.player.core.fmOnlyDislikeToast, Toast.LENGTH_SHORT).show()
    }
    val previousQueueItem by viewModel.playerManager.previousQueueItem.collectAsStateWithLifecycle()
    val nextQueueItem by viewModel.playerManager.nextQueueItem.collectAsStateWithLifecycle()
    var showQueueSheet by remember { mutableStateOf(false) }
    // 播放页 / 唱片架 / 沉浸歌词合并为一份不可拆分的层状态，避免多个布尔组合出非法现场；
    // 受控时由宿主按层（侧边停靠 / 全屏）独立持有，未受控时保留在本组件内部
    var localPresentation by rememberSaveable(stateSaver = PlayerLayerStateSaver) {
        mutableStateOf(PlayerLayerState())
    }
    val controlledPresentation = presentation
    val layerState = controlledPresentation ?: localPresentation
    val updateLayerState: (((PlayerLayerState) -> PlayerLayerState)) -> Unit = { transform ->
        val current = controlledPresentation ?: localPresentation
        val next = transform(current)
        if (next != current) {
            if (controlledPresentation != null) {
                onPresentationChange?.invoke(next)
            } else {
                localPresentation = next
            }
            if (BuildConfig.DEBUG) {
                Log.d(
                    "MelodiaPresentation",
                    "state written: $current -> $next (isPanelFullscreen=$isSidebarFullscreen sideDocked=${onToggleSidebarFullscreen != null && !isSidebarFullscreen})"
                )
            }
        }
    }
    val showImmersiveLyrics = layerState.immersiveLyricsMode
    val showQueuePage = layerState.queuePageOpen
    val isLyricsFullScreen = layerState.lyricsFullScreen
    val isFullscreenPanel = onToggleSidebarFullscreen != null && isSidebarFullscreen
    val sideDockedLayer = onToggleSidebarFullscreen != null && !isSidebarFullscreen
    val updateQueuePage: (Boolean) -> Unit = { open ->
        updateLayerState { current ->
            // 进入队列页回到上次停留的唱片架/沉浸形态；收起保留记忆
            if (open) current.enterRememberedQueueForm() else current.exitQueuePage()
        }
    }
    // 左上角主按钮二元切换：唱片架/沉浸 → 普通播放页（直接返回，不再先退回唱片架三态循环）
    val exitQueueForm: () -> Unit = {
        updateLayerState { current -> current.exitQueuePage() }
    }
    val closeLyricsFullScreen: () -> Unit = {
        updateLayerState { current -> current.exitImmersive() }
    }
    var showPersonalFmModeSheet by remember { mutableStateOf(false) }
    // 底栏浮动控制条跟随最后一次触摸的横向位置；默认靠左
    var controlsOnRight by remember { mutableStateOf(false) }
    // 3.5.27：展开成全屏后控制栏「首次出现」按当前停靠侧镜像进场（一次性标记）：
    // 侧边停靠期间装填，翻转到全屏的那一帧把跟随侧写为停靠侧（左停靠从左落位、右停靠镜像从右落位），
    // 写入即清除——落位后的触摸换侧 / 静置隐藏后再唤起仍走原路径（90/130ms 淡出淡入不变）。
    // 左停靠写入 false 与 3.5.26 默认值相同，左侧表现逐 dp 不变；手机全屏（无停靠）永不触发
    var entrySideArmed by remember { mutableStateOf(false) }
    val panelAtStartForEntry = LocalMelodiaPlayerPanelAtStart.current
    LaunchedEffect(sideDockedLayer, panelAtStartForEntry) {
        if (sideDockedLayer) {
            entrySideArmed = true
        } else if (entrySideArmed) {
            controlsOnRight = controlBarEntrySideOnRight(panelAtStartForEntry)
            entrySideArmed = false
        }
    }
    // 手机全屏歌词盖住状态栏且是有色底，浅色主题下状态栏图标切为浅色
    LightStatusBarIconsWhile(
        isPlayerOpen && isLyricsFullScreen && onToggleSidebarFullscreen == null &&
            LocalPlayerLayouts.current[PlayerLayoutArea.ANDROID_LYRICS]?.hasCustomBackdrop != true
    )

    LaunchedEffect(isLyricsFullScreen) {
        if (!isLyricsFullScreen) {
            onLyricsControlsVisibilityChange(true)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (controlledPresentation == null) {
                onLyricsControlsVisibilityChange(true)
            }
        }
    }
    var showMoreOptionsSheet by remember { mutableStateOf(false) }
    var showShareCard by remember { mutableStateOf(false) }
    var showTimerSheet by remember { mutableStateOf(false) }
    val sleepTimerRequests: com.lin0721.linmusic.core.player.SleepTimerRequests = koinInject()
    val pendingOpenTimer by sleepTimerRequests.pendingOpenTimer.collectAsStateWithLifecycle()
    LaunchedEffect(pendingOpenTimer, isPlayerVisible) {
        if (pendingOpenTimer && isPlayerVisible && sleepTimerRequests.consumeOpenTimer()) {
            showTimerSheet = true
        }
    }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var showCommentFloor by remember { mutableStateOf(false) }
    val composerState by viewModel.composerState.collectAsStateWithLifecycle()
    val floorState by viewModel.floorState.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val isHeartModeAvailable = userProfile != null &&
        (currentQueueItem == null || currentQueueItem?.effectivePlatform == MusicPlatform.NETEASE)
    val kugouAccount by viewModel.kugouAccount.collectAsStateWithLifecycle()
    var collectSongId by remember { mutableStateOf<Long?>(null) }
    val localLike = rememberLocalLikeTarget(currentQueueItem?.takeIf { it.radioId == 0L }?.localUri)
    val effectiveSongDetailState = if (localLike != null) {
        songDetailState.copy(isLiked = localLike.isLiked)
    } else {
        songDetailState
    }
    // 红心：未收藏一键喜欢（不弹加入歌单），已收藏再点取消收藏；本地库曲目直接走本地喜欢
    val openCollectSheet: (Long) -> Unit = { songId ->
        collectSongId = songId
        viewModel.prepareCollectDialog(songId)
    }
    val onCollectButtonClick: () -> Unit = {
        if (localLike != null) {
            localLike.toggle()
        } else {
            currentTrack.mediaId.toLongOrNull()?.let { songId ->
                if (songDetailState.isLiked) viewModel.toggleLike() else viewModel.quickLike(songId, prompt = false)
            }
        }
    }
    CollectPromptEffect(viewModel.collectPromptEvent, openCollectSheet)
    var showOutputDeviceSheet by remember { mutableStateOf(false) }
    var showDownloadQualitySheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showCardEditorSheet by remember { mutableStateOf(false) }
    var artistPickerEntries by remember { mutableStateOf<List<ArtistPickerEntry>>(emptyList()) }
    // 歌手入口统一走这里：单歌手直接跳转，多歌手弹选择面板（头像优先取已加载的歌手卡片资料）
    // 酷狗曲目的艺人卡片与艺人专辑携带酷狗 id，转成规范 id 走酷狗页面
    val cardArtistClick: (Long) -> Unit = { id ->
        if (songDetailState.kugouLinks != null) onKugouArtistClick(ArtistId.kugou(id.toString()).canonical) else onArtistClick(id)
    }
    val cardAlbumClick: (Long) -> Unit = { id ->
        if (songDetailState.kugouLinks != null) onKugouAlbumClick(AlbumId.kugou(id.toString()).canonical) else onAlbumClick(id)
    }
    val openSongArtist: () -> Unit = openSongArtist@{
        // 酷狗曲目歌手用规范 id 跳转，没有歌手 id 时不响应
        songDetailState.kugouLinks?.let { links ->
            when (links.artists.size) {
                0 -> Unit
                1 -> onKugouArtistClick(links.artists.first().entityId)
                else -> artistPickerEntries = links.artists.map { artist ->
                    ArtistPickerEntry(id = 0L, name = artist.name, entityId = artist.entityId)
                }
            }
            return@openSongArtist
        }
        val avatars = songDetailState.artists.associate { it.artistId to it.artistDetail?.avatar }
        val artists = songDetail?.ar.orEmpty()
            .filter { it.id > 0L }
            .distinctBy { it.id }
            .map { ar ->
                ArtistPickerEntry(
                    id = ar.id,
                    name = ar.name,
                    avatarUrl = avatars[ar.id]?.takeIf { it.isNotBlank() }
                        ?: ar.picUrl.ifBlank { ar.img1v1Url }.takeIf { it.isNotBlank() }
                )
            }
        when (artists.size) {
            0 -> ToastManager.showToast(AppI18n.current.player.core.artistNotFoundToast)
            1 -> onArtistClick(artists.first().id)
            else -> artistPickerEntries = artists
        }
    }
    val openSongAlbum: () -> Unit = openSongAlbum@{
        // 酷狗曲目没有专辑 id 时不响应也不提示
        songDetailState.kugouLinks?.let { links ->
            links.albumEntityId?.let(onKugouAlbumClick)
            return@openSongAlbum
        }
        val albumId = songDetail?.al?.id ?: 0L
        if (albumId > 0L) {
            onAlbumClick(albumId)
        } else {
            ToastManager.showToast(AppI18n.current.player.core.albumNotFoundToast)
        }
    }
    val queueSourceDestination = remember(playSource, playContext, currentQueueItem) {
        resolveQueueSourceDestination(playSource, playContext, currentQueueItem)
    }
    val openPlaylistSource: (() -> Unit)? = queueSourceDestination?.let { dest ->
        {
            when (dest) {
                is QueueSourceDestination.Playlist -> if (dest.isAlbum) onAlbumClick(dest.id) else onPlaylistClick(dest.id)
                is QueueSourceDestination.PlaylistEntity -> onPlaylistEntityClick(dest.entityId, dest.isAlbum)
                is QueueSourceDestination.Radio -> onRadioClick(dest.radioId)
            }
        }
    }
    val podcast by viewModel.podcastState.collectAsStateWithLifecycle()
    val openSpeedPicker: (() -> Unit)? = if (podcast.isPodcast) {
        { showSpeedSheet = true }
    } else {
        null
    }
    val onSelectPodcastSpeed: (Float) -> Unit = { speed ->
        viewModel.playerManager.setPlaybackSpeed(speed)
        if (exclusiveOutput && PodcastSpeedPolicy.normalize(speed) != PodcastSpeedPolicy.DEFAULT_SPEED) {
            ToastManager.showToast(AppI18n.current.player.core.usbExclusiveSpeedUnsupportedToast)
        }
    }
    // 播客节目没有歌词、歌曲评论与歌手专辑信息，信息卡与小歌词整体不展示
    val storedCardLayout by viewModel.fullPlayerCardLayout.collectAsStateWithLifecycle()
    val cardLayout = if (podcast.isPodcast) emptyList() else storedCardLayout
    val pluginCards = LocalPluginCards.current
    val storedCardEntries by (pluginCards?.source?.entries ?: remember { flowOf(emptyList()) })
        .collectAsStateWithLifecycle(emptyList())
    val cardEntries = when {
        podcast.isPodcast -> emptyList()
        storedCardEntries.isEmpty() -> PlayerCardEntries.merge(null, emptyList())
        else -> storedCardEntries
    }
    val storedShowMiniLyric by viewModel.showMiniLyric.collectAsStateWithLifecycle()
    val showMiniLyric = storedShowMiniLyric && !podcast.isPodcast
    val dynamicCoverEnabled by viewModel.dynamicCoverEnabled.collectAsStateWithLifecycle()
    val dynamicCoverUrl by viewModel.dynamicCoverUrl.collectAsStateWithLifecycle()
    val dynamicCoverCacheKey by viewModel.dynamicCoverCacheKey.collectAsStateWithLifecycle()
    val mvBackgroundEnabled by viewModel.mvBackgroundEnabled.collectAsStateWithLifecycle()
    val mvBackgroundDisplayMode by viewModel.mvBackgroundDisplayMode.collectAsStateWithLifecycle()
    val mvUrl by viewModel.mvUrl.collectAsStateWithLifecycle()
    val mvCacheKey by viewModel.mvCacheKey.collectAsStateWithLifecycle()
    val isMvFitMode = mvBackgroundDisplayMode == SettingsPreferences.MV_DISPLAY_MODE_FIT
    val connectedDevice = rememberCurrentOutputDevice()

    LaunchedEffect(viewModel) {
        viewModel.toastEvent.collect { message ->
            ToastManager.showToast(message)
        }
    }

    val lyricsBackDismissState = rememberBackDismissState()
    val commentsBackDismissState = rememberBackDismissState()
    val commentFloorBackDismissState = rememberBackDismissState()

    // 层内返回路由：全屏三态一律先退回侧边停靠态（保留当前形态）；
    // 侧边停靠层的唱片架/沉浸不注册返回处理器，事件继续向上分发给右侧页面/内容层，
    // 侧边播放器不会因侧滑/返回收起或改形态，只有手动下滑才收起
    val layerBackAction = resolvePlayerLayerBackAction(
        isFullscreenPanel = isFullscreenPanel,
        sideDockedLayer = sideDockedLayer,
        showQueuePage = showQueuePage,
        isLyricsFullScreen = isLyricsFullScreen
    )
    BackHandler(enabled = layerBackAction == PlayerLayerBackAction.FullscreenToSide) {
        onToggleSidebarFullscreen?.invoke()
    }

    BackHandler(enabled = showQueueSheet) {
        showQueueSheet = false
    }

    BackHandler(enabled = layerBackAction == PlayerLayerBackAction.ExitQueuePage) {
        updateQueuePage(false)
    }

    MelodiaDismissBackHandler(
        enabled = layerBackAction == PlayerLayerBackAction.ExitLyricsFullScreen,
        state = lyricsBackDismissState
    ) {
        closeLyricsFullScreen()
    }

    BackHandler(enabled = showMoreOptionsSheet) {
        showMoreOptionsSheet = false
    }

    BackHandler(enabled = showTimerSheet) {
        showTimerSheet = false
    }

    MelodiaDismissBackHandler(
        enabled = showCommentsSheet,
        state = commentsBackDismissState
    ) {
        showCommentsSheet = false
    }

    MelodiaDismissBackHandler(
        enabled = showCommentFloor,
        state = commentFloorBackDismissState
    ) {
        showCommentFloor = false
    }

    BackHandler(enabled = showOutputDeviceSheet) {
        showOutputDeviceSheet = false
    }

    BackHandler(enabled = showCardEditorSheet) {
        showCardEditorSheet = false
    }

    BackHandler(enabled = showDownloadQualitySheet) {
        showDownloadQualitySheet = false
    }

    BackHandler(enabled = showSpeedSheet) {
        showSpeedSheet = false
    }

    BackHandler(enabled = showPersonalFmModeSheet) {
        showPersonalFmModeSheet = false
    }

    var showLyricsSettingsSheet by remember { mutableStateOf(false) }
    BackHandler(enabled = showLyricsSettingsSheet) {
        showLyricsSettingsSheet = false
    }

    var showQualityDetailSheet by remember { mutableStateOf(false) }
    BackHandler(enabled = showQualityDetailSheet) {
        showQualityDetailSheet = false
    }

    val fullScreenLyricTextSize by settingsPreferences.fullScreenLyricTextSize.collectAsStateWithLifecycle(initialValue = 22)
    val fullScreenLyricAlignment by settingsPreferences.fullScreenLyricAlignment.collectAsStateWithLifecycle(initialValue = "left")
    val fullScreenLyricSecondaryMode by settingsPreferences.fullScreenLyricSecondaryMode.collectAsStateWithLifecycle(initialValue = "translation")
    val fullScreenKaraokeAdvancedEffect by settingsPreferences.fullScreenKaraokeAdvancedEffect.collectAsStateWithLifecycle(initialValue = true)
    val fullScreenLyricSpringScroll by settingsPreferences.fullScreenLyricSpringScroll.collectAsStateWithLifecycle(initialValue = false)
    val neteaseLyricsEnabled by settingsPreferences.neteaseLyricsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val qqLyricsEnabled by settingsPreferences.qqLyricsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val amllLyricsEnabled by settingsPreferences.amllLyricsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val fullScreenLyricLineSpacing by settingsPreferences.fullScreenLyricLineSpacing.collectAsStateWithLifecycle(initialValue = 24)
    val fullScreenLyricSecondarySpacing by settingsPreferences.fullScreenLyricSecondarySpacing.collectAsStateWithLifecycle(initialValue = 6)
    val fullScreenLyricKeepScreenOn by settingsPreferences.fullScreenLyricKeepScreenOn.collectAsStateWithLifecycle(initialValue = false)

    val hasTranslation = remember(songDetailState.lyrics) { songDetailState.lyrics.any { it.translation != null } }
    val hasRoma = remember(songDetailState.lyrics) { songDetailState.lyrics.any { it.roma != null } }

    val handleToggleSecondaryMode: () -> Unit = {
        val nextMode = when {
            hasTranslation && hasRoma -> when (fullScreenLyricSecondaryMode) {
                "translation" -> "roma"
                "roma" -> "none"
                else -> "translation"
            }
            hasTranslation -> when (fullScreenLyricSecondaryMode) {
                "translation" -> "none"
                else -> "translation"
            }
            hasRoma -> when (fullScreenLyricSecondaryMode) {
                "roma" -> "none"
                else -> "roma"
            }
            else -> "none"
        }
        coroutineScope.launch {
            settingsPreferences.saveFullScreenLyricSecondaryMode(nextMode)
        }
    }

    // 宽屏两栏的歌词区当前是否在组合中（滑到卡片区后移出）
    var isWideLyricsVisible by remember { mutableStateOf(false) }

    KeepScreenOnWhile(
        shouldKeepScreenOn(
            keepScreenOnEnabled = fullScreenLyricKeepScreenOn,
            isPlayerVisible = isPlayerVisible && !showCommentsSheet && !showCommentFloor && !showShareCard,
            isLyricsScreenVisible = isLyricsFullScreen || isWideLyricsVisible,
            isPlaying = visualPlaying
        )
    )

    // 全屏歌词与宽屏歌词区的逐字滚动都需要更密的进度回调
    DisposableEffect(isLyricsFullScreen || isWideLyricsVisible, visualPlaying) {
        if ((isLyricsFullScreen || isWideLyricsVisible) && visualPlaying) {
            viewModel.playerManager.setPositionUpdateInterval(50L)
        } else {
            viewModel.playerManager.setPositionUpdateInterval(1000L)
        }
        onDispose {
            viewModel.playerManager.setPositionUpdateInterval(1000L)
        }
    }

    // 切歌时先沿用上一首色板，等新色板命中缓存/异步取色完成后再交给 FlowCoverBackdrop 做两套色层交叉淡入；
    // 不再按 mediaId 重置回 Fallback 深灰，避免新封面先出现、背景闪黑一下才渐入
    var colorPalette by remember {
        mutableStateOf(
            PaletteMemoryCache.get(currentTrack.mediaId) ?: FallbackBackdropPalette
        )
    }
    // 当前 colorPalette 对应的曲目 id：异步取色完成前不匹配新曲 mediaId，背景层据此冻结等待
    var colorPaletteTrackId by remember {
        mutableStateOf(
            currentTrack.mediaId.takeIf { PaletteMemoryCache.get(it) != null }
        )
    }
    val latestTrackId by rememberUpdatedState(currentTrack.mediaId)
    val colors = rememberFullPlayerColors(colorPalette)
    val lyricsCoverColors = LayoutCoverColors(colorPalette.base, colorPalette.textHighlight, colorPalette.palette)

    val title = currentTrack.title
    // 入口未传歌手名时，用已加载的歌曲详情兜底
    val artist = currentTrack.artist.ifBlank {
        songDetail?.ar
            ?.map { it.name.trim() }
            ?.filter { it.isNotEmpty() }
            ?.joinToString(" / ")
            .orEmpty()
    }
    val qualityDisplay = rememberPlaybackInfoDisplay(viewModel, currentTrack.mediaId, podcast.isPodcast)
    val qualityLabel = qualityDisplay?.label
    LaunchedEffect(qualityDisplay == null) {
        if (qualityDisplay == null) showQualityDetailSheet = false
    }
    val rawCoverUrl = coverUrlForSize(
        currentTrack.artworkUri.orEmpty(),
        CoverSizeLarge
    )
    val fallbackCoverUrl = currentQueueItem?.let {
        coverUrlForSize(rememberQueueItemCoverUrl(it.coverUrl, it.songId, it.localUri), CoverSizeLarge)
    }.orEmpty()
    val coverUrl = rawCoverUrl.ifBlank { fallbackCoverUrl }
    // 预览封面解析
    val previousCoverUrl = previousQueueItem?.let {
        coverUrlForSize(rememberQueueItemCoverUrl(it.coverUrl, it.songId, it.localUri), CoverSizeLarge)
    }
    val nextCoverUrl = nextQueueItem?.let {
        coverUrlForSize(rememberQueueItemCoverUrl(it.coverUrl, it.songId, it.localUri), CoverSizeLarge)
    }

    // 取色跟封面显示解码完全脱钩，单独发一次固定尺寸的请求；放在宿主里，竖排与宽屏两栏排版共用一份结果。
    // 切歌期间保留旧色板不动，等新曲色板真正就绪后再连同 colorPaletteTrackId 一起提交，
    // 背景层据此冻结可见混合色并从快照单向淡入新色，避免「新→旧→新」三段跳。
    LaunchedEffect(currentTrack.mediaId, coverUrl) {
        val trackId = currentTrack.mediaId
        val cached = PaletteMemoryCache.get(trackId)
        if (cached != null) {
            colorPalette = cached
            colorPaletteTrackId = trackId
        } else if (coverUrl.isNotEmpty()) {
            val palette = extractBackdropPaletteFromUrl(context, coverUrl)
            if (latestTrackId == trackId) {
                colorPalette = palette
                colorPaletteTrackId = trackId
                PaletteMemoryCache.put(trackId, palette)
            }
        } else {
            colorPalette = FallbackBackdropPalette
            colorPaletteTrackId = trackId
        }
    }

    // 歌名/歌手要跟封面一起冻结：队列已经先切过去、currentTrack 还没跟上时，
    // 直接用实时值会让封面下方的文字在滑动/切歌过程中先于封面硬跳
    val swipeQueueTarget = SwipeQueueTarget(currentQueueIndex, currentQueueItem?.songId?.toString())
    var displayedTitle by remember { mutableStateOf(title) }
    var displayedArtist by remember { mutableStateOf(artist) }
    if (swipeQueueTarget.isAheadOf(currentTrack.mediaId)) {
        // 队列已经先切过去，曲目数据还没跟上，先保留原文字，等 currentTrack 落地后再刷新
    } else {
        displayedTitle = title
        displayedArtist = artist
    }

    // 优先取当前缓存规格，打开首帧直接命中内存缓存
    val previewCoverUrl = coverUrl.ifBlank { currentTrack.artworkUri.orEmpty() }
    val onCoverLongClick: ((CoverPreviewBounds?) -> Unit)? = if (previewCoverUrl.isNotBlank()) {
        { bounds ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            coverPreview.open(previewCoverUrl, displayedTitle, bounds)
        }
    } else {
        null
    }

    // 点封面展开/收起：平板停靠面板切全屏与停靠互转，手机全屏播放页收起
    val onCoverClick: () -> Unit = onToggleSidebarFullscreen ?: onClose

    // 未匹配云端的本地歌曲只有负数占位 id，没有可复制的链接；播客同样不生成歌曲链接
    // 切歌瞬间 currentQueueItem 可能先于 currentTrack 更新，按 mediaId 匹配避免链接错配
    val currentTrackSongId = currentTrack.mediaId.toLongOrNull()
    val matchedQueueItem = currentQueueItem?.takeIf { it.songId.toString() == currentTrack.mediaId }
        ?: currentTrackSongId?.let { id -> queue.firstOrNull { it.songId == id } }
    val isCurrentPodcast = if (matchedQueueItem != null) {
        matchedQueueItem.radioId > 0L || (currentQueueItem?.songId == matchedQueueItem.songId && podcast.isPodcast)
    } else {
        podcast.isPodcast
    }
    val songLink = if (isCurrentPodcast) {
        null
    } else {
        matchedQueueItem?.let(SongShareLink::from)
            ?: currentTrackSongId
                ?.takeIf { it > 0 && !songDetailState.isLocalOnly }
                ?.let(SongShareLink::netease)
    }

    // 分享卡片不依赖云端 id，本地歌曲同样可用
    fun shareCurrentSong() {
        showMoreOptionsSheet = false
        showShareCard = true
    }

    val listState = rememberLazyListState()
    val hazeState = remember { HazeState() }
    val lyricsCoverage = remember { LyricsOverlayCoverage() }
    val scrollMetrics = rememberFullPlayerScrollMetrics(listState)
    val density = LocalDensity.current
    val navigationBarBottomPadding = melodiaNavigationBarBottomPadding()
    val pluginLayouts = LocalPlayerLayouts.current
    val isLandscape = rememberMelodiaOrientationClass() == MelodiaOrientationClass.Landscape
    val pluginFullLayout = pluginLayouts.androidPlayerLayout(isLandscape)
    val pluginWideLayout = pluginLayouts[PlayerLayoutArea.ANDROID_FULL_PLAYER_WIDE]
    val pluginLyricsLayout = pluginLayouts[PlayerLayoutArea.ANDROID_LYRICS]
    // 插件关掉卡片流时首屏就是整页
    val showInfoCards = pluginFullLayout?.frame?.cards != false
    val allCardsHidden = cardLayout.none { it.visible }
    val fillTail = MelodiaSpacing.md + navigationBarBottomPadding
    // 小歌词腾出的高度均分给各区块间距，间距值与全屏左栏共用同一份度量
    val animatedItemGap by animateDpAsState(
        targetValue = if (showMiniLyric) 0.dp else PlayerColumnMetrics.BlockGap,
        animationSpec = uiTween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "item_gap"
    )

    val scrollToLyricsCard: () -> Unit = {
        val visible = visibleInfoCards(songDetailState, commentsState, cardLayout)
        val lyricCardIndex = visible.cards.indexOf(FullPlayerCard.LYRICS)
        if (lyricCardIndex >= 0) {
            val fallbackIndex = 6 + lyricCardIndex
            coroutineScope.launch {
                val layoutInfo = listState.layoutInfo
                val visibleItem = layoutInfo.visibleItemsInfo.find { it.key == FullPlayerCard.LYRICS.key }
                val targetIndex = visibleItem?.index ?: fallbackIndex
                val cardHeightPx = visibleItem?.size ?: with(density) { 300.dp.roundToPx() }
                val bottomReservePx = with(density) { (80.dp + navigationBarBottomPadding).roundToPx() }
                val desiredTopPx = (layoutInfo.viewportSize.height - cardHeightPx - bottomReservePx).coerceAtLeast(0)

                if (visibleItem != null) {
                    val deltaToScroll = (visibleItem.offset - desiredTopPx).toFloat()
                    if (kotlin.math.abs(deltaToScroll) > 1f) {
                        motion.scrollBy(listState, deltaToScroll)
                    }
                } else {
                    motion.scrollToItem(
                        listState,
                        index = targetIndex,
                        scrollOffset = -desiredTopPx
                    )
                }
            }
        }
    }

    val isPanelAtStart = LocalMelodiaPlayerPanelAtStart.current
    // 手势层 pointerInput(Unit) 不随重组重启：停靠侧经 rememberUpdatedState 读取最新值
    val latestPanelAtStart = rememberUpdatedState(isPanelAtStart)
    val fullscreenProgress: () -> Float = { sidebarFullscreenProgress?.invoke()?.coerceIn(0f, 1f) ?: 0f }
    val canUseWideLayout = sidebarFullscreenProgress != null && isLandscape && fullscreenContentWidth.isSpecified
    // 插件宽屏布局自带左栏或左右分栏比例，没法折进宿主的单列结构，仍按铺开进度与竖排交叉淡化
    val usePluginWideLayout = canUseWideLayout && pluginWideLayout != null &&
        (!pluginWideLayout.hostContent || pluginWideLayout.frame.split != null)
    // 宿主横屏：左列（停靠竖排那一套）常驻，右侧歌词栏宽度随面板铺开增长，停靠态为 0。
    // 侧栏 ↔ 全屏因此只剩一个宽度动画，没有两套左列并存的过渡帧
    val hostWideLyrics = canUseWideLayout && !usePluginWideLayout
    // 左上角按钮始终打开唱片架整页；底部队列按钮保持旧行为：直接弹原来的队列弹窗，不切唱片架整页
    // 从普通播放页打开唱片架时递增：新页面首帧即显示顶栏/底栏并重置 5 秒静置计时
    var queueFormResetKey by remember { mutableIntStateOf(0) }
    val openQueuePage: () -> Unit = {
        onQueueControlsVisibleChange(true)
        queueFormResetKey++
        updateQueuePage(true)
    }
    val openQueue: () -> Unit = { showQueueSheet = true }
    // 普通播放页的小歌词点击：与唱片架/沉浸共用同一套形态切换状态，直接进入沉浸（纯歌词）
    val openImmersiveLyrics: () -> Unit = {
        if (BuildConfig.DEBUG) {
            Log.d(
                "MelodiaPresentation",
                "enterImmersive entry(openImmersiveLyrics): isPanelFullscreen=$isSidebarFullscreen sideDocked=$sideDockedLayer queuePageOpen=${layerState.queuePageOpen} queueMode=${layerState.queueMode}"
            )
        }
        onQueueControlsVisibleChange(true)
        queueFormResetKey++
        val legacy = pluginLyricsLayout != null && !pluginLyricsLayout.hostContent
        updateLayerState { current ->
            if (legacy) {
                current.copy(
                    queuePageOpen = false,
                    queueMode = PlayerQueueMode.SHELF,
                    legacyLyricsFullScreen = true
                )
            } else {
                current.enterImmersive()
            }
        }
    }
    val showColumnLayout by remember(usePluginWideLayout) {
        derivedStateOf { !usePluginWideLayout || fullscreenProgress() < WideCrossfadeEnd }
    }
    val showWideLayout by remember(usePluginWideLayout) {
        derivedStateOf { usePluginWideLayout && fullscreenProgress() > WideCrossfadeStart }
    }
    val allowMvBackground = showColumnLayout && !canUseWideLayout && pluginFullLayout == null
    // 歌词栏宽度只在布局阶段写入，组合里读的是「是否够宽」的布尔量，铺开动画期间不会逐帧重组
    var lyricsPaneWidthPx by remember { mutableFloatStateOf(0f) }
    val lyricsPaneMinWidthPx = with(density) { HostLyricsPaneMinWidth.roundToPx() }
    val showHostLyricsPane by remember(hostWideLyrics, lyricsPaneMinWidthPx) {
        derivedStateOf { hostWideLyrics && lyricsPaneWidthPx >= lyricsPaneMinWidthPx }
    }
    // 铺开到位后才做歌词行定位：宽度还在变化时定位结果会被下一次测量推翻
    val hostLyricsSettled by remember(hostWideLyrics) {
        derivedStateOf { !hostWideLyrics || fullscreenProgress() >= 0.999f }
    }
    // 左列宽度与 MelodiaApp 的铺开宽度同一算式（面板宽与 sm 各自取整后相加）：停靠态容器宽度与左列宽度
    // 逐像素相等，铺开时左列不跟着变宽，多出来的宽度全部给歌词栏
    val dockColumnWidth = rememberMelodiaPlayerPanelWidth()
    val hostColumnOuterWidth = with(density) {
        (dockColumnWidth.roundToPx() + MelodiaSpacing.sm.roundToPx()).toDp()
    }
    val hostLyricsGap = remember(fullscreenContentWidth) {
        if (fullscreenContentWidth.isSpecified) hostLyricsPaneGap(fullscreenContentWidth) else 0.dp
    }
    var isMvReady by remember { mutableStateOf(false) }
    LaunchedEffect(allowMvBackground, mvBackgroundEnabled, mvUrl) {
        if (!allowMvBackground || !mvBackgroundEnabled || mvUrl.isNullOrBlank()) {
            isMvReady = false
        }
    }
    val hasMvBackground = allowMvBackground && mvBackgroundEnabled && isMvReady
    LaunchedEffect(hasMvBackground, motion.enabled) {
        val target = if (hasMvBackground) 1f else 0f
        val current = dynamicCoverProgress.value
        if (current == target) return@LaunchedEffect
        // 进入视频放慢，退出保持利落
        val fullDurationMs = if (target == 1f) 900f else 550f
        val durationMs = (fullDurationMs * kotlin.math.abs(target - current))
            .let { kotlin.math.round(it).toInt() }
            .coerceAtLeast(1)
        dynamicCoverProgress.animateTo(
            targetValue = target,
            animationSpec = motion.tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
        )
    }
    val keepMvBackground by remember {
        derivedStateOf { dynamicCoverProgress.value > 0f }
    }
    val isStaticCoverInteractive by remember {
        derivedStateOf { dynamicCoverProgress.value < 0.05f }
    }
    val pauseStaticLayoutMetrics = hasMvBackground || keepMvBackground
    var mvVideoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var mvFitCenterYInViewport by remember { mutableFloatStateOf(-1f) }
    val fillGap = rememberFullPlayerFillGap(
        listState = listState,
        enabled = allCardsHidden,
        gapCount = FullPlayerFillGapCount,
        contentKeys = if (showMiniLyric) FullPlayerPlaybackItemKeys else FullPlayerPlaybackItemKeysWithoutMiniLyric,
        bottomReserve = fillTail,
        paused = pauseStaticLayoutMetrics
    )
    val coverFitInsetPx = rememberCoverFitInsetPx(
        listState = listState,
        // 动态封面激活与插件布局均无需缩小方形封面；过渡期间冻结内缩值避免首帧跳变
        enabled = pluginFullLayout?.hostContent != false && (fitCoverToViewport || fitCoverAboveNavigationBar),
        bottomReservePx = if (fitCoverAboveNavigationBar) with(density) { navigationBarBottomPadding.toPx() } else 0f,
        paused = pauseStaticLayoutMetrics
    )
    val coverExtraInset = with(density) { coverFitInsetPx.toDp() }
    // 竖屏全屏：铺开到位后竖排列表放宽到卡片宽度的一定比例并居中，这一帧重排用一次轻微淡入盖住
    val fullscreenColumnMaxWidth = if (fullscreenContentWidth.isSpecified) {
        fullscreenContentWidth * PortraitFullscreenColumnFraction
    } else {
        Dp.Unspecified
    }
    val isColumnFullscreenWidth by remember(sidebarFullscreenProgress, isLandscape) {
        derivedStateOf { sidebarFullscreenProgress != null && !isLandscape && fullscreenProgress() >= 1f }
    }
    val columnReflowAlpha = remember { Animatable(1f) }
    var hasSettledColumnWidth by remember { mutableStateOf(false) }
    LaunchedEffect(isColumnFullscreenWidth) {
        if (hasSettledColumnWidth) {
            columnReflowAlpha.snapTo(PanelReflowFadeFromAlpha)
            columnReflowAlpha.animateTo(1f, motion.spec(PanelReflowFadeSpec))
        }
        hasSettledColumnWidth = true
    }

    // 手势状态同时被内联逻辑和嵌套滚动连接读写，持有 MutableState 本体便于透传
    val offsetYState = remember { mutableStateOf(0f) }
    var offsetY by offsetYState
    val isScrollGestureActiveState = remember { mutableStateOf(false) }
    var isScrollGestureActive by isScrollGestureActiveState
    val isGestureStartedAtTopState = remember { mutableStateOf(true) }
    var isGestureStartedAtTop by isGestureStartedAtTopState

    LaunchedEffect(isPlayerOpen) {
        if (isPlayerOpen) {
            offsetY = 0f
            isScrollGestureActive = false
            isGestureStartedAtTop = true
        }
    }

    var screenHeightPx by remember { mutableStateOf(0f) }
    val topCornerRadius by remember {
        derivedStateOf {
            if (offsetY > 0f) 24.dp else 0.dp
        }
    }
    var dragReleaseJob by remember { mutableStateOf<Job?>(null) }

    // 松手后决定关闭播放器还是回弹，从列表中途开始的手势要求更严
    fun handleDragRelease(velocity: Float = 0f) {
        dragReleaseJob?.cancel()
        dragReleaseJob = coroutineScope.launch {
            val shouldClose = if (isGestureStartedAtTop) {
                offsetY > screenHeightPx * 0.10f || velocity > 450f
            } else {
                offsetY > screenHeightPx * 0.20f
            }

            if (offsetY > 0f && shouldClose) {
                val finalOffset = offsetY
                offsetY = 0f
                onDragClose(finalOffset, velocity)
            } else {
                animate(
                    initialValue = offsetY,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = motion.spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { value, _ ->
                    offsetY = value.coerceAtLeast(0f)
                }
            }
        }
    }

    val pluginParts = if (pluginFullLayout != null || pluginWideLayout != null || pluginLyricsLayout != null) {
        FullPlayerLayoutParts(
            title = displayedTitle,
            artist = displayedArtist,
            songState = effectiveSongDetailState,
            podcast = podcast,
            colors = colors,
            coverUrl = coverUrl,
            previousCoverUrl = previousCoverUrl,
            nextCoverUrl = nextCoverUrl,
            currentKey = currentTrack.mediaId,
            previousKey = previousQueueItem?.songId?.toString(),
            nextKey = nextQueueItem?.songId?.toString(),
            queueTarget = swipeQueueTarget,
            currentLyricIndex = currentLyricIndex,
            isPlaying = visualPlaying,
            playWhenReady = visualPlaying,
            currentPositionProvider = currentPositionProvider,
            duration = duration,
            playMode = playMode,
            animateLyricsMesh = visualPlaying && !isLyricsFullScreen,
            connectedDevice = connectedDevice,
            remoteDeviceName = remoteDeviceName,
            qualityLabel = qualityLabel,
            onQualityClick = { showQualityDetailSheet = true },
            onToggleLike = onCollectButtonClick,
            onToggleSubscribe = viewModel::toggleSubscribe,
            onArtistClick = openSongArtist,
            onAlbumClick = openSongAlbum,
            onMiniLyricClick = openImmersiveLyrics,
            onSeek = viewModel::seekToTime,
            onTogglePlay = onTogglePlay,
            onPlayNext = viewModel.playerManager::playNext,
            onPlayPrevious = viewModel.playerManager::playPrevious,
            onCancelSkip = viewModel.playerManager::cancelPendingSkip,
            onToggleShuffle = viewModel.playerManager::toggleShuffle,
            onToggleRepeat = viewModel.playerManager::toggleRepeat,
            onOutputDeviceClick = { showOutputDeviceSheet = true },
            onQueueClick = openQueue,
            onShareClick = { shareCurrentSong() },
            onMoreClick = { showMoreOptionsSheet = true },
            onOpenFullScreenLyrics = openImmersiveLyrics,
            onClose = onClose,
            onToggleSidebarFullscreen = onToggleSidebarFullscreen,
            isSidebarFullscreen = isSidebarFullscreen,
            playContext = playContext,
            podcastRadioName = podcast.radioName,
            onPlaylistClick = openPlaylistSource,
            activeLyricIndices = activeLyricIndices,
            lyricPositionProvider = lyricPositionProvider,
            lyricsHighlightColor = if (MelodiaColors.IsDark) colors.textHighlight else MelodiaColors.TextTertiary,
            lyricsCoverColors = lyricsCoverColors,
            sleepTimerActive = sleepTimerRemaining > 0L,
            onSleepTimerClick = { showTimerSheet = true },
            onCommentsClick = { showCommentsSheet = true },
            personalFmMode = personalFmMode,
            onPersonalFmModeClick = { showPersonalFmModeSheet = true },
            onTrashFm = viewModel::trashCurrentFmSong,
            onCoverLongClick = onCoverLongClick,
            onCoverClick = onCoverClick,
            playerButtonLayout = playerButtonLayout,
            isIntelligencePreferred = intelligencePreferred,
            isHeartModeAvailable = isHeartModeAvailable,
            onToggleIntelligence = viewModel.playerManager::toggleIntelligence,
            onDislikeNotSupported = onDislikeNotSupported,
            playbackSpeed = playbackSpeed,
            onSpeedClick = openSpeedPicker
        )
    } else {
        null
    }

    // 播放容器内平级形态：唱片架/纯歌词与播放页共享同一容器、同一套共用左上角按钮与下滑收起手势
    val hasLegacyLyricsOverlay = pluginLyricsLayout != null && !pluginLyricsLayout.hostContent && pluginParts != null
    val pluginCustomFullForm = pluginFullLayout != null && !pluginFullLayout.hostContent && pluginParts != null
    val useSharedPlayerTopControls = !pluginCustomFullForm && pluginWideLayout == null && !hasLegacyLyricsOverlay
    // 沉浸容器是否显示只看沉浸页状态：形态（唱片架/沉浸歌词）另由 isLyricsFullScreen 记住，
    // 回普通播放页时保留该形态，下次进入直接回到上次停留的那一态
    val queueFormVisible = showQueuePage
    // 回普通播放页：只收起沉浸容器，不重置记住的沉浸形态；同时把普通页的歌词全屏外显标志还原，
    // 避免收起后状态栏/面板满屏/动效开关仍停留在沉浸态
    val exitImmersive: () -> Unit = {
        updateLayerState { current ->
            // 收起严格同模式逐级上收：沉浸 → 唱片架 → 普通播放页，不改写侧边/全屏模式
            if (current.immersiveLyricsMode || current.legacyLyricsFullScreen) {
                current.exitImmersive()
            } else {
                current.exitQueuePage()
            }
        }
    }
    val queueTopBarVisible = queueControlsVisible
    LaunchedEffect(queueFormVisible) {
        if (!queueFormVisible) onQueueControlsVisibleChange(true)
    }
    val queueSwipeDragState = rememberDraggableState { delta ->
        offsetY = (offsetY + delta).coerceAtLeast(0f)
    }
    val nestedScrollConnection = rememberFullPlayerNestedScrollConnection(
        listState = listState,
        offsetYState = offsetYState,
        isScrollGestureActiveState = isScrollGestureActiveState,
        isGestureStartedAtTopState = isGestureStartedAtTopState,
        onDragRelease = { handleDragRelease(velocity = it) }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { screenHeightPx = it.height.toFloat() }
            .nestedScroll(nestedScrollConnection)
            // 唱片架/纯歌词态复用普通播放页同一条下滑收起手势；竖向 slop 判定，不抢横向拖动与双击
            .then(
                if (queueFormVisible) {
                    Modifier.draggable(
                        orientation = Orientation.Vertical,
                        state = queueSwipeDragState,
                        onDragStarted = { isGestureStartedAtTop = true },
                        onDragStopped = { velocity -> handleDragRelease(velocity = velocity) }
                    )
                } else {
                    Modifier
                }
            )
            // 侧边停靠层普通播放页：滑向全屏展开（方向按停靠侧镜像：停靠左侧右滑、停靠右侧左滑，3.5.25）。
            // 唱片架/沉浸形态在队列层内各自注册同款手势。
            // 冲突避让不走矩形枚举，交给子层认领结果：在 Main pass 观察，进度条拖动、封面滑动切歌、
            // 横向卡片列表等任何子手势已消费位移就立即整段放行；竖向滚动/点击/长按照常透传。
            // 阈值与方向判定与全屏横滑收起共用同一套常量与纯函数
            .then(
                if (sideDockedLayer && !queueFormVisible) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Main
                            )
                            val claimed = trackDirectionalSwipe(
                                down = down,
                                pass = PointerEventPass.Main,
                                respectDescendantConsumption = true,
                                shouldClaim = { it == fullscreenExpandClaimIntent(latestPanelAtStart.value) }
                            ) ?: return@awaitEachGesture
                            val releaseVelocityX = claimed.tracker.calculateVelocity().x
                            if (isFullscreenExpandSwipeDirectional(
                                    totalDx = claimed.totalDx,
                                    releaseVelocityX = releaseVelocityX,
                                    panelWidthPx = size.width.toFloat(),
                                    panelAtStart = latestPanelAtStart.value
                                )
                            ) {
                                onToggleSidebarFullscreen?.invoke()
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                translationY = offsetY
            }
            .clip(RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius))
            .then(
                if (isCoverBackdrop(CoverGroup.PLAYER)) {
                    Modifier.playerBackdrop(MaterialTheme.colorScheme.background)
                } else {
                    Modifier.background(MaterialTheme.colorScheme.background)
                }
            )
    ) {
        val canvasScript = pluginFullLayout?.canvasScript
        val coverBackdrop = pluginFullLayout?.frame?.backdrop
        // 3.5.31 车机滑动优化：停靠面板 dockT 展开/收起过渡期，整棵子树逐帧重排重绘，
        // 背景层（封面模糊/插件画布/渐变底+噪声）随之逐帧完整重算。三个背景分支各自挂
        // GraphicsLayer 快照冻结：过渡首帧录一次，整段过渡只做单纹理合成，结束恢复实时。
        // 进度只在绘制期读取（fullscreenProgress → panelFullscreen.value），过渡全程零新增重组；
        // 手机全屏播放器（sidebarFullscreenProgress == null）恒走原路径
        if (coverBackdrop != null) {
            CoverBlurBackdrop(
                coverUrl = coverUrl,
                style = coverBackdrop,
                playing = visualPlaying && !isLyricsFullScreen,
                modifier = Modifier.matchParentSize()
                    .playerBackdropTransitionFreeze(fullscreenProgress)
            )
        }
        if (canvasScript != null) {
            val canvasInfo = rememberPluginCanvasInfo(
                trackId = currentTrack.mediaId,
                durationMs = if (duration > 0L) duration else (songDetail?.dt ?: 0L),
                coverUrl = coverUrl,
                palette = colorPalette.palette,
                isPlaying = visualPlaying,
                positionProvider = lyricPositionProvider
            )
            CompositionLocalProvider(LocalPluginCanvasInfo provides canvasInfo) {
                PluginCanvasBackdrop(
                    script = canvasScript,
                    base = if (pluginFullLayout.frame.canvasColors.isEmpty()) colors.base else colorPalette.base,
                    playing = visualPlaying && !isLyricsFullScreen,
                    modifier = Modifier.matchParentSize()
                        .playerBackdropTransitionFreeze(fullscreenProgress),
                    colors = pluginFullLayout.frame.canvasColors,
                    extended = pluginFullLayout.extendedApi,
                    wantsCover = pluginFullLayout.frame.canvasCover,
                    transparent = coverBackdrop != null
                )
            }
        } else if (coverBackdrop == null) PlayerBackdrop(
            base = colors.base,
            mode = BackdropMode.Collapsed,
            translationYProvider = { if (showColumnLayout) scrollMetrics.backgroundTranslationY else 0f },
            lightToDarkFractionProvider = if (outerIsDark || isCoverBackdrop(CoverGroup.PLAYER)) null else ({ dynamicCoverProgress.value }),
            modifier = Modifier.playerBackdropTransitionFreeze(fullscreenProgress)
        )

        if (allowMvBackground && (mvBackgroundEnabled || keepMvBackground)) {
            DynamicCoverBackground(
                videoUrl = mvUrl,
                cacheKey = mvCacheKey,
                shouldPlay = visualPlaying && !isLyricsFullScreen && isPlayerVisible,
                onVideoReadyChanged = { isMvReady = it },
                onPlaybackFailed = viewModel::onMvPlaybackFailed,
                alphaProvider = { dynamicCoverProgress.value },
                showScrim = !isMvFitMode,
                scaleMode = if (isMvFitMode) DynamicCoverScaleMode.FIT else DynamicCoverScaleMode.FILL,
                edgeFadeFraction = if (isMvFitMode) 0.08f else 0f,
                onVideoAspectRatioChanged = { mvVideoAspectRatio = it },
                syncSource = VideoSyncSource(
                    isCurrentTrack = mvCacheKeyMatchesSong(mvCacheKey, currentTrack.songId ?: 0L),
                    songDurationMs = duration,
                    songPositionProvider = currentPositionProvider
                ),
                // 与渐变背景一起随首屏上滚；完整模式下按视频原始比例居中放置于顶栏与标题区之间
                modifier = if (isMvFitMode) {
                    Modifier
                        .matchParentSize()
                        .layout { measurable, constraints ->
                            val vw = constraints.maxWidth
                            val vh = constraints.maxHeight
                            val ratio = mvVideoAspectRatio.takeIf { it > 0f } ?: (16f / 9f)
                            val targetW = vw.coerceAtLeast(1)
                            val targetH = (vw / ratio).roundToInt().coerceIn(1, vh.coerceAtLeast(1))
                            val placeable = measurable.measure(Constraints.fixed(targetW, targetH))
                            val centerY = if (mvFitCenterYInViewport > 0f) mvFitCenterYInViewport else vh / 2f
                            val topY = (centerY - targetH / 2f).roundToInt().coerceIn(0, (vh - targetH).coerceAtLeast(0))
                            layout(vw, vh) {
                                placeable.placeRelative(0, topY)
                            }
                        }
                        .graphicsLayer { translationY = scrollMetrics.backgroundTranslationY }
                } else {
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { translationY = scrollMetrics.backgroundTranslationY }
                }
            )
        }

        // 竖排列表：手机、竖屏全屏、插件排版的停靠态，以及宿主横屏的左列。
        // 宿主横屏时它常驻在面板停靠的一侧，右侧歌词栏宽度随面板铺开增长（停靠态为 0），
        // 侧栏 ↔ 全屏只剩一个宽度动画，不再有另一份左列与它交叉淡化
        if (showColumnLayout) {
            val viewportCoordsState = remember { mutableStateOf<LayoutCoordinates?>(null) }
            val hostLyricsPane: @Composable (Modifier) -> Unit = { paneModifier ->
                HostWideLyricsPane(
                    lyrics = songDetailState.lyrics,
                    isLyricsLoading = songDetailState.isLyricsLoading,
                    currentLyricIndex = currentLyricIndex,
                    activeLyricIndices = activeLyricIndices,
                    // 直接铺在页面上，浅色下未唱到的行改用三级文字色
                    highlightColor = if (MelodiaColors.IsDark) colors.textHighlight else MelodiaColors.TextTertiary,
                    lyricColors = rememberPluginLyricColors(lyricsCoverColors),
                    currentPositionProvider = lyricPositionProvider,
                    isPlaying = visualPlaying,
                    onLyricClick = { line -> viewModel.seekToTime(line.timeMs) },
                    onSeek = viewModel::seekToTime,
                    onLyricsVisibleChange = { isWideLyricsVisible = it },
                    infoCards = {
                        fullPlayerInfoGrid(
                            songState = songDetailState,
                            colors = colors,
                            commentsState = commentsState,
                            cardLayout = cardLayout,
                            cardEntries = cardEntries,
                            onCommentsClick = { showCommentsSheet = true },
                            onRetryComments = viewModel::retryComments,
                            onFollowArtistClick = { artistId -> viewModel.toggleArtistFollow(artistId) },
                            onArtistClick = cardArtistClick,
                            onAlbumClick = cardAlbumClick,
                            onSelectArtist = { index -> viewModel.selectArtist(index) },
                            onEditCardsClick = { showCardEditorSheet = true }
                        )
                    },
                    visible = showHostLyricsPane,
                    settled = hostLyricsSettled,
                    lyricsStyle = rememberPluginLyricsStyle(),
                    lyricsPadding = pluginWideLayout?.frame?.lyricsPadding,
                    lyricsMaxWidth = pluginWideLayout?.frame?.lyricsMaxWidth,
                    showCards = showInfoCards,
                    controlsAtStart = isPanelAtStart,
                    gap = hostLyricsGap,
                    onWidthChanged = { lyricsPaneWidthPx = it },
                    modifier = paneModifier
                )
            }
            Row(modifier = Modifier.fillMaxSize()) {
                // 面板停在右侧时歌词栏在左、播控列贴右，反之亦然
                if (hostWideLyrics && !isPanelAtStart) {
                    hostLyricsPane(Modifier.weight(1f))
                }
                BoxWithConstraints(
                    modifier = Modifier
                        // 宿主横屏左列固定为停靠卡片宽度：铺开时它不跟着变宽，多出来的宽度全部给歌词栏
                        .then(
                            if (hostWideLyrics) {
                                Modifier.width(hostColumnOuterWidth).fillMaxHeight()
                            } else {
                                Modifier.fillMaxSize()
                            }
                        )
                        .onGloballyPositioned { viewportCoordsState.value = it }
                        .graphicsLayer {
                            // 插件宽屏布局仍与竖排交叉淡化；宿主单列常驻，不做任何透明度过渡
                            val crossfade = if (usePluginWideLayout) {
                                ((WideCrossfadeEnd - fullscreenProgress()) / (WideCrossfadeEnd - WideCrossfadeStart))
                                    .coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            alpha = crossfade * columnReflowAlpha.value
                        }
                ) {
                // 列宽用左右内边距留出而不是收窄 LazyColumn 本身，否则两侧空白区不在可滚动范围内，
                // 手指落在那里既滚不动列表也触发不了下拉收起
                val columnMaxWidth = if (isColumnFullscreenWidth) fullscreenColumnMaxWidth else contentMaxWidth
                val sideSpace = if (columnMaxWidth.isSpecified) {
                    (maxWidth - columnMaxWidth).coerceAtLeast(0.dp)
                } else {
                    0.dp
                }
                // 宽屏铺开过程中竖排列表贴住面板停靠的一侧，不随卡片变宽而平移。
                // 停靠态卡片比列宽多出一个 sm：两侧各留一半，左右边距才会一样宽；
                // 铺开时靠面板那一侧保持这一半不动，多出来的宽度全给卡片内侧。
                // 宿主横屏单列的左列宽度恒定，直接两侧均分即可
                val dockedGutter = PlayerColumnMetrics.ColumnOuterGutter
                val startInset = when {
                    !usePluginWideLayout -> sideSpace / 2
                    isPanelAtStart -> dockedGutter
                    else -> (sideSpace - dockedGutter).coerceAtLeast(0.dp)
                }
                val endInset = when {
                    !usePluginWideLayout -> sideSpace / 2
                    isPanelAtStart -> (sideSpace - dockedGutter).coerceAtLeast(0.dp)
                    else -> dockedGutter
                }
                var sourceBarHeightPx by remember { mutableIntStateOf(0) }
                var songInfoHeightPx by remember { mutableIntStateOf(0) }
                var miniLyricHeightPx by remember { mutableIntStateOf(0) }
                var progressHeightPx by remember { mutableIntStateOf(0) }
                var controlsHeightPx by remember { mutableIntStateOf(0) }
                var actionsHeightPx by remember { mutableIntStateOf(0) }

                val viewportHeightPx = constraints.maxHeight
                val statusBarTopPx = with(density) { melodiaStatusBarTopPadding().roundToPx() }
                val coverColumnVerticalPaddingPx = with(density) { (MelodiaSpacing.md + MelodiaSpacing.sm).roundToPx() }
                val itemGapTotalPx = if (animatedItemGap > 0.dp) {
                    with(density) { animatedItemGap.roundToPx() } * FullPlayerFillGapCount
                } else {
                    0
                }
                val bottomReservePx = with(density) { (MelodiaSpacing.md + navigationBarBottomPadding).roundToPx() }
                val sourceBarTopMarginPx = with(density) { MelodiaSpacing.md.roundToPx() }
                val playbackAreaHeightPx = songInfoHeightPx + miniLyricHeightPx + progressHeightPx + controlsHeightPx + actionsHeightPx + itemGapTotalPx
                val fitRegionTopY = statusBarTopPx + sourceBarTopMarginPx + sourceBarHeightPx
                val fitRegionBottomY = viewportHeightPx - bottomReservePx - playbackAreaHeightPx
                val computedFitCenterY = if (viewportHeightPx > 0 && sourceBarHeightPx > 0 && playbackAreaHeightPx > 0 && fitRegionBottomY > fitRegionTopY) {
                    (fitRegionTopY + fitRegionBottomY) / 2f
                } else {
                    -1f
                }
                SideEffect {
                    mvFitCenterYInViewport = computedFitCenterY
                }
                val dynamicCoverSlotHeightPxProvider: () -> Int = {
                    if (viewportHeightPx > 0 && sourceBarHeightPx > 0 && playbackAreaHeightPx > 0) {
                        (viewportHeightPx - statusBarTopPx - coverColumnVerticalPaddingPx - sourceBarHeightPx - playbackAreaHeightPx - bottomReservePx)
                            .coerceAtLeast(0)
                    } else {
                        -1
                    }
                }
                val mvTargetBoundsProvider: () -> MvTargetBounds? = {
                    if (isMvFitMode) {
                        val vpCoords = viewportCoordsState.value
                        val vpWidth = vpCoords?.size?.width?.toFloat() ?: 0f
                        val vpHeight = vpCoords?.size?.height?.toFloat() ?: 0f
                        val ratio = mvVideoAspectRatio.takeIf { it > 0f } ?: (16f / 9f)
                        if (vpWidth > 0f && vpHeight > 0f) {
                            val targetH = (vpWidth / ratio).coerceIn(1f, vpHeight)
                            val centerY = if (mvFitCenterYInViewport > 0f) mvFitCenterYInViewport else vpHeight / 2f
                            MvTargetBounds(widthPx = vpWidth, heightPx = targetH, centerYPx = centerY)
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (pluginFullLayout?.hasCustomBackdrop != true) Modifier.haze(hazeState) else Modifier)
                        // 全屏歌词完整盖住且未处于返回跟手时整页不可见，跳过绘制；开始跟手缩小时立即恢复绘制以透出底层播放页
                        .drawWithContent {
                            if (!lyricsCoverage.isCovering || lyricsBackDismissState.fraction > 0f) drawContent()
                        },
                    contentPadding = PaddingValues(
                        start = startInset,
                        end = endInset,
                        top = melodiaStatusBarTopPadding(),
                        // 卡片改由歌词栏承载时左列没有后续内容，底部不必再留卡片的位置
                        bottom = (if (allCardsHidden || !showInfoCards || showHostLyricsPane) MelodiaSpacing.md else 80.dp) + melodiaNavigationBarBottomPadding()
                    )
                ) {
                    if (pluginFullLayout != null && !pluginFullLayout.hostContent && pluginParts != null) {
                        fullPlayerPluginSection(pluginFullLayout, pluginParts, isLandscape) { barModifier ->
                            FullPlayerSourceBar(
                                playContext = playContext,
                                podcastRadioName = podcast.radioName,
                                onClose = onClose,
                                onMoreClick = { showMoreOptionsSheet = true },
                                onToggleSidebarFullscreen = onToggleSidebarFullscreen,
                                isSidebarFullscreen = isSidebarFullscreen,
                                onOpenQueue = openQueuePage,
                                onPlaylistClick = openPlaylistSource,
                                modifier = barModifier.padding(horizontal = MelodiaSpacing.lg)
                            )
                        }
                    } else fullPlayerPlaybackSection(
                        songState = effectiveSongDetailState,
                        colors = colors,
                        coverUrl = coverUrl,
                        previousCoverUrl = previousCoverUrl,
                        nextCoverUrl = nextCoverUrl,
                        onSwipeToPrevious = viewModel.playerManager::skipToPrevious,
                        onCancelSwipe = viewModel.playerManager::cancelPendingSkip,
                        currentKey = currentTrack.mediaId,
                        previousKey = previousQueueItem?.songId?.toString(),
                        nextKey = nextQueueItem?.songId?.toString(),
                        queueTarget = swipeQueueTarget,
                        coverExtraInset = coverExtraInset,
                        showTopLeftControls = !useSharedPlayerTopControls,
                        onToggleSidebarFullscreen = onToggleSidebarFullscreen,
                        isSidebarFullscreen = isSidebarFullscreen,
                        title = displayedTitle,
                        artist = displayedArtist,
                        playContext = playContext,
                        podcast = podcast,
                        onToggleSubscribe = viewModel::toggleSubscribe,
                        playbackSpeed = playbackSpeed,
                        onSpeedClick = openSpeedPicker,
                        currentLyricIndex = currentLyricIndex,
                        isPlaying = visualPlaying,
                        playWhenReady = visualPlaying,
                        currentPositionProvider = currentPositionProvider,
                        duration = duration,
                        playMode = playMode,
                        onClose = onClose,
                        onMoreClick = { showMoreOptionsSheet = true },
                        onToggleLike = onCollectButtonClick,
                        onArtistClick = openSongArtist,
                        onAlbumClick = openSongAlbum,
                        onPlaylistClick = openPlaylistSource,
                        onMiniLyricClick = openImmersiveLyrics,
                        onSeek = viewModel::seekToTime,
                        onTogglePlay = onTogglePlay,
                        onPlayNext = viewModel.playerManager::playNext,
                        onPlayPrevious = viewModel.playerManager::playPrevious,
                        onToggleShuffle = viewModel.playerManager::toggleShuffle,
                        onToggleRepeat = viewModel.playerManager::toggleRepeat,
                        onDisableRoaming = { viewModel.playerManager.disableRoaming() },
                        onDisableIntelligence = { viewModel.playerManager.disableIntelligence() },
                        personalFmMode = personalFmMode,
                        onPersonalFmModeClick = { showPersonalFmModeSheet = true },
                        onTrashFm = viewModel::trashCurrentFmSong,
                        onOutputDeviceClick = { showOutputDeviceSheet = true },
                        onQueueClick = openQueue,
                        onOpenQueue = openQueuePage,
                        onShareClick = { shareCurrentSong() },
                        connectedDevice = connectedDevice,
                        remoteDeviceName = remoteDeviceName,
                        qualityLabel = qualityLabel,
                        onQualityClick = { showQualityDetailSheet = true },
                        showMiniLyric = showMiniLyric,
                        itemGap = animatedItemGap,
                        // 卡片全部隐藏时的均分留白只在竖排单栏（手机）用；横屏面板另有全屏两栏，
                        // 这里若继续撑开，停靠态与全屏态的区块 y 就来自两套分配方式，必然错位
                        fillGap = if (allCardsHidden && !canUseWideLayout) fillGap else null,
                        fillTail = fillTail,
                        onCoverLongClick = onCoverLongClick,
                        onCoverClick = onCoverClick,
                        playerButtonLayout = playerButtonLayout,
                        isIntelligencePreferred = intelligencePreferred,
                        isHeartModeAvailable = isHeartModeAvailable,
                        onToggleIntelligence = viewModel.playerManager::toggleIntelligence,
                        sleepTimerActive = sleepTimerRemaining > 0L,
                        onSleepTimerClick = { showTimerSheet = true },
                        onCommentsClick = { showCommentsSheet = true },
                        onLyricsClick = openImmersiveLyrics,
                        onDislikeNotSupported = onDislikeNotSupported,
                        dynamicCoverProgressProvider = { dynamicCoverProgress.value },
                        dynamicCoverSlotHeightPxProvider = dynamicCoverSlotHeightPxProvider,
                        viewportCoordinatesProvider = { viewportCoordsState.value },
                        mvTargetBoundsProvider = mvTargetBoundsProvider,
                        staticCoverInteractive = isStaticCoverInteractive,
                        dynamicCoverEnabled = dynamicCoverEnabled && !hasMvBackground && !keepMvBackground,
                        dynamicCoverUrl = dynamicCoverUrl,
                        dynamicCoverCacheKey = dynamicCoverCacheKey,
                        isDynamicCoverPlaying = visualPlaying && !isLyricsFullScreen && isPlayerVisible && !hasMvBackground && !keepMvBackground,
                        onDynamicCoverPlaybackFailed = viewModel::onDynamicCoverPlaybackFailed,
                        onSourceBarHeightChanged = { sourceBarHeightPx = it },
                        onSongInfoHeightChanged = { songInfoHeightPx = it },
                        onMiniLyricHeightChanged = { miniLyricHeightPx = it },
                        onProgressHeightChanged = { progressHeightPx = it },
                        onControlsHeightChanged = { controlsHeightPx = it },
                        onActionsHeightChanged = { actionsHeightPx = it }
                    )

                    // 歌词栏够宽时卡片改由它承载（与全屏时一致）；停靠态歌词栏宽度为 0，卡片仍留在左列可滚动
                    if (showInfoCards && !showHostLyricsPane) fullPlayerInfoSection(
                        songState = songDetailState,
                        colors = colors,
                        commentsState = commentsState,
                        currentLyricIndex = currentLyricIndex,
                        // 全屏歌词盖住播放页时歌词卡不可见，光斑无需游走
                        animateLyricsMesh = visualPlaying && !isLyricsFullScreen,
                        // 插件布局已放了歌词卡时，下方列表不再重复
                        cardLayout = if (pluginFullLayout?.contains(LayoutNodeType.LYRICS_CARD) == true) {
                            cardLayout.filter { it.card != FullPlayerCard.LYRICS }
                        } else {
                            cardLayout
                        },
                        cardEntries = cardEntries,
                        onOpenFullScreenLyrics = openImmersiveLyrics,
                        onCommentsClick = { showCommentsSheet = true },
                        onRetryComments = viewModel::retryComments,
                        onFollowArtistClick = { artistId -> viewModel.toggleArtistFollow(artistId) },
                        onArtistClick = cardArtistClick,
                        onEditCardsClick = { showCardEditorSheet = true },
                        onAlbumClick = cardAlbumClick,
                        onSelectArtist = { index -> viewModel.selectArtist(index) }
                    )
                }

                FullPlayerTopBar(
                    onClose = onClose,
                    title = title,
                    artist = artist,
                    showTitle = scrollMetrics.showTitleInBar && showInfoCards,
                    isPlaying = visualPlaying,
                    onTogglePlay = onTogglePlay,
                    isLiked = if (podcast.isPodcast) podcast.subscribed else effectiveSongDetailState.isLiked,
                    isPodcast = podcast.isPodcast,
                    onToggleLike = if (podcast.isPodcast) viewModel::toggleSubscribe else onCollectButtonClick,
                    backgroundColor = themedCoverBase(colors.base),
                    currentPositionProvider = currentPositionProvider,
                    duration = duration,
                    onArtistClick = openSongArtist,
                    showCloseButton = !useSharedPlayerTopControls,
                    modifier = Modifier.draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            offsetY = (offsetY + delta).coerceAtLeast(0f)
                        },
                        onDragStarted = {
                            isGestureStartedAtTop = true
                        },
                        onDragStopped = { velocity ->
                            handleDragRelease(velocity = velocity)
                        }
                    )
                )
                }
                if (hostWideLyrics && isPanelAtStart) {
                    hostLyricsPane(Modifier.weight(1f))
                }
            }
        }

        // 宽屏两栏：按全屏最终宽度排一次、贴面板停靠侧放置，铺开过程中卡片另一侧边缘逐步露出，同时淡入
        if (showWideLayout) {
            val wideLayoutModifier = Modifier
                .align(if (isPanelAtStart) Alignment.TopStart else Alignment.TopEnd)
                .wrapContentWidth(align = if (isPanelAtStart) Alignment.Start else Alignment.End, unbounded = true)
                .width(fullscreenContentWidth)
                .padding(
                    top = melodiaStatusBarTopPadding(),
                    bottom = melodiaNavigationBarBottomPadding()
                )
                .graphicsLayer {
                    alpha = ((fullscreenProgress() - WideCrossfadeStart) / (WideCrossfadeEnd - WideCrossfadeStart))
                        .coerceIn(0f, 1f)
                }

            // 插件去掉宿主顶栏，且布局（含各变体）里没有一定看得见的收起按钮时，在左上角补一个
            val wideHeaderHidden = pluginWideLayout?.frame?.header == LayoutHeader.NONE
            val wideNeedsCollapse = wideHeaderHidden && pluginWideLayout != null &&
                (listOf(pluginWideLayout.root) + pluginWideLayout.variants.map { it.root }).any { root ->
                    pluginWideLayout.hostContent || !root.reliablyShows { it.type == LayoutNodeType.COLLAPSE_BUTTON }
                }
            FullPlayerWideLayout(
                showSourceBar = !wideHeaderHidden,
                overlay = if (wideNeedsCollapse) {
                    {
                        FullPlayerCollapseButtons(
                            onClose = onClose,
                            onToggleSidebarFullscreen = onToggleSidebarFullscreen,
                            isSidebarFullscreen = isSidebarFullscreen,
                            modifier = Modifier.align(Alignment.TopStart).padding(horizontal = MelodiaSpacing.lg).padding(top = MelodiaSpacing.md),
                            onOpenQueue = openQueuePage
                        )
                    }
                } else {
                    null
                },
                lyricsStyle = rememberPluginLyricsStyle(),
                lyricsPadding = pluginWideLayout?.frame?.lyricsPadding,
                lyricsMaxWidth = pluginWideLayout?.frame?.lyricsMaxWidth,
                showCards = !(pluginWideLayout?.extendedApi == true && pluginWideLayout.frame.cards == false),
                coverExtraInset = coverExtraInset,
                sourceBar = { barModifier ->
                    FullPlayerSourceBar(
                        playContext = playContext,
                        podcastRadioName = podcast.radioName,
                        onClose = onClose,
                        onMoreClick = { showMoreOptionsSheet = true },
                        onToggleSidebarFullscreen = onToggleSidebarFullscreen,
                        isSidebarFullscreen = isSidebarFullscreen,
                        onOpenQueue = openQueue,
                        onFullscreenLyricsClick = openImmersiveLyrics,
                        onPlaylistClick = openPlaylistSource,
                        modifier = barModifier
                    )
                },
                cover = { coverModifier, coverPadding ->
                    SwipeToSkipCover(
                        coverUrl = coverUrl,
                        previousCoverUrl = previousCoverUrl,
                        nextCoverUrl = nextCoverUrl,
                        onConfirmPrevious = viewModel.playerManager::skipToPrevious,
                        onConfirmNext = viewModel.playerManager::playNext,
                        currentKey = currentTrack.mediaId,
                        previousKey = previousQueueItem?.songId?.toString(),
                        nextKey = nextQueueItem?.songId?.toString(),
                        contentScale = ContentScale.Crop,
                        shape = RoundedCornerShape(CoverFlowCorner),
                        elevation = PlayerColumnMetrics.CoverElevation,
                        contentPadding = coverPadding,
                        modifier = coverModifier,
                        onCancelPending = viewModel.playerManager::cancelPendingSkip,
                        queueTarget = swipeQueueTarget,
                        onLongClick = onCoverLongClick,
                        onClick = onCoverClick
                    )
                },
                playbackControls = {
                    // 停靠竖排在小歌词隐藏时会把腾出的高度均分成区块间距（每处 sm），这里补等高留白，
                    // 保证「有小歌词 / 无小歌词」两种情况下两态纵向落点都一致
                    // 与停靠竖排同一个间距来源：直接取停靠用的 animatedItemGap（含小歌词显隐时的过渡），
                    // 不再各自读常量，避免切换瞬间两态间距不同步
                    val blockGap = if (showMiniLyric) 0.dp else animatedItemGap
                    Spacer(modifier = Modifier.height(blockGap))
                    SongInfo(
                        title = displayedTitle,
                        artist = displayedArtist,
                        isLiked = effectiveSongDetailState.isLiked,
                        onToggleLike = onCollectButtonClick,
                        onArtistClick = openSongArtist,
                        onAlbumClick = openSongAlbum,
                        podcast = podcast,
                        onToggleSubscribe = viewModel::toggleSubscribe,
                        isPersonalFm = isPersonalFm,
                        personalFmMode = personalFmMode,
                        onPersonalFmModeClick = { showPersonalFmModeSheet = true }
                    )
                    // 与停靠竖排同一顺序的歌词行：两态区块高度一致，信息区/进度条/按钮行纵向落点才对得上
                    if (showMiniLyric) {
                        MiniLyricLine(
                            lyrics = songDetailState.miniLyricLines,
                            currentLyricIndex = currentLyricIndex,
                            isPlaying = visualPlaying,
                            isLoading = songDetailState.isMiniLyricLoading,
                            marquee = true
                        )
                    }
                    Spacer(modifier = Modifier.height(blockGap))
                    ProgressSection(
                        currentPositionProvider = currentPositionProvider,
                        duration = if (duration > 0L) duration else (songDetail?.dt ?: 0L),
                        onSeek = viewModel::seekToTime,
                        chorusStartMs = songDetailState.chorusStartMs
                    )
                    Spacer(modifier = Modifier.height(blockGap))
                    PlaybackControls(
                        isPlaying = visualPlaying,
                        onTogglePlay = onTogglePlay,
                        onPlayNext = viewModel.playerManager::playNext,
                        onPlayPrevious = viewModel.playerManager::playPrevious,
                        onToggleShuffle = viewModel.playerManager::toggleShuffle,
                        onToggleRepeat = viewModel.playerManager::toggleRepeat,
                        playMode = playMode,
                        isRoaming = playContext == "similar_roaming",
                        onDisableRoaming = { viewModel.playerManager.disableRoaming() },
                        isIntelligence = playContext == "intelligence",
                        onDisableIntelligence = { viewModel.playerManager.disableIntelligence() },
                        isPersonalFm = isPersonalFm,
                        onTrashFm = viewModel::trashCurrentFmSong,
                        showModeButtons = !podcast.isPodcast,
                        playerButtonLayout = playerButtonLayout,
                        isLiked = effectiveSongDetailState.isLiked,
                        onToggleLike = onCollectButtonClick,
                        isIntelligencePreferred = intelligencePreferred,
                        isHeartModeAvailable = isHeartModeAvailable,
                        onToggleIntelligence = viewModel.playerManager::toggleIntelligence,
                        onSeekBack = {
                            viewModel.seekToTime(PodcastSeekPolicy.seekBackTarget(currentPositionProvider()))
                        },
                        onSeekForward = {
                            val dur = if (duration > 0L) duration else (songDetail?.dt ?: 0L)
                            viewModel.seekToTime(PodcastSeekPolicy.seekForwardTarget(currentPositionProvider(), dur))
                        },
                        sleepTimerActive = sleepTimerRemaining > 0L,
                        onSleepTimerClick = { showTimerSheet = true },
                        onDislikeNotSupported = onDislikeNotSupported
                    )
                    Spacer(modifier = Modifier.height(blockGap))
                    ActionButtons(
                        onOutputDeviceClick = { showOutputDeviceSheet = true },
                        onQueueClick = openQueue,
                        onShareClick = { shareCurrentSong() },
                        connectedDevice = connectedDevice,
                        remoteDeviceName = remoteDeviceName,
                        qualityLabel = qualityLabel,
                        onQualityClick = { showQualityDetailSheet = true },
                        showLyricsControls = !podcast.isPodcast,
                        secondaryMode = fullScreenLyricSecondaryMode,
                        hasTranslation = hasTranslation,
                        hasRoma = hasRoma,
                        onToggleSecondaryMode = handleToggleSecondaryMode,
                        onLyricsSettingsClick = { showLyricsSettingsSheet = true },
                        playerButtonLayout = playerButtonLayout,
                        onMoreClick = { showMoreOptionsSheet = true },
                        onSleepTimerClick = { showTimerSheet = true },
                        sleepTimerActive = sleepTimerRemaining > 0L,
                        onCommentsClick = { showCommentsSheet = true },
                        onLyricsClick = openImmersiveLyrics,
                        isPodcast = podcast.isPodcast,
                        playbackSpeed = playbackSpeed,
                        onSpeedClick = openSpeedPicker
                    )
                },
                lyrics = songDetailState.lyrics,
                isLyricsLoading = songDetailState.isLyricsLoading,
                currentLyricIndex = currentLyricIndex,
                activeLyricIndices = activeLyricIndices,
                // 宽屏两栏的歌词直接铺在页面上，浅色下未唱到的行改用三级文字色
                highlightColor = if (MelodiaColors.IsDark) colors.textHighlight else MelodiaColors.TextTertiary,
                lyricColors = rememberPluginLyricColors(lyricsCoverColors),
                currentPositionProvider = lyricPositionProvider,
                isPlaying = visualPlaying,
                onLyricClick = { line -> viewModel.seekToTime(line.timeMs) },
                onSeek = viewModel::seekToTime,
                onLyricsVisibleChange = { isWideLyricsVisible = it },
                leftFraction = pluginWideLayout?.frame?.split,
                pluginLeftColumn = if (pluginWideLayout != null && !pluginWideLayout.hostContent && pluginParts != null) {
                    {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            CompositionLocalProvider(
                                LocalLayoutCoverColors provides pluginParts.coverColors,
                                LocalLayoutEnvironment provides pluginParts.environment(pluginWideLayout.pluginId)
                            ) {
                                PlayerLayoutView(pluginWideLayout.select(maxWidth.value, isLandscape), Modifier.fillMaxSize(), pluginParts.binding::prepare) { node, nodeModifier ->
                                    pluginParts.Component(node, nodeModifier)
                                }
                            }
                        }
                    }
                } else {
                    null
                },
                infoCards = {
                    fullPlayerInfoGrid(
                        songState = songDetailState,
                        colors = colors,
                        commentsState = commentsState,
                        cardLayout = cardLayout,
                        cardEntries = cardEntries,
                        onCommentsClick = { showCommentsSheet = true },
                        onRetryComments = viewModel::retryComments,
                        onFollowArtistClick = { artistId -> viewModel.toggleArtistFollow(artistId) },
                        onArtistClick = cardArtistClick,
                        onAlbumClick = cardAlbumClick,
                        onSelectArtist = { index -> viewModel.selectArtist(index) },
                        onEditCardsClick = { showCardEditorSheet = true }
                    )
                },
                modifier = wideLayoutModifier
            )
        }

        val shareSongId = currentTrack.mediaId.toLongOrNull()
            ?.takeIf { it > 0 && !songDetailState.isLocalOnly && !podcast.isPodcast }

        val pluginLyricsContent: (@Composable (LyricsPageSlots) -> Unit)? = if (
            pluginLyricsLayout != null && !pluginLyricsLayout.hostContent && pluginParts != null
        ) {
            { slots -> LyricsPagePluginContent(pluginLyricsLayout, pluginParts, isLandscape, slots) }
        } else {
            null
        }
        // 标准布局：唱片架与纯歌词是同一页里的两种形态；只有插件自定义歌词页才沿用旧覆盖层
        val useLegacyLyricsOverlay = hasLegacyLyricsOverlay

        if (useLegacyLyricsOverlay) {
        FullPlayerLyricsOverlay(
            visible = isLyricsFullScreen,
            coverage = lyricsCoverage,
            songState = songDetailState,
            colors = if (pluginLyricsLayout?.frame?.canvasColors?.isNotEmpty() == true) colorPalette else colors,
            currentLyricIndex = currentLyricIndex,
            activeLyricIndices = activeLyricIndices,
            title = title,
            artist = artist,
            coverUrl = coverUrl,
            songLink = songLink,
            songId = shareSongId,
            hazeState = hazeState,
            isPlaying = visualPlaying,
            currentPositionProvider = currentPositionProvider,
            lyricPositionProvider = lyricPositionProvider,
            duration = duration,
            playMode = playMode,
            onSeek = { timeMs ->
                viewModel.seekToTime(timeMs)
            },
            onClose = closeLyricsFullScreen,
            onControlsVisibilityChange = onLyricsControlsVisibilityChange,
            onTogglePlay = onTogglePlay,
            onPlayNext = viewModel.playerManager::playNext,
            onPlayPrevious = viewModel.playerManager::playPrevious,
            onToggleShuffle = viewModel.playerManager::toggleShuffle,
            onToggleRepeat = viewModel.playerManager::toggleRepeat,
            onToggleIntelligence = viewModel.playerManager::toggleIntelligence,
            isHeartModeAvailable = isHeartModeAvailable,
            onMoreClick = { showMoreOptionsSheet = true },
            isPersonalFm = isPersonalFm,
            onTrashFm = viewModel::trashCurrentFmSong,
            onNavigateToPrivateChat = { uid ->
                closeLyricsFullScreen()
                onNavigateToPrivateChat(uid)
            },
            pluginContent = pluginLyricsContent,
            trackId = currentTrack.mediaId,
            modifier = Modifier.backDismissPreview(lyricsBackDismissState, TransformOrigin(0.5f, 1f))
        )
        }

        FullPlayerShareAndPickerOverlays(
            showShareCard = showShareCard,
            lyrics = songDetailState.lyrics,
            currentLyricIndex = currentLyricIndex,
            title = title,
            artist = artist,
            coverUrl = coverUrl,
            duration = duration,
            songLink = songLink,
            shareSongId = shareSongId,
            onDismissShareCard = { showShareCard = false },
            onNavigateToPrivateChat = onNavigateToPrivateChat,
            artistPickerEntries = artistPickerEntries,
            onArtistClick = onArtistClick,
            onDismissArtistPicker = { artistPickerEntries = emptyList() },
            onKugouArtistClick = onKugouArtistClick,
            viewModel = viewModel
        )

        val queuePodcastProgress = if (showQueueSheet || showQueuePage) {
            viewModel.podcastProgress.collectAsStateWithLifecycle().value
        } else {
            emptyMap()
        }

        // 容器内同级形态：唱片架/纯歌词与播放页共用同一套背景、顶栏与手势层
        FullPlayerQueueFormHost(
            viewModel = viewModel,
            queueFormVisible = queueFormVisible,
            queueTopBarVisible = queueTopBarVisible,
            useSharedPlayerTopControls = useSharedPlayerTopControls,
            hasLegacyLyricsOverlay = hasLegacyLyricsOverlay,
            isLyricsFullScreen = isLyricsFullScreen,
            lyricsMode = showImmersiveLyrics && !hasLegacyLyricsOverlay,
            onToggleLyricsMode = { targetLyrics ->
                if (BuildConfig.DEBUG) {
                    Log.d(
                        "MelodiaPresentation",
                        "enterImmersive entry(hit/toggle): targetLyrics=$targetLyrics isPanelFullscreen=$isSidebarFullscreen sideDocked=$sideDockedLayer queuePageOpen=${layerState.queuePageOpen} queueMode=${layerState.queueMode}"
                    )
                }
                if (hasLegacyLyricsOverlay) {
                    updateLayerState { current ->
                        current.copy(
                            queuePageOpen = false,
                            queueMode = PlayerQueueMode.SHELF,
                            legacyLyricsFullScreen = targetLyrics
                        )
                    }
                } else {
                    updateLayerState { current ->
                        if (targetLyrics) current.enterImmersive() else current.enterShelf()
                    }
                }
            },
            queue = queue,
            currentQueueIndex = currentQueueIndex,
            isPlaying = visualPlaying,
            playMode = playMode,
            queueReplaceEvent = queueReplaceEvent,
            lyrics = songDetailState.miniLyricLines,
            currentLyricIndex = currentLyricIndex,
            isLyricsLoading = songDetailState.isMiniLyricLoading,
            fullLyrics = songDetailState.lyrics,
            isFullLyricsLoading = songDetailState.isLyricsLoading,
            title = title,
            artist = artist,
            coverUrl = coverUrl,
            currentPositionProvider = currentPositionProvider,
            lyricPositionProvider = lyricPositionProvider,
            colors = colors,
            backdropBaseColor = colorPalette.base,
            backdropPalette = colorPalette.palette,
            onTogglePlay = onTogglePlay,
            controlsOnRight = controlsOnRight,
            onControlsSideChange = { controlsOnRight = it },
            onToggleSidebarFullscreen = onToggleSidebarFullscreen,
            onFullscreenCollapseSwipeByDirection = onFullscreenCollapseSwipeByDirection,
            isSidebarFullscreen = isSidebarFullscreen,
            // 层归属唯一来源是宿主的真实面板全屏状态；沉浸不再维护会写回面板的独立全屏标志
            isImmersiveFullscreen = isSidebarFullscreen,
            onToggleImmersiveFullscreen = onToggleSidebarFullscreen ?: {},
            onToggleLike = onCollectButtonClick,
            onClosePlayer = onClose,
            onExitImmersive = exitImmersive,
            onExitQueueForm = exitQueueForm,
            onOpenQueuePage = openQueuePage,
            layerFullscreenProgress = sidebarFullscreenProgress,
            fullscreenLayoutWidth = fullscreenContentWidth,
            dockedPanelWidthHint = dockedPanelWidthHint,
            trackKey = currentTrack.mediaId,
            paletteTrackKey = colorPaletteTrackId,
            onQueueTopBarVisibleChange = onQueueControlsVisibleChange,
            queueControlsVisible = queueTopBarVisible,
            queueResetKey = queueFormResetKey,
            isHeartModeAvailable = isHeartModeAvailable,
            modifier = Modifier.align(Alignment.TopStart)
        )

        FullPlayerSheets(
            songState = effectiveSongDetailState,
            // 平板播放面板占着内容区一侧，停靠与铺开全屏都要给弹窗让位并限宽，
            // 否则铺开瞬间弹窗会跳回整屏居中的默认布局，与停靠态对不上；手机全屏播放页（无面板）保持原样
            panelDocked = onToggleSidebarFullscreen != null,
            showQueueSheet = showQueueSheet,
            showMoreOptionsSheet = showMoreOptionsSheet,
            collectSongId = collectSongId,
            collectState = collectState,
            showTimerSheet = showTimerSheet,
            showOutputDeviceSheet = showOutputDeviceSheet,
            queue = queue,
            currentQueueIndex = currentQueueIndex,
            playMode = playMode,
            playContext = playContext,
            playSource = playSource,
            onSourceClick = openPlaylistSource,
            isPlaying = visualPlaying,
            title = title,
            artist = artist,
            coverUrl = coverUrl,
            sleepTimerRemaining = sleepTimerRemaining,
            activeQuality = activeQuality,
            defaultDownloadQuality = defaultDownloadQuality,
            askDownloadQuality = askDownloadQuality,
            showMiniLyric = showMiniLyric,
            mvBackgroundEnabled = mvBackgroundEnabled,
            onOpenLyricsSettings = { showLyricsSettingsSheet = true },
            isPodcast = podcast.isPodcast,
            isCloudSong = matchedQueueItem?.cloudFileId != null,
            podcastProgress = queuePodcastProgress,
            currentPositionFlow = viewModel.playerManager.currentPosition,
            currentDurationMs = duration,
            playbackSpeed = playbackSpeed,
            showSpeedSheet = showSpeedSheet,
            onSpeedClick = openSpeedPicker,
            onSpeedSelected = onSelectPodcastSpeed,
            onSpeedDismiss = { showSpeedSheet = false },
            personalFmMode = personalFmMode,
            showPersonalFmModeSheet = showPersonalFmModeSheet,
            qualityDetail = if (showQualityDetailSheet) qualityDisplay else null,
            onQualityDetailDismiss = { showQualityDetailSheet = false },
            onToggleMiniLyric = viewModel::toggleMiniLyric,
            onToggleMvBackground = viewModel::toggleMvBackground,
            onPlayAtIndex = { viewModel.playerManager.playAtIndex(it) },
            onRemoveSong = { songId ->
                // 用实时队列定位，避免高速连划时拿到的下标已经过期
                val index = viewModel.playerManager.queue.value.indexOfFirst { it.songId == songId }
                if (index < 0) {
                    false
                } else {
                    viewModel.playerManager.removeFromQueue(index)
                    viewModel.playerManager.queue.value.none { it.songId == songId }
                }
            },
            onMoveQueueItem = { from, to -> viewModel.playerManager.moveInQueue(from, to) },
            onReverseQueue = { viewModel.playerManager.reverseQueue() },
            onToggleShuffle = viewModel.playerManager::toggleShuffle,
            onCyclePlayMode = viewModel.playerManager::rotatePlayMode,
            onClearQueue = {
                viewModel.clearQueue()
                showQueueSheet = false
            },
            onDisableRoaming = { viewModel.playerManager.disableRoaming() },
            onDisableIntelligence = { viewModel.playerManager.disableIntelligence() },
            onDisablePersonalFm = viewModel::disablePersonalFm,
            onPersonalFmModeClick = { showPersonalFmModeSheet = true },
            onSelectPersonalFmMode = viewModel::switchPersonalFmMode,
            onPersonalFmModeDismiss = { showPersonalFmModeSheet = false },
            onQueueDismiss = { showQueueSheet = false },
            onToggleLike = viewModel::toggleLike,
            onAlbumClick = {
                showMoreOptionsSheet = false
                openSongAlbum()
            },
            onArtistClick = {
                showMoreOptionsSheet = false
                openSongArtist()
            },
            onShowTimerClick = {
                showTimerSheet = true
            },
            onQualitySelected = viewModel::updateQuality,
            onToggleIntelligence = { checked ->
                if (checked) {
                    val songId = currentTrack.mediaId.toLongOrNull() ?: 0L
                    viewModel.startIntelligenceMode(songId, title, artist, coverUrl)
                } else {
                    viewModel.playerManager.disableIntelligence()
                }
            },
            onStartSimilarRoaming = {
                val songId = currentTrack.mediaId.toLongOrNull() ?: 0L
                viewModel.startSimilarSongsRoaming(songId, title, artist, coverUrl)
            },
            onInsertSimilarSongs = {
                val songId = currentTrack.mediaId.toLongOrNull() ?: 0L
                viewModel.insertSimilarSongs(songId)
            },
            onCollectClick = {
                val songId = currentTrack.mediaId.toLongOrNull()
                if (songId != null) {
                    collectSongId = songId
                    viewModel.prepareCollectDialog(songId)
                }
            },
            onShareClick = { shareCurrentSong() },
            onDownloadClick = { showDownloadQualitySheet = true },
            onDefaultDownloadClick = {
                val songId = currentTrack.mediaId.toLongOrNull() ?: 0L
                val artistNames = if (podcast.isPodcast) {
                    artist
                } else {
                    songDetail?.ar?.joinToString("/") { it.name }?.takeIf { it.isNotBlank() } ?: artist
                }
                val albumName = if (podcast.isPodcast) podcast.radioName else (songDetail?.al?.name ?: "")
                val albumYear = com.lin0721.linmusic.core.download.yearFromEpochMillis(songDetail?.publishTime ?: 0)
                viewModel.downloadCurrentSong(
                    songId = songId,
                    songName = title,
                    artistName = artistNames,
                    albumName = albumName,
                    coverUrl = coverUrl,
                    albumYear = albumYear,
                    level = defaultDownloadQuality,
                    isPodcast = podcast.isPodcast,
                    radioId = podcast.radioId
                )
            },
            onSaveCollection = { songId, items -> viewModel.savePlaylistCollection(songId, items, silent = true) },
            onSaveNewCollection = { name, songId -> viewModel.createPlaylistAndAddSong(name, songId) },
            onCollectDismiss = { collectSongId = null },
            onMoreOptionsDismiss = { showMoreOptionsSheet = false },
            onSetTimer = { minutes ->
                viewModel.setSleepTimer(minutes)
                showTimerSheet = false
            },
            onTimerDismiss = { showTimerSheet = false },
            onOutputDeviceSelected = { deviceId -> playerManager.setPreferredAudioDevice(deviceId) },
            onOutputDeviceDismiss = { showOutputDeviceSheet = false }
        )

        val commentSuccess = commentsState as? CommentsState.Success
        val isKugouComment = commentSuccess?.platform == com.lin0721.linmusic.core.source.MusicPlatform.KUGOU
        val currentCommentUserId = if (isKugouComment) kugouAccount?.uid else userProfile?.uid
        FullPlayerTrailingSheets(
            viewModel = viewModel,
            commentsState = commentsState,
            currentCommentUserId = currentCommentUserId,
            showCommentsSheet = showCommentsSheet,
            onDismissComments = { showCommentsSheet = false },
            commentsBackDismissState = commentsBackDismissState,
            composerState = composerState,
            showCommentFloor = showCommentFloor,
            onSetCommentFloor = { showCommentFloor = it },
            onDismissCommentFloor = { showCommentFloor = false },
            commentFloorBackDismissState = commentFloorBackDismissState,
            floorState = floorState,
            onNavigateToProfile = onNavigateToProfile,
            showDownloadQualitySheet = showDownloadQualitySheet,
            onDismissDownloadQualitySheet = { showDownloadQualitySheet = false },
            currentTrack = currentTrack,
            title = title,
            artist = artist,
            coverUrl = coverUrl,
            songDetail = songDetail,
            podcast = podcast,
            showCardEditorSheet = showCardEditorSheet,
            cardEntries = cardEntries,
            onSaveCardEntries = { entries -> coroutineScope.launch { pluginCards?.source?.save(entries) } },
            onDismissCardEditor = { showCardEditorSheet = false },
            showLyricsSettingsSheet = showLyricsSettingsSheet,
            onDismissLyricsSettings = { showLyricsSettingsSheet = false },
            settingsPreferences = settingsPreferences,
            coroutineScope = coroutineScope,
            fullScreenLyricTextSize = fullScreenLyricTextSize,
            fullScreenLyricLineSpacing = fullScreenLyricLineSpacing,
            fullScreenLyricSecondarySpacing = fullScreenLyricSecondarySpacing,
            fullScreenLyricAlignment = fullScreenLyricAlignment,
            fullScreenLyricSecondaryMode = fullScreenLyricSecondaryMode,
            hasTranslation = hasTranslation,
            hasRoma = hasRoma,
            fullScreenKaraokeAdvancedEffect = fullScreenKaraokeAdvancedEffect,
            fullScreenLyricSpringScroll = fullScreenLyricSpringScroll,
            neteaseLyricsEnabled = neteaseLyricsEnabled,
            qqLyricsEnabled = qqLyricsEnabled,
            amllLyricsEnabled = amllLyricsEnabled,
            fullScreenLyricKeepScreenOn = fullScreenLyricKeepScreenOn
        )
    }
}

internal fun shouldKeepScreenOn(
    keepScreenOnEnabled: Boolean,
    isPlayerVisible: Boolean,
    isLyricsScreenVisible: Boolean,
    isPlaying: Boolean
): Boolean = keepScreenOnEnabled && isPlayerVisible && isLyricsScreenVisible && isPlaying

// 当前歌曲的实际音质展示快照；按 mediaId 绑定，切歌瞬间旧歌的音质不会串到新歌上
@Composable
fun rememberPlaybackQualityDisplay(
    viewModel: PlayerViewModel,
    mediaId: String,
    isPodcast: Boolean
): PlaybackQualityDisplay? {
    // 订阅语言变化，确保切换语言时来源与音质文案实时刷新
    S.player.audio
    S.settingsDetail.qualitySources
    val showPlaybackQuality by viewModel.showPlaybackQuality.collectAsStateWithLifecycle()
    val playbackQuality by viewModel.playerManager.playbackQuality.collectAsStateWithLifecycle()
    if (!showPlaybackQuality || isPodcast) return null
    val quality = playbackQuality?.takeIf { it.mediaId == mediaId } ?: return null
    val label = playbackQualityLabel(quality) ?: return null
    return PlaybackQualityDisplay(quality = quality, label = label)
}

// 全屏播放页底部信息：按「显示播放来源」「显示实际音质」两个开关拼接来源与音质，均按 mediaId 绑定
@Composable
fun rememberPlaybackInfoDisplay(
    viewModel: PlayerViewModel,
    mediaId: String,
    isPodcast: Boolean
): PlaybackQualityDisplay? {
    // 订阅语言变化，确保切换语言时来源与音质文案实时刷新
    S.player.audio
    S.settingsDetail.qualitySources
    val showPlaybackQuality by viewModel.showPlaybackQuality.collectAsStateWithLifecycle()
    val showPlaybackSource by viewModel.showPlaybackSource.collectAsStateWithLifecycle()
    val playbackQuality by viewModel.playerManager.playbackQuality.collectAsStateWithLifecycle()
    val playbackSource by viewModel.playerManager.playbackSource.collectAsStateWithLifecycle()
    if (isPodcast) return null
    val quality = playbackQuality?.takeIf { it.mediaId == mediaId }
    val source = playbackSource?.takeIf { it.mediaId == mediaId }
    val label = composePlaybackInfoLabel(
        sourceLabel = source?.let(::playbackSourceLabel),
        qualityLabel = quality?.let(::playbackQualityLabel),
        showSource = showPlaybackSource,
        showQuality = showPlaybackQuality
    ) ?: return null
    return PlaybackQualityDisplay(quality = quality, label = label, source = source)
}

// 当前歌曲的实际音质短标签；供迷你条等仅需文案的入口复用
@Composable
fun rememberPlaybackQualityLabel(viewModel: PlayerViewModel, mediaId: String, isPodcast: Boolean): String? =
    rememberPlaybackQualityDisplay(viewModel, mediaId, isPodcast)?.label


@Composable
private fun FullPlayerShareAndPickerOverlays(
    showShareCard: Boolean,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    title: String,
    artist: String,
    coverUrl: String,
    duration: Long,
    songLink: String?,
    shareSongId: Long?,
    onDismissShareCard: () -> Unit,
    onNavigateToPrivateChat: (Long) -> Unit,
    artistPickerEntries: List<ArtistPickerEntry>,
    onArtistClick: (Long) -> Unit,
    onDismissArtistPicker: () -> Unit,
    onKugouArtistClick: (String) -> Unit,
    viewModel: PlayerViewModel
) {
    if (showShareCard) {
        LyricShareSheet(
            lyrics = lyrics,
            currentIndex = currentLyricIndex,
            title = title,
            artist = artist,
            coverUrl = coverUrl,
            durationMs = duration,
            songLink = songLink,
            songId = shareSongId,
            initialKind = ShareCardKind.SONG,
            onDismiss = onDismissShareCard,
            onNavigateToPrivateChat = onNavigateToPrivateChat
        )
    }
    if (artistPickerEntries.isNotEmpty()) {
        ArtistPickerSheet(
            artists = artistPickerEntries,
            onArtistClick = onArtistClick,
            onDismiss = onDismissArtistPicker,
            onArtistEntityClick = onKugouArtistClick,
            resolveAvatars = viewModel::resolveArtistAvatars
        )
    }
}

@Composable
private fun FullPlayerQueueFormHost(
    viewModel: PlayerViewModel,
    queueFormVisible: Boolean,
    queueTopBarVisible: Boolean,
    useSharedPlayerTopControls: Boolean,
    hasLegacyLyricsOverlay: Boolean,
    isLyricsFullScreen: Boolean,
    lyricsMode: Boolean,
    onToggleLyricsMode: (Boolean) -> Unit,
    queue: List<QueueItem>,
    currentQueueIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
    queueReplaceEvent: QueueReplaceEvent? = null,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    fullLyrics: List<LyricLine>,
    isFullLyricsLoading: Boolean,
    title: String,
    artist: String,
    coverUrl: String,
    currentPositionProvider: () -> Long,
    lyricPositionProvider: () -> Long,
    colors: PlayerBackdropPalette,
    backdropBaseColor: Color,
    backdropPalette: List<Color>,
    onTogglePlay: () -> Unit,
    controlsOnRight: Boolean,
    onControlsSideChange: (Boolean) -> Unit,
    onToggleSidebarFullscreen: (() -> Unit)?,
    onFullscreenCollapseSwipeByDirection: ((SwipeDirectionIntent) -> Unit)? = null,
    isSidebarFullscreen: Boolean,
    isImmersiveFullscreen: Boolean,
    onToggleImmersiveFullscreen: () -> Unit,
    onToggleLike: () -> Unit = {},
    onClosePlayer: () -> Unit,
    onExitImmersive: () -> Unit,
    onExitQueueForm: () -> Unit,
    onOpenQueuePage: () -> Unit,
    layerFullscreenProgress: (() -> Float)? = null,
    fullscreenLayoutWidth: Dp = Dp.Unspecified,
    dockedPanelWidthHint: Dp = Dp.Unspecified,
    trackKey: Any? = null,
    paletteTrackKey: Any? = null,
    onQueueTopBarVisibleChange: (Boolean) -> Unit,
    queueControlsVisible: Boolean = true,
    queueResetKey: Int = 0,
    isHeartModeAvailable: Boolean = true,
    modifier: Modifier = Modifier
) {
    FullPlayerQueueOverlay(
        viewModel = viewModel,
        visible = queueFormVisible,
        queue = queue,
        currentIndex = currentQueueIndex,
        isPlaying = isPlaying,
        playMode = playMode,
        queueReplaceEvent = queueReplaceEvent,
        lyrics = lyrics,
        currentLyricIndex = currentLyricIndex,
        isLyricsLoading = isLyricsLoading,
        fullLyrics = fullLyrics,
        isFullLyricsLoading = isFullLyricsLoading,
        lyricsMode = lyricsMode,
        onToggleLyricsMode = onToggleLyricsMode,
        title = title,
        artist = artist,
        coverUrl = coverUrl,
        currentPositionProvider = currentPositionProvider,
        lyricPositionProvider = lyricPositionProvider,
        colors = colors,
        backdropBaseColor = backdropBaseColor,
        backdropPalette = backdropPalette,
        onTogglePlayPause = onTogglePlay,
        controlsOnRight = controlsOnRight,
        onControlsSideChange = onControlsSideChange,
        onDismiss = onExitImmersive,
        onToggleSidebarFullscreen = onToggleSidebarFullscreen,
        onFullscreenCollapseSwipeByDirection = onFullscreenCollapseSwipeByDirection,
        isSidebarFullscreen = isSidebarFullscreen,
        isImmersiveFullscreen = isImmersiveFullscreen,
        layerFullscreenProgress = layerFullscreenProgress,
        fullscreenLayoutWidth = fullscreenLayoutWidth,
        dockedPanelWidthHint = dockedPanelWidthHint,
        trackKey = trackKey,
        paletteTrackKey = paletteTrackKey,
        onToggleLike = onToggleLike,
        isHeartModeAvailable = isHeartModeAvailable,
        onTopBarVisibleChange = onQueueTopBarVisibleChange,
        barVisible = queueControlsVisible,
        onBarVisibleChange = onQueueTopBarVisibleChange,
        visibilityResetKey = queueResetKey
    )
    val closeQueueForm = {
        onExitQueueForm()
    }
    FullPlayerSharedTopBar(
        visible = if (queueFormVisible) {
            queueTopBarVisible
        } else {
            useSharedPlayerTopControls && !(hasLegacyLyricsOverlay && isLyricsFullScreen)
        },
        queueFormVisible = queueFormVisible,
        onClosePlayer = onClosePlayer,
        onExitImmersive = closeQueueForm,
        // 收起（左上角主按钮/返回/下滑）始终走同模式逐级上收；
        // 侧边 ↔ 全屏模式只由这个显式全屏切换按钮改变，切换时目标层对齐当前内容层级
        onToggleSidebarFullscreen = onToggleSidebarFullscreen,
        isSidebarFullscreen = isSidebarFullscreen,
        isImmersiveFullscreen = isSidebarFullscreen,
        onToggleImmersiveFullscreen = onToggleSidebarFullscreen ?: {},
        onOpenQueuePage = onOpenQueuePage,
        modifier = modifier
    )
}

// 与播放页同级常驻的共用左上角按钮：普通页/唱片架/沉浸三种形态共用同一锚点
// （状态栏 inset + 16dp、左侧 visualStart 24dp、同尺寸按钮），不再按形态分别计算
@Composable
private fun FullPlayerSharedTopBar(
    visible: Boolean,
    queueFormVisible: Boolean,
    onClosePlayer: () -> Unit,
    onExitImmersive: () -> Unit,
    onToggleSidebarFullscreen: (() -> Unit)?,
    isSidebarFullscreen: Boolean,
    isImmersiveFullscreen: Boolean,
    onToggleImmersiveFullscreen: () -> Unit,
    onOpenQueuePage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = LocalUiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = motion.tween(durationMillis = 160)),
        exit = fadeOut(animationSpec = motion.tween(durationMillis = 200)),
        modifier = modifier
            .padding(top = fullPlayerTopBarAnchorTop(melodiaStatusBarTopPadding()))
            // 三种形态共用同一锚点与状态栏 inset，不再按形态分别算起始位置
            .padding(
                start = FullPlayerTopBarVisualStart + FullPlayerCollapseButtonOffset
            )
    ) {
        FullPlayerCollapseButtons(
            onClose = onClosePlayer,
            onToggleSidebarFullscreen = onToggleSidebarFullscreen,
            isSidebarFullscreen = isSidebarFullscreen,
            onOpenQueue = if (queueFormVisible) null else onOpenQueuePage,
            inImmersive = queueFormVisible,
            onExitImmersive = onExitImmersive,
            circular = queueFormVisible
        )
    }
}

@Composable
private fun FullPlayerQueueOverlay(
    viewModel: PlayerViewModel,
    visible: Boolean,
    queue: List<QueueItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playMode: PlayMode,
    queueReplaceEvent: QueueReplaceEvent? = null,
    lyrics: List<LyricLine>,
    currentLyricIndex: Int,
    isLyricsLoading: Boolean,
    fullLyrics: List<LyricLine>,
    isFullLyricsLoading: Boolean,
    lyricsMode: Boolean,
    onToggleLyricsMode: (Boolean) -> Unit,
    title: String,
    artist: String,
    coverUrl: String,
    currentPositionProvider: () -> Long,
    lyricPositionProvider: () -> Long,
    colors: PlayerBackdropPalette,
    backdropBaseColor: Color,
    backdropPalette: List<Color>,
    onTogglePlayPause: () -> Unit,
    controlsOnRight: Boolean,
    onControlsSideChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onToggleSidebarFullscreen: (() -> Unit)?,
    onFullscreenCollapseSwipeByDirection: ((SwipeDirectionIntent) -> Unit)? = null,
    isSidebarFullscreen: Boolean,
    isImmersiveFullscreen: Boolean,
    layerFullscreenProgress: (() -> Float)? = null,
    fullscreenLayoutWidth: Dp = Dp.Unspecified,
    dockedPanelWidthHint: Dp = Dp.Unspecified,
    trackKey: Any? = null,
    paletteTrackKey: Any? = null,
    onToggleLike: () -> Unit = {},
    onTopBarVisibleChange: (Boolean) -> Unit = {},
    barVisible: Boolean? = null,
    onBarVisibleChange: (Boolean) -> Unit = {},
    visibilityResetKey: Int = 0,
    isHeartModeAvailable: Boolean = true
) {
    val coverColors = LayoutCoverColors(colors.base, colors.textHighlight, colors.palette)
    val lyricColors = rememberPluginLyricColors(coverColors)
    FullPlayerQueuePage(
        visible = visible,
        queue = queue,
        currentIndex = currentIndex,
        isPlaying = isPlaying,
        playMode = playMode,
        queueReplaceEvent = queueReplaceEvent,
        lyrics = lyrics,
        currentLyricIndex = currentLyricIndex,
        isLyricsLoading = isLyricsLoading,
        fullLyrics = fullLyrics,
        isFullLyricsLoading = isFullLyricsLoading,
        lyricsMode = lyricsMode,
        onToggleLyricsMode = onToggleLyricsMode,
        title = title,
        artist = artist,
        coverUrl = coverUrl,
        highlightColor = lyricColors.unsung ?: colors.textHighlight,
        sungColor = lyricColors.sung,
        translationColor = lyricColors.translation,
        romanizationColor = lyricColors.romanization,
        currentPositionProvider = currentPositionProvider,
        lyricPositionProvider = lyricPositionProvider,
        colors = colors,
        backdropBaseColor = backdropBaseColor,
        backdropPalette = backdropPalette,
        onPlayAtIndex = { viewModel.playerManager.playAtIndex(it) },
        onPlayPrevious = viewModel.playerManager::playPrevious,
        onTogglePlayPause = onTogglePlayPause,
        onPlayNext = viewModel.playerManager::playNext,
        onCyclePlayMode = viewModel.playerManager::rotatePlayMode,
        onDismiss = onDismiss,
        controlsOnRight = controlsOnRight,
        onControlsSideChange = onControlsSideChange,
        onToggleSidebarFullscreen = onToggleSidebarFullscreen,
        onFullscreenCollapseSwipeByDirection = onFullscreenCollapseSwipeByDirection,
        isSidebarFullscreen = isSidebarFullscreen,
        isImmersiveFullscreen = isImmersiveFullscreen,
        layerFullscreenProgress = layerFullscreenProgress,
        fullscreenLayoutWidth = fullscreenLayoutWidth,
        dockedPanelWidthHint = dockedPanelWidthHint,
        trackKey = trackKey,
        paletteTrackKey = paletteTrackKey,
        onTopBarVisibleChange = onTopBarVisibleChange,
        barVisible = barVisible,
        onBarVisibleChange = onBarVisibleChange,
        visibilityResetKey = visibilityResetKey,
        onToggleLike = onToggleLike,
        isHeartModeAvailable = isHeartModeAvailable
    )
}

// 播放页尾部覆盖层（评论/楼层/下载选择/卡片编辑/歌词设置），从 FullPlayerScreenContent 拆出以控制单方法字节码体积
@Composable
private fun FullPlayerTrailingSheets(
    viewModel: PlayerViewModel,
    commentsState: CommentsState,
    currentCommentUserId: Long?,
    showCommentsSheet: Boolean,
    onDismissComments: () -> Unit,
    commentsBackDismissState: com.lin0721.linmusic.core.ui.back.BackDismissState,
    composerState: com.lin0721.linmusic.core.comment.domain.CommentComposerState,
    showCommentFloor: Boolean,
    onSetCommentFloor: (Boolean) -> Unit,
    onDismissCommentFloor: () -> Unit,
    commentFloorBackDismissState: com.lin0721.linmusic.core.ui.back.BackDismissState,
    floorState: com.lin0721.linmusic.core.comment.domain.CommentFloorState,
    onNavigateToProfile: (Long) -> Unit,
    showDownloadQualitySheet: Boolean,
    onDismissDownloadQualitySheet: () -> Unit,
    currentTrack: NowPlaying,
    title: String,
    artist: String,
    coverUrl: String,
    songDetail: com.lin0721.linmusic.core.model.Track?,
    podcast: com.lin0721.linmusic.feature.podcast.ui.PodcastPlayerState,
    showCardEditorSheet: Boolean,
    cardEntries: List<com.lin0721.linmusic.core.preferences.PlayerCardEntry>,
    onSaveCardEntries: (List<com.lin0721.linmusic.core.preferences.PlayerCardEntry>) -> Unit,
    onDismissCardEditor: () -> Unit,
    showLyricsSettingsSheet: Boolean,
    onDismissLyricsSettings: () -> Unit,
    settingsPreferences: SettingsPreferences,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    fullScreenLyricTextSize: Int,
    fullScreenLyricLineSpacing: Int,
    fullScreenLyricSecondarySpacing: Int,
    fullScreenLyricAlignment: String,
    fullScreenLyricSecondaryMode: String,
    hasTranslation: Boolean,
    hasRoma: Boolean,
    fullScreenKaraokeAdvancedEffect: Boolean,
    fullScreenLyricSpringScroll: Boolean,
    neteaseLyricsEnabled: Boolean,
    qqLyricsEnabled: Boolean,
    amllLyricsEnabled: Boolean,
    fullScreenLyricKeepScreenOn: Boolean
) {
    val commentSuccess = commentsState as? CommentsState.Success
    val isKugouComment = commentSuccess?.platform == com.lin0721.linmusic.core.source.MusicPlatform.KUGOU
    val requireCommentLogin = {
        val homeStrings = AppI18n.current.home
        ToastManager.showToast(if (isKugouComment) homeStrings.toastLoginKugouFirst else homeStrings.toastLoginAccountFirst)
    }

    AnimatedVisibility(
        visible = showCommentsSheet,
        enter = slideInVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeIn(uiTween(ScreenSlideDurationMs)),
        exit = slideOutVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeOut(uiTween(ScreenSlideDurationMs))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backDismissPreview(commentsBackDismissState, TransformOrigin(0.5f, 1f))
        ) {
            CommentFullScreen(
                commentsState = commentsState,
                currentUserId = currentCommentUserId,
                composerState = composerState,
                onBack = onDismissComments,
                onSortChange = viewModel::changeCommentSort,
                onLikeComment = viewModel::likeComment,
                onUserClick = { uid ->
                    onDismissComments()
                    onNavigateToProfile(uid)
                },
                onExpandFloor = { comment ->
                    onSetCommentFloor(true)
                    viewModel.openCommentFloor(comment)
                },
                onDeleteClick = { comment -> viewModel.deleteCommentItem(comment) },
                onSubmitComment = { content, target ->
                    if (target != null) {
                        viewModel.submitCommentReply(target.commentId, content)
                    } else {
                        viewModel.submitComment(content)
                    }
                },
                onRequireLogin = requireCommentLogin,
                onLoadMore = viewModel::loadMoreComments,
                onRetry = { viewModel.retryComments() }
            )
        }
    }

    AnimatedVisibility(
        visible = showCommentFloor,
        enter = slideInVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeIn(uiTween(ScreenSlideDurationMs)),
        exit = slideOutVertically(uiTween(ScreenSlideDurationMs)) { it } + fadeOut(uiTween(ScreenSlideDurationMs))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backDismissPreview(commentFloorBackDismissState, TransformOrigin(0.5f, 1f))
        ) {
            CommentFloorScreen(
                floorState = floorState,
                currentUserId = currentCommentUserId,
                composerState = composerState,
                onBack = onDismissCommentFloor,
                onLoadMore = viewModel::loadMoreCommentFloor,
                onSubmitReply = { parentCommentId, content ->
                    viewModel.submitCommentReply(parentCommentId, content)
                },
                onRequireLogin = requireCommentLogin,
                onDeleteClick = { comment -> viewModel.deleteCommentItem(comment) },
                onLikeClick = { comment -> viewModel.likeComment(comment) },
                onRetry = { (floorState as? CommentFloorState.Success)?.ownerComment?.let(viewModel::openCommentFloor) },
                onUserClick = onNavigateToProfile,
                isLikeClickable = commentSuccess?.canLike ?: true
            )
        }
    }

    if (showDownloadQualitySheet) {
        DownloadQualityPickerSheet(
            songId = currentTrack.mediaId.toLongOrNull(),
            maxDownloadLevel = songDetail?.privilege?.dlLevel,
            onQualitySelected = { level ->
                val songId = currentTrack.mediaId.toLongOrNull() ?: 0L
                val artistNames = if (podcast.isPodcast) {
                    artist
                } else {
                    songDetail?.ar?.joinToString("/") { it.name }?.takeIf { it.isNotBlank() } ?: artist
                }
                val albumName = if (podcast.isPodcast) podcast.radioName else (songDetail?.al?.name ?: "")
                val albumYear = com.lin0721.linmusic.core.download.yearFromEpochMillis(songDetail?.publishTime ?: 0)
                viewModel.downloadCurrentSong(
                    songId = songId,
                    songName = title,
                    artistName = artistNames,
                    albumName = albumName,
                    coverUrl = coverUrl,
                    albumYear = albumYear,
                    level = level,
                    isPodcast = podcast.isPodcast,
                    radioId = podcast.radioId
                )
                onDismissDownloadQualitySheet()
            },
            onDismiss = onDismissDownloadQualitySheet,
            headline = title,
            supportingText = artist
        )
    }

    if (showCardEditorSheet) {
        FullPlayerCardEditorSheet(
            layout = cardEntries,
            onLayoutChange = onSaveCardEntries,
            onDismiss = onDismissCardEditor
        )
    }

    if (showLyricsSettingsSheet) {
        FullScreenLyricsSettingsSheet(
            fontSize = fullScreenLyricTextSize,
            onFontSizeChange = { size ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricTextSize(size) }
            },
            lineSpacing = fullScreenLyricLineSpacing,
            onLineSpacingChange = { spacing ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricLineSpacing(spacing) }
            },
            secondarySpacing = fullScreenLyricSecondarySpacing,
            onSecondarySpacingChange = { spacing ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricSecondarySpacing(spacing) }
            },
            alignment = fullScreenLyricAlignment,
            onAlignmentChange = { align ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricAlignment(align) }
            },
            secondaryMode = fullScreenLyricSecondaryMode,
            onSecondaryModeChange = { mode ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricSecondaryMode(mode) }
            },
            hasTranslation = hasTranslation,
            hasRoma = hasRoma,
            advancedKaraokeEffect = fullScreenKaraokeAdvancedEffect,
            onAdvancedKaraokeEffectChange = { enabled ->
                coroutineScope.launch { settingsPreferences.saveFullScreenKaraokeAdvancedEffect(enabled) }
            },
            springScroll = fullScreenLyricSpringScroll,
            onSpringScrollChange = { enabled ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricSpringScroll(enabled) }
            },
            neteaseLyricsEnabled = neteaseLyricsEnabled,
            onNeteaseLyricsEnabledChange = { enabled ->
                coroutineScope.launch { settingsPreferences.saveNeteaseLyricsEnabled(enabled) }
            },
            qqLyricsEnabled = qqLyricsEnabled,
            onQqLyricsEnabledChange = { enabled ->
                coroutineScope.launch { settingsPreferences.saveQqLyricsEnabled(enabled) }
            },
            amllLyricsEnabled = amllLyricsEnabled,
            onAmllLyricsEnabledChange = { enabled ->
                coroutineScope.launch { settingsPreferences.saveAmllLyricsEnabled(enabled) }
            },
            keepScreenOn = fullScreenLyricKeepScreenOn,
            onKeepScreenOnChange = { enabled ->
                coroutineScope.launch { settingsPreferences.saveFullScreenLyricKeepScreenOn(enabled) }
            },
            onDismiss = onDismissLyricsSettings
        )
    }
}
