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
 * SubDL 适配器（api.subdl.com 检索、dl.subdl.com 下载）。需要用户自带 key。
 * 注意：路径/参数形态是基于域名与文档的合理推断，首次联调需实测校正。
 */
class SubdlProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = true

    @Serializable
    private data class SearchResponse(
        val subtitles: List<Item> = emptyList(),
    ) {

        @Serializable
        data class Item(
            val url: String,
            val language: String? = null,
            val name: String? = null,
            val downloads: Int = 0,
        )
    }

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val key = apiKeyStore.get(id) ?: throw MissingApiKeyException(id)
        val text = client.get("$BASE_URL/subtitles") {
            parameter("api_key", key)
            parameter("query", query.mediaTitle)
            if (query.languages.isNotEmpty()) parameter("languages", query.languages.joinToString(","))
        }.bodyAsText()

        val response = JSON.decodeFromString(SearchResponse.serializer(), text)
        return response.subtitles.map { item ->
            val name = item.name ?: item.url.substringAfterLast('/')
            SubtitleResult(
                providerId = id,
                providerItemId = item.url,
                language = SubtitleFormats.normalizeLanguage(item.language ?: "unknown"),
                languageName = item.language ?: "unknown",
                format = SubtitleFormats.fromFileName(name),
                fileName = name,
                downloadUrl = item.url,
                downloadCount = item.downloads,
            )
        }
    }

    override suspend fun download(result: SubtitleResult): SubtitleFile {
        val targetUrl = result.downloadUrl?.let { if (it.startsWith("http")) it else "$DOWNLOAD_BASE/${it.trimStart('/')}" }
            ?: error("SubDL 结果未带下载地址")
        val bytes = client.get(targetUrl).readRawBytes()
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

    private companion object {
        const val PROVIDER_ID = "subdl"
        const val BASE_URL = "https://api.subdl.com/api"
        const val DOWNLOAD_BASE = "https://dl.subdl.com"

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
