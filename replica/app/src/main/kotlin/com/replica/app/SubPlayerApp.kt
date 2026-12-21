package com.replica.app

import android.app.Application
import com.replica.core.common.AppLog
import com.replica.app.di.appModule
import com.replica.app.player.PlayerHolder
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

/**
 * 复刻文档 6.2 的启动序列：先判进程（非主进程提前返回），再 Koin、日志、代理/播放器初始化。
 */
class SubPlayerApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // :crash 等非主进程不需要完整初始化
        if (!isMainProcess()) {
            AppLog.i(TAG, "skip init in sub process")
            return
        }
        startKoin {
            androidLogger()
            androidContext(this@SubPlayerApp)
            modules(appModule)
        }
        PlayerHolder.install(this)
        // DEBUG 日志由「开发者选项」开关控制（默认关闭，只保留 WARN 及以上）
        AppLog.debugEnabled = com.replica.core.mpv.DeveloperOptions(this).debugLogsEnabled()
        AppLog.i(TAG, "app initialized")
    }

    private fun isMainProcess(): Boolean =
        packageName == getProcessNameCompat()

    private fun getProcessNameCompat(): String =
        if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName() else packageName

    private companion object {
        const val TAG = "SubPlayerApp"
    }
}
