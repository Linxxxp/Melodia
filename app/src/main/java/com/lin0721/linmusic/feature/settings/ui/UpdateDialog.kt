package com.lin0721.linmusic.feature.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lin0721.linmusic.core.i18n.S
import com.lin0721.linmusic.core.i18n.strings.CoreUiStrings
import com.lin0721.linmusic.core.i18n.strings.SettingsAccountAboutStrings
import com.lin0721.linmusic.core.log.AppLogger
import com.lin0721.linmusic.core.ui.components.MelodiaTextButton
import com.lin0721.linmusic.core.ui.components.ToastManager
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.update.ApkFailureAction
import com.lin0721.linmusic.core.update.ApkUpdateError
import com.lin0721.linmusic.core.update.ApkUpdateManager
import com.lin0721.linmusic.core.update.ApkUpdateState
import com.lin0721.linmusic.core.update.apkFailureAction
import com.lin0721.linmusic.core.update.domain.UpdateInfo
import org.koin.compose.koinInject

private const val TAG = "UpdateDialog"

// 全局更新弹窗：展示更新日志，确认后下载 APK 并调起系统安装器
@Composable
fun UpdateDialog(
    info: UpdateInfo,
    onDismiss: () -> Unit,
    onHide: () -> Unit,
    onIgnore: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val updateManager: ApkUpdateManager = koinInject()
    val rawState by updateManager.state.collectAsStateWithLifecycle()
    val state = rawState.takeIf { it.versionName == info.versionName } ?: ApkUpdateState.Idle
    val aa = S.settingsDetail.accountAbout
    val coreUi = S.coreUi

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) updateManager.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isDownloading = state is ApkUpdateState.Downloading
    // 后台下载进行中不锁死弹窗：用户可以关掉弹窗照常使用 App，下载继续
    val backgroundDownloading = state is ApkUpdateState.Downloading && state.inBackground
    val openReleasePage: () -> Unit = {
        runCatching { uriHandler.openUri(info.releasePageUrl) }
            .onSuccess { onHide() }
            .onFailure { e ->
                AppLogger.e(TAG, "打开发布页失败", e)
                ToastManager.showToast(aa.updateManualGithubToast)
            }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading || backgroundDownloading) onHide() },
        title = {
            val channelSuffix = if (info.isPrerelease) aa.betaSuffix else ""
            Text(aa.updateFoundTitle(info.versionName, channelSuffix), color = MelodiaColors.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = info.changelog.ifBlank { aa.updateEmptyNotes },
                    color = MelodiaColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                when (val current = state) {
                    is ApkUpdateState.Downloading -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        val percent = (current.progress * 100).toInt().coerceIn(0, 100)
                        if (current.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { current.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MelodiaColors.Divider
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (current.inBackground) {
                                    aa.updateDownloadingInBackground(percent)
                                } else {
                                    aa.updateDownloadingProgress(percent)
                                },
                                color = MelodiaColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MelodiaColors.Divider
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                // 多源轮询：显示当前正在尝试的源，换源时随之变化
                                text = current.sourceLabel?.let { aa.updateDownloadingFrom(it) }
                                    ?: aa.updateDownloading,
                                color = MelodiaColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }

                    is ApkUpdateState.NeedsInstallPermission -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = aa.updateInstallPermissionTitle,
                            color = MelodiaColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = aa.updateInstallPermissionMessage,
                            color = MelodiaColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }

                    is ApkUpdateState.InstallerLaunched -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = aa.updateDownloadComplete,
                            color = MelodiaColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    is ApkUpdateState.ReadyToInstall -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = aa.updateNotifyCompleteTitle,
                            color = MelodiaColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    is ApkUpdateState.Failed -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = current.error.message(aa, coreUi),
                            color = MelodiaColors.Error,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }

                    ApkUpdateState.Idle -> {
                        if (!info.hasApkAsset) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = aa.updateNoApkAsset,
                                color = MelodiaColors.Error,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (val current = state) {
                is ApkUpdateState.Downloading -> {
                    MelodiaTextButton(onClick = { updateManager.cancelDownload() }) {
                        Text(aa.updateCancelDownload, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                is ApkUpdateState.NeedsInstallPermission -> {
                    MelodiaTextButton(onClick = { updateManager.openInstallPermissionSettings() }) {
                        Text(aa.updateOpenPermissionSettings, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }

                is ApkUpdateState.InstallerLaunched -> {
                    MelodiaTextButton(onClick = { updateManager.reinstall() }) {
                        Text(aa.updateReinstall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }

                is ApkUpdateState.ReadyToInstall -> {
                    MelodiaTextButton(onClick = { updateManager.reinstall() }) {
                        Text(aa.updateInstallNow, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }

                is ApkUpdateState.Failed -> {
                    when (apkFailureAction(info.hasApkAsset, current.error)) {
                        // 全部源失败（含反代被封锁/内容被劫持）：重试 + 打开下载页兜底，保证有手动路径
                        ApkFailureAction.RetryWithManual -> Row {
                            MelodiaTextButton(onClick = openReleasePage) {
                                Text(aa.updateGoDownload, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            MelodiaTextButton(onClick = { updateManager.startDownload(info) }) {
                                Text(aa.updateRetry, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                        // 没有可下载资产：只能去发布页
                        ApkFailureAction.ManualOnly -> {
                            MelodiaTextButton(onClick = openReleasePage) {
                                Text(aa.updateGoDownload, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                ApkUpdateState.Idle -> {
                    if (info.hasApkAsset) {
                        Row {
                            // 后台下载：拉起前台服务后关掉弹窗，App 可照常使用
                            MelodiaTextButton(onClick = {
                                updateManager.startBackgroundDownload(info)
                                onHide()
                            }) {
                                Text(aa.updateBackgroundDownload, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            MelodiaTextButton(onClick = { updateManager.startDownload(info) }) {
                                Text(aa.updateDownloadNow, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        MelodiaTextButton(onClick = openReleasePage) {
                            Text(aa.updateGoDownload, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading || backgroundDownloading) {
                Row {
                    MelodiaTextButton(onClick = onIgnore) {
                        Text(aa.updateIgnoreVersion, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    MelodiaTextButton(onClick = onDismiss) {
                        Text(aa.updateLater, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium
    )
}

private fun ApkUpdateError.message(
    aa: SettingsAccountAboutStrings,
    coreUi: CoreUiStrings
): String = when (this) {
    ApkUpdateError.MissingAsset -> aa.updateNoApkAsset
    ApkUpdateError.RateLimited -> coreUi.updateRateLimitedToast
    ApkUpdateError.Network -> coreUi.updateNetworkErrorToast
    ApkUpdateError.InvalidPackage -> aa.updatePackageInvalid
    ApkUpdateError.Http, ApkUpdateError.Unknown -> aa.updateDownloadFailed
    ApkUpdateError.InstallLaunchFailed -> aa.updateInstallLaunchFailed
}
