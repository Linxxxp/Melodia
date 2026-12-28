package com.lin0721.linmusic.core.player

import com.lin0721.linmusic.core.platform.AlbumId
import com.lin0721.linmusic.core.platform.ArtistId
import com.lin0721.linmusic.core.platform.KugouTrackMeta
import com.lin0721.linmusic.core.platform.TrackId
import com.lin0721.linmusic.core.platform.UnifiedAlbum
import com.lin0721.linmusic.core.platform.UnifiedArtist
import com.lin0721.linmusic.core.platform.UnifiedTrack
import com.lin0721.linmusic.core.platform.toLegacyExternalTrackOrNull
import com.lin0721.linmusic.core.platform.toUnified
import com.lin0721.linmusic.core.source.ExternalTrack
import com.lin0721.linmusic.core.source.MusicPlatform
import kotlinx.serialization.Serializable
import kotlin.math.absoluteValue

// 播放顺序四态：顺序 → 心动 → 单曲 → 随机 → 顺序
// 枚举顺序与展示/循环顺序一致；持久化按枚举名读写，顺序调整不影响已保存值语义
enum class PlayMode {
    LIST_LOOP,
    INTELLIGENCE,
    SINGLE_LOOP,
    SHUFFLE;

    fun next(): PlayMode = when (this) {
        LIST_LOOP -> INTELLIGENCE
        INTELLIGENCE -> SINGLE_LOOP
        SINGLE_LOOP -> SHUFFLE
        SHUFFLE -> LIST_LOOP
    }

    val isHeartMode: Boolean get() = this == INTELLIGENCE
}

// 播放顺序四态的统一状态策略：四态循环、独立心动按钮、随机/单曲快捷键都从这里取目标状态，
// 保证所有入口同步到同一个 PlayMode
object PlayModePolicy {
    fun next(mode: PlayMode): PlayMode = mode.next()

    fun heartActive(mode: PlayMode): Boolean = mode.isHeartMode

    fun toggleHeartTarget(mode: PlayMode): PlayMode =
        if (mode.isHeartMode) PlayMode.LIST_LOOP else PlayMode.INTELLIGENCE

    fun toggleShuffleTarget(mode: PlayMode): PlayMode =
        if (mode == PlayMode.SHUFFLE) PlayMode.LIST_LOOP else PlayMode.SHUFFLE

    fun toggleRepeatTarget(mode: PlayMode): PlayMode =
        if (mode == PlayMode.SINGLE_LOOP) PlayMode.LIST_LOOP else PlayMode.SINGLE_LOOP
}

@Serializable
data class KugouQueueArtist(val id: String, val name: String)

