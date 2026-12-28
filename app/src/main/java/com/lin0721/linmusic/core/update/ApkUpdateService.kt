package com.lin0721.linmusic.core.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lin0721.linmusic.MainActivity
import com.lin0721.linmusic.R
import com.lin0721.linmusic.core.i18n.AppI18n
import com.lin0721.linmusic.core.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

private const val TAG = "ApkUpdateService"

// 复用现有歌曲下载的通知渠道（不新建重复渠道），App 启动时已由 DownloadNotificationHelper 创建
private const val NOTIFICATION_CHANNEL_ID = "song_download"
// 9000 段为歌曲下载、9001 为云盘上传，更新下载取空余槽位
private const val NOTIFICATION_ID = 9002
// 通知进度刷新节流间隔，状态流本身 100ms 一跳，通知不用跟这么紧
private const val NOTIFY_MIN_INTERVAL_MS = 500L

const val ACTION_APK_UPDATE_START = "com.lin0721.linmusic.action.APK_UPDATE_START"
const val ACTION_APK_UPDATE_CANCEL = "com.lin0721.linmusic.action.APK_UPDATE_CANCEL"
const val ACTION_APK_UPDATE_INSTALL = "com.lin0721.linmusic.action.APK_UPDATE_INSTALL"

// 更新包后台下载前台服务：只负责保活与通知栏展示，下载/换源/校验/续传仍由
// 单例 ApkUpdateManager 执行（同进程共享状态），App 退后台甚至从最近任务划掉都不中断；
// 若进程仍被系统杀掉，.part + Range 续传机制保证下次下载继续
class ApkUpdateService : Service() {

    private val updateManager: ApkUpdateManager by inject()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_APK_UPDATE_CANCEL -> {
                updateManager.cancelDownload()
                stopForegroundAndSelf(removeNotification = true)
                return START_NOT_STICKY
            }

            ACTION_APK_UPDATE_INSTALL -> {
                handleInstallTap()
                stopForegroundAndSelf(removeNotification = false)
                return START_NOT_STICKY
            }

