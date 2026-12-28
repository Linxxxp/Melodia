package com.lin0721.linmusic.core.update

// 下载源展示名与失败后的 UI 动作：纯函数便于单测，避免 UI 与下载状态机各写一套判断
internal object ApkDownloadPlan {

    // 源标签按主机名归一：反代前缀 → 短名，GitHub → GitHub，jsDelivr → jsDelivr
    fun sourceLabel(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("ghfast.top") -> "ghfast"
            lower.contains("gh-proxy.com") -> "gh-proxy"
            lower.contains("cdn.jsdelivr.net") -> "jsDelivr"
            lower.contains("github.com") || lower.contains("githubusercontent.com") -> "GitHub"
            else -> "镜像"
        }
    }
}

// 全部源失败后的回退动作：
// - RetryWithManual：可重试，同时给「打开下载页」兜底（任何网络/校验类失败都要有手动通道）
// - ManualOnly：没有可下载的资产，只能去发布页
internal enum class ApkFailureAction { RetryWithManual, ManualOnly }

internal fun apkFailureAction(hasApkAsset: Boolean, error: ApkUpdateError): ApkFailureAction =
    if (hasApkAsset && error != ApkUpdateError.MissingAsset) {
        ApkFailureAction.RetryWithManual
    } else {
        ApkFailureAction.ManualOnly
    }
