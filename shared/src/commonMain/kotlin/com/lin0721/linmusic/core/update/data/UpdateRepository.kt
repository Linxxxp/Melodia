package com.lin0721.linmusic.core.update.data

import com.lin0721.linmusic.core.update.domain.UpdateError
import com.lin0721.linmusic.core.update.domain.UpdateInfo
import com.lin0721.linmusic.core.update.domain.VersionCodeResolver
import com.lin0721.linmusic.core.update.domain.VersionComparator
import kotlin.coroutines.cancellation.CancellationException
import retrofit2.HttpException

class UpdateRepository(private val api: GithubReleaseApi) {

    // 按渠道过滤后取 versionCode 最大的一条，仅当高于当前安装版本才视为"有更新"
    suspend fun fetchLatestUpdate(
        currentVersionCode: Int,
        allowPrerelease: Boolean,
        currentVersionName: String? = null
    ): Result<UpdateInfo?> {
        return try {
            val releases = api.listReleases(GITHUB_OWNER, GITHUB_REPO)
            val candidate = releases
                .asSequence()
                .filterNot { it.draft }
                .filter { allowPrerelease || !it.prerelease }
                .mapNotNull { dto ->
                    val versionCode = VersionCodeResolver.resolve(dto.tagName) ?: return@mapNotNull null
                    val apkAsset = dto.assets.firstOrNull { asset ->
                        asset.name.endsWith(".apk", ignoreCase = true) && asset.browserDownloadUrl.isNotBlank()
                    }
                    UpdateInfo(
                        versionName = dto.tagName,
                        versionCode = versionCode,
                        isPrerelease = dto.prerelease,
                        changelog = dto.body.orEmpty(),
                        releasePageUrl = dto.htmlUrl.ifBlank { "$RELEASES_URL/tag/${dto.tagName}" },
                        apkUrl = apkAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                        apkName = apkAsset?.name?.takeIf { it.isNotBlank() },
                        apkSize = apkAsset?.size ?: 0L,
                        mirrorUrl = goFileMirrorUrl(dto.body.orEmpty())
                    )
                }
                .maxByOrNull { it.versionCode }

            val hasUpdate = candidate != null && VersionComparator.isNewer(
                candidateVersionName = candidate.versionName,
                candidateVersionCode = candidate.versionCode,
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode
            )
            Result.success(if (hasUpdate) candidate else null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Result.failure(e.toUpdateError())
        } catch (e: Exception) {
            Result.failure(
                if (e.isNetworkFailure()) UpdateError.Network(e) else UpdateError.InvalidResponse(e)
            )
        }
    }

    private fun HttpException.toUpdateError(): UpdateError {
        val code = code()
        val response = response()
        val remaining = response?.headers()?.get("X-RateLimit-Remaining")
        val retryAfter = response?.headers()?.get("Retry-After")
        val rateLimited = code == 429 || (code == 403 && (remaining == "0" || retryAfter != null))
        return if (rateLimited) UpdateError.RateLimited() else UpdateError.Http(code)
    }

    // commonMain 不能直接引用 java.io.IOException，沿 cause 链按异常类名/信息识别网络错误
    private fun Throwable.isNetworkFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            val name = current::class.simpleName.orEmpty()
            val message = current.message.orEmpty()
            if (
                name.contains("IOException", ignoreCase = true) ||
                name.contains("Timeout", ignoreCase = true) ||
                name.contains("Connect", ignoreCase = true) ||
                name.contains("UnknownHost", ignoreCase = true) ||
                name.contains("Socket", ignoreCase = true) ||
                name.contains("EOF", ignoreCase = true) ||
                name.contains("Protocol", ignoreCase = true) ||
                name.contains("SSL", ignoreCase = true) ||
                name.contains("Handshake", ignoreCase = true) ||
                name.contains("NoRouteToHost", ignoreCase = true) ||
                name.contains("StreamReset", ignoreCase = true) ||
                name.contains("ConnectionShutdown", ignoreCase = true) ||
                message.contains("unexpected end of stream", ignoreCase = true) ||
                message.contains("failed to connect", ignoreCase = true) ||
                message.contains("timeout", ignoreCase = true) ||
                message.contains("connection reset", ignoreCase = true) ||
                message.contains("connection closed", ignoreCase = true) ||
                message.contains("broken pipe", ignoreCase = true) ||
                message.contains("network is unreachable", ignoreCase = true) ||
                message.contains("no route to host", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    companion object {
        const val GITHUB_OWNER = "Linxxxp"
        const val GITHUB_REPO = "Melodia"
        const val REPOSITORY_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
        const val RELEASES_URL = "$REPOSITORY_URL/releases"

        // 发布说明里的 GoFile 镜像直链（https://gofile.io/d/<id>），
        // GitHub 下载失败或受限时可走镜像下载
        private val GO_FILE_MIRROR_REGEX =
            Regex("https?://(?:www\\.)?gofile\\.io/d/[A-Za-z0-9]+", RegexOption.IGNORE_CASE)

        fun goFileMirrorUrl(changelog: String): String? =
            GO_FILE_MIRROR_REGEX.find(changelog)?.value
    }
}
