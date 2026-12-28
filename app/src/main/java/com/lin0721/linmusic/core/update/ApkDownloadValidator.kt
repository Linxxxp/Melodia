package com.lin0721.linmusic.core.update

import java.io.File
import java.security.MessageDigest

// 下载完成后的安装包校验：CDN/镜像返回的可能是 HTML 错误页或截断文件，
// 这类内容交给系统安装器只会报「解析包错误/APK 损坏」，所以在应用内先判定并换源重试
internal enum class ApkValidation {
    Ok,
    NotPackage,
    SizeMismatch,
    ChecksumMismatch
}

internal object ApkDownloadValidator {

    // ZIP 本地文件头魔数：APK 一定是 zip 容器，HTML/纯文本一定不是
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun validate(file: File, expectedSize: Long, expectedSha256: String?): ApkValidation {
        if (!looksLikeApk(file)) return ApkValidation.NotPackage
        if (expectedSize > 0L && file.length() != expectedSize) return ApkValidation.SizeMismatch
        val expected = normalizeSha256(expectedSha256) ?: return ApkValidation.Ok
        return if (sha256Hex(file).equals(expected, ignoreCase = true)) {
            ApkValidation.Ok
        } else {
            ApkValidation.ChecksumMismatch
        }
    }

    fun looksLikeApk(file: File): Boolean {
        if (file.length() < ZIP_MAGIC.size) return false
        val head = ByteArray(ZIP_MAGIC.size)
        val read = file.inputStream().use { it.read(head) }
        if (read != ZIP_MAGIC.size) return false
        return head.contentEquals(ZIP_MAGIC)
    }

    // 发布说明里的校验值可能写成大写或带分隔符，统一成小写十六进制串；格式不合法则视为未提供
    fun normalizeSha256(raw: String?): String? {
        val compact = raw?.trim()?.lowercase()?.filter { it in '0'..'9' || it in 'a'..'f' } ?: return null
        return compact.takeIf { it.length == 64 }
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
    }
}
