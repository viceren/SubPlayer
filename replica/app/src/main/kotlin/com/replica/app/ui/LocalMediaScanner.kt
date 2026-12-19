package com.replica.app.ui

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.replica.core.common.AppDispatchers
import com.replica.core.common.AppLog
import kotlinx.coroutines.withContext

/**
 * 本地媒体目录扫描。聚合口径与真机 NeoPlayer 1.8.5 逐行比对确定：
 *
 * - 标题 = 文件所在目录的最后一段（DCIM/Camera/xxx.mp4 → “Camera”）
 * - 路径 = 存储根 + 相对路径的第一级目录（→ /storage/emulated/0/DCIM）
 * - chip  = “n Videos” + 目录总大小
 *
 * 注意：只读 [MediaStore.Video.Media.DATA] 与 SIZE。部分 OEM 的
 * RELATIVE_PATH 只返回一级目录名（甚至带文件名），用它做字符串减会算错，
 * 所以在真机上验证过之后改为完全基于绝对路径推导。
 */
/**
 * 由绝对路径推导 (聚合键, 显示名)。纯函数，便于针对不同 OEM 的 DATA 形态做单元测试。
 *
 * /storage/emulated/0/DCIM/Camera/VID_1.mp4 → ("/storage/emulated/0/DCIM", "Camera")
 * /storage/emulated/0/Download/a.mp4          → ("/storage/emulated/0/Download", "Download")
 * /storage/emulated/0/a.mp4                   → ("/storage/emulated/0", "内部存储")  ← 松散文件归到存储根
 */
internal fun bucketFor(path: String, volumeRoot: String): Pair<String, String>? {
    if (path.isBlank() || volumeRoot.isBlank()) return null
    if (!path.startsWith(volumeRoot)) return null
    val relative = path.removePrefix(volumeRoot).removePrefix("/")
    if (relative.isEmpty()) return null

    val segments = relative.split('/')
    val topLevel = segments.first()
    if (topLevel.isBlank()) return null

    val key = "$volumeRoot/$topLevel"

    // 松散地放在存储根下的文件，归到根目录本身，避免数据消失
    if (segments.size < 2) return volumeRoot to ROOT_FOLDER_NAME

    val name = segments[segments.size - 2].ifBlank { topLevel }
    return key to name
}

private const val ROOT_FOLDER_NAME = "内部存储"

class LocalMediaScanner(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) {

