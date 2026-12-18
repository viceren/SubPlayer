package com.replica.app.download

/**
 * 下载中心的纯逻辑（不碰 Android，便于 JVM 单测）。
 *
 * 复刻文档第 8 节：状态机 QUEUED → RUNNING → PAUSED → COMPLETED/FAILED，
 * 全部落 `download_items`；断点续传靠 `.part` + downloadedBytes。
 */
object DownloadLogic {

    /** 支持的直链后缀；其余仍允许下，但默认当未知类型处理。 */
    private val MEDIA_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "flv", "wmv", "3gp",
        "mp3", "m4a", "flac", "aac", "wav", "ogg", "opus",
    )

    private val M3U8_EXTENSIONS = setOf("m3u8", "m3u")

    /**
     * 校验并规整用户输入的 URL。返回规范化 URL；非法时返回 null（调用方给提示）。
     *
     * 只接受 http/https：`file://`、`content://`、`javascript:` 之类不应当进下载引擎。
     */
    fun normalizeUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        return runCatching { java.net.URI(trimmed) }
            .getOrNull()
            ?.takeIf { !it.host.isNullOrBlank() }
            ?.toString()
    }

    /** 从 URL 路径推一个落盘文件名；去掉 query/fragment，空时给兜底名。 */
    fun fileNameFromUrl(url: String): String {
        val path = runCatching { java.net.URI(url.trim()).path }.getOrNull().orEmpty()
        val raw = path.substringAfterLast('/').trim()
        val decoded = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        val safe = sanitizeFileName(decoded)
        return safe.ifBlank { "download.bin" }
    }

    /** 去掉文件系统不接受的字符，避免路径穿越；保留扩展名。 */
    fun sanitizeFileName(name: String): String {
        val cleaned = name
            .replace('\\', '_')
            .replace('/', '_')
            .replace(':', '_')
            .replace('*', '_')
            .replace('?', '_')
            .replace('"', '_')
            .replace('<', '_')
            .replace('>', '_')
            .replace('|', '_')
            .replace("\u0000", "")
            .trim()
            .trimEnd('.')
        return cleaned.ifBlank { "" }
    }

    fun isM3u8(url: String, fileName: String = ""): Boolean {
        val path = runCatching { java.net.URI(url.trim()).path }.getOrNull().orEmpty()
        val ext = path.substringAfterLast('.', "").lowercase()
        val nameExt = fileName.substringAfterLast('.', "").lowercase()
        return ext in M3U8_EXTENSIONS || nameExt in M3U8_EXTENSIONS
    }

    fun isAudio(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in setOf("mp3", "m4a", "flac", "aac", "wav", "ogg", "opus")
    }

    /** 展示用状态名。未知值原样返回，避免脏数据让界面空白。 */
    fun statusLabel(status: String): String = when (status) {
        com.replica.core.data.local.entity.DownloadStatus.QUEUED -> "排队中"
        com.replica.core.data.local.entity.DownloadStatus.RUNNING -> "下载中"
        com.replica.core.data.local.entity.DownloadStatus.PAUSED -> "已暂停"
        com.replica.core.data.local.entity.DownloadStatus.COMPLETED -> "已完成"
        com.replica.core.data.local.entity.DownloadStatus.FAILED -> "失败"
        else -> status
    }

    /** 任务能否恢复：暂停与失败都可以重试（失败重试从头或续传由引擎决定）。 */
    fun canResume(status: String): Boolean = status == com.replica.core.data.local.entity.DownloadStatus.PAUSED ||
        status == com.replica.core.data.local.entity.DownloadStatus.FAILED

    /** 设为 COMPLETED 前，落盘文件必须在且（已知总长时）长度对得上，否则不该标完成。 */
    fun isCompletedValid(fileLength: Long, expectedLength: Long): Boolean {
        if (fileLength <= 0L) return false
        if (expectedLength > 0L && fileLength != expectedLength) return false
        return true
    }

    fun mediaExtension(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS
}
