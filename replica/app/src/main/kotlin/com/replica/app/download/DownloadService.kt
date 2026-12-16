package com.replica.app.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.replica.core.common.AppLog
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.entity.DownloadStatus
import com.replica.core.download.engine.DirectChunkEngine
import com.replica.core.download.engine.DownloadRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.File

/**
 * 下载前台服务（复刻文档第 8 节）。这里只做编排外壳，
 * 真正的引擎是 [DirectChunkEngine] / [HlsM3u8Engine]（在 core:download）。
 */
class DownloadService : Service() {

    private val engine: DirectChunkEngine by inject()
    private val dao: DownloadDao by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, notification("准备下载"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1)
                if (taskId >= 0) engine.cancel(taskId)
                stopSelf()
            }
            ACTION_ENQUEUE -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1)
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val target = intent.getStringExtra(EXTRA_TARGET) ?: return START_NOT_STICKY
                if (taskId >= 0) enqueue(taskId, url, target)
            }
        }
        return START_NOT_STICKY
    }

    private fun enqueue(taskId: Long, url: String, target: String) {
        scope.launch {
            dao.setStatus(taskId, DownloadStatus.RUNNING)
            val request = DownloadRequest(taskId = taskId, url = url, targetPath = target)
            engine.download(request)
            engine.events(taskId).collect { event ->
                when (event) {
                    is com.replica.core.download.engine.DownloadEvent.Progress ->
                        dao.updateProgress(
                            id = taskId,
                            status = DownloadStatus.RUNNING,
                            downloadedBytes = event.progress.downloadedBytes,
                            totalBytes = event.progress.totalBytes,
                            progress = event.progress.percent.coerceAtLeast(0),
                            failureReason = null,
                        )
                    is com.replica.core.download.engine.DownloadEvent.Completed ->
                        dao.setStatus(taskId, DownloadStatus.COMPLETED)
                    is com.replica.core.download.engine.DownloadEvent.Failed -> {
                        dao.setStatus(taskId, DownloadStatus.FAILED)
                        stopSelf()
                    }
                    else -> Unit
                }
            }
        }
    }

    /** 由 UI 调用的入队封装。 */
    suspend fun enqueueFromUi(item: com.replica.core.data.local.entity.DownloadItemEntity) {
        val target = File(item.dirPath, item.fileName).absolutePath
        dao.setStatus(item.id, DownloadStatus.QUEUED)
        startService(
            Intent(this, DownloadService::class.java)
                .setAction(ACTION_ENQUEUE)
                .putExtra(EXTRA_TASK_ID, item.id)
                .putExtra(EXTRA_URL, item.url)
                .putExtra(EXTRA_TARGET, target),
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun notification(text: String) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SubPlayer")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .build()

    companion object {
        const val ACTION_ENQUEUE = "com.replica.app.action.ENQUEUE"
        const val ACTION_CANCEL = "com.replica.app.action.CANCEL"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_URL = "url"
        const val EXTRA_TARGET = "target"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1001

        fun cancel(context: Context, taskId: Long) {
            context.startService(
                Intent(context, DownloadService::class.java)
                    .setAction(ACTION_CANCEL)
                    .putExtra(EXTRA_TASK_ID, taskId),
            )
        }
    }
}