    /**
     * 列出某个一级目录（bucket key，如 `/storage/emulated/0/DCIM`）下的全部视频。
     * 用于主界面点进目录后的内容列表页（与原版逐字段对齐：文件名 / 时长徽标 / 体积）。
     */
    suspend fun scanVideoFilesIn(bucketKey: String): List<UiVideoFile> = withContext(dispatchers.io) {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
        )
        val selection = "${MediaStore.Video.Media.DATA} LIKE ?"
        val selectionArgs = arrayOf("$bucketKey/%")
        val out = mutableListOf<UiVideoFile>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null,
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (cursor.moveToNext()) {
                val path = cursor.getString(dataColumn)?.takeIf { it.isNotBlank() } ?: continue
                val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() }
                    ?: path.substringAfterLast('/')
                if (!path.startsWith("$bucketKey/")) continue
                out += UiVideoFile(
                    id = cursor.getLong(idColumn),
                    path = path,
                    displayName = name,
                    durationMs = if (cursor.isNull(durationColumn)) 0L else cursor.getLong(durationColumn),
                    sizeBytes = if (cursor.isNull(sizeColumn)) 0L else cursor.getLong(sizeColumn),
                )
            }
        } ?: AppLog.w(TAG, "MediaStore 文件查询返回 null（目录：$bucketKey）")
        sortVideoFiles(out)
    }

    /**
     * 读取全部本地视频（最近修改在前），用于 mpv 内核页选择试播素材。
     * 直接返回 MediaStore 的绝对路径：mpv 以文件路径 `loadfile`。
     */
    suspend fun scanAllVideos(limit: Int = 20): List<UiVideoFile> = withContext(dispatchers.io) {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
        )
        val out = mutableListOf<UiVideoFile>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                while (cursor.moveToNext() && out.size < limit) {
                    val path = cursor.getString(dataColumn)?.takeIf { it.isNotBlank() } ?: continue
                    val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() }
                        ?: path.substringAfterLast('/')
                    out += UiVideoFile(
                        id = cursor.getLong(idColumn),
                        path = path,
                        displayName = name,
                        durationMs = if (cursor.isNull(durationColumn)) 0L else cursor.getLong(durationColumn),
                        sizeBytes = if (cursor.isNull(sizeColumn)) 0L else cursor.getLong(sizeColumn),
                    )
                }
            }
        }.onFailure { AppLog.w(TAG, "读取全部视频失败", it) }
        out
    }

    suspend fun scanVideoFolders(): List<UiFolder> = withContext(dispatchers.io) {
        val projection = arrayOf(
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
        )

        // 存储根：/storage/emulated/0
        val volumeRoot = try {
            Environment.getExternalStorageDirectory()?.absolutePath ?: DEFAULT_ROOT
        } catch (e: Exception) {
            AppLog.w(TAG, "取存储根失败，用默认值", e)
            DEFAULT_ROOT
        }

        val buckets = LinkedHashMap<String, Bucket>()

        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            null,
        )?.use { cursor ->
            val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)

            while (cursor.moveToNext()) {
                val path = cursor.getString(dataColumn)?.takeIf { it.isNotBlank() } ?: continue
                val size = if (cursor.isNull(sizeColumn)) 0L else cursor.getLong(sizeColumn)

                val (key, folderName) = bucketFor(path, volumeRoot) ?: continue

                val bucket = buckets.getOrPut(key) { Bucket(key, folderName) }
                if (bucket.displayName.isBlank()) bucket.displayName = folderName
                bucket.count++
                bucket.bytes += size
            }
        } ?: AppLog.w(TAG, "MediaStore 查询返回 null（权限未授予？）")

        buckets.values
            .filter { it.count > 0 }
            .sortedWith(compareByDescending<Bucket> { it.bytes }.thenBy { it.key })
            .map { it.toUiFolder() }
    }

    private class Bucket(val key: String, var displayName: String) {
        var count: Int = 0
        var bytes: Long = 0L

        fun toUiFolder(): UiFolder = UiFolder(
            name = displayName.ifBlank { key.substringAfterLast('/') },
            path = key,
            chips = listOf(
                if (count == 1) "1 Video" else "$count Videos",
                formatBytes(bytes),
            ),
        )
    }

    private companion object {
        const val TAG = "LocalMediaScanner"
        const val DEFAULT_ROOT = "/storage/emulated/0"
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.size - 1) {
        value /= 1024
        unit++
    }
    val text = if (value >= 100) value.toInt().toString() else String.format("%.1f", value)
    return "$text ${units[unit]}"
}

/** 目录内容列表里的一个视频文件。 */
data class UiVideoFile(
    val id: Long,
    val path: String,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    /** 非空表示远程来源：播放器用这个 URL 而非 MediaStore content uri。 */
    val streamUrl: String? = null,
)

/**
 * 按文件名升序（与原版目录页 e002 实测一致：VID2026… → VID_20240610_185321 → …）。
 * 更早的拍摄时间排前面，同名校验路径保证稳定。
 */
internal fun sortVideoFiles(files: List<UiVideoFile>): List<UiVideoFile> =
    files.sortedWith(compareBy<UiVideoFile> { it.displayName }.thenBy { it.path })

/**
 * 时长徽标：原版目录页用 "4s / 10s / 1:04 / 39s"。
 * 不足一分钟用秒，达到一分钟用 m:ss，达到一小时用 h:mm:ss。
 */
internal fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0s"
    val totalSeconds = (ms / 1000).toInt()
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return when {
        hours > 0 -> String.format("%d:%02d:%02d", hours, minutes, seconds)
        minutes > 0 -> String.format("%d:%02d", minutes, seconds)
        else -> "$seconds${'s'}"
    }
}

/** 播放器进度条两侧的时刻：00:09 / 00:39（≥1 小时改为 h:mm:ss）。 */
internal fun formatClock(ms: Long): String {
    val totalSeconds = if (ms <= 0) 0 else (ms + 500) / 1000
    val seconds = (totalSeconds % 60).toInt()
    val minutes = (totalSeconds / 60 % 60).toInt()
    val hours = (totalSeconds / 3600).toInt()
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

/** 播放列表头里的 “8/15”。 */
internal fun playlistHeader(index: Int, count: Int): String =
    if (count <= 0) "" else "${index + 1}/$count"
