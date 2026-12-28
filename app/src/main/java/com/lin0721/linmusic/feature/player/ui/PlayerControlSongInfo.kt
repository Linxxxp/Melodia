package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.player.PersonalFmMode
import com.lin0721.linmusic.core.ui.components.MelodiaIconButton
import com.lin0721.linmusic.core.ui.components.PersonalFmModeOrb
import com.lin0721.linmusic.core.ui.interaction.copyOnLongClick
import com.lin0721.linmusic.core.ui.interaction.pressable
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaPress
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.feature.podcast.ui.PodcastPlayerState
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.Favorite
import com.lin0721.linmusic.core.ui.icons.FavoriteFilled
import com.lin0721.linmusic.core.ui.icons.ChevronDown

// 私人FM 模式胶囊入口：左侧展示当前模式极光圆点，点击打开模式选择弹层
@Composable
fun PersonalFmModePill(
    mode: PersonalFmMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coreStrings = S.player.core
    val queueStrings = S.player.queue
    val pillBackground = MelodiaColors.TextPrimary.copy(
        alpha = if (MelodiaColors.IsDark) 0.12f else 0.08f
    )
    Row(
        modifier = modifier
            .pressable(MelodiaPress.Pill, shape = CircleShape) { onClick() }
            .clip(CircleShape)
            .background(pillBackground)
            .padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PersonalFmModeOrb(mode = mode)
        Text(
            text = coreStrings.fmModeChipLabel(queueStrings.fmModeName(mode)),
            color = MelodiaColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Icon(
            imageVector = MelodiaIcons.ChevronDown,
            contentDescription = coreStrings.switchFmModeDesc,
            tint = MelodiaColors.TextPrimary.copy(alpha = 0.75f),
            modifier = Modifier.size(14.dp)
        )
    }
}

// 封面下方的歌名歌手行，右侧带收藏按钮；标题行前用小红点指示红心状态；
// 私人FM 上下文时在歌名上方展示模式胶囊
@Composable
fun SongInfo(
    title: String,
    artist: String,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
    onAlbumClick: (() -> Unit)? = null,
    // 播客节目：♡ 直接订阅所属电台
    podcast: PodcastPlayerState = PodcastPlayerState(),
    onToggleSubscribe: () -> Unit = {},
    isPersonalFm: Boolean = false,
    personalFmMode: PersonalFmMode = PersonalFmMode.DEFAULT,
    onPersonalFmModeClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.lg)
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = MelodiaSpacing.md)) {
            if (isPersonalFm && onPersonalFmModeClick != null) {
                PersonalFmModePill(
                    mode = personalFmMode,
                    onClick = onPersonalFmModeClick,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LikedDotIndicator(isLiked = isLiked)
                Spacer(modifier = Modifier.width(8.dp))
                SongTitleText(title, onAlbumClick, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(4.dp))
            SongArtistText(artist, onArtistClick)
        }
        SongLikeButton(isLiked, onToggleLike, podcast, onToggleSubscribe, Modifier.offset(x = 10.dp))
    }
}

// 歌曲信息行前的红心指示小红点：未红心时与信息文字同色（主文字色），已红心为红心激活色；
// 状态切换时先放大再缩回原尺寸（峰值 1.42x、共约 250ms），颜色同步渐变过渡，不做瞬变；
// 指示本身不设独立点击热区，红心点击沿用右侧原有红心按钮热区，未缩小任何可点范围
@Composable
private fun LikedDotIndicator(isLiked: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalUiMotion.current
    val dotColor by animateColorAsState(
        targetValue = if (isLiked) MaterialTheme.colorScheme.primary else MelodiaColors.TextPrimary,
        animationSpec = motion.tween(durationMillis = 250),
        label = "liked_dot_color"
    )
    val dotScale = remember { Animatable(1f) }
    var animatedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(isLiked) {
        if (!animatedOnce) {
            animatedOnce = true
            return@LaunchedEffect
        }
        dotScale.animateTo(1.42f, motion.tween(durationMillis = 120, easing = FastOutSlowInEasing))
        dotScale.animateTo(1f, motion.tween(durationMillis = 130, easing = FastOutSlowInEasing))
    }
    Box(
        modifier = modifier
            .size(8.dp)
            .graphicsLayer {
                scaleX = dotScale.value
                scaleY = dotScale.value
            }
            .clip(CircleShape)
            .background(dotColor)
    )
}

// 单行时过长滚动显示，多行时按行数截断
@Composable
fun SongTitleText(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 22.sp,
    lines: Int = 1
) {
    Text(
        text = title,
        color = MelodiaColors.TextPrimary,
        fontSize = fontSize,
        fontWeight = FontWeight.ExtraBold,
        maxLines = lines,
        overflow = if (lines > 1) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = modifier
            .then(if (lines == 1) Modifier.basicMarquee() else Modifier)
            .copyOnLongClick(title, S.player.lyrics.songCopyLabel, onClick = { onClick?.invoke() })
    )
}

@Composable
fun SongArtistText(
    artist: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.sp
) {
    Text(
        text = artist,
        color = MelodiaColors.TextPrimary.copy(alpha = 0.75f),
        fontSize = fontSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.copyOnLongClick(artist, S.player.lyrics.artistCopyLabel, onClick = { onClick?.invoke() })
    )
}

@Composable
fun SongLikeButton(
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    podcast: PodcastPlayerState,
    onToggleSubscribe: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coreStrings = S.player.core
    if (podcast.isPodcast) {
        if (podcast.canSubscribe) {
            MelodiaIconButton(onClick = onToggleSubscribe, modifier = modifier) {
                Icon(
                    if (podcast.subscribed) MelodiaIcons.FavoriteFilled else MelodiaIcons.Favorite,
                    contentDescription = if (podcast.subscribed) coreStrings.unsubscribeRadioDesc else coreStrings.subscribeRadioDesc,
                    tint = MelodiaColors.TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    } else MelodiaIconButton(onClick = onToggleLike, modifier = modifier) {
        // 与播放页其它入口一致：红心实心/空心表示收藏状态
        Icon(
            if (isLiked) MelodiaIcons.FavoriteFilled else MelodiaIcons.Favorite,
            contentDescription = null,
            tint = MelodiaColors.TextPrimary,
            modifier = Modifier.size(28.dp)
        )
    }
}
