package com.replica.core.subtitle.providers

import com.replica.core.subtitle.ApiKeyStore
import com.replica.core.subtitle.SubtitleFile
import com.replica.core.subtitle.SubtitleFormats
import com.replica.core.subtitle.SubtitleProvider
import com.replica.core.subtitle.SubtitleQuery
import com.replica.core.subtitle.SubtitleResult
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * OpenSubtitles 适配器。需要用户自带 key（对应原版偏好键 opensubtitles_api_key）。
 * 下载走 `/api/v1/download` 换取一次性直链后落盘。
 */
class OpenSubtitlesProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = true

    @Serializable
    private data class SearchResponse(val data: List<Entry> = emptyList()) {

        @Serializable
        data class Entry(val attributes: Attributes) {

            @Serializable
            data class Attributes(
                val language: String,
                val url: String? = null,
                val download_count: Int = 0,
                val hearing_impaired: Boolean = false,
                val machine_translated: Boolean = false,
                val files: List<FileRef> = emptyList(),
                val feature_details: FeatureDetails? = null,
            ) {

                @Serializable
                data class FileRef(val file_id: Long, val file_name: String)

                @Serializable
                data class FeatureDetails(val year: Int? = null)
            }
        }
    }

    @Serializable
    private data class DownloadResponse(val link: String? = null)

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val key = apiKeyStore.get(id) ?: throw MissingApiKeyException(id)
        val text = client.get("$BASE_URL/subtitles") {
            header("Api-Key", key)
            header("Content-Type", "application/json")
            header("User-Agent", USER_AGENT)
            parameter("query", query.mediaTitle)
            if (query.languages.isNotEmpty()) parameter("languages", query.languages.joinToString(","))
            query.imdbId?.let { parameter("imdb", it) }
        }.bodyAsText()

        val response = JSON.decodeFromString(SearchResponse.serializer(), text)
        return response.data.mapNotNull { entry ->
            val attrs = entry.attributes
            val file = attrs.files.firstOrNull() ?: return@mapNotNull null
            SubtitleResult(
                providerId = id,
                providerItemId = file.file_id.toString(),
                language = SubtitleFormats.normalizeLanguage(attrs.language),
                languageName = attrs.language,
                format = SubtitleFormats.fromFileName(file.file_name),
                fileName = file.file_name,
                downloadUrl = null,
                downloadCount = attrs.download_count,
                hearingImpaired = attrs.hearing_impaired,
                fromMachineTranslation = attrs.machine_translated,
            )
        }
    }

    override suspend fun download(result: SubtitleResult): SubtitleFile {
        val key = apiKeyStore.get(id) ?: throw MissingApiKeyException(id)
        val text = client.post("$BASE_URL/download") {
            header("Api-Key", key)
            header("Content-Type", "application/json")
            parameter("file_id", result.providerItemId)
        }.bodyAsText()
        val link = JSON.decodeFromString(DownloadResponse.serializer(), text).link
            ?: error("OpenSubtitles 未返回下载直链")

        val bytes = client.get(link).readRawBytes()
        val extension = result.fileName.substringAfterLast('.', "srt")
        val target = File(cacheDir, "opensubtitles_${result.providerItemId}.$extension")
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
        const val PROVIDER_ID = "opensubtitles"
        const val BASE_URL = "https://api.opensubtitles.com/api/v1"

        // UA 形态对齐原版：应用名/版本
        const val USER_AGENT = "SubPlayerReplica/0.1.0"

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
