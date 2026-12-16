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
