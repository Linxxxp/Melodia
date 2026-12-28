package com.lin0721.linmusic.core.update.domain

// 一次可用更新的领域模型；apkUrl 为 GitHub Release 资产，cdnUrl 为 jsDelivr 直链，
// apkSha256 为发布说明里可选声明的校验值。所有下载源都由 apkUrl 派生，见 apkDownloadSources
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val isPrerelease: Boolean,
    val changelog: String,
    val releasePageUrl: String,
    val apkUrl: String? = null,
    val apkName: String? = null,
    val apkSize: Long = 0L,
    val cdnUrl: String? = null,
    val apkSha256: String? = null
) {
    val hasApkAsset: Boolean get() = !apkUrl.isNullOrBlank() || !cdnUrl.isNullOrBlank()

    // 下载候选源：GitHub 反代前缀 → GitHub 原始资产 → jsDelivr
    val downloadSources: List<String> get() = apkDownloadSources(apkUrl, cdnUrl)
}

// GitHub Release 资产的国内反代前缀：把原始资产 URL 直接拼在最后即可下载。
// 国内直连 github.com / cdn.jsdelivr.net 常被封锁，反代是最可靠的免费通道
val ApkMirrorPrefixes: List<String> = listOf(
    "https://ghfast.top/",
    "https://gh-proxy.com/"
)

// 只有 GitHub Release 资产才适合套反代前缀，其它主机的直链原样使用
fun isGitHubReleaseAsset(url: String): Boolean {
    val lower = url.lowercase()
    return lower.startsWith("https://github.com/") && lower.contains("/releases/download/")
}

// 下载源派生（顺序即尝试顺序）：
// 1) 每个反代前缀 + 原始资产 URL（最快、国内可达）
// 2) GitHub 原始资产
// 3) jsDelivr 直链（仓库内 dist/ 副本）
// 任一源返回 HTML/错误码/大小或哈希不符都由下载端跳过并换下一个，全部失败再走手动下载页
fun apkDownloadSources(
    apkUrl: String?,
    cdnUrl: String?,
    mirrorPrefixes: List<String> = ApkMirrorPrefixes
): List<String> {
    val direct = apkUrl?.trim()?.takeIf { it.isNotEmpty() }
    val mirrored = if (direct != null && isGitHubReleaseAsset(direct)) {
        mirrorPrefixes.map { prefix -> prefix.trimEnd('/') + "/" + direct }
    } else {
        emptyList()
    }
    val fallback = listOfNotNull(direct, cdnUrl?.trim()?.takeIf { it.isNotEmpty() })
    return (mirrored + fallback).distinct()
}
