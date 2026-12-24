package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lin0721.linmusic.core.plugin.LocalPlayerLayouts
import com.lin0721.linmusic.core.plugin.PlayerLayoutArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lin0721.linmusic.core.player.PlayMode
import com.lin0721.linmusic.core.player.domain.LyricLine
import com.lin0721.linmusic.core.preferences.PlayerButtonLayout
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.uiSpring
import com.lin0721.linmusic.core.ui.theme.uiTween
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.lin0721.linmusic.core.ui.theme.LocalMelodiaWindowSizeClass
import com.lin0721.linmusic.core.ui.theme.MelodiaWindowSizeClass
import com.lin0721.linmusic.feature.player.presentation.hasSecondaryText
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lin0721.linmusic.core.preferences.SettingsPreferences
import org.koin.compose.koinInject

// ────────────────────────────────────────────────────────────────────────────
// 全屏歌词页：承载下拉关闭手势与滚动跟随状态，装配顶栏、歌词列表与播放控制
// ────────────────────────────────────────────────────────────────────────────
@Composable
fun FullScreenLyricsView(
    lyrics: List<LyricLine>,
    currentIndex: Int,
    // 同时需要高亮的行（对唱/背景和声的重叠区间）；留空时退回只高亮 currentIndex
    activeIndices: Set<Int> = emptySet(),
    isLoading: Boolean,
    title: String,
    artist: String,
    coverUrl: String = "",
    songLink: String? = null,
    qrUrl: String? = null,
    songId: Long? = null,
    base: Color,
    highlightColor: Color,
    onSeek: (Long) -> Unit,
    hazeState: HazeState,
    onClose: () -> Unit,
    onDragClose: () -> Unit = onClose,
    isPlaying: Boolean,
    currentPositionProvider: () -> Long,
    lyricPositionProvider: () -> Long = currentPositionProvider,
    duration: Long,
    onTogglePlay: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    playMode: PlayMode,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onCyclePlayMode: () -> Unit = onToggleShuffle,
    controlsOnRight: Boolean = false,
    onControlsSideChange: (Boolean) -> Unit = {},
    onOpenQueuePage: () -> Unit = {},
    onMoreClick: () -> Unit,
    sungColor: Color? = null,
    harmonySungColor: Color? = null,
    harmonyUnsungColor: Color? = null,
    translationColor: Color? = null,
    romanizationColor: Color? = null,
    onControlsVisibilityChange: (Boolean) -> Unit = {},
    onNavigateToPrivateChat: (Long) -> Unit = {},
    isPersonalFm: Boolean = false,
    onTrashFm: () -> Unit = {},
    coverage: LyricsOverlayCoverage? = null,
    isFullyEntered: () -> Boolean = { true },
    // 从唱片架切到歌词页时，居中封面的起始屏幕矩形，用于封面平移到左侧固定位
    coverStartBounds: Rect? = null,
    // 插件布局：替换整页内容，歌词列表与页面操作经 slots 交给布局
    pluginContent: (@Composable (LyricsPageSlots) -> Unit)? = null
) {
    val hasCanvasBackground = LocalPlayerLayouts.current[PlayerLayoutArea.ANDROID_LYRICS]?.hasCustomBackdrop == true
    val lazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var timerJob by remember { mutableStateOf<Job?>(null) }

    val settingsPreferences: SettingsPreferences = koinInject()
    val fullScreenLyricTextSize by settingsPreferences.fullScreenLyricTextSize.collectAsStateWithLifecycle(initialValue = 22)
    val isExpanded = LocalMelodiaWindowSizeClass.current == MelodiaWindowSizeClass.Expanded
    val effectiveLyricTextSize = if (isExpanded) fullScreenLyricTextSize.coerceIn(20, 40) else fullScreenLyricTextSize
    val fullScreenLyricAlignment by settingsPreferences.fullScreenLyricAlignment.collectAsStateWithLifecycle(initialValue = "left")
    val fullScreenLyricSecondaryMode by settingsPreferences.fullScreenLyricSecondaryMode.collectAsStateWithLifecycle(initialValue = "translation")
    val fullScreenKaraokeAdvancedEffect by settingsPreferences.fullScreenKaraokeAdvancedEffect.collectAsStateWithLifecycle(initialValue = true)
    val fullScreenLyricSpringScroll by settingsPreferences.fullScreenLyricSpringScroll.collectAsStateWithLifecycle(initialValue = false)
    val neteaseLyricsEnabled by settingsPreferences.neteaseLyricsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val qqLyricsEnabled by settingsPreferences.qqLyricsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val amllLyricsEnabled by settingsPreferences.amllLyricsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val fullScreenLyricLineSpacing by settingsPreferences.fullScreenLyricLineSpacing.collectAsStateWithLifecycle(initialValue = 24)
    val fullScreenLyricSecondarySpacing by settingsPreferences.fullScreenLyricSecondarySpacing.collectAsStateWithLifecycle(initialValue = 6)
    val fullScreenLyricAutoHideControls by settingsPreferences.fullScreenLyricAutoHideControls.collectAsStateWithLifecycle(initialValue = false)
    val fullScreenLyricCenterFirstLine by settingsPreferences.fullScreenLyricCenterFirstLine.collectAsStateWithLifecycle(initialValue = false)
    val fullScreenLyricKeepScreenOn by settingsPreferences.fullScreenLyricKeepScreenOn.collectAsStateWithLifecycle(initialValue = false)
    // 状态栏随控件隐藏时仍需避开挖孔摄像头
    val topSafeInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)
    var areControlsVisible by remember { mutableStateOf(true) }
    var autoHideJob by remember { mutableStateOf<Job?>(null) }

    val hasTranslation = remember(lyrics) { hasSecondaryText(lyrics, "translation") }
    val hasRoma = remember(lyrics) { hasSecondaryText(lyrics, "roma") }
    var showSettingsSheet by remember { mutableStateOf(false) }
    val motionEnabled = LocalUiMotion.current.enabled

    val scheduleAutoHide: () -> Unit = {
        autoHideJob?.cancel()
        if (fullScreenLyricAutoHideControls && !showSettingsSheet) {
            autoHideJob = scope.launch {
                delay(5000L)
                areControlsVisible = false
            }
        }
    }

    val revealControls: () -> Unit = {
        areControlsVisible = true
        scheduleAutoHide()
    }

    val toggleControls: () -> Unit = {
        if (fullScreenLyricAutoHideControls) {
            if (areControlsVisible) {
                autoHideJob?.cancel()
                areControlsVisible = false
            } else {
                revealControls()
            }
        }
    }

    LaunchedEffect(fullScreenLyricAutoHideControls, showSettingsSheet) {
        if (!fullScreenLyricAutoHideControls || showSettingsSheet) {
            autoHideJob?.cancel()
            areControlsVisible = true
        } else {
            scheduleAutoHide()
        }
    }

    LaunchedEffect(areControlsVisible) {
        onControlsVisibilityChange(areControlsVisible)
    }

    DisposableEffect(Unit) {
        onDispose {
            onControlsVisibilityChange(true)
        }
    }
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
        scope.launch {
            settingsPreferences.saveFullScreenLyricSecondaryMode(nextMode)
        }
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeightPx = remember(configuration.screenHeightDp, density) {
        with(density) { configuration.screenHeightDp.dp.toPx() }
    }

    val dragState = rememberFullScreenLyricsDragState(
        lazyListState = lazyListState,
        onClose = onClose,
        onDragClose = onDragClose,
        screenHeightPx = screenHeightPx
    )

    LaunchedEffect(Unit) {
        dragState.reset()
    }

    DisposableEffect(Unit) {
        onDispose {
            dragState.reset()
        }
    }

    // 下拉时下层播放页会从顶部露出，此时不算完整盖住
    val isFullyEnteredState = rememberUpdatedState(isFullyEntered)
    if (coverage != null) {
        DisposableEffect(coverage, dragState) {
            coverage.coveringProvider = { isFullyEnteredState.value() && dragState.offsetY == 0f }
            onDispose { coverage.coveringProvider = { false } }
        }
    }

    // 歌词页手势拖动的纯 UI 交互态，不涉及业务数据，只在本组件内部使用
    var isUserScrolling by remember { mutableStateOf(false) }

    // 底部浮动控制条静置 7 秒后自动淡出，任意触摸后重新出现
    val barInteractionChannel = remember { Channel<Unit>(Channel.CONFLATED) }
    var floatingBarVisible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            floatingBarVisible = true
            val touched = withTimeoutOrNull(FloatingBarIdleHideMs) { barInteractionChannel.receive() }
            if (touched == null) {
                floatingBarVisible = false
                barInteractionChannel.receive()
            }
        }
    }

    val isPlayingState = rememberUpdatedState(isPlaying)

    // 拖动/点击跳转播放进度后，同时结束用户滚动态，恢复自动跟随当前歌词行
    val handleSeek: (Long) -> Unit = { timeMs ->
        isUserScrolling = false
        onSeek(timeMs)
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            if (isUserScrolling) {
                isUserScrolling = false
            }
        } else {
            timerJob?.cancel()
        }
    }

    // 仅在真实触摸手势按下与抬起时维护用户滚动状态，避免程序自动平滑居中滚动时被误判为用户拖拽
    val gestureModifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press) {
                    timerJob?.cancel()
                    isUserScrolling = true
                    if (fullScreenLyricAutoHideControls) {
                        autoHideJob?.cancel()
                    }
                } else if (event.type == PointerEventType.Release) {
                    timerJob?.cancel()
                    if (isPlayingState.value) {
                        timerJob = scope.launch {
                            delay(3000L)
                            isUserScrolling = false
                        }
                    }
                    if (fullScreenLyricAutoHideControls && areControlsVisible) {
                        scheduleAutoHide()
                    }
                }
            }
        }
    }

    val topCornerRadius by remember {
        derivedStateOf {
            if (dragState.offsetY > 0f) 24.dp else 0.dp
        }
    }

    PlayerBackdrop(
        base = base,
        mode = BackdropMode.Immersive,
        animateMesh = isPlaying,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { dragState.onScreenHeightChange(it.height.toFloat()) }
            .nestedScroll(dragState.nestedScrollConnection)
            .graphicsLayer {
                translationY = dragState.offsetY
            }
            .clip(RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius))
            // 拦截全屏歌词页空白处点击，轻触切换控制组件显隐
            .pointerInput(fullScreenLyricAutoHideControls) {
                if (fullScreenLyricAutoHideControls) {
                    detectTapGestures {
                        toggleControls()
                    }
                }
            }
            // Initial 阶段只观察不消费：按最后一次触摸落点记录底栏控制条靠左还是靠右，并重置其静置隐藏计时
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        barInteractionChannel.trySend(Unit)
                        val down = event.changes.firstOrNull { !it.previousPressed && it.pressed }
                        if (down != null) {
                            onControlsSideChange(down.position.x > size.width / 2f)
                        }
                    }
                }
            }
    ) {

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (hasCanvasBackground) Modifier else Modifier.hazeChild(
                        state = hazeState, style = HazeStyle(blurRadius = 40.dp, noiseFactor = 0.02f)
                    ))
                    .windowInsetsPadding(topSafeInsets)
            ) {
                val lyricsList: @Composable (Modifier) -> Unit = { listModifier ->
                    FullScreenLyricsStage(
                        modifier = listModifier,
                        lyrics = lyrics,
                        currentIndex = currentIndex,
                        isLoading = isLoading,
                        highlightColor = highlightColor,
                        sungColor = sungColor,
                        translationColor = translationColor,
                        romanizationColor = romanizationColor,
                        currentPositionProvider = lyricPositionProvider,
                        fontSize = effectiveLyricTextSize,
                        lyricsStyle = rememberPluginLyricsStyle(),
                        secondaryMode = fullScreenLyricSecondaryMode,
                        isPlaying = isPlaying,
                        gestureModifier = gestureModifier,
                        // 点击歌词不再跳转播放进度；仅在自动隐藏模式下用于收起控制栏
                        onLyricClick = {
                            if (fullScreenLyricAutoHideControls && areControlsVisible) {
                                autoHideJob?.cancel()
                                areControlsVisible = false
                            }
                        }
                    )
                }

                if (pluginContent != null) {
                    // 操作插件布局里的控件时推迟自动隐藏
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .pointerInput(fullScreenLyricAutoHideControls) {
                                if (fullScreenLyricAutoHideControls) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(PointerEventPass.Initial)
                                            if (areControlsVisible) scheduleAutoHide()
                                        }
                                    }
                                }
                            }
                    ) {
                        pluginContent(
                            LyricsPageSlots(
                                lyricsList = lyricsList,
                                controlsVisible = areControlsVisible,
                                onClose = onClose,
                                onOpenSettings = { showSettingsSheet = true }
                            )
                        )
                    }
                } else {
                    // 正文区：左侧固定封面 + 右侧两句大字流光歌词；顶栏左上角按钮组叠加在正文上方
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val wide = maxWidth >= 600.dp
                        val coverSize = if (wide) {
                            minOf(maxWidth * 0.30f, maxHeight * 0.55f, 280.dp)
                        } else {
                            minOf(maxWidth * 0.27f, maxHeight * 0.42f).coerceIn(84.dp, 160.dp)
                        }
                        val sidePadding = if (wide) 28.dp else 14.dp
                        val coverGap = if (wide) 24.dp else 12.dp
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(modifier = Modifier.width(sidePadding))
                            LyricsPageCover(
                                coverUrl = coverUrl,
                                startBounds = coverStartBounds,
                                motionEnabled = motionEnabled,
                                modifier = Modifier.size(coverSize)
                            )
                            Spacer(modifier = Modifier.width(coverGap))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                lyricsList(Modifier.fillMaxSize())
                            }
                            Spacer(modifier = Modifier.width(sidePadding))
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = areControlsVisible && floatingBarVisible,
                            enter = fadeIn(uiTween(150)) + slideInVertically(uiTween(150)) { -it / 4 },
                            exit = fadeOut(uiTween(180)) + slideOutVertically(uiTween(180)) { -it / 4 },
                            modifier = Modifier.align(Alignment.TopStart)
                        ) {
                            FullScreenLyricsHeader(
                                title = title,
                                artist = artist,
                                onClose = onClose,
                                onDragDelta = { delta -> dragState.onHeaderDrag(delta) },
                                onDragStart = { dragState.onHeaderDragStart() },
                                onDragRelease = { velocity -> dragState.handleDragRelease(velocity = velocity) }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = areControlsVisible,
                        enter = fadeIn(uiTween(260)) + slideInVertically(uiTween(260)) { it / 3 },
                        exit = fadeOut(uiTween(220)) + slideOutVertically(uiTween(220)) { it / 3 },
                        modifier = Modifier.pointerInput(fullScreenLyricAutoHideControls) {
                            if (fullScreenLyricAutoHideControls) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent()
                                        scheduleAutoHide()
                                    }
                                }
                            }
                        }
                    ) {
                        // 纯歌词页底栏只保留那组圆形播放控制
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 18.dp)
                        ) {
                            PlayerFloatingControlBar(
                                isQueueActive = false,
                                isPlaying = isPlaying,
                                playMode = playMode,
                                controlsOnRight = controlsOnRight,
                                onToggleView = onOpenQueuePage,
                                onPlayPrevious = onPlayPrevious,
                                onTogglePlayPause = onTogglePlay,
                                onPlayNext = onPlayNext,
                                onCyclePlayMode = onCyclePlayMode,
                                visible = floatingBarVisible
                            )
                        }
                    }
                }
            }

        if (showSettingsSheet) {
            FullScreenLyricsSettingsSheet(
                fontSize = fullScreenLyricTextSize,
                onFontSizeChange = { size ->
                    scope.launch { settingsPreferences.saveFullScreenLyricTextSize(size) }
                },
                lineSpacing = fullScreenLyricLineSpacing,
                onLineSpacingChange = { spacing ->
                    scope.launch { settingsPreferences.saveFullScreenLyricLineSpacing(spacing) }
                },
                secondarySpacing = fullScreenLyricSecondarySpacing,
                onSecondarySpacingChange = { spacing ->
                    scope.launch { settingsPreferences.saveFullScreenLyricSecondarySpacing(spacing) }
                },
                alignment = fullScreenLyricAlignment,
                onAlignmentChange = { align ->
                    scope.launch { settingsPreferences.saveFullScreenLyricAlignment(align) }
                },
                secondaryMode = fullScreenLyricSecondaryMode,
                onSecondaryModeChange = { mode ->
                    scope.launch { settingsPreferences.saveFullScreenLyricSecondaryMode(mode) }
                },
                hasTranslation = hasTranslation,
                hasRoma = hasRoma,
                advancedKaraokeEffect = fullScreenKaraokeAdvancedEffect,
                onAdvancedKaraokeEffectChange = { enabled ->
                    scope.launch { settingsPreferences.saveFullScreenKaraokeAdvancedEffect(enabled) }
                },
                springScroll = fullScreenLyricSpringScroll,
                onSpringScrollChange = { enabled ->
                    scope.launch { settingsPreferences.saveFullScreenLyricSpringScroll(enabled) }
                },
                neteaseLyricsEnabled = neteaseLyricsEnabled,
                onNeteaseLyricsEnabledChange = { enabled ->
                    scope.launch { settingsPreferences.saveNeteaseLyricsEnabled(enabled) }
                },
                qqLyricsEnabled = qqLyricsEnabled,
                onQqLyricsEnabledChange = { enabled ->
                    scope.launch { settingsPreferences.saveQqLyricsEnabled(enabled) }
                },
                amllLyricsEnabled = amllLyricsEnabled,
                onAmllLyricsEnabledChange = { enabled ->
                    scope.launch { settingsPreferences.saveAmllLyricsEnabled(enabled) }
                },
                autoHideControls = fullScreenLyricAutoHideControls,
                onAutoHideControlsChange = { enabled ->
                    scope.launch { settingsPreferences.saveFullScreenLyricAutoHideControls(enabled) }
                },
                centerFirstLine = fullScreenLyricCenterFirstLine,
                onCenterFirstLineChange = { enabled ->
                    scope.launch { settingsPreferences.saveFullScreenLyricCenterFirstLine(enabled) }
                },
                keepScreenOn = fullScreenLyricKeepScreenOn,
                onKeepScreenOnChange = { enabled ->
                    scope.launch { settingsPreferences.saveFullScreenLyricKeepScreenOn(enabled) }
                },
                onDismiss = { showSettingsSheet = false }
            )
        }

    }
}

// 交给插件布局的页面能力：歌词列表、控件是否显示、关闭与歌词设置
class LyricsPageSlots(
    val lyricsList: @Composable (Modifier) -> Unit,
    val controlsVisible: Boolean,
    val onClose: () -> Unit,
    val onOpenSettings: () -> Unit
)
