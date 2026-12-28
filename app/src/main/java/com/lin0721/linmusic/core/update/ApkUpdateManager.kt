package com.lin0721.linmusic.core.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lin0721.linmusic.core.log.AppLogger
import com.lin0721.linmusic.core.update.domain.ApkFileNameResolver
import com.lin0721.linmusic.core.update.domain.UpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

private const val TAG = "ApkUpdateManager"
private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

sealed interface ApkUpdateState {
    val versionName: String?

    data object Idle : ApkUpdateState {
        override val versionName: String? = null
    }

    data class Downloading(
        override val versionName: String,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        // 当前正在尝试的下载源名称（ghfast / gh-proxy / GitHub / jsDelivr），用于 UI 提示正在换源
        val sourceLabel: String? = null,
        // true 表示走前台服务在后台下载，弹窗与通知都用「后台下载」文案
        val inBackground: Boolean = false
    ) : ApkUpdateState

    // 后台下载完成：安装包已校验通过，等待用户从通知或弹窗点击安装
    data class ReadyToInstall(
        override val versionName: String,
        val file: File
    ) : ApkUpdateState

    data class InstallerLaunched(
        override val versionName: String,
        val file: File
    ) : ApkUpdateState

    data class NeedsInstallPermission(
        override val versionName: String,
        val file: File
    ) : ApkUpdateState

    data class Failed(
        override val versionName: String,
        val error: ApkUpdateError
    ) : ApkUpdateState
}

enum class ApkUpdateError {
    MissingAsset,
    RateLimited,
    Network,
    Http,
    // 下载内容不是完整安装包（HTML 错误页 / 截断 / 校验值不符）
    InvalidPackage,
    InstallLaunchFailed,
    Unknown
}

