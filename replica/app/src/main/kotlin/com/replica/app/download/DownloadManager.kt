package com.replica.app.download

import android.content.Context
import com.replica.core.common.AppLog
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.entity.DownloadItemEntity
import com.replica.core.data.local.entity.DownloadSource
import com.replica.core.data.local.entity.DownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 下载中心的数据入口：校验 URL → 落 `download_items` → 交 [DownloadService] 跑。
 *
 * 落盘目录固定在 app 专属外部目录 `Android/data/<pkg>/files/Download`：
 * 不需要存储权限（Android 11+ 分区存储下公共 Downloads 要 MANAGE_EXTERNAL_STORAGE），
 * 但会被系统“清除数据”一并删掉——下载中心只管自己的队列，用户明确知道存哪。
 */
class DownloadManager(
    private val context: Context,
    private val dao: DownloadDao,
) {

    /** 提交结果：成功返回任务 id；失败返回原因给 UI 显示。 */
    sealed interface SubmitResult {
        data class Ok(val taskId: Long, val fileName: String) : SubmitResult
        data class Rejected(val reason: String) : SubmitResult
    }

    suspend fun submit(
        urlInput: String,
        title: String = "",
        source: String = DownloadSource.BROWSER,
    ): SubmitResult = withContext(Dispatchers.IO) {
        val url = DownloadLogic.normalizeUrl(urlInput)
            ?: return@withContext SubmitResult.Rejected("请输入 http:// 或 https:// 开头的下载地址")
        val fileName = DownloadLogic.fileNameFromUrl(url)
        val isM3u8 = DownloadLogic.isM3u8(url, fileName)
        val dir = downloadDir()
        dir.mkdirs()
        if (!dir.exists() || !dir.canWrite()) {
            return@withContext SubmitResult.Rejected("下载目录不可写：${dir.absolutePath}")
        }

        val existing = dao.findDuplicate(url, fileName)
        val id = if (existing != null && existing.status in listOf(
                DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.COMPLETED,
            )
        ) {
            existing.id
        } else {
            val now = System.currentTimeMillis()
            dao.insert(
                DownloadItemEntity(
                    url = url,
                    dirPath = dir.absolutePath,
                    fileName = fileName,
                    status = DownloadStatus.QUEUED,
                    progress = 0,
                    downloadedBytes = 0,
                    totalBytes = -1,
                    timeQueued = now,
                    source = source,
                    title = title.trim().ifBlank { fileName },
                    sourceUrl = url,
                    isM3u8 = isM3u8,
                    isAudio = DownloadLogic.isAudio(fileName),
                    chunkCount = 4,
                ),
            )
        }
        // 已有记录且是暂停/失败态：从记录里的 downloadedBytes 续传（引擎负责 .part 粒度续传）
        if (existing != null && DownloadLogic.canResume(existing.status)) {
            dao.setStatus(existing.id, DownloadStatus.QUEUED)
        }
        DownloadService.start(context, id)
        SubmitResult.Ok(id, fileName)
    }

    /** 应用专属下载目录。 */
    fun downloadDir(): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "Download")

    suspend fun retry(item: DownloadItemEntity) {
        dao.setStatus(item.id, DownloadStatus.QUEUED)
        DownloadService.start(context, item.id)
    }

    suspend fun pause(item: DownloadItemEntity) {
        DownloadService.cancel(context, item.id)
    }

    suspend fun remove(item: DownloadItemEntity) {
        runCatching { DownloadService.cancel(context, item.id) }
        // 同时清掉临时分片，避免留下垃圾
        val target = File(item.dirPath, item.fileName)
        runCatching {
            target.delete()
            target.parentFile?.listFiles()?.filter { it.name.startsWith("${item.fileName}.") }
                ?.forEach { it.delete() }
        }
        dao.deleteById(item.id)
    }

    private companion object {
        const val TAG = "DownloadManager"
    }
}
