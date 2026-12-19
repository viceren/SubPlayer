package com.replica.app.player

import com.replica.core.subtitle.SubtitleFile
import com.replica.core.subtitle.SubtitleRepository
import com.replica.core.subtitle.SubtitleResult

/**
 * 在线字幕检索在播放器层的抽象：搜索 + 取回本地文件。
 *
 * 真实实现是 [RepositoryOnlineSubtitleSource]（包 [SubtitleRepository]），
 * 单测用假实现即可覆盖 ViewModel 的检索状态机。
 */
interface OnlineSubtitleSource {
    suspend fun search(mediaTitle: String, imdbId: String? = null): List<SubtitleResult>

    /** 下载（命中缓存直接返回）字幕到本地，返回文件与语言信息。 */
    suspend fun obtain(result: SubtitleResult, mediaTitle: String): SubtitleFile
}

/** 把字幕仓储包成播放器可用的检索源。 */
class RepositoryOnlineSubtitleSource(
    private val repository: SubtitleRepository,
) : OnlineSubtitleSource {

    override suspend fun search(mediaTitle: String, imdbId: String?): List<SubtitleResult> =
        repository.search(
            com.replica.core.subtitle.SubtitleQuery(
                mediaTitle = mediaTitle,
                languages = listOf("zh", "en"),
                // wyzie 必须 id；从片名里能解析出 tt 前缀的 IMDb ID 就带上
                imdbId = imdbId ?: imdbIdFromTitle(mediaTitle),
            ),
        )

    override suspend fun obtain(result: SubtitleResult, mediaTitle: String): SubtitleFile =
        repository.obtain(result, mediaTitle)
}

/** 从片名里提取 IMDb ID（`tt1234567`），找不到返回 null。 */
internal fun imdbIdFromTitle(title: String): String? =
    Regex("""\b(tt\d{7,10})\b""", RegexOption.IGNORE_CASE).find(title)?.value

/**
 * 字幕格式 → ExoPlayer 需要的 MIME。
 * 只映射 Media3 内置解析器支持的三种文本格式，其余不挂载。
 */
internal fun subtitleMimeType(format: com.replica.core.subtitle.SubtitleFormat): String? = when (format) {
    com.replica.core.subtitle.SubtitleFormat.SRT -> "application/x-subrip"
    com.replica.core.subtitle.SubtitleFormat.SSA,
    com.replica.core.subtitle.SubtitleFormat.ASS -> "text/x-ssa"
    com.replica.core.subtitle.SubtitleFormat.VTT -> "text/vtt"
    else -> null
}

/** 从文件名推一个可检索的片名：去掉扩展名，把下划线/点换空格。 */
internal fun searchTitleFromFileName(fileName: String): String =
    fileName.substringBeforeLast('.')
        .replace('_', ' ')
        .replace('.', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { fileName }
