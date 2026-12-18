package com.replica.app.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.replica.app.MainActivity
import com.replica.core.common.AppLog
import com.replica.core.common.GlobalScopeHolder
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.DownloadStatus
import com.replica.core.download.engine.DirectChunkEngine
import com.replica.core.download.engine.DownloadEvent
import com.replica.core.download.engine.DownloadRequest
import com.replica.core.download.engine.HlsM3u8Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 下载前台服务（复刻文档第 8 节）：做状态机编排，真正的字节搬运在
 * [DirectChunkEngine]（直链多分片）与 [HlsM3u8Engine]（m3u8 分片拼接）。
 *
 * 旧实现有三个致命问题（本轮修复，均有测试与模拟器实测）：
 * 1. **先 `engine.download()` 再 `collect` 事件**：SharedFlow replay=0，等 collect 连上时
 *    进度/完成事件早发完了 → 进度永远停在 0、任务永远 RUNNING；
 * 2. `Failed` 只 setStatus(FAILED) 没写 failureReason，界面无从解释；
 * 3. `ACTION_CANCEL` 后 stopSelf 会把仍在跑的其他任务一起停掉。
 *
 * 现在的顺序：先收集事件（用 CompletableJob 类似的 job 记录），再启动下载。
 */
class DownloadService : Service() {

