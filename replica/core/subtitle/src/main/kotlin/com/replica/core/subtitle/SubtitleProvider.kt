package com.replica.core.subtitle

/**
 * 字幕源统一抽象（复刻文档 9.1）。
 * 四家适配器分别实现：OpenSubtitles / SubDL / wyzie.io / 迅雷。
 */
interface SubtitleProvider {

    /** 稳定标识，用于偏好里区分不同源。 */
    val id: String

    /** 是否需要用户自带 key。 */
    val requiresApiKey: Boolean

    suspend fun search(query: SubtitleQuery): List<SubtitleResult>

    /** 下载字幕文件到本地；已缓存则直接返回缓存路径。 */
    suspend fun download(result: SubtitleResult): SubtitleFile
}

data class SubtitleQuery(
    val mediaTitle: String,
    val languages: List<String> = emptyList(),
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val imdbId: String? = null,
)

enum class SubtitleFormat { SRT, SSA, ASS, VTT, UNKNOWN }

data class SubtitleResult(
    val providerId: String,
    val providerItemId: String,
    val language: String,
    val languageName: String,
    val format: SubtitleFormat,
    val fileName: String,
    val downloadUrl: String? = null,
    val downloadCount: Int = 0,
    val hearingImpaired: Boolean = false,
    val fromMachineTranslation: Boolean = false,
)

data class SubtitleFile(
    val localPath: String,
    val language: String,
    val format: SubtitleFormat,
    val providerId: String,
)

/** key 由用户自备；实现侧必须落到 EncryptedSharedPreferences。 */
interface ApiKeyStore {
    suspend fun get(providerId: String): String?
    suspend fun put(providerId: String, key: String)
}

object SubtitleFormats {

    fun fromFileName(name: String): SubtitleFormat = when {
        name.endsWith(".srt", true) -> SubtitleFormat.SRT
        name.endsWith(".ssa", true) -> SubtitleFormat.SSA
        name.endsWith(".ass", true) -> SubtitleFormat.ASS
        name.endsWith(".vtt", true) -> SubtitleFormat.VTT
        else -> SubtitleFormat.UNKNOWN
    }

    /** 语言码归一：把 `zh-CN`/`zh-Hans`/`chi` 折叠到 `zh`。 */
    fun normalizeLanguage(code: String): String {
        val lower = code.lowercase()
        return when (lower) {
            "zh", "zh-cn", "zh-hans", "zh-hant", "zho", "chi" -> "zh"
            "ja", "jpn", "jp" -> "ja"
            "en", "eng", "english" -> "en"
            else -> lower.substringBefore('-')
        }
    }
}
