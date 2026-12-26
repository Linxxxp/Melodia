package com.lin0721.linmusic.core.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.toBitmap
import com.lin0721.linmusic.core.player.coverMemoryCacheKey
import com.lin0721.linmusic.core.player.quantizedCoverTargetPx
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.MelodiaSpacing
import com.lin0721.linmusic.core.ui.icons.MelodiaIcons
import com.lin0721.linmusic.core.ui.icons.MusicNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 扫光骨架屏背景：surfaceVariant/surface 之间无限循环平移渐变，贴合项目深色低调基调
@Composable
fun Modifier.shimmerBackground(shape: Shape = RectangleShape): Modifier {
    // 关闭界面动画时不再空转无限过渡，直接铺静态底色（车机等低算力设备据此减负）
    val motionEnabled = LocalUiMotion.current.enabled
    val base = MaterialTheme.colorScheme.surfaceVariant
    if (!motionEnabled) return this.background(color = base, shape = shape)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = -600f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_translate"
    )
    val highlight = MaterialTheme.colorScheme.surface
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translateAnim, 0f),
        end = Offset(translateAnim + 400f, 0f)
    )
    return this.background(brush = brush, shape = shape)
}

// 封面图未加载/加载失败时的静态占位：色块 + 居中音符图标，不做动画。
// 配合 AntiFlickerCoverImage 叠层使用，外层的 .clip() 决定最终形状
@Composable
fun CoverPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MelodiaColors.SurfaceLight),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            MelodiaIcons.MusicNote,
            contentDescription = null,
            tint = MelodiaColors.TextDisabled,
            modifier = Modifier.fillMaxSize(0.34f)
        )
    }
}

// 无占位闪烁的封面异步加载：占位图常驻底层，图片直接叠在顶层覆盖，不走 loading/success 插槽整体切换，
// 避免 SubcomposeAsyncImage 那种切片方式在命中内存缓存时仍会闪现一帧占位图。外层 modifier 负责尺寸/裁剪
// 允许硬件位图：软件位图在 GPU 贴图缓存紧张时会被逐帧重新上传；onImageLoaded 拿到的可能是硬件位图，不能直接读像素
@Composable
fun AntiFlickerCoverImage(
    url: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    onImageLoaded: ((android.graphics.Bitmap) -> Unit)? = null,
    // 指定后显式按量化尺寸解码并写入量化的 memoryCacheKey，避免同图多尺寸重复解码
    targetPx: Int? = null,
    crossfadeEnabled: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnImageLoaded by rememberUpdatedState(onImageLoaded)
    val bucket = targetPx?.let(::quantizedCoverTargetPx)
    var isLoaded by remember(url, bucket) { mutableStateOf(false) }
    var isError by remember(url, bucket) { mutableStateOf(false) }

    Box(modifier = modifier) {
        if (url.isEmpty() || !isLoaded || isError) {
            CoverPlaceholder()
        }

        if (url.isNotEmpty()) {
            AsyncImage(
                model = remember(url, bucket, crossfadeEnabled) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .apply {
                            if (bucket != null) {
                                size(bucket, bucket)
                                memoryCacheKey(coverMemoryCacheKey(url, bucket))
                            }
                            crossfade(crossfadeEnabled)
                        }
                        .build()
                },
                contentDescription = null,
                contentScale = contentScale,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            isLoaded = true
                            isError = false
                            // 只有调用方需要位图时才转：无回调场景（封面流/列表等）完全跳过整图拷贝；
                            // 有回调时把 toBitmap 从主线程挪到 Default，避免车机首帧/滚动掉帧
                            val callback = latestOnImageLoaded
                            if (callback != null) {
                                val image = state.result.image
                                scope.launch(Dispatchers.Default) {
                                    val bitmap = try {
                                        image.toBitmap()
                                    } catch (e: Exception) {
                                        null
                                    }
                                    if (bitmap != null) {
                                        withContext(Dispatchers.Main) { callback(bitmap) }
                                    }
                                }
                            }
                        }
                        is AsyncImagePainter.State.Error -> {
                            isLoaded = false
                            isError = true
                        }
                        else -> Unit
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// 模拟一行 EntityRow/SongRow：方块封面 + 两行条状高光，供搜索结果首屏加载使用
@Composable
fun SearchResultRowSkeleton() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MelodiaSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(
            modifier = Modifier
                .size(48.dp)
                .shimmerBackground(MaterialTheme.shapes.extraSmall)
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Spacer(
                modifier = Modifier
                    .width(160.dp)
                    .height(15.dp)
                    .shimmerBackground(RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.height(8.dp))
            Spacer(
                modifier = Modifier
                    .width(100.dp)
                    .height(13.dp)
                    .shimmerBackground(RoundedCornerShape(4.dp))
            )
        }
    }
}

// 模拟发现页热搜/歌单网格：两列条状卡片，供发现页首屏加载使用
@Composable
fun DiscoverySectionSkeleton() {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = MelodiaSpacing.md)) {
        repeat(3) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = MelodiaSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(MelodiaSpacing.sm)
            ) {
                Spacer(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .shimmerBackground(RoundedCornerShape(8.dp))
                )
                Spacer(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .shimmerBackground(RoundedCornerShape(8.dp))
                )
            }
        }
    }
}