@Serializable
data class QueueItem(
    val songId: Long,
    val title: String,
    val artist: String,
    val coverUrl: String,
    // 本地外部音频 Uri，非空时直接本地播放
    val localUri: String? = null,
    // 播客节目所属电台 id，非播客为 0
    val radioId: Long = 0,
    // 外部平台歌曲，localUri 为空时由播放器轮到时再经换源插件解析直链
    val external: ExternalTrack? = null,
    // P2 跨平台统一曲目标识与酷狗扩展元数据，旧队列 JSON 缺失时保持 null
    val trackId: TrackId? = null,
    val kugouMeta: KugouTrackMeta? = null,
    val kugouSingerId: String? = null,
    // 酷狗全部歌手（含 id），旧队列 JSON 缺失时为空
    val kugouArtists: List<KugouQueueArtist> = emptyList(),
    // 曲目期望时长（毫秒），用于区分云盘短片段与试听；旧队列 JSON 缺失时为 0
    val durationMs: Long = 0L,
    val albumName: String = "",
    // 网易云盘文件 id，非云盘歌曲或旧队列 JSON 缺失时为 null；手动匹配后与 songId 不同，取链须用它
    val cloudFileId: Long? = null
) {
    val playbackUrlSongId: Long
        get() = cloudFileId ?: songId

    // 统一实体标识解析：显式 trackId -> 本地路径 -> 外部平台 -> 网易云兜底
    val effectiveTrackId: TrackId
        get() = trackId
            ?: localUri?.takeIf { it.isNotBlank() }?.let(TrackId::local)
            ?: external?.let { ext ->
                val raw = if (ext.platform == MusicPlatform.KUGOU) {
                    ext.hash?.trim()?.takeIf { it.isNotEmpty() } ?: ext.id
                } else {
                    ext.id
                }
                TrackId(ext.platform, raw)
            }
            ?: if (songId >= 0L) {
                TrackId.netease(songId)
            } else {
                TrackId(MusicPlatform.NETEASE, songId.toString())
            }

    val effectivePlatform: MusicPlatform
        get() = effectiveTrackId.platform

    fun toUnifiedTrack(): UnifiedTrack {
        if (trackId == null && kugouMeta == null && kugouArtists.isEmpty() && albumName.isBlank() && external != null) {
            return external.toUnified()
        }
        val resolvedAlbumName = albumName.ifBlank { external?.albumName.orEmpty() }
        val resolvedAlbumId = (kugouMeta?.albumId ?: external?.albumId)
            ?.takeIf { it.isNotBlank() && it != "0" }
            ?.let { AlbumId.of(effectivePlatform, it) }
        val resolvedAlbum = if (resolvedAlbumName.isNotBlank() || resolvedAlbumId != null) {
            UnifiedAlbum(
                id = resolvedAlbumId,
                name = resolvedAlbumName,
                coverUrl = coverUrl
            )
        } else {
            null
        }
        val resolvedArtists = when {
            kugouArtists.isNotEmpty() -> kugouArtists.map { UnifiedArtist(id = ArtistId.kugou(it.id), name = it.name) }
            external != null -> external.toUnified().artists
            else -> emptyList()
        }
        val resolvedArtistNames = artist.ifBlank { resolvedArtists.joinToString(" / ") { it.name } }
        // 纯网易云队列项只有 artist 字符串（如 Track.toQueueItem 构造的 QueueItem），没有歌手对象；
        // 红心时要经 toUnifiedTrack → toDisplayTrack 落进「我喜欢的音乐」缓存，artists 为空会让歌手名在列表行/播放页/沉浸顶栏一起丢失
        val effectiveArtists = resolvedArtists.ifEmpty {
            resolvedArtistNames.split(" / ", "/", "、")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { UnifiedArtist(name = it) }
        }
        return UnifiedTrack(
            id = effectiveTrackId,
            name = title,
            artists = effectiveArtists,
            artistNames = resolvedArtistNames,
            album = resolvedAlbum,
            durationMs = durationMs,
            coverUrl = coverUrl,
            kugouMeta = kugouMeta ?: external?.toUnified()?.kugouMeta,
            qqSongId = external?.qqSongId,
            localUri = localUri
        )
    }

    companion object {
        fun fromUnified(track: UnifiedTrack): QueueItem {
            val legacySongId = when (track.platform) {
                MusicPlatform.NETEASE -> track.id.neteaseIdOrNull() ?: 0L
                MusicPlatform.LOCAL -> 0L
                else -> -1L - track.id.canonical.hashCode().toLong().absoluteValue
            }
            val resolvedArtists = track.artistNames.ifBlank {
                track.artists.joinToString(" / ") { it.name }
            }
            val resolvedCover = track.coverUrl.ifBlank {
                track.album?.coverUrl.orEmpty()
            }
            val resolvedAlbumName = track.album?.name.orEmpty()
            val resolvedKugouMeta = track.kugouMeta?.let { meta ->
                if (meta.albumName.isNullOrBlank() && resolvedAlbumName.isNotBlank()) {
                    meta.copy(albumName = resolvedAlbumName)
                } else {
                    meta
                }
            }
            return QueueItem(
                songId = legacySongId,
                title = track.name,
                artist = resolvedArtists,
                coverUrl = resolvedCover,
                localUri = track.localUri,
                external = track.toLegacyExternalTrackOrNull(),
                trackId = track.id,
                kugouMeta = resolvedKugouMeta,
                kugouSingerId = track.artists.firstOrNull { it.id?.platform == MusicPlatform.KUGOU }?.id?.rawId,
                kugouArtists = track.artists.mapNotNull { artist ->
                    artist.id?.takeIf { it.platform == MusicPlatform.KUGOU }
                        ?.let { KugouQueueArtist(id = it.rawId, name = artist.name) }
                },
                durationMs = track.durationMs,
                albumName = resolvedAlbumName
            )
        }
    }
}
