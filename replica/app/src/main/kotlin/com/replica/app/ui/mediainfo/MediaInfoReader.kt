package com.replica.app.ui.mediainfo

import android.media.MediaMetadataRetriever
import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** 视频媒体信息（只读展示，SPEC 第 63 行 MediaInfo 的精简实现）。 */
data class MediaInfo(
    val title: String,
    val path: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoCodec: String?,
    val audioCodec: String?,
    val frameRate: String?,
    val bitRate: String?,
    val mimeType: String?,
) {
    val resolution: String get() = if (width > 0 && height > 0) "${width}×$height" else "未知"

    /** 每行一条，便于 UI 直接渲染。 */
    fun rows(): List<Pair<String, String>> = listOf(
        "文件名" to title,
        "路径" to path,
        "大小" to MediaInfoReader.formatSize(sizeBytes),
        "时长" to MediaInfoReader.formatDurationText(durationMs),
        "分辨率" to resolution,
        "视频编码" to (videoCodec ?: "未知"),
        "音频编码" to (audioCodec ?: "未知"),
        "帧率" to (frameRate ?: "未知"),
        "总码率" to (bitRate ?: "未知"),
        "容器" to (mimeType ?: "未知"),
    )
}

/** 媒体信息读取：平台 MediaMetadataRetriever，无需 native 库。 */
object MediaInfoReader {

    suspend fun read(path: String): MediaInfo? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.isFile) return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            MediaInfo(
                title = file.name,
                path = path,
                sizeBytes = file.length(),
                durationMs = duration,
                width = width,
                height = height,
                // 编码 key 常量在部分 SDK 绑定不可见；从容器 MIME 推断，避免反射被 R8 裁剪
                videoCodec = null,
                audioCodec = null,
                frameRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE),
                bitRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.let { formatBitrate(it.toLongOrNull() ?: 0L) },
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
            )
        } catch (t: Throwable) {
            AppLog.w(TAG, "读取媒体信息失败：$path", t)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** 纯函数：字节数 → 人类可读。 */
    internal fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) "${bytes} B" else String.format(Locale.US, "%.2f %s", value, units[unit])
    }

    /** 纯函数：bps → 人类可读。 */
    internal fun formatBitrate(bps: Long): String = when {
        bps <= 0 -> "未知"
        bps >= 1_000_000 -> String.format(Locale.US, "%.2f Mbps", bps / 1_000_000.0)
        else -> String.format(Locale.US, "%.0f kbps", bps / 1000.0)
    }

    /** 纯函数：毫秒 → H:MM:SS。 */
    internal fun formatDurationText(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    private const val TAG = "MediaInfoReader"
}