// Android 端自更新：下载 APK 到应用私有目录，并通过 FileProvider 调起系统安装器
class ApkUpdateManager(
    context: Context,
    private val httpClient: OkHttpClient
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<ApkUpdateState>(ApkUpdateState.Idle)
    val state: StateFlow<ApkUpdateState> = _state.asStateFlow()
    private var downloadJob: Job? = null

    // 后台下载时 UI 先把 UpdateInfo 暂存在单例里，前台服务启动后取走（同进程，避免序列化）
    private var pendingBackgroundInfo: UpdateInfo? = null

    // 下载更新包：按候选源顺序尝试（jsDelivr CDN → GitHub Release 资产），
    // 每个源下载完都做安装包校验，HTTP 失败、内容不是 APK、大小/SHA-256 不符时自动换下一个源，
    // 全部失败才报错，避免把 HTML 错误页当 APK 交给安装器后提示「APK 损坏」
    fun startDownload(info: UpdateInfo) {
        startDownloadInternal(info, inBackground = false)
    }

    // 后台下载：暂存任务信息并拉起前台服务，由服务驱动下载并在通知栏展示进度
    fun startBackgroundDownload(info: UpdateInfo) {
        pendingBackgroundInfo = info
        ApkUpdateService.startBackground(appContext)
    }

    internal fun consumePendingBackgroundDownload(): UpdateInfo? =
        pendingBackgroundInfo.also { pendingBackgroundInfo = null }

    internal fun startDownloadInternal(info: UpdateInfo, inBackground: Boolean) {
        val sources = info.downloadSources
        if (sources.isEmpty()) {
            _state.value = ApkUpdateState.Failed(info.versionName, ApkUpdateError.MissingAsset)
            return
        }
        // 与前台「直接下载」互斥：新一轮下载会先取消进行中的那一轮（含后台下载）
        downloadJob?.cancel()
        downloadJob = scope.launch {
            var failure: ApkUpdateError = ApkUpdateError.Unknown
            for (url in sources) {
                try {
                    val target = downloadApk(url, info, inBackground)
                    if (!inBackground) {
                        if (canRequestPackageInstalls()) {
                            launchInstaller(target, info.versionName)
                        } else {
                            _state.value = ApkUpdateState.NeedsInstallPermission(info.versionName, target)
                        }
                    } else {
                        // 后台完成不直接调起安装器，交给通知栏「点击安装」
                        _state.value = if (canRequestPackageInstalls()) {
                            ApkUpdateState.ReadyToInstall(info.versionName, target)
                        } else {
                            ApkUpdateState.NeedsInstallPermission(info.versionName, target)
                        }
                    }
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DownloadHttpException) {
                    failure = if (e.code == 429) ApkUpdateError.RateLimited else ApkUpdateError.Http
                    AppLogger.e(TAG, "下载更新包失败 HTTP ${e.code}: $url", e)
                } catch (e: InvalidPackageException) {
                    failure = ApkUpdateError.InvalidPackage
                    AppLogger.e(TAG, "更新包校验失败（${e.reason}）: $url", e)
                } catch (e: IOException) {
                    failure = ApkUpdateError.Network
                    AppLogger.e(TAG, "下载更新包失败（网络）: $url", e)
                } catch (e: Exception) {
                    failure = ApkUpdateError.Unknown
                    AppLogger.e(TAG, "下载更新包失败: $url", e)
                }
            }
            _state.value = ApkUpdateState.Failed(info.versionName, failure)
        }
    }

    // 单源下载 + 校验；成功返回校验通过的安装包文件，失败抛异常交给上层换源。
    // 支持断点续传：.part 已存在时带 Range 头续传（206 追加，200 或长度不符则从头重下），
    // 中断/换源都不会留下半截 .apk 交给安装器
    private suspend fun downloadApk(url: String, info: UpdateInfo, inBackground: Boolean): File {
        val context = currentCoroutineContext()
        val sourceLabel = ApkDownloadPlan.sourceLabel(url)
        _state.value = ApkUpdateState.Downloading(
            versionName = info.versionName,
            progress = 0f,
            downloadedBytes = 0L,
            totalBytes = info.apkSize,
            sourceLabel = sourceLabel,
            inBackground = inBackground
        )
        val dir = updatesDir()
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("无法创建更新目录: ${dir.absolutePath}")
        }
        val target = File(dir, ApkFileNameResolver.resolve(info))
        val part = File(dir, "${target.name}.part")
        // 只清掉上次残留的其它文件与已完成的同名包，保留 .part 以便续传
        dir.listFiles()?.forEach { stale ->
            if (stale.name != part.name) stale.deleteRecursively()
        }
        val resumeFrom = part.length().takeIf { it > 0L && it < info.apkSize } ?: 0L
        if (resumeFrom == 0L && part.exists()) part.delete()
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Melodia-Android/${info.versionName}")
                .header("Accept", "application/octet-stream")
                .apply {
                    if (resumeFrom > 0L) header("Range", "bytes=$resumeFrom-")
                }
                .build()
            httpClient.newCall(request).execute().use { response ->
                // 续传请求若被忽略（200 而非 206），从响应头拿到的内容是从头开始的，需要清空重写
                val resumed = resumeFrom > 0L && response.code == 206
                if (!response.isSuccessful) {
                    throw DownloadHttpException(response.code)
                }
                val body = response.body ?: throw DownloadHttpException(response.code)
                // 内容类型是 HTML 说明拿到的是下载页/错误页，直接判定不是安装包并换源
                if (body.contentType()?.subtype.equals("html", ignoreCase = true)) {
                    throw InvalidPackageException("content-type html")
                }
                val remaining = body.contentLength().takeIf { it > 0L }
                val total = when {
                    resumed && remaining != null -> resumeFrom + remaining
                    remaining != null -> remaining
                    else -> info.apkSize
                }
                var downloaded = if (resumed) resumeFrom else 0L
                var lastReport = 0L
                if (downloaded > 0L) {
                    _state.value = ApkUpdateState.Downloading(
                        versionName = info.versionName,
                        progress = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        sourceLabel = sourceLabel,
                        inBackground = inBackground
                    )
                }
                body.byteStream().use { input ->
                    // 续传时以追加模式打开，否则从头覆盖（避免先截断把已下载内容丢掉）
                    val output = if (resumed) {
                        java.io.FileOutputStream(part, true)
                    } else {
                        java.io.FileOutputStream(part, false)
                    }
                    output.use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            context.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastReport >= 100L) {
                                lastReport = now
                                _state.value = ApkUpdateState.Downloading(
                                    versionName = info.versionName,
                                    progress = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    sourceLabel = sourceLabel,
                                    inBackground = inBackground
                                )
                            }
                        }
                    }
                }
                if (downloaded <= 0L) throw DownloadHttpException(response.code)
                _state.value = ApkUpdateState.Downloading(
                    versionName = info.versionName,
                    progress = if (total > 0L) 1f else 0f,
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    sourceLabel = sourceLabel,
                    inBackground = inBackground
                )
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            when (val validation = ApkDownloadValidator.validate(target, info.apkSize, info.apkSha256)) {
                ApkValidation.Ok -> return target
                else -> {
                    target.delete()
                    part.delete()
                    throw InvalidPackageException(validation.name)
                }
            }
        } catch (t: Throwable) {
            // 校验/内容类错误丢弃残留；网络中断保留 .part 供下一次续传
            if (t is InvalidPackageException) part.delete()
            throw t
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = ApkUpdateState.Idle
    }

    fun canRequestPackageInstalls(): Boolean =
        appContext.packageManager.canRequestPackageInstalls()

    // 从系统设置授权返回后，如已获得权限则自动继续安装
    fun onResume() {
        val current = _state.value
        if (current is ApkUpdateState.NeedsInstallPermission && canRequestPackageInstalls()) {
            launchInstaller(current.file, current.versionName)
        }
    }

    fun reinstall() {
        val current = _state.value
        val (file, versionName) = when (current) {
            is ApkUpdateState.ReadyToInstall -> current.file to current.versionName
            is ApkUpdateState.NeedsInstallPermission -> current.file to current.versionName
            is ApkUpdateState.InstallerLaunched -> current.file to current.versionName
            else -> return
        }
        if (!canRequestPackageInstalls()) {
            _state.value = ApkUpdateState.NeedsInstallPermission(versionName, file)
            return
        }
        launchInstaller(file, versionName)
    }

    fun openInstallPermissionSettings() {
        val packageUri = Uri.parse("package:${appContext.packageName}")
        val launched = runCatching {
            appContext.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.isSuccess
        if (!launched) {
            runCatching {
                appContext.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure { AppLogger.w(TAG, "打开安装权限设置页失败", it) }
        }
    }

    private fun launchInstaller(file: File, versionName: String) {
        try {
            if (!file.exists()) {
                _state.value = ApkUpdateState.Failed(versionName, ApkUpdateError.Unknown)
                return
            }
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri(null, uri)
            }
            appContext.startActivity(intent)
            _state.value = ApkUpdateState.InstallerLaunched(versionName, file)
        } catch (e: Exception) {
            AppLogger.e(TAG, "调起系统安装器失败", e)
            _state.value = if (!canRequestPackageInstalls()) {
                ApkUpdateState.NeedsInstallPermission(versionName, file)
            } else {
                ApkUpdateState.Failed(versionName, ApkUpdateError.InstallLaunchFailed)
            }
        }
    }

    private fun updatesDir(): File {
        val base = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        return File(base, "updates")
    }

    private class DownloadHttpException(val code: Int) : Exception("HTTP $code")

    private class InvalidPackageException(val reason: String) : Exception("invalid apk: $reason")
}
