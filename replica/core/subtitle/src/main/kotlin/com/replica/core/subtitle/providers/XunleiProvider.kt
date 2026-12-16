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
 * 迅雷字幕适配器（api-shoulei-ssl.xunlei.com）。
 *
 * **限制**：逆向只观察到该域名，路径与参数形态未实测。此处的请求结构是按常见
 * 检索接口推断的占位实现，首次联调必须抓包校正；在未确认前不应作为默认字幕源。
 */
class XunleiProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = false

    @Serializable
    private data class Item(
        val id: String? = null,
        val name: String? = null,
        val language: String? = null,
        val url: String? = null,
    )

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val text = client.get("$BASE_URL/search") {
            parameter("q", query.mediaTitle)
        }.bodyAsText()

        val items = JSON.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Item.serializer()), text)
        return items.map { item ->
            val name = item.name ?: item.id ?: "subtitle"
            SubtitleResult(
                providerId = id,
                providerItemId = item.id ?: name,
                language = SubtitleFormats.normalizeLanguage(item.language ?: "unknown"),
                languageName = item.language ?: "unknown",
                format = SubtitleFormats.fromFileName(name),
                fileName = name,
                downloadUrl = item.url,
            )
        }
    }

    override suspend fun download(result: SubtitleResult): SubtitleFile {
        val url = result.downloadUrl?.let { if (it.startsWith("http")) it else "$BASE_URL/$it" }
            ?: error("迅雷结果未带下载地址")
        val bytes = client.get(url).readRawBytes()
        val extension = result.fileName.substringAfterLast('.', "srt")
        val target = File(cacheDir, "xunlei_${result.providerItemId}.$extension")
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
        const val PROVIDER_ID = "xunlei"
        const val BASE_URL = "https://api-shoulei-ssl.xunlei.com"

        val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
