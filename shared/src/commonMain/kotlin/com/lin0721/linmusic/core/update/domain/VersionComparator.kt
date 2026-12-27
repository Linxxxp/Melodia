package com.lin0721.linmusic.core.update.domain

// 结合 versionName 与 versionCode 判断候选版本是否比当前版本更新
object VersionComparator {

    fun normalize(versionName: String): String =
        versionName.trim().removePrefix("v").removePrefix("V")

    // 仅解析 major.minor.patch 基础版本，忽略 -beta.N / -rc.N 等预发布后缀
    fun baseVersion(versionName: String): Triple<Int, Int, Int>? {
        val name = normalize(versionName)
        val dashIndex = name.indexOf('-')
        val base = if (dashIndex >= 0) name.substring(0, dashIndex) else name
        val parts = base.split(".")
        if (parts.size != 3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = parts[1].toIntOrNull() ?: return null
        val patch = parts[2].toIntOrNull() ?: return null
        return Triple(major, minor, patch)
    }

    fun isNewer(
        candidateVersionName: String,
        candidateVersionCode: Int,
        currentVersionName: String?,
        currentVersionCode: Int
    ): Boolean {
        if (!currentVersionName.isNullOrBlank()) {
            val candidateName = normalize(candidateVersionName)
            val installedName = normalize(currentVersionName)
            // 同一版本号（含本地默认 versionCode 与 CI 推导值不一致的情况）不提示更新
            if (candidateName.equals(installedName, ignoreCase = true)) return false

            val candidateBase = baseVersion(candidateVersionName)
            val installedBase = baseVersion(currentVersionName)
            if (candidateBase != null && installedBase != null && candidateBase != installedBase) {
                return compareBase(candidateBase, installedBase) > 0
            }
        }
        return candidateVersionCode > currentVersionCode
    }

    private fun compareBase(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int {
        val major = a.first.compareTo(b.first)
        if (major != 0) return major
        val minor = a.second.compareTo(b.second)
        if (minor != 0) return minor
        return a.third.compareTo(b.third)
    }
}
