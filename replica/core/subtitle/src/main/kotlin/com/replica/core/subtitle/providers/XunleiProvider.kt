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
 * 迅雷字幕适配器（api-shoulei-ssl.xunlei.com）。**无需 key**。
 *
 * 2026-12 按实测 + 开源实现校正（旧 `/search?q=` 是推断接口，实测 403）：
 * - 正确接口：`GET /oracle/subtitle?name=<文件名>`；
 * - 响应：`{ code: 0, result: "ok", data: [ { gcid, cid, url, ext, name,
 *   languages, score, extra_name, ... } ] }`；
 * - `url` 是**完整下载地址**（可能受限 CDN 白名单），直接用，不拼 base；
 * - 按 `score` 降序（原版语义）；下载失败的单条跳过，不影响整体。
 *
 * 参考：https://github.com/cbingb666/115master/blob/main/packages/subtitle-source/src/source/thunder.ts
 */
class XunleiProvider(
    private val apiKeyStore: ApiKeyStore,
    private val client: HttpClient = HttpSubtitleClient.create(),
    private val cacheDir: File,
    private val baseUrl: String = BASE_URL,
) : SubtitleProvider {

    override val id: String = PROVIDER_ID
    override val requiresApiKey: Boolean = false

    @Serializable
    private data class SearchResponse(
        val code: Int = -1,
        val result: String? = null,
        val data: List<Item> = emptyList(),
    ) {
        @Serializable
        data class Item(
            val gcid: String? = null,
            val cid: String? = null,
            val url: String? = null,
            val ext: String? = null,
            val name: String? = null,
            val languages: List<String> = emptyList(),
            val score: Double = 0.0,
            val extra_name: String? = null,
        )
    }

    override suspend fun search(query: SubtitleQuery): List<SubtitleResult> {
        val text = client.get("$baseUrl/oracle/subtitle") {
            parameter("name", query.mediaTitle)
        }.bodyAsText()

        val response = runCatching { JSON.decodeFromString(SearchResponse.serializer(), text) }.getOrNull()
            ?: return emptyList()
        if (response.code != 0 || !response.result.equals("ok", ignoreCase = true)) return emptyList()

        return response.data
            .filter { !it.url.isNullOrBlank() }
            .sortedByDescending { it.score }
            .map { item ->
                val ext = item.ext?.trim()?.removePrefix(".")?.ifBlank { "srt" } ?: "srt"
                val name = item.name?.takeIf { it.isNotBlank() } ?: "subtitle.$ext"
                SubtitleResult(
                    providerId = id,
                    providerItemId = listOf(item.gcid.orEmpty(), item.cid.orEmpty(), name)
                        .joinToString("|"),
                    language = SubtitleFormats.normalizeLanguage(item.languages.firstOrNull() ?: "unknown"),
                    languageName = item.languages.firstOrNull() ?: "unknown",
                    format = when (ext.lowercase()) {
                        "ass", "ssa" -> com.replica.core.subtitle.SubtitleFormat.ASS
                        "vtt" -> com.replica.core.subtitle.SubtitleFormat.VTT
                        else -> SubtitleFormats.fromFileName(name)
                    },
                    fileName = name,
                    downloadUrl = item.url,
                )
            }
    }

    override suspend fun download(result: SubtitleResult): SubtitleFile {
        // 迅雷返回的 url 已是完整地址（可能带白名单 CDN），直接用；只接受 http(s)
        val url = result.downloadUrl?.trim()?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        } ?: error("迅雷下载地址无效：${result.downloadUrl}")
        val bytes = client.get(url).readRawBytes()
        val extension = result.fileName.substringAfterLast('.', "srt")
        val target = File(cacheDir, "xunlei_${result.providerItemId.hashCode()}.$extension")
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
