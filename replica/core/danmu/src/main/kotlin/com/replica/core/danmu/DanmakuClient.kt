package com.replica.core.danmu

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * dandanplay 兼容客户端：搜索剧集 + 取弹幕 XML。
 *
 * 公开接口无需鉴权（见 dandanplay 开放文档）；自建服务器只要兼容
 * `/api/v2/search/episodes` 与 `/api/v2/comment/{id}` 即可。
 */
class DanmakuClient(
    private val source: DanmakuSource = DanmakuSources.DANDANPLAY,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 搜索剧集；网络失败返回空列表（上层优雅降级）。 */
    suspend fun searchEpisodes(keyword: String): List<DanmakuEpisode> = withContext(Dispatchers.IO) {
        if (keyword.isBlank()) return@withContext emptyList()
        val url = "${source.baseUrl.trimEnd('/')}/api/v2/search/episodes?anime=${
            URLEncoder.encode(keyword, "UTF-8")
        }"
        runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val body = response.body?.string().orEmpty()
                val dto = json.decodeFromString(SearchResponse.serializer(), body)
                // dandanplay 实际结构：animes[].episodes[]；部分自建服务返回扁平 episodes[]
                val flat = dto.episodes.ifEmpty {
                    dto.animes.flatMap { anime ->
                        anime.episodes.map { ep ->
                            SearchResponse.EpisodeDto(
                                animeId = anime.animeId,
                                episodeId = ep.episodeId,
                                animeTitle = anime.animeTitle.ifBlank { ep.animeTitle },
                                episodeTitle = ep.episodeTitle,
                                episodeNumber = ep.episodeNumber,
                            )
                        }
                    }
                }
                flat.map { ep ->
                    DanmakuEpisode(
                        animeId = ep.animeId,
                        episodeId = ep.episodeId,
                        animeTitle = ep.animeTitle,
                        episodeTitle = ep.episodeTitle,
                        episodeNumber = ep.episodeNumber,
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** 取弹幕（XML 格式）；失败返回空列表。 */
    suspend fun fetchDanmaku(episodeId: Long): List<Danmaku> = withContext(Dispatchers.IO) {
        val url = "${source.baseUrl.trimEnd('/')}/api/v2/comment/$episodeId?format=xml"
        runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                DanmakuXmlParser.parse(response.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())
    }

    /** 一步到位：按文件名搜索并匹配，然后取弹幕。 */
    suspend fun matchAndFetch(fileName: String): List<Danmaku> {
        val title = DanmakuMatcher.extractSearchTitle(fileName)
        val episodes = searchEpisodes(title)
        val match = DanmakuMatcher.bestMatch(episodes, fileName) ?: return emptyList()
        return fetchDanmaku(match.episode.episodeId)
    }
}

@Serializable
private data class SearchResponse(
    @SerialName("animes") val animes: List<AnimeDto> = emptyList(),
    @SerialName("episodes") val episodes: List<EpisodeDto> = emptyList(),
) {
    @Serializable
    data class AnimeDto(
        @SerialName("animeId") val animeId: Long = 0,
        @SerialName("animeTitle") val animeTitle: String = "",
        @SerialName("episodes") val episodes: List<EpisodeDto> = emptyList(),
    )

    @Serializable
    data class EpisodeDto(
        @SerialName("animeId") val animeId: Long = 0,
        @SerialName("episodeId") val episodeId: Long = 0,
        @SerialName("animeTitle") val animeTitle: String = "",
        @SerialName("episodeTitle") val episodeTitle: String = "",
        @SerialName("episodeNumber") val episodeNumber: Int? = null,
    )
}