            ACTION_APK_UPDATE_START -> {
                startForegroundWithNotification()
                // 取走 UI 暂存的任务并驱动下载；无任务且无进行中的下载则直接退出
                val info = updateManager.consumePendingBackgroundDownload()
                info?.let { updateManager.startDownloadInternal(it, inBackground = true) }
                ensureWatching()
                if (info == null && updateManager.state.value !is ApkUpdateState.Downloading) {
                    stopForegroundAndSelf(removeNotification = true)
                }
            }
        }
        return START_NOT_STICKY
    }

    // 跟随下载状态刷新通知，进入终态（完成/失败/取消）后退出前台并停止
    private fun ensureWatching() {
        if (watchJob?.isActive == true) return
        watchJob = serviceScope.launch {
            var sawDownloading = false
            var lastNotifyAt = 0L
            updateManager.state.collect { state ->
                when (state) {
                    is ApkUpdateState.Downloading -> {
                        sawDownloading = true
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastNotifyAt >= NOTIFY_MIN_INTERVAL_MS) {
                            lastNotifyAt = now
                            notify(buildProgressNotification(state))
                        }
                    }

                    is ApkUpdateState.ReadyToInstall -> {
                        showTerminal(buildInstallNotification())
                    }

                    is ApkUpdateState.NeedsInstallPermission -> {
                        // 未授权未知来源安装：通知引导去授权，点击沿用现有安装路径的处理
                        showTerminal(buildInstallPermissionNotification())
                    }

                    is ApkUpdateState.Failed -> {
                        showTerminal(buildFailedNotification())
                    }

                    is ApkUpdateState.InstallerLaunched -> {
                        // 下载期间用户在前台手动触发了安装，通知交给弹窗/安装器处理
                        stopForegroundAndSelf(removeNotification = true)
                    }

                    ApkUpdateState.Idle -> {
                        // 只在确实跑过一轮下载后才把 Idle 当作取消/完成收尾，
                        // 避免启动瞬间把初始 Idle 误判为结束
                        if (sawDownloading) {
                            stopForegroundAndSelf(removeNotification = true)
                        }
                    }
                }
            }
        }
    }

    private fun handleInstallTap() {
        when (updateManager.state.value) {
            is ApkUpdateState.ReadyToInstall,
            is ApkUpdateState.NeedsInstallPermission,
            is ApkUpdateState.InstallerLaunched -> {
                if (updateManager.canRequestPackageInstalls()) {
                    updateManager.reinstall()
                } else {
                    updateManager.openInstallPermissionSettings()
                }
            }

            else -> Unit
        }
    }

    // ======================= 通知 =======================

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val strings = AppI18n.current.download
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            strings.notificationChannelName,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = strings.notificationChannelDesc
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundWithNotification() {
        ensureNotificationChannel()
        val notification = buildProgressNotification(updateManager.state.value as? ApkUpdateState.Downloading)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun serviceActionIntent(action: String): PendingIntent = PendingIntent.getService(
        this, 0,
        Intent(this, ApkUpdateService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun buildProgressNotification(state: ApkUpdateState.Downloading?): Notification {
        val aa = AppI18n.current.settingsDetail.accountAbout
        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(aa.updateNotifyDownloadingTitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .addAction(0, aa.updateCancelDownload, serviceActionIntent(ACTION_APK_UPDATE_CANCEL))
        return if (state != null && state.totalBytes > 0L) {
            val percent = (state.progress * 100).toInt().coerceIn(0, 100)
            builder
                .setContentText(aa.updateDownloadingInBackground(percent))
                .setProgress(100, percent, false)
                .build()
        } else {
            val sourceLabel = state?.sourceLabel
            builder
                .setContentText(sourceLabel?.let { aa.updateDownloadingFrom(it) } ?: aa.updateDownloading)
                .setProgress(0, 0, true)
                .build()
        }
    }

    // 下载完成 → 「点击安装」；点击走 ACTION_INSTALL，沿用现有未知来源权限处理
    private fun buildInstallNotification(): Notification {
        val aa = AppI18n.current.settingsDetail.accountAbout
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(aa.updateNotifyCompleteTitle)
            .setContentText(aa.updateNotifyTapToInstall)
            .setContentIntent(serviceActionIntent(ACTION_APK_UPDATE_INSTALL))
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
    }

    private fun buildInstallPermissionNotification(): Notification {
        val aa = AppI18n.current.settingsDetail.accountAbout
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(aa.updateInstallPermissionTitle)
            .setContentText(aa.updateInstallPermissionMessage)
            .setContentIntent(serviceActionIntent(ACTION_APK_UPDATE_INSTALL))
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
    }

    private fun buildFailedNotification(): Notification {
        val aa = AppI18n.current.settingsDetail.accountAbout
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(aa.updateNotifyFailedTitle)
            .setContentText(aa.updateDownloadFailed)
            .setContentIntent(openAppIntent())
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
    }

    private fun notify(notification: Notification) {
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        }.onFailure { AppLogger.w(TAG, "更新下载通知发送失败", it) }
    }

    // 终态（完成/失败）：先发出通知再脱离前台，通知在服务停止后仍保留在通知栏
    private fun showTerminal(notification: Notification) {
        notify(notification)
        stopForegroundAndSelf(removeNotification = false)
    }

    // DETACH：先脱离前台再由系统保留刚发的终态通知；REMOVE：连通知一起清掉（取消/无终态场景）
    private fun stopForegroundAndSelf(removeNotification: Boolean) {
        ServiceCompat.stopForeground(
            this,
            if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH
        )
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        // UI 点击「后台下载」后调用；UpdateInfo 已暂存在 ApkUpdateManager 单例里
        fun startBackground(context: Context) {
            val intent = Intent(context, ApkUpdateService::class.java).setAction(ACTION_APK_UPDATE_START)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
