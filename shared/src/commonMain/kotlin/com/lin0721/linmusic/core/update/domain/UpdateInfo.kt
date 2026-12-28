package com.lin0721.linmusic.core.update.domain

// 一次可用更新的领域模型；apkUrl 为 GitHub Release 资产（兜底源），
// cdnUrl 为 jsDelivr 直链（首选源，仓库内 dist/ 下的 APK），apkSha256 为发布说明里可选声明的校验值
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

    // 下载候选源按优先级排列：jsDelivr CDN 优先（国内可达性好），GitHub 资产兜底
    val downloadSources: List<String>
        get() = listOfNotNull(
            cdnUrl?.takeIf { it.isNotBlank() },
            apkUrl?.takeIf { it.isNotBlank() }
        ).distinct()
}
