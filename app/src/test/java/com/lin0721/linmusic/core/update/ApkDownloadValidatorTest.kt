package com.lin0721.linmusic.core.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

// 下载后校验：CDN 返回 HTML 错误页 / 截断文件时必须判为非法安装包，避免安装器报「APK 损坏」
class ApkDownloadValidatorTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun file(name: String, bytes: ByteArray): File =
        folder.newFile(name).apply { writeBytes(bytes) }

    private val zipHead = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    @Test
    fun `html error page is rejected as not a package`() {
        val html = file("download.apk", "<!doctype html><html>rate limited</html>".toByteArray())
        assertEquals(ApkValidation.NotPackage, ApkDownloadValidator.validate(html, 0L, null))
    }

    @Test
    fun `zip container is accepted and truncated file is caught by size check`() {
        val apk = file("real.apk", zipHead + ByteArray(512) { 0x11 })
        assertEquals(ApkValidation.Ok, ApkDownloadValidator.validate(apk, 0L, null))
        // 声明了大小（GitHub 资产 size）时必须完全一致
        assertEquals(ApkValidation.Ok, ApkDownloadValidator.validate(apk, 516L, null))
        assertEquals(ApkValidation.SizeMismatch, ApkDownloadValidator.validate(apk, 10241521L, null))
        // 不足 4 字节的空下载同样不是安装包
        assertEquals(
            ApkValidation.NotPackage,
            ApkDownloadValidator.validate(file("empty.apk", ByteArray(0)), 0L, null)
        )
    }

    @Test
    fun `sha256 mismatch is reported when release notes declare a checksum`() {
        val apk = file("real.apk", zipHead + ByteArray(64) { 0x22 })
        val sha = ApkDownloadValidator.sha256Hex(apk)
        assertEquals(64, sha.length)
        assertEquals(ApkValidation.Ok, ApkDownloadValidator.validate(apk, apk.length(), sha))
        // 大小写不敏感
        assertEquals(ApkValidation.Ok, ApkDownloadValidator.validate(apk, apk.length(), sha.uppercase()))
        // 与声明的校验值不一致时判为校验失败
        assertEquals(
            ApkValidation.ChecksumMismatch,
            ApkDownloadValidator.validate(apk, apk.length(), "0".repeat(64))
        )
        // 格式不合法的校验值视为未提供，不做比对
        assertNull(ApkDownloadValidator.normalizeSha256("not-a-hash"))
        assertNull(ApkDownloadValidator.normalizeSha256(null))
        assertEquals(ApkValidation.Ok, ApkDownloadValidator.validate(apk, apk.length(), "not-a-hash"))
    }
}
