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
        val totalBytes: Long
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

    fun startDownload(info: UpdateInfo, urlOverride: String? = null) {
        // urlOverride 用于镜像直链（如发布说明附带的 GoFile 链接）；镜像与 GitHub 下载共用同一套状态机
        val url = urlOverride?.takeIf { it.isNotBlank() } ?: info.apkUrl
        if (!info.hasApkAsset || url.isNullOrBlank()) {
            _state.value = ApkUpdateState.Failed(info.versionName, ApkUpdateError.MissingAsset)
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            _state.value = ApkUpdateState.Downloading(info.versionName, 0f, 0L, info.apkSize)
            val dir = updatesDir()
            var tempFile: File? = null
            try {
                if (!dir.exists() && !dir.mkdirs()) {
                    throw IOException("无法创建更新目录: ${dir.absolutePath}")
                }
                dir.listFiles()?.forEach { it.deleteRecursively() }
                val target = File(dir, ApkFileNameResolver.resolve(info))
                val part = File(dir, "${target.name}.part")
                tempFile = part
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Melodia-Android/${info.versionName}")
                    .header("Accept", "application/octet-stream")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw DownloadHttpException(response.code)
                    }
                    val body = response.body ?: throw DownloadHttpException(response.code)
                    val total = body.contentLength().takeIf { it > 0L } ?: info.apkSize
                    var downloaded = 0L
                    var lastReport = 0L
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastReport >= 100L) {
                                    lastReport = now
                                    _state.value = ApkUpdateState.Downloading(
                                        versionName = info.versionName,
                                        progress = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f,
                                        downloadedBytes = downloaded,
                                        totalBytes = total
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
                        totalBytes = total
                    )
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                tempFile = null
                if (canRequestPackageInstalls()) {
                    launchInstaller(target, info.versionName)
                } else {
                    _state.value = ApkUpdateState.NeedsInstallPermission(info.versionName, target)
                }
            } catch (e: CancellationException) {
                tempFile?.delete()
                throw e
            } catch (e: DownloadHttpException) {
                tempFile?.delete()
                AppLogger.e(TAG, "下载更新包失败 HTTP ${e.code}", e)
                _state.value = ApkUpdateState.Failed(
                    versionName = info.versionName,
                    error = if (e.code == 429) ApkUpdateError.RateLimited else ApkUpdateError.Http
                )
            } catch (e: Exception) {
                tempFile?.delete()
                AppLogger.e(TAG, "下载更新包失败", e)
                _state.value = ApkUpdateState.Failed(
                    versionName = info.versionName,
                    error = if (e is IOException) ApkUpdateError.Network else ApkUpdateError.Unknown
                )
            }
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
}
