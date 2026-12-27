package com.lin0721.linmusic.core.update.domain

// 将 release 资产名转换为应用私有目录下安全的 APK 文件名
object ApkFileNameResolver {

    fun resolve(info: UpdateInfo): String {
        val raw = info.apkName?.takeIf { it.isNotBlank() }
            ?: "Melodia-${info.versionName.ifBlank { "update" }}.apk"
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val sanitized = base
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
        val withExt = when {
            sanitized.isBlank() -> "Melodia-update.apk"
            sanitized.endsWith(".apk", ignoreCase = true) -> sanitized
            else -> "$sanitized.apk"
        }
        return withExt
    }
}
