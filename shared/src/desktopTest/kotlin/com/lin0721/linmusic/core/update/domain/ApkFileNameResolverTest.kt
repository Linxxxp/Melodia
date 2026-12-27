package com.lin0721.linmusic.core.update.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ApkFileNameResolverTest {

    private fun info(apkName: String?, versionName: String = "v3.5.0") = UpdateInfo(
        versionName = versionName,
        versionCode = 3050099,
        isPrerelease = false,
        changelog = "",
        releasePageUrl = "",
        apkName = apkName
    )

    @Test
    fun `使用资产原名`() {
        assertEquals("Melodia-3.5.0.apk", ApkFileNameResolver.resolve(info("Melodia-3.5.0.apk")))
    }

    @Test
    fun `资产名为空时按版本号生成`() {
        assertEquals("Melodia-v3.5.0.apk", ApkFileNameResolver.resolve(info(null)))
    }

    @Test
    fun `清理路径与非法字符`() {
        assertEquals("evil.apk", ApkFileNameResolver.resolve(info("../evil.apk")))
        assertEquals("a_b.apk", ApkFileNameResolver.resolve(info("a b.apk")))
        assertEquals("noext.apk", ApkFileNameResolver.resolve(info("noext")))
    }
}
