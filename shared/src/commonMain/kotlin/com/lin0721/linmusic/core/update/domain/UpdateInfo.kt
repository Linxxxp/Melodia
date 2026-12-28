package com.lin0721.linmusic.core.update.domain

// 一次可用更新的领域模型；apkUrl 为空表示该 release 未提供可下载的 APK 资产，
// mirrorUrl 是发布说明里附带的 GoFile 镜像直链（GitHub 下载失败/受限时的备用通道）
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val isPrerelease: Boolean,
    val changelog: String,
    val releasePageUrl: String,
    val apkUrl: String? = null,
    val apkName: String? = null,
    val apkSize: Long = 0L,
    val mirrorUrl: String? = null
) {
    val hasApkAsset: Boolean get() = !apkUrl.isNullOrBlank()
    val hasMirror: Boolean get() = !mirrorUrl.isNullOrBlank()
}
