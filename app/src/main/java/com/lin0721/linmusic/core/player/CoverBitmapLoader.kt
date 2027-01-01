package com.lin0721.linmusic.core.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.IOException
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val COVER_SIZE_PX = 480
// 解码完成的软件位图按 uri 记忆：切回最近播过的歌（播放队列往返/随机重播）时大图标零解码即时可用，
// 通知不再等一次 Coil 磁盘/解码流程。条目上限 4（480×480 ARGB_8888 每张约 0.9MB，总量可控）
private const val COVER_BITMAP_CACHE_SIZE = 4

// 4.4.2：按目标长边选最大可用的 2 的幂 inSampleSize（解码器要求 2 的幂）。
// 纯函数便于单测断言：源长边 ≥ targetEdge 时结果满足 targetEdge ≤ 长边/inSample < 2·targetEdge，
// 更小或无效尺寸返回 1（原样解码）
internal fun sampledInSampleSize(srcWidth: Int, srcHeight: Int, targetEdge: Int): Int {
    val longEdge = maxOf(srcWidth, srcHeight)
    if (longEdge <= 0 || targetEdge <= 0) return 1
    var inSampleSize = 1
    while (longEdge / (inSampleSize * 2) >= targetEdge) inSampleSize *= 2
    return inSampleSize
}

// 通知大图标与系统媒体面板共用，取缩放图且同一地址只下载一次
@OptIn(UnstableApi::class)
internal class CoverBitmapLoader(
    context: Context,
    private val scope: CoroutineScope
) : BitmapLoader {

    private val appContext = context.applicationContext
    private val lock = Any()
    private var lastUri: String? = null
    private var lastFuture: ListenableFuture<Bitmap>? = null
    private val decodedByUri = object : LinkedHashMap<String, Bitmap>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > COVER_BITMAP_CACHE_SIZE
    }

    override fun supportsMimeType(mimeType: String): Boolean = Util.isBitmapFactorySupportedMimeType(mimeType)

    // 4.4.2：按目标长边选 2 的幂 inSampleSize（先只解边界再带采样正式解码）。
    // sampledInSampleSize 保证：源长边 ≥ targetEdge 时解码后长边落在 [targetEdge, 2·targetEdge)，
    // 更小的图原样解码。decodeByteArray 只服务通知大图标/媒体面板 artwork，消费尺寸 ≤ 480 档
    internal fun decodeSampledBitmap(data: ByteArray, targetEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampledInSampleSize(bounds.outWidth, bounds.outHeight, targetEdge)
        }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        scope.launch(Dispatchers.IO) {
            try {
                // 4.4.2：内嵌封面按 480 档降采样解码，不再整图进内存
                // （此前 3K×3K 的内嵌封面会按原图解码，而通知大图标与取色消费方都只要 ≤640 档）
                val bitmap = decodeSampledBitmap(data, COVER_SIZE_PX)
                if (bitmap != null) future.set(bitmap) else future.setException(IOException("封面数据无法解码"))
            } catch (e: CancellationException) {
                future.cancel(false)
                throw e
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val key = uri.toString()
        synchronized(lock) {
            val cached = lastFuture
            if (cached != null && lastUri == key && !isFailed(cached)) return cached
            // 解码完成的软件位图命中内存缓存时直接返回，不再走 Coil 请求链
            decodedByUri[key]?.let { bitmap ->
                val future = SettableFuture.create<Bitmap>()
                future.set(bitmap)
                lastUri = key
                lastFuture = future
                return future
            }
            val future = SettableFuture.create<Bitmap>()
            lastUri = key
            lastFuture = future
            scope.launch(Dispatchers.IO) { fetch(uri, future) }
            return future
        }
    }

    private suspend fun fetch(uri: Uri, future: SettableFuture<Bitmap>) {
        try {
            val request = ImageRequest.Builder(appContext)
                .data(sizedModel(uri))
                .size(COVER_SIZE_PX, COVER_SIZE_PX)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .allowHardware(false)
                .build()
            val bitmap = SingletonImageLoader.get(appContext).execute(request).image?.toBitmap()
            if (bitmap != null) {
                synchronized(lock) { decodedByUri[uri.toString()] = bitmap }
                future.set(bitmap)
            } else {
                future.setException(IOException("封面加载失败 uri=$uri"))
            }
        } catch (e: CancellationException) {
            future.cancel(false)
            throw e
        } catch (e: Exception) {
            future.setException(e)
        }
    }

    // 与全屏播放器、下一首预取同一规格，直接命中磁盘缓存
    private fun sizedModel(uri: Uri): Any {
        val raw = uri.toString()
        val isHttp = raw.startsWith("http://") || raw.startsWith("https://")
        return if (isHttp) normalizeFullPlayerCoverUrl(raw) else uri
    }

    private fun isFailed(future: ListenableFuture<Bitmap>): Boolean {
        if (!future.isDone) return false
        if (future.isCancelled) return true
        return try {
            Futures.getDone(future)
            false
        } catch (e: ExecutionException) {
            true
        }
    }
}
