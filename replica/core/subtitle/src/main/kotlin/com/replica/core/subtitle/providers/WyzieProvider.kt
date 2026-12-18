package com.replica.core.subtitle.providers

import com.replica.core.subtitle.SubtitleFile
import com.replica.core.subtitle.ApiKeyStore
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
 * wyzie.io 适配器。
 *
 * 注意：2026-12 实测 `GET /search?query=...` 返回 401
 * `{"code":401,"message":"API key required"}` —— 该源已改为必须带 key。
 * 因此 [requiresApiKey] 为 true，key 由用户在设置里自备（`key` 查询参数）。
 * 路径/参数形态为合理推断，首次联调仍需实测校正。
 */
class WyzieProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = true

    @Serializable
    private data class Item(
        val id: String? = null,
        val url: String? = null,
        val language: String? = null,
        val name: String? = null,
        val downloads: Int = 0,
    )

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val key = apiKeyStore.get(id) ?: throw MissingApiKeyException(id)
        val text = client.get("$BASE_URL/search") {
            parameter("query", query.mediaTitle)
            parameter("key", key)
            if (query.languages.isNotEmpty()) parameter("language", query.languages.first())
        }.bodyAsText()

        val items = JSON.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Item.serializer()), text)
        return items.map { item ->
            val name = item.name ?: item.id ?: item.url?.substringAfterLast('/') ?: "subtitle"
            SubtitleResult(
                providerId = id,
                providerItemId = item.id ?: name,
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

    private companion object {
        const val PROVIDER_ID = "wyzie"
        const val BASE_URL = "https://sub.wyzie.io"

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
