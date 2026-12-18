package com.replica.app.player

import android.content.Context
import android.content.Intent
import com.replica.app.ui.UiVideoFile
import com.replica.core.common.AppLog
import com.replica.core.network.NetworkRepository
import com.replica.core.network.proxy.LocalStreamProxy
import com.replica.core.subtitle.ApiKeyStore

/**
 * 远程文件播放闭环（复刻文档 7.3）。
 *
 * 点远程文件 → 用 [NetworkRepository.proxySource] 把 range 读取包成
 * [LocalStreamProxy.ProxyMediaSource] → 注册到只绑回环的 [LocalStreamProxy] →
 * 生成 `http://127.0.0.1:port/stream?MARK=id` → 塞进播放队列交给 ExoPlayer。
 *
 * 两条硬约束（与复刻文档一致）：
 * 1. 代理只绑 127.0.0.1，局域网设备连不上；
 * 2. 只服务已注册任务，未注册时 getStreamUrl 返回 null。
 */
class RemotePlaybackController(
    private val context: Context,
    private val repository: NetworkRepository,
    private val proxy: LocalStreamProxy,
) {

    /** 当前已注册的 taskId，切下一个文件时先注销上一个，避免无限累积连接。 */
    private var activeTaskId: Long? = null

    /** 为远程文件生成可播放的 UiVideoFile（带 streamUrl）。 */
    fun prepare(
        connectionId: Long,
        file: com.replica.core.network.model.RemoteFile,
        displayName: String = file.name,
    ): UiVideoFile? {
        // 懒启动代理：第一次远程播放才开端口
        val port = try {
            if (proxy.isRunning()) proxy.port() else proxy.start()
        } catch (e: Exception) {
            AppLog.w(TAG, "本地流代理启动失败", e)
            return null
        }
        if (port <= 0) return null

        // 注销上一个源的注册（避免网络流泄漏）
        activeTaskId?.let { proxy.unregisterSource(it) }
        val taskId = nextTaskId()
        proxy.registerSource(
            taskId,
            repository.proxySource(connectionId, file.path, file.mimeType),
        )
        activeTaskId = taskId

        val url = proxy.getStreamUrl(taskId, file.name) ?: run {
            AppLog.w(TAG, "未注册任务拿不到流 URL：$taskId")
            return null
        }
        return UiVideoFile(
            id = taskId,
            path = file.path,
            displayName = displayName,
            durationMs = 0L,
            sizeBytes = file.size.coerceAtLeast(0L),
            streamUrl = url,
        )
    }

    /** 打开播放器播放单个远程文件。 */
    fun play(connectionId: Long, file: com.replica.core.network.model.RemoteFile) {
        val item = prepare(connectionId, file) ?: return
        context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(PlayerActivity.EXTRA_PATHS, PathsPayload.encode(listOf(item)))
                .putExtra(PlayerActivity.EXTRA_INDEX, 0),
        )
    }

    /** 播放器退出时清理注册。 */
    fun release() {
        activeTaskId?.let { proxy.unregisterSource(it) }
        activeTaskId = null
    }

    private fun nextTaskId(): Long = System.currentTimeMillis() + (Math.random() * 1000).toLong()

    private companion object {
        const val TAG = "RemotePlaybackController"
    }
}
