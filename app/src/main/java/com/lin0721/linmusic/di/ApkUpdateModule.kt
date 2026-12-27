package com.lin0721.linmusic.di

import com.lin0721.linmusic.core.update.ApkUpdateManager
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

// Android 端 APK 自更新下载与安装器调起
val apkUpdateModule = module {
    single { ApkUpdateManager(androidContext(), get(named(GITHUB_HTTP_CLIENT))) }
}
