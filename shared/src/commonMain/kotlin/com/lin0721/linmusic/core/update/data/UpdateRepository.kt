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
                    val body = dto.body.orEmpty()
                    val apkAsset = dto.assets.firstOrNull { asset ->
                        asset.name.endsWith(".apk", ignoreCase = true) && asset.browserDownloadUrl.isNotBlank()
                    }
                    UpdateInfo(
                        versionName = dto.tagName,
                        versionCode = versionCode,
                        isPrerelease = dto.prerelease,
                        changelog = body,
                        releasePageUrl = dto.htmlUrl.ifBlank { "$RELEASES_URL/tag/${dto.tagName}" },
                        apkUrl = apkAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                        apkName = apkAsset?.name?.takeIf { it.isNotBlank() },
                        apkSize = apkAsset?.size ?: 0L,
                        cdnUrl = jsDelivrApkUrl(body) ?: jsDelivrUrlFor(dto.tagName, apkAsset?.name),
                        apkSha256 = declaredSha256(body)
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
        // 发布时会把 APK 一并提交到仓库的该目录，jsDelivr 直链即指向这里
        const val JSDELIVR_DIST_DIR = "dist"

        // 发布说明里显式写明的 jsDelivr 直链：https://cdn.jsdelivr.net/gh/<owner>/<repo>@<tag>/<path>.apk
        private val JSDELIVR_APK_REGEX = Regex(
            "https?://cdn\\.jsdelivr\\.net/gh/$GITHUB_OWNER/$GITHUB_REPO@[^\\s)\"'<>]*?\\.apk",
            RegexOption.IGNORE_CASE
        )
        // 发布说明里可选声明的安装包校验值：SHA-256: <64 位十六进制>
        private val SHA256_REGEX = Regex("SHA-?256[^0-9a-fA-F]{0,4}([0-9a-fA-F]{64})", RegexOption.IGNORE_CASE)
        private val JSDELIVR_TAG_REGEX = Regex("[A-Za-z0-9._-]+")

        fun jsDelivrApkUrl(changelog: String): String? =
            JSDELIVR_APK_REGEX.find(changelog)?.value

        fun declaredSha256(changelog: String): String? =
            SHA256_REGEX.find(changelog)?.groupValues?.get(1)?.lowercase()

        // 说明里没写直链时按发布约定拼：仓库 dist/ 目录下与 Release 资产同名的 APK
        fun jsDelivrUrlFor(tagName: String, apkName: String?): String? {
            val tag = tagName.trim()
            val name = apkName?.trim().orEmpty()
            if (tag.isEmpty() || !JSDELIVR_TAG_REGEX.matches(tag)) return null
            if (name.isEmpty() || !name.endsWith(".apk", ignoreCase = true)) return null
            return "https://cdn.jsdelivr.net/gh/$GITHUB_OWNER/$GITHUB_REPO@$tag/$JSDELIVR_DIST_DIR/$name"
        }
    }
}
