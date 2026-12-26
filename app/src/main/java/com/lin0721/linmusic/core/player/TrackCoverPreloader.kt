package com.lin0721.linmusic.core.player

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest

// 封面请求统一规格：边缘槽/倒影/模糊背景 240，唱片架中心按像素量化到 480/640，
// 播放页/预取/取色共用 640，保证同一套 URL 变换与 Coil 内存缓存键
internal const val CoverSizeEdge = 240
internal const val CoverSizeMid = 480
internal const val CoverSizeLarge = 640

internal fun quantizedCoverTargetPx(targetPx: Int): Int = when {
    targetPx <= 300 -> CoverSizeEdge
    targetPx <= 560 -> CoverSizeMid
    else -> CoverSizeLarge
}

internal fun quantizedCoverTargetPx(targetPx: Float): Int = quantizedCoverTargetPx(targetPx.toInt())

internal fun coverMemoryCacheKey(url: String, targetPx: Int): String =
    "cover:${quantizedCoverTargetPx(targetPx)}:$url"

// 提前把封面塞进 Coil 缓存，切歌时直接命中避免空白
class TrackCoverPreloader(private val context: Context) {

    fun preload(coverUrl: String) {
        if (coverUrl.isBlank()) return
        val sizedUrl = coverUrlForSize(coverUrl, CoverSizeLarge)
        val imageRequest = ImageRequest.Builder(context)
            .data(sizedUrl)
            .size(CoverSizeLarge, CoverSizeLarge)
            .memoryCacheKey(coverMemoryCacheKey(sizedUrl, CoverSizeLarge))
            .build()
        SingletonImageLoader.get(context).enqueue(imageRequest)
    }
}

private val QQ_COVER_SIZE_REGEX = Regex("T002R[^/]*?M000")
private val NETEASE_PARAM_REGEX = Regex("([?&])param=[^&]*")
private val KUGOU_SIZE_PATH_REGEX = Regex("(/stdmusic/)\\d+(/)")

// 按目标尺寸统一改写各平台封面 URL：
// 网易云补/替换 param=NyN；QQ 替换 T002R…M000；酷狗替换 {size}（兼容已改写过的 /stdmusic/N/）；
// 本地 URI 原样返回。对已经改写过尺寸的 URL 再次调用也保持幂等。
internal fun coverUrlForSize(url: String, size: Int): String {
    if (url.isBlank()) return ""
    val target = size.coerceAtLeast(1)
    val isHttp = url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)
    if (!isHttp) return url
    if (url.contains("T002R")) {
        return QQ_COVER_SIZE_REGEX.replace(url, "T002R${target}x${target}M000")
    }
    if (url.contains("{size}")) {
        return url.replace("{size}", target.toString())
    }
    if (url.contains("stdmusic/")) {
        val replaced = KUGOU_SIZE_PATH_REGEX.replace(url, "$1$target$2")
        if (replaced != url) return replaced
    }
    val isNetease = url.contains("music.126.net", ignoreCase = true) ||
        url.contains("music.163.com", ignoreCase = true) ||
        NETEASE_PARAM_REGEX.containsMatchIn(url)
    if (isNetease) {
        val param = "param=${target}y${target}"
        return if (NETEASE_PARAM_REGEX.containsMatchIn(url)) {
            NETEASE_PARAM_REGEX.replace(url, "$1$param")
        } else {
            val separator = if (url.contains('?')) "&" else "?"
            "$url$separator$param"
        }
    }
    return url
}

// 全屏播放器/预取器统一在线封面规格
internal fun normalizeFullPlayerCoverUrl(url: String): String =
    coverUrlForSize(url, CoverSizeLarge)
