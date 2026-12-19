package com.replica.core.subtitle.providers

import com.replica.core.subtitle.ApiKeyStore
import com.replica.core.subtitle.SubtitleFile
import com.replica.core.subtitle.SubtitleFormats
import com.replica.core.subtitle.SubtitleProvider
import com.replica.core.subtitle.SubtitleQuery
import com.replica.core.subtitle.SubtitleResult
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * SubDL 适配器（api.subdl.com/api/v1/subtitles 检索、dl.subdl.com 下载）。需要用户自带 key。
 *
 * 2026-12 按官方文档 + 实测校正：
 * - 旧端点 `/api/subtitles` 实测 **404**，正确端点是 `/api/v1/subtitles`；
 * - 搜索参数是 `film_name`（不是 `query`），语言用**大写 ISO 639-1**（如 ZH/EN）；
 * - 响应有 `status: Boolean`，false 时 `error` 说明原因（如 "can't find ..."），
 *   这种「没找到」不应算失败；
 * - 下载 URL 是相对路径（`/sd/...`），必须拼到 dl.subdl.com，且**拒绝绝对 URL**
 *   （防止构造响应做 SSRF）。
 *
 * 参考：https://subdl.com/api-doc
 */
class SubdlProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
    /** 测试可注入 base URL（生产用官方常量）。 */
    private val baseUrl: String = BASE_URL,
    private val downloadBase: String = DOWNLOAD_BASE,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = true

    @Serializable
    private data class SearchResponse(
        val status: Boolean = false,
        val error: String? = null,
        val subtitles: List<Item> = emptyList(),
    ) {
        @Serializable
        data class Item(
            val name: String? = null,
            val language: String? = null,
            val url: String? = null,
            val comment: String? = null,
            val releases: List<String> = emptyList(),
            val season: Int = 0,
            val episode: Int = 0,
            val episode_from: Int = 0,
            val episode_end: Int = 0,
            val hi: Boolean = false,
        )
    }

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val key = apiKeyStore.get(id) ?: throw MissingApiKeyException(id)
        val text = client.get("$baseUrl/subtitles") {
            parameter("api_key", key)
            // 官方文档：film_name / imdb_id / tmdb_id 三选一；带季集时补 type=tv
            if (query.imdbId.isNullOrBlank()) {
                parameter("film_name", query.mediaTitle)
            } else {
                parameter("imdb_id", query.imdbId)
            }
            if (query.languages.isNotEmpty()) {
                parameter("languages", query.languages.map(::toSubdlLanguage).joinToString(","))
            }
            query.season?.let { parameter("season_number", it) }
            query.episode?.let { parameter("episode_number", it) }
            if (query.season != null || query.episode != null) parameter("type", "tv")
            parameter("subs_per_page", "30")
        }.bodyAsText()

        val response = JSON.decodeFromString(SearchResponse.serializer(), text)
        // status=false 且 error 是「没找到」→ 空结果（不是异常）
        if (!response.status) {
            if (response.error.isNullOrBlank() || isNotFound(response.error)) return emptyList()
            throw IllegalStateException("SubDL: ${response.error}")
        }
        return response.subtitles.mapNotNull { item ->
            val url = item.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = item.name?.takeIf { it.isNotBlank() }
                ?: item.releases.firstOrNull()
                ?: url.substringAfterLast('/')
            SubtitleResult(
                providerId = id,
                providerItemId = name,
                language = SubtitleFormats.normalizeLanguage(item.language.orEmpty()),
                languageName = item.language.orEmpty(),
                format = SubtitleFormats.fromFileName(name),
                fileName = name,
                downloadUrl = url,
                downloadCount = 0,
                hearingImpaired = item.hi,
            )
        }
    }

    override suspend fun download(result: SubtitleResult): SubtitleFile {
        val path = result.downloadUrl?.trim()
            ?.takeIf { it.startsWith("/") } // 只接受相对路径，拒绝绝对 URL（防 SSRF）
            ?: error("SubDL 下载地址不是相对路径：${result.downloadUrl}")
        val bytes = client.get("$downloadBase$path").readRawBytes()
        val extension = result.fileName.substringAfterLast('.', "srt")
        val target = File(cacheDir, "subdl_${result.providerItemId.hashCode()}.$extension")
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return SubtitleFile(
            localPath = target.absolutePath,
            language = result.language,
            format = result.format,
            providerId = id,
        )
    }

    /** ISO 639-1 → SubDL 大写代码（pt → BR_PT 等少量例外）。 */
    private fun toSubdlLanguage(code: String): String = when (code.lowercase()) {
        "pt" -> "BR_PT"
        else -> code.uppercase()
    }

    private fun isNotFound(error: String): Boolean {
        val lower = error.lowercase()
        return listOf("can't find", "cannot find", "not found").any { lower.contains(it) }
    }

    private companion object {
        const val PROVIDER_ID = "subdl"
        const val BASE_URL = "https://api.subdl.com/api/v1"
        const val DOWNLOAD_BASE = "https://dl.subdl.com"

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
