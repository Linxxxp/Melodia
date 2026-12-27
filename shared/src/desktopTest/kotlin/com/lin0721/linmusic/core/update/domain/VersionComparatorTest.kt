package com.lin0721.linmusic.core.update.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun `相同版本名不提示更新`() {
        assertFalse(
            VersionComparator.isNewer(
                candidateVersionName = "v3.4.0",
                candidateVersionCode = 3040099,
                currentVersionName = "3.4.0",
                currentVersionCode = 3040000
            )
        )
    }

    @Test
    fun `更高基础版本提示更新`() {
        assertTrue(
            VersionComparator.isNewer(
                candidateVersionName = "v3.5.0",
                candidateVersionCode = 3050099,
                currentVersionName = "3.4.0",
                currentVersionCode = 3040000
            )
        )
        // 3.5.0 安装包应识别 tag 3.5.1 的 Release 为可更新版本
        assertTrue(
            VersionComparator.isNewer(
                candidateVersionName = "3.5.1",
                candidateVersionCode = 3050199,
                currentVersionName = "3.5.0",
                currentVersionCode = 3050000
            )
        )
        // 3.5.1 安装包应识别 tag 3.5.2 的 Release 为可更新版本
        assertTrue(
            VersionComparator.isNewer(
                candidateVersionName = "3.5.2",
                candidateVersionCode = 3050299,
                currentVersionName = "3.5.1",
                currentVersionCode = 3050001
            )
        )
        assertFalse(
            VersionComparator.isNewer(
                candidateVersionName = "v3.3.9",
                candidateVersionCode = 3030999,
                currentVersionName = "3.4.0",
                currentVersionCode = 3040000
            )
        )
    }

    @Test
    fun `未提供当前版本名时回退 versionCode 比较`() {
        assertTrue(
            VersionComparator.isNewer(
                candidateVersionName = "v1.13.0",
                candidateVersionCode = 1130099,
                currentVersionName = null,
                currentVersionCode = 1120199
            )
        )
    }
}
