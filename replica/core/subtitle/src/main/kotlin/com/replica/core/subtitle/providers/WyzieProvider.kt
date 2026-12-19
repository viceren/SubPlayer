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
 * wyzie.io 适配器（复刻文档 9.1）。
 *
 * 2026-12 按官方文档 + 实测校正（https://docs.wyzie.io/subs/usage/direct）：
 * - 2026 起**每个请求都要 key**（实测无 key 返回 401 "API key required"）；
 * - 搜索必须传 `id`（TMDB 或 IMDb ID，保留 `tt` 前缀），**不支持 `query` 文本检索**；
 *   没有 id 时返回空结果（UI 会提示换关键词/填 key，不应假装搜到）；
 * - 响应字段是 `fileName` / `display` / `isHearingImpaired` / `downloadCount`；
 * - `url` 是带加密 tok 的完整下载链接，直接用，不再拼 base。
 */
class WyzieProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
    private val baseUrl: String = BASE_URL,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = true

    @Serializable
    private data class Item(
        val id: String? = null,
        val url: String? = null,
        val language: String? = null,
        val display: String? = null,
        val format: String? = null,
        val fileName: String? = null,
        val downloadCount: Int = 0,
        val isHearingImpaired: Boolean = false,
        val machine: Boolean = false,
    )

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val key = apiKeyStore.get(id) ?: throw MissingApiKeyException(id)
        // 官方要求 id；没有 id 时不能瞎搜（保留 tt 前缀）
        val mediaId = query.imdbId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val text = client.get("$baseUrl/search") {
            parameter("id", mediaId)
            parameter("key", key)
            if (query.languages.isNotEmpty()) parameter("language", query.languages.joinToString(","))
            query.season?.let { parameter("season", it) }
            query.episode?.let { parameter("episode", it) }
            parameter("format", "srt,ass,vtt")
        }.bodyAsText()

        val items = JSON.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Item.serializer()), text)
        return items.map { item ->
            val name = item.fileName?.takeIf { it.isNotBlank() }
                ?: item.id?.let { "$it.${item.format ?: "srt"}" }
                ?: "subtitle.${item.format ?: "srt"}"
            SubtitleResult(
                providerId = id,
                providerItemId = item.id ?: name,
                language = SubtitleFormats.normalizeLanguage(item.language ?: "unknown"),
                languageName = item.display ?: item.language ?: "unknown",
                format = parseFormat(item.format, name),
                fileName = name,
                downloadUrl = item.url,
                downloadCount = item.downloadCount,
                hearingImpaired = item.isHearingImpaired,
                fromMachineTranslation = item.machine,
            )
        }
    }

    override suspend fun download(result: SubtitleResult): SubtitleFile {
        val url = result.downloadUrl?.let { if (it.startsWith("http")) it else "$BASE_URL/$it" }
            ?: error("wyzie 结果未带下载地址")
        val bytes = client.get(url).readRawBytes()
        val extension = result.fileName.substringAfterLast('.', "srt")
        val target = File(cacheDir, "wyzie_${result.providerItemId}.$extension")
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return SubtitleFile(
            localPath = target.absolutePath,
            language = result.language,
            format = result.format,
            providerId = id,
        )
    }

    private fun parseFormat(format: String?, fileName: String): com.replica.core.subtitle.SubtitleFormat {
        val fromField = when (format?.lowercase()) {
            "vtt", "webvtt" -> com.replica.core.subtitle.SubtitleFormat.VTT
            "ass", "ssa" -> com.replica.core.subtitle.SubtitleFormat.ASS
            "srt" -> com.replica.core.subtitle.SubtitleFormat.SRT
            else -> null
        }
        return fromField ?: SubtitleFormats.fromFileName(fileName)
    }

    private companion object {
        const val PROVIDER_ID = "wyzie"
        const val BASE_URL = "https://sub.wyzie.io"

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
