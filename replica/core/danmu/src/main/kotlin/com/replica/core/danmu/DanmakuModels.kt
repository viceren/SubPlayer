package com.replica.core.danmu

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 弹幕源：dandanplay 官方或用户自建（兼容 dandanplay JSON 结构）。 */
data class DanmakuSource(
    val id: String,
    val displayName: String,
    val baseUrl: String,
)

object DanmakuSources {
    val DANDANPLAY = DanmakuSource(
        id = "dandanplay",
        displayName = "弹弹play",
        baseUrl = "https://api.dandanplay.net",
    )
}

/** 搜索到的剧集（dandanplay `/api/v2/search/episodes` 的精简结果）。 */
data class DanmakuEpisode(
    val animeId: Long,
    val episodeId: Long,
    /** 作品标题（中文/原文）。 */
    val animeTitle: String,
    /** 集数标题，如「第 1 话」。 */
    val episodeTitle: String,
    /** 相对集数，如 1；非剧集为 null。 */
    val episodeNumber: Int? = null,
)

/** 一条弹幕。 */
data class Danmaku(
    /** 出现时间（秒）。 */
    val timeSec: Double,
    /** 类型：1 滚动、4 底部、5 顶部。 */
    val type: Int,
    val fontSize: Int,
    val color: Int,
    val text: String,
)

/** 匹配结果：剧集 + 可信度。 */
data class DanmakuMatch(
    val episode: DanmakuEpisode,
    /** 0..1，越高越可信。 */
    val confidence: Float,
)