    private val directEngine: DirectChunkEngine by inject()
    private val hlsEngine: HlsM3u8Engine by inject()
    private val dao: DownloadDao by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 正在跑的任务 → 其协程 Job，取消/暂停时按 taskId 精确处理。 */
    private val running = ConcurrentHashMap<Long, Job>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 12+ 对 startForegroundService 有 5 秒窗口：在这里立刻转前台，
        // 不能等协程调度或查库（真机会 ForegroundServiceDidNotStartInTimeException）。
        if (intent?.action == ACTION_ENQUEUE) {
            startForeground(NOTIFICATION_ID, notification("准备下载…", 0))
        }
        when (intent?.action) {
            ACTION_ENQUEUE -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1)
                if (taskId >= 0) startTask(taskId)
            }
            ACTION_CANCEL -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1)
                if (taskId >= 0) scope.launch { cancelTask(taskId) }
            }
            ACTION_PAUSE -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1)
                if (taskId >= 0) scope.launch { pauseTask(taskId) }
            }
        }
        return START_NOT_STICKY
    }

    /** 真正启动一个已入队的任务。 */
    private fun startTask(taskId: Long) {
        if (running.containsKey(taskId)) return
        val job = scope.launch {
            try {
                val item = dao.byId(taskId) ?: run {
                    AppLog.w(TAG, "task $taskId not found")
                    return@launch
                }
                dao.setStatus(taskId, DownloadStatus.RUNNING)
                updateNotification("正在下载 ${item.fileName}", 0)

                val target = File(item.dirPath, item.fileName).absolutePath
                val engine = if (item.isM3u8) hlsEngine else directEngine
                val request = DownloadRequest(
                    taskId = taskId,
                    url = item.url,
                    targetPath = target,
                    resumeFromBytes = item.downloadedBytes.coerceAtLeast(0L),
                    maxConnections = if (item.chunkCount > 0) item.chunkCount.coerceIn(1, 8) else 4,
                )

                // 关键：先订阅，再启动。订阅放在 download() 之前，
                // 这样 Started/Progress/Completed 都能收到（旧实现顺序反了，进度全丢）。
                // 用 UNDISPATCHED 保证在 launch 返回时已经进入 collect，避免首批事件丢在调度队列里。
                val terminal = kotlinx.coroutines.CompletableDeferred<Unit>()
                val collector = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    engine.events(taskId).collect { event ->
                        handleEvent(item, event)
                        if (event is DownloadEvent.Completed || event is DownloadEvent.Failed) {
                            terminal.complete(Unit)
                        }
                    }
                }
                engine.download(request)
                // 等终态事件被处理完再收尾（Completed/Failed 一定会发）
                withTimeoutOrNull(5_000) { terminal.await() }
                collector.cancel()
            } catch (e: Exception) {
                AppLog.w(TAG, "task $taskId failed", e)
                dao.updateProgress(taskId, DownloadStatus.FAILED, 0, 0, 0, e.message ?: "下载失败")
            } finally {
                running.remove(taskId)
                if (running.isEmpty()) stopForeground(STOP_FOREGROUND_DETACH)
            }
        }
        running[taskId] = job
    }

    private suspend fun handleEvent(item: DownloadItemEntity, event: DownloadEvent) {
        when (event) {
            is DownloadEvent.Started -> {
                val u = DownloadEvents.running(
                    downloadedBytes = item.downloadedBytes,
                    totalBytes = if (event.totalBytes > 0) event.totalBytes else item.totalBytes,
                    progress = 0,
                )
                applyUpdate(item.id, u)
            }
            is DownloadEvent.Progress -> {
                val p = event.progress
                val u = DownloadEvents.running(
                    downloadedBytes = p.downloadedBytes,
                    totalBytes = if (p.totalBytes > 0) p.totalBytes else item.totalBytes,
                    progress = p.percent.coerceAtLeast(0),
                )
                applyUpdate(item.id, u)
                updateNotification("正在下载 ${item.fileName}", p.percent)
            }
            is DownloadEvent.Completed -> {
                val u = DownloadEvents.completed(File(event.filePath).length(), item.totalBytes)
                applyUpdate(item.id, u)
                updateNotification("已完成 ${item.fileName}", 100)
                AppLog.i(TAG, "completed ${item.fileName}")
            }
            is DownloadEvent.Failed -> {
                // 用库里的最新值，而不是任务启动时捕获的 item：否则失败会把已写进去的
                // 进度/已下字节覆盖回 0（旧实现就是这样）。
                val latest = dao.byId(item.id) ?: item
                val u = DownloadEvents.failed(
                    reason = event.reason,
                    downloadedBytes = latest.downloadedBytes,
                    totalBytes = latest.totalBytes,
                    progress = latest.progress,
                )
                applyUpdate(item.id, u)
                updateNotification(
                    if (u.status == DownloadStatus.PAUSED) "已暂停 ${item.fileName}" else "下载失败 ${item.fileName}",
                    latest.progress,
                )
            }
            DownloadEvent.Paused -> dao.setStatus(item.id, DownloadStatus.PAUSED)
        }
    }

    private suspend fun applyUpdate(taskId: Long, u: DownloadEvents.Update) {
        // 迟到的中间态不能覆盖已完成（否则完整文件会被标成"已暂停 3.2/3.8"）
        val current = dao.byId(taskId)?.status
        if (!DownloadEvents.shouldApply(current, u)) return
        dao.updateProgress(
            id = taskId,
            status = u.status,
            downloadedBytes = u.downloadedBytes,
            totalBytes = u.totalBytes,
            progress = u.progress,
            failureReason = u.failureReason,
        )
    }

    private suspend fun cancelTask(taskId: Long) {
        // 已经完成的任务不再接受取消：此时文件已合并落盘，把状态改回 PAUSED 只会误导用户
        // （模拟器实测：暂停正好落在合并完成之后，完整文件被标成"已暂停 3.2 MB / 3.8 MB"）。
        val current = dao.byId(taskId)?.status
        if (current == DownloadStatus.COMPLETED) return
        directEngine.cancel(taskId)
        hlsEngine.cancel(taskId)
        // 不 cancel 编排协程：它还要把引擎的 Failed("cancelled") 事件写库（→ PAUSED）。
        // 直接 cancel 会连同事件收集器一起杀掉，导致终态丢失。
        if (current != DownloadStatus.PAUSED) {
            val item = dao.byId(taskId)
            dao.setStatus(taskId, DownloadStatus.PAUSED)
            item?.let { updateNotification("已暂停 ${it.fileName}", it.progress) }
        }
    }

    private suspend fun pauseTask(taskId: Long) = cancelTask(taskId)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun updateNotification(text: String, percent: Int) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, notification(text, percent))
    }

    private fun notification(text: String, percent: Int): android.app.Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SubPlayer 下载")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .apply { if (percent in 1..99) setProgress(100, percent, false) }
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    companion object {
        const val ACTION_ENQUEUE = "com.replica.app.action.ENQUEUE"
        const val ACTION_CANCEL = "com.replica.app.action.CANCEL"
        const val ACTION_PAUSE = "com.replica.app.action.PAUSE"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_URL = "url"
        const val EXTRA_TARGET = "target"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "DownloadService"

        /** 启动下载（任务已在 download_items 里）。 */
        fun start(context: Context, taskId: Long) {
            context.startForegroundService(
                Intent(context, DownloadService::class.java)
                    .setAction(ACTION_ENQUEUE)
                    .putExtra(EXTRA_TASK_ID, taskId),
            )
        }

        /** 暂停/取消一个任务。 */
        fun cancel(context: Context, taskId: Long) {
            context.startService(
                Intent(context, DownloadService::class.java)
                    .setAction(ACTION_CANCEL)
                    .putExtra(EXTRA_TASK_ID, taskId),
            )
        }
    }
}
